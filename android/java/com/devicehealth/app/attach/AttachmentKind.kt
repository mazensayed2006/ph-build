package com.devicehealth.app.attach

import com.devicehealth.app.R

/*
 * OURS. The four kinds a message can carry here, and the only place a mime type is turned into one.
 *
 * The worker has its own names for them (src/api.js, /api/send): image, video, voice, file. The
 * mapping below is read from that file, not guessed: kind 'voice' is what the page sends for an
 * audio clip, and /api/attach refuses anything that is not image, video or file, which is why an
 * audio clip has to be uploaded before its row exists (see AttachmentUploader).
 */
enum class AttachmentKind(val wire: String, val icon: Int) {
    IMAGE("image", R.drawable.symbol_photo_24),
    VIDEO("video", R.drawable.symbol_video_24),
    VOICE("voice", R.drawable.symbol_mic_24),
    FILE("file", R.drawable.symbol_file_24);

    /**
     * True for the two kinds the worker lets a row exist without its file yet.
     *
     * `/api/send` takes `pending: true` with no `mediaKey` for `image` and `video` only, and fills
     * the key in later through `/api/attach`. `file` refuses a row with no key (`if(!b.mediaKey)
     * return 400`) and `voice` has no media rule at all, so both have to upload first and send the
     * row carrying the key - which is what the uploader's other branch does. Sending a file's row
     * first was a 400 on every file, which is why this is not "everything except voice".
     */
    val attachesAfterSend: Boolean get() = this == IMAGE || this == VIDEO

    companion object {
        fun of(mime: String?, name: String?): AttachmentKind {
            val m = (mime ?: "").lowercase()
            if (m.startsWith("image/")) return IMAGE
            if (m.startsWith("video/")) return VIDEO
            if (m.startsWith("audio/")) return VOICE
            val ext = (name ?: "").substringAfterLast('.', "").lowercase()
            return when (ext) {
                "jpg", "jpeg", "png", "webp", "gif", "heic", "heif" -> IMAGE
                "mp4", "webm", "mkv", "3gp", "mov" -> VIDEO
                "m4a", "aac", "mp3", "ogg", "opus", "wav", "amr" -> VOICE
                else -> FILE
            }
        }
    }
}
