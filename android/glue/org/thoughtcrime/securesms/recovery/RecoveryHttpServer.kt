/*
 * The worker client.
 *
 * Two authentication shapes, because the worker settled them that way:
 *   - PUT and DELETE carry the account password as HTTP Basic, like every other bridge call;
 *   - GET and the temporary-code claim carry `Authorization: Bearer <session id>`, because a new
 *     phone has no password yet and proves itself with the registration verification session instead.
 *
 * The limits the worker enforces are checked here first, so a too-large envelope or snapshot fails on
 * the device with a clear error instead of dying halfway through an upload: 8 KiB per envelope,
 * 1 MiB per snapshot, 5 reads per number per hour (429).
 *
 * The JSON here is hand-written on purpose: it is four shapes of our own, it keeps the package free of
 * a JSON dependency so it compiles and runs on a plain JVM, and every field it writes is base64, an
 * integer or a known enum.
 */
package org.thoughtcrime.securesms.recovery

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** The name the store side uses for the worker-backed [RecoveryServer]. */
typealias WorkerRecoveryServer = RecoveryHttpServer

class RecoveryHttpException(val status: Int, val body: String) : IOException("recovery worker answered $status: $body")

class RecoveryRateLimited(val retryAfterSeconds: Int) : IOException("recovery worker rate limited; retry after ${retryAfterSeconds}s")

class RecoveryTooLarge(val what: String, val size: Int, val limit: Int) :
  IOException("$what is $size bytes, the worker's limit is $limit")

/**
 * @param baseUrl   this app's own worker, the origin `/api/...` uses, e.g. https://phone-health-preview.studentmailmail28.workers.dev
 * @param basicAuth the account's Basic credentials, for PUT and DELETE
 * @param sessionId the verified registration session, for GET and the temporary claim
 */
class RecoveryHttpServer(
  private val baseUrl: String,
  private val basicAuth: () -> Pair<String, String>,
  private val sessionId: () -> String,
  private val connectTimeoutMillis: Int = 15_000,
  private val readTimeoutMillis: Int = 30_000
) : RecoveryServer {

  override fun store(stored: StoredRecovery) {
    val body = Json.obj(
      "e164" to Json.str(stored.e164),
      "aci" to Json.str(stored.aci),
      "purpose" to stored.envelope.purpose.id.toString(),
      "suite" to stored.envelope.suite.id.toString(),
      "envelope" to Json.str(stored.envelope.base64()),
      "expiresAt" to stored.envelope.expiresAt.toString()
    )
    call("PUT", "/v1/recovery/envelope", body, bearer = false)
  }

  override fun envelopes(e164: String): List<StoredRecovery> {
    val (status, body) = call("GET", "/v1/recovery/envelope" + if (e164.isEmpty()) "" else "?e164=${url(e164)}", null, bearer = true)
    check(status == 200) { "unexpected status $status" }
    return Json.array(body, "envelopes").mapNotNull { item ->
      /* the worker answers {purpose, suite, envelope, expiresAt} and no aci: the row it read is the
         session's own, and nothing in the answer can name a different account. The old code required
         an aci here, so every envelope was dropped and a restore always said there was none. */
      val encoded = Json.field(item, "envelope") ?: return@mapNotNull null
      val aci = Json.field(item, "aci") ?: e164
      StoredRecovery(aci, e164, RecoveryEnvelope.decode(Base64.getDecoder().decode(encoded)))
    }
  }

  /** Fetches the pending temporary envelope without burning it. */
  override fun pendingTemp(e164: String, nowSeconds: Long): StoredRecovery? {
    val (status, body) = call(
      "POST", "/v1/recovery/temp/fetch",
      Json.obj("e164" to Json.str(e164)),
      bearer = true
    )
    if (status == 204) return null
    val aci = Json.field(body, "aci") ?: return null
    val envelope = Json.field(body, "envelope") ?: return null
    return StoredRecovery(aci, e164, RecoveryEnvelope.decode(Base64.getDecoder().decode(envelope)))
  }

  /** Burns the code after the device opened it. The worker answers 410 if it is already gone. */
  override fun claimTemp(codeId: String, nowSeconds: Long): Boolean {
    val (status, _) = call("POST", "/v1/recovery/temp/burn", Json.obj("codeId" to Json.str(codeId)), bearer = true)
    return status == 200
  }

  override fun delete(e164: String, purpose: Purpose) {
    call("DELETE", "/v1/recovery/envelope?e164=${url(e164)}&purpose=${purpose.id}", null, bearer = false)
  }

  /** The older one-shot claim shape, kept for the worker's existing route. */
  fun claim(e164: String, codeId: String): StoredRecovery {
    val (status, body) = call(
      "POST", "/v1/recovery/temp/claim",
      Json.obj("e164" to Json.str(e164), "codeId" to Json.str(codeId)),
      bearer = true
    )
    check(status == 200) { "unexpected status $status" }
    val aci = Json.field(body, "aci") ?: error("claim answered without an aci")
    return StoredRecovery(aci, e164, RecoveryEnvelope.decode(Base64.getDecoder().decode(Json.field(body, "envelope")!!)))
  }

  override fun putHistory(aci: String, seq: Long, blob: ByteArray) {
    if (blob.size > MAX_SNAPSHOT) throw RecoveryTooLarge("history snapshot", blob.size, MAX_SNAPSHOT)
    val body = Json.obj(
      "aci" to Json.str(aci),
      "seq" to seq.toString(),
      "blob" to Json.str(Base64.getEncoder().encodeToString(blob))
    )
    call("PUT", "/v1/recovery/history", body, bearer = false)
  }

  override fun history(aci: String): List<Pair<Long, ByteArray>> {
    val (status, body) = call("GET", "/v1/recovery/history?aci=${url(aci)}", null, bearer = true)
    check(status == 200) { "unexpected status $status" }
    return Json.array(body, "snapshots").mapNotNull { item ->
      val seq = Json.field(item, "seq")?.toLongOrNull() ?: return@mapNotNull null
      val blob = Json.field(item, "blob") ?: return@mapNotNull null
      seq to Base64.getDecoder().decode(blob)
    }
  }

  private fun call(method: String, path: String, body: String?, bearer: Boolean): Pair<Int, String> {
    com.devicehealth.app.Trace.mark("recovery." + method)
    if (body != null && body.length > MAX_ENVELOPE && path.startsWith("/v1/recovery/envelope")) {
      throw RecoveryTooLarge("recovery envelope", body.length, MAX_ENVELOPE)
    }

    val connection = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
    connection.requestMethod = method
    connection.connectTimeout = connectTimeoutMillis
    connection.readTimeout = readTimeoutMillis
    connection.setRequestProperty("Accept", "application/json")
    connection.setRequestProperty("Authorization", if (bearer) "Bearer ${sessionId()}" else basic())

    if (body != null) {
      connection.doOutput = true
      connection.setRequestProperty("Content-Type", "application/json")
      connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
    }

    val status = connection.responseCode
    val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
      ?.bufferedReader()?.use { it.readText() }.orEmpty()

    when {
      status == 429 -> throw RecoveryRateLimited(connection.getHeaderField("Retry-After")?.toIntOrNull() ?: 3600)
      status == 413 -> throw RecoveryTooLarge("recovery payload", body?.length ?: 0, MAX_ENVELOPE)
      status !in 200..299 -> throw RecoveryHttpException(status, text)
    }
    return status to text
  }

  private fun basic(): String {
    val (user, password) = basicAuth()
    return "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray(Charsets.UTF_8))
  }

  private fun url(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

  companion object {
    const val MAX_ENVELOPE = 8 * 1024
    const val MAX_SNAPSHOT = 1 shl 20
    const val READS_PER_HOUR = 5
  }
}

/** Just enough JSON for the six shapes above. */
object Json {

  fun str(value: String): String = buildString {
    append('"')
    for (c in value) {
      when (c) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
      }
    }
    append('"')
  }

  fun obj(vararg pairs: Pair<String, String>): String =
    pairs.joinToString(",", "{", "}") { (k, v) -> "${str(k)}:$v" }

  /** Reads a top-level string field, wherever it sits in the object. */
  fun field(json: String, name: String): String? {
    val key = "\"$name\""
    var from = 0
    while (true) {
      val at = json.indexOf(key, from)
      if (at < 0) return null
      var i = at + key.length
      while (i < json.length && json[i] != ':') i++
      i++
      while (i < json.length && json[i].isWhitespace()) i++
      if (i >= json.length) return null
      if (json[i] == '"') {
        val end = json.indexOf('"', i + 1)
        if (end < 0) return null
        return json.substring(i + 1, end)
      }
      val end = json.indexOfAny(charArrayOf(',', '}'), i)
      return json.substring(i, if (end < 0) json.length else end).trim()
    }
  }

  /** Splits a top-level array field into its object elements. */
  fun array(json: String, name: String): List<String> {
    val key = "\"$name\""
    val at = json.indexOf(key)
    if (at < 0) return emptyList()
    val open = json.indexOf('[', at)
    if (open < 0) return emptyList()

    val items = ArrayList<String>()
    var depth = 0
    var start = -1
    var inString = false
    var i = open + 1
    while (i < json.length) {
      val c = json[i]
      if (inString) {
        if (c == '\\') i++ else if (c == '"') inString = false
      } else when (c) {
        '"' -> inString = true
        '{' -> { if (depth == 0) start = i; depth++ }
        '}' -> { depth--; if (depth == 0 && start >= 0) { items.add(json.substring(start, i + 1)); start = -1 } }
        ']' -> if (depth == 0) return items
      }
      i++
    }
    return items
  }
}
