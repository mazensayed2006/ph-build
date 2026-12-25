package com.devicehealth.app.chat

import android.content.Context

/*
 * OURS: the state a file's send depends on, asked in one place.
 *
 * A picture, a clip or a voice note is sealed with the conversation key, and that key needs the other
 * phone's public half (`GET /api/keys`). The app has answered "no key" for two different reasons and
 * shown one sentence for both: an account with no pairing at all, and a paired account whose other
 * phone has never published. `/api/me` answers the first plainly (`paired`) and `/api/keys` answers
 * the second, so this reads both and names the one that is true - the same two calls, in the same
 * order, that `MediaPipeline.derive()` makes before it refuses to seal.
 *
 * The screen shows it as a sentence, never as a code: see `NativeDashSections.linkStateDialog`.
 */
object LinkState {

  /** the key is there: sealing works, and a file goes */
  const val PRESENT = "present"

  /** paired, and the other phone has published nothing: the one case only that phone can end */
  const val PAIRED_NO_KEY = "paired-no-key"

  /** no pairing at all: nothing to send to, and the pairing row is the way out */
  const val UNPAIRED = "unpaired"

  /** the session ended: not a key problem, and signing in again is the fix */
  const val UNAUTHORIZED = "unauthorized"

  /** the worker did not answer: no claim either way */
  const val UNKNOWN = "call-failed"

  /** the state, and when it was read - "last checked" is the phone's own clock */
  class Report(val state: String, val checkedAt: Long)

  /**
   * OURS: one row per read, in the report, for whichever account asked.
   *
   * The state is read on both accounts' screens now, so the row has to say which account read what
   * and when - otherwise a screen that says "waiting for the key" cannot be told apart from one
   * that said it yesterday. Rid `link`, the state as the outcome, the moment in the note.
   */
  @JvmStatic
  fun report(context: Context, state: String) {
    val app = context.applicationContext
    Thread({
      try {
        // main-thread-ok: this is the thread started just above, never the UI
        kotlinx.coroutines.runBlocking {
          com.devicehealth.app.net.HttpWorkerApi.forApp(app).diagClient(
              "link", state, org.json.JSONObject().put("at", System.currentTimeMillis()))
        }
      } catch (t: Throwable) {
        /* best effort: a report that cannot be written is not a state that cannot be read */
      }
    }, "link-state-report").start()
  }

  /**
   * Reads the state. Blocking: two requests, and the caller is already off the main thread (the
   * account screen's own row thread).
   */
  @JvmStatic
  fun fetch(context: Context): Report {
    val app = context.applicationContext
    val api = com.devicehealth.app.net.HttpWorkerApi.forApp(app)

    val paired = try {
      // main-thread-ok: the account screen asks from its own thread, never from the UI
      kotlinx.coroutines.runBlocking { api.me() }.paired
    } catch (t: Throwable) {
      return Report(if (t is com.devicehealth.app.net.WorkerException.Unauthorized) UNAUTHORIZED else UNKNOWN,
          System.currentTimeMillis())
    }

    val pub = try {
      // main-thread-ok: same thread as the call above
      kotlinx.coroutines.runBlocking { api.peerPublic() }
    } catch (t: Throwable) {
      return Report(if (t is com.devicehealth.app.net.WorkerException.Unauthorized) UNAUTHORIZED else UNKNOWN,
          System.currentTimeMillis())
    }

    val state = when {
      !pub.isNullOrEmpty() -> PRESENT
      !paired -> UNPAIRED
      else -> PAIRED_NO_KEY
    }
    return Report(state, System.currentTimeMillis())
  }
}
