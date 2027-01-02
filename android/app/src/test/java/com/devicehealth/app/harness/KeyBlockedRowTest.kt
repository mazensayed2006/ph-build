package com.devicehealth.app.harness

import android.app.Application
import com.devicehealth.app.chat.KeyCarrier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A ROW THAT FAILED BECAUSE NO KEY WAS HELD IS HELD, NOT FORGIVEN (Main, 2/1).
 *
 * The peer key lived in memory with a TTL, so a send that started before the chat had been opened
 * got Sealed.NoKey, the row was marked failed, and nothing ever tried it again - the message stayed
 * red until a person tapped it. The pin is on disk now and the seal derives from it, so the two
 * things this can prove without a device are the record and the hand-off: the row is written down
 * with its reason, and the one retry path that already exists takes the list and clears it.
 *
 * NOT PROVEN HERE: that the sealed body actually leaves. That needs the worker and the other phone.
 */
@RunWith(RobolectricTestRunner::class)
class KeyBlockedRowTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  private val app: Application get() = RuntimeEnvironment.getApplication()

  @Test
  fun `a row that failed with no key is written down, with the reason it failed`() {
    KeyCarrier.noteBlockedRow(app, 4_242L, "no-key")
    assertEquals(
      "the row has to be on the list, or the flush below has nothing to send",
      listOf(4_242L),
      KeyCarrier.blockedRows(app)
    )
  }

  @Test
  fun `the same row noted twice is on the list once`() {
    KeyCarrier.noteBlockedRow(app, 4_243L, "no-key")
    KeyCarrier.noteBlockedRow(app, 4_243L, "no-key")
    assertEquals(listOf(4_243L), KeyCarrier.blockedRows(app))
  }

  @Test
  fun `the flush takes the whole list and leaves nothing behind`() {
    KeyCarrier.noteBlockedRow(app, 4_244L, "no-key")
    KeyCarrier.noteBlockedRow(app, 4_245L, "key-changed")
    assertEquals(2, KeyCarrier.blockedRows(app).size)
    KeyCarrier.flushBlocked(app)
    // the flush starts its own thread; what this asserts is the hand-off, which happens before it
    assertEquals(
      "the list is taken before the thread runs, so a second flush cannot send the same rows twice",
      emptyList<Long>(),
      KeyCarrier.blockedRows(app)
    )
  }

  @Test
  fun `nothing pinned means nothing to derive from`() {
    assertEquals(
      "a phone that has never seen the peer's key has nothing on disk to seal to, and says so",
      "",
      KeyCarrier.pinnedPeerKey(app)
    )
    assertTrue(KeyCarrier.blockedRows(app).isEmpty())
  }
}
