package com.devicehealth.app.attach

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.devicehealth.app.Trace
import com.devicehealth.app.chat.CaptionSeal
import com.devicehealth.app.chat.ChatPeer
import com.devicehealth.app.chat.MediaOutbox
import org.thoughtcrime.securesms.mediasend.MediaSendActivityResult
import java.util.Locale

/*
 * OURS. Where the conversation's attach button lands, once the picker has answered.
 *
 * The ported conversation sends its media through Signal's own pipeline: slides, an upload job, a
 * CDN and a Signal server. This app has none of those - it has one Worker, one peer, and files that
 * are sealed on the phone before they leave it. So the picked media is taken here instead:
 *
 * - one [OutgoingAttachment] per picked file, with the picker's caption as the message body;
 * - read lazily from the picker's uri, so a retry after an hour still sends the file itself;
 * - handed to [AttachmentUploader], which owns the order the Worker expects (row pending first for a
 *   picture, a clip or a file; upload first for a voice note, because /api/attach refuses `voice`).
 *
 * A `false` answer means "this was not media for our path" and their own code runs unchanged, which
 * is what a pre-upload result and an empty selection are.
 *
 * Every state the uploader reports is written into Trace, and a failure is shown once, in the
 * phone's language, because a picked picture that vanishes without a word is the worst answer.
 */
object MediaSendBridge {

    /** @return true when this media was taken over and their pipeline must not run. */
    fun send(context: Context, result: MediaSendActivityResult, replyTo: Long? = null): Boolean {
        /* OURS: what the bridge was handed. With `pick.result` and `media.deliver` this is the whole
           chain in three lines: how many were picked, how many survived the editor, how many this
           was asked to send. */
        try {
            com.devicehealth.app.Trace.mark("media.bridge n=" + result.nonUploadedMedia.size)
        } catch (t: Throwable) {
        }
        /* OURS: the two ways out of here used to be silent, and they are the only drops left before
           `media.send` is written - so a clip that "was not sent" left no row anywhere at all.

           `isPushPreUpload` means their pipeline already pushed the file to their own CDN, which
           this app has no account with: returning false sent the clip down a path with nowhere to
           go. If the result still carries the picked media, our path takes it - the file is read
           from the picker's own uri and sealed here, so it does not depend on their upload at all.
           Only a result with nothing in it is really not ours. */
        if (result.isPushPreUpload) {
            if (result.nonUploadedMedia.isEmpty()) {
                /* OURS: this exit used to leave NO trace mark and NO words on the screen - the only
                   two hops in this file that were invisible from the phone. A picked picture that
                   vanishes with nothing written anywhere is the worst answer the app can give, so it
                   is marked here and said out loud below. */
                Trace.mark("media.send.skipped-pre-upload-empty")
                MediaDiag.step("send", "skipped", "pre-upload-empty")
                fail(app0(context), AttachmentException.Reason.STORE)
                return false
            }
            MediaDiag.step("send", "ok", "pre-upload-taken:" + result.nonUploadedMedia.size)
        }
        val media = result.nonUploadedMedia
        if (media.isEmpty()) {
            /* OURS: the same silence, and the likelier of the two: a result that carries no media at
               all (the picker handed back nothing to send) returned here without a mark and without a
               word, so the picture disappeared with no row, no upload and nothing in any log the
               person can reach. */
            Trace.mark("media.send.skipped-no-media")
            MediaDiag.step("send", "skipped", "no-media")
            fail(app0(context), AttachmentException.Reason.STORE)
            return false
        }

        Trace.mark("media.send")
        MediaDiag.step("send", "ok", "picked:" + media.size)

        /* Off the main thread before anything else happens: building the worker client, reading the
           picked file, sealing it and uploading it are all work a frame cannot wait for. The chat
           keeps drawing while the file goes, and the uploader reports every state back. */
        val app = context.applicationContext
        val work = Runnable {
            try {
                val uploader = MediaPipeline.outgoing(app)
                for (item in media) {
                    val kind = AttachmentKind.of(item.contentType, item.fileName)
                    val mime = item.contentType ?: mimeOf(kind)
                    val name = item.fileName ?: nameOf(kind)
                    /* OURS: the words go sealed, the way a typed message's do. The row on this
                       phone keeps them as typed, the wire gets the envelope, and a phone that
                       cannot seal refuses the send rather than putting them up in the clear. */
                    val caption = when (val answer = CaptionSeal.of(app, result.body)) {
                        is CaptionSeal.Answer.Both -> answer
                        CaptionSeal.Answer.Unsealable -> {
                            Trace.mark("media.caption.no-key")
                            MediaDiag.step("caption", "failed", "no-key")
                            fail(app, AttachmentException.Reason.NO_KEY)
                            return@Runnable
                        }
                        CaptionSeal.Answer.None -> null
                    }

                    /* OURS: the row first, the way a typed message has one.

                       A file that failed to send used to leave nothing on the screen at all - no
                       pending row, no failed row - because the media path wrote its first row on the
                       worker. This puts the bubble in the thread before a byte goes up: the picture
                       he picked, at "sending", and if it does not go, a row that says so. Null when
                       the store refuses it, and then the send goes ahead exactly as it did before. */
                    val threadId = ChatPeer.threadId()
                    val localId = if (threadId != null) {
                        MediaOutbox.insert(app, threadId, item.uri, kind, mime, name, item.size, caption?.local)
                    } else {
                        null
                    }
                    /* OURS: whether the bubble exists at all, written where it can be read back.
                       "I sent a picture and nothing appeared" has two very different causes - the row
                       was never written, or it was written and the bubble drew nothing - and from the
                       phone they look the same. One diag row names which. */
                    noteLocalRow(app, threadId, localId, kind.wire, mime, item.size)

                    val attachment = OutgoingAttachment(
                        kind = kind,
                        mime = mime,
                        name = name,
                        size = item.size,
                        durationMs = item.duration.takeIf { it > 0 },
                        replyTo = replyTo,
                        body = caption?.wire,
                        clientId = if (localId != null) MediaOutbox.clientIdFor(localId) else
                            "c" + System.currentTimeMillis().toString(36) + Integer.toHexString(name.hashCode()),
                        read = { readAll(app, item.uri) }
                    )

                    /* the worker id arrives on the first state that carries one; the row gets its
                       guid then, so the sync's echo of this message cannot become a second row */
                    val marked = java.util.concurrent.atomic.AtomicBoolean(false)

                    uploader.send(attachment) { state ->
                        Trace.mark("media.send." + state.state.name.lowercase(Locale.US))
                        /* THE CONTROLS OVER THE PICTURE FOLLOW THE UPLOAD, NOT THE FAILURE. Until this
                           line, the row stayed DONE for the whole send, so Signal's transfer bar had
                           nothing to draw and only appeared once the row had failed. */
                        if (localId != null) MediaOutbox.markTransfer(localId, state.state)
                        /* AND THE NUMBER, NOT ONLY THE SPINNER. Signal's transfer control reads its
                           percentage from `PartProgressEvent` on the app's bus, keyed by the attachment
                           object it is already drawing. Our uploader knows sent/total at every chunk,
                           so the same event is published here and the bar shows real bytes instead of
                           an indeterminate "Processing...". */
                        if (localId != null &&
                            (state.state == UploadState.State.UPLOADING ||
                             state.state == UploadState.State.WAITING ||
                             state.state == UploadState.State.SENDING)) {
                            MediaOutbox.publishProgress(localId, state.sent, state.total)
                        }
                        /* one row per state change, not per progress tick: the bytes of a 20 MB clip
                           arrive in a hundred updates and a hundred identical rows help nobody */
                        if (state.state != UploadState.State.UPLOADING) {
                            MediaDiag.step("send.state", "ok", state.state.name.lowercase(Locale.US),
                                -1L, mime, state.messageId)
                        }
                        if (localId != null && state.messageId > 0L && marked.compareAndSet(false, true)) {
                            MediaOutbox.rememberWorkerId(localId, state.messageId)
                        }
                        if (state.state == UploadState.State.DONE && localId != null) {
                            MediaOutbox.markSent(localId)
                        }
                        if (state.state == UploadState.State.UNCONFIRMED) {
                            /* delivered-but-unconfirmed: the worker may hold the row and the file. Not
                               a failure, and not a normal sent either - see MediaOutbox.markUnconfirmed. */
                            if (localId != null) MediaOutbox.markUnconfirmed(localId)
                        }
                        if (state.state == UploadState.State.FAILED) {
                            if (localId != null) MediaOutbox.markFailed(localId)
                            Handler(Looper.getMainLooper()).post {
                                Toast.makeText(app, reasonText(app, state.reason), Toast.LENGTH_LONG).show()
                            }
                        }
                        if (state.state == UploadState.State.CANCELLED && localId != null) {
                            /* the person backed out: the row must not keep claiming to send */
                            MediaOutbox.markFailed(localId)
                        }
                        if (state.state == UploadState.State.DONE) {
                            /* OURS: the row is already in the thread - it went in before the upload -
                               but the worker's copy is what carries the delivery marks and the key,
                               and the sync is what reconciles the two. One pass now, on the thread
                               that just finished the upload, instead of waiting for the next poll. */
                            Trace.mark("media.send.sync")
                            com.devicehealth.app.chat.ChatSync.syncNow(app)
                        }
                    }
                }
            } catch (t: Throwable) {
                /* a send that could not even start must say so, and must not take the chat with it */
                Trace.mark("media.send.failed")
                MediaDiag.step("send", "failed", t.javaClass.simpleName)
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(app, reasonText(app, null), Toast.LENGTH_LONG).show()
                }
            }
        }
        Thread(work, "media-send").start()

        return true
    }

    /**
     * The bytes of a picked file, whichever way the picker named it.
     *
     * The picker copies the chosen item into this app's own cache and the media-send screen wraps
     * that path as a `file://` uri. `ContentResolver.openInputStream` answers only for `content://`:
     * for a `file://` uri it throws `FileNotFoundException: No content provider`, which is what made
     * every send fail here before anything reached the worker. [MediaBytes] is the one place that
     * knows all three schemes the app hands this path - the file, the blob, and the provider's.
     */
    private fun readAll(context: Context, uri: Uri): ByteArray {
        return try {
            MediaBytes.read(context, uri)
        } catch (e: AttachmentException) {
            throw e
        } catch (t: Throwable) {
            throw AttachmentException(AttachmentException.Reason.STORE, "the picked file could not be read", t)
        }
    }

    private fun mimeOf(kind: AttachmentKind): String = when (kind) {
        AttachmentKind.IMAGE -> "image/jpeg"
        AttachmentKind.VIDEO -> "video/mp4"
        AttachmentKind.VOICE -> "audio/aac"
        AttachmentKind.FILE -> "application/octet-stream"
    }

    private fun nameOf(kind: AttachmentKind): String = when (kind) {
        AttachmentKind.IMAGE -> "photo.jpg"
        AttachmentKind.VIDEO -> "video.mp4"
        AttachmentKind.VOICE -> "voice.m4a"
        AttachmentKind.FILE -> "file"
    }

    /** the application context, for the two exits that run before the send's own is taken */
    private fun app0(context: Context): Context = context.applicationContext

    /** one row in the worker diag table: did the local bubble get written, and with what */
    private fun noteLocalRow(
        app: android.content.Context,
        threadId: Long?,
        localId: Long?,
        kind: String,
        mime: String,
        size: Long
    ) {
        val state = when {
            threadId == null -> "no-thread"
            localId == null -> "insert-failed"
            else -> "inserted"
        }
        try {
            Thread({
                try {
                    val api = com.devicehealth.app.net.HttpWorkerApi.forApp(app)
                    // main-thread-ok: inside the thread started just above, never the UI
                    kotlinx.coroutines.runBlocking {
                        api.diagClient("media-local", state, org.json.JSONObject()
                            .put("kind", kind)
                            .put("mime", mime)
                            .put("size", size)
                            .put("thread", threadId ?: -1L)
                            .put("row", localId ?: -1L))
                    }
                } catch (t: Throwable) {
                    /* a diagnostic never costs the send */
                }
            }, "media-local").start()
        } catch (t: Throwable) {
            /* nothing to add */
        }
    }

    /**
     * Says, once and in the phone's language, that a file did not go.
     *
     * Public because the composer's own file button ([com.devicehealth.app.chat.ComposerSend]) sends
     * through the same uploader and must fail the same way: a picked file that vanishes without a
     * word is the worst answer there is.
     */
    fun fail(context: Context, reason: AttachmentException.Reason?) {
        val app = context.applicationContext
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(app, reasonText(app, reason), Toast.LENGTH_LONG).show()
        }
    }

    /** the phone's language, and never a stack trace. Public so the voice note's failure says the same. */
    fun reasonText(context: Context, reason: AttachmentException.Reason?): String {
        val arabic = Locale.getDefault().language.startsWith("ar")
        return when (reason) {
            AttachmentException.Reason.NO_KEY ->
                /* not a technical fault of this file: there is no conversation key yet, and the
                   honest sentence says who is missing - the other phone's key has not arrived. */
                if (arabic) "التليفون التاني لسه ما ظبطش، فالمفتاح مش جاهز. افتح التطبيق عليه مرة وبعدين ابعت تاني"
                else "The other phone has not set up yet, so there is no key. Open the app on it once, then send again"
            AttachmentException.Reason.TOO_BIG ->
                if (arabic) "الملف أكبر من المسموح" else "The file is too big"
            AttachmentException.Reason.UNAUTHORIZED ->
                if (arabic) "الجلسة انتهت، سجّل الدخول تاني" else "The session ended, sign in again"
            AttachmentException.Reason.OFFLINE ->
                if (arabic) "مفيش اتصال" else "No connection"
            else ->
                if (arabic) "الملف ما اتبعتش، جرّب تاني" else "The file was not sent, try again"
        }
    }
}
