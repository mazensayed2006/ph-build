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
        isCancelled: () -> Boolean
    ): String {
        Trace.mark("media.upload")
        val bytes = seal.bytes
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
                        api.upload(temp, mime) { sent, total -> onProgress(sent, total) }
                    } finally {
                        temp.delete()
                    }
                } else {
                    api.upload(bytes, mime)
                }
            }
        } catch (e: Throwable) {
            Trace.mark("media.upload.failed")
            throw reasonOf(e)
        }
        onProgress(bytes.size.toLong(), bytes.size.toLong())
        Trace.mark("media.upload.done")
        return ref.key
    }

    override fun download(
        key: String,
        mime: String?,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ): AttachmentSeal {
        Trace.mark("media.download")
        if (isCancelled()) throw AttachmentException(AttachmentException.Reason.CANCELLED)

        // main-thread-ok: AttachmentDownloader and WorkerMedia both call download() inside their own io.execute block
        val media = try {
            runBlocking { api.download(key, null) }
        } catch (e: Throwable) {
            Trace.mark("media.download.failed")
            throw reasonOf(e)
        }

        onProgress(media.data.size.toLong(), media.data.size.toLong())
        Trace.mark("media.download.done")

        /* the metadata a stored file carries in its own first bytes: the page writes the envelope
           into the file, so nothing beside it is needed to open it */
        return AttachmentSeal.fromEnvelope(media.data)
    }

    /** the worker's own refusals, in the words a screen shows and a retry acts on. */
    private fun reasonOf(e: Throwable): AttachmentException {
        val message = e.message ?: ""
        val reason = when {
            message.contains("401") || message.contains("unauthorized", true) ->
                AttachmentException.Reason.UNAUTHORIZED
            message.contains("413") || message.contains("too big", true) ||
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
            runBlocking {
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
        } catch (t: Throwable) {
            noteRefused(kind, t)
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
        return runBlocking {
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
    }

    override fun attach(
        messageId: Long,
        mediaKey: String,
        mediaType: String?,
        mediaSize: Long?,
        durationMs: Long?
    ): Boolean {
        Trace.mark("media.sink.attach")
        // main-thread-ok: AttachmentUploader.run() calls attach on its single-thread io executor
        return try {
            runBlocking {
                api.attach(messageId, mediaKey, mediaType ?: "", mediaSize ?: 0L)
            }
            true
        } catch (e: Throwable) {
            Trace.mark("media.sink.attach.failed")
            false
        }
    }
}
