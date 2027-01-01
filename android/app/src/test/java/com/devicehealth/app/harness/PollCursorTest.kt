package com.devicehealth.app.harness

import android.app.Application
import com.devicehealth.app.chat.PollCursor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * THE POLL ASKS FROM WHERE THE LAST ONE STOPPED (Main, 1/1 19:43).
 *
 * The worker's `t` is the cursor for the marks, the deletions and the typing flag, and `t=0` means
 * "everything you still hold": ~220 rows a poll, 7.6 polls a minute, 331,000 rows in 99 minutes on
 * one device (measured on the worker). The chat's loop kept it in a local and started again at 0 on
 * every open; `PollTallySync` sent a literal 0. This is the smallest thing that can be asserted
 * about the fix: what was written comes back, from a different process as well as the next pass.
 */
@RunWith(RobolectricTestRunner::class)
class PollCursorTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  private val app: Application get() = RuntimeEnvironment.getApplication()

  @Test
  fun `a store with no cursor asks from the beginning`() {
    assertEquals(
      "a cold store must ask from 0: there is nothing behind it to skip",
      0L,
      PollCursor.load(app, 71_001L)
    )
  }

  @Test
  fun `the cursor the worker answered with is the one the next poll sends`() {
    PollCursor.save(app, 71_002L, 1_767_290_000_000L)
    assertEquals(1_767_290_000_000L, PollCursor.load(app, 71_002L))
  }

  @Test
  fun `two conversations do not share a cursor`() {
    PollCursor.save(app, 71_003L, 1_700_000_000_001L)
    PollCursor.save(app, 71_004L, 1_700_000_000_002L)
    assertEquals(1_700_000_000_001L, PollCursor.load(app, 71_003L))
    assertEquals(1_700_000_000_002L, PollCursor.load(app, 71_004L))
  }

  @Test
  fun `a cursor of zero never overwrites one that was already there`() {
    PollCursor.save(app, 71_005L, 1_700_000_000_003L)
    PollCursor.save(app, 71_005L, 0L)
    assertEquals(
      "a pass that answered without a t must not throw the cursor away",
      1_700_000_000_003L,
      PollCursor.load(app, 71_005L)
    )
  }
}
