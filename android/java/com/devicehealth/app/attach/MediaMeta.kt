package com.devicehealth.app.attach

import org.json.JSONObject

/*
 * OURS. What a restore needs to know about one attachment, without its bytes.
 *
 * There is no per-file key in this design and there never was: the page seals every file with the
 * same key, chosen once (src/app.js encBytes): the passphrase key, or the conversation key derived
 * from the two identity keys (ECDH P-256 + HKDF, info 'ph-conv-media-v1'). What is unique per file
 * is the 12-byte nonce. So a snapshot carries, per attachment: where it is on the worker, what it
 * is, and the three things that open it. The key material itself is the same secret the rest of a
 * restore already needs, and it is not this class's to carry.
 */
class MediaMeta(
    val mediaKey: String,
    val mime: String,
    val size: Long,
    val algorithm: String,
    val nonce: String,
    val plainSize: Long
) {
    fun toJson(): JSONObject = JSONObject()
        .put("key", mediaKey)
        .put("mime", mime)
        .put("size", size)
        .put("alg", algorithm)
        .put("iv", nonce)
        .put("plainSize", plainSize)

    companion object {
        fun from(o: JSONObject) = MediaMeta(
            o.optString("key"), o.optString("mime"), o.optLong("size"),
            o.optString("alg"), o.optString("iv"), o.optLong("plainSize")
        )
    }
}
