/*
 * A deliberately boring binary codec.
 *
 * Everything the recovery layer writes is length-prefixed and big-endian, so a reader can never run
 * past a field and a field can never be read as another one. No JSON: the sealed material is 200-odd
 * bytes and the envelope header is authenticated byte for byte, so the format has to be canonical.
 */
package org.thoughtcrime.securesms.recovery

class ByteWriter {
  private val out = java.io.ByteArrayOutputStream(256)

  fun u8(value: Int): ByteWriter {
    require(value in 0..255) { "u8 out of range: $value" }
    out.write(value)
    return this
  }

  fun u16(value: Int): ByteWriter {
    require(value in 0..0xffff) { "u16 out of range: $value" }
    out.write((value ushr 8) and 0xff)
    out.write(value and 0xff)
    return this
  }

  fun u32(value: Int): ByteWriter {
    out.write((value ushr 24) and 0xff)
    out.write((value ushr 16) and 0xff)
    out.write((value ushr 8) and 0xff)
    out.write(value and 0xff)
    return this
  }

  fun u64(value: Long): ByteWriter {
    for (shift in 56 downTo 0 step 8) out.write(((value ushr shift) and 0xff).toInt())
    return this
  }

  fun bytes(value: ByteArray): ByteWriter {
    require(value.size <= 0xffff) { "blob too long: ${value.size}" }
    u16(value.size)
    out.write(value, 0, value.size)
    return this
  }

  fun string(value: String): ByteWriter = bytes(value.toByteArray(Charsets.UTF_8))

  fun raw(value: ByteArray): ByteWriter {
    out.write(value, 0, value.size)
    return this
  }

  fun toByteArray(): ByteArray = out.toByteArray()
}

class ByteReader(private val data: ByteArray) {
  private var position = 0

  val remaining: Int get() = data.size - position

  fun u8(): Int {
    need(1)
    return data[position++].toInt() and 0xff
  }

  fun u16(): Int {
    need(2)
    val v = ((data[position].toInt() and 0xff) shl 8) or (data[position + 1].toInt() and 0xff)
    position += 2
    return v
  }

  fun u32(): Int {
    need(4)
    var v = 0
    for (i in 0 until 4) v = (v shl 8) or (data[position + i].toInt() and 0xff)
    position += 4
    return v
  }

  fun u64(): Long {
    need(8)
    var v = 0L
    for (i in 0 until 8) v = (v shl 8) or (data[position + i].toLong() and 0xff)
    position += 8
    return v
  }

  fun bytes(): ByteArray {
    val length = u16()
    need(length)
    val out = data.copyOfRange(position, position + length)
    position += length
    return out
  }

  fun string(): String = String(bytes(), Charsets.UTF_8)

  fun raw(length: Int): ByteArray {
    need(length)
    val out = data.copyOfRange(position, position + length)
    position += length
    return out
  }

  fun expectEnd() {
    check(remaining == 0) { "trailing bytes after material: $remaining" }
  }

  private fun need(count: Int) {
    check(position + count <= data.size) { "truncated: wanted $count at $position of ${data.size}" }
  }
}
