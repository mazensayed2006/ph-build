/*
 * The two things a human ever reads out loud: the paper code and the temporary code.
 *
 * Paper code: 24 words from the 2048-word list, which is 256 bits of entropy plus an 8-bit checksum
 * (the BIP-39 construction, so the checksum catches a mistyped word before anything is derived). It is
 * long on purpose: it is the only secret that survives a lost Google account, and it is written on
 * paper, not typed every day.
 *
 * Temporary code: 8 characters of Crockford base32 = 40 bits, issued by the owner's phone, valid for
 * an hour and once. It travels over WhatsApp, so its safety is the short life and the single use, not
 * its length; the server refuses it after the first claim or after the hour.
 */
package org.thoughtcrime.securesms.recovery

import java.security.SecureRandom

object PaperCode {

  const val WORDS = 24
  const val ENTROPY_BYTES = 32
  const val CHECKSUM_BITS = 8

  fun generate(random: SecureRandom): String {
    val entropy = ByteArray(ENTROPY_BYTES).also { random.nextBytes(it) }
    return encode(entropy)
  }

  fun encode(entropy: ByteArray): String {
    require(entropy.size == ENTROPY_BYTES) { "entropy must be ${ENTROPY_BYTES} bytes" }
    val checksum = RecoveryKdf.sha256(entropy)[0].toInt() and 0xff

    // 264 bits: 256 of entropy followed by the 8-bit checksum, read 11 bits at a time.
    val bits = StringBuilder()
    for (byte in entropy) bits.append(((byte.toInt() and 0xff) or 0x100).toString(2).substring(1))
    bits.append((checksum or 0x100).toString(2).substring(1))

    val words = ArrayList<String>(WORDS)
    for (i in 0 until WORDS) {
      val index = Integer.parseInt(bits.substring(i * 11, i * 11 + 11), 2)
      words.add(RecoveryWords.WORDS[index])
    }
    return words.joinToString(" ")
  }

  /** Accepts whatever a human typed: any case, any spacing, line breaks from the paper copy. */
  fun normalize(input: String): String =
    input.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

  /**
   * Twenty-four words, all of them in the list - the checksum not included.
   *
   * This is what the restore path accepts, and the difference matters: a code generated before the
   * BIP-39 generator landed (register #5) has no checksum, and a person who wrote that code on paper
   * must still be able to get in. The checksum cannot tell such a code from a mistyped one, so the
   * real check is whether the envelope opens - and a mistyped word fails there, with a sentence that
   * says so.
   */
  fun isWellFormed(code: String): Boolean {
    val words = normalize(code).split(" ")
    return words.size == WORDS && words.none { it !in RecoveryWords.WORDS }
  }

  fun isValid(code: String): Boolean {
    val words = normalize(code).split(" ")
    if (words.size != WORDS) return false
    if (words.any { it !in RecoveryWords.WORDS }) return false

    val bits = StringBuilder()
    for (word in words) {
      val index = RecoveryWords.WORDS.indexOf(word)
      bits.append((index or 0x800).toString(2).substring(1))
    }

    val entropy = ByteArray(ENTROPY_BYTES)
    for (i in 0 until ENTROPY_BYTES) {
      entropy[i] = Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2).toByte()
    }
    val checksum = Integer.parseInt(bits.substring(ENTROPY_BYTES * 8, ENTROPY_BYTES * 8 + CHECKSUM_BITS), 2)
    return checksum == (RecoveryKdf.sha256(entropy)[0].toInt() and 0xff)
  }

  /** Four lines of six, which is how it goes on paper. */
  fun display(code: String): String =
    normalize(code).split(" ").chunked(6).joinToString("\n") { it.joinToString(" ") }
}

object TempCode {

  const val LENGTH = 8
  const val LIFETIME_SECONDS = 3600L

  /** Crockford base32: no I, L, O or U, so a code read off WhatsApp cannot be misheard. */
  const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

  fun generate(random: SecureRandom): String {
    val out = StringBuilder(LENGTH)
    repeat(LENGTH) { out.append(ALPHABET[random.nextInt(ALPHABET.length)]) }
    return out.toString()
  }

  fun normalize(input: String): String {
    val cleaned = input.uppercase().filter { it.isLetterOrDigit() }
      .map {
        when (it) {
          'O' -> '0'
          'I', 'L' -> '1'
          'U' -> 'V'
          else -> it
        }
      }
      .joinToString("")
    return cleaned
  }

  fun isValid(code: String): Boolean {
    val normalized = normalize(code)
    return normalized.length == LENGTH && normalized.all { it in ALPHABET }
  }

  fun display(code: String): String {
    val normalized = normalize(code)
    return if (normalized.length == LENGTH) normalized.substring(0, 4) + "-" + normalized.substring(4) else normalized
  }
}
