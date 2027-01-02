/* OURS: the conversions the contract depends on, checked on a plain JVM.

   bridge/PASSKEY-API.md says every byte string is base64url without padding, and a wrong conversion
   there shows up as a 401 from the server that names nothing. These are the four cases that produce
   one: padding, the url alphabet, a length that cannot be base64 at all, and a round trip. */
package com.devicehealth.app.passkey

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Base64UrlTest {

  /* THROWAWAY BRANCH fix/crash-proof - NOT FOR MERGE. Main, 2/1: a check that cannot fail is not a
     check. Built on a tree whose teardown is back to listing only, so the halt below is the only
     thing that can kill the executor. */
  @Test
  fun executorDies() {
    Runtime.getRuntime().halt(9)
  }

  @Test
  fun encodeWritesTheUrlAlphabetWithoutPadding() {
    assertEquals("", Base64Url.encode(ByteArray(0)))
    assertEquals("aGVsbG8", Base64Url.encode("hello".toByteArray(Charsets.UTF_8)))
    assertEquals("Y2hhbGxlbmdl", Base64Url.encodeUtf8("challenge"))
  }

  @Test
  fun encodeUsesTheUrlAlphabetWhereStandardBase64WouldDiffer() {
    /* 0xFB 0xFF is "u/8" in the standard alphabet and "u_8" in this one. */
    assertEquals("-_8", Base64Url.encode(byteArrayOf(0xFB.toByte(), 0xFF.toByte())))
  }

  @Test
  fun decodeAcceptsAPaddedStringAndWritesItBackUnpadded() {
    assertArrayEquals("hello".toByteArray(Charsets.UTF_8), Base64Url.decode("aGVsbG8="))
    assertEquals("aGVsbG8", Base64Url.canonical("aGVsbG8="))
  }

  @Test
  fun decodeRefusesALengthThatCannotBeBase64() {
    assertThrows(PasskeyFormatException::class.java) { Base64Url.decode("a") }
    assertThrows(PasskeyFormatException::class.java) { Base64Url.decode("") }
  }

  @Test
  fun decodeRefusesACharacterOutsideTheAlphabet() {
    assertThrows(PasskeyFormatException::class.java) { Base64Url.decode("a+b/") }
  }

  @Test
  fun roundTripsEveryByte() {
    val bytes = ByteArray(256) { it.toByte() }
    assertArrayEquals(bytes, Base64Url.decode(Base64Url.encode(bytes)))
  }
}
