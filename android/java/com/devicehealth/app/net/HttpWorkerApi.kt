/*
 * The one implementation of [WorkerApi], on OkHttp.
 *
 * OkHttp is already in the app at 5.3.2 (`app/build.gradle` line 141) and is what the ported
 * network layer uses, so this adds no dependency and no second HTTP idiom.
 *
 * Three rules this class keeps, all of them the page's own, because the two clients talk to the same
 * worker and a difference here is a bug that only shows on one of them:
 *
 * 1. One retry, on the network only. `src/app.js` re-issues a request once after a 401 (line 124);
 *    here an `IOException` gets one more attempt, because a phone on a bad link loses connections
 *    constantly. A second failure is [WorkerException.Network] and the caller decides. OkHttp's own
 *    `retryOnConnectionFailure` is off, so the number of attempts is this file's, not a guess.
 *
 * 2. A 401 is not a sign-out until `/api/me` says so too. The worker answers 401 to an expired
 *    token, but also to a call that raced a token roll. Only when the cheap probe is refused as
 *    well is the token dropped and [WorkerException.Unauthorized] raised with `sessionEnded = true`.
 *
 * 3. The worker's own words reach the caller. Every refusal is `{error: "..."}` (`j()`,
 *    `src/api.js` line 5); that string becomes the exception's message, so a screen shows
 *    "لا يوجد جهاز آخر مرتبط" instead of "HTTP 409".
 *
 * Every call is a blocking OkHttp call run on [Dispatchers.IO]; nothing here touches the main thread.
 */
package com.devicehealth.app.net

import android.content.Context
import com.devicehealth.app.Trace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class HttpWorkerApi(
  rawBaseUrl: String,
  private val tokens: TokenStore,
  /* ONE CLIENT PER PROCESS, NOT ONE PER CALL.
     `forApp()` builds a new HttpWorkerApi every time it is asked, and each one built its own
     OkHttpClient - so every call started from an empty connection pool and paid DNS, TCP and TLS
     again. His trace: `POST /api/send 200 dns=13ms tcp=1827ms tls=2100ms srv=2974ms tot=7166ms`
     while the calls in the same trace that came from an already-warm client said "reused" and
     finished in two seconds. The pool, the dispatcher and the TLS session cache are what make the
     second call cheap, so they are shared here and the per-call ceiling is still a clone of it. */
  private val client: OkHttpClient = SHARED_CLIENT
) : WorkerApi {

  /** The removals the last `/api/thread` page carried, so `/api/removed` is not a second request. */
  @Volatile
  private var lastRemoved: List<Long> = emptyList()

  override val baseUrl: String = rawBaseUrl.trimEnd('/').also {
    /* WHICH SERVER THIS PHONE IS TALKING TO, SAID OUT LOUD ONCE.
       Two accounts were refused by a host that allows two while the primary allows thirty, and the
       trace could not say which host had answered - the failover marks only appear when a switch
       happens, so "no mark" meant both "never switched" and "switched long ago". One line at session
       start names the base, so a refusal can be read against the server that produced it. */
    com.devicehealth.app.Trace.mark("net.base " + it)
  }

  /* THE STANDBY, AND WHY IT IS HERE RATHER THAN IN A LAYER ABOVE.

     The day's requests are counted per Cloudflare account, so the only standby that adds anything is
     a second worker on a second account: same code, same Turso database, its own 100,000 requests a
     day. Its address arrives two ways - inside the bundle at build time, and from `/api/ping` on the
     primary (`alt`), so a phone that has never seen it still learns it on the first successful call.

     What it must never do is lose a message. A send that is refused is retried against the standby
     with the same body and the same clientId, and the worker dedupes by clientId, so the retry can
     land the row twice at most once. If both refuse, the row stays a failed send with the words in
     it, which is the honest answer and the one he can retry. */
  @Volatile private var standby: String? = STANDBY_BASE.takeIf { it.isNotBlank() }

  /** Until this instant the standby answers first; 0 means the primary does. */
  @Volatile private var standbyUntil: Long = 0L

  /** Takes the standby address the worker hands out. Ignored when it is empty or the same base. */
  fun adoptStandby(url: String?) {
    val clean = url?.trim()?.trimEnd('/')?.takeIf { it.startsWith("http") && it != baseUrl }
    if (clean != null) standby = clean
  }

  private fun standbyNow(): String? {
    val s = standby ?: return null
    return if (System.currentTimeMillis() < standbyUntil) s else null
  }

  /** An answer that says "not from this base, not now": the day's allowance, the governor, a fault. */
  private fun isRefusal(t: Throwable): Boolean = when (t) {
    is WorkerException.Network -> true
    is WorkerException.Http -> t.status == 429 || t.status == 503 || t.status >= 500
    else -> false
  }

  override fun adoptToken(token: String) {
    tokens.save(token, baseUrl)
  }

  override fun hasToken(): Boolean = tokens.token() != null

  /* ---------- the calls ---------- */

  override suspend fun ping(): ServerInfo = io {
    val o = callJson("GET", "/api/ping", auth = false)
    /* the primary hands out the standby's address; an empty answer leaves whatever the bundle had */
    adoptStandby(o.optString("alt", ""))
    ServerInfo(
      ok = o.optBoolean("ok", false),
      time = o.optLong("t", 0L),
      version = o.optInt("v", 0),
      build = o.optString("b", "")
    )
  }

  override suspend fun login(username: String, password: String): Session = io {
    val payload = JSONObject()
      .put("username", username)
      .put("password", password)
    val o = callJson("POST", "/api/login", json = payload, auth = false)
    val token = o.optString("token", "")
    if (token.isBlank()) throw WorkerException.Malformed("login answered without a token")
    val user = User.from(o.optJSONObject("user"))
    /* stored before this returns: every later call reads it from here, not from a field, so a
       caller that re-creates the client still finds the session */
    tokens.save(token, baseUrl)
    Session(token = token, user = user)
  }

  override suspend fun me(): Account = io {
    val o = callJson("GET", "/api/me")
    Account(
      user = User.from(o.optJSONObject("user")),
      isOwner = o.optJSONObject("user")?.optBoolean("isOwner", false) ?: false,
      hasPin = o.optBoolean("hasPin", false),
      avatar = o.stringOrNull("avatar"),
      peer = PeerAccount.from(o.optJSONObject("peer")),
      paired = o.optBoolean("paired", false),
      phone = o.stringOrNull("phone")
    )
  }

  override suspend fun setPhone(e164: String): String = io {
    val payload = JSONObject().put("e164", e164)
    val o = callJson("POST", "/api/account/phone", json = payload)
    /* OURS: the same trap as the peer's key above. `optString` stringifies a JSON null instead of
       falling back, so an account the worker has no number for answered with the four characters
       "null" - and a number is what decides whether the account counts as set up. The fallback here
       is the number we just sent, which is the true answer when the worker echoes nothing. */
    o.stringOrNull("phone") ?: e164
  }

  override suspend fun logout(): Unit = io {
    try {
      if (tokens.token() != null) callJson("POST", "/api/logout", json = JSONObject())
    } finally {
      tokens.clear()
    }
    Unit
  }

  override suspend fun send(request: SendRequest): SendResult = io {
    val o = callJson("POST", "/api/send", json = request.toJson())
    val message = o.optJSONObject("message")
      ?: throw WorkerException.Malformed("send answered without a message")
    SendResult(message = WorkerMessage.from(message), duplicate = o.optBoolean("duplicate", false))
  }

  override suspend fun thread(
    since: Long,
    changesSince: Long,
    limit: Int,
    tail: Boolean
  ): ThreadPage = io {
    /* the worker caps a page at 400 and defaults to 200 (`src/api.js` line 1029) */
    val page = limit.coerceIn(1, 400)
    val query = StringBuilder("/api/thread?since=")
      .append(since)
      .append("&t=")
      .append(changesSince)
      .append("&limit=")
      .append(page)
    if (tail) query.append("&tail=1")
    ThreadPage.from(callJson("GET", query.toString()))
  }

  override suspend fun wait(since: Long, changesSince: Long, timeoutSeconds: Int): ThreadPage = io {
    /* the worker clamps the timeout to 3..25 seconds (`src/api.js` line 1077) */
    val seconds = timeoutSeconds.coerceIn(3, 25)
    /* `k=chat` says WHICH poll this is. The worker keys presence on the kind of wait: `k=svc` is the
       watch service's heartbeat and the plain wait was the chat screen's. Naming this one `chat`
       lets the worker keep the two apart without guessing from the route alone.
       IT MUST NOT SHIP BEFORE THE WORKER KNOWS THE KIND: a wait whose k the worker does not
       recognise writes no presence at all (deployed `api.js`: `clientKind` is `none` for anything
       but svc, alarm and the plain wait), so shipping this first would take his online away
       entirely instead of shortening it. */
    val query = "/api/wait?since=$since&t=$changesSince&timeout=$seconds&k=chat"
    ThreadPage.from(callJson("GET", query))
  }

  override suspend fun fetchSince(id: Long): List<WorkerMessage> = io {
    /* -1 is "messages only": the worker answers no updates for a negative t, so a page of messages
       does not carry two hundred mark rows the caller will not read. The marks have their own call. */
    val page = thread(since = id, changesSince = -1L, limit = PAGE_SIZE)
    /* THE REMOVALS RIDE IN THIS ANSWER. `/api/thread` returns `removed` on every page, and this client
       used to throw it away and then ask `/api/removed` for the same list in the same pass - one round
       trip per five-second poll, and one more in front of a chat open, for something already in hand.
       The list is kept here and `removedSince()` answers from it. */
    lastRemoved = page.removed
    page.messages
  }

  override suspend fun updatesSince(changesSince: Long): ThreadPage =
    thread(since = 0L, changesSince = changesSince, limit = 1)

  /* No request: the ids came with the last thread page. A pass with no page yet (a fresh store) has
     nothing to remove either, because it has no rows. */
  override suspend fun removedSince(): List<Long> = io { lastRemoved }

  override suspend fun markRead(upToId: Long): Boolean = io {
    val o = callJson("POST", "/api/read", json = JSONObject().put("id", upToId))
    val frozen = o.optBoolean("frozen", false)
    /* OURS: what the worker answered, not only that the call returned. The frozen branch answers
       `{ok:true, frozen:true}` and writes nothing, and the phone used to read that as success and
       move its own high-water mark - so the receipt was lost and never retried, with no row saying
       so. One line here tells the three answers apart: ok, frozen, and whatever else came back. */
    com.devicehealth.app.Trace.mark(
      "read.post id=" + upToId +
        " ok=" + o.optBoolean("ok", false) +
        " frozen=" + frozen +
        " err=" + o.optString("error", "")
    )
    /* written, not merely answered: a frozen account took nothing, so the mark must not move */
    o.optBoolean("ok", false) && !frozen
  }

  override suspend fun deleteMessage(id: Long): Boolean = io {
    val o = callJson("POST", "/api/delete", json = JSONObject().put("id", id))
    o.optBoolean("ok", false)
  }

  /** `scope:'me'` - the row is hidden for this account and comes back in no thread read. */
  override suspend fun hideMessage(id: Long): Boolean = io {
    val o = callJson("POST", "/api/msg/delete", json = JSONObject().put("id", id).put("scope", "me"))
    o.optBoolean("ok", false)
  }

  override suspend fun chatPresence(open: Boolean) = io {
    /* NEVER THE CHAT'S PROBLEM. This is one line under a name; a worker without the route, a dead
       network or a refusal must not take the conversation with it, so the failure is written to the
       trace and the screen carries on. */
    try {
      callJson("POST", "/api/presence", json = JSONObject().put("open", open))
      com.devicehealth.app.Trace.mark("presence.said " + (if (open) "open" else "closed"))
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.mark("presence.failed " + (if (open) "open" else "closed") + " " + t.javaClass.simpleName)
    }
  }

  override suspend fun typing(): Unit = io {
    callJson("POST", "/api/typing", json = JSONObject())
    Unit
  }

  override suspend fun presence(): PeerPresence? = io {
    PeerPresence.from(callJson("GET", "/api/presence").optJSONObject("peer"))
  }

  override suspend fun react(messageId: Long, emoji: String): ReactionResult = io {
    val o = callJson(
      "POST",
      "/api/msg/react",
      json = JSONObject().put("id", messageId).put("emoji", emoji)
    )
    ReactionResult(
      messageId = o.optLong("id", messageId),
      reactions = Reaction.list(o.optJSONArray("reactions")),
      reactedAt = o.optLong("reactedAt", 0L)
    )
  }

  override suspend fun vote(messageId: Long, options: List<Int>): PollTally = io {
    val opts = org.json.JSONArray()
    options.forEach { opts.put(it) }
    val o = callJson(
      "POST",
      "/api/vote",
      json = JSONObject().put("id", messageId).put("opts", opts)
    )
    PollTally.from(o)
  }

  override suspend fun publishKey(pub: String): Unit = io {
    callJson("POST", "/api/keys", json = JSONObject().put("pub", pub))
    Unit
  }

  override suspend fun pairPut(id: String, blobB64: String): PairBox = io {
    val o = callJson("POST", "/api/pair/put", json = JSONObject().put("id", id).put("blob", blobB64))
    /* the answer is the deadline, not a confirmation: the ten minutes belong to the first put, and a
       re-put on the same id does not extend them */
    PairBox(expiresAt = o.optLong("expiresAt", 0L), ttlSeconds = o.optLong("ttlSeconds", 0L))
  }

  override suspend fun pairTake(id: String): PairTake = io {
    try {
      val o = callJson("POST", "/api/pair/take", json = JSONObject().put("id", id))
      val blob = o.stringOrNull("blob")
      if (blob.isNullOrEmpty()) PairTake.Empty else PairTake.Blob(blob)
    } catch (t: WorkerException.Http) {
      /* 404 `gone` is the worker's answer for every state that is not a live blob: not put yet,
         already taken, spent, expired. It is not an error to shout about and it is not proof the box
         is dead either - the caller's own deadline is what tells those two apart. 429 is the
         per-address counter and has to slow the caller down. Anything else is a real failure. */
      when {
        t.status == 429 -> PairTake.Throttled
        t.status == 404 || t.status == 410 || t.code == "gone" -> PairTake.Empty
        else -> throw t
      }
    }
  }

  override suspend fun peerPublic(): String? = io {
    val o = callJson("GET", "/api/keys")
    /* OURS: `optString` does not fall back for a JSON null - it stringifies it, so an account whose
       peer has published nothing came back as the four characters "null". They are all base64
       characters, so the decode succeeded and the 65-byte raw-point check threw
       IllegalArgumentException, and the media path reported a broken key instead of "no peer key".
       `stringOrNull` is the helper this file already uses for the same reason (escrowGet). */
    o.stringOrNull("pub")
  }

  override suspend fun escrowGet(peer: Boolean): String? = io {
    val o = callJson("GET", "/api/key/escrow" + if (peer) "?peer=1" else "")
    o.stringOrNull("blob")
  }

  override suspend fun escrowPut(blob: String): Unit = io {
    callJson("POST", "/api/key/escrow", json = JSONObject().put("blob", blob))
    Unit
  }

  /** [WorkerApi.diagClient], and the reason it is written twice: the call site holds the interface. */
  override suspend fun diagClient(rid: String, outcome: String, fields: JSONObject) {
    /* A CI BUILD DOES NOT WRITE TO PRODUCTION (Main, 1/1 15:38). Every diagnostic on this path is a
       row in the worker's own table and is metered against the allowance the app's users live on; a
       proof run that writes them spends somebody else's budget. The flag comes from the build
       (`-PciRun=true`, set by the CI workflow only) and is true for every shipped build. */
    if (!com.devicehealth.app.BuildConfig.DIAG_UPLOAD) return
    try {
      io {
        val body = JSONObject()
          .put("rid", rid)
          .put("size", 0)
          .put("outcome", outcome)
        val keys = fields.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          body.put(k, fields.get(k))
        }
        callJson("POST", "/api/diag/client", json = body)
      }
    } catch (t: Throwable) {
      /* a diagnostic is not worth a second failure */
    }
  }

  override suspend fun attach(
    messageId: Long,
    mediaKey: String,
    mediaType: String,
    mediaSize: Long
  ): AttachResult = io {
    val payload = JSONObject()
      .put("id", messageId)
      .put("mediaKey", mediaKey)
      .put("mediaType", mediaType)
      .put("mediaSize", mediaSize)
    val o = callJson("POST", "/api/attach", json = payload)
    AttachResult(
      messageId = o.optLong("id", messageId),
      /* OURS: `optString` answers the four characters "null" for a JSON null, and that value then
         travelled as a media key - the worker's diag table has a download of `/api/media/null` from
         the receiving phone, which is a file nobody can serve. A null stays the key we sent. */
      mediaKey = o.stringOrNull("mediaKey") ?: mediaKey
    )
  }

  override suspend fun rowMediaKey(messageId: Long): String? = io {
    if (messageId <= 0L) return@io null
    val since = if (messageId > 1L) messageId - 1L else 0L
    /* one row, no updates: the same page the sync reads, asked for the one id this send cares about */
    val page = callJson("GET", "/api/thread?since=" + since + "&t=-1&limit=1")
    val rows = page.optJSONArray("messages") ?: return@io null
    for (i in 0 until rows.length()) {
      val row = rows.optJSONObject(i) ?: continue
      if (row.optLong("id", -1L) == messageId) return@io row.stringOrNull("mediaKey")
    }
    null
  }

  override suspend fun upload(bytes: ByteArray, mimeType: String): UploadRef = io {
    /* ONE MARK BEFORE, ONE AFTER, WITH THE BYTES AND THE STATUS. His trace could not say whether an
       upload ever left the phone: the send path recorded the seal and then nothing, because this
       request had no mark of its own. Now a send either shows `upload.single.ok` with the byte count
       or `upload.single.failed` with the worker's status, and "it stopped somewhere" stops being a
       guess. */
    com.devicehealth.app.Trace.mark("upload.single.begin " + bytes.size + " " + mimeType)
    val answer = raw("POST", url("/api/upload"), bytes = bytes, contentType = mimeType)
    com.devicehealth.app.Trace.mark(
      "upload.single." + (if (answer.code in 200..299) "ok" else "failed") + " http=" + answer.code + " " + bytes.size
    )
    if (answer.code !in 200..299) throw httpError(answer)
    val o = parseObject(answer)
    UploadRef(
      key = o.optString("key", ""),
      type = o.optString("type", mimeType),
      size = o.optLong("size", bytes.size.toLong())
    )
  }

  override suspend fun upload(
    file: File,
    mimeType: String,
    onProgress: ((sent: Long, total: Long) -> Unit)?,
    resumeKey: String?
  ): UploadRef = io {
    val total = file.length()
    if (total <= 0L) throw WorkerException.Http(400, "ملف فارغ", "empty")

    /* A RETRY CARRIES ON WHERE IT STOPPED. The worker keeps the pieces it received and will list
       them (`/api/up/state`), so the only thing missing was this side remembering the upload's id
       between attempts. With it, a send that stalled part-way sends the rest instead of the whole
       file again - which is the difference between a picture that lands on a bad link and one that
       has to be picked a second time. */
    val resumedId = com.devicehealth.app.attach.UploadResume.id(resumeKey)
    val init = if (resumedId != null) {
      null
    } else {
      callJson(
        "POST",
        "/api/up/init",
        json = JSONObject().put("size", total).put("type", mimeType)
      )
    }
    val uploadId = resumedId ?: init?.optString("id", "").orEmpty()
    val chunk = init?.optLong("chunk", DEFAULT_CHUNK) ?: DEFAULT_CHUNK
    if (uploadId.isBlank() || chunk <= 0L) {
      throw WorkerException.Malformed("up/init answered without an id or a chunk size")
    }
    com.devicehealth.app.attach.UploadResume.put(resumeKey, uploadId)
    com.devicehealth.app.Trace.mark(
      "upload.init id=" + uploadId + " chunk=" + chunk + " parts=" + (((total + chunk - 1) / chunk).toInt()) +
        " bytes=" + total + (if (resumedId != null) " resumed" else "")
    )
    if (resumedId != null) com.devicehealth.app.Trace.mark("upload.resume " + uploadId)

    val parts = ((total + chunk - 1) / chunk).toInt()
    val already = landedParts(uploadId, parts)
    val piece = ByteArray(chunk.toInt())

    var sent = 0L
    file.inputStream().use { input ->
      for (n in 0 until parts) {
        val read = readFully(input, piece)
        /* A SHORT READ IS A FAILED UPLOAD, NOT THE END OF ONE.
           This used to `break` when the stream ran out early, and the code then asked the worker to
           assemble `parts` pieces while fewer had been sent: the worker answers 409 "missing part n",
           or worse, a file that is quietly shorter than the one he picked. His uploads stopping at a
           fixed percentage (u:36, 15:58) is the shape of a part that never landed. So a read that
           comes up short is an error with the piece's number in it. */
        if (read <= 0) {
          com.devicehealth.app.Trace.mark("upload.short-read n=" + n + " of " + parts + " at " + sent + "/" + total)
          throw WorkerException.Malformed("the file ended at part $n of $parts (" + sent + " of " + total + " bytes)")
        }
        if (!already.contains(n)) {
          val body = if (read == piece.size) piece else piece.copyOf(read)
          val answer = try {
            raw(
              "PUT",
              url("/api/up/part?id=$uploadId&n=$n"),
              bytes = body,
              contentType = OCTET_STREAM
            )
          } catch (t: Throwable) {
            com.devicehealth.app.Trace.mark("upload.part-threw n=" + n + " " + t.javaClass.simpleName)
            throw t
          }
          /* ONE ROW PER PIECE, WITH ITS SIZE AND THE WORKER'S STATUS. A send that stops part-way is
             then a numbered piece that failed, not a percentage with no cause. */
          com.devicehealth.app.Trace.mark("upload.part " + n + "/" + parts + " " + body.size + " http=" + answer.code)
          if (answer.code !in 200..299) {
            com.devicehealth.app.Trace.mark("upload.part-refused n=" + n + " http=" + answer.code + " " + answer.text.take(80))
            throw httpError(answer)
          }
        }
        sent += read
        onProgress?.invoke(sent, total)
      }
    }

    val done = callJson(
      "POST",
      "/api/up/done",
      json = JSONObject().put("id", uploadId).put("parts", parts).put("type", mimeType)
    )
    com.devicehealth.app.Trace.mark("upload.done key=" + done.optString("key", "").take(24) + " bytes=" + done.optLong("size", total))
    com.devicehealth.app.attach.UploadResume.clear(resumeKey)
    UploadRef(
      key = done.optString("key", ""),
      type = done.optString("type", mimeType),
      size = done.optLong("size", total)
    )
  }

  override suspend fun download(mediaKey: String, range: MediaRange?): MediaBytes = io {
    /* a key that is empty, or the word "null" that a JSON null turns into, is not a file: asking the
       worker for it is a 400 and an empty bubble, so it fails here where the caller can say why */
    if (mediaKey.isBlank() || mediaKey == "null") {
      Trace.mark("media.download.no-key")
      throw WorkerException.Http(400, "no media key", "no_media_key")
    }
    val headers = if (range != null) mapOf("Range" to range.header()) else emptyMap()
    /* no second attempt here: the pass that asked for this row retries it, with a backoff
       (WorkerMedia), so one stalled download costs one read timeout instead of two */
    val answer = raw("GET", url("/api/media/$mediaKey"), headers = headers, retry = false,
      timeoutSeconds = MEDIA_READ_TIMEOUT_SECONDS)
    if (answer.code != 200 && answer.code != 206) throw httpError(answer)
    val span = parseContentRange(answer.contentRange)
    MediaBytes(
      data = answer.bytes,
      contentType = answer.contentType ?: OCTET_STREAM,
      partial = answer.code == 206,
      totalSize = span?.third ?: if (answer.code == 200) answer.bytes.size.toLong() else null,
      rangeStart = span?.first,
      rangeEnd = span?.second
    )
  }

  /* ---------- the wire ---------- */

  /** One answer, before any of it is read as JSON: the status decides how to read the body. */
  private class Answer(
    val code: Int,
    val bytes: ByteArray,
    val contentType: String?,
    val contentRange: String?,
    /** `retry-after` in seconds, when the answer carried one: the worker's own "not now, in N". */
    val retryAfterSeconds: Long? = null
  ) {
    val text: String get() = String(bytes, Charsets.UTF_8)
  }

  /**
   * One request, with the single retry this layer allows. A request is built fresh for each attempt,
   * so a retried body is the same bytes rather than a stream that has already been consumed.
   */
  private fun raw(
    method: String,
    absoluteUrl: String,
    json: JSONObject? = null,
    bytes: ByteArray? = null,
    contentType: String? = null,
    auth: Boolean = true,
    headers: Map<String, String> = emptyMap(),
    retry: Boolean = true,
    timeoutSeconds: Int? = null
  ): Answer {
    var attempt = 0
    while (true) {
      val attemptStartedAt = android.os.SystemClock.elapsedRealtime()
      val builder = Request.Builder().url(absoluteUrl)
      for ((name, value) in headers) builder.header(name, value)
      if (auth) builder.header("Authorization", "Bearer " + (tokens.token() ?: throw WorkerException.NoToken()))

      val body: RequestBody? = when {
        json != null -> json.toString().toRequestBody(JSON)
        bytes != null -> bytes.toRequestBody(contentType?.toMediaType())
        else -> null
      }
      builder.method(method, body)

      try {
        /* A CALL THAT NAMES A CEILING GETS A READ CEILING (see MEDIA_READ_TIMEOUT_SECONDS): the
           shared client's three-minute callTimeout is what turned a slow file into a dead one. */
        val call = if (timeoutSeconds != null) {
          /* A CALL THAT NAMES ITS OWN CEILING GETS A READ CEILING, not a whole-call one: the client's
             own callTimeout(180) would otherwise still cap the transfer, which is the bug this
             replaced (a file slower than the cap failed every time). Cloned, so the connection pool and
             dispatcher are the shared ones. */
          client.newBuilder()
            .readTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
            .newCall(builder.build())
        } else {
          client.newCall(builder.build())
        }
        call.execute().use { response ->
          return Answer(
            code = response.code,
            bytes = response.body.bytes(),
            contentType = response.header("content-type"),
            contentRange = response.header("content-range"),
            /* OURS: THE NUMBER IS READ HERE, NOT INVENTED LATER. A wait the worker asks for is a
               header on its answer; a constant on the phone would be a guess that disagrees with it. */
            retryAfterSeconds = response.header("retry-after")?.trim()?.toLongOrNull()
          )
        }
      } catch (e: IOException) {
        /* OURS: A SECOND ATTEMPT ONLY WHEN THE REQUEST PROVABLY NEVER LEFT THE PHONE.
         *
         * This retried every IOException once, then retried only the fast ones: a stopwatch standing
         * in for a fact it cannot see. How long an attempt took says nothing about whether the
         * worker received it. A POST that reached the server and then lost its answer was sent
         * again, and the worker dedupes only what carries the same clientId, so a retry is safe
         * exactly when no byte of the request can have left the process. Two cases meet that:
         *
         *   - no connection at all: the failure was DNS, TCP or TLS, before the first byte;
         *   - a pooled connection that failed before the first write: the socket the server closed
         *     while it sat idle. Common on a phone that changes networks, and nothing was sent.
         *
         * A KNOWN COST, WRITTEN DOWN: when the write has begun, the client cannot say whether a
         * byte reached the socket or none did - a broken pipe and a partial flush look the same from
         * here - so that case is not retried and the send fails where a retry might have worked.
         * One visible failure is the price of never sending the same message twice. */
        val spent = android.os.SystemClock.elapsedRealtime() - attemptStartedAt
        val connected = HttpTiming.hadConnection()
        val reused = HttpTiming.wasReused()
        val wrote = HttpTiming.requestWriteStarted()
        /* safe only when nothing can have left the process: no connection at all (DNS/TCP/TLS), or a
           pooled socket that failed before the first write - the stale keep-alive case, which is
           common on a phone that changed networks and costs a visible failed send if it is not
           retried. Anything after the write began is "cannot tell", and cannot-tell does not retry. */
        /* A REUSED CONNECTION THAT FAILED IS RESENDABLE, WHATEVER THE WRITE LOOKED LIKE.
         *
         * The worker answers over HTTP/2 behind Cloudflare (measured: `HTTP/2 404`, `server:
         * cloudflare`, no `connection: close`), so the app keeps connections alive and the edge closes
         * the idle ones - a GOAWAY, a reset stream, a socket that was already gone. The next request
         * on that socket fails, and `requestWriteStarted` cannot tell a broken pipe from a partial
         * flush on a connection the server had already dropped: nothing was served, because nothing
         * could be. Refusing to resend there is what left a row in the outbox with no network event
         * to wake it (Send503WaitTest.theHoldEndsAndTheRowGoesOut, run 52959072702).
         *
         * The risk the old rule was guarding - a request that did reach the worker being sent twice -
         * is covered where it belongs: every send carries the row's own clientId and the worker
         * dedupes on it. What is left is the fresh connection whose write began, and that one still
         * does not retry. */
        val safeToResend = !connected || reused
        Trace.mark("http.retry " + absoluteUrl.substringAfter("://").substringBefore('?')
          + " attempt=" + (attempt + 1) + " after=" + spent + "ms conn=" + connected
          + " reused=" + reused + " wrote=" + wrote)
        if (!retry || attempt >= 1 || !safeToResend) throw WorkerException.Network(e)
        attempt++
      }
    }
  }

  /**
   * A JSON call against whichever base will serve it.
   *
   * The order is: the standby while it is the one answering, otherwise the primary. A primary that
   * refuses - the day's allowance gone (429), the governor's 503, a 5xx, or no connection - is
   * retried once against the standby with the identical request, and the standby then answers first
   * for [STANDBY_HOLD_MS] so the next calls do not spend a request discovering the same refusal.
   */
  private fun callJson(
    method: String,
    pathAndQuery: String,
    json: JSONObject? = null,
    auth: Boolean = true
  ): JSONObject {
    val held = standbyNow()
    if (held != null) {
      try {
        return callJsonOn(held, method, pathAndQuery, json, auth)
      } catch (t: Throwable) {
        if (!isRefusal(t)) throw t
        /* the standby is not serving either: stop preferring it and let the primary answer */
        standbyUntil = 0L
        com.devicehealth.app.Trace.mark("net.standby.refused")
      }
    }

    try {
      return callJsonOn(baseUrl, method, pathAndQuery, json, auth)
    } catch (t: Throwable) {
      val other = standby
      if (other != null && isRefusal(t)) {
        com.devicehealth.app.Trace.mark("net.primary.refused " + pathAndQuery.substringBefore('?'))
        val answer = callJsonOn(other, method, pathAndQuery, json, auth)
        standbyUntil = System.currentTimeMillis() + STANDBY_HOLD_MS
        com.devicehealth.app.Trace.mark("net.standby.answered " + pathAndQuery.substringBefore('?'))
        return answer
      }
      throw t
    }
  }

  /** One JSON call against one base: the 401 probe, then the body, then the refusal. */
  private fun callJsonOn(
    base: String,
    method: String,
    pathAndQuery: String,
    json: JSONObject? = null,
    auth: Boolean = true
  ): JSONObject {
    val absoluteUrl = base + pathAndQuery
    var answer = raw(method, absoluteUrl, json = json, auth = auth)

    if (answer.code == 401 && auth) {
      /* a live token means the call raced a token roll: the page retries once for the same reason */
      if (sessionAlive()) {
        Trace.mark("http.probe401 " + pathAndQuery.substringBefore('?'))
        answer = raw(method, absoluteUrl, json = json, auth = auth)
      }
      if (answer.code == 401) {
        val text = errorText(answer)
        tokens.clear()
        throw WorkerException.Unauthorized(text, sessionEnded = true)
      }
    }

    if (answer.code !in 200..299) throw httpError(answer)
    return parseObject(answer)
  }

  /**
   * The page's probe (`src/app.js` line 108): ask `/api/me` who we are. A refusal there means the
   * session is over; no network is not a sign-out, so a failed call counts as alive.
   */
  private fun sessionAlive(): Boolean {
    return try {
      raw("GET", url("/api/me"), retry = false).code != 401
    } catch (e: WorkerException.Network) {
      true
    } catch (e: WorkerException.NoToken) {
      false
    }
  }

  /** A non-2xx answer, with the worker's own error text when it sent one. */
  private fun httpError(answer: Answer): WorkerException {
    var message: String? = null
    var code: String? = null
    try {
      val o = JSONObject(answer.text)
      val text = o.optString("error", "")
      if (text.isNotBlank()) message = text
      val tag = o.optString("code", "")
      if (tag.isNotBlank()) code = tag
    } catch (e: Exception) {
      /* not JSON: a proxy error page, or the plain-text 401 of /api/media */
    }
    if (answer.code == 401) return WorkerException.Unauthorized(message, sessionEnded = true)
    val fallback = answer.text.take(200).trim()
    return WorkerException.Http(
      status = answer.code,
      serverMessage = message ?: if (fallback.isEmpty()) null else fallback,
      code = code,
      retryAfterSeconds = answer.retryAfterSeconds
    )
  }

  private fun errorText(answer: Answer): String? {
    return try {
      val text = JSONObject(answer.text).optString("error", "")
      if (text.isBlank()) null else text
    } catch (e: Exception) {
      null
    }
  }

  private fun parseObject(answer: Answer): JSONObject {
    val text = answer.text
    if (text.isBlank()) return JSONObject()
    return try {
      JSONObject(text)
    } catch (e: Exception) {
      throw WorkerException.Malformed("the answer is not JSON: " + text.take(200), e)
    }
  }

  /** `bytes 0-99/1234` -> (0, 99, 1234). Null for a full answer with no range. */
  private fun parseContentRange(header: String?): Triple<Long, Long, Long>? {
    if (header == null) return null
    val match = CONTENT_RANGE.find(header) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    val total = match.groupValues[3].toLongOrNull() ?: return null
    return Triple(start, end, total)
  }

  /** Which pieces the worker already holds, so a resumed upload does not send them again. */
  private fun landedParts(uploadId: String, parts: Int): Set<Int> {
    val out = HashSet<Int>()
    try {
      val o = callJson("GET", "/api/up/state?id=$uploadId&n=$parts")
      val have = o.optJSONArray("have") ?: return out
      for (i in 0 until have.length()) out.add(have.optInt(i, -1))
    } catch (e: Exception) {
      /* the state call is an optimisation: if it fails, every piece is simply sent again */
    }
    return out
  }

  /** Fills [buffer] from [input] until it is full or the file ends. Returns how many bytes landed. */
  private fun readFully(input: java.io.InputStream, buffer: ByteArray): Int {
    var filled = 0
    while (filled < buffer.size) {
      val read = input.read(buffer, filled, buffer.size - filled)
      if (read < 0) break
      filled += read
    }
    return filled
  }

  private fun url(pathAndQuery: String): String = baseUrl + pathAndQuery

  /* the block is a suspend lambda: every call inside it is a suspend call too, and the whole chain
     stays on the coroutine instead of blocking a thread (fetchSince -> thread is one of them) */
  private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

  companion object {

    /**
     * The worker this app talks to. `MainActivity.BASE` holds the same string and `WatchService`
     * carries it as its own fallback (line 100); it is repeated here because `MainActivity.BASE` is
     * package-private and this package cannot read it. The value the page writes into `ph`/`base`
     * wins over this one.
     */
    const val FALLBACK_BASE_URL = "https://phone-health-preview.studentmailmail28.workers.dev"

    /**
     * The standby worker's address, baked in at build time (`-PphStandby=...`), empty until the
     * second account is deployed. Empty is a working state: the phone then uses one base and
     * `/api/ping` can still hand it an address at runtime.
     */
    const val STANDBY_BASE = ""

    /** How long the standby answers first after the primary refused: ten minutes. */
    private const val STANDBY_HOLD_MS = 10L * 60L * 1000L

    /** `/api/thread` defaults to 200 and caps at 400 (`src/api.js` line 1029). */
    const val PAGE_SIZE = 400

    /** `CHUNK` in `src/api.js` line 24: the piece size the worker's own uploader uses. */
    const val DEFAULT_CHUNK = 2L * 1024L * 1024L

    private val JSON: MediaType = "application/json; charset=utf-8".toMediaType()
    private const val OCTET_STREAM = "application/octet-stream"
    private val CONTENT_RANGE = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+)")

    /**
     * HOW LONG A MEDIA GET MAY GO QUIET, NOT HOW LONG IT MAY TAKE.
     *
     * This was a whole-call ceiling of sixty seconds, and a whole-call ceiling is the wrong shape for
     * a file: the GET is the entire object with no resume, so the cap is really a speed requirement -
     * a 24 MB voice note at 3 Mbps needs about 64 seconds and failed every time, then the retry spent
     * another sixty. What a stuck download actually looks like is silence, so the ceiling is a READ
     * timeout: no bytes for this long is a failure, and bytes that keep arriving are allowed to take
     * as long as they take.
     */
    private const val MEDIA_READ_TIMEOUT_SECONDS = 45

    /**
     * The client every call uses. The read timeout is longer than the worker's 25-second long-poll
     * (`/api/wait`), and the call timeout is longer than a 24 MB upload on a slow link.
     */
    /** The one client this process uses: its pool and TLS sessions are the whole point. */
    private val SHARED_CLIENT: OkHttpClient by lazy { defaultClient() }

    fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(90, TimeUnit.SECONDS)
      .writeTimeout(90, TimeUnit.SECONDS)
      .callTimeout(180, TimeUnit.SECONDS)
      .retryOnConnectionFailure(false)
      /* OURS: every call says where its time went - dns, tcp, tls, the server's own wait, the body.
         One line per attempt, because "the send took eight seconds" is three different bugs. */
      .eventListenerFactory(HttpTiming.FACTORY)
      .build()

    /**
     * The origin every `/api/...` call uses: what the page wrote into `ph`/`base`, else the preview
     * origin above. Anything else that talks to this worker rather than the bridge takes its base
     * from here, so a move of the worker only has to be recorded in one place.
     */
    fun appBaseUrl(context: Context): String = PrefsTokenStore(context).baseUrl() ?: FALLBACK_BASE_URL

    /** The app's client: the token from `ph`, the base from `ph` or the fallback above. */
    fun forApp(context: Context): WorkerApi {
      val store = PrefsTokenStore(context)
      return HttpWorkerApi(store.baseUrl() ?: FALLBACK_BASE_URL, store)
    }
  }
}
