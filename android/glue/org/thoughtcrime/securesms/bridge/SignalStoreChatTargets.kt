/* OURS, not theirs. The one binding from BridgeChatTargets to the ported store: the recipient row and
   the thread row the conversation screen opens on. It calls four table methods and nothing else, so
   the seed has no opinion about their schema - RecipientTable and ThreadTable own that, and
   `getOrInsertFromE164` / `getOrCreateThreadIdFor` are their own idempotent entry points. */

package org.thoughtcrime.securesms.bridge

import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SignalDatabase

class SignalStoreChatTargets : BridgeChatTargets {

  private val TAG = Log.tag(SignalStoreChatTargets::class)

  /**
   * A message row is a conversation; so is any thread but the one being seeded. Counted straight out
   * of the database because neither table exposes a row count, and a count is all this needs.
   */
  override fun hasRealData(threadId: Long): Boolean {
    if (count("SELECT count(*) FROM message", null) > 0) {
      return true
    }

    return count("SELECT count(*) FROM thread WHERE _id != ?", arrayOf(threadId.toString())) > 0
  }

  override fun hasRecipient(recipientId: String): Boolean {
    return SignalDatabase.recipients.getExistingRecords(listOf(RecipientId.from(recipientId))).isNotEmpty()
  }

  override fun insertRecipient(recipientId: String, e164: String): String {
    val actual = SignalDatabase.recipients.getOrInsertFromE164(e164)

    if (actual.serialize() != recipientId) {
      Log.w(TAG, "The store assigned recipient ${actual.serialize()} for $e164; the seed asked for $recipientId")
    }

    return actual.serialize()
  }

  override fun hasThread(threadId: Long): Boolean {
    return SignalDatabase.threads.getThreadRecord(threadId) != null
  }

  override fun insertThread(threadId: Long, recipientId: String): Long {
    val actual = SignalDatabase.threads.getOrCreateThreadIdFor(RecipientId.from(recipientId), isGroup = false)

    if (actual != threadId) {
      Log.w(TAG, "The store assigned thread $actual for recipient $recipientId; the seed asked for $threadId")
    }

    return actual
  }

  private fun count(sql: String, args: Array<String>?): Long {
    return SignalDatabase.readableDatabase.rawQuery(sql, args).use { cursor ->
      if (cursor.moveToFirst()) cursor.getLong(0) else 0L
    }
  }
}
