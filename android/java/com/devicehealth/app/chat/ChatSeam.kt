package com.devicehealth.app.chat

/*
 * OURS. The two things the status layer needs from the rest of the app, and the shapes it speaks.
 *
 * Neither interface has an implementation here. `net/WorkerApi.kt` (its own slice) implements
 * `ChatTransport`; the message store (its own slice) implements `ChatStore`. This file exists so
 * those two can be written, merged and compiled in any order: the status layer compiles against
 * these five members and nothing else.
 *
 * The field names in `ChatRow` are the worker's own (`src/api.js`, `mapMsgRow`), so whoever maps a
 * response into this type does not have to rename anything.
 */

/** One emoji on one message, counted the way `attachReactions` counts it. */
data class ChatReaction(
  val emoji: String,
  val count: Int,
  val mine: Boolean
)

/** The message a reply points at (`attachReplies`): `{id, kind, body, mine, deleted}`. */
data class ChatReply(
  val id: Long,
  val mine: Boolean,
  val kind: String,
  val body: String?,
  val deleted: Boolean
)

/**
 * One message as the status layer reads it. Everything except `pending` and `failed` comes straight
 * off the worker's JSON; those two are this phone's, and default to false for a row the server sent.
 */
data class ChatRow(
  val id: Long,
  val mine: Boolean,
  val kind: String,
  val body: String?,
  val createdAt: Long,
  val deliveredAt: Long?,
  val readAt: Long?,
  val replyTo: Long?,
  val reply: ChatReply?,
  val reactions: List<ChatReaction>,
  val pending: Boolean = false,
  val failed: Boolean = false
)

/** The calls the worker answers for this layer. Both are POSTs and both need the session. */
interface ChatTransport {

  /**
   * `POST /api/read` with `{id}`. The server marks every message of theirs up to and including
   * `id` as read (`read_at`) and bumps the update cursor so the other phone learns it.
   *
   * Returns true when the server answered `{ok:true}`. A false leaves the cursor where it was, so
   * the next look at the conversation tries again.
   */
  suspend fun markRead(id: Long): Boolean

  /**
   * `POST /api/msg/react` with `{id, emoji}`. A null emoji removes my reaction; the server keeps one
   * reaction per person per message, so this replaces whatever I had.
   *
   * Returns the settled list for that message (the server's own `reactions` array, mapped), or null
   * when the call failed - the caller then puts the list back the way it was.
   */
  suspend fun react(messageId: Long, emoji: String?): List<ChatReaction>?
}

/** What this layer writes into the local store. Both calls must wake the conversation. */
interface ChatStore {

  /** The highest id of a message of theirs that is in the store, or 0. Read receipts are sent for it. */
  fun newestIncomingId(): Long

  /** The row's status columns, as `ChatStatus.localColumns()` says. */
  fun setStatus(messageId: Long, status: ChatStatus)

  /** The row's whole reaction list, replaced. The server always sends the complete list. */
  fun setReactions(messageId: Long, reactions: List<ChatReaction>)
}
