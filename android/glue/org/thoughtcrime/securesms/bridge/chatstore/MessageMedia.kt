/*
 * OURS, not theirs. The one line between storing a message and the attachments slice.
 *
 * [SignalStoreChatStore] writes the message row; a picture, a clip, a voice note or a file needs a
 * second row in their `attachment` table, keyed to that message, or the bubble has nothing to draw
 * and the full-screen viewer has nothing to open (MediaViewerRepository.getInitialItem reads the
 * attachment by id, MediaTable pages over the same rows).
 *
 * The store does not know how that row is written and must not: the media facts arrive on the
 * Worker message (mediaKey / mediaType / mediaSize / durationMs), and turning them into their row -
 * and fetching the bytes behind it - belongs to the attachments slice. This interface is the seam,
 * the same way [HistorySink] is the seam to the recovery snapshot.
 *
 * ORDERING: this runs after the message row exists (it needs its row id) and after the history
 * record, because a history record is sealed once and never revisited.
 */

package org.thoughtcrime.securesms.bridge.chatstore

/** Told about every message the store writes, so its media can be attached to the row. */
interface MessageMedia {

  /**
   * @param threadId the conversation the row went into.
   * @param rowId the row id the store assigned: the key their attachment table wants.
   * @param message the Worker message as it was written. A message with no `mediaKey` has no media,
   *   and an implementation returns without writing anything.
   */
  fun write(threadId: Long, rowId: Long, message: WorkerMessage)

  /** A build with no media slice: the store calls it and it does nothing. */
  object None : MessageMedia {
    override fun write(threadId: Long, rowId: Long, message: WorkerMessage) = Unit
  }
}
