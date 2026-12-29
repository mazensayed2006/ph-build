package com.devicehealth.app.attach

import com.devicehealth.app.Trace
import com.devicehealth.app.net.MessageKind
import com.devicehealth.app.net.SendRequest
import com.devicehealth.app.net.WorkerApi
import com.devicehealth.app.net.WorkerException
import kotlinx.coroutines.runBlocking

/*
 * OURS. The two seams of the attachments package, filled in by the one worker client the app has.
 *
 * Nothing here speaks HTTP: `net/WorkerApi` owns the calls, the session token and the JSON, and this
 * file only turns the package's shapes into its own. That is why the pipeline could be written before
 * the client landed, and why there is no second opinion about what `/api/upload` or `/api/send` mean.
 *
 * The order the worker expects is not this file's: it is [AttachmentUploader]'s, and it is read from
 * `src/api.js` - a picture, a clip and a file send the row pending first and fill the key in after,
 * an audio clip uploads first because `/api/attach` refuses `voice`.
 */

/** Bytes up and down over the worker's own media endpoints. */
class ApiAttachmentTransport(private val api: WorkerApi) : AttachmentTransport {

    private companion object {
        /** past this the upload goes up in 2 MB pieces, which is where the page switches too. */
        const val CHUNKED_ABOVE = 8L * 1024L * 1024L
    }

    override fun upload(
        seal: AttachmentSeal,
        mime: String,
        name: String,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean,
        resumeKey: String?
    ): String {
        Trace.mark("media.upload")
        val bytes = seal.bytes
        MediaDiag.step("upload.start", "ok",
            if (bytes.size > CHUNKED_ABOVE) "chunked" else "single", bytes.size.toLong(), mime)
        if (bytes.isEmpty()) throw AttachmentException(AttachmentException.Reason.EMPTY)
        if (isCancelled()) throw AttachmentException(AttachmentException.Reason.CANCELLED)

        onProgress(0L, bytes.size.toLong())
        val ref = try {
            // main-thread-ok: AttachmentUploader runs upload() on its own single-thread io executor
            runBlocking {
                if (bytes.size > CHUNKED_ABOVE) {
                    /* the worker's own rule, from the page: one body up to 8 MB, pieces above it
                       (src/api.js uploadBlob). A single 40 MB POST from a phone is what it stopped
                       doing - one dropped request loses the whole file instead of one piece. */
                    val temp = java.io.File.createTempFile("ph-upload-", ".bin", null)
                    try {
                        temp.writeBytes(bytes)
                        api.upload(temp, mime, { sent, total -> onProgress(sent, total) }, resumeKey)
                    } finally {
                        temp.delete()
                    }
                } else {
                    api.upload(bytes, mime)
                }
            }
        } catch (e: Throwable) {
            Trace.mark("media.upload.failed")
            MediaDiag.step("upload", "failed", why(e), bytes.size.toLong(), mime)
            throw reasonOf(e)
        }
        onProgress(bytes.size.toLong(), bytes.size.toLong())
        Trace.mark("media.upload.done")
        MediaDiag.step("upload", "ok", "", bytes.size.toLong(), mime)
        return ref.key
    }

    override fun download(
        key: String,
        mime: String?,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ): AttachmentSeal {
        Trace.mark("media.download")
        /* OURS: the receive side's own number - how long the bytes took to arrive. The bubble cannot
           show a picture before they are here, so this is the first half of "a picture took ages". */
        val downloadStartedAt = android.os.SystemClock.elapsedRealtime()
        if (isCancelled()) throw AttachmentException(AttachmentException.Reason.CANCELLED)

        // main-thread-ok: WorkerMedia calls download() inside its own io.execute block
        /* ONE LINE FOR THE REQUEST AND ONE FOR ITS RESULT, ALWAYS. Fifty-six media GETs fired in a
           burst on his phone and not one of them left a result behind - no download, no
           receive.download, no success and no failure - so "hanging, queued, or failed" could not be
           answered from the trace at all. `media.get.start` goes in before the call and
           `media.get.ok` / `media.get.failed` after it, with the bytes or the reason. */
        Trace.mark("media.get.start " + key)
        val media = try {
            runBlocking { api.download(key, null) }
        } catch (e: Throwable) {
            Trace.mark("media.get.failed " + key + " " + e.javaClass.simpleName
                + (e.message?.let { ": " + it } ?: ""))
            Trace.mark("media.download.failed")
            MediaDiag.step("download", "failed", why(e), -1L, mime ?: "")
            throw reasonOf(e)
        }
        Trace.mark("media.get.ok " + key + " bytes=" + media.data.size)

        onProgress(media.data.size.toLong(), media.data.size.toLong())
        com.devicehealth.app.Perf.note("recv.download", android.os.SystemClock.elapsedRealtime() - downloadStartedAt, true)
        Trace.mark("media.download.done")
        MediaDiag.step("download", "ok", "", media.data.size.toLong(), mime ?: "")

        /* the metadata a stored file carries in its own first bytes: the page writes the envelope
           into the file, so nothing beside it is needed to open it */
        return AttachmentSeal.fromEnvelope(media.data)
    }

    /** the worker's own refusals, in the words a screen shows and a retry acts on. */
    private fun reasonOf(e: Throwable): AttachmentException {
        val message = e.message ?: ""
        /* THE STATUS FIELD, NOT A SUBSTRING OF THE SENTENCE. A missing file arrives as
           `WorkerException.Http(404, "Not found")`: the number is in the field and never in the
           message, so matching on the text put a file the worker does not hold in the same bucket
           as a server having a bad minute - and that row was downloaded again on every pass, for
           ever, which is the retry mark he kept seeing. */
        val status = (e as? WorkerException.Http)?.status ?: 0
        val reason = when {
            status == 404 || status == 410 -> AttachmentException.Reason.GONE
            status == 401 || status == 403 || message.contains("401") || message.contains("unauthorized", true) ->
                AttachmentException.Reason.UNAUTHORIZED
            status == 413 || message.contains("413") || message.contains("too big", true) ||
                message.contains("size", true) -> AttachmentException.Reason.TOO_BIG
            message.contains("part", true) -> AttachmentException.Reason.PART
            else -> AttachmentException.Reason.SERVER
        }
        return AttachmentException(reason, message, e)
    }
}

/** The row, and the key that fills it in, over `POST /api/send` and `POST /api/attach`. */
class ApiMessageSink(private val api: WorkerApi) : MessageSink {

    /**
     * OURS: why a send was refused, in the one place that can see the answer.
     *
     * A refused `/api/send` shows the person "the file was not sent, try again" and leaves nothing
     * behind: the upload already succeeded, so the diag table shows an upload with no row, and the
     * reason is in a response nobody kept. One row per refusal, with the worker's own status and
     * code, so the next one is answered from the server instead of guessed at.
     */
    private fun noteRefused(kind: String, t: Throwable) {
        val status = (t as? WorkerException.Http)?.status ?: 0
        val code = (t as? WorkerException.Http)?.code ?: ""
        val unauthorized = t is WorkerException.Unauthorized
        try {
            Thread({
                try {
                    val note = org.json.JSONObject()
                        .put("kind", kind)
                        .put("status", status)
                        .put("code", code)
                        .put("unauthorized", unauthorized)
                        .put("why", t.message ?: "")
                    // main-thread-ok: inside the thread started just above, never the UI
                    kotlinx.coroutines.runBlocking { api.diagClient("media-send", "refused", note) }
                } catch (e: Throwable) {
                    /* a diagnostic never costs the report */
                }
            }, "media-send").start()
        } catch (e: Throwable) {
            /* nothing to add */
        }
    }

    override fun sendPending(
        kind: String,
        body: String?,
        mediaType: String?,
        mediaSize: Long?,
        durationMs: Long?,
        replyTo: Long?,
        clientId: String
    ): Long {
        // main-thread-ok: AttachmentUploader.run() calls sendPending on its single-thread io executor
        Trace.mark("media.sink.pending")
        return try {
            val id = runBlocking {
                api.send(
                    SendRequest(
                        kind = MessageKind.of(kind),
                        body = body,
                        clientId = clientId,
                        replyTo = replyTo,
                        mediaType = mediaType,
                        mediaSize = mediaSize,
                        durationMs = durationMs,
                        pending = true
                    )
                ).message.id
            }
            MediaDiag.step("row", "ok", "pending", mediaSize ?: -1L, mediaType ?: "", id)
            id
        } catch (t: Throwable) {
            noteRefused(kind, t)
            MediaDiag.step("row", "failed", why(t), mediaSize ?: -1L, mediaType ?: "")
            throw t
        }
    }

    override fun sendWithMedia(
        kind: String,
        mediaKey: String,
        mediaType: String?,
        mediaSize: Long?,
        durationMs: Long?,
        body: String?,
        clientId: String,
        replyTo: Long?
    ): Long {
        // main-thread-ok: AttachmentUploader.run() calls sendWithMedia on its single-thread io executor
        Trace.mark("media.sink.with-media")
        return try {
            val id = runBlocking {
                api.send(
                    SendRequest(
                        kind = MessageKind.of(kind),
                        body = body,
                        clientId = clientId,
                        replyTo = replyTo,
                        mediaKey = mediaKey,
                        mediaType = mediaType,
                        mediaSize = mediaSize,
                        durationMs = durationMs
                    )
                ).message.id
            }
            MediaDiag.step("row", "ok", "with-media", mediaSize ?: -1L, mediaType ?: "", id)
            id
        } catch (t: Throwable) {
            noteRefused(kind, t)
            MediaDiag.step("row", "failed", why(t), mediaSize ?: -1L, mediaType ?: "")
            throw t
        }
    }

    override fun attach(
        messageId: Long,
        mediaKey: String,
        mediaType: String?,
        mediaSize: Long?,
        durationMs: Long?
    ): AttachOutcome {
        Trace.mark("media.sink.attach")
        // main-thread-ok: AttachmentUploader.run() calls attach on its single-thread io executor
        return try {
            runBlocking {
                api.attach(messageId, mediaKey, mediaType ?: "", mediaSize ?: 0L)
            }
            MediaDiag.step("attach", "ok", "", mediaSize ?: -1L, mediaType ?: "", messageId)
            AttachOutcome.ATTACHED
        } catch (e: Throwable) {
            /* THE ANSWER IS NOT THE WRITE. A 4xx with a body is a refusal: the worker looked at the
               row and said no, and nothing was written. Anything else - a timeout, a dropped
               connection, a 5xx - may have run the UPDATE and lost the answer on the way back, which
               is a message the other phone already has. That is why this used to paint "Send failed"
               over a delivered picture and start the retry loop. */
            val status = (e as? WorkerException.Http)?.status ?: 0
            val refused = status in 400..499 && status != 408 && status != 429
            Trace.mark("media.sink.attach.failed status=" + status)
            MediaDiag.step("attach", if (refused) "failed" else "unknown", why(e),
                mediaSize ?: -1L, mediaType ?: "", messageId)
            if (refused) return AttachOutcome.REFUSED
            /* ASK THE ROW ITSELF, ONCE, BEFORE FAILING IT. */
            val landed: Boolean? = try {
                val held = runBlocking { api.rowMediaKey(messageId) }
                !held.isNullOrEmpty()
            } catch (t: Throwable) {
                Trace.mark("media.sink.attach.verify-failed " + t.javaClass.simpleName)
                null
            }
            MediaDiag.step("attach.verify", if (landed == true) "ok" else "unknown",
                if (landed == null) "no-answer" else if (landed) "key-present" else "key-absent",
                mediaSize ?: -1L, mediaType ?: "", messageId)
            if (landed == true) AttachOutcome.ATTACHED else AttachOutcome.UNCONFIRMED
        }
    }
}

/** OURS: the reason as one word the report can group on - never a sentence, never a body. */
private fun why(t: Throwable): String {
    val e = t as? AttachmentException
    if (e != null) return e.reason.name.lowercase()
    val http = t as? WorkerException.Http
    if (http != null) {
      /* THE WORKER'S OWN WORDS, WHEN IT SENDS NONE OF ITS OWN CODE. A photo that will not attach
         reported "http-400" and nothing else: the worker's `/api/attach` answers `400 bad attach` or
         `400 not media` in its `error` field, and neither reached the trace, so the next run could
         only repeat the number. The message is the worker's, not the person's, and it is the one
         thing that names which of its two refusals happened. */
      val said = (http.serverMessage ?: "").trim().replace(' ', '-').take(40)
      val code = if (!http.code.isNullOrEmpty()) ":" + http.code else if (said.isNotEmpty()) ":" + said else ""
      return "http-" + http.status + code
    }
    if (t is WorkerException.Unauthorized) return "unauthorized"
    return "throwable:" + t.javaClass.simpleName
}
