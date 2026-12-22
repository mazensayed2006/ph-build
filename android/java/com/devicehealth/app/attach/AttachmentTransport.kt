package com.devicehealth.app.attach

/*
 * OURS. The seam the worker client sits behind.
 *
 * net/WorkerApi.kt implements this and nothing in this package speaks HTTP itself; the default
 * implementation (WorkerAttachmentTransport) is here only so the pipeline can be built and exercised
 * before that file lands, and it talks to the same endpoints src/api.js declares.
 *
 * Bytes in, bytes out: sealing and opening are not this interface's job (see AttachmentCipher), and
 * neither is the message row (see MessageSink).
 */
interface AttachmentTransport {

    /** uploads [bytes] and returns the media key the worker stored them under ("m/...."). */
    fun upload(
        bytes: ByteArray,
        mime: String,
        name: String,
        onProgress: (sent: Long, total: Long) -> Unit,
        isCancelled: () -> Boolean
    ): String

    /** reads one stored file back. */
    fun download(
        key: String,
        mime: String?,
        onProgress: (got: Long, total: Long) -> Unit,
        isCancelled: () -> Boolean
    ): ByteArray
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
        PART,            // a piece of a chunked upload never landed
        CANCELLED,       // the person stopped it
        STORE            // the phone could not write or read the local copy
    }
}

internal fun reasonFor(status: Int): AttachmentException.Reason = when (status) {
    401, 403 -> AttachmentException.Reason.UNAUTHORIZED
    413 -> AttachmentException.Reason.TOO_BIG
    else -> AttachmentException.Reason.SERVER
}
