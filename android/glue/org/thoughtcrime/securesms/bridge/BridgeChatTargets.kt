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
 * in-memory one. Every method takes the id the caller wants, and the two `insert` methods return the
 * id the store actually assigned.
 */
interface BridgeChatTargets {

  /**
   * True when the store already holds a conversation a person would notice losing: any message row,
   * or any thread row other than [threadId]. The seed refuses rather than writing beside it.
   */
  fun hasRealData(threadId: Long): Boolean

  fun hasRecipient(recipientId: String): Boolean

  /** Creates the recipient row for [e164] and returns the id the store assigned. */
  fun insertRecipient(recipientId: String, e164: String): String

  fun hasThread(threadId: Long): Boolean

  /** Creates the thread row for [recipientId] and returns the id the store assigned. */
  fun insertThread(threadId: Long, recipientId: String): Long
}

/**
 * Writes the one recipient row and the one thread row the conversation screen needs, in that order,
 * and only when they are not already there.
 *
 * Idempotent: a second call finds both rows and writes nothing. It refuses outright when the store
 * holds real data, so a store that ever ran a real conversation is never seeded over.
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
   * @param recipientId the recipient id to seed. The store may assign a different one; [Outcome.Ready]
   *   carries the one it holds.
   * @param threadId the thread id to seed, on the same terms.
   * @param e164 the peer's number, which is what the recipient row is actually keyed by.
   */
  fun seed(targets: BridgeChatTargets, recipientId: String, threadId: Long, e164: String): Outcome {
    if (targets.hasRealData(threadId)) {
      Log.w(TAG, "The store already holds a conversation; not seeding recipient $recipientId / thread $threadId")
      return Outcome.Refused("The store already holds a conversation")
    }

    val insertedRecipient = !targets.hasRecipient(recipientId)
    val resolvedRecipientId = if (insertedRecipient) targets.insertRecipient(recipientId, e164) else recipientId

    val insertedThread = !targets.hasThread(threadId)
    val resolvedThreadId = if (insertedThread) targets.insertThread(threadId, resolvedRecipientId) else threadId

    Log.i(TAG, "The one conversation is in the store: recipient $resolvedRecipientId (inserted=$insertedRecipient), thread $resolvedThreadId (inserted=$insertedThread)")

    return Outcome.Ready(
      target = BridgeChatTarget(resolvedRecipientId, resolvedThreadId),
      insertedRecipient = insertedRecipient,
      insertedThread = insertedThread
    )
  }
}
