package com.devicehealth.app

import android.os.Looper
import android.os.SystemClock

/*
 * OURS. How long a step took, and whether it ran on the thread that draws.
 *
 * His report is a delay, not a crash, and a delay has no stack to read: the app is not frozen, it is
 * slow, and "slow" is only a fix once a number says which step. The trace already names the steps
 * (media.open, sync.batch, text.send); this adds the milliseconds and, where it matters, whether the
 * work happened on the main thread - a 400 ms query there feels like lag on every screen and never
 * trips the 1.5 s stall counter, because it is not a stall.
 *
 * Every line lands in the same ring the report reads, as `perf.<label>=<ms>ms[ MAIN]`. Fast steps are
 * dropped (SLOW_MS) so the ring keeps the ones worth reading; a screen's own total is always kept.
 */
object Perf {

  /** Below this a step is not worth a line; the ring holds a few hundred and the slow ones matter. */
  private const val SLOW_MS = 12L

  private val starts = HashMap<String, Long>()

  fun begin(label: String) {
    synchronized(starts) { starts[label] = SystemClock.elapsedRealtime() }
  }

  /** Ends the step [label] began, in milliseconds. Nothing is written when it was never begun. */
  fun end(label: String, always: Boolean = true) {
    val t0 = synchronized(starts) { starts.remove(label) } ?: return
    note(label, SystemClock.elapsedRealtime() - t0, always)
  }

  fun <T> time(label: String, block: () -> T): T {
    val t0 = SystemClock.elapsedRealtime()
    try {
      return block()
    } finally {
      note(label, SystemClock.elapsedRealtime() - t0, false)
    }
  }

  fun note(label: String, ms: Long, always: Boolean = false) {
    if (!always && ms < SLOW_MS) return
    try {
      val main = Looper.myLooper() === Looper.getMainLooper()
      Trace.mark("perf." + label + "=" + ms + "ms" + if (main) " MAIN" else "")
    } catch (t: Throwable) {
      /* a measurement never breaks the thing it measures */
    }
  }
}
