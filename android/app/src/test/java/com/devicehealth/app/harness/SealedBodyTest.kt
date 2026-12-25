package com.devicehealth.app.harness

import android.content.Context
import com.devicehealth.app.R
import com.devicehealth.app.chat.BodySeal
import com.devicehealth.app.chat.SealedBodyRetry
import com.devicehealth.app.chat.SealedBodyStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The four states a sealed body can be in, and the store that keeps it until it opens.
 *
 * The bug these exist for: a body that arrived while the two phones disagreed about keys was opened
 * once, at write time, and the failure was written into the row as a fixed sentence. The envelope was
 * thrown away, so nothing could ever open it again, and every message from that period still reads
 * "cannot be opened" on the phone.
 *
 * Everything external is faked: the reader is installed through `BodySeal.testReader`, so no worker,
 * no identity key and no HTTP is involved. What is real is the store, the states and the sentences.
 */
@RunWith(RobolectricTestRunner::class)
class SealedBodyTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        context.deleteDatabase("sealed-bodies.db")
        SealedBodyStore.resetForTest()
        BodySeal.testReader = null
        context.getSharedPreferences("ph", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        BodySeal.testReader = null
        SealedBodyStore.resetForTest()
    }

    // ---------------------------------------------------------------------------------------------
    // what a body turns out to be
    // ---------------------------------------------------------------------------------------------

    @Test
    fun aBodyThatWasNeverSealedIsPlainWords() {
        val answer = BodySeal.inspect(context, "hello there")

        assertTrue("an unsealed body is words, not a failure: $answer", answer is BodySeal.Open.Plain)
    }

    @Test
    fun thePagesOwnEnvelopesAreLegacyAndSaidSo() {
        val ratchet = BodySeal.inspect(context, "E2:{\"session\":1}")
        val passphrase = BodySeal.inspect(context, "E1:abcdef")

        assertEquals(BodySeal.Open.Locked(BodySeal.Reason.LEGACY_RATCHET), ratchet)
        assertEquals(BodySeal.Open.Locked(BodySeal.Reason.LEGACY_PASSPHRASE), passphrase)
    }

    @Test
    fun anEnvelopeThisBuildCannotReadIsNotRetriedForever() {
        /* not base64 at all, and base64 that is not the conversation envelope */
        assertEquals(
            BodySeal.Open.Locked(BodySeal.Reason.BAD_ENVELOPE),
            BodySeal.inspect(context, "E3:not base64 !!")
        )
        assertEquals(
            BodySeal.Open.Locked(BodySeal.Reason.BAD_ENVELOPE),
            BodySeal.inspect(context, "E3:QUJD")
        )
    }

    // ---------------------------------------------------------------------------------------------
    // the store
    // ---------------------------------------------------------------------------------------------

    @Test
    fun theEnvelopeIsKeptAndTheRowIsWaiting() {
        val store = SealedBodyStore.of(context)

        store.put(41L, null, "E3:abc", SealedBodyStore.State.PENDING, "no-key")

        val row = store.get(41L)
        assertNotNull("the envelope has to be here or it is lost for good", row)
        assertEquals("E3:abc", row!!.envelope)
        assertEquals(SealedBodyStore.State.PENDING, row.state)
        assertEquals(1, store.pendingCount())
    }

    @Test
    fun writingTheSameEnvelopeTwiceKeepsTheFirstSighting() {
        val store = SealedBodyStore.of(context)
        store.put(41L, null, "E3:abc", SealedBodyStore.State.PENDING, null)
        val first = store.get(41L)!!

        store.put(41L, 7L, "E3:abc", SealedBodyStore.State.PENDING, "wrong-key")
        val again = store.get(41L)!!

        assertEquals("the row id is remembered once the insert answered", 7L, again.rowId!!)
        assertEquals("the first sighting is not rewritten", first.firstSeenAt, again.firstSeenAt)
        assertEquals(1, store.all().size)
    }

    @Test
    fun openedBodiesLeaveTheWaitingList() {
        val store = SealedBodyStore.of(context)
        store.put(41L, null, "E3:abc", SealedBodyStore.State.PENDING, null)

        store.markOpened(41L)

        assertEquals(0, store.pendingCount())
        assertEquals(SealedBodyStore.State.OPENED, store.get(41L)!!.state)
    }

    @Test
    fun anAttemptCountsAndKeepsTheReason() {
        val store = SealedBodyStore.of(context)
        store.put(41L, null, "E3:abc", SealedBodyStore.State.PENDING, null)

        store.noteAttempt(41L, "wrong-key")

        val row = store.get(41L)!!
        assertEquals(1, row.attempts)
        assertEquals("wrong-key", row.reason)
        assertEquals(SealedBodyStore.State.PENDING, row.state)
    }

    // ---------------------------------------------------------------------------------------------
    // the retry pass
    // ---------------------------------------------------------------------------------------------

    @Test
    fun aBodyWhoseKeyIsStillMissingStaysWaitingWithItsReason() {
        val store = SealedBodyStore.of(context)
        store.put(41L, null, "E3:abc", SealedBodyStore.State.PENDING, null)
        BodySeal.testReader = { _, _ -> BodySeal.Open.Locked(BodySeal.Reason.NO_KEY) }

        val opened = SealedBodyRetry.runNow(context, refreshPeerKey = false)

        assertEquals("nothing opened", 0, opened)
        val row = store.get(41L)!!
        assertEquals("still waiting, not failed for good", SealedBodyStore.State.PENDING, row.state)
        assertEquals("no-key", row.reason)
        assertEquals(1, row.attempts)
    }

    @Test
    fun aLegacyBodyStopsBeingRetried() {
        val store = SealedBodyStore.of(context)
        store.put(41L, null, "E2:{}", SealedBodyStore.State.PENDING, null)
        BodySeal.testReader = { _, _ -> BodySeal.Open.Locked(BodySeal.Reason.LEGACY_RATCHET) }

        SealedBodyRetry.runNow(context, refreshPeerKey = false)

        assertEquals("the page's key does not exist here: no more attempts", SealedBodyStore.State.LEGACY, store.get(41L)!!.state)
        assertEquals(0, store.pendingCount())
    }

    @Test
    fun anEnvelopeWithNoRowToWriteIntoIsNotMarkedOpened() {
        val store = SealedBodyStore.of(context)
        store.put(41L, null, "E3:abc", SealedBodyStore.State.PENDING, null)
        BodySeal.testReader = { _, _ -> BodySeal.Open.Opened("the words") }

        val opened = SealedBodyRetry.runNow(context, refreshPeerKey = false)

        assertEquals("there is no row to put the words in, so nothing was opened", 0, opened)
        assertEquals("and the envelope is still here for the next pass", SealedBodyStore.State.PENDING, store.get(41L)!!.state)
    }

    // ---------------------------------------------------------------------------------------------
    // the sentences
    // ---------------------------------------------------------------------------------------------

    @Test
    fun everyReasonHasASentenceAndTheTwoWaitingOnesDiffer() {
        val noKey = SealedBodyRetry.sentenceFor(context, BodySeal.Reason.NO_KEY)
        val wrong = SealedBodyRetry.sentenceFor(context, BodySeal.Reason.WRONG_KEY)
        val legacy = SealedBodyRetry.sentenceFor(context, BodySeal.Reason.LEGACY_RATCHET)
        val bad = SealedBodyRetry.sentenceFor(context, BodySeal.Reason.BAD_ENVELOPE)

        assertTrue("no sentence may be empty", listOf(noKey, wrong, legacy, bad).none { it.isBlank() })
        assertEquals("waiting for a key and holding the wrong one say different things", 2, setOf(noKey, wrong).size)
        assertFalse("a temporary failure must not read like a permanent one", noKey == legacy)
    }

    @Test
    fun theOldBuildsSentenceIsRecognisedSoItsRowsCanBeRepaired() {
        /* the exact wording rows on the phone carry, which is why this string does not change */
        val old = context.getString(R.string.chat_body_locked)

        assertTrue(SealedBodyRetry.isLockedSentence(context, old))
        assertTrue(SealedBodyRetry.isLockedSentence(context, context.getString(R.string.chat_body_locked_key)))
        assertFalse("real words are not a locked sentence", SealedBodyRetry.isLockedSentence(context, "hello"))
        assertFalse(SealedBodyRetry.isLockedSentence(context, null))
    }

    @Test
    fun theTwoWaitingReasonsAreTheOnesThatCanChange() {
        assertEquals(SealedBodyStore.State.PENDING, SealedBodyRetry.stateOf(BodySeal.Reason.NO_KEY))
        assertEquals(SealedBodyStore.State.PENDING, SealedBodyRetry.stateOf(BodySeal.Reason.WRONG_KEY))
        assertEquals(SealedBodyStore.State.LEGACY, SealedBodyRetry.stateOf(BodySeal.Reason.LEGACY_RATCHET))
        assertEquals(SealedBodyStore.State.LEGACY, SealedBodyRetry.stateOf(BodySeal.Reason.LEGACY_PASSPHRASE))
        assertEquals(SealedBodyStore.State.GONE, SealedBodyRetry.stateOf(BodySeal.Reason.BAD_ENVELOPE))
    }

    @Test
    fun aBodyThatIsGoneIsNotWaitingForAnything() {
        val store = SealedBodyStore.of(context)
        store.put(41L, null, "", SealedBodyStore.State.GONE, "missing")

        assertNull("nothing to retry", store.pending().firstOrNull())
        assertEquals(0, store.pendingCount())
    }
}
