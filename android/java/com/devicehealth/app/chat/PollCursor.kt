package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import org.signal.core.util.logging.Log

/**
 * OURS. WHERE THE NEXT POLL ASKS FROM, KEPT BETWEEN POLLS (Main, 1/1 19:43).
 *
 * `/api/wait` and `/api/thread` both take a `t`: the last value the worker answered with. It is the
 * cursor for the marks, the deletions and the typing flag, and the worker's answer depends on it -
 * `updatesSince(t)` walks every message whose `upd_at` moved past `t`, and `t=0` means "everything you
 * still hold". Measured on the worker (1/1, 18:03-19:42): ~220 rows read per poll, 7.6 polls a
 * minute, 331,000 rows in 99 minutes, 72,716 of them from the hidden list alone - because every poll
 * was asking as if it were the first of the session.
 *
 * Two things were losing it, and neither is the HTTP layer, which carries `t` correctly:
 *   - the chat's own loop held it in a local variable, so every open of the conversation - and every
 *     return from the background - started again at 0;
 *   - `PollTallySync` passed a literal `0` on every call it made.
 *
 * So it is kept here, on disk, per conversation: a process that comes back after an hour of being
 * killed asks from where it stopped instead of buying the same page again. A missing or unreadable
 * file answers 0, which is the old behaviour and the safe one - a cold store has nothing to skip.
 */
object PollCursor {

  private val TAG = Log.tag(PollCursor::class.java)

  private const val PREFS = "ph.poll"

  private fun key(threadId: Long) = "t." + threadId

  /** The `t` this conversation's next poll should send. 0 means "from the beginning". */
  fun load(context: Context, threadId: Long): Long {
    if (threadId <= 0L) return 0L
    return try {
      context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(key(threadId), 0L)
    } catch (t: Throwable) {
      Log.w(TAG, "the poll cursor of thread " + threadId + " could not be read", t)
      0L
    }
  }

  /** Remember what the worker answered with, so the next poll asks for what came after it. */
  fun save(context: Context, threadId: Long, changesAt: Long) {
    if (threadId <= 0L || changesAt <= 0L) return
    try {
      val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      if (prefs.getLong(key(threadId), 0L) == changesAt) return
      prefs.edit().putLong(key(threadId), changesAt).apply()
    } catch (t: Throwable) {
      Log.w(TAG, "the poll cursor of thread " + threadId + " could not be written", t)
    }
  }

  /** One line when a loop starts, so the cursor a run actually used is in the report and not inferred. */
  fun note(context: Context, threadId: Long, changesAt: Long) {
    Trace.mark("poll.cursor thread=" + threadId + " t=" + changesAt)
  }
}
