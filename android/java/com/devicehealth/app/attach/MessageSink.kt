package com.devicehealth.app.attach

/*
 * OURS. The seam the send path sits behind.
 *
 * The send path owns /api/send and /api/attach; this package owns the bytes. The order the worker
 * expects is in src/api.js and is not negotiable:
 *
 *   image, video, file : sendPending(...) -> upload -> attach(...)      (the row exists first,
 *                        the bubble shows the transfer, the key fills the row in)
 *   voice              : upload -> sendWithMedia(...)                   (/api/attach rejects 'voice')
 */
interface MessageSink {

    /** POST /api/send with pending=true: the row and its bubble, no file yet. Returns the row id. */
    fun sendPending(
        kind: String,
        body: String?,
        mediaType: String?,
        mediaSize: Long?,
        durationMs: Long?,
        replyTo: Long?,
        clientId: String
    ): Long

    /** POST /api/send carrying the key already: the only order an audio clip can take. */
    fun sendWithMedia(
        kind: String,
        mediaKey: String,
        mediaType: String?,
        mediaSize: Long?,
        durationMs: Long?,
        body: String?,
        clientId: String,
        replyTo: Long?
    ): Long

    /** POST /api/attach: fills the key into the row that is already in the conversation. */
    fun attach(
        messageId: Long,
        mediaKey: String,
        mediaType: String?,
        mediaSize: Long?,
        durationMs: Long?
    ): Boolean
}
