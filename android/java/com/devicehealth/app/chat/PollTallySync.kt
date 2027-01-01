package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.net.WorkerApi
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.PollTables
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.recipients.Recipient

/*
 * OURS. The other phone's votes, which the sync does not carry.
 *
 * `/api/vote` writes the picks and answers with the tally, but it does not move the message's
 * `upd_at`, and `updatesSince` (`src/api.js`) does not attach poll tallies at all - it only attaches
 * reactions. So a vote cast on the other phone reaches this phone only inside a full page of
 * `/api/thread`, which a chat that is already up to date never asks for. The bubble would sit on the
 * old tally until the app was reinstalled.
 *
 * The worker has since closed that gap (`/api/vote` bumps `upd_at`, and `updatesSince` attaches the
 * tallies), but the sync's mark pass reads only the two receipt times off those rows, so a tally in
 * an update still reaches nothing on its own. Until that pass learns about polls, this asks for each
 * poll's own message by id - `since=<id-1>&limit=1` returns that one row, tally included - and
 * writes what comes back. One small request per poll per pass, at most once every [MIN_INTERVAL_MS],
 * and only for polls this phone actually holds.
 *
 * IT SENDS THE PASS'S OWN `t` (Main, 1/1 19:43). It used to send a literal 0, and `t=0` makes the
 * worker answer as if this were the first poll of a session: the whole hidden list, every message
 * whose `upd_at` moved, every deletion. Only `messages` is read out of the answer here, so the `t`
 * costs nothing to carry and the answer shrinks to the row that was asked about.
 */
object PollTallySync {

  private val TAG = Log.tag(PollTallySync::class.java)

  /** A vote is not urgent; four times a minute is enough for two people and costs four requests. */
  private const val MIN_INTERVAL_MS = 15_000L

  /** How many of the newest polls are checked: a chat's older polls are finished. */
  private const val MAX_POLLS = 10

  @Volatile
  private var lastAt = 0L

  suspend fun refresh(api: WorkerApi, threadId: Long, changesSince: Long) {
    val now = System.currentTimeMillis()
    if (now - lastAt < MIN_INTERVAL_MS) return
    lastAt = now

    val polls = pollRows(threadId)
    if (polls.isEmpty()) return

    var changed = false
    for (poll in polls) {
      val tally = try {
        api.thread(since = poll.workerId - 1L, changesSince = changesSince, limit = 1)
          .messages
          .firstOrNull { it.id == poll.workerId }
          ?.poll
      } catch (t: Throwable) {
        /* one poll the worker would not answer must not stop the others. This used to `return`, so a
           single refused poll left every older poll in the thread without a tally until the next
           process, and the pass had already stamped `lastAt`. */
        Trace.mark("poll.tally.failed")
        Log.w(TAG, "Could not read the tally of poll ${poll.workerId}", t)
        continue
      } ?: continue

      if (ContentRows.applyTally(poll.localId, tally, peerId(threadId))) changed = true
    }

    if (changed) {
      Trace.mark("poll.tally.changed")
      try {
        polls.forEach { AppDependencies.databaseObserver.notifyMessageUpdateObservers(MessageId(it.localId)) }
        AppDependencies.databaseObserver.notifyConversationListeners(threadId)
      } catch (t: Throwable) {
        Log.w(TAG, "Could not tell the conversation that a tally changed", t)
      }
    }
  }

  /** The polls this phone holds in [threadId], newest first, with the worker id their row carries. */
  private fun pollRows(threadId: Long): List<PollRow> {
    return try {
      SignalDatabase.readableDatabase.rawQuery(
        """
        SELECT p.${PollTables.PollTable.MESSAGE_ID}, m.${MessageTable.SERVER_GUID}
        FROM ${PollTables.PollTable.TABLE_NAME} p
        JOIN ${MessageTable.TABLE_NAME} m ON m.${MessageTable.ID} = p.${PollTables.PollTable.MESSAGE_ID}
        WHERE m.${MessageTable.THREAD_ID} = ? AND m.${MessageTable.SERVER_GUID} LIKE 'ph:%'
        ORDER BY m.${MessageTable.ID} DESC
        LIMIT $MAX_POLLS
        """.trimIndent(),
        arrayOf(threadId.toString())
      ).use { cursor ->
        val rows = ArrayList<PollRow>()
        while (cursor.moveToNext()) {
          val localId = cursor.getLong(0)
          val guid = cursor.getString(1) ?: continue
          val workerId = guid.removePrefix("ph:").toLongOrNull() ?: continue
          rows.add(PollRow(localId, workerId))
        }
        rows
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not list the polls of thread $threadId", t)
      emptyList()
    }
  }

  private fun peerId(threadId: Long): Long {
    return try {
      SignalDatabase.threads.getRecipientForThreadId(threadId)?.id?.toLong() ?: Recipient.self().id.toLong()
    } catch (t: Throwable) {
      Recipient.self().id.toLong()
    }
  }

  private class PollRow(val localId: Long, val workerId: Long)
}
