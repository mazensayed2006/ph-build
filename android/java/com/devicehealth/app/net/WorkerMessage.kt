/*
 * One message as the worker sends it.
 *
 * The fields are `/api/thread`'s own (`mapMsgRow`, `src/api.js` line 214), not invented: the
 * worker's global message id, who wrote it, its kind, its body and its times. `id` is what dedupe
 * and the sync cursor are keyed by, and it never changes for a message, which is what makes a
 * repeated page harmless.
 *
 * The storage slice wrote the same shape first (`android/glue/.../bridge/chatstore/WorkerMessage.kt`
 * on `feat/chat-message-store`, commit 4b27ba9) and this type keeps its field list and its
 * meanings one for one, so the two can be collapsed into one when that branch merges. The last four
 * fields are additions this layer reads from the same answer and that the store does not write;
 * they all have defaults, so a caller building a message by hand still compiles.
 */
package com.devicehealth.app.net

import org.json.JSONArray
import org.json.JSONObject

/**
 * @param id the worker's global message id. It is the dedupe key and the sync cursor.
 * @param mine true when this account wrote it. The same call returns both directions, so a store has
 *   to write our own messages too.
 * @param kind `text`, `voice`, `image`, `video`, `file`, `poll`, `contact` or `location`, the
 *   worker's own set (`/api/send`, `src/api.js` line 1330). Kept as the wire string; [messageKind]
 *   is the typed read.
 * @param body the text, or the JSON the worker keeps for a poll, a contact or a location. Null for an
 *   image, a clip or a file with no caption. A sealed body starts with `E2:` (ratchet) or `E1:`
 *   (the older passphrase path); see [isSealed].
 * @param createdAt the worker's timestamp, in milliseconds.
 * @param replyTo the worker id of the message this one answers, or null.
 * @param deletedAt non-null when the worker already holds it deleted.
 * @param deliveredAt/readAt the peer's marks on a message this account sent. They are the two ticks.
 * @param editedAt when the body was last edited.
 * @param mediaKey/mediaType/mediaSize/durationMs the attachment's facts.
 * @param fwd/trimStart/trimEnd/muted carried for the surfaces that render them.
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
  val reactedAt: Long? = null,
  val reactions: List<Reaction> = emptyList(),
  val reply: ReplyRef? = null,
  val poll: PollTally? = null,
  /**
   * OURS: the row's own client id, as the worker stores and returns it.
   *
   * A body sealed from this build on is bound to it (see `BodySeal.TAG_BOUND_ROW`), so this is what
   * the open rebuilds the AAD from. Null on a row stored without one: every row written before the
   * worker returned the field, and the split media row `/api/attach` creates.
   */
  val clientId: String? = null
) {

  /** The kind as a type, with [MessageKind.UNKNOWN] for anything this layer has not been taught. */
  val messageKind: MessageKind
    get() = MessageKind.of(kind)

  /**
   * True when [body] is an envelope rather than words. `src/app.js` seals every text body before it
   * sends it (`ratchetSeal`, line 5115), so a body that does not start with a tag is either a
   * non-text kind's JSON or something that was written before sealing existed.
   */
  val isSealed: Boolean
    get() = body != null && (body.startsWith(E2_TAG) || body.startsWith(EK_TAG))

  /** True when the message is still on its way: the row exists but the file has not landed yet. */
  val awaitingMedia: Boolean
    get() = mediaKey == null && (kind == KIND_IMAGE || kind == KIND_VIDEO || kind == KIND_FILE)

  /** The three states a sent message can be in, from the peer's two marks. */
  val deliveryState: DeliveryState
    get() = when {
      !mine -> DeliveryState.RECEIVED
      readAt != null -> DeliveryState.READ
      deliveredAt != null -> DeliveryState.DELIVERED
      else -> DeliveryState.SENT
    }

  companion object {
    const val KIND_TEXT = "text"
    const val KIND_VOICE = "voice"
    const val KIND_IMAGE = "image"
    const val KIND_VIDEO = "video"
    const val KIND_FILE = "file"
    const val KIND_POLL = "poll"
    const val KIND_CONTACT = "contact"
    const val KIND_LOCATION = "location"

    /** `E2_TAG` and `EK_TAG` in `src/app.js` (lines 5082 and 5006). */
    const val E2_TAG = "E2:"
    const val EK_TAG = "E1:"

    /** Reads one row of `/api/thread`, `/api/wait` or `/api/send`. */
    fun from(o: JSONObject): WorkerMessage {
      val body = o.stringOrNull("body")
      return WorkerMessage(
        id = o.optLong("id", 0L),
        mine = o.optBoolean("mine", false),
        kind = o.optString("kind", KIND_TEXT),
        body = body,
        createdAt = o.optLong("createdAt", 0L),
        replyTo = o.longOrNull("replyTo"),
        deletedAt = o.longOrNull("deletedAt"),
        deliveredAt = o.longOrNull("deliveredAt"),
        readAt = o.longOrNull("readAt"),
        editedAt = o.longOrNull("editedAt"),
        mediaKey = o.stringOrNull("mediaKey"),
        mediaType = o.stringOrNull("mediaType"),
        mediaSize = o.longOrNull("mediaSize"),
        durationMs = o.longOrNull("durationMs"),
        fwd = o.optInt("fwd", 0) != 0,
        trimStart = o.longOrNull("trimStart"),
        trimEnd = o.longOrNull("trimEnd"),
        muted = o.optInt("muted", 0) != 0,
        reactedAt = o.longOrNull("reactedAt"),
        reactions = Reaction.list(o.optJSONArray("reactions")),
        reply = o.optJSONObject("reply")?.let { ReplyRef.from(it) },
        poll = if (o.has("votes")) PollTally.from(o) else null,
        clientId = o.stringOrNull("clientId")
      )
    }
  }
}

/** How far a message this account sent has got. */
enum class DeliveryState {
  /** Someone else's message. The marks on it are ours, not theirs. */
  RECEIVED,

  /** Stored on the worker, not yet picked up by the other phone. */
  SENT,

  /** The other phone has it (`delivered_at`). The first tick. */
  DELIVERED,

  /** The other phone has read it (`read_at`). The second tick. */
  READ
}

/** The worker's message kinds, with a place to put one this layer has not seen. */
enum class MessageKind(val wire: String) {
  TEXT(WorkerMessage.KIND_TEXT),
  VOICE(WorkerMessage.KIND_VOICE),
  IMAGE(WorkerMessage.KIND_IMAGE),
  VIDEO(WorkerMessage.KIND_VIDEO),
  FILE(WorkerMessage.KIND_FILE),
  POLL(WorkerMessage.KIND_POLL),
  CONTACT(WorkerMessage.KIND_CONTACT),
  LOCATION(WorkerMessage.KIND_LOCATION),

  /** A kind added to the worker after this file was written. The raw string is still on the message. */
  UNKNOWN("");

  companion object {
    fun of(value: String?): MessageKind {
      for (kind in values()) {
        if (kind != UNKNOWN && kind.wire == value) return kind
      }
      return UNKNOWN
    }
  }
}

/** One emoji on one message, with who put it there (`attachReactions`, `src/api.js` line 566). */
data class Reaction(
  val emoji: String,
  val count: Int,
  val mine: Boolean,
  val users: List<Reactor> = emptyList()
) {
  companion object {
    fun from(o: JSONObject): Reaction = Reaction(
      emoji = o.optString("e", ""),
      count = o.optInt("n", 0),
      mine = o.optBoolean("mine", false),
      users = Reactor.list(o.optJSONArray("users"))
    )

    fun list(a: JSONArray?): List<Reaction> {
      if (a == null) return emptyList()
      val out = ArrayList<Reaction>(a.length())
      for (i in 0 until a.length()) {
        val one = a.optJSONObject(i)
        if (one != null) out.add(from(one))
      }
      return out
    }
  }
}

/** One person who reacted. `me` is true for this account. */
data class Reactor(
  val id: Long,
  val name: String,
  val avatar: String? = null,
  val me: Boolean = false
) {
  companion object {
    fun from(o: JSONObject): Reactor = Reactor(
      id = o.optLong("id", 0L),
      name = o.optString("name", ""),
      avatar = o.stringOrNull("avatar"),
      me = o.optBoolean("me", false)
    )

    fun list(a: JSONArray?): List<Reactor> {
      if (a == null) return emptyList()
      val out = ArrayList<Reactor>(a.length())
      for (i in 0 until a.length()) {
        val one = a.optJSONObject(i)
        if (one != null) out.add(from(one))
      }
      return out
    }
  }
}

/** The message a reply points at (`attachReplies`, `src/api.js` line 549). */
data class ReplyRef(
  val id: Long,
  val kind: String,
  val body: String?,
  val mine: Boolean,
  val deleted: Boolean
) {
  companion object {
    fun from(o: JSONObject): ReplyRef = ReplyRef(
      id = o.optLong("id", 0L),
      kind = o.optString("kind", ""),
      body = o.stringOrNull("body"),
      mine = o.optBoolean("mine", false),
      deleted = o.optBoolean("deleted", false)
    )
  }
}

/**
 * A poll's tally. The question and the options are in the message's [WorkerMessage.body] as
 * `{"q": ..., "o": [...], "multi": ...}`; [PollTally] is only the votes (`attachPolls`,
 * `src/api.js` line 574).
 */
data class PollTally(
  /**
   * How many votes each option has, by option index. A poll's body is sealed, so the worker does not
   * know how many options there are and answers with the indexes it has votes for - an option with
   * no entry has none. The older array form is still read, for a worker that has not changed yet.
   */
  val counts: Map<Int, Int>,
  val myVotes: List<Int>,
  val myVote: Int
) {

  /** Votes for [option], 0 when nobody picked it. */
  fun votesFor(option: Int): Int = counts[option] ?: 0

  companion object {
    fun from(o: JSONObject): PollTally {
      val counts = HashMap<Int, Int>()
      val sparse = o.optJSONObject("votes")
      if (sparse != null) {
        val keys = sparse.keys()
        while (keys.hasNext()) {
          val key = keys.next()
          val index = key.toIntOrNull() ?: continue
          counts[index] = sparse.optInt(key, 0)
        }
      } else {
        val a = o.optJSONArray("votes")
        if (a != null) for (i in 0 until a.length()) counts[i] = a.optInt(i, 0)
      }

      val mine = ArrayList<Int>()
      val b = o.optJSONArray("myVotes")
      if (b != null) for (i in 0 until b.length()) mine.add(b.optInt(i, 0))
      return PollTally(counts = counts, myVotes = mine, myVote = o.optInt("myVote", -1))
    }
  }
}

/** A poll's own body, parsed. */
data class PollBody(
  val question: String,
  val options: List<String>,
  val multi: Boolean
) {
  companion object {
    fun parse(body: String?): PollBody? {
      if (body.isNullOrBlank()) return null
      return try {
        val o = JSONObject(body)
        val options = ArrayList<String>()
        val a = o.optJSONArray("o")
        if (a != null) for (i in 0 until a.length()) options.add(a.optString(i, ""))
        PollBody(question = o.optString("q", ""), options = options, multi = o.optBoolean("multi", false))
      } catch (e: Exception) {
        null
      }
    }
  }
}

/** The other phone, as the worker reports it (`peerPresence`, `src/api.js` line 108). */
data class PeerPresence(
  val avatar: String? = null,
  val online: Boolean = false,
  val lastSeen: Long? = null,
  val seenRecently: Boolean = false,
  val alarmSeen: Long = 0L,
  val typingAt: Long = 0L
) {
  companion object {
    fun from(o: JSONObject?): PeerPresence? {
      if (o == null) return null
      return PeerPresence(
        avatar = o.stringOrNull("avatar"),
        online = o.optBoolean("online", false),
        lastSeen = o.longOrNull("lastSeen"),
        seenRecently = o.optBoolean("seenRecently", false),
        alarmSeen = o.optLong("alarmSeen", 0L),
        typingAt = o.optLong("typingAt", 0L)
      )
    }
  }
}

/** One answer of `/api/thread` or `/api/wait`. */
data class ThreadPage(
  val messages: List<WorkerMessage> = emptyList(),
  val updates: List<WorkerMessage> = emptyList(),
  val removed: List<Long> = emptyList(),
  val serverTime: Long = 0L,
  val peer: PeerPresence? = null,
  val purgeAt: Long = 0L,
  val waited: Long = 0L,
  val timedOut: Boolean = false
) {
  val empty: Boolean
    get() = messages.isEmpty() && updates.isEmpty() && removed.isEmpty()

  companion object {
    fun from(o: JSONObject): ThreadPage = ThreadPage(
      messages = list(o.optJSONArray("messages")),
      updates = list(o.optJSONArray("updates")),
      removed = longList(o.optJSONArray("removed")),
      serverTime = o.optLong("t", 0L),
      peer = PeerPresence.from(o.optJSONObject("peer")),
      purgeAt = o.optLong("purge", 0L),
      waited = o.optLong("waited", 0L),
      timedOut = o.optBoolean("timeout", false)
    )

    private fun list(a: JSONArray?): List<WorkerMessage> {
      if (a == null) return emptyList()
      val out = ArrayList<WorkerMessage>(a.length())
      for (i in 0 until a.length()) {
        val one = a.optJSONObject(i)
        if (one != null) out.add(WorkerMessage.from(one))
      }
      return out
    }

    private fun longList(a: JSONArray?): List<Long> {
      if (a == null) return emptyList()
      val out = ArrayList<Long>(a.length())
      for (i in 0 until a.length()) out.add(a.optLong(i, 0L))
      return out
    }
  }
}

/** `/api/ping`. No auth, no schema: the cheapest liveness check the worker has. */
data class ServerInfo(
  val ok: Boolean,
  val time: Long,
  val version: Int,
  val build: String
)

/** One account on the worker. */
data class User(
  val id: Long,
  val username: String,
  val displayName: String
) {
  companion object {
    fun from(o: JSONObject?): User {
      if (o == null) return User(0L, "", "")
      return User(
        id = o.optLong("id", 0L),
        username = o.optString("username", ""),
        displayName = o.optString("displayName", "")
      )
    }
  }
}

/** What `/api/login` answers: the token that goes on every later call, and who it belongs to. */
data class Session(
  val token: String,
  val user: User
)

/** The other account this one talks to (`peerRow`, `src/api.js` line 148). */
data class PeerAccount(
  val id: Long,
  val username: String,
  val displayName: String,
  val avatar: String? = null
) {
  companion object {
    fun from(o: JSONObject?): PeerAccount? {
      if (o == null) return null
      return PeerAccount(
        id = o.optLong("id", 0L),
        username = o.optString("username", ""),
        displayName = o.optString("displayName", ""),
        avatar = o.stringOrNull("avatar")
      )
    }
  }
}

/** `/api/me`: the signed-in account, whether it is the server's owner, and its peer. */
data class Account(
  val user: User,
  val isOwner: Boolean,
  val hasPin: Boolean,
  val avatar: String?,
  val peer: PeerAccount?,
  /**
   * Whether this account is paired, as the worker answers it (`/api/me` -> `paired`, `src/api.js`
   * line 2257). [peer] is not the same thing: the owner's dashboard names the other account even
   * when nothing is paired, so a screen that needs the truth reads this.
   */
  val paired: Boolean = false,
  /** The number the chat account is created on; null until this phone has set it once. */
  val phone: String? = null
)

/** What to send. One of these becomes one `POST /api/send` body. */
data class SendRequest(
  val kind: MessageKind,
  val body: String? = null,
  val clientId: String = java.util.UUID.randomUUID().toString(),
  val replyTo: Long? = null,
  val forward: Boolean = false,
  val mediaKey: String? = null,
  val mediaType: String? = null,
  val mediaSize: Long? = null,
  val durationMs: Long? = null,
  val muted: Boolean = false,
  val pending: Boolean = false,
  val trimStart: Long? = null,
  val trimEnd: Long? = null
) {

  /**
   * The body the worker reads (`src/api.js` line 1330 onward). Only the fields that are set are
   * written: the worker treats an absent `replyTo` and a `replyTo` of 0 the same way, and sending
   * fewer keys keeps the body small.
   */
  fun toJson(): JSONObject {
    val o = JSONObject()
    o.put("kind", kind.wire)
    if (body != null) o.put("body", body)
    o.put("clientId", clientId)
    if (replyTo != null && replyTo > 0L) o.put("replyTo", replyTo)
    if (forward) o.put("fwd", true)
    if (mediaKey != null) o.put("mediaKey", mediaKey)
    if (mediaType != null) o.put("mediaType", mediaType)
    if (mediaSize != null) o.put("mediaSize", mediaSize)
    if (durationMs != null) o.put("durationMs", durationMs)
    if (muted) o.put("muted", true)
    if (pending) o.put("pending", true)
    if (trimStart != null) o.put("trimStart", trimStart)
    if (trimEnd != null) o.put("trimEnd", trimEnd)
    return o
  }
}

/** What `/api/send` answers. [duplicate] is true when the worker already held this `clientId`. */
data class SendResult(
  val message: WorkerMessage,
  val duplicate: Boolean
)

/** What `/api/msg/react` answers: the whole tally for that message, after the change. */
data class ReactionResult(
  val messageId: Long,
  val reactions: List<Reaction>,
  val reactedAt: Long
)

/** What `/api/attach` answers. */
data class AttachResult(
  val messageId: Long,
  val mediaKey: String
)

/** A stored file: its key, its type and its size. */
data class UploadRef(
  val key: String,
  val type: String,
  val size: Long
)

/** A byte range, both ends inclusive, as the `Range` header spells it. */
data class MediaRange(
  val start: Long,
  val endInclusive: Long? = null
) {
  fun header(): String = if (endInclusive == null) "bytes=$start-" else "bytes=$start-$endInclusive"
}

/** The bytes of one stored file, with what the worker said about them. */
data class MediaBytes(
  val data: ByteArray,
  val contentType: String,
  val partial: Boolean = false,
  val totalSize: Long? = null,
  val rangeStart: Long? = null,
  val rangeEnd: Long? = null
) {

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is MediaBytes) return false
    return data.contentEquals(other.data) && contentType == other.contentType && partial == other.partial
  }

  override fun hashCode(): Int {
    var result = data.contentHashCode()
    result = 31 * result + contentType.hashCode()
    result = 31 * result + partial.hashCode()
    return result
  }
}

/* ---------- JSON readers ----------
   The worker sends a key as null rather than leaving it out (`mapMsgRow`), and org.json answers 0
   for both a missing key and a null one. These two tell the difference, so an absent `readAt` stays
   null instead of becoming the epoch. */

internal fun JSONObject.stringOrNull(key: String): String? {
  if (!has(key) || isNull(key)) return null
  val value = optString(key, "")
  return if (value.isEmpty()) null else value
}

internal fun JSONObject.longOrNull(key: String): Long? {
  if (!has(key) || isNull(key)) return null
  return optLong(key, 0L)
}
