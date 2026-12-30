package com.devicehealth.app.attach

/*
 * OURS. One file the person picked, on its way out.
 *
 * [read] is a lambda, not a byte array: the file is read when the upload starts and again on every
 * retry, so a retry after an hour still sends the file itself rather than a copy held in memory.
 */
class OutgoingAttachment(
    val kind: AttachmentKind,
    val mime: String,
    val name: String,
    val size: Long,
    val durationMs: Long? = null,
    val replyTo: Long? = null,
    /** the caption the picker carried, or null. It is the row's body, not a second message.
     *
     *  Sealed by the caller (`BodySeal`), so it reaches the worker as an `E4:` envelope like any
     *  other body. The row written on this phone keeps the plain text: that is what the bubble draws. */
    val body: String? = null,
    val clientId: String = "c" + System.currentTimeMillis().toString(36) + Integer.toHexString(name.hashCode()),
    val read: () -> ByteArray
)

/** what a screen draws for one outgoing file. */
class UploadState(
    val clientId: String,
    val kind: AttachmentKind,
    val state: State,
    val sent: Long = 0L,
    val total: Long = 0L,
    val messageId: Long = 0L,
    val reason: AttachmentException.Reason? = null
) {
    enum class State { WAITING, SENDING, UPLOADING, DONE, FAILED, CANCELLED, UNCONFIRMED }

    val percent: Int get() = if (total <= 0) 0 else ((sent * 100) / total).toInt().coerceIn(0, 100)

    /* UNCONFIRMED is a finished attempt, not a failure: the row exists, the file may be up, and the
       one thing nobody has is the answer. It stops here the way DONE does, so nothing rotates. */
    val finished: Boolean
      get() = state == State.DONE || state == State.CANCELLED || state == State.UNCONFIRMED

    val canRetry: Boolean get() = state == State.FAILED || state == State.UNCONFIRMED
}
