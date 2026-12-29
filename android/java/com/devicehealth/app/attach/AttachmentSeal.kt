package com.devicehealth.app.attach

import android.util.Base64

/*
 * OURS. One sealed file: the ciphertext plus the three things a reader needs to open it.
 *
 * The worker never sees the plaintext and never sees the key. It stores [bytes] exactly as they
 * arrive and keeps [algorithm], [nonce] and [plainSize] beside them, so a second device can open the
 * file without asking this phone anything. The key itself is derived on the device from the
 * passphrase key or from the two identity keys, exactly as the page does it (src/app.js, encBytes).
 *
 * The envelope inside [bytes] is still written, so a file stored before this metadata existed opens
 * the same way: 'E', then 0x31 (passphrase key) or 0x32 (conversation key), then a 12-byte IV, then
 * AES-GCM ciphertext.
 */
class AttachmentSeal(
    val bytes: ByteArray,
    val algorithm: String,
    val nonce: ByteArray,
    val plainSize: Long
) {
    /** the same metadata as the strings the worker stores and returns. */
    fun nonceB64(): String = Base64.encodeToString(nonce, Base64.URL_SAFE or Base64.NO_WRAP)

    companion object {
        const val ALG_PASSPHRASE = "AES-256-GCM/ek"
        const val ALG_CONVERSATION = "AES-256-GCM/conv"

        /**
         * OURS: the conversation key does not seal the bytes any more - it wraps a key that does.
         *
         * A file or a body sealed straight with the conversation key is open to anyone who ever sees
         * that one key, for every element ever written. This tag means: a random 32-byte data key
         * sealed this payload, and the conversation key sealed that data key, for this element only.
         */
        const val ALG_CONVERSATION_WRAPPED = "AES-256-GCM/conv-wrapped"
        const val HEADER = 0x45
        const val TAG_PASSPHRASE = 0x31
        const val TAG_CONVERSATION = 0x32
        const val TAG_CONVERSATION_WRAPPED = 0x33

        /**
         * OURS: the same wrapped envelope, with the two identity keys in both AADs.
         *
         * `0x33` binds the kind and the nonces and nothing else, so an element sealed here opens just
         * as well in another conversation, or after either phone re-mints. This tag means the AADs
         * also carry the twelve-character fingerprints of both identity keys, so it only opens for the
         * pair it was sealed for. Written for files, whose row may carry no id of its own.
         */
        const val TAG_CONVERSATION_FP = 0x34

        /**
         * OURS: the pair AND the row, in both AADs.
         *
         * The same as `0x34` plus the row's `clientId`, which is the only value that says which
         * message an element is for. It is what stops the worker serving message A's body under
         * message B's row, or replaying an old body as a new one. Written for bodies.
         */
        const val TAG_CONVERSATION_ROW = 0x35
        const val IV = 12

        /** The element a wrapped envelope is for. It rides inside both AADs, so a body cannot be
         *  presented as a file or the other way round. */
        const val KIND_BODY = 1
        const val KIND_FILE = 2

        /** a wrapped envelope: header(2) + kind(1) + payload nonce + wrap nonce + wrapped key */
        const val WRAPPED_HEADER = 2 + 1 + IV + IV + 48

        /** AES-GCM's tag, inside the ciphertext. */
        const val TAG = 16

        /** reads the metadata a stored file carries in its own first bytes. */
        fun fromEnvelope(bytes: ByteArray): AttachmentSeal {
            if (bytes.size > IV + 2 && (bytes[0].toInt() and 0xff) == HEADER) {
                val tag = bytes[1].toInt() and 0xff
                if ((tag == TAG_CONVERSATION_WRAPPED || tag == TAG_CONVERSATION_FP || tag == TAG_CONVERSATION_ROW) &&
                    bytes.size > WRAPPED_HEADER + TAG
                ) {
                    /* header, the kind, the payload's nonce, then the wrapped data key: the payload
                       nonce is what a reader needs, and the plain length is what is left after the
                       whole header and the tag */
                    return AttachmentSeal(
                        bytes,
                        ALG_CONVERSATION_WRAPPED,
                        bytes.copyOfRange(3, 3 + IV),
                        (bytes.size - WRAPPED_HEADER - TAG).toLong()
                    )
                }
                if (tag == TAG_PASSPHRASE || tag == TAG_CONVERSATION) {
                    return AttachmentSeal(
                        bytes,
                        if (tag == TAG_PASSPHRASE) ALG_PASSPHRASE else ALG_CONVERSATION,
                        bytes.copyOfRange(2, 2 + IV),
                        /* OURS: the 16-byte GCM tag rides inside the ciphertext, so the plain
                           length is what is left after the tag as well as after the header and IV.
                           The page writes no plainSize at all; this is the same arithmetic. */
                        (bytes.size - 2 - IV - TAG).toLong()
                    )
                }
            }
            // not ours: it goes through as it is, the same rule the page uses
            return AttachmentSeal(bytes, "", ByteArray(0), bytes.size.toLong())
        }

        fun nonceOf(b64: String): ByteArray =
            if (b64.isEmpty()) ByteArray(0) else Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP)
    }
}
