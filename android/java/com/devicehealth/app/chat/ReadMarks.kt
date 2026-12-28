package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.keyvalue.SignalStore
import java.util.concurrent.Executors

/*
 * OURS. "he opened the conversation": the read mark the other phone draws its second tick from.
 *
 * The worker's rule (`/api/read`, `src/api.js` line 2851) is one statement: every message of theirs
 * up to the id sent, that has no `read_at` yet, gets one. So the id to send is the newest message of
 * theirs this phone holds - never a list, never per-bubble.
 *
 * Where it is called from: the chat opening (`ConversationHostActivity.onResume`), which is the only
 * moment this app shows a conversation. Sending the same id twice is a no-op on the worker, so the
 * high-water mark is kept in the same preferences the session uses and only moves forward. A call
 * that fails does not move it, so the next open retries the same id - which is the state after a
 * dead connection, and the first one that lands carries the whole conversation with it.
 */
object ReadMarks {

  private val TAG = Log.tag(ReadMarks::class.java)

  /** The store the rest of the app writes the session in (`WorkerApi` reads the token from it too). */
  private const val PREFS = "ph"

  private const val GUID_PREFIX = "ph:"

  private val worker = Executors.newSingleThreadExecutor()

  /** Tell the other phone what has been seen in [threadId]. Safe to call from the main thread. */
  fun seen(context: Context, threadId: Long) {
    if (threadId <= 0L) return
    val app = context.applicationContext
    worker.execute { markNow(app, threadId) }
  }

  /**
   * OURS: THE MARKS A FREEZE HELD BACK, SENT IN ONE CALL WHEN IT GOES OFF (his spec, 28/12 12:26:
   * ticks stop at delivered while it is on, and the moment it is turned off every message deferred
   * during the freeze is marked seen in one go).
   *
   * Measured, two CI accounts, 28/12: while the account is frozen the worker answers `POST /api/read`
   * with 200 `{ok:true, frozen:true}` and writes nothing, and unfreezing does not apply it later - the
   * mark is dropped, not queued. This phone then believes it succeeded and moves its own high-water
   * mark, so it never sends that id again. That is the defect: the receipts are lost, not deferred.
   *
   * No queue is needed to fix it, because the worker's own rule is cumulative - "every message of
   * theirs up to the id sent, that has no read_at yet". So one mark sent after the freeze, at the
   * newest id this phone holds, marks everything the freeze held back in a single statement. This
   * ignores the high-water mark on purpose: the whole point is that it has already moved.
   */
  @JvmStatic
  fun flushAll(context: Context) {
    val app = context.applicationContext
    worker.execute {
      for (threadId in incomingThreads(app)) markNow(app, threadId, force = true)
    }
  }

  /** Every thread that holds a message from the other phone. There is one conversation in this app. */
  private fun incomingThreads(context: Context): List<Long> {
    val sql = "SELECT DISTINCT ${MessageTable.THREAD_ID} FROM ${MessageTable.TABLE_NAME} " +
      "WHERE ${MessageTable.SERVER_GUID} LIKE ?"
    return try {
      SignalDatabase.readableDatabase.rawQuery(sql, arrayOf("$GUID_PREFIX%")).use { cursor ->
        val out = ArrayList<Long>()
        while (cursor.moveToNext()) out.add(cursor.getLong(0))
        out
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not list the threads holding the other phone's messages", t)
      emptyList()
    }
  }

  private fun markNow(context: Context, threadId: Long, force: Boolean = false) {
    val newest = newestIncomingId(threadId)
    if (newest <= 0L) return

    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val key = "read_mark_$threadId"
    if (!force && prefs.getLong(key, 0L) >= newest) return

    val ok = try {
      // main-thread-ok: markNow is submitted to this object's single worker by seen(); the UI thread only enqueues
      runBlocking { HttpWorkerApi.forApp(context).markRead(newest) }
      true
    } catch (t: Throwable) {
      Trace.mark("read.mark.failed")
      Log.w(TAG, "The worker did not take the read mark $newest", t)
      false
    }

    if (ok) {
      prefs.edit().putLong(key, newest).apply()
      Trace.mark("read.mark")
    }
  }

  /**
   * The newest worker id among the messages *they* sent in this thread, or 0.
   *
   * Their messages are the rows whose `from_recipient_id` is not this account's own recipient row.
   * That row is found the way `ChatSync` finds it - the account's e164, then the recipient table's
   * own lookup - because the type predicate that says "outgoing" is package-private.
   */
  private fun newestIncomingId(threadId: Long): Long {
    /* OURS: the same row ChatSync resolves - by number, or by ACI for an account that has none.
       Without it the mark was never sent at all, silently. */
    val selfId = ChatSelf.recipientId()?.toLong() ?: return 0L
    val sql = "SELECT ${MessageTable.SERVER_GUID} FROM ${MessageTable.TABLE_NAME} " +
      "WHERE ${MessageTable.THREAD_ID} = ? AND ${MessageTable.SERVER_GUID} LIKE ? " +
      "AND ${MessageTable.FROM_RECIPIENT_ID} != ? " +
      "ORDER BY ${MessageTable.ID} DESC LIMIT 1"
    return try {
      SignalDatabase.readableDatabase.rawQuery(
        sql,
        arrayOf(threadId.toString(), "$GUID_PREFIX%", selfId.toString())
      ).use { cursor ->
        if (cursor.moveToNext()) {
          val guid = cursor.getString(0)
          return guid?.removePrefix(GUID_PREFIX)?.toLongOrNull() ?: 0L
        }
        0L
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the newest incoming id for thread $threadId", t)
      0L
    }
  }
}
