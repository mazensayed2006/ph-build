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

  @JvmStatic
  fun begin(label: String) {
    synchronized(starts) { starts[label] = SystemClock.elapsedRealtime() }
  }

  /** Ends the step [label] began, in milliseconds. Nothing is written when it was never begun. */
  @JvmStatic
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

  @JvmStatic
  fun note(label: String, ms: Long, always: Boolean = false) {
    if (!always && ms < SLOW_MS) return
    try {
      val main = Looper.myLooper() === Looper.getMainLooper()
      Trace.mark("perf." + label + "=" + ms + "ms" + if (main) " MAIN" else "")
    } catch (t: Throwable) {
      /* a measurement never breaks the thing it measures */
    }
  }

  /**
   * OURS: one screen, from the moment it is created to the moment it first draws.
   *
   * He reports navigation as a delay, and the trace could only name the chat: `chat.open` ends in
   * onResume, which runs before anything is on the glass, so the number it printed was the work done
   * and not the wait he feels. A screen's cost is its first frame, so this ends there - on the decor
   * view's first pre-draw, once - and every screen uses the same pair of points, which is what makes
   * the five numbers comparable at all.
   *
   * Called first thing in onCreate. A screen that never draws (an early finish) writes nothing,
   * which is honest: it was not a screen he waited for.
   */
  @JvmStatic
  fun screen(activity: android.app.Activity, label: String) {
    begin(label)
    try {
      val decor = activity.window.decorView
      decor.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
          try {
            decor.viewTreeObserver.removeOnPreDrawListener(this)
          } catch (t: Throwable) {
          }
          end(label)
          return true
        }
      })
    } catch (t: Throwable) {
      /* a measurement never breaks the thing it measures */
    }
  }
}
