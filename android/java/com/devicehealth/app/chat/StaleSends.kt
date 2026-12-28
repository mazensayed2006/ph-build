package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes
import org.thoughtcrime.securesms.database.SignalDatabase

/*
 * OURS. The rows a killed process left behind, said out loud instead of spinning for ever.
 *
 * A message is written into the thread as "sending" and only moves when the Worker answers. If the
 * process dies between those two moments - the app swiped away, the phone killed it for memory, a
 * crash - nothing ever comes back to that row: it is not sent, it is not failed, and the bubble sits
 * on "sending" for the rest of the install. Nothing in their tree sweeps it either, because their
 * own send had a job that survived the process and this app's does not.
 *
 * So once per process, off the main thread, every outgoing row that is still pending and is older
 * than [STALE_AFTER_MS] is marked failed. That is the honest state: it did not go, and the retry
 * button now appears on it, which is what the person needs to see.
 *
 * A send that is genuinely in flight is younger than the cutoff, so it is not touched: five minutes
 * is far longer than one small request takes, and far shorter than a person's patience.
 */
object StaleSends {

  private val TAG = Log.tag(StaleSends::class.java)

  /** Older than this and still pending: the process that was sending it is gone. */
  private const val STALE_AFTER_MS = 5 * 60 * 1000L

  @Volatile
  private var done = false

  /** One pass per process. Safe to call from anywhere on a background thread; the store must be up. */
  fun sweep(context: Context) {
    if (done) return
    done = true

    try {
      val cutoff = System.currentTimeMillis() - STALE_AFTER_MS
      val ids = ArrayList<Long>()

      /* the two pending base types, masked out of the row's type: OUTBOX (21) and SENDING (22) */
      /* the mask and the two base types are written in as numbers: bound as strings they compare by
         storage class, and an integer column never equals a text value (see NetWatch.flush). */
      val mask = MessageTypes.BASE_TYPE_MASK
      val outbox = MessageTypes.BASE_OUTBOX_TYPE
      val sending = MessageTypes.BASE_SENDING_TYPE
      SignalDatabase.readableDatabase.rawQuery(
        "SELECT ${MessageTable.ID} FROM ${MessageTable.TABLE_NAME} " +
          "WHERE ${MessageTable.DATE_SENT} < $cutoff AND (${MessageTable.TYPE} & $mask) IN ($outbox, $sending)",
        null
      ).use { cursor ->
        while (cursor.moveToNext()) ids.add(cursor.getLong(0))
      }

      for (id in ids) {
        SignalDatabase.messages.markAsSentFailed(id)
      }

      if (ids.isNotEmpty()) {
        Trace.mark("send.stale+" + ids.size)
        Log.w(TAG, ids.size.toString() + " message(s) left pending by an earlier process are now failed")
      }
    } catch (t: Throwable) {
      /* a sweep that cannot run must not take the chat with it: the rows stay as they were */
      Log.w(TAG, "The stale sends could not be swept", t)
    }
  }
}
