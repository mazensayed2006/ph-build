/*
 * OURS, not theirs. The one line between storing a message and the recovery snapshot.
 *
 * [SignalStoreChatStore] holds a sink and tells it every row it writes, and every row it deletes. The
 * sink does nothing until the recovery package is wired in: [HistorySink.None] is the default, and
 * [RecoveryHistoryWiring] is what replaces it once an account has material and a server to seal to.
 *
 * It is an interface so the store does not depend on the recovery package's crypto, and so a test can
 * pass a list.
 */

package org.thoughtcrime.securesms.bridge.chatstore

/** Told about every message the store writes or removes, so the snapshot is never behind it. */
interface HistorySink {

  /**
   * @param threadId the conversation the row went into.
   * @param rowId the row id the store assigned, which is how a seed avoids writing it twice and how a
   *   media lookup finds the attachments.
   * @param message the Worker message as it was written.
   */
  fun record(threadId: Long, rowId: Long, message: WorkerMessage)

  /**
   * A message the store removed, so the snapshot drops it and remembers that it was deleted. Without
   * this a deleted message comes back with the next restore.
   */
  fun forget(workerId: Long)

  /** The sink of a build with no recovery: the store calls it and it does nothing. */
  object None : HistorySink {
    override fun record(threadId: Long, rowId: Long, message: WorkerMessage) = Unit
    override fun forget(workerId: Long) = Unit
  }
}
