/*
 * OURS, not theirs. Where the history snapshot gets a message's attachments.
 *
 * `HistoryRecord.create` takes one `HistoryAttachment` per attachment: where the file is, what it is,
 * and the three things that open it (`alg`, `iv`, `plainSize`). There is no per-file key in this
 * design - every file is sealed under the conversation key, and the nonce is what is unique per file -
 * so a descriptor is all the snapshot needs, and the bytes stay on the worker.
 *
 * This layer writes no attachment rows: the attachments slice does. [SealIndexHistoryMedia] is the
 * binding to its index; [None] is a build that has neither, and records the text and no media.
 *
 * ORDERING, and it is not optional: the attachment row has to exist before the message is recorded,
 * because a record is sealed once and never revisited. Their own insert order is message row first,
 * attachment second - so a slice that keeps that order records the message without its picture, and
 * it stays that way until the whole snapshot is rebuilt.
 */

package org.thoughtcrime.securesms.bridge.chatstore

import org.thoughtcrime.securesms.recovery.HistoryAttachment

/** What the media store knows about one message's attachments. */
interface HistoryMedia {

  /**
   * @param rowId the message row the store just wrote, or an older one it is replaying.
   * @return one descriptor per attachment, oldest first. Empty when the message has none, and empty
   *   for a build with no media slice yet.
   */
  fun forMessage(rowId: Long): List<HistoryAttachment>

  /** No media: every message is recorded with its text and nothing attached. */
  object None : HistoryMedia {
    override fun forMessage(rowId: Long): List<HistoryAttachment> = emptyList()
  }
}
