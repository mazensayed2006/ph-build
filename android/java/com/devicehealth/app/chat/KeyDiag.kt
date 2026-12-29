package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.signal.core.util.logging.Log
import java.util.concurrent.ConcurrentHashMap

/*
 * OURS. One row every time a body or a file looks for its key and does not find one.
 *
 * Why it exists: on 27 Dec at 02:54:36, thirty-one text bodies locked inside a second and a half,
 * every one of them `why:"no_key"` - and not one row anywhere said why there was no key. The path
 * never found one, so it never derived, so the media path's own `key` step never ran either. Absence
 * was the only signal, and absence cannot tell three different things apart:
 *
 *   no-identity      this phone has no identity blob at all (Ek.load is empty)
 *   identity-unavailable  the blob is there and its private half will not come out of the keystore
 *   no-peer-key      this phone has its identity and the other phone has published nothing
 *   call-failed      the key call itself failed, which says nothing about whether a key exists
 *   not-fetched      the caller asked for a key it was told not to fetch
 *   main-thread      the derivation was asked for on the UI thread and refused
 *   no-cipher        a peer key was there and the derivation still produced nothing
 *
 * The reason goes to the worker's diag table under rid `key`, and into the phone's own ring, which is
 * the one place that can be read from the phone itself. Rate limited per reason: a redraw of a locked
 * conversation must not become a hundred rows.
 *
 * Best effort, its own thread, never throws: a message that cannot be reported on is still a message.
 */
object KeyDiag {

  private val TAG = Log.tag(KeyDiag::class.java)

  /** One row per reason per window. The first one is the interesting one. */
  private const val MIN_GAP_MS = 10_000L

  private val lastAt = ConcurrentHashMap<String, Long>()

  /**
   * OURS: the reason of the most recent miss, whether or not the row was rate limited.
   *
   * The rate limit is right for the worker's table and wrong for a caller that has to say WHY a file
   * had no key: `MediaPipeline` asks for the sentence a failed upload shows, and a suppressed row must
   * not turn "the other phone has published nothing" into "no key".
   */
  @Volatile
  private var last: String = ""

  @JvmStatic
  fun lastReason(): String = last

  @JvmStatic
  fun missing(context: Context?, why: String) {
    if (context == null) return
    last = why
    val app = context.applicationContext
    val now = System.currentTimeMillis()
    val was = lastAt.put(why, now)
    if (was != null && now - was < MIN_GAP_MS) return

    try {
      com.devicehealth.app.Trace.mark("key." + why)
    } catch (t: Throwable) {
      /* the ring is a convenience, not the record */
    }

    try {
      Thread({
        try {
          // main-thread-ok: this is the thread started just above, never the UI
          runBlocking {
            HttpWorkerApi.forApp(app).diagClient("key", "missing", JSONObject().put("why", why))
          }
        } catch (t: Throwable) {
          Log.w(TAG, "the missing key was not reported: " + why, t)
        }
      }, "key-diag").start()
    } catch (t: Throwable) {
      /* nothing to add */
    }
  }
}
