package com.devicehealth.app.harness

import android.content.Context
import com.devicehealth.app.chat.BodySeal
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * THE SEND DOES NOT WAIT FOR THE KEY ANY MORE, AND THE KEY IS ASKED FOR ONCE.
 *
 * The defect this guards is the one in his trace: the conversation key was derived inside
 * `synchronized(BodySeal)` with the `/api/keys` call made from in there, so a send that wanted to
 * seal queued behind whatever else was fetching the key - the chat-open `MediaPipeline.prepare` on
 * its `media-key` thread - and a burst of callers paid a round trip each. The send is the one thing
 * he can feel, so both halves are asserted here.
 *
 * Neither test times anything as a pass condition. One counts requests; the other holds a fetch open
 * and asserts that a caller which needs no key comes back while it is still held. A slow machine
 * cannot make either pass, and the second cannot fail for being slow: the only way it fails is if the
 * caller blocks, which is the defect.
 */
@RunWith(RobolectricTestRunner::class)
class BodySealKeyFlightTest {

  private val app: Context get() = RuntimeEnvironment.getApplication()

  @After
  fun clearHook() {
    BodySeal.testPeerFetch = null
  }

  @Test
  fun `two callers at once ask the worker for the key once`() {
    val calls = AtomicInteger(0)
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    BodySeal.testPeerFetch = { _ ->
      calls.incrementAndGet()
      entered.countDown()
      /* the first fetch is held open, so the second caller has every opportunity to start its own */
      release.await()
      "peer-key"
    }

    val aboutToCall = CountDownLatch(2)
    val answers = arrayOfNulls<String>(2)
    val threads = (0..1).map { i ->
      Thread {
        aboutToCall.countDown()
        answers[i] = BodySeal.peerKeyOnceForTest(app)
      }
    }
    threads.forEach { it.start() }

    assertTrue("both callers reached the call", aboutToCall.await(10, TimeUnit.SECONDS))
    assertTrue("the fetch started", entered.await(10, TimeUnit.SECONDS))

    /* the fetch is still held open and the second caller has already called: if it started its own
       request the hook would have counted it */
    assertEquals("one fetch for two callers", 1, calls.get())
    assertTrue("the second caller is waiting on the same fetch, not on a second one",
      threads[1].isAlive || answers[1] != null)

    release.countDown()
    threads.forEach { it.join(10_000) }
    assertEquals("still one fetch after both returned", 1, calls.get())
  }

  @Test
  fun `a caller that needs no key does not wait for a fetch in flight`() {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    BodySeal.testPeerFetch = { _ ->
      entered.countDown()
      release.await()
      "peer-key"
    }

    val fetcher = Thread { BodySeal.peerKeyOnceForTest(app) }
    fetcher.start()
    assertTrue("the fetch started", entered.await(10, TimeUnit.SECONDS))

    /* a caller that only reads what is held - the write path, `forget`, `adopt` - takes the monitor
       for the length of a field read, not for the length of a network call */
    val reader = Thread { BodySeal.heldCipherFor(app) }
    reader.start()
    reader.join(10_000)
    assertFalse("a caller that needs no key must not queue behind the fetch", reader.isAlive)

    release.countDown()
    fetcher.join(10_000)
    assertFalse("the fetch itself finished", fetcher.isAlive)
  }
}
