package com.devicehealth.app.harness

import com.devicehealth.app.chat.BodySeal
import com.devicehealth.app.chat.CaptionSeal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OURS. The caption next to a picked file, in the two forms it needs.
 *
 * A photo was sealed and its caption was not, so the worker held the words of every photo in the
 * clear. These pin the rule that closes it: the words reach the wire only as an envelope, the row on
 * this phone keeps them as typed, and a phone that cannot seal sends neither.
 *
 * No identity, no worker, no key: the decision is checked with the seal passed in, which is why it
 * lives in one place instead of twice in two call sites.
 */
class CaptionSealTest {

  @Test
  fun wordsGoSealedAndStayWholeOnThisPhone() {
    val answer = CaptionSeal.answer("look at this") { "E4:" + it.length }
    assertTrue(answer is CaptionSeal.Answer.Both)
    answer as CaptionSeal.Answer.Both
    /* the row this phone draws: the words, not the envelope */
    assertEquals("look at this", answer.local)
    assertFalse(BodySeal.isOurs(answer.local))
    /* the wire: an envelope, and the words are not in it */
    assertEquals("E4:12", answer.wire)
    assertTrue(BodySeal.isOurs(answer.wire))
  }

  /** The seal sees exactly what he typed: no trimming, no re-encoding. */
  @Test
  fun theSealGetsTheWordsAsTyped() {
    var seen: String? = null
    CaptionSeal.answer("  سطر ومسافة  ") { seen = it; "E4:x" }
    assertEquals("  سطر ومسافة  ", seen)
  }

  /** The one answer that stops a send: there are words and this phone cannot seal them. */
  @Test
  fun aPhoneThatCannotSealRefuses() {
    val answer = CaptionSeal.answer("look at this") { null }
    assertTrue(answer is CaptionSeal.Answer.Unsealable)
  }

  /** Nothing typed, or only spaces: the file goes with no words, exactly as before. */
  @Test
  fun noWordsIsNotARefusal() {
    assertTrue(CaptionSeal.answer(null) { error("the seal must not be asked") } is CaptionSeal.Answer.None)
    assertTrue(CaptionSeal.answer("") { error("the seal must not be asked") } is CaptionSeal.Answer.None)
    assertTrue(CaptionSeal.answer("   \n ") { error("the seal must not be asked") } is CaptionSeal.Answer.None)
  }

  /** A refusal is never a plaintext send: there is no answer that carries the words unsealed. */
  @Test
  fun nothingUnsealedCanReachTheWire() {
    val sealed = CaptionSeal.answer("words") { "E4:abc" } as CaptionSeal.Answer.Both
    assertTrue(BodySeal.isOurs(sealed.wire))
    val refused = CaptionSeal.answer("words") { null }
    assertNull((refused as? CaptionSeal.Answer.Both)?.wire)
  }
}
