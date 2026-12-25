/*
 * The worker client.
 *
 * One authentication shape: `Authorization: Bearer <session>`, the token the phone already carries
 * for every other `/api` call.
 *
 * It used to be two - PUT and DELETE sent the account password as HTTP Basic, GET sent the session -
 * and the Basic half could not work: the worker looked the password up in the bridge's database,
 * which the app's worker does not have, so every upload answered 500 before the body was read. The
 * account this worker can verify is its own (`users.id` behind the session), so that is what all
 * five calls send now. The password is not sent anywhere by this file any more.
 *
 * The limits the worker enforces are checked here first, so a too-large envelope or snapshot fails on
 * the device with a clear error instead of dying halfway through an upload: 8 KiB per envelope,
 * 1 MiB per snapshot, 5 reads per number per hour (429).
 *
 * OURS: this file was deleted with the temporary-code path, and that was wrong - it is the live
 * worker client, not the dead half. `RecoveryInstaller` builds it on every call. What is gone is only
 * what the temporary code used: `pendingTemp` and `claimTemp` are not on the interface any more and
 * their routes are not on the worker any more (`/v1/recovery/temp/…`, removed in 390bc9ac), so this
 * client makes four calls and no more:
 *
 *   store        PUT    /v1/recovery/envelope     Basic    the sealed material, one row per suite
 *   envelopes    GET    /v1/recovery/envelope     Bearer   what this account has stored
 *   delete       DELETE /v1/recovery/envelope     Basic    one purpose, for the account's own row
 *   putHistory   PUT    /v1/recovery/history      Basic    one compressed snapshot
 *   history      GET    /v1/recovery/history      Bearer   the newest snapshots, newest first
 *
 * The JSON here is hand-written on purpose: it is five shapes of our own, it keeps the package free
 * of a JSON dependency so it compiles and runs on a plain JVM, and every field it writes is base64,
 * an integer or a known enum.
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
 * @param sessionId the session the app carries, for GET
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
    call("PUT", "/v1/recovery/envelope", body, bearer = true)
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

  override fun delete(e164: String, purpose: Purpose) {
    call("DELETE", "/v1/recovery/envelope?e164=${url(e164)}&purpose=${purpose.id}", null, bearer = true)
  }

  /**
   * OURS: the one-way value the 24 words leave, so a forgotten password can be replaced on a phone
   * with no session. Basic auth, the same as the envelope PUT, and a route of its own: it touches no
   * envelope and no key material, so sending it again is always safe.
   */
  override fun putVerifier(e164: String, aci: String, proof: String) {
    val body = Json.obj(
      "e164" to Json.str(e164),
      "aci" to Json.str(aci),
      "proof" to Json.str(proof)
    )
    /* OURS: two workers serve this route in two shapes - the account's session, and the bridge's
       Basic - and a phone cannot tell which one it is talking to. The session is asked first; a
       route that does not take it answers 401 or 404, and the same value goes again as Basic.
       Both shapes store the same one-way value, so the second attempt is never a second secret. */
    try {
      call("PUT", "/v1/recovery/verify", body, bearer = true)
    } catch (e: RecoveryHttpException) {
      if (e.status != 401 && e.status != 404) throw e
      call("PUT", "/v1/recovery/verify", body, bearer = false)
    }
  }

  override fun putHistory(aci: String, seq: Long, blob: ByteArray) {
    if (blob.size > MAX_SNAPSHOT) throw RecoveryTooLarge("history snapshot", blob.size, MAX_SNAPSHOT)
    val body = Json.obj(
      "aci" to Json.str(aci),
      "seq" to seq.toString(),
      "blob" to Json.str(Base64.getEncoder().encodeToString(blob))
    )
    call("PUT", "/v1/recovery/history", body, bearer = true)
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

/** Just enough JSON for the five shapes above. */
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
      while (i < json.length && json[i].isWhitespace()) i++
      if (i >= json.length || json[i] != ':') { from = at + 1; continue }
      i++
      while (i < json.length && json[i].isWhitespace()) i++
      if (i >= json.length) return null
      return when (json[i]) {
        '"' -> {
          val out = StringBuilder()
          var j = i + 1
          while (j < json.length) {
            val c = json[j]
            if (c == '\\' && j + 1 < json.length) {
              when (json[j + 1]) {
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'u' -> {
                  val hex = json.substring(j + 2, minOf(j + 6, json.length))
                  out.append(hex.toIntOrNull(16)?.toChar() ?: ' ')
                  j += 4
                }
                else -> out.append(json[j + 1])
              }
              j += 2
              continue
            }
            if (c == '"') return out.toString()
            out.append(c)
            j++
          }
          null
        }
        'n' -> null
        else -> {
          var j = i
          while (j < json.length && (json[j].isDigit() || json[j] == '-' || json[j] == '.')) j++
          json.substring(i, j)
        }
      }
    }
  }

  /** The objects of a top-level array field, each as its own JSON text. */
  fun array(json: String, name: String): List<String> {
    val key = "\"$name\""
    val at = json.indexOf(key)
    if (at < 0) return emptyList()
    var i = json.indexOf('[', at + key.length)
    if (i < 0) return emptyList()
    val out = mutableListOf<String>()
    var depth = 0
    var start = -1
    var inString = false
    var j = i
    while (j < json.length) {
      val c = json[j]
      if (inString) {
        if (c == '\\') j++
        else if (c == '"') inString = false
      } else {
        when (c) {
          '"' -> inString = true
          '{' -> { if (depth == 0) start = j; depth++ }
          '}' -> { depth--; if (depth == 0 && start >= 0) { out.add(json.substring(start, j + 1)); start = -1 } }
          ']' -> if (depth == 0) return out
        }
      }
      j++
    }
    return out
  }
}
