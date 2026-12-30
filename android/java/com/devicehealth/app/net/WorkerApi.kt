/*
 * The one door to the chat worker.
 *
 * Every call the native side needs from `<worker>/api/...` goes through this interface: sign in, send,
 * sync, delivered/read marks, reactions, attachments. The shapes are read from `src/api.js` in this
 * repository, not invented; `android/NET-API.md` carries the same table with the handler each entry
 * comes from, so a worker change can be checked against one file instead of the whole tree.
 *
 * Why an interface and exactly one implementation: the chat screen and the drain service both need
 * the same calls, and a second copy of this code is how two callers end up disagreeing about what a
 * 401 means. `HttpWorkerApi` is the only implementation, and it is OkHttp, which the app already
 * carries at 5.3.2 (`app/build.gradle` line 141).
 *
 * The token: `/api/login` hands back a 90-day session token (`makeSession`, `src/api.js` line 83).
 * It is kept in the same SharedPreferences the rest of the app reads (`ph` / `token`), so the WebView
 * page and the native side share one session instead of opening two.
 *
 * Bodies are sealed before they get here. `ratchetSeal()` in `src/app.js` (line 5115) encrypts every
 * text body and the worker only ever stores the envelope, so `body` on the wire is `E2:...` for a
 * sealed ratchet message and `E1:...` for the older passphrase path. This layer encrypts and
 * decrypts nothing: a caller that holds plain words and no sealing path must not send them, because
 * they would sit in the worker's database in the clear (`src/app.js` line 5423 refuses to).
 */
package com.devicehealth.app.net

import java.io.File
import org.json.JSONObject

interface WorkerApi {

  /** Origin of the worker, with no trailing slash, for example `https://host.workers.dev`. */
  val baseUrl: String

  /**
   * Adopt a token that was obtained somewhere else, such as the page's `localStorage['ph_t']` handed
   * over by the `NativeAccount` bridge. It is written to the same store `login` writes to.
   */
  fun adoptToken(token: String)

  /** True when a token is stored, without checking whether the worker still accepts it. */
  fun hasToken(): Boolean

  /**
   * `GET /api/ping`, no auth. The cheapest way to tell "the worker is down" from "the phone is
   * offline", and the one call that answers before the schema is even built.
   */
  suspend fun ping(): ServerInfo

  /**
   * `POST /api/login {username, password}` -> `{token, user}`. The worker lowercases and trims the
   * username itself and never trims the password. The token is stored before this returns.
   *
   * @throws WorkerException.Unauthorized when the credentials are refused (401).
   * @throws WorkerException.Http for any other refusal, with the worker's own text.
   */
  suspend fun login(username: String, password: String): Session

  /** `GET /api/me` -> the signed-in account, the owner flag, and the one peer it talks to. */
  suspend fun me(): Account

  /**
   * `GET /api/keys` -> `{pub, id, username, verified, bundle, cap}`: the other phone's public keys.
   *
   * `pub` is what the conversation key is derived against (ECDH P-256 with this phone's identity
   * key, then HKDF with info `ph-conv-media-v1`), so it is the one field the media path needs. Null
   * when nobody is paired yet or the other phone has not published a key.
   */
  suspend fun peerPublic(): String?

  /**
   * `POST /api/keys {pub}`: this phone's identity public key, base64 raw. The worker stores it as
   * `idk/<user>` and hands it back to the other phone from [peerPublic]; nothing else about the
   * identity leaves the device. Until this has run for a phone, the other side has no key to derive
   * the conversation key with, and every sealed body or file fails with "the key is not ready".
   */
  suspend fun publishKey(pub: String)

  /**
   * `POST /api/pair/put {id, blob}`: leave one half of the hand-over in the box, and learn when the
   * box dies.
   *
   * The ten minutes belong to the FIRST put: a second put on the same id replaces the bytes and does
   * not move the clock, which is why the answer carries the deadline instead of the phone counting
   * from its own put. [PairBox.ttlSeconds] is what a screen counts down; [PairBox.expiresAt] is the
   * worker's own stamp for the same moment.
   */
  suspend fun pairPut(id: String, blobB64: String): PairBox

  /**
   * `POST /api/pair/take {id}`: read one box once.
   *
   * Three answers. [PairTake.Blob] is the half that was left; [PairTake.Empty] is `404 gone`, which
   * the worker uses for every state that is not a live blob - not put yet, already taken, spent,
   * expired - so a caller cannot tell "wait" from "dead" and has to use its own clock for that;
   * [PairTake.Throttled] is `429`, the per-address counter, which is answered by backing off and not
   * by asking again immediately.
   *
   * A take on a LIVE blob consumes it, which is why the two directions of a hand-over use two ids:
   * a phone that polls the same id the other phone reads steals the blob it is waiting for.
   */
  suspend fun pairTake(id: String): PairTake

  /**
   * `GET /api/key/escrow` -> the wrapped key this account left for its other phones, or null.
   *
   * The blob is an account's identity pair encrypted with a key derived from that account's
   * password; the worker stores it and cannot open it without the password. [peer] asks for the
   * other account's blob: a phone that holds the other person's password takes their key and uses
   * it, while its own account keeps its own password. See `chat/KeyEscrow`.
   */
  suspend fun escrowGet(peer: Boolean = false): String?

  /** `POST /api/key/escrow {blob}`: leaves this phone's wrapped key for the next one. */
  suspend fun escrowPut(blob: String)

  /**
   * `POST /api/diag/client {rid, outcome, ...}`: one row in the worker's `diag_upload` table, the
   * same table `/api/diag/upload` reads back with the read key.
   *
   * It exists because a failure that stops a send never reaches the upload path, so it never leaves
   * a row: "the other phone has no key" is exactly that kind of failure, and the only trace of it
   * was a sentence on the screen. This puts the state in the table instead, so the answer is read
   * from the server rather than from a screenshot. Best effort by contract: a phone that cannot
   * report a diagnostic is still a phone that works, and an implementation with nothing to report
   * may do nothing.
   */
  suspend fun diagClient(rid: String, outcome: String, fields: JSONObject = JSONObject())

  /**
   * `POST /api/account/phone`: the number the chat account is created on, set once for the account
   * this session belongs to. Returns the number the worker stored.
   */
  suspend fun setPhone(e164: String): String

  /** `POST /api/logout`: kills this token on the worker, then drops it locally. */
  suspend fun logout()

  /**
   * `POST /api/send` -> `{message, push}` or `{message, duplicate: true}`.
   *
   * The `clientId` in the request is what makes a retry safe: the worker answers a repeated send
   * with the message it already stored instead of a second copy (`src/api.js` line 1369), which is
   * why the single network retry below can apply to this call at all.
   */
  suspend fun send(request: SendRequest): SendResult

  /**
   * `GET /api/thread?since&t&limit[&tail]` -> the messages newer than `since`, the rows that changed
   * since `changesSince` (edits, reactions, delivery marks, attachment keys), and the ids that were
   * deleted.
   *
   * Pass the returned [ThreadPage.serverTime] back as `changesSince` on the next call; passing 0
   * makes the worker hand back every deletion it still knows about, which is what a cold start
   * wants.
   */
  suspend fun thread(since: Long = 0L, changesSince: Long = 0L, limit: Int = 200, tail: Boolean = false): ThreadPage

  /**
   * `GET /api/wait?since&t&timeout` - the same answer as [thread], but the worker holds the request
   * until something happens or the timeout runs out. `timeoutSeconds` is clamped by the worker to
   * 3..25.
   */
  suspend fun wait(since: Long, changesSince: Long, timeoutSeconds: Int = 20): ThreadPage

  /**
   * The messages after [id], oldest first: `/api/thread?since=<id>`, one page.
   *
   * This is the same call [thread] makes, with the answer narrowed to what the store wants. It
   * carries the exact signature the storage slice's `WorkerChatSource` declares, so the class that
   * implements this interface can satisfy that one by adding it to the supertype list.
   */
  suspend fun fetchSince(id: Long): List<WorkerMessage>

  /**
   * `GET /api/thread?since=0&t=<changesSince>&limit=1` -> the same answer as [thread], with the
   * message list narrowed to one row and `updates` left whole.
   *
   * This is where the second and third tick come from: the other phone's delivery and read marks are
   * written by the worker onto rows this account already has, so they are never in a `since=` page -
   * only in `updates`, keyed by `upd_at` against the `t` cursor. Pass [ThreadPage.serverTime] back as
   * `changesSince` next time; 0 asks for everything the worker still holds.
   */
  suspend fun updatesSince(changesSince: Long): ThreadPage

  /**
   * The ids the worker holds deleted for this account: `/api/removed` (`src/api.js` line 1143).
   * Matches the storage slice's `WorkerRemovals`.
   */
  suspend fun removedSince(): List<Long>

  /**
   * `POST /api/msg/delete {id, scope:'me'}`: hides one row for THIS account only.
   *
   * "delete for everyone" has its own route and sets `deleted_at`; this is the other choice in the
   * dialog, and until now it never reached the worker at all: the row was deleted here, the worker
   * kept it, and the next sync wrote it back. The worker records it in `msg_hidden`, filters it out
   * of every thread read for this account, and hands the id back in `/api/removed`.
   */
  suspend fun hideMessage(id: Long): Boolean

  /**
   * `POST /api/read {id}`: marks everything up to `upToId` as read for this account. The peer reads
   * those marks out of its own `updates`, which is where the second tick comes from.
   *
   * Returns true only when the worker actually wrote the marks. A frozen account answers
   * `{ok:true, frozen:true}` and writes nothing, and that answer must not be read as done: the caller
   * keeps its high-water mark where it was and sends the same id again once the account is unfrozen,
   * which is the only way the receipts he asked to be deferred survive the freeze at all.
   */
  suspend fun markRead(upToId: Long): Boolean

  /**
   * `POST /api/delete {id}`: the sender takes a message back (`src/api.js` line 3019). The row stays
   * on the worker, marked `deleted_at` and `deleted_by`, and its media key is cleared with it; every
   * read path already filters on `deleted_at IS NULL`, so it disappears on both phones.
   *
   * Only the account that sent the message may do this: a recipient clearing his own screen is the
   * phone's business. True when the worker took it, false when it refused (a message that is not
   * mine, or one the worker no longer holds).
   */
  suspend fun deleteMessage(id: Long): Boolean

  /**
   * `POST /api/typing`: one small write per burst, into `users.typing_at` (`src/api.js` line 3034).
   * The other phone reads it from [presence]; nothing is pushed and nothing is stored but a time.
   */
  suspend fun typing()

  /**
   * `POST /api/presence {open}` -> says, in so many words, whether the conversation screen is open
   * on this phone.
   *
   * WHY IT EXISTS (30/12): "online" was `app_seen` within 70 seconds, and `app_seen` is stamped by
   * the chat screen's own long poll. That is a window, not a state: he opens the chat to send a
   * message, closes it, and the other phone reads `online: true` for up to seventy seconds after he
   * has put the phone down. His report - "she shows online just because I sent a message" - is that
   * window. The worker learns an explicit open/closed state and answers `online` from it, so the
   * sentence under her name follows the screen instead of the clock.
   *
   * Best effort by contract: a worker that does not know the route yet must not break the chat, so
   * an implementation swallows its own failures.
   */
  suspend fun chatPresence(open: Boolean)

  /**
   * `GET /api/presence` -> the other phone's `{online, lastSeen, typingAt, ...}` (`peerPresence`,
   * `src/api.js` line 1380). Null when nobody is paired yet.
   */
  suspend fun presence(): PeerPresence?

  /**
   * `POST /api/msg/react {id, emoji}` -> `{ok, id, reactions, reactedAt}`. An empty `emoji` removes
   * this account's reaction. The returned list is the whole tally for that message.
   */
  suspend fun react(messageId: Long, emoji: String): ReactionResult

  /**
   * `POST /api/vote {id, opts}` -> `{ok, id, votes, myVotes}` (`src/api.js`, `/api/vote`).
   *
   * [options] is the complete set of options this account is voting for, not a toggle: the worker
   * deletes this account's picks and writes the list, which is what makes a repeated or reordered
   * vote harmless. It refuses anything that is not a poll message with 404, and drops indexes that
   * are outside the poll. A single-choice poll keeps only the first.
   */
  suspend fun vote(messageId: Long, options: List<Int>): PollTally

  /**
   * `POST /api/attach {id, mediaKey, mediaType, mediaSize}`: fills the stored key into the row that
   * was already inserted with `pending = true`. Only the sender of that row may call it.
   */
  suspend fun attach(messageId: Long, mediaKey: String, mediaType: String, mediaSize: Long): AttachResult

  /**
   * `GET /api/thread?since=<id-1>&limit=1`: the media key the worker holds on one of this account's
   * rows, or null when it holds none. The one question that separates "the attach was refused" from
   * "the attach landed and its answer was lost" - the two used to be the same boolean.
   */
  suspend fun rowMediaKey(messageId: Long): String?

  /**
   * `POST /api/upload` with the raw bytes as the body. One request, capped by the worker at 24 MB
   * (`MAX_MEDIA`); past that it answers 413. Use the [File] overload for anything a phone may fail
   * to push in one piece.
   */
  suspend fun upload(bytes: ByteArray, mimeType: String): UploadRef

  /**
   * The piece-at-a-time path: `up/init`, `up/state` to see what already landed, one `up/part` PUT
   * per 2 MB piece, then `up/done`. A dropped piece is retried on its own, and a resumed upload
   * skips the pieces the worker already holds. `onProgress` is called after each piece with the
   * bytes sent so far and the whole size.
   */
  /**
   * Uploads a file piece by piece. [resumeKey] is the message's own id: when it is given, a retry
   * asks the worker which pieces it already holds (`/api/up/state`) and sends only the rest.
   */
  suspend fun upload(
    file: File,
    mimeType: String,
    onProgress: ((sent: Long, total: Long) -> Unit)? = null,
    resumeKey: String? = null
  ): UploadRef

  /**
   * `GET /api/media/<key>` -> the stored bytes. `range` asks for a slice (the worker answers 206
   * with a `content-range`); the player uses it to seek inside a clip without pulling the whole
   * file again. A 24 MB cap applies to uploads, not downloads.
   */
  suspend fun download(mediaKey: String, range: MediaRange? = null): MediaBytes
}

/**
 * What `/api/pair/put` answered about the box it wrote.
 *
 * [expiresAt] is the worker's own timestamp for the moment the box dies and [ttlSeconds] is the same
 * moment counted from now. The screen counts [ttlSeconds] because it cannot go wrong: a timestamp in
 * the wrong unit reads as 1970 or as the year 56000, and a countdown built on it would be a lie the
 * person cannot check.
 */
data class PairBox(val expiresAt: Long, val ttlSeconds: Long)

/** What a take found: the half that was left, no live blob, or a refusal to answer yet. */
sealed class PairTake {
  class Blob(val blob: String) : PairTake()
  object Empty : PairTake()
  object Throttled : PairTake()
}
