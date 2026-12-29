package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.recipients.Recipient
import org.signal.core.util.concurrent.SignalExecutors

/*
 * OURS. A reaction goes to the worker.
 *
 * It did not. Picking an emoji wrote the row on this phone and then enqueued a Signal
 * `ReactionSendJob`, and there is no Signal transport in this app: the job threw
 * `NotPushRegisteredException` on the first run, `onShouldRetry` said no, and `onFailure` took the row
 * back off the message. So the pill appeared for a moment and vanished, nothing reached the worker,
 * and the other phone was never told - which is exactly what "the reaction bar does nothing" looks
 * like from the outside.
 *
 * The order is the same one every other send uses: the row is written first (the caller does that, so
 * the pill is on screen before the network), the worker is asked second, and a refusal takes the row
 * back off so the screen never keeps a reaction the worker does not have.
 *
 * The row this phone reacts to is a local message id; the worker names the same message by its own
 * number, which the send path already wrote into `server_guid` as `ph:<id>`.
 */
object ReactionWire {

  private val TAG = Log.tag(ReactionWire::class.java)

  /**
   * Send the reaction for local row [localRowId]. A null [emoji] removes this account's reaction,
   * which is the same route with an empty emoji (`POST /api/msg/react`).
   *
   * Runs off the caller's thread: the reaction bar closes on the main thread and the write is a
   * network call.
   */
  fun send(context: Context, localRowId: Long, emoji: String?) {
    val app = context.applicationContext

    SignalExecutors.BOUNDED_IO.execute {
      val workerId = PollVote.workerIdOf(localRowId)
      if (workerId == null) {
        /* a row the worker never took: a message that is still on its way, or one that failed. There
           is nothing to react to on the other side, and the local row is the honest answer. */
        Trace.mark("react.no-worker-id")
        Log.w(TAG, "Row $localRowId has no worker id: the reaction stays on this phone only")
        return@execute
      }

      try {
        runBlocking { HttpWorkerApi.forApp(app).react(workerId, emoji.orEmpty()) }
        Trace.mark(if (emoji == null) "react.removed" else "react.sent")
        /* the rows already say what this phone shows; the bubble is told they changed */
        notifyChanged(localRowId)
      } catch (t: Throwable) {
        Trace.mark("react.failed")
        Log.w(TAG, "The worker did not take the reaction on message $workerId", t)
        rollBack(localRowId)
        notifyChanged(localRowId)
      }
    }
  }

  /** The row this phone wrote optimistically goes back off: the worker has nothing. */
  private fun rollBack(localRowId: Long) {
    try {
      SignalDatabase.reactions.deleteReaction(
        MessageId(localRowId),
        Recipient.self().id
      )
    } catch (t: Throwable) {
      Log.w(TAG, "Could not take the unsent reaction off row $localRowId", t)
    }
  }

  private fun notifyChanged(localRowId: Long) {
    try {
      AppDependencies.databaseObserver.notifyMessageUpdateObservers(MessageId(localRowId))
      val threadId = SignalDatabase.messages.getThreadIdForMessage(localRowId)
      if (threadId > 0L) AppDependencies.databaseObserver.notifyConversationListeners(threadId)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not tell the conversation that the reaction changed", t)
    }
  }
}
