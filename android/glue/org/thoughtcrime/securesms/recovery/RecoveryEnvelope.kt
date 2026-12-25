/*
 * The sealed blob, and the only code that touches its bytes.
 *
 * Layout (all big-endian):
 *
 *   "PHRB" | version u8 | suite u8 | purpose u8 | flags u8
 *   aci        u16 length + UTF-8
 *   salt       u8 length + bytes
 *   nonce      u8 length + bytes
 *   params     u8 length + bytes      (PBKDF2 iterations; passkey: empty)
 *   expiresAt  u64                    (0 = never)
 *   codeId     u16 length + UTF-8     (temporary codes only, empty otherwise)
 *   ciphertext u32 length + AES-256-GCM output (tag appended)
 *
 * Everything above the ciphertext is the GCM additional data, byte for byte. So the suite, the
 * purpose, the account, the salt, the nonce, the cost parameters, the expiry and the code id are all
 * authenticated: nobody can take the passkey envelope and present it as a written-code envelope, or
 * extend a temporary code's expiry, without the open failing.
 */
package org.thoughtcrime.securesms.recovery

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class Suite(val id: Int) {
  PAPER_CODE(1),
  PASSKEY_PRF(2),
  TEMP_CODE(3),
  /** A peer's material, sealed under the owner's escrow key (which itself lives in the owner's material). */
  OWNER_ESCROW(4);

  companion object {
    fun of(id: Int): Suite = entries.firstOrNull { it.id == id } ?: error("unknown suite: $id")
  }
}

enum class Purpose(val id: Int) {
  /** The account's own material, opened by that account. */
  SELF(1),
  /** A peer's material, sealed under the owner's key so the owner can re-provision the peer. */
  OWNER_ESCROW(2),
  /** A peer's material, sealed under a short-lived code the owner issued. */
  TEMP_PROVISION(3);

  companion object {
    fun of(id: Int): Purpose = entries.firstOrNull { it.id == id } ?: error("unknown purpose: $id")
  }
}

class RecoveryEnvelope private constructor(
  val suite: Suite,
  val purpose: Purpose,
  val aci: String,
  val salt: ByteArray,
  val nonce: ByteArray,
  val params: KdfParams?,
  val expiresAt: Long,
  val codeId: String,
  val ciphertext: ByteArray,
  private val header: ByteArray
) {

  fun isExpired(nowSeconds: Long = System.currentTimeMillis() / 1000): Boolean =
    expiresAt != 0L && nowSeconds >= expiresAt

  fun encode(): ByteArray = ByteWriter()
    .raw(header)
    .u32(ciphertext.size)
    .raw(ciphertext)
    .toByteArray()

  fun base64(): String = java.util.Base64.getEncoder().encodeToString(encode())

  override fun toString(): String =
    "RecoveryEnvelope(suite=$suite, purpose=$purpose, aci=$aci, expiresAt=$expiresAt, codeId=$codeId, bytes=${encode().size})"

  companion object {
    private val MAGIC = byteArrayOf('P'.code.toByte(), 'H'.code.toByte(), 'R'.code.toByte(), 'B'.code.toByte())
    const val VERSION = 1
    const val SALT_LEN = 16
    const val NONCE_LEN = 12
    const val TAG_BITS = 128

    fun seal(
      suite: Suite,
      purpose: Purpose,
      aci: String,
      salt: ByteArray,
      key: ByteArray,
      plaintext: ByteArray,
      random: SecureRandom,
      params: KdfParams? = null,
      expiresAt: Long = 0L,
      codeId: String = ""
    ): RecoveryEnvelope {
      require(key.size == 32) { "key must be 32 bytes" }
      require(salt.size == SALT_LEN) { "salt must be $SALT_LEN bytes" }
      require((suite == Suite.PAPER_CODE || suite == Suite.TEMP_CODE) == (params != null)) {
        "code suites carry KDF params, the passkey suite does not"
      }
      require((suite == Suite.TEMP_CODE) == (expiresAt != 0L)) { "only a temporary code expires" }
      require((suite == Suite.TEMP_CODE) == codeId.isNotEmpty()) { "only a temporary code has an id" }

      val nonce = ByteArray(NONCE_LEN).also { random.nextBytes(it) }

      val header = ByteWriter()
        .raw(MAGIC)
        .u8(VERSION)
        .u8(suite.id)
        .u8(purpose.id)
        .u8(0)
        .string(aci)
        .u8(salt.size).raw(salt)
        .u8(nonce.size).raw(nonce)
        .u8(params?.encode()?.size ?: 0).raw(params?.encode() ?: ByteArray(0))
        .u64(expiresAt)
        .string(codeId)
        .toByteArray()

      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
      cipher.updateAAD(header)
      val ciphertext = cipher.doFinal(plaintext)

      return RecoveryEnvelope(suite, purpose, aci, salt, nonce, params, expiresAt, codeId, ciphertext, header)
    }

    fun decode(encoded: ByteArray): RecoveryEnvelope {
      val reader = ByteReader(encoded)
      val magic = reader.raw(4)
      check(magic.contentEquals(MAGIC)) { "not a recovery envelope" }
      val version = reader.u8()
      check(version == VERSION) { "unknown envelope version: $version" }
      val suite = Suite.of(reader.u8())
      val purpose = Purpose.of(reader.u8())
      reader.u8() // flags, reserved
      val aci = reader.string()
      val salt = reader.raw(reader.u8())
      val nonce = reader.raw(reader.u8())
      val paramBytes = reader.raw(reader.u8())
      val expiresAt = reader.u64()
      val codeId = reader.string()
      val ciphertext = reader.raw(reader.u32())
      reader.expectEnd()

      val headerLength = encoded.size - ciphertext.size - 4
      val header = encoded.copyOfRange(0, headerLength)
      val params = if (paramBytes.isEmpty()) null else KdfParams.decode(paramBytes)

      return RecoveryEnvelope(suite, purpose, aci, salt, nonce, params, expiresAt, codeId, ciphertext, header)
    }

    fun open(envelope: RecoveryEnvelope, key: ByteArray): ByteArray {
      require(key.size == 32) { "key must be 32 bytes" }
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, envelope.nonce))
      cipher.updateAAD(envelope.header)
      return cipher.doFinal(envelope.ciphertext)
    }
  }
}
