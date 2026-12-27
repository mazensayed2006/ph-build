package com.devicehealth.app.harness

import com.devicehealth.app.MediaCipher
import com.devicehealth.app.attach.AttachmentSeal
import com.devicehealth.app.chat.BodySeal
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64
import java.util.HexFormat

/**
 * OURS. One data key per element (phase 2).
 *
 * What this locks down: a body and a file no longer share one key. Each element gets its own random
 * 32-byte data key, and the conversation key wraps only that data key. So a single leaked element -
 * a message someone forwarded, a photo pulled out of the worker's storage - opens that one element
 * and nothing else, and the AADs stop an envelope from being re-labelled as another kind or another
 * element.
 *
 * The last test is the fixed vector: the same bytes the report hands the build agent, so a build that
 * changes the format fails here with the exact difference.
 */
class PerElementKeyTest {

  private val key = "ph-test-conversation-key-32bytes".toByteArray(Charsets.UTF_8)

  /** The envelope from the report, byte for byte. */
  private val vectorHex =
    "453301202122232425262728292a2b2c2d2e2f3031323334353637" +
      "7f6aaff6b50de8e5926d09f8baee57a8578b9a466489d6c4d95778fafea9f7a7" +
      "2a842f7dbba282154cbce02a0d1ba168ba5fca1c03b87c7c751162bea979879cf" +
      "03d9bf3efb71d4f4a593dfd19add266d061f5ef"

  private val vectorPlain = "hello from phase two"

  /** A random source that hands out 0x00, 0x01, 0x02 ... so the vector is reproducible. */
  private fun fixed(): SecureRandom = object : SecureRandom() {
    private var n = 0
    override fun nextBytes(bytes: ByteArray) {
      for (i in bytes.indices) bytes[i] = (n++ and 0xff).toByte()
    }
  }

  private fun seal(body: ByteArray, kind: Int, cipher: MediaCipher = MediaCipher(key)) =
    cipher.seal(body, kind)!!

  private fun reopen(cipher: MediaCipher, bytes: ByteArray): ByteArray? =
    cipher.open(AttachmentSeal(bytes, AttachmentSeal.ALG_CONVERSATION_WRAPPED, ByteArray(AttachmentSeal.IV), 0))

  @Test
  fun bodyRoundTrips() {
    val c = MediaCipher(key)
    val plain = "the words of a message".toByteArray(Charsets.UTF_8)
    val sealed = c.seal(plain, AttachmentSeal.KIND_BODY)!!
    assertArrayEquals(plain, c.open(sealed))
    assertEquals(AttachmentSeal.ALG_CONVERSATION_WRAPPED, sealed.algorithm)
  }

  @Test
  fun fileRoundTrips() {
    val c = MediaCipher(key)
    val plain = ByteArray(4096) { (it and 0xff).toByte() }
    val sealed = c.seal(plain)!!   /* the no-kind overload is a file */
    assertArrayEquals(plain, c.open(sealed))
  }

  /**
   * The point of the phase: the same words sealed twice are different bytes, because the data key
   * and both nonces are fresh. Two identical messages no longer look identical on the wire.
   */
  @Test
  fun everyElementGetsItsOwnKey() {
    val c = MediaCipher(key)
    val plain = "same words".toByteArray(Charsets.UTF_8)
    val one = c.seal(plain, AttachmentSeal.KIND_BODY)!!.bytes
    val two = c.seal(plain, AttachmentSeal.KIND_BODY)!!.bytes
    assertNotEquals(HexFormat.of().formatHex(one), HexFormat.of().formatHex(two))
    /* the payload nonce is bytes 3..15 and the wrap nonce is 15..27 */
    assertFalse(one.copyOfRange(3, 15).contentEquals(two.copyOfRange(3, 15)))
    assertFalse(one.copyOfRange(15, 27).contentEquals(two.copyOfRange(15, 27)))
    /* and the wrapped data keys differ, which is the part that matters */
    assertFalse(one.copyOfRange(27, 75).contentEquals(two.copyOfRange(27, 75)))
  }

  @Test
  fun anotherConversationKeyOpensNothing() {
    val sealed = MediaCipher(key).seal("words".toByteArray(), AttachmentSeal.KIND_BODY)!!
    assertNull(MediaCipher("another-conversation-key-32bytes".toByteArray()).open(sealed))
  }

  /** A body presented as a file: the kind is inside both AADs, so neither half opens. */
  @Test
  fun aBodyCannotBeReadAsAFile() {
    val sealed = MediaCipher(key).seal("words".toByteArray(), AttachmentSeal.KIND_BODY)!!
    val asFile = sealed.bytes.clone()
    asFile[2] = AttachmentSeal.KIND_FILE.toByte()
    assertNull(reopen(MediaCipher(key), asFile))
  }

  /** A file presented as a body: the same, the other way round. */
  @Test
  fun aFileCannotBeReadAsABody() {
    val sealed = MediaCipher(key).seal("bytes".toByteArray(), AttachmentSeal.KIND_FILE)!!
    val asBody = sealed.bytes.clone()
    asBody[2] = AttachmentSeal.KIND_BODY.toByte()
    assertNull(reopen(MediaCipher(key), asBody))
  }

  /** One bit of the wrapped data key: the wrap will not open, and nothing is shown. */
  @Test
  fun aTamperedWrappedKeyFails() {
    val sealed = MediaCipher(key).seal("words".toByteArray(), AttachmentSeal.KIND_BODY)!!
    val bad = sealed.bytes.clone()
    bad[40] = (bad[40].toInt() xor 1).toByte()
    assertNull(reopen(MediaCipher(key), bad))
  }

  /** One bit of ciphertext: the payload will not open. */
  @Test
  fun aTamperedPayloadFails() {
    val sealed = MediaCipher(key).seal("words".toByteArray(), AttachmentSeal.KIND_BODY)!!
    val bad = sealed.bytes.clone()
    bad[bad.size - 1] = (bad[bad.size - 1].toInt() xor 1).toByte()
    assertNull(reopen(MediaCipher(key), bad))
  }

  /** A wrapped element cut short: refused before any crypto runs. */
  @Test
  fun aTruncatedEnvelopeFails() {
    val sealed = MediaCipher(key).seal("words".toByteArray(), AttachmentSeal.KIND_BODY)!!
    val short = sealed.bytes.copyOfRange(0, AttachmentSeal.WRAPPED_HEADER + AttachmentSeal.TAG)
    assertNull(reopen(MediaCipher(key), short))
  }

  /**
   * What the previous build wrote: the conversation key on the body itself (0x45 0x32). Every message
   * sent before this build carries it, and it must keep opening without a migration.
   */
  @Test
  fun thePreviousEnvelopeStillOpens() {
    val plain = "a message from before".toByteArray(Charsets.UTF_8)
    val iv = ByteArray(AttachmentSeal.IV) { (0xa0 + it).toByte() }
    val jc = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    jc.init(
      javax.crypto.Cipher.ENCRYPT_MODE,
      javax.crypto.spec.SecretKeySpec(key, "AES"),
      javax.crypto.spec.GCMParameterSpec(128, iv)
    )
    val ct = jc.doFinal(plain)
    val legacy = ByteArray(2 + AttachmentSeal.IV + ct.size)
    legacy[0] = AttachmentSeal.HEADER.toByte()
    legacy[1] = AttachmentSeal.TAG_CONVERSATION.toByte()
    System.arraycopy(iv, 0, legacy, 2, AttachmentSeal.IV)
    System.arraycopy(ct, 0, legacy, 2 + AttachmentSeal.IV, ct.size)

    val opened = MediaCipher(key).open(AttachmentSeal(legacy, AttachmentSeal.ALG_CONVERSATION, iv, plain.size.toLong()))
    assertArrayEquals(plain, opened)
  }

  /** `E4:` is what this build writes, `E3:` is what it still reads. */
  @Test
  fun bodySealWritesE4AndReadsE3() {
    assertEquals("E4:", BodySeal.TAG)
    assertTrue(BodySeal.isOurs("E4:RTMBICEi"))
    assertTrue(BodySeal.isOurs("E3:RTIBICEi"))
    assertFalse(BodySeal.isOurs("E2:{}"))
    assertFalse(BodySeal.isOurs("plain words"))
  }

  /**
   * The fixed vector. Key, words and the exact envelope, so any change to the format - a byte moved,
   * a nonce resized, an AAD dropped - fails here with the bytes to compare.
   */
  @Test
  fun fixedVector() {
    val sealed = MediaCipher(key, fixed()).seal(vectorPlain.toByteArray(Charsets.UTF_8), AttachmentSeal.KIND_BODY)!!
    val hex = HexFormat.of().formatHex(sealed.bytes)
    assertEquals(vectorHex, hex)
    assertEquals(AttachmentSeal.WRAPPED_HEADER + vectorPlain.length + AttachmentSeal.TAG, sealed.bytes.size)

    /* and it reads back, and it is the body on the wire */
    assertArrayEquals(vectorPlain.toByteArray(Charsets.UTF_8), MediaCipher(key).open(sealed))
    val body = BodySeal.TAG + Base64.getUrlEncoder().withoutPadding().encodeToString(sealed.bytes)
    assertEquals("E4:RTMBICEiIyQlJicoKSorLC0uLzAxMjM0NTY3f2qv9rUN6OWSbQn4uu5XqFeLmkZkidbE2Vd4-v6p96cqhC99u6KCFUy84CoNG6Foul_KHAO4fHx1EWK-qXmHnPA9m_Pvtx1PSlk9_Rmt0mbQYfXv", body)
  }
}
