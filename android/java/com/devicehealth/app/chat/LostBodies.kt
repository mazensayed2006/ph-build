package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log

/*
 * OURS. The bodies that will never open, removed once, by themselves.
 *
 * He was shown messages that could not be read and asked to delete the ones that are lost for good.
 * He said yes and asked for it to happen without pressing anything - he does not want to go through
 * flows - so this runs on its own, once per install, and it only removes what has already been
 * proved unopenable.
 *
 * The proof is a pass, not a guess: `SealedBodyRetry.runNow` with the other phone's key refreshed and
 * every backoff ignored, so each waiting envelope is tried against the keys this phone can derive, in
 * the same session. Only if that pass finished with nothing skipped - no unreachable key, no row left
 * waiting - does anything get removed. If the pass cannot run (no network, no session, a worker that
 * refused), nothing is removed at all and the next launch tries again.
 *
 * Removal is the worker's own delete-for-me: the row is hidden for this account and the sender's copy
 * is left alone, because a message this phone cannot read is his to forget, not his to take back from
 * the other phone. The phone's copy goes the way every hidden row goes - the next thread read answers
 * the id in `removed` and the store drops the row with it.
 *
 * The counts - tried, opened, removed - are one line, in Diagnostics and in the trace.
 */
object LostBodies {

  private val TAG = Log.tag(LostBodies::class.java)

  /** The preferences the session already lives in. */
  private const val PREFS = "ph"

  /** The pass has finished for this install. It never runs twice, whatever it decided. */
  private const val DONE = "lost_bodies_v1"

  /** The line Diagnostics shows. */
  private const val LINE = "lost_bodies_line"

  /** The most rows one run will remove; the rest wait for the next launch. */
  private const val MAX_REMOVE = 200

  /** Runs at most once per install, off the main thread: it opens envelopes and calls the worker. */
  fun once(context: Context) {
    val app = context.applicationContext
    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    if (prefs.getBoolean(DONE, false)) return

    try {
      Thread({
        try {
          runNow(app)
        } catch (t: Throwable) {
          /* nothing removed, the flag stays unset, and the next launch carries on */
          Trace.mark("lost.pass error " + t.javaClass.simpleName)
          Log.w(TAG, "the unreadable bodies were not removed", t)
        }
      }, "lost-bodies").start()
    } catch (t: Throwable) {
      Trace.mark("lost.pass no-thread " + t.javaClass.simpleName)
    }
  }

  /** The line Diagnostics shows, or "" when the pass has not finished. */
  fun line(context: Context): String =
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(LINE, "").orEmpty()

  private fun runNow(app: Context) {
    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val store = SealedBodyStore.of(app)

    val before = store.pending()
    if (before.isEmpty()) {
      prefs.edit().putBoolean(DONE, true).putString(LINE, "tried 0, opened 0, removed 0").apply()
      Trace.mark("lost.pass none")
      return
    }

    val startedAt = System.currentTimeMillis()
    val opened = SealedBodyRetry.runNow(app, refreshPeerKey = true, force = true)

    /* THE PROOF, OR NOTHING. A pass that skipped a row learned nothing about it, so nothing is
       removed on its word - and the flag stays unset so the next launch tries again. */
    if (SealedBodyRetry.lastCompletePass(app) < startedAt) {
      Trace.mark("lost.pass unproven tried=" + before.size)
      return
    }

    val api = HttpWorkerApi.forApp(app)
    var removed = 0
    var failed = false
    for (row in store.pending()) {
      if (removed >= MAX_REMOVE) break
      val hidden = try {
        // main-thread-ok: this runs on the pass's own thread, never the UI
        runBlocking { api.hideMessage(row.workerId) }
      } catch (t: Throwable) {
        false
      }
      if (!hidden) {
        failed = true
        break
      }
      store.markState(row.workerId, SealedBodyStore.State.GONE, "removed-lost")
      removed++
    }

    val line = "tried " + before.size + ", opened " + opened + ", removed " + removed
    prefs.edit().putString(LINE, line).apply()
    if (!failed) prefs.edit().putBoolean(DONE, true).apply()
    Trace.mark("lost.pass " + line)
    Log.i(TAG, "unreadable bodies: " + line)
  }
}
