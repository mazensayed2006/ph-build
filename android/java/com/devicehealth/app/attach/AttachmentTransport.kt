package com.devicehealth.app.attach

/*
 * OURS. The seam the worker client sits behind.
 *
 * net/WorkerApi.kt implements this and nothing in this package speaks HTTP itself; the default
 * implementation (WorkerAttachmentTransport) is here only so the pipeline can be built and exercised
 * before that file lands, and it talks to the same endpoints src/api.js declares.
 *
 * What crosses this interface is ciphertext and its metadata, never a plaintext and never a key.
 * The message row is not this interface's job either (see MessageSink).
 */
interface AttachmentTransport {

    /** uploads [seal] and returns the media key the worker stored it under ("m/...."). */
    fun upload(
        seal: AttachmentSeal,
        mime: String,
        name: String,
        onProgress: (sent: Long, total: Long) -> Unit,
        isCancelled: () -> Boolean,
        /** per-message key so a retry carries on from the pieces the worker already holds */
        resumeKey: String? = null
    ): String

    /** reads one stored file back as ciphertext, with the metadata that opens it. */
    fun download(
        key: String,
        mime: String?,
        onProgress: (got: Long, total: Long) -> Unit,
        isCancelled: () -> Boolean
    ): AttachmentSeal
}

/** what went wrong, in words a screen can show and a retry can act on. */
class AttachmentException(val reason: Reason, message: String? = null, cause: Throwable? = null) :
    Exception(message ?: reason.name.lowercase(), cause) {
    enum class Reason {
        EMPTY,           // nothing to send
        TOO_BIG,         // over the worker's 24 MB ceiling
        NO_KEY,          // the cipher refused: a file never leaves unsealed
        OFFLINE,         // no answer at all
        UNAUTHORIZED,    // 401: the session is gone
        SERVER,          // any other non-2xx
        GONE,            // 404: the worker does not hold this file and never will
        PART,            // a piece of a chunked upload never landed
        CANCELLED,       // the person stopped it
        STORE,           // the phone could not write or read the local copy
        UNCONFIRMED      // the ROW is on the worker; the MEDIA KEY on it is what nobody confirmed
    }
}

internal fun reasonFor(status: Int): AttachmentException.Reason = when (status) {
    401, 403 -> AttachmentException.Reason.UNAUTHORIZED
    404, 410 -> AttachmentException.Reason.GONE
    413 -> AttachmentException.Reason.TOO_BIG
    else -> AttachmentException.Reason.SERVER
}
