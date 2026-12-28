package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.signal.core.util.logging.Log

/*
 * OURS. One row per step of the profile-picture path, where the report can see it.
 *
 * The picture has its own seal and its own two calls (`AvatarSeal`, `NativePicture`), and every way
 * it can stop used to stop quietly: the editor that never opened, the bytes that were never read
 * back, the upload the worker refused. "It stays a letter, whatever I try" (Telegram 251116583)
 * cannot be told apart from a picture that was uploaded and never drawn without a record, so this
 * writes one: the same diag table the media path writes to (`POST /api/diag/client`), rid `avatar`,
 * one row per step, the detail being the worker's key or the answer.
 *
 * Best effort, always on a thread of its own, never throws: a picture that cannot be reported on is
 * still a picture that must be able to save.
 */
object AvatarDiag {

  private val TAG = Log.tag(AvatarDiag::class.java)

  @JvmStatic
  fun mark(context: Context, step: String, detail: String) {
    val app = context.applicationContext
    /* THE PHONE'S OWN RING TOO. Every row went to the worker, which means the one place that could
       not show it was the log button on the phone that has the problem - the profile picture that
       never arrives left no line at all. The ring line carries the step and the worker's answer. */
    try {
      com.devicehealth.app.Trace.mark("avatar." + step + (if (detail.isEmpty()) "" else " " + detail.take(80)))
    } catch (t: Throwable) {
      /* the ring is a convenience, not the record */
    }
    Thread({
      try {
        // main-thread-ok: this is the thread started just above, never the UI
        runBlocking {
          HttpWorkerApi.forApp(app).diagClient("avatar", step, JSONObject().put("detail", detail))
        }
      } catch (t: Throwable) {
        Log.w(TAG, "the avatar step was not reported: " + step, t)
      }
    }, "avatar-diag").start()
  }
}
