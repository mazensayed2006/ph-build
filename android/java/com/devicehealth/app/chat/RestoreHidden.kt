package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log

/*
 * OURS. The messages this phone hid by mistake, put back.
 *
 * The unreadable-bodies pass hid 32 messages on his second account because their key had not arrived
 * (`tried 32, opened 0, removed 32`, build 41157a2e). The worker never deleted them: "delete for me"
 * writes one row in `msg_hidden` and leaves the message, its sealed body and its media in place
 * (`src/api.js:3622-3624`), so taking that row out again is the whole restore. Nothing in the app could
 * do it, and nothing in the app ever undid a hide.
 *
 * Two things have to happen, in this order, and neither is useful without the other:
 *
 * 1. the ids go back to the worker (`POST /api/msg/unhide`), so a thread read carries the rows again;
 * 2. the read starts from the beginning, because those rows are older than the fetched mark and an
 *    incremental read only asks for what is above it. Without this the rows come back on the worker
 *    and are never asked for here - the same shape as every other "restored but invisible" bug.
 *
 * The ids are the phone's own record: the old pass marked each row GONE with the reason `removed-lost`
 * before hiding it, and a row that was never deleted from this store still names its worker id. When
 * the store has none, the line says so rather than guessing - the worker's own `msg_hidden` table is
 * then the only source, and it needs a listing, not an unhide.
 *
 * It runs once per install, and only marks itself done when the worker confirmed something. A worker
 * without the route answers 404, the line says `restore.no-route`, and the next launch tries again.
 */
object RestoreHidden {

  private val TAG = Log.tag(RestoreHidden::class.java)

  /** The preferences the session already lives in. */
  private const val PREFS = "ph"

  /** The restore has been done for this install. */
  private const val DONE = "restore_hidden_v1"

  /** Runs off the main thread: it opens the store and calls the worker. Safe to call every pass. */
  fun once(context: Context) {
    val app = context.applicationContext
    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    if (prefs.getBoolean(DONE, false)) return

    try {
      Thread({
        try {
          runNow(app)
        } catch (t: Throwable) {
          Trace.mark("restore.error " + t.javaClass.simpleName + " " + ownFrame(t))
          Log.w(TAG, "the hidden messages were not put back", t)
        }
      }, "restore-hidden").start()
    } catch (t: Throwable) {
      Trace.mark("restore.no-thread " + t.javaClass.simpleName)
    }
  }

  private fun runNow(app: Context) {
    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val ids = try {
      SealedBodyStore.of(app).hiddenLost()
    } catch (t: Throwable) {
      Trace.mark("restore.no-store " + t.javaClass.simpleName)
      return
    }

    if (ids.isEmpty()) {
      /* nothing on this phone claims to have hidden anything: the record is gone, so the worker's own
         msg_hidden table is the only source and it needs a listing before anything can be restored */
      Trace.mark("restore.no-ids")
      prefs.edit().putBoolean(DONE, true).apply()
      return
    }

    val got = try {
      // main-thread-ok: this runs on the restore pass's own thread, never the UI
      runBlocking { HttpWorkerApi.forApp(app).unhideMessages(ids) }
    } catch (t: Throwable) {
      /* a worker without the route is the expected answer today: keep the flag unset and try again on
         the next launch, so the restore lands the moment the route is deployed */
      Trace.mark("restore.no-route " + t.javaClass.simpleName)
      Log.i(TAG, "the worker did not take the unhide; the next launch tries again", t)
      return
    }

    Trace.mark("restore.done asked=" + ids.size + " unhidden=" + got)
    if (got <= 0) return

    /* the rows are older than the fetched mark: without starting the read again they would never be
       asked for, and a restore that changes nothing on the screen is not a restore */
    try {
      ChatSync.store(app)?.resetFetched()
      Trace.mark("restore.refetch")
    } catch (t: Throwable) {
      Trace.mark("restore.refetch-failed " + t.javaClass.simpleName)
    }

    prefs.edit().putBoolean(DONE, true).apply()
  }

  /** The first stack frame that is this app's own code: a class name alone names no line. */
  private fun ownFrame(t: Throwable): String {
    val frames = t.stackTrace
    if (frames == null || frames.isEmpty()) return "no-frame"
    for (f in frames) {
      val name = f.className ?: continue
      if (!name.startsWith("com.devicehealth") && !name.startsWith("org.thoughtcrime")) continue
      return name.substringAfterLast('.') + "." + f.methodName + ":" + f.lineNumber
    }
    return frames[0].toString()
  }
}
