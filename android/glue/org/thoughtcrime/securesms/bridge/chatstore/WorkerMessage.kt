/*
 * OURS, not theirs. One message as the Worker sends it, and the single method this layer needs from
 * the Worker client.
 *
 * The client is `net/WorkerApi.kt` (a separate slice of the bridge). It implements [WorkerChatSource]
 * and this file names the shape it hands over, so transport and storage never grow a second opinion
 * about what a message is. Nothing here talks HTTP: the layer below the client cannot tell where the
 * list came from, which is what lets it be tested with a list of three messages.
 *
 * The fields are `/api/thread`'s own (src/api.js, `mapMsgRow`), not invented: the Worker's global
 * message id, who wrote it, its kind, its body and its times. `id` is what dedupe and the sync cursor
 * are keyed by.
 */

package org.thoughtcrime.securesms.bridge.chatstore

/**
 * One row of the Worker's conversation.
 *
 * @param id the Worker's global message id. It is the dedupe key and the sync cursor; it never
 *   changes for a message, which is what makes a repeated page harmless.
 * @param mine true when this account wrote it. The same call returns both directions, so the store
 *   has to write our own messages too - a message that exists only on the server is missing from the
 *   phone's conversation.
 * @param kind `text`, `voice`, `image`, `video`, `file`, `poll`, `contact` or `location`, the Worker's
 *   own set (`/api/send`).
 * @param body the text, or the JSON the Worker keeps for a poll, a contact or a location. Null for an
 *   image, a clip or a file with no caption.
 * @param createdAt the Worker's timestamp, in milliseconds. It is the message's time everywhere: the
 *   store writes it as both `date_sent` and `date_received`.
 * @param replyTo the Worker id of the message this one answers, or null.
 * @param deletedAt non-null when the Worker already holds it deleted; the store skips those.
 * @param mediaKey/mediaType/mediaSize/durationMs the attachment's facts. Storage does not write
 *   attachment rows - the attachments slice does - but it carries them so the row it inserts can be
 *   handed back with them.
 * @param fwd/trimStart/trimEnd/muted carried for the slices that render them; storage does not write
 *   them.
 */
data class WorkerMessage(
  val id: Long,
  val mine: Boolean,
  val kind: String,
  val body: String?,
  val createdAt: Long,
  val replyTo: Long? = null,
  val deletedAt: Long? = null,
  val deliveredAt: Long? = null,
  val readAt: Long? = null,
  val editedAt: Long? = null,
  val mediaKey: String? = null,
  val mediaType: String? = null,
  val mediaSize: Long? = null,
  val durationMs: Long? = null,
  val fwd: Boolean = false,
  val trimStart: Long? = null,
  val trimEnd: Long? = null,
  val muted: Boolean = false,
  /**
   * A poll's votes, when the Worker sent them with this row (`attachPolls`). The question and the
   * options are in [body]; this is only the tally, and it is null for every other kind.
   */
  val poll: com.devicehealth.app.net.PollTally? = null,
  /**
   * OURS: the row's own client id, as the Worker stores and returns it.
   *
   * A body sealed from this build on is bound to it (see `BodySeal.TAG_BOUND_ROW`), so this is the
   * value an open rebuilds the AAD from - the row's own name for itself, and the only thing in the
   * envelope's AAD that says WHICH message it is. Null on a row the Worker stored without one: every
   * row written before it returned the field, and the split media row `/api/attach` creates.
   */
  val clientId: String? = null
)

/**
 * Everything the store needs from the Worker: the messages after a given id, oldest first.
 *
 * `net/WorkerApi.kt` is the implementation. `/api/thread?since=<id>` is the call it wraps, and its
 * response is already ordered by id, so an implementation that hands the list straight through is
 * correct.
 */
interface WorkerChatSource {

  /**
   * The messages with an id greater than [id], oldest first.
   *
   * A page may be empty (nothing new) and may be shorter than a full page (the thread is drained).
   * It must not be handed back unsorted or with an id at or below [id]: the sync stops rather than
   * loop, but it cannot recover a message it never saw.
   */
  suspend fun fetchSince(id: Long): List<WorkerMessage>
}

/**
 * The deletions the Worker knows about, for a source that can answer them.
 *
 * `/api/thread` returns them in the same response as the messages (`removed`), so the client can
 * implement this too. It is a separate interface because it is a separate question, and because a
 * source that cannot answer it must not have to pretend it can.
 */
interface WorkerRemovals {

  /** The Worker ids of messages deleted on either side since the last sweep. */
  suspend fun removedSince(): List<Long>
}

/**
 * One batch of the other phone's marks, and the time to ask from next.
 *
 * @param rows every message whose `upd_at` moved past the cursor: a delivery mark, a read mark, an
 *   edit, a reaction. Only the receipt fields are read here; the rest is the reactions slice's.
 * @param changesAt the Worker's own `t` for this answer, to be passed back as the cursor next time.
 */
data class UpdateBatch(
  val rows: List<WorkerMessage>,
  val changesAt: Long
)

/**
 * The marks that moved since a cursor, for a source that can answer them.
 *
 * Separate from [WorkerChatSource] for the same reason [WorkerRemovals] is: it is a different
 * question, asked of the same endpoint, and a source that cannot answer it must not have to pretend
 * it can. `/api/thread?t=<cursor>` answers it in the same response as the messages.
 */
interface WorkerUpdates {

  /**
   * The messages whose status moved after [changesSince], and the cursor for the next call.
   *
   * A cursor of 0 asks for everything the Worker still holds, which is what a cold start wants: the
   * rows written while the app was closed were written with whatever marks the page carried then.
   */
  suspend fun updatesSince(changesSince: Long): UpdateBatch
}
