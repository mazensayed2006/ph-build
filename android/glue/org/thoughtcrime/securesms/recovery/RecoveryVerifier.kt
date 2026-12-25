/*
 * OURS: what the 24 words leave on the worker so a forgotten password can be replaced.
 *
 * The password is a sign-in credential and nothing else: the key that opens anything travels in the
 * code (see KeyCarrier). That leaves one question the signed-out screen has to answer - "is this
 * person the owner of this account?" - and the only thing a phone with no session can show is the
 * code itself.
 *
 * So the code leaves a value behind that proves it later without being the code:
 *
 *   words -> the same 256 bits PaperCode reads -> PBKDF2-HMAC-SHA256, 600,000 rounds (the envelope's
 *   own stretch) -> HKDF-SHA256 under its own label -> 32 bytes
 *
 * The worker keeps a SHA-256 of those 32 bytes and nothing else. Two properties matter:
 *
 *   - a copy of the worker's storage is not a set of reset keys: the stored value is one-way, and it
 *     is derived under a label of its own, so it opens no envelope and decrypts nothing;
 *   - the words themselves never leave the phone, and the value that does leave is not the envelope
 *     key, so a captured reset proves the code and still cannot read a single thing.
 *
 * The derivation is fixed for good: the same words must produce the same bytes on every phone and
 * every build, or a reset would fail against a verifier uploaded by an older one.
 */
package org.thoughtcrime.securesms.recovery

import java.util.Base64

object RecoveryVerifier {

  /** Fixed, and never per device: a random salt would make the same words derive different bytes. */
  private const val SALT = "ph/reset/v1"
  private const val INFO = "ph/reset/verifier/v1"

  /** 32 bytes, the width the worker's shape check expects (43 base64url characters). */
  const val LENGTH = 32

  /**
   * The value a reset sends. Throws [IllegalArgumentException] when the words are not a valid
   * 24-word code - the screen says so before it calls the worker, and the worker never sees a typo.
   */
  fun fromCode(paperCode: String): ByteArray {
    val code = PaperCode.normalize(paperCode)
    require(PaperCode.isValid(code)) { "not a 24-word code" }
    val stretched = RecoveryKdf.stretchCode(code, SALT.toByteArray(Charsets.UTF_8), KdfParams.DEFAULT)
    return RecoveryKdf.hkdf(stretched, ByteArray(0), INFO.toByteArray(Charsets.UTF_8), LENGTH)
  }

  /** base64url without padding, which is the shape the worker checks for. */
  fun encode(proof: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(proof)

  /** The two steps the enrolment and the reset screen both take, in one call. */
  fun of(paperCode: String): String = encode(fromCode(paperCode))
}
