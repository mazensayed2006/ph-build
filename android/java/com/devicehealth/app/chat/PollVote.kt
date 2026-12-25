package com.devicehealth.app.chat

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.polls.PollOption
import org.thoughtcrime.securesms.polls.PollRecord
import org.thoughtcrime.securesms.recipients.Recipient
import java.util.Locale

/*
 * OURS. A tap on a poll option, sent to the Worker instead of into Signal's job queue.
 *
 * Their own path (`ConversationViewModel.toggleVote`) writes the vote locally as *pending* and then
 * queues `PollVoteJob`, which talks to a Signal server this app does not have: the spinner on the
 * option never resolved, and the other phone never learned the vote existed.
 *
 * The Worker's endpoint is the whole state, not a toggle: `POST /api/vote {id, opts}` deletes this
 * account's picks and writes the list it is given, then answers with the tally. So the client's job
 * is to work out the full set - the picks this phone already holds, with this option added or taken
 * away - and then to write back the tally the Worker answers with, which is the truth for both
 * phones.
 *
 * Nothing here touches the network on the caller's thread: `send` is blocking on purpose and the
 * view model runs it on Dispatchers.Default, the same place their own vote ran.
 */
object PollVote {

  private val TAG = Log.tag(PollVote::class.java)

  private const val GUID_PREFIX = "ph:"

  /** What one tap on an option came to. */
  enum class Result {

    /** Not a poll this app owns: the caller's own path is the right one. */
    NOT_OURS,

    /** The Worker took the vote, and the tally it answered with is on the row. */
    SENT,

    /** The vote did not reach the Worker. Nothing was written, and the screen has said so. */
    FAILED
  }

  /**
   * Votes, or takes the vote back, for one option.
   *
   * [Result.NOT_OURS] is a poll that is not ours (no worker id on its row), and the caller may fall
   * back to their own path. [Result.FAILED] is the opposite case: the poll is ours and the Worker did
   * not take the vote, so falling back would queue a job for a server this app has no account with
   * and the tap would look as if it had worked. That case says its sentence here, in the phone's own
   * language, and the caller only has to stop.
   */
  fun send(context: Context, poll: PollRecord, option: PollOption, isChecked: Boolean): Result {
    val app = context.applicationContext
    val workerId = workerIdOf(poll.messageId) ?: run {
      Trace.mark("poll.vote.no-id")
      return Result.NOT_OURS
    }

    val self = Recipient.self().id.toLong()
    val picked = poll.pollOptions
      .mapIndexedNotNull { index, item -> if (item.voters.any { it.id == self }) index else null }
      .toMutableSet()

    val index = poll.pollOptions.indexOfFirst { it.id == option.id }
    if (index < 0) return Result.NOT_OURS

    if (isChecked) {
      if (!poll.allowMultipleVotes) picked.clear()
      picked.add(index)
    } else {
      picked.remove(index)
    }

    Trace.mark("poll.vote")

    val tally = try {
      // main-thread-ok: the only caller is ConversationViewModel.toggleVote, which runs this on Dispatchers.Default
      runBlocking { HttpWorkerApi.forApp(app).vote(workerId, picked.sorted()) }
    } catch (t: Throwable) {
      Trace.mark("poll.vote.failed")
      Log.w(TAG, "The worker did not take the vote on poll message $workerId", t)
      sayFailed(app)
      return Result.FAILED
    }

    val threadId = threadIdOf(poll.messageId)
    ContentRows.applyTally(poll.messageId, tally, peerId(threadId))
    refresh(threadId, poll.messageId)
    Trace.mark("poll.vote.ok")
    return Result.SENT
  }

  /**
   * The one sentence a vote that did not arrive gets.
   *
   * The option is left unticked and nothing is written to the rows: the tally on screen is the truth,
   * and the truth is that this tap did not reach the other phone. Without this the tap simply did
   * nothing, which reads as a broken poll rather than a vote that was refused.
   */
  private fun sayFailed(context: Context) {
    val arabic = Locale.getDefault().language.startsWith("ar")
    val words = if (arabic) "الصوت ما وصلش للتليفون التاني. جرّب تاني"
    else "Your vote did not reach the other phone. Try again"
    Handler(Looper.getMainLooper()).post {
      Toast.makeText(context, words, Toast.LENGTH_LONG).show()
    }
  }

  /**
   * The Worker id behind a local row: the store keeps it as `ph:<id>` in `server_guid`, the same
   * convention the send path writes. Null when this row is not one the Worker holds.
   */
  fun workerIdOf(localMessageId: Long): Long? {
    return try {
      SignalDatabase.readableDatabase.rawQuery(
        "SELECT ${MessageTable.SERVER_GUID} FROM ${MessageTable.TABLE_NAME} WHERE ${MessageTable.ID} = ? LIMIT 1",
        arrayOf(localMessageId.toString())
      ).use { cursor ->
        if (!cursor.moveToFirst()) return null
        val guid = cursor.getString(0) ?: return null
        if (!guid.startsWith(GUID_PREFIX)) return null
        guid.removePrefix(GUID_PREFIX).toLongOrNull()
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the worker id of row $localMessageId", t)
      null
    }
  }

  private fun threadIdOf(localMessageId: Long): Long {
    return try {
      SignalDatabase.messages.getThreadIdForMessage(localMessageId)
    } catch (t: Throwable) {
      -1L
    }
  }

  private fun peerId(threadId: Long): Long {
    if (threadId <= 0L) return Recipient.self().id.toLong()
    return try {
      SignalDatabase.threads.getRecipientForThreadId(threadId)?.id?.toLong() ?: Recipient.self().id.toLong()
    } catch (t: Throwable) {
      Recipient.self().id.toLong()
    }
  }

  /** The bubble redraws from the rows, so the rows have to say the conversation changed. */
  private fun refresh(threadId: Long, messageId: Long) {
    try {
      AppDependencies.databaseObserver.notifyMessageUpdateObservers(MessageId(messageId))
      if (threadId > 0L) AppDependencies.databaseObserver.notifyConversationListeners(threadId)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not tell the conversation that the vote changed", t)
    }
  }
}
