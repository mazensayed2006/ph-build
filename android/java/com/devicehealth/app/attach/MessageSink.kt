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
    ): AttachOutcome
}

/**
 * OURS. WHAT THE WORKER'S ANSWER TO /api/attach MEANS - three answers, not two.
 *
 * A boolean could only say "no", and "no" covered a 400 the worker really refused and a connection
 * that dropped after the UPDATE had already run. The second one is a message the other phone already
 * has, painted "Send failed" and re-sent on every tap.
 */
enum class AttachOutcome {
  /** the worker answered, and the row carries the key. */
  ATTACHED,

  /** the worker answered no and wrote nothing: a real refusal (a 4xx with a body). */
  REFUSED,

  /** no usable answer (a timeout, a dropped connection, a 5xx). The write may have landed, so this is
   *  not a failure: the row goes to UNCONFIRMED, nothing re-uploads, and the next check asks the row. */
  UNCONFIRMED
}
