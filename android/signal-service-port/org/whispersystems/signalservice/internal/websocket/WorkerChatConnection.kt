/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.whispersystems.signalservice.internal.websocket

import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import io.reactivex.rxjava3.subjects.BehaviorSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.signal.core.util.Base64
import org.signal.core.util.logging.Log
import org.signal.libsignal.net.ChatConnection
import org.signal.network.websocket.WebSocketRequestMessage
import org.signal.network.websocket.WebSocketResponseMessage
import org.signal.network.websocket.WebsocketResponse
import org.whispersystems.signalservice.api.util.CredentialsProvider
import org.whispersystems.signalservice.api.websocket.WebSocketConnectionState
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Optional
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.time.Duration

/**
 * The bridge transport: an implementation of [WebSocketConnection] that talks to our Cloudflare
 * Worker over plain HTTPS instead of Signal-Server's chat websocket.
 *
 * Design: `android/BRIDGE-DESIGN.md` §2.1 (the seam) and §3.6 (the queue that replaces the socket).
 * Nothing above this class changes. `SignalWebSocket`, `MessageApi`, `KeysApi`, `AccountApi`,
 * `PushServiceSocket` and `SignalServiceMessageSender` keep calling the same ten methods, and the
 * queue delivery is shaped exactly like a socket delivery (`PUT /api/v1/message` carrying an
 * `Envelope`) so the receive path parses it without knowing where it came from.
 *
 * Request-shaped calls become ordinary HTTP requests:
 *
 * | WebSocketConnection call | Worker call |
 * |---|---|
 * | [sendRequest] / [sendRequestSuspend] | `{verb} {path}` with HTTP Basic auth |
 * | [readRequest] / [readRequestIfAvailable] | `GET /v1/queue?timeout=n` (long-poll) |
 * | [sendResponse] | `POST /v1/queue/ack` with the envelope id |
 * | [sendKeepAlive] | answered locally, no Worker call |
 * | [runWithChatConnection] | unsupported; libsignal-native calls were moved off this path (B5) |
 *
 * @param baseUrl the Worker origin, from `BuildConfig.SIGNAL_URL`
 * @param credentialsProvider the account credentials to send as Basic auth, or null on the
 *  unauthenticated connection
 */
class WorkerChatConnection @JvmOverloads constructor(
  name: String,
  private val baseUrl: String,
  private val credentialsProvider: CredentialsProvider?,
  private val client: OkHttpClient = defaultClient()
) : WebSocketConnection {

  companion object {
    private val TAG = Log.tag(WorkerChatConnection::class.java)

    const val SERVICE_ENVELOPE_REQUEST_VERB = "PUT"
    const val SERVICE_ENVELOPE_REQUEST_PATH = "/api/v1/message"
    const val SOCKET_EMPTY_REQUEST_VERB = "PUT"
    const val SOCKET_EMPTY_REQUEST_PATH = "/api/v1/queue/empty"
    const val SIGNAL_SERVICE_ENVELOPE_TIMESTAMP_HEADER_KEY = "X-Signal-Timestamp"

    private const val QUEUE_PATH = "/v1/queue"
    private const val ACK_PATH = "/v1/queue/ack"
    private const val KEEPALIVE_PATH = "/v1/keepalive"

    /**
     * The Worker caps a long-poll at 25s: that is the subrequest budget of one invocation, the same
     * cap the web app's `/api/wait` uses. Asking for more just returns a 204 sooner.
     */
    private const val MAX_POLL_SECONDS = 25L

    private val JSON = "application/json; charset=utf-8".toMediaType()

    private fun defaultClient(): OkHttpClient {
      return OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(WebSocketConnection.DEFAULT_SEND_TIMEOUT.inWholeSeconds, TimeUnit.SECONDS)
        .build()
    }
  }

  override val name: String = "[$name:${System.identityHashCode(this)}]"

  private val state = BehaviorSubject.createDefault(WebSocketConnectionState.DISCONNECTED)

  /** Ids for the requests we generate ourselves (the queue-empty marker). Envelope ids come from the Worker. */
  private val nextLocalId = AtomicLong(-1)

  @Volatile
  private var dead = true

  init {
    if (credentialsProvider != null) {
      check(!credentialsProvider.isInvalid) { "CredentialsProvider must be valid on an authenticated connection" }
    }
    check(baseUrl.isNotBlank()) { "WorkerChatConnection needs a base URL" }
  }

  override fun connect(): Observable<WebSocketConnectionState> {
    if (dead) {
      Log.i(TAG, "$name Connecting to the bridge at $baseUrl")
      dead = false
      state.onNext(WebSocketConnectionState.CONNECTING)
      state.onNext(WebSocketConnectionState.CONNECTED)
    }
    return state.hide()
  }

  override fun isDead(): Boolean = dead

  /**
   * There is no reflector or proxy in this transport: every request goes straight to the Worker.
   * That is what `NetworkDependenciesModule.preferDirectRoute` reads to keep CDN and storage on the
   * same origin instead of the circumvention path.
   */
  override fun isConnectedDirectly(): Boolean = !dead

  override fun disconnect() {
    if (!dead) {
      Log.i(TAG, "$name Disconnecting")
      dead = true
      state.onNext(WebSocketConnectionState.DISCONNECTED)
    }
  }

  override fun shutdown() {
    disconnect()
  }

  override fun awaitClosed(timeout: Duration): Boolean = true

  override fun sendRequest(request: WebSocketRequestMessage, timeoutSeconds: Long): Single<WebsocketResponse> {
    return Single.fromCallable { execute(request, timeoutSeconds) }
      .subscribeOn(Schedulers.io())
  }

  override suspend fun sendRequestSuspend(request: WebSocketRequestMessage, timeout: Duration): WebsocketResponse {
    return withContext(Dispatchers.IO) { execute(request, timeout.inWholeSeconds) }
  }

  /**
   * The client sends a `GET /v1/keepalive` on the socket to keep it warm. There is no socket to
   * keep warm, so this is answered here and never reaches the Worker (design §3.6).
   */
  override fun sendKeepAlive() {
    // Nothing to do: the queue poll is the connection.
  }

  override fun readRequestIfAvailable(): Optional<WebSocketRequestMessage> {
    val response = executeRaw("GET", "$QUEUE_PATH?timeout=0", null, timeoutSeconds = 10)

    return when (response.status) {
      200 -> Optional.of(parseEnvelope(response.body.orEmpty()))
      204 -> Optional.empty()
      else -> throw IOException("Unexpected /v1/queue status ${response.status}")
    }
  }

  @Throws(TimeoutException::class, IOException::class)
  override fun readRequest(timeoutMillis: Long): WebSocketRequestMessage {
    val pollSeconds = min(timeoutMillis / 1000, MAX_POLL_SECONDS).coerceAtLeast(0)
    val response = try {
      executeRaw("GET", "$QUEUE_PATH?timeout=$pollSeconds", null, timeoutSeconds = (timeoutMillis / 1000) + 10)
    } catch (e: SocketTimeoutException) {
      throw TimeoutException("Queue poll timed out after ${timeoutMillis}ms")
    }

    return when (response.status) {
      200 -> parseEnvelope(response.body.orEmpty())
      204 -> queueEmptyMarker()
      else -> throw IOException("Unexpected /v1/queue status ${response.status}")
    }
  }

  /**
   * Acks the envelope the Worker handed us. The request id we gave `SignalWebSocket` is the
   * `bridge_envelopes` row id, so the ack needs no lookup table.
   */
  override fun sendResponse(response: WebSocketResponseMessage) {
    if (response.status !in 200..299) {
      Log.w(TAG, "$name Not acking a request we answered with ${response.status}")
      return
    }

    val body = JSONObject().put("id", response.id).toString()
    val result = executeRaw("POST", ACK_PATH, body.toByteArray(), timeoutSeconds = 15)

    if (result.status !in 200..299) {
      throw IOException("Ack failed with status ${result.status}")
    }
  }

  /**
   * Not supported on this transport. The libsignal-native calls that used it were moved onto the
   * request path in `WorkerMessageApiV2` and the `KeysApiV2` setters (design §2.2). Anything that
   * still reaches this is a call we have not bridged yet, and it fails loudly instead of hanging.
   */
  override suspend fun <T> runWithChatConnection(callback: (ChatConnection) -> T): T {
    throw UnsupportedOperationException("The bridge transport has no libsignal chat connection")
  }

  private fun execute(request: WebSocketRequestMessage, timeoutSeconds: Long): WebsocketResponse {
    val verb = (request.verb ?: "GET").uppercase()
    val path = request.path ?: throw IOException("Request has no path")
    val body = request.body?.toByteArray()

    return executeRaw(verb, path, body, timeoutSeconds, request.headers)
  }

  private fun executeRaw(
    verb: String,
    path: String,
    body: ByteArray?,
    timeoutSeconds: Long,
    extraHeaders: List<String> = emptyList()
  ): WebsocketResponse {
    if (dead) {
      throw IOException("Connection is closed")
    }

    val url = baseUrl.trimEnd('/') + path
    val builder = Request.Builder().url(url)

    var hasContentType = false
    for (header in extraHeaders) {
      val separator = header.indexOf(':')
      if (separator <= 0) {
        continue
      }
      val key = header.substring(0, separator).trim()
      val value = header.substring(separator + 1).trim()
      if (key.equals("content-type", ignoreCase = true)) {
        hasContentType = true
      }
      builder.header(key, value)
    }

    basicAuthHeader()?.let { builder.header("Authorization", it) }

    val requestBody: RequestBody? = when {
      verb == "GET" || verb == "DELETE" -> null
      body != null && body.isNotEmpty() -> {
        if (!hasContentType) {
          builder.header("Content-Type", JSON.toString())
        }
        body.toRequestBody(JSON)
      }
      else -> ByteArray(0).toRequestBody(null)
    }

    builder.method(verb, requestBody)

    val callClient = client.newBuilder()
      .callTimeout(timeoutSeconds.coerceAtLeast(5), TimeUnit.SECONDS)
      .readTimeout(timeoutSeconds.coerceAtLeast(5), TimeUnit.SECONDS)
      .build()

    callClient.newCall(builder.build()).execute().use { response ->
      val responseBody = response.body?.string().orEmpty()
      val headers = response.headers.names().map { "$it:${response.header(it)}" }

      return WebsocketResponse(response.code, responseBody, headers, false)
    }
  }

  private fun basicAuthHeader(): String? {
    val credentials = credentialsProvider ?: return null
    if (credentials.isInvalid) {
      return null
    }

    val username = credentials.username
    val password = credentials.password ?: return null
    val raw = "$username:$password".toByteArray()

    return "Basic " + Base64.encodeWithPadding(raw)
  }

  /**
   * The Worker answers one envelope per poll as
   * `{id, verb, path, headers, body}`, where `body` is base64 of the serialised `Envelope`.
   */
  private fun parseEnvelope(body: String): WebSocketRequestMessage {
    val json = JSONObject(body)

    val id = json.optLong("id", 0L)
    val verb = json.optString("verb").ifEmpty { SERVICE_ENVELOPE_REQUEST_VERB }
    val path = json.optString("path").ifEmpty { SERVICE_ENVELOPE_REQUEST_PATH }

    val headers = mutableListOf<String>()
    json.optJSONObject("headers")?.let { headerJson ->
      for (key in headerJson.keys()) {
        headers.add("$key:${headerJson.optString(key)}")
      }
    }

    val encodedBody = json.optString("body")
    val requestBody = if (encodedBody.isEmpty()) null else Base64.decode(encodedBody).toByteString()

    return WebSocketRequestMessage(
      verb = verb,
      path = path,
      headers = headers,
      body = requestBody,
      id = id
    )
  }

  /**
   * `PUT /api/v1/queue/empty` is how the socket layer says "you have drained the queue". The Worker
   * says that with a `204`, and the adapter turns it into the marker locally (design §3.6).
   */
  private fun queueEmptyMarker(): WebSocketRequestMessage {
    return WebSocketRequestMessage(
      verb = SOCKET_EMPTY_REQUEST_VERB,
      path = SOCKET_EMPTY_REQUEST_PATH,
      headers = emptyList(),
      body = null,
      id = nextLocalId.getAndDecrement()
    )
  }
}
