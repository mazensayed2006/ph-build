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
        /** THE MEDIA KEY THIS JOB ALREADY HAS. Set the moment the worker stores the bytes, so no
         *  retry reads, seals or uploads them a second time: the worker already holds them, and a
         *  second upload is a duplicate the other phone has to carry. */
        @Volatile var key: String? = null
        /** the attach was answered: there is nothing left to do for this row. */
        @Volatile var attached = false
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

    /**
     * The retry on a failed attachment, addressed by the row it belongs to.
     *
     * [retry] is keyed by the file's client id, which nobody outside the uploader holds; the bubble
     * that says "failed" knows its message row and the Worker id in it. The job is still live while
     * the process is, and it carries the row id it was sending for, so that is the key this looks up.
     *
     * @return true when a live job for that row was found and re-run.
     */
    fun retryRow(workerId: Long): Boolean {
        if (workerId <= 0L) return false
        val job = synchronized(live) { live.values.firstOrNull { it.messageId == workerId } } ?: return false
        if (job.cancelled) return false
        retry(job.item.clientId)
        return true
    }

    fun cancel(clientId: String) {
        val job = synchronized(live) { live[clientId] } ?: return
        job.cancelled = true
        emit(job, UploadState.State.CANCELLED)
    }

    private fun run(job: Job) {
        val item = job.item
        try {
            if (item.size > MAX) {
                MediaDiag.step("send.size", "failed", "too-big", item.size, item.mime)
                throw AttachmentException(AttachmentException.Reason.TOO_BIG)
            }
            Trace.enter("media.send.read")
            val plain = try {
                item.read()
            } catch (e: AttachmentException) {
                MediaDiag.step("send.read", "failed", word(e.reason), item.size, item.mime)
                throw e
            } catch (t: Throwable) {
                MediaDiag.step("send.read", "failed", "throwable:" + t.javaClass.simpleName, item.size, item.mime)
                throw t
            } finally {
                /* closed on every path: a step left open would mis-time the next one on this thread */
                Trace.exit("media.send.read")
            }
            if (plain.isEmpty()) {
                MediaDiag.step("send.read", "failed", "empty", item.size, item.mime)
                throw AttachmentException(AttachmentException.Reason.EMPTY)
            }
            MediaDiag.step("send.read", "ok", "", plain.size.toLong(), item.mime)
            /* the reason follows why there was no key: a session that ended is not a phone that was
               never linked, and the sentence he reads has to be the true one */
            /* ONE MARK PER HOP, WITH ITS DURATION. "The voice note takes ages" could be the read,
               the seal (which derives the key and may make an HTTP call), the upload, the row or the
               attach, and the report could not tell them apart - so every hop is a timed step now and
               the next trace names the slow one in milliseconds. */
            Trace.enter("media.send.seal")
            /* OURS: sealed for this file's own row. The row's client id rides in the AAD, so the
               worker cannot hand these bytes to another message - see `MediaCipher`'s bound seal. */
            val sealed = cipher.seal(plain, AttachmentSeal.KIND_FILE, item.clientId)
            Trace.exit("media.send.seal")
            if (sealed == null) {
                MediaDiag.step("send.seal", "failed",
                    MediaPipeline.lastKeyFailure().ifEmpty { "no-key" }, plain.size.toLong(), item.mime)
                throw AttachmentException(
                    if (MediaPipeline.lastKeyFailure() == "unauthorized") AttachmentException.Reason.UNAUTHORIZED
                    else AttachmentException.Reason.NO_KEY
                )
            }
            MediaDiag.step("send.seal", "ok", sealed.algorithm, sealed.bytes.size.toLong(), item.mime)
            check(job)

            if (item.kind.attachesAfterSend) {
                if (job.messageId == 0L) {
                    emit(job, UploadState.State.SENDING)
                    job.messageId = try {
                        sink.sendPending(item.kind.wire, item.body, item.mime, item.size.toLong(),
                            item.durationMs, item.replyTo, item.clientId)
                    } catch (t: Throwable) {
                        MediaDiag.step("send.row", "failed", why(t), item.size, item.mime)
                        throw t
                    }
                    MediaDiag.step("send.row", "ok", "pending", item.size, item.mime, job.messageId)
                }
                val key = job.key ?: upload(job, sealed, item).also { job.key = it }
                check(job)
                when (sink.attach(job.messageId, key, item.mime, item.size.toLong(), item.durationMs)) {
                    AttachOutcome.REFUSED -> {
                        MediaDiag.step("send.attach", "failed", "refused", item.size, item.mime, job.messageId)
                        throw AttachmentException(AttachmentException.Reason.SERVER, "attach")
                    }
                    /* THE ONE THAT USED TO START THE LOOP. The row is not failed and nothing is
                       re-uploaded: the attempt stops here, the row says "not confirmed", and the next
                       check asks the row rather than sending the file again. */
                    AttachOutcome.UNCONFIRMED -> {
                        /* the row is on the worker - only its media key is unproven, and the word
                           says so, because "unconfirmed" alone reads as "the whole message" */
                        MediaDiag.step("send.attach", "unknown", "media-key-unconfirmed",
                            item.size, item.mime, job.messageId)
                        synchronized(live) { live.remove(item.clientId) }
                        emit(job, UploadState.State.UNCONFIRMED, reason = AttachmentException.Reason.UNCONFIRMED)
                        Trace.mark("media.send.unconfirmed")
                        return
                    }
                    AttachOutcome.ATTACHED -> {
                        job.attached = true
                        MediaDiag.step("send.attach", "ok", "", item.size, item.mime, job.messageId)
                        index?.put(job.messageId,
                            MediaMeta(key, item.mime, item.size, sealed.algorithm, sealed.nonceB64(), sealed.plainSize))
                    }
                }
                MediaDiag.step("send.index", if (index == null) "skipped" else "ok",
                    "", item.size, item.mime, job.messageId)
            } else {
                val key = job.key ?: upload(job, sealed, item).also { job.key = it }
                check(job)
                emit(job, UploadState.State.SENDING)
                job.messageId = try {
                    sink.sendWithMedia(item.kind.wire, key, item.mime, item.size.toLong(),
                        item.durationMs, item.body, item.clientId, item.replyTo)
                } catch (t: Throwable) {
                    MediaDiag.step("send.row", "failed", why(t), item.size, item.mime)
                    throw t
                }
                MediaDiag.step("send.row", "ok", "with-media", item.size, item.mime, job.messageId)
                index?.put(job.messageId,
                    MediaMeta(key, item.mime, item.size, sealed.algorithm, sealed.nonceB64(), sealed.plainSize))
                MediaDiag.step("send.index", if (index == null) "skipped" else "ok",
                    "", item.size, item.mime, job.messageId)
            }
            synchronized(live) { live.remove(item.clientId) }
            emit(job, UploadState.State.DONE)
            MediaDiag.step("send.done", "ok", "", item.size, item.mime, job.messageId)
        } catch (e: AttachmentException) {
            if (e.reason == AttachmentException.Reason.CANCELLED || job.cancelled) {
                MediaDiag.step("send", "skipped", "cancelled", item.size, item.mime, job.messageId)
                emit(job, UploadState.State.CANCELLED)
            } else {
                MediaDiag.step("send", "failed", word(e.reason), item.size, item.mime, job.messageId)
                fail(job, e.reason)
            }
        } catch (e: Throwable) {
            /* OURS: a failure that is not one of the named reasons still has to be nameable. This
               catch used to swallow the exception whole, so the sentence on the screen was the only
               trace a send left and the reason had to be guessed at from the outside - the voice
               note that failed on its own draft looked exactly like a network failure. */
            Trace.fail("media.send.fail", e)
            MediaDiag.step("send", "failed", "throwable:" + e.javaClass.simpleName,
                item.size, item.mime, job.messageId)
            fail(job, AttachmentException.Reason.SERVER)
        }
    }

    private fun upload(job: Job, sealed: AttachmentSeal, item: OutgoingAttachment): String {
        emit(job, UploadState.State.UPLOADING)
        return try {
            val key = transport.upload(sealed, item.mime, item.name, { sent, total ->
                emit(job, UploadState.State.UPLOADING, sent, total)
            }, { job.cancelled }, item.clientId)
            MediaDiag.step("send.upload", "ok", "", sealed.bytes.size.toLong(), item.mime, job.messageId)
            key
        } catch (e: AttachmentException) {
            MediaDiag.step("send.upload", "failed", word(e.reason),
                sealed.bytes.size.toLong(), item.mime, job.messageId)
            throw e
        } catch (t: Throwable) {
            MediaDiag.step("send.upload", "failed", "throwable:" + t.javaClass.simpleName,
                sealed.bytes.size.toLong(), item.mime, job.messageId)
            throw t
        }
    }

    /** the reason as one word the report can group on, never a sentence and never a message */
    private fun word(reason: AttachmentException.Reason?): String =
        if (reason == null) "unknown" else reason.name.lowercase()

    /** a throwable as one word: the worker's status when it has one, the class otherwise */
    private fun why(t: Throwable): String {
        val e = t as? AttachmentException
        if (e != null) return word(e.reason)
        val http = t as? com.devicehealth.app.net.WorkerException.Http
        if (http != null) return "http-" + http.status + (if (http.code.isNullOrEmpty()) "" else ":" + http.code)
        return "throwable:" + t.javaClass.simpleName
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
