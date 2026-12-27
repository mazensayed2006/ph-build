package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes
import org.thoughtcrime.securesms.database.SignalDatabase

/*
 * OURS. The two bits every message this app wrote before it was fixed was missing, put back on the
 * rows that are already on the phone.
 *
 * What was wrong: the store wrote the row's type as the bare base type (BASE_SENT_TYPE for ours,
 * BASE_INBOX_TYPE for theirs) and never set SECURE_MESSAGE_BIT or PUSH_MESSAGE_BIT
 * (SignalStoreChatStore.kt:147). `MessageRecord.isSecure()` is that one bit
 * (MessageRecord.java:180), and the long-press menu is gated on it: ConversationFragment.kt:4724
 * asks `isValidReactionTarget()` (MessageRecordUtil.kt:181), whose first term is `isSecure`. So a
 * long press on any message took the other branch - multiselect - and the menu never opened. The
 * same missing bit is why every bubble carried the "insecure" warning
 * (ConversationItemFooter.java:399) and why the menu actions gated on it were absent
 * (MenuState.java:310, :331).
 *
 * The write site is fixed, so new rows are right. This pass is for the rows that were written
 * before it: one UPDATE, once per process, before the page is read and drawn, so the person does
 * not open the chat and still see the old state.
 *
 * What it will not touch: a row that already has the secure bit (nothing to do), and a row whose
 * base type is neither sent nor inbox - an in-flight outbox or sending row keeps its type until it
 * settles, and the sweeps in StaleSends and MediaOutbox own those.
 */
object SecureBits {

  private val TAG = Log.tag(SecureBits::class.java)

  @Volatile
  private var done = false

  /** One pass per process. Safe from any thread once the store is up; it does not need the UI. */
  fun repair(context: Context) {
    if (done) return
    done = true

    try {
      val bits = MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT
      val secure = MessageTypes.SECURE_MESSAGE_BIT
      val mask = MessageTypes.BASE_TYPE_MASK
      val sent = MessageTypes.BASE_SENT_TYPE
      val inbox = MessageTypes.BASE_INBOX_TYPE

      /* Constants, not user input: they are inlined so the statement is one plain UPDATE. */
      val sql = "UPDATE " + MessageTable.TABLE_NAME +
        " SET " + MessageTable.TYPE + " = (" + MessageTable.TYPE + " | " + bits + ")" +
        " WHERE (" + MessageTable.TYPE + " & " + secure + ") = 0" +
        " AND (" + MessageTable.TYPE + " & " + mask + ") IN (" + sent + ", " + inbox + ")"

      SignalDatabase.writableDatabase.execSQL(sql)

      /* Marked done only once the update has returned: a pass that threw above is retried next
         process instead of being remembered as finished. */
      var changed = 0L
      SignalDatabase.readableDatabase.rawQuery("SELECT changes()", null).use { c ->
        if (c.moveToFirst()) changed = c.getLong(0)
      }

      if (changed > 0) {
        Trace.mark("secure.bits.repaired+" + changed)
        Log.w(TAG, changed.toString() + " message row(s) got the secure and push bits they were written without")
      }
    } catch (t: Throwable) {
      /* a repair that cannot run must not take the chat with it: the rows stay as they were */
      Log.w(TAG, "The secure bits could not be repaired", t)
    }
  }
}
