package com.devicehealth.app.attach

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.devicehealth.app.Trace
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
        if (result.isPushPreUpload) return false
        val media = result.nonUploadedMedia
        if (media.isEmpty()) return false

        Trace.mark("media.send")

        /* Off the main thread before anything else happens: building the worker client, reading the
           picked file, sealing it and uploading it are all work a frame cannot wait for. The chat
           keeps drawing while the file goes, and the uploader reports every state back. */
        val app = context.applicationContext
        val work = Runnable {
            try {
                val uploader = MediaPipeline.outgoing(app)
                for (item in media) {
                    val kind = AttachmentKind.of(item.contentType, item.fileName)
                    val attachment = OutgoingAttachment(
                        kind = kind,
                        mime = item.contentType ?: mimeOf(kind),
                        name = item.fileName ?: nameOf(kind),
                        size = item.size,
                        durationMs = item.duration.takeIf { it > 0 },
                        replyTo = replyTo,
                        body = result.body.takeIf { it.isNotBlank() },
                        read = { readAll(app, item.uri) }
                    )

                    uploader.send(attachment) { state ->
                        Trace.mark("media.send." + state.state.name.lowercase(Locale.US))
                        if (state.state == UploadState.State.FAILED) {
                            Handler(Looper.getMainLooper()).post {
                                Toast.makeText(app, reasonText(app, state.reason), Toast.LENGTH_LONG).show()
                            }
                        }
                        if (state.state == UploadState.State.DONE) {
                            /* OURS: a picture, a clip and a voice note have no local row of their
                               own - unlike a typed message, which `TextSendBridge` puts in the outbox
                               before it sends - so the bubble can only appear once the sync has read
                               the row back, and the row is only complete after the attach. Waiting
                               for the next poll leaves the person looking at nothing for up to five
                               seconds after a file that already went; this asks once, now, on the
                               thread that just finished the upload. */
                            Trace.mark("media.send.sync")
                            com.devicehealth.app.chat.ChatSync.syncNow(app)
                        }
                    }
                }
            } catch (t: Throwable) {
                /* a send that could not even start must say so, and must not take the chat with it */
                Trace.mark("media.send.failed")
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
                if (arabic) "الطرف التاني لسه ما ربطش، فالمفتاح مش جاهز والملف ما اتبعتش"
                else "The other phone is not linked yet, so there is no key and the file was not sent"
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
