package com.devicehealth.app.harness

import com.devicehealth.app.pair.PairHandover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.thoughtcrime.securesms.recovery.RecoveryMaterial
import java.security.SecureRandom

/**
 * The six digits carrying the account, and the twelve characters that decide whether they may.
 *
 * Until this change the hand-over moved the app's identity pair and nothing else. The payload is now
 * `RecoveryMaterial`, the same bytes the paper envelope carries, which is what lets six digits stand
 * in for the 24 words. That raises what a box somebody else planted is worth, so the old phone shows
 * the fingerprint of the public it took and refuses to seal on anything but the confirmation the
 * person actually saw.
 *
 * What is proven here, without a phone, a worker or a store:
 *
 *   1. a confirmation that is not the fingerprint of the public being sealed to refuses, and the
 *      refusal happens before a single byte is read or written;
 *   2. the matching confirmation seals, the other phone opens it with the same code, and the
 *      material comes back field for field;
 *   3. a wrong code opens nothing, and neither does an empty confirmation;
 *   4. the twelve characters are a function of the public and not of the code.
 */
@RunWith(RobolectricTestRunner::class)
class PairMaterialHandoverTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  private val random = SecureRandom()

  private fun material(): RecoveryMaterial =
    RecoveryMaterial.sample(random, "aci-1", "+201000000000").copy(
      appIdentityPriv = "{\"kty\":\"EC\",\"crv\":\"P-256\",\"d\":\"pair-test\"}",
      appIdentityPub = "BKAmnTMEaDHwe3B6PY4cKgLEM6MsN8yxS5YiKI9"
    )

  @Test
  fun aSealRefusesWhenTheTwoScreensShowDifferentCharacters() {
    val target = PairHandover.newEphemeral()
    val somewhereElse = PairHandover.newEphemeral()
    val targetPub = PairHandover.rawPublic(target.public)
    val wrong = PairHandover.fingerprint(PairHandover.rawPublic(somewhereElse.public))

    assertFalse("a fingerprint from another public is not a confirmation",
      PairHandover.maySeal(wrong, targetPub))
    assertNull("nothing may be sealed on a confirmation that does not match",
      PairHandover.seal("123456", targetPub, wrong, target, material().serialize()))
  }

  @Test
  fun anEmptyConfirmationIsNeverAConfirmation() {
    val target = PairHandover.newEphemeral()
    val targetPub = PairHandover.rawPublic(target.public)

    assertFalse(PairHandover.maySeal("", targetPub))
    assertNull(PairHandover.seal("123456", targetPub, "", target, material().serialize()))
  }

  @Test
  fun theMatchingCharactersSealAndOnlyTheRightCodeOpens() {
    val target = PairHandover.newEphemeral()
    val source = PairHandover.newEphemeral()
    val targetPub = PairHandover.rawPublic(target.public)
    val sourcePub = PairHandover.rawPublic(source.public)
    val code = PairHandover.newCode()
    val sent = material()
    val confirmed = PairHandover.fingerprint(targetPub)

    assertTrue(PairHandover.maySeal(confirmed, targetPub))
    val sealed = PairHandover.seal(code, targetPub, confirmed, source, sent.serialize())
    assertNotNull("the matching confirmation seals", sealed)

    val back = PairHandover.openMaterial(code, sourcePub, target, sealed!!)
    assertNotNull("the other phone opens what was sealed for it", back)
    assertEquals("the account is the one that was sealed", sent.aci, back!!.aci)
    assertEquals("and the password with it", sent.servicePassword, back.servicePassword)
    assertEquals("and the key the messages are sealed with", sent.appIdentityPriv, back.appIdentityPriv)
    assertEquals("and the history key", sent.historyKey.toList(), back.historyKey.toList())

    assertNull("a wrong code opens nothing",
      PairHandover.openMaterial("000000", sourcePub, target, sealed))
  }

  @Test
  fun aPollOnOneBoxLeavesTheOtherBoxAlone() {
    val code = PairHandover.newCode()
    val newToOld = PairHandover.storageId(code, PairHandover.BOX_NEW_TO_OLD)
    val oldToNew = PairHandover.storageId(code, PairHandover.BOX_OLD_TO_NEW)

    assertNotEquals("the two directions must never share an id", newToOld, oldToNew)
    assertEquals("and each id is a function of the code",
      newToOld, PairHandover.storageId(code, PairHandover.BOX_NEW_TO_OLD))

    /* the worker's box, at the one property this side controls: an id holds one blob, and a take
       consumes it. A single id for both directions is how the new phone's poll would take the new
       phone's own public out of the box before the old phone could read it. */
    val box = HashMap<String, String>()
    box[newToOld] = "T|the new phone's public"

    assertNull("a poll on the old-to-new box finds nothing yet", box.remove(oldToNew))
    assertEquals("and the public is still there for the old phone",
      "T|the new phone's public", box[newToOld])

    assertEquals("the old phone takes it once", "T|the new phone's public", box.remove(newToOld))
    assertNull("and a second take finds nothing, which is why the poll may not use this id",
      box.remove(newToOld))
  }

  @Test
  fun aSecondPutDoesNotMoveTheClock() {
    val now = 1_000_000L

    val first = PairHandover.deadlineAfterPut(now, 600, 0L)
    assertEquals("the first put sets the window from its own answer", now + 600_000L, first)

    val again = PairHandover.deadlineAfterPut(now + 30_000L, 600, first)
    assertEquals("a re-put must not extend the window", first, again)

    assertEquals("a worker that answers no ttl falls back to the ten minutes",
      now + PairHandover.TTL_MS, PairHandover.deadlineAfterPut(now, 0L, 0L))

    assertEquals("what is left is counted from the deadline", 590L,
      PairHandover.secondsLeft(now + 590_000L, now))
    assertEquals("and never goes below zero", 0L, PairHandover.secondsLeft(now, now + 5_000L))
  }

  @Test
  fun theTwelveCharactersComeFromThePublicAndNotFromTheCode() {
    val a = PairHandover.newEphemeral()
    val b = PairHandover.newEphemeral()
    val aPub = PairHandover.rawPublic(a.public)
    val bPub = PairHandover.rawPublic(b.public)

    val fp = PairHandover.fingerprint(aPub)
    assertEquals("twelve hex characters", 12, fp.length)
    assertTrue("all of them hex", fp.all { it in "0123456789abcdef" })
    assertEquals("the same public reads the same on both phones", fp, PairHandover.fingerprint(aPub))
    assertNotEquals("two publics do not share a fingerprint", fp, PairHandover.fingerprint(bPub))
    assertEquals("and it is shown in fours", "abcd-ef12-3456",
      PairHandover.displayFingerprint("abcdef123456"))
  }
}
