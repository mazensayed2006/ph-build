package com.devicehealth.app.harness

import com.devicehealth.app.MediaCipher
import com.devicehealth.app.attach.AttachmentSeal
import com.devicehealth.app.chat.BodySeal
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OURS. The envelope is bound to the element it belongs to.
 *
 * What this locks down, and why it is the one attack the design could not see before: the worker
 * stores every sealed body and every sealed file, so it can serve message A's body under message B's
 * row, replay an old body as a new one, or hand one sealed file to two media keys. Every one of those
 * used to open cleanly and be drawn as genuine, because the AADs covered the kind and the nonces and
 * nothing else - nothing in the bytes said which element they were for.
 *
 * Two tags, both authenticated by being inside the AAD themselves:
 *
 *   0x34  the two identity fingerprints (which conversation, which kind) - files
 *   0x35  the same, plus the row's client id (which message) - bodies
 *
 * These tests are the property, not the implementation: an envelope opens only on the row and in the
 * conversation it was sealed for, and everything already on the phone still opens.
 */
class AadBindingTest {

  private val key = "ph-test-conversation-key-32bytes".toByteArray(Charsets.UTF_8)

  /* twelve hex characters each, the shape MediaCipher.fingerprint() produces */
  private val self = "aaaa00000001"
  private val peer = "bbbb00000002"
  private val other = "cccc00000003"

  /** A cipher that knows both halves, the way `forPeer` hands one out on a real phone. */
  private fun cipher(selfFp: String? = self, peerFp: String? = peer): MediaCipher =
    MediaCipher(key).withSelfFingerprint(selfFp).withPeerFingerprint(peerFp)

  private fun reopen(bytes: ByteArray) =
    AttachmentSeal(bytes, AttachmentSeal.ALG_CONVERSATION_WRAPPED, ByteArray(AttachmentSeal.IV), 0)

  private fun words(s: String) = s.toByteArray(Charsets.UTF_8)

  private fun tagOf(bytes: ByteArray): Int = bytes[1].toInt() and 0xff

  // ---------------------------------------------------------------------------------------------
  // the row binding: a body
  // ---------------------------------------------------------------------------------------------

  @Test
  fun aBodyOpensOnItsOwnRow() {
    val c = cipher()
    val plain = words("the words of a message")
    val sealed = c.seal(plain, AttachmentSeal.KIND_BODY, "row:7")!!

    assertEquals(
      "a body with a row id is the row-bound tag",
      AttachmentSeal.TAG_CONVERSATION_ROW,
      tagOf(sealed.bytes)
    )
    assertArrayEquals(plain, c.open(sealed, "row:7"))
  }

  /** The substitution the binding exists for: the same bytes, offered as another message. */
  @Test
  fun aBodyDoesNotOpenOnAnotherRow() {
    val c = cipher()
    val sealed = c.seal(words("A's words"), AttachmentSeal.KIND_BODY, "row:7")!!

    assertNull("another row is another message", c.open(sealed, "row:8"))
  }

  /** And the same bytes offered as a row with no id at all: it is not that row either. */
  @Test
  fun aBodyDoesNotOpenOnARowWithNoId() {
    val c = cipher()
    val sealed = c.seal(words("A's words"), AttachmentSeal.KIND_BODY, "row:7")!!

    assertNull(c.open(sealed, null))
  }

  /**
   * The tag is inside the AAD, so an envelope cannot be re-labelled from row-bound to unbound: the
   * downgrade path a worker would take to get the old, permissive open is closed.
   */
  @Test
  fun aRowBoundBodyCannotBeRelabelledAsUnbound() {
    val c = cipher()
    val sealed = c.seal(words("A's words"), AttachmentSeal.KIND_BODY, "row:7")!!
    val relabelled = sealed.bytes.clone()
    relabelled[1] = AttachmentSeal.TAG_CONVERSATION_WRAPPED.toByte()

    assertNull(c.open(reopen(relabelled)))
  }

  /** Nor can a pair-bound file be relabelled as a row-bound body to borrow a row it never had. */
  @Test
  fun aPairBoundFileCannotBeRelabelledAsRowBound() {
    val c = cipher()
    val sealed = c.seal(words("bytes"), AttachmentSeal.KIND_FILE, null)!!
    val relabelled = sealed.bytes.clone()
    relabelled[1] = AttachmentSeal.TAG_CONVERSATION_ROW.toByte()

    assertNull(c.open(reopen(relabelled), "row:7"))
  }

  // ---------------------------------------------------------------------------------------------
  // the pair binding: a file, and a body with no row
  // ---------------------------------------------------------------------------------------------

  @Test
  fun aFileIsBoundToThePairAndOpensWithoutARow() {
    val c = cipher()
    val plain = ByteArray(2048) { (it and 0xff).toByte() }
    val sealed = c.seal(plain, AttachmentSeal.KIND_FILE, null)!!

    assertEquals(
      "a file with no row id is the pair-bound tag",
      AttachmentSeal.TAG_CONVERSATION_FP,
      tagOf(sealed.bytes)
    )
    assertArrayEquals(plain, c.open(sealed, null))
    /* the tag decides, not the caller: a row id present or absent changes nothing here */
    assertArrayEquals(plain, c.open(sealed, "row:7"))
  }

  /** The pair binding is what makes an envelope useless in another conversation. */
  @Test
  fun aFileDoesNotOpenInAnotherConversation() {
    val sealed = cipher().seal(words("bytes"), AttachmentSeal.KIND_FILE, null)!!

    assertNull("another phone's key is another pair", cipher(selfFp = other).open(sealed, null))
    assertNull("another peer key is another pair", cipher(peerFp = other).open(sealed, null))
  }

  /** A body sealed when this phone could not name its row is still bound to the pair. */
  @Test
  fun aBodyWithNoRowIsPairBoundAndOpens() {
    val c = cipher()
    val plain = words("words with no row to name")
    val sealed = c.seal(plain, AttachmentSeal.KIND_BODY, null)!!

    assertEquals(AttachmentSeal.TAG_CONVERSATION_FP, tagOf(sealed.bytes))
    assertArrayEquals(plain, c.open(sealed, null))
  }

  // ---------------------------------------------------------------------------------------------
  // what must not change
  // ---------------------------------------------------------------------------------------------

  /** Every element already on the phone is an unbound envelope and must keep opening. */
  @Test
  fun anUnboundEnvelopeStillOpens() {
    val c = cipher()
    val plain = words("written by the build before this one")
    val sealed = c.seal(plain, AttachmentSeal.KIND_BODY)!!

    assertEquals(AttachmentSeal.TAG_CONVERSATION_WRAPPED, tagOf(sealed.bytes))
    assertArrayEquals(plain, c.open(sealed))
    assertArrayEquals(plain, c.open(sealed, "row:7"))
  }

  /** A cipher with no fingerprints at all (a directly constructed one) writes what it always wrote. */
  @Test
  fun aCipherWithoutFingerprintsWritesTheOldEnvelope() {
    val sealed = MediaCipher(key).seal(words("words"), AttachmentSeal.KIND_BODY, "row:7")!!

    assertEquals(AttachmentSeal.TAG_CONVERSATION_WRAPPED, tagOf(sealed.bytes))
  }

  /** The kind is still inside both AADs, under either binding. */
  @Test
  fun theKindIsStillBound() {
    val c = cipher()
    val sealed = c.seal(words("words"), AttachmentSeal.KIND_BODY, "row:7")!!
    val asFile = sealed.bytes.clone()
    asFile[2] = AttachmentSeal.KIND_FILE.toByte()

    assertNull(c.open(reopen(asFile), "row:7"))
  }

  /** A client id the field could not carry is not bound at all: the envelope falls back to the pair. */
  @Test
  fun anUnusableClientIdFallsBackToThePair() {
    val c = cipher()
    assertEquals(
      AttachmentSeal.TAG_CONVERSATION_FP,
      tagOf(c.seal(words("w"), AttachmentSeal.KIND_BODY, "row|7")!!.bytes)
    )
    assertEquals(
      AttachmentSeal.TAG_CONVERSATION_FP,
      tagOf(c.seal(words("w"), AttachmentSeal.KIND_BODY, "r".repeat(81))!!.bytes)
    )
    assertEquals(
      AttachmentSeal.TAG_CONVERSATION_FP,
      tagOf(c.seal(words("w"), AttachmentSeal.KIND_BODY, "   ")!!.bytes)
    )
  }

  /** `row:1` and `row:12` are different messages: the binding is length-prefixed, not concatenated. */
  @Test
  fun aShorterRowIdCannotBorrowALongerOne() {
    val c = cipher()
    val sealed = c.seal(words("w"), AttachmentSeal.KIND_BODY, "row:1")!!

    assertNull(c.open(sealed, "row:12"))
  }

  // ---------------------------------------------------------------------------------------------
  // the body format on the wire
  // ---------------------------------------------------------------------------------------------

  @Test
  fun bothNewTagsAreOursAndAnOldOneStillIs() {
    assertTrue(BodySeal.isOurs(BodySeal.TAG_BOUND_ROW + "AAAA"))
    assertTrue(BodySeal.isOurs(BodySeal.TAG_BOUND_FP + "AAAA"))
    assertTrue(BodySeal.isOurs(BodySeal.TAG + "AAAA"))
    assertTrue(BodySeal.isSealed(BodySeal.TAG_BOUND_ROW + "AAAA"))
  }
}
