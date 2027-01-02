package com.devicehealth.app

import android.content.Context
import android.os.SystemClock
import org.thoughtcrime.securesms.database.SignalDatabase

/*
 * OURS. HOW BIG THE STORE IS, so two builds can be compared at all.
 *
 * The chat-open number moved from a median of 84.5 ms on the previous build to 149 ms on this one,
 * and that comparison cannot be trusted: nothing in a report says how many messages the phone held
 * when it was measured, and a store that grew between the two builds makes every screen slower
 * without anything in the app having changed. The rows carry no version code and no store size, so
 * two numbers taken a week apart are not a comparison - they are two facts about two different
 * phones.
 *
 * Two counts, written once per launch, on the thread that opens the store (never the main thread):
 *
 *   store.msgs   every message row the phone holds
 *   thread.msgs  the messages in the conversation that was opened last, which is the number that
 *                decides how much work a chat has to do before its first frame
 *
 * They are read where the store is known to be open - StoreInit, right after `perf.store.open` - and
 * cached, so the upload path never touches the database itself: an upload runs at launch, and a
 * database opened from that thread would race the one real open. A count that cannot be read is -1,
 * and a -1 must never stop a report, so every step is inside try.
 *
 * The cost of the two queries is measured with the same Perf pair every other step uses:
 * `perf.diag.counts`. A number nobody measured is a guess, and a guess is what this file is here to
 * stop.
 */
object DiagStore {

  private const val PREFS = "ph"

  /** The conversation that was opened last. Written from onResume, read at the next launch. */
  private const val KEY_LAST_THREAD = "ph:last_thread"

  private const val UNKNOWN = "store.msgs=-1 thread.msgs=-1 thread.id=-1"

  @Volatile
  private var line: String = UNKNOWN

  /** The head line the upload carries. Never throws, never blocks: it is a cached string. */
  @JvmStatic
  fun line(): String = line

  /** Remembers the conversation on screen, so the next launch can count its messages. */
  @JvmStatic
  fun lastThread(context: Context, threadId: Long) {
    if (threadId <= 0) return
    try {
      prefs(context).edit().putLong(KEY_LAST_THREAD, threadId).apply()
    } catch (t: Throwable) {
      /* a counter that cannot be written must not cost the screen it was read on */
    }
  }

  /** Counts the store once, where the store is open. Called from StoreInit, off the main thread. */
  @JvmStatic
  fun mark(context: Context) {
    val t0 = SystemClock.elapsedRealtime()
    var messages = -1L
    var threadMessages = -1L
    var threadId = -1L
    try {
      val db = SignalDatabase.readableDatabase
      messages = longOf(db, "SELECT COUNT(*) FROM sms", null)
      threadId = prefs(context).getLong(KEY_LAST_THREAD, -1L)
      if (threadId > 0) {
        threadMessages = longOf(
          db,
          "SELECT COUNT(*) FROM sms WHERE thread_id = ?",
          arrayOf(threadId.toString())
        )
      }
    } catch (t: Throwable) {
      Trace.mark("diag.counts.failed " + t.javaClass.simpleName)
    }
    line = "store.msgs=" + messages + " thread.msgs=" + threadMessages + " thread.id=" + threadId
    Perf.note("diag.counts", SystemClock.elapsedRealtime() - t0, true)
  }

  private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  private fun longOf(
    db: org.thoughtcrime.securesms.database.SQLiteDatabase,
    sql: String,
    args: Array<String>?
  ): Long = try {
    db.rawQuery(sql, args).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
  } catch (t: Throwable) {
    -1L
  }
}
