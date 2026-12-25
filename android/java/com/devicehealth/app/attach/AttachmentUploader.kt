package com.devicehealth.app.attach

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import com.devicehealth.app.Trace

/*
 * OURS. The upload, in the order the worker expects it (src/api.js):
 *
 *   image / video : send the row pending -> seal -> upload -> /api/attach
 *   file / voice  : seal -> upload -> send the row carrying the key
 *
 * The row goes first for pictures and clips so the bubble exists while the bytes move and a failed
 * upload leaves a row that a retry can fill instead of a message that vanishes. A file and an audio
 * clip cannot take that order: `/api/send` refuses a `file` row with no `mediaKey`, and `/api/attach`
 * answers 400 for anything that is not image, video or file. See [AttachmentKind.attachesAfterSend].
 *
 * Everything runs on one background thread, so two files picked together go out one after the other
 * and their percentages never overtake each other.
 */
class AttachmentUploader(
    private val transport: AttachmentTransport,
    private val sink: MessageSink,
    private val cipher: AttachmentCipher,
    private val index: AttachmentSealIndex? = null,
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
) {

    private val live = HashMap<String, Job>()

    private class Job(val item: OutgoingAttachment, val listener: (UploadState) -> Unit) {
        @Volatile var cancelled = false
        @Volatile var messageId = 0L
    }

    fun send(item: OutgoingAttachment, listener: (UploadState) -> Unit) {
        val job = Job(item, listener)
        synchronized(live) { live[item.clientId] = job }
        emit(job, UploadState.State.WAITING)
        io.execute { run(job) }
    }

    /** re-runs the same file into the same row when there is one: nothing is duplicated. */
    fun retry(clientId: String) {
        val job = synchronized(live) { live[clientId] } ?: return
        if (job.cancelled) return
        emit(job, UploadState.State.WAITING)
        io.execute { run(job) }
    }

    fun cancel(clientId: String) {
        val job = synchronized(live) { live[clientId] } ?: return
        job.cancelled = true
        emit(job, UploadState.State.CANCELLED)
    }

    private fun run(job: Job) {
        val item = job.item
        try {
            if (item.size > MAX) throw AttachmentException(AttachmentException.Reason.TOO_BIG)
            val plain = item.read()
            if (plain.isEmpty()) throw AttachmentException(AttachmentException.Reason.EMPTY)
            /* the reason follows why there was no key: a session that ended is not a phone that was
               never linked, and the sentence he reads has to be the true one */
            val sealed = cipher.seal(plain) ?: throw AttachmentException(
                if (MediaPipeline.lastKeyFailure() == "unauthorized") AttachmentException.Reason.UNAUTHORIZED
                else AttachmentException.Reason.NO_KEY
            )
            check(job)

            if (item.kind.attachesAfterSend) {
                if (job.messageId == 0L) {
                    emit(job, UploadState.State.SENDING)
                    job.messageId = sink.sendPending(item.kind.wire, item.body, item.mime, item.size.toLong(),
                        item.durationMs, item.replyTo, item.clientId)
                }
                val key = upload(job, sealed, item)
                check(job)
                if (!sink.attach(job.messageId, key, item.mime, item.size.toLong(), item.durationMs)) {
                    throw AttachmentException(AttachmentException.Reason.SERVER, "attach")
                }
                index?.put(job.messageId,
                    MediaMeta(key, item.mime, item.size, sealed.algorithm, sealed.nonceB64(), sealed.plainSize))
            } else {
                val key = upload(job, sealed, item)
                check(job)
                emit(job, UploadState.State.SENDING)
                job.messageId = sink.sendWithMedia(item.kind.wire, key, item.mime, item.size.toLong(),
                    item.durationMs, item.body, item.clientId, item.replyTo)
                index?.put(job.messageId,
                    MediaMeta(key, item.mime, item.size, sealed.algorithm, sealed.nonceB64(), sealed.plainSize))
            }
            synchronized(live) { live.remove(item.clientId) }
            emit(job, UploadState.State.DONE)
        } catch (e: AttachmentException) {
            if (e.reason == AttachmentException.Reason.CANCELLED || job.cancelled) {
                emit(job, UploadState.State.CANCELLED)
            } else {
                fail(job, e.reason)
            }
        } catch (e: Throwable) {
            /* OURS: a failure that is not one of the named reasons still has to be nameable. This
               catch used to swallow the exception whole, so the sentence on the screen was the only
               trace a send left and the reason had to be guessed at from the outside - the voice
               note that failed on its own draft looked exactly like a network failure. */
            Trace.fail("media.send.fail", e)
            fail(job, AttachmentException.Reason.SERVER)
        }
    }

    private fun upload(job: Job, sealed: AttachmentSeal, item: OutgoingAttachment): String {
        emit(job, UploadState.State.UPLOADING)
        return transport.upload(sealed, item.mime, item.name, { sent, total ->
            emit(job, UploadState.State.UPLOADING, sent, total)
        }, { job.cancelled })
    }

    private fun check(job: Job) {
        if (job.cancelled) throw AttachmentException(AttachmentException.Reason.CANCELLED)
    }

    private fun fail(job: Job, reason: AttachmentException.Reason) {
        emit(job, UploadState.State.FAILED, reason = reason)
    }

    private fun emit(job: Job, state: UploadState.State, sent: Long = 0L, total: Long = 0L,
                     reason: AttachmentException.Reason? = null) {
        job.listener(UploadState(job.item.clientId, job.item.kind, state, sent, total, job.messageId, reason))
    }

    companion object {
        /** the worker's ceiling, src/api.js MAX_MEDIA. */
        /**
         * The worker's ceiling is 200 MB (`MAX_MEDIA`, src/api.js:33), but the file is read into
         * memory whole and sealed into a second array, so the phone's own limit is what a heap can
         * hold twice: 48 MB. A clip under it goes; a bigger one is refused with a reason instead of
         * dying of OOM halfway through the upload. Streaming the seal is the follow-up that lifts it.
         */
        const val MAX = 48L * 1024L * 1024L
    }
}
