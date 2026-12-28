/*
 * OURS, not theirs. The store contract the rest of the bridge talks to: read a thread, write one
 * Worker message, ask where the sync left off, remove one.
 *
 * It is an interface for the same reason `BridgeChatTargets` is: the sync is testable with a map, and
 * nothing above this layer has to know that the rows live in their `message` table. The binding is
 * [SignalStoreChatStore].
 *
 * Nothing here decides what a message looks like on screen, and nothing here sends: a write is a row,
 * a read is the rows already there.
 */

package org.thoughtcrime.securesms.bridge.chatstore

/**
 * One message already in the store.
 *
 * @param rowId the row id in their `message` table.
 * @param workerId the Worker id the row was written for, or null for a row this layer did not write.
 * @param sentAt the row's `date_sent`, in milliseconds.
 * @param mine true for a row this account wrote.
 */
data class LocalMessage(
  val rowId: Long,
  val workerId: Long?,
  val body: String?,
  val sentAt: Long,
  val receivedAt: Long,
  val mine: Boolean,
  val read: Boolean,
  val type: Long
)

/** What became of one [ChatStore.write]. */
sealed interface WriteResult {

  /** A new row. [rowId] is what the attachments slice attaches a file to. */
  data class Inserted(val workerId: Long, val rowId: Long) : WriteResult

  /** The store already held it: a repeated page, or the echo of a message this phone sent. */
  data class Duplicate(val workerId: Long, val guid: String) : WriteResult

  /** The store did not want it, and nothing was written. [reason] is for the log and the report. */
  data class Skipped(val workerId: Long, val reason: String) : WriteResult

  /** The write threw. Nothing is retried here; the next sync finds the message again. */
  data class Failed(val workerId: Long, val error: Throwable) : WriteResult
}

/**
 * The conversation's rows, as storage sees them.
 */
interface ChatStore {

  /** Every message in [threadId], oldest first - the order a conversation is read in. */
  fun messages(threadId: Long): List<LocalMessage>

  /**
   * Writes one Worker message into [threadId].
   *
   * Idempotent by the Worker's id: a second call for the same id writes nothing and answers
   * [WriteResult.Duplicate].
   */
  fun write(threadId: Long, message: WorkerMessage): WriteResult

  /**
   * The highest Worker id this store holds, or 0 when it holds none.
   *
   * OURS: this is NOT the sync's cursor any more. It counts the app's own sends, because a send
   * writes its row with the id the Worker gave it - so one send moves this to the top of the thread's
   * id space. See [lastFetchedId] for why that lost the other phone's messages.
   */
  fun lastWorkerId(): Long

  /**
   * OURS: the highest Worker id this phone has actually FETCHED, which is the sync's cursor now.
   *
   * What went wrong with [lastWorkerId] as the cursor: it is a high-water mark over ids this store
   * holds, and the store holds rows it never fetched - our own sends. The Worker hands out ids in
   * insert order, so a message the other phone wrote while this one was not polling sits BELOW the id
   * our next send gave itself. `fetchSince(cursor)` then asks for `id > cursor` and never asks for it
   * again: that message is lost for good, every later pass answers `+0`, and sends keep working - the
   * receive side dies quietly, which is exactly the report (`sync in=0` on every row).
   *
   * So the cursor is advanced only by pages that were actually fetched, and never by a row this phone
   * wrote itself.
   */
  fun lastFetchedId(): Long

  /** Records that the row with this Worker id has been fetched and written (or found already there). */
  fun noteFetched(id: Long)

  /**
   * Forgets where the read got to, so the next pass reads the conversation from the beginning.
   *
   * Needed exactly once, after rows this phone had hidden are put back: they are older than the
   * fetched mark, and an incremental read asks only for what is above it - the rows would be restored
   * on the worker and never asked for here. Re-reading is harmless: `write` answers Duplicate for a
   * row that is already there.
   */
  fun resetFetched() {}

  /** Removes the row written for [workerId]. True when a row was removed. */
  fun delete(workerId: Long): Boolean

  /**
   * Applies the Worker's own delivery and read marks to the row already written for [workerId].
   *
   * A page from `/api/thread?since=` carries rows that are new. A row written by an earlier pass
   * whose `delivered_at` or `read_at` moved afterwards is not in that page - it comes back in the
   * `updates` array of the same answer - so without this the row keeps the single tick it was
   * written with, for as long as it exists.
   *
   * Idempotent: the same marks written twice change nothing, and a row that already carries them is
   * not written again. A null mark means "not yet", never "clear the one that is there", because the
   * Worker hands back the whole row and a mark it has set is never unset.
   *
   * @return true when a row changed, so the conversation has to be told to redraw it.
   */
  fun applyStatus(workerId: Long, deliveredAt: Long?, readAt: Long?): Boolean

  /**
   * OURS. The file of a row that is already written, handed to it again when its key arrives.
   *
   * A picture and a clip are sent row-first: `/api/send` creates the row, the sender uploads, and
   * `/api/attach` writes `media_key` afterwards and bumps `upd_at`. A phone that read the row in that
   * gap found no key, skipped it, and the row that carries the key is not in any later page - it
   * comes back only in the `updates` array. Applying the marks and nothing else left that skip
   * permanent: the bubble stayed empty for good and the file on the Worker was never asked for.
   *
   * Idempotent: a row that already has its attachment is left alone and answers false. A store with
   * no media slice answers false and nothing happens.
   *
   * @return true when the media slice was asked for the row.
   */
  fun applyMedia(threadId: Long, message: WorkerMessage): Boolean = false
}
