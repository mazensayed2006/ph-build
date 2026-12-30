package com.devicehealth.app.harness

import com.devicehealth.app.chat.KeyCarrier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * THE TWO READS, 173ms APART, ON ONE INSTALL - AND THE PHONE THAT WAS TOLD IT HAD NO KEY IT HAD.
 *
 * What the ring showed (run 52731692290, one process, one ring file, threads named):
 *
 *   107.860  identity.jwk.absent pub:empty                       pool-10-thread-1
 *   107.932  identity.aci.generated                              Thread-15
 *   107.963  identity.made                                       pool-10-thread-1
 *   108.671  key.published                                       pool-10-thread-1
 *   108.844  identity.adopted source=none reason=published-key    Thread-15
 *
 * The mint and the publish happen on the publisher's executor; 173ms later the sign-in thread decides
 * that a key is published and this phone has none - on the same install, after the mint wrote the
 * blob. `settle` read `hasIdentity` before it asked the worker, and decided from that stale answer.
 *
 * The interleave below is CONTROLLED, not hoped for: the worker answer itself does the minting, so the
 * order is fixed by the test rather than by scheduling luck. On the old code this fails, because the
 * decision never looks at `hasIdentity` again; on the re-read it passes.
 */
class IdentityDecisionTest {

    @Test
    fun a_phone_that_gained_an_identity_while_the_worker_was_asked_is_not_told_it_has_none() {
        val has = AtomicBoolean(false)
        val minted = AtomicBoolean(false)

        val verdict = KeyCarrier.decideWithoutIdentity(
            hasIdentity = { has.get() },
            publishedKeyState = {
                /* THE OTHER THREAD, INSIDE THE WINDOW. Between settle's first read and its decision,
                   the publisher minted the pair and published it: the identity now exists, and the
                   worker now answers "a key is published". */
                has.set(true)
                minted.set(true)
                1
            },
            mint = { throw AssertionError("it must never mint over a published key") }
        )

        assertEquals("the test has to have run the interleave", true, minted.get())
        assertNotEquals(
            "this phone holds the identity by the time the decision is taken, so telling it to go and " +
                "restore from the words is wrong - it was exactly what his run showed",
            KeyCarrier.NEEDS_CODE,
            verdict
        )
    }

    @Test
    fun a_phone_that_still_has_no_identity_after_the_answer_is_still_told_where_the_key_is() {
        /* The ordinary case must not change: nothing minted, a key is published for the account, so
           the person is told the key is elsewhere. The re-read must not swallow this. */
        val verdict = KeyCarrier.decideWithoutIdentity(
            hasIdentity = { false },
            publishedKeyState = { 1 },
            mint = { throw AssertionError("no mint when a key is published") }
        )
        assertEquals(KeyCarrier.NEEDS_CODE, verdict)
    }

    @Test
    fun nothing_published_means_this_phone_makes_the_pair() {
        val made = AtomicBoolean(false)
        val verdict = KeyCarrier.decideWithoutIdentity(
            hasIdentity = { made.get() },
            publishedKeyState = { 0 },
            mint = { made.set(true); true }
        )
        assertEquals(KeyCarrier.MINTED, verdict)
    }

    @Test
    fun a_worker_that_cannot_answer_makes_nothing() {
        val calls = AtomicInteger(0)
        val verdict = KeyCarrier.decideWithoutIdentity(
            hasIdentity = { false },
            publishedKeyState = { 2 },
            mint = { calls.incrementAndGet(); true }
        )
        assertEquals(KeyCarrier.NO_IDENTITY, verdict)
        assertEquals("nothing may be minted on a guess", 0, calls.get())
    }

    @Test
    fun the_mint_that_did_not_take_is_a_failure_not_a_success() {
        val verdict = KeyCarrier.decideWithoutIdentity(
            hasIdentity = { false },
            publishedKeyState = { 0 },
            mint = { false }
        )
        assertEquals(KeyCarrier.FAILED, verdict)
    }

    /**
     * The same interleave with real threads rather than lambdas, so the window is not a fiction of the
     * test: A is inside the decision while B mints and publishes. Whichever order the scheduler picks,
     * the answer must never be `needs-code` for a phone that holds the identity when it decides.
     */
    @Test
    fun the_same_window_holds_when_the_two_threads_are_real() {
        val has = AtomicBoolean(false)
        val insideTheWindow = CountDownLatch(1)
        val minted = CountDownLatch(1)

        val publisher = Thread {
            insideTheWindow.await(5, TimeUnit.SECONDS)
            has.set(true)          // the mint
            minted.countDown()     // and the publish
        }
        publisher.start()

        val verdict = KeyCarrier.decideWithoutIdentity(
            hasIdentity = { has.get() },
            publishedKeyState = {
                insideTheWindow.countDown()
                minted.await(5, TimeUnit.SECONDS)
                1
            },
            mint = { throw AssertionError("no mint over a published key") }
        )
        publisher.join(5000)

        assertEquals("the publisher must have run", true, has.get())
        assertNotEquals("the phone holds the identity it is being told it lacks", KeyCarrier.NEEDS_CODE, verdict)
    }
}
