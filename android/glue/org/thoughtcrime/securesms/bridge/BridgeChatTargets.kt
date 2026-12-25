/* OURS, not theirs. Nothing in their tree decides when a recipient row may be created: their
   registration does that, and this build has no registration path yet. So the one conversation the
   app opens is seeded through the narrow interface below, and that interface is the whole of the
   decision - one recipient row, one thread row, and only into a store that holds no conversation.
   Their tables stay untouched; the binding to them is SignalStoreChatTargets. */

package org.thoughtcrime.securesms.bridge

import org.signal.core.util.logging.Log

/**
 * The conversation the app opens. [recipientId] is a serialized
 * [org.signal.core.models.recipients.RecipientId] and [threadId] is the thread's row id: the same two
 * values `ConversationIntents` puts in the conversation fragment's arguments.
 *
 * Both are the ids the store holds *after* seeding. They are not always the ids the caller asked for,
 * because the ported tables assign their own row ids; the seed reports what it actually wrote.
 */
data class BridgeChatTarget(val recipientId: String, val threadId: Long)

/**
 * The store operations the seed needs, and nothing else.
 *
 * The production binding is [SignalStoreChatTargets] over `SignalDatabase`; a test passes an
 * in-memory one.
 *
 * The recipient is found by its number and the thread by its recipient, never by an id the caller
 * picked: `recipient` already holds a deleted-contact row at `_id` 1 the moment the database is
 * created, so an id-first lookup would hand the thread to that row instead of to the peer.
 */
interface BridgeChatTargets {

  /**
   * True when the store already holds a conversation a person would notice losing: any message row,
   * or any thread row other than [ourThreadId]. [ourThreadId] is the thread this seed would use, or
   * null when there is none yet. The seed refuses rather than writing beside real data.
   */
  fun hasRealData(ourThreadId: Long?): Boolean

  /** The store's id for [e164], or null when no recipient row has that number. */
  fun recipientIdFor(e164: String): String?

  /** Creates the recipient row for [e164] and returns the id the store assigned. */
  fun insertRecipient(e164: String): String

  /**
   * The store's id for the peer's ACI, or null when no recipient row holds it.
   *
   * An account with no number has no e164 to key its row by, and the ACI is the only name it has
   * (contract §3.1: `peer.aci`, `peer` null).
   */
  fun recipientIdForAci(aci: String): String?

  /** Creates the recipient row for [aci] and returns the id the store assigned. */
  fun insertRecipientAci(aci: String): String

  /** The thread id [recipientId] already has, or null. */
  fun threadIdFor(recipientId: String): Long?

  /** Creates the thread row for [recipientId] and returns the id the store assigned. */
  fun insertThread(recipientId: String): Long
}

/**
 * Writes the one recipient row and the one thread row the conversation screen needs, in that order,
 * and only when they are not already there.
 *
 * Idempotent: a second call finds both rows by the peer's number and writes nothing. It refuses
 * outright when the store holds real data, so a store that ever ran a real conversation is never
 * seeded over.
 */
object BridgeChatSeeder {

  private val TAG = Log.tag(BridgeChatSeeder::class)

  sealed interface Outcome {

    /** [target] holds the ids the store now has; the two flags say what this call wrote. */
    data class Ready(
      val target: BridgeChatTarget,
      val insertedRecipient: Boolean,
      val insertedThread: Boolean
    ) : Outcome

    /** The store already holds a conversation. Nothing was written. */
    data class Refused(val reason: String) : Outcome
  }

  /**
   * @param recipientId the recipient id the caller expects. The store may hold a different one;
   *   [Outcome.Ready] carries the one it holds.
   * @param threadId the thread id the caller expects, on the same terms.
   * @param e164 the peer's number, which is what the recipient row is keyed by.
   */
  fun seed(targets: BridgeChatTargets, recipientId: String, threadId: Long, e164: String): Outcome {
    return seed(targets, recipientId, threadId, e164 = e164, aci = null)
  }

  /**
   * The same seed for a peer that may have no number: [e164] when the server named one, [aci]
   * otherwise - the row is keyed by whichever name the peer actually has.
   */
  fun seed(targets: BridgeChatTargets, recipientId: String, threadId: Long, e164: String?, aci: String?): Outcome {
    val number = e164.orEmpty()
    val serviceId = aci.orEmpty()

    if (number.isBlank() && serviceId.isBlank()) {
      Log.w(TAG, "The peer has neither a number nor an ACI; nothing to key a conversation by")
      return Outcome.Refused("The peer has no name")
    }

    val knownRecipientId = if (number.isNotBlank()) {
      targets.recipientIdFor(number)
    } else {
      targets.recipientIdForAci(serviceId)
    }
    val knownThreadId = knownRecipientId?.let { targets.threadIdFor(it) }

    if (targets.hasRealData(knownThreadId)) {
      Log.w(TAG, "The store already holds a conversation; not seeding it (recipient $knownRecipientId / thread $knownThreadId)")
      return Outcome.Refused("The store already holds a conversation")
    }

    val insertedRecipient = knownRecipientId == null
    val resolvedRecipientId = knownRecipientId ?: (
      if (number.isNotBlank()) targets.insertRecipient(number) else targets.insertRecipientAci(serviceId)
      )

    val insertedThread = knownThreadId == null
    val resolvedThreadId = knownThreadId ?: targets.insertThread(resolvedRecipientId)

    if (resolvedRecipientId != recipientId || resolvedThreadId != threadId) {
      Log.i(TAG, "The store holds recipient $resolvedRecipientId / thread $resolvedThreadId for the peer; the caller expected $recipientId / $threadId")
    }

    Log.i(TAG, "The one conversation is in the store: recipient $resolvedRecipientId (inserted=$insertedRecipient), thread $resolvedThreadId (inserted=$insertedThread)")

    return Outcome.Ready(
      target = BridgeChatTarget(resolvedRecipientId, resolvedThreadId),
      insertedRecipient = insertedRecipient,
      insertedThread = insertedThread
    )
  }
}
