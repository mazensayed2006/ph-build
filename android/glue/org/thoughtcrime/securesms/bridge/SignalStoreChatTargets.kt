/* OURS, not theirs. The one binding from BridgeChatTargets to the ported store: the recipient row and
   the thread row the conversation screen opens on. It calls five table methods and nothing else, so
   the seed has no opinion about their schema - RecipientTable and ThreadTable own that, and
   `getByE164`, `getOrInsertFromE164`, `getThreadIdIfExistsFor` and `getOrCreateThreadIdFor` are their
   own entry points. */

package org.thoughtcrime.securesms.bridge

import org.signal.core.models.ServiceId
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SignalDatabase

class SignalStoreChatTargets : BridgeChatTargets {

  private val TAG = Log.tag(SignalStoreChatTargets::class)

  /**
   * A message row is a conversation; so is any thread but ours. Counted straight out of the database
   * because neither table exposes a row count, and a count is all this needs.
   */
  override fun hasRealData(ourThreadId: Long?): Boolean {
    if (count("SELECT count(*) FROM message", null) > 0) {
      return true
    }

    if (ourThreadId == null) {
      return count("SELECT count(*) FROM thread", null) > 0
    }

    return count("SELECT count(*) FROM thread WHERE _id != ?", arrayOf(ourThreadId.toString())) > 0
  }

  override fun recipientIdFor(e164: String): String? {
    val id = SignalDatabase.recipients.getByE164(e164)
    return if (id.isPresent) id.get().serialize() else null
  }

  override fun insertRecipient(e164: String): String {
    return SignalDatabase.recipients.getOrInsertFromE164(e164).serialize()
  }

  /* the row of an account that has no number: the ACI is its only name */
  override fun recipientIdForAci(aci: String): String? {
    val id = SignalDatabase.recipients.getByServiceId(ServiceId.ACI.parseOrThrow(aci))
    return if (id.isPresent) id.get().serialize() else null
  }

  override fun insertRecipientAci(aci: String): String {
    return SignalDatabase.recipients.getOrInsertFromServiceId(ServiceId.ACI.parseOrThrow(aci)).serialize()
  }

  override fun threadIdFor(recipientId: String): Long? {
    val id = SignalDatabase.threads.getThreadIdIfExistsFor(RecipientId.from(recipientId))
    return if (id == -1L) null else id
  }

  override fun insertThread(recipientId: String): Long {
    return SignalDatabase.threads.getOrCreateThreadIdFor(RecipientId.from(recipientId), isGroup = false)
  }

  private fun count(sql: String, args: Array<String>?): Long {
    return SignalDatabase.readableDatabase.rawQuery(sql, args).use { cursor ->
      if (cursor.moveToFirst()) cursor.getLong(0) else 0L
    }
  }
}
