/*
 * HKDF-SHA256 (RFC 5869) and the two stretch functions the recovery design uses.
 *
 * The rule the design sets: no secret reaches AES directly. A passkey's PRF output goes through HKDF;
 * a written code goes through scrypt and then HKDF; both are bound to the account they unlock by the
 * `info` string, so an envelope for one account can never be opened as another's.
 */
package org.thoughtcrime.securesms.recovery

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object RecoveryKdf {

  private const val HASH_LEN = 32

  fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
    require(length in 1..(255 * HASH_LEN)) { "length out of range: $length" }

    val mac = Mac.getInstance("HmacSHA256")

    // extract
    mac.init(SecretKeySpec(if (salt.isEmpty()) ByteArray(HASH_LEN) else salt, "HmacSHA256"))
    val prk = mac.doFinal(ikm)

    // expand
    mac.init(SecretKeySpec(prk, "HmacSHA256"))
    val out = ByteArray(length)
    var previous = ByteArray(0)
    var offset = 0
    var counter = 1

    while (offset < length) {
      mac.reset()
      mac.update(previous)
      mac.update(info)
      mac.update(counter.toByte())
      previous = mac.doFinal()
      val take = minOf(HASH_LEN, length - offset)
      System.arraycopy(previous, 0, out, offset, take)
      offset += take
      counter++
    }

    return out
  }

  fun sha256(data: ByteArray): ByteArray {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    return digest.digest(data)
  }

  /**
   * PBKDF2-HMAC-SHA256 over the code, at the iteration count the envelope carries.
   *
   * A hand-written scrypt was tried first and failed its RFC vectors, so it is not shipped: this is
   * the platform's own PBKDF2, which is the one stretch function Android provides without a native
   * library. 600,000 iterations is the OWASP figure for this PRF and costs a few hundred
   * milliseconds on a phone, once, at setup and at restore. Argon2id is the better function and is a
   * drop-in replacement for this one call the day a library is allowed in the build.
   */
  fun stretchCode(code: String, salt: ByteArray, params: KdfParams): ByteArray {
    val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val spec = javax.crypto.spec.PBEKeySpec(code.toCharArray(), salt, params.iterations, HASH_LEN * 8)
    return factory.generateSecret(spec).encoded
  }
}

/**
 * The KDF cost travels inside the envelope, so raising it later does not strand the envelopes
 * already on the server.
 */
data class KdfParams(val iterations: Int) {

  fun encode(): ByteArray = ByteArray(4) {
    when (it) { 0 -> (iterations ushr 24).toByte(); 1 -> (iterations ushr 16).toByte(); 2 -> (iterations ushr 8).toByte(); else -> iterations.toByte() }
  }

  companion object {
    /** OWASP's figure for PBKDF2-HMAC-SHA256; a few hundred milliseconds on a mid-range phone. */
    const val DEFAULT_ITERATIONS = 600_000

    val DEFAULT = KdfParams(DEFAULT_ITERATIONS)

    fun decode(bytes: ByteArray): KdfParams {
      require(bytes.size == 4) { "kdf params must be 4 bytes, got ${bytes.size}" }
      var v = 0
      for (b in bytes) v = (v shl 8) or (b.toInt() and 0xff)
      return KdfParams(v)
    }
  }
}
