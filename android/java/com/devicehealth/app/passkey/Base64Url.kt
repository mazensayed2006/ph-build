/* OURS: base64url, the one encoding the passkey routes speak.

   bridge/PASSKEY-API.md says every byte string on the wire is base64url without padding, and the
   Credential Manager answers in that same encoding. One helper for both directions keeps the two
   from disagreeing, and every function here is pure, so it can be tested without a device.

   java.util.Base64 is API 26 and this app's minSdk is 26, so there is no fallback to carry. */
package com.devicehealth.app.passkey

import java.util.Base64

object Base64Url {

  private val ENCODER = Base64.getUrlEncoder().withoutPadding()
  private val DECODER = Base64.getUrlDecoder()

  /** The bytes, written the way the contract writes them: url alphabet, no padding. */
  fun encode(bytes: ByteArray): String = ENCODER.encodeToString(bytes)

  /** The utf-8 bytes of [text], encoded. The account's user handle arrives as one of these. */
  fun encodeUtf8(text: String): String = encode(text.toByteArray(Charsets.UTF_8))

  /**
   * The bytes behind a base64url string, with or without its padding.
   *
   * A string whose length leaves a remainder of one cannot be base64 at all, and anything outside
   * the url alphabet is refused here rather than half-decoded into a signature the server rejects.
   */
  fun decode(text: String): ByteArray {
    val body = text.trim()
    if (body.isEmpty()) throw PasskeyFormatException("an empty base64url string")
    return try {
      DECODER.decode(pad(body))
    } catch (e: IllegalArgumentException) {
      throw PasskeyFormatException("not base64url, " + describe(body), e)
    }
  }

  /** The same bytes written the canonical way, which is what the server compares against. */
  fun canonical(text: String): String = encode(decode(text))

  private fun pad(body: String): String = when (body.length % 4) {
    0 -> body
    2 -> body + "=="
    3 -> body + "="
    else -> throw PasskeyFormatException("not base64url, " + describe(body))
  }

  /** A shape, never the value: what reaches this is a challenge, a credential id or a signature. */
  private fun describe(body: String): String = "length " + body.length
}
