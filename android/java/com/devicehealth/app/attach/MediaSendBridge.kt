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

        val uploader = MediaPipeline.outgoing(context)
        val app = context.applicationContext

        for (item in media) {
            val kind = AttachmentKind.of(item.contentType, item.fileName)
            val attachment = OutgoingAttachment(
                kind = kind,
                mime = item.contentType ?: mimeOf(kind),
                name = item.fileName ?: nameOf(kind),
                size = item.size,
                durationMs = item.duration.takeIf { it > 0 },
                /* OURS: the quote the composer is showing, resolved to the worker's id by the caller. */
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
            }
        }

        return true
    }

    private fun readAll(context: Context, uri: Uri): ByteArray {
        return context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw AttachmentException(AttachmentException.Reason.STORE, "the picked file could not be read")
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

    /** the phone's language, and never a stack trace. */
    private fun reasonText(context: Context, reason: AttachmentException.Reason?): String {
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
