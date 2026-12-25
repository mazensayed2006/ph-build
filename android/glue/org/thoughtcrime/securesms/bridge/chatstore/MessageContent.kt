/*
 * OURS, not theirs. The line between storing a message and the rows a poll or a contact card needs.
 *
 * [SignalStoreChatStore] writes the message row. Two of the Worker's kinds are drawn from somewhere
 * else entirely:
 *
 * - a poll is drawn by `PollComponent` from the `poll` / `poll_option` / `poll_vote` rows
 *   (`PollTables.getPoll`), not from the body;
 * - a contact card is drawn by `SharedContactView` from the message row's `shared_contacts` column
 *   (`MessageTable.getSharedContacts`), not from the body.
 *
 * A row written with only the Worker's JSON in its body would be drawn as a wall of JSON, which is
 * the thing this seam exists to prevent. The store does not know how either row is built and must
 * not: the content arrives on the Worker message, and turning it into their rows is
 * `com.devicehealth.app.chat.WorkerContent`'s job.
 *
 * ORDERING: this runs after the message row exists (it needs its row id) and after the media slice,
 * so a poll and the picture beside it never race for the same transaction.
 */

package org.thoughtcrime.securesms.bridge.chatstore

/** Told about every message the store writes, so its poll or contact card can be attached to the row. */
interface MessageContent {

  /**
   * @param threadId the conversation the row went into.
   * @param rowId the row id the store assigned.
   * @param message the Worker message as it was written. A kind this slice does not own returns
   *   without writing anything.
   */
  fun write(threadId: Long, rowId: Long, message: WorkerMessage)

  /** A build with no content slice: the store calls it and it does nothing. */
  object None : MessageContent {
    override fun write(threadId: Long, rowId: Long, message: WorkerMessage) = Unit
  }
}
