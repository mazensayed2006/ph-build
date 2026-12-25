/* OURS: the attestation object, reduced to the one format the server verifies.

   The contract accepts exactly one attestation format, `none` (bridge/PASSKEY-API.md section 2:
   a `fmt` that is not `none` is a 401). The Credential Manager honours the `none` we ask for on most
   devices, but an authenticator is free to pass its own attestation through, and then the ceremony
   succeeds on the phone and fails on the server with a 401 that says nothing. So the object is
   rebuilt here with the same authData and an empty statement.

   The container is CBOR, and this file reads and writes only what an attestation object is: a map of
   text keys whose values are text, byte strings, maps and small integers. That is enough to keep the
   authData byte for byte and to drop everything else, and it is small enough to be tested. */
package com.devicehealth.app.passkey

import java.io.ByteArrayOutputStream

object Attestation {

  /** The format the contract verifies. */
  const val NONE = "none"

  private const val MAJOR_UNSIGNED = 0
  private const val MAJOR_BYTES = 2
  private const val MAJOR_TEXT = 3
  private const val MAJOR_ARRAY = 4
  private const val MAJOR_MAP = 5
  private const val MAJOR_SIMPLE = 7

  /**
   * The same authData under a `none` attestation.
   *
   * An object that cannot be read is returned unchanged: a provider that produced something this
   * reader does not understand is better handed to the server as it is than silently mangled.
   */
  @JvmStatic
  fun withoutAttestation(attestationObject: ByteArray): ByteArray {
    val parsed = runCatching { parse(attestationObject) }.getOrNull() ?: return attestationObject
    if (parsed.format == NONE) return attestationObject
    return encode(NONE, emptyMap(), parsed.authData)
  }

  /** The format the authenticator chose, or null when the object cannot be read. */
  @JvmStatic
  fun format(attestationObject: ByteArray): String? {
    return runCatching { parse(attestationObject).format }.getOrNull()
  }

  /** The authData an object carries, or null when it cannot be read. */
  @JvmStatic
  fun authData(attestationObject: ByteArray): ByteArray? {
    return runCatching { parse(attestationObject).authData }.getOrNull()
  }

  /**
   * An attestation object, written the way an authenticator writes one. Used by the strip above and
   * by the tests, which build the input they then take apart.
   */
  @JvmStatic
  @JvmOverloads
  fun encode(format: String, statement: Map<String, ByteArray> = emptyMap(), authData: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    head(out, MAJOR_MAP, 3L)
    text(out, "fmt")
    text(out, format)
    text(out, "attStmt")
    head(out, MAJOR_MAP, statement.size.toLong())
    for ((key, value) in statement) {
      text(out, key)
      bytes(out, value)
    }
    text(out, "authData")
    bytes(out, authData)
    return out.toByteArray()
  }

  private class Parsed(val format: String, val authData: ByteArray)

  private fun parse(bytes: ByteArray): Parsed {
    val reader = Reader(bytes)
    val entries = reader.mapHeader()
    var format: String? = null
    var authData: ByteArray? = null
    for (index in 0 until entries) {
      val key = reader.text()
      when (key) {
        "fmt" -> format = reader.text()
        "authData" -> authData = reader.bytes()
        else -> reader.skip()
      }
    }
    return Parsed(
      format ?: throw PasskeyFormatException("the attestation object carries no fmt"),
      authData ?: throw PasskeyFormatException("the attestation object carries no authData")
    )
  }

  private class Reader(private val bytes: ByteArray) {

    private var at = 0

    fun mapHeader(): Int {
      val (major, value) = head()
      if (major != MAJOR_MAP) throw PasskeyFormatException("the attestation object is not a map")
      if (value > Int.MAX_VALUE) throw PasskeyFormatException("the attestation object is too large")
      return value.toInt()
    }

    fun text(): String {
      val (major, value) = head()
      if (major != MAJOR_TEXT) throw PasskeyFormatException("a key that is not text")
      return String(take(value), Charsets.UTF_8)
    }

    fun bytes(): ByteArray {
      val (major, value) = head()
      if (major != MAJOR_BYTES) throw PasskeyFormatException("a value that is not a byte string")
      return take(value)
    }

    /** One item of any shape, left unread. */
    fun skip() {
      val (major, value) = head()
      when (major) {
        MAJOR_UNSIGNED -> Unit
        MAJOR_BYTES, MAJOR_TEXT -> take(value)
        MAJOR_ARRAY -> repeat(asCount(value)) { skip() }
        MAJOR_MAP -> repeat(asCount(value)) { skip(); skip() }
        MAJOR_SIMPLE -> Unit
        else -> throw PasskeyFormatException("a CBOR item this reader does not carry")
      }
    }

    private fun head(): Pair<Int, Long> {
      if (at >= bytes.size) throw PasskeyFormatException("the attestation object ends early")
      val first = bytes[at].toInt() and 0xFF
      at += 1
      val major = first ushr 5
      val info = first and 0x1F
      val value = when {
        info < 24 -> info.toLong()
        info == 24 -> take(1)[0].toLong() and 0xFF
        info == 25 -> {
          val raw = take(2)
          ((raw[0].toLong() and 0xFF) shl 8) or (raw[1].toLong() and 0xFF)
        }
        info == 26 -> {
          val raw = take(4)
          ((raw[0].toLong() and 0xFF) shl 24) or ((raw[1].toLong() and 0xFF) shl 16) or
            ((raw[2].toLong() and 0xFF) shl 8) or (raw[3].toLong() and 0xFF)
        }
        else -> throw PasskeyFormatException("a CBOR length this reader does not carry")
      }
      return major to value
    }

    private fun take(count: Long): ByteArray {
      if (count < 0 || at + count > bytes.size) throw PasskeyFormatException("the attestation object ends early")
      val slice = bytes.copyOfRange(at, at + count.toInt())
      at += count.toInt()
      return slice
    }

    private fun asCount(value: Long): Int {
      if (value < 0 || value > Int.MAX_VALUE) throw PasskeyFormatException("a CBOR count this reader does not carry")
      return value.toInt()
    }
  }

  private fun head(out: ByteArrayOutputStream, major: Int, value: Long) {
    val prefix = major shl 5
    when {
      value < 24L -> out.write(prefix or value.toInt())
      value < 256L -> {
        out.write(prefix or 24)
        out.write(value.toInt() and 0xFF)
      }
      value < 65536L -> {
        out.write(prefix or 25)
        out.write((value ushr 8).toInt() and 0xFF)
        out.write(value.toInt() and 0xFF)
      }
      else -> {
        out.write(prefix or 26)
        out.write((value ushr 24).toInt() and 0xFF)
        out.write((value ushr 16).toInt() and 0xFF)
        out.write((value ushr 8).toInt() and 0xFF)
        out.write(value.toInt() and 0xFF)
      }
    }
  }

  private fun text(out: ByteArrayOutputStream, value: String) {
    val raw = value.toByteArray(Charsets.UTF_8)
    head(out, MAJOR_TEXT, raw.size.toLong())
    out.write(raw, 0, raw.size)
  }

  private fun bytes(out: ByteArrayOutputStream, value: ByteArray) {
    head(out, MAJOR_BYTES, value.size.toLong())
    out.write(value, 0, value.size)
  }
}
