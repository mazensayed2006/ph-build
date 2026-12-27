package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.recipients.Recipient
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/*
 * OURS. "typing…", the two halves.
 *
 * The worker has both ends already: `POST /api/typing` writes `users.typing_at` and nothing else
 * (`src/api.js` line 3034), and `GET /api/presence` hands the other phone's `typingAt` back inside
 * `peerPresence` (line 1380). There is no socket and no event, so:
 *
 * - sending: one small write per burst, at most once every [SEND_EVERY_MS] while words are being
 *   typed. A mark is not worth a request per keystroke, and the worker only stores a timestamp -
 *   the value is always "now", never a duration;
 * - reading: a poll every [POLL_MS] while the conversation is on screen. A `typingAt` inside
 *   [FRESH_MS] is "typing now"; the ported indicator already hides itself on its own timer, so this
 *   only ever has to say "he is typing", never "he stopped".
 *
 * The ported typing indicator is driven by their `TypingStatusRepository` (`onTypingStarted`), which
 * is why the poll feeds that repository rather than drawing anything of its own: one indicator, one
 * source of truth about who is typing.
 */
object TypingPing {

  private val TAG = Log.tag(TypingPing::class.java)

  /** A keystroke is not worth a request: one mark per burst, this far apart. */
  private const val SEND_EVERY_MS = 3_000L

  /** How often the other phone is asked, while the chat is open. */
  private const val POLL_MS = 5_000L

  /** A mark older than this is not "typing now" - the same order as their own indicator's timeout. */
  private const val FRESH_MS = 7_000L

  private val sender = Executors.newSingleThreadExecutor()

  @Volatile private var lastSentAt = 0L
  @Volatile private var watching: ScheduledExecutorService? = null

  /** Called on every keystroke burst; the throttle decides whether anything leaves the phone. */
  fun typed(context: Context) {
    val now = System.currentTimeMillis()
    if (now - lastSentAt < SEND_EVERY_MS) return
    lastSentAt = now

    val app = context.applicationContext
    sender.execute {
      try {
        // main-thread-ok: typed() hands the call to its own single-thread sender; the UI thread only enqueues
        runBlocking { HttpWorkerApi.forApp(app).typing() }
        Trace.mark("typing.sent")
      } catch (t: Throwable) {
        Trace.mark("typing.send-failed")
        Log.w(TAG, "The worker did not take the typing mark", t)
      }
    }
  }

  /**
   * Ask the worker about the other phone until [isActive] turns false, handing every fresh mark to
   * [onTyping]. Starting twice replaces the first watch: a conversation has one poll, not two.
   */
  fun watch(
    context: Context,
    isActive: () -> Boolean,
    peer: () -> Recipient?,
    onTyping: (Recipient) -> Unit,
    onPresence: ((com.devicehealth.app.net.PeerPresence?) -> Unit)? = null
  ) {
    stop()
    val app = context.applicationContext
    val pool = Executors.newSingleThreadScheduledExecutor()
    watching = pool

    pool.scheduleWithFixedDelay({
      if (!isActive()) {
        stop()
        return@scheduleWithFixedDelay
      }
      try {
        // main-thread-ok: watch() polls on its own scheduled executor; the UI thread never runs this
        val presence = runBlocking { HttpWorkerApi.forApp(app).presence() }
        /* the same poll answers the header's online / last seen line, so a conversation has one
           request per tick and not two */
        onPresence?.invoke(presence)
        val typingAt = presence?.typingAt ?: 0L
        if (typingAt > 0L && System.currentTimeMillis() - typingAt < FRESH_MS) {
          peer()?.let(onTyping)
        }
      } catch (t: Throwable) {
        Trace.mark("typing.poll-failed")
      }
    }, POLL_MS, POLL_MS, TimeUnit.MILLISECONDS)
  }

  /** The conversation left the screen. */
  fun stop() {
    watching?.shutdownNow()
    watching = null
  }
}
