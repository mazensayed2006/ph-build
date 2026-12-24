package com.devicehealth.app.chat

import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.ThreadTable

/*
 * OURS. The one conversation this app has, as the store holds it.
 *
 * A native screen does not carry the recipient id the server named - ChatEntry resolves it once,
 * when it opens the chat - and a row that changes something about the conversation needs it. Asking
 * the server again for a fact the phone already holds would be a network call behind a tap, so this
 * reads it out of the store instead: this build makes exactly one thread, so the newest thread is
 * the conversation.
 *
 * Null is an honest answer: before anything is paired there is no recipient, and the caller says so
 * rather than inventing one (BRIDGE-IDENTITY-CONTRACT.md §6.6).
 */
object ChatPeer {

  private val TAG = Log.tag(ChatPeer::class)

  /** The peer's recipient row, or null when nothing is paired yet. */
  @JvmStatic
  fun recipientId(): RecipientId? {
    return try {
      val id = newestThreadId() ?: return null
      SignalDatabase.threads.getRecipientIdForThreadId(id)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the conversation's recipient", t)
      null
    }
  }

  /** The conversation's thread, or null when nothing is paired yet. */
  @JvmStatic
  fun threadId(): Long? {
    return try {
      newestThreadId()
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the conversation's thread", t)
      null
    }
  }

  /**
   * The disappearing-messages timer on this conversation, in seconds, or 0 for none.
   *
   * One integer in one column, read straight from the recipient row: the screens that show it are
   * native views refreshed on the main thread, and [org.thoughtcrime.securesms.recipients.Recipient.resolved]
   * is explicitly a worker-thread call that builds the whole recipient graph.
   */
  @JvmStatic
  fun expireSeconds(): Int {
    return try {
      val peer = recipientId() ?: return 0
      val cursor = SignalDatabase.readableDatabase.rawQuery(
        "SELECT ${RecipientTable.MESSAGE_EXPIRATION_TIME} FROM ${RecipientTable.TABLE_NAME} " +
          "WHERE ${RecipientTable.ID} = ? LIMIT 1",
        arrayOf(peer.serialize())
      )

      cursor.use { if (it.moveToFirst() && !it.isNull(0)) it.getInt(0) else 0 }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the conversation's timer", t)
      0
    }
  }

  private fun newestThreadId(): Long? {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT ${ThreadTable.ID} FROM ${ThreadTable.TABLE_NAME} ORDER BY ${ThreadTable.DATE} DESC LIMIT 1",
      null
    )

    return cursor.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
  }
}
