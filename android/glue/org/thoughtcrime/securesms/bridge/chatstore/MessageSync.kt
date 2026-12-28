/*
 * OURS, not theirs. The pass that keeps the phone's conversation equal to the Worker's: read where the
 * store left off, ask the Worker for what came after it, write every message once, and stop when the
 * Worker has nothing more.
 *
 * It owns no row and no screen: the rows are [ChatStore]'s, the call is [WorkerChatSource]'s. What it
 * owns is the two rules that make a repeated pass harmless - the cursor is the highest Worker id the
 * store holds, and a message already written is skipped rather than written again.
 *
 * One pass runs at a time. Two passes would both read the same cursor and both write the same page;
 * the store would refuse the second copy, but the reads and the thread updates would interleave for
 * no gain.
 */

package org.thoughtcrime.securesms.bridge.chatstore

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.signal.core.util.logging.Log

/** What one pass did. Counts are for the log and the report, not for a screen. */
data class SyncReport(
  val threadId: Long,
  val cursorBefore: Long,
  /** The high-water of every id the store holds, this phone's own sends included. NOT a wait cursor. */
  val cursorAfter: Long,
  /**
   * The id the next FETCH starts after - the same value [cursorBefore] was read from.
   *
   * The long poll has to ask "is there anything above what I have FETCHED". Asking with
   * [cursorAfter] meant that one send of his own moved the question past rows the phone had not
   * fetched yet, so the worker had nothing above that id to hand it and the request sat its full
   * 25 seconds before the next pass picked the message up (his trace: /api/wait srv=27669ms, then
   * /api/thread tot=3432ms).
   */
  val fetchedAfter: Long,
  val inserted: Int,
  val duplicates: Int,
  val skipped: Int,
  val failed: Int,
  val removed: Int,
  val applied: Int,
  val seen: Int,
  val changesAt: Long,
  val pages: Int,
  val stopped: StopReason
) {
  /** True when this pass changed nothing: a poll that found nothing new. */
  val quiet: Boolean
    get() = inserted == 0 && removed == 0 && applied == 0
}

/** Why a pass ended. */
enum class StopReason {

  /** The Worker had nothing left: the thread is up to date. */
  DRAINED,

  /** The Worker handed back nothing above the cursor, so asking again would loop. */
  NO_PROGRESS,

  /** The page limit was reached; the next pass starts where this one stopped. */
  PAGE_LIMIT,

  /**
   * A row could not be written. The cursor stops in front of it, so the next pass asks for it again
   * instead of stepping over it.
   */
  WRITE_FAILED
}

/**
 * @param pageSize how many messages a page is expected to hold. It is not a request parameter - the
 *   client decides that - it is how this pass knows a short page means "drained". A source that
 *   always returns everything ignores it harmlessly.
 * @param maxPages a hard stop for a Worker that keeps answering. Each pass starts from the cursor,
 *   so a pass that stops here loses nothing.
 */
class MessageSync(
  private val source: WorkerChatSource,
  private val store: ChatStore,
  private val pageSize: Int = DEFAULT_PAGE_SIZE,
  private val maxPages: Int = DEFAULT_MAX_PAGES
) {

  private val TAG = Log.tag(MessageSync::class)

  private val gate = Mutex()

  /**
   * Brings [threadId] up to date. Suspends on the Worker's call; run it off the main thread.
   *
   * Errors from the Worker propagate: a network failure is the caller's to retry, and a pass that
   * swallowed it would look like "nothing new" for as long as the network stayed down.
   */
  suspend fun sync(threadId: Long, changesSince: Long = 0L): SyncReport = gate.withLock {
    /* OURS: the cursor is what was FETCHED, not what the store holds - our own sends write their row
       with the Worker's id and would otherwise move the mark past messages nobody has read yet. */
    val cursorBefore = store.lastFetchedId()
    var cursor = cursorBefore
    var inserted = 0
    var duplicates = 0
    var skipped = 0
    var failed = 0
    var pages = 0
    var stopped = StopReason.DRAINED

    while (true) {
      val page = source.fetchSince(cursor)
      pages++

      if (page.isEmpty()) {
        stopped = StopReason.DRAINED
        break
      }

      var advanced = false
      var blocked = false

      /* oldest first, so a reply is written after the message it answers and the quote finds its row */
      for (message in page.sortedBy { it.id }) {
        val result = store.write(threadId, message)
        when (result) {
          is WriteResult.Inserted -> inserted++
          is WriteResult.Duplicate -> duplicates++
          is WriteResult.Skipped -> skipped++
          is WriteResult.Failed -> {
            failed++
            /* the id, so a message that never reached the screen can be named from the report */
            com.devicehealth.app.Trace.mark("sync.row-failed " + message.id)
          }
        }

        /* A row that did not land is a hole, and the cursor is a high-water mark: moving it past the
           hole would leave the message out of the conversation for good, because every later pass
           starts above it. So the pass stops here and the next one asks for this row again. */
        if (result is WriteResult.Failed) { blocked = true; break }

        /* fetched and dealt with: the mark may pass it. A failed row above never reaches this line,
           so a hole stops the mark instead of being skipped over. */
        store.noteFetched(message.id)

        if (message.id > cursor) {
          cursor = message.id
          advanced = true
        }
      }

      if (blocked) {
        Log.w(TAG, "A row in this page could not be written; the cursor stays at $cursor for the next pass")
        stopped = StopReason.WRITE_FAILED
        break
      }

      if (!advanced) {
        Log.w(TAG, "The Worker answered with nothing above $cursor; stopping this pass")
        stopped = StopReason.NO_PROGRESS
        break
      }

      if (page.size < pageSize) {
        stopped = StopReason.DRAINED
        break
      }

      if (pages >= maxPages) {
        stopped = StopReason.PAGE_LIMIT
        break
      }
    }

    val removed = sweepRemovals()
    val marks = applyMarks(threadId, changesSince)

    val report = SyncReport(
      threadId = threadId,
      cursorBefore = cursorBefore,
      cursorAfter = store.lastWorkerId(),
      fetchedAfter = store.lastFetchedId(),
      inserted = inserted,
      duplicates = duplicates,
      skipped = skipped,
      failed = failed,
      removed = removed,
      applied = marks.applied,
      seen = marks.seen,
      changesAt = marks.changesAt,
      pages = pages,
      stopped = stopped
    )

    Log.i(TAG, "Thread $threadId: ${report.cursorBefore} -> ${report.cursorAfter}, +$inserted new, $duplicates already there, $skipped skipped, $failed failed, $removed removed, ${marks.applied} mark(s) applied, ${report.pages} page(s), ${report.stopped}")

    report
  }

  /**
   * The other phone's delivery and read marks, applied to rows this store already holds.
   *
   * Without this the tick is frozen at whatever the row was written with: `write` is the only thing
   * that ever set the receipt columns, and it only ever sees messages that are new. A message of
   * mine that the other phone fetched ten seconds later is not new - it arrives in `updates`, on
   * every poll after the mark moved - and that array is what this pass reads.
   *
   * It runs after the messages and the deletions so a row inserted by this pass is there to be
   * marked, and it is asked last because a mark for a message that does not exist yet is a no-op
   * rather than an error. The cursor moves whether or not a row changed: it is the Worker's own time,
   * not a count of what was written.
   */
  private suspend fun applyMarks(threadId: Long, changesSince: Long): Marks {
    val updates = source as? WorkerUpdates ?: return Marks(0, 0, changesSince)

    val batch = updates.updatesSince(changesSince)
    var applied = 0
    var media = 0
    /* how many rows arrived carrying a mark at all: the number that says whether the other phone's
       receipt reached this one, before any question of placing it */
    var marked = 0

    for (row in batch.rows) {
      if (row.deletedAt != null) {
        continue
      }

      if (row.deliveredAt != null || row.readAt != null) marked++

      if (store.applyStatus(row.id, row.deliveredAt, row.readAt)) {
        applied++
      }

      /* OURS: this array is also where a picture, a clip or a file finally gets its key.

         A picture and a clip are sent row-first: `/api/send` creates the row, the sender uploads,
         `/api/attach` writes `media_key` and bumps `upd_at`. A phone that read the row in that gap
         skipped it for having no key, and the row with the key is not in any later page - only here.
         The marks were applied and the key was not, so the skip was permanent and the bubble stayed
         empty for good. */
      if (store.applyMedia(threadId, row)) {
        media++
      }
    }

    if (media > 0) {
      Log.i(TAG, "Thread $threadId: $media row(s) got their file after the page had already carried them")
    }

    /* OURS: the one line that separates "no receipt came" from "a receipt came and this phone could
       not place it". `marked` counts the rows the worker says carry a mark; `applied` the ones this
       store changed. Written only when a mark was in the batch, so a quiet conversation stays quiet,
       and never per row - 200 rows per pass is what drowned the ring. */
    if (marked > 0) {
      com.devicehealth.app.Trace.mark("mark.batch seen=" + batch.rows.size + " marked=" + marked + " applied=" + applied)
    }

    return Marks(applied, batch.rows.size, batch.changesAt)
  }

  /** What one pass of the marks did: how many rows changed, and where the next pass asks from. */
  private data class Marks(val applied: Int, val seen: Int, val changesAt: Long)

  /** Deletions, for a source that can answer them. A source that cannot is simply not asked. */
  private suspend fun sweepRemovals(): Int {
    val removals = source as? WorkerRemovals ?: return 0

    /* ONE LINE FOR THE PASS, NOT ONE PER ID.
     *
     * `/api/thread`'s first answer of a session carries every deletion and every hidden row the
     * account can see (`src/api.js` removedSince, t = 0), and the client is meant to ignore the ids it
     * does not hold. On his phone that was 37 `mark.missed no-thread` rows in one pass, every cold
     * start - rows that are not faults, and that pushed the read path's own lines out of the ring
     * before anything could read them. The count says the same thing in one line. */
    var asked = 0
    var removed = 0
    for (workerId in removals.removedSince()) {
      asked++
      if (store.delete(workerId)) {
        removed++
      }
    }

    if (asked > 0 && removed < asked) {
      com.devicehealth.app.Trace.mark("remove.absent asked=" + asked + " removed=" + removed)
    }

    return removed
  }

  companion object {
    /** `/api/thread` caps a page at 400 and defaults to 200. */
    const val DEFAULT_PAGE_SIZE = 200

    /** Ten full pages is more than a phone needs to catch up in one pass; the rest waits for the next. */
    const val DEFAULT_MAX_PAGES = 10
  }
}
