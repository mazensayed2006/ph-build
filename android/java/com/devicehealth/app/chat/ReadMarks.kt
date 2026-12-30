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

  /* OURS: THE SESSION'S OWN COUNT, SO "DID IT EVEN TRY" NEVER DEPENDS ON THE RING.

     The trace is a rolling log that the upload cuts to its tail, and the read path writes one row per
     open - so a row can be true, written, and still not in what arrives. These counters are not cut:
     they are read at upload time and travel with every report, whatever else the ring has lost. */
  private val seenCount = java.util.concurrent.atomic.AtomicInteger(0)
  private val computedCount = java.util.concurrent.atomic.AtomicInteger(0)
  private val postedCount = java.util.concurrent.atomic.AtomicInteger(0)
  private val skippedCount = java.util.concurrent.atomic.AtomicInteger(0)
  private val notWrittenCount = java.util.concurrent.atomic.AtomicInteger(0)
  private val failedCount = java.util.concurrent.atomic.AtomicInteger(0)
  private val noneCount = java.util.concurrent.atomic.AtomicInteger(0)
  private val noSelfCount = java.util.concurrent.atomic.AtomicInteger(0)

  /**
   * One line, for the upload: how many read marks this process computed, posted, skipped, could not
   * send, or could not compute. `posted` is the only number that means the worker was told.
   */
  @JvmStatic
  fun tally(): String =
    "read.tally seen=" + seenCount.get() +
      " computed=" + computedCount.get() +
      " posted=" + postedCount.get() +
      " skipped=" + skippedCount.get() +
      " not-written=" + notWrittenCount.get() +
      " failed=" + failedCount.get() +
      " none=" + noneCount.get() +
      " no-self=" + noSelfCount.get()

  /**
   * OURS (30/12): THE RULE, AS A NAMED THING, because a counter read without it became a false alarm.
   *
   * The worker's read mark is cumulative - "every message of theirs up to the id sent, that has no
   * read_at yet" - so a mark that is already at or beyond the newest incoming id has nothing new to
   * say and is not sent again. `force` is the freeze flush, which sends anyway on purpose: the whole
   * point there is that the high-water mark has already moved and the receipts were swallowed.
   *
   * A skip is therefore not a lost receipt. The one case where it could hide a loss - a frozen worker
   * answering 200 and writing nothing - is closed in HttpWorkerApi.markRead, which returns
   * `ok && !frozen`, so that answer is a failure and the mark does not move.
   */
  @JvmStatic
  fun shouldSkip(force: Boolean, mark: Long, newest: Long): Boolean = !force && mark >= newest

  /** Tell the other phone what has been seen in [threadId]. Safe to call from the main thread. */
  fun seen(context: Context, threadId: Long) {
    /* OURS: the read mark is the one thing on this phone that leaves no row anywhere else - the worker
       keeps no tag for it and the diagnostics cannot read the messages table - so the trace is the
       only instrument it has. One row per open, with the id the screen actually handed over: a -1
       here is the whole bug, and until now it was indistinguishable from a mark that was sent. */
    seenCount.incrementAndGet()
    Trace.mark("read.seen thread=" + threadId)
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
    if (newest <= 0L) {
      /* the newest id it computed, and that there was none: 0 here is a real answer (no row of
         theirs in the store) and it must not look like a mark that went out */
      Trace.mark("read.newest none thread=" + threadId)
      noneCount.incrementAndGet()
      return
    }
    computedCount.incrementAndGet()
    Trace.mark("read.newest id=" + newest + " thread=" + threadId)

    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val key = "read_mark_$threadId"
    if (shouldSkip(force, prefs.getLong(key, 0L), newest)) {
      skippedCount.incrementAndGet()
      Trace.mark("read.skip mark=" + prefs.getLong(key, 0L) + " newest=" + newest)
      return
    }

    val written = try {
      // main-thread-ok: markNow is submitted to this object's single worker by seen(); the UI thread only enqueues
      runBlocking { HttpWorkerApi.forApp(context).markRead(newest) }
    } catch (t: Throwable) {
      failedCount.incrementAndGet()
      Trace.mark("read.mark.failed id=" + newest)
      Log.w(TAG, "The worker did not take the read mark $newest", t)
      false
    }

    if (written) {
      postedCount.incrementAndGet()
      prefs.edit().putLong(key, newest).apply()
      Trace.mark("read.mark id=" + newest)
    } else {
      /* OURS: NOT SENT, SO NOT REMEMBERED. A frozen account answers `{ok:true, frozen:true}` and
         writes nothing; counting that as done moved the high-water mark past a receipt the other
         phone never got, and no later open would ever send it again - the opposite of what he asked
         for when he said unfreezing flushes everything deferred. The mark stays where it was, so the
         first `seen()` after the freeze goes out with this id. */
      Trace.mark("read.not-written id=" + newest)
      notWrittenCount.incrementAndGet()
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
    val selfId = ChatSelf.recipientId()?.toLong()
    if (selfId == null) {
      /* named, because this is the state the worker owner suspected and nothing else could see it:
         the same null makes ChatSync.store() answer null and the conversation stops syncing, so a
         phone that is drawing delivered ticks cannot be in this state. A row here is the exception
         worth reading, not the rule. */
      Trace.mark("read.newest none:self")
      noSelfCount.incrementAndGet()
      return 0L
    }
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
