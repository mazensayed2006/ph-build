package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.net.NetWatch

/**
 * OURS: THE NO-CONNECTION STRIP IS A STATE, NOT A WAY OF OPENING THE SCREEN.
 *
 * It used to be an intent extra: the chat showed "no connection" only when the phone happened to
 * know it was offline at the moment the screen was opened, and a screen opened while the network was
 * up said nothing even when a row in the outbox was waiting for it. That is backwards - the strip is
 * about what the outbox is doing, and the screen should read it.
 *
 * The rule, in Signal's shape: on while the outbox holds a row whose last attempt ended with no
 * answer at all ([SendFailure.Outcome.Offline]), off the moment a send succeeds or the network is
 * back and validated. `NetWatch.isOnline` is part of the answer because a phone with no connection
 * and nothing queued still cannot send.
 *
 * Nothing here invents a state: the flag is written by the send path and cleared by the two events
 * that mean it is no longer true.
 */
object OfflineStrip {

  private const val PREFS = "ph"
  private const val KEY = "ph_outbox_waiting_for_network"

  /** The send path saw an attempt end with no answer: the row is still in the outbox. */
  fun waiting(context: Context) {
    try {
      if (on(context)) return
      prefs(context).edit().putBoolean(KEY, true).apply()
      Trace.mark("chat.strip.on")
    } catch (t: Throwable) {
      /* a strip is a sentence, not a feature: it must not cost the send it describes */
    }
  }

  /** A send went through, or the network is back and validated: there is nothing to explain. */
  fun cleared(context: Context) {
    try {
      if (!flagged(context)) return
      prefs(context).edit().putBoolean(KEY, false).apply()
      Trace.mark("chat.strip.off")
    } catch (t: Throwable) {
    }
  }

  /** What the screen reads: a queued row waiting for the network, or no network at all. */
  fun on(context: Context): Boolean =
    flagged(context) || !NetWatch.isOnline(context)

  private fun flagged(context: Context): Boolean = try {
    prefs(context).getBoolean(KEY, false)
  } catch (t: Throwable) {
    false
  }

  private fun prefs(context: Context) =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
