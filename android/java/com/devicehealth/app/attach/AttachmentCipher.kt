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
}

/** the wiring build has no keys yet; every send fails loudly instead of leaking the file. */
object NoCipher : AttachmentCipher {
    override fun seal(plain: ByteArray): AttachmentSeal? = null
    override fun open(seal: AttachmentSeal): ByteArray? = null
}
