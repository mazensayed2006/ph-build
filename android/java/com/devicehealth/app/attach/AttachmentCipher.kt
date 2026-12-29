package com.devicehealth.app.attach

/*
 * OURS. A file never leaves this phone unsealed, and a file that arrives is opened on this phone.
 * The key is not this package's business: the page seals with the passphrase key or with the
 * conversation key derived from the two identity keys (src/app.js, encBytes/decBytes), and whichever
 * layer owns those keys answers here.
 *
 * Returning null means "no key", and the pipeline fails the send instead of uploading plaintext.
 */
interface AttachmentCipher {
    fun seal(plain: ByteArray): AttachmentSeal?

    fun open(seal: AttachmentSeal): ByteArray?

    /**
     * OURS: the same seal, bound to the element it belongs to.
     *
     * [kind] is what the envelope says it is, and [clientId] is the row's own id where the caller has
     * one. A cipher that knows both identity keys writes an AAD that says which conversation and
     * which message this element is for (see `MediaCipher`), so the worker cannot serve it under
     * another row. Null [clientId] is not "no binding": it is the pair-only binding, which is what a
     * file whose row the worker names at attach time gets.
     */
    fun seal(plain: ByteArray, kind: Int, clientId: String?): AttachmentSeal? = seal(plain)

    /** OURS: the same open, told which row this element is supposed to be for. */
    fun open(seal: AttachmentSeal, clientId: String?): ByteArray? = open(seal)
}

/** the wiring build has no keys yet; every send fails loudly instead of leaking the file. */
object NoCipher : AttachmentCipher {
    override fun seal(plain: ByteArray): AttachmentSeal? = null
    override fun open(seal: AttachmentSeal): ByteArray? = null
    override fun seal(plain: ByteArray, kind: Int, clientId: String?): AttachmentSeal? = null
    override fun open(seal: AttachmentSeal, clientId: String?): ByteArray? = null
}
