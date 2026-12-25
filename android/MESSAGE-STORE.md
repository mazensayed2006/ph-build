# The message store: the Worker's conversation, in the phone's tables

The native chat reads their conversation layer, which reads `SignalDatabase`. The Worker is the only
place messages actually come from. This is the layer between the two: it writes what the Worker sends
into the tables the conversation reads, and it answers "what does this phone already hold".

Four files, all ours, in `android/glue/org/thoughtcrime/securesms/bridge/chatstore/`:

| file | what it is |
| --- | --- |
| `WorkerMessage.kt` | one message as the Worker sends it, and `WorkerChatSource` - the one method the transport must provide |
| `ChatStore.kt` | the storage contract (`messages`, `write`, `lastWorkerId`, `delete`) and `WriteResult` |
| `SignalStoreChatStore.kt` | the binding to their `message` and `thread` tables |
| `MessageSync.kt` | one pass: cursor, page, write each message once, sweep deletions |
| `HistorySink.kt` | told about every row the store writes; `HistorySink.None` when there is no recovery |
| `RecoveryHistoryWiring.kt` | the history snapshot: seeds it, appends to it, flushes it (`HistorySync` from `glue/.../recovery`) |
| `HistoryMedia.kt` | a message's attachments for the snapshot: one `HistoryAttachment` descriptor per file, empty until the attachments slice implements it |
| `SealIndexHistoryMedia.kt` | the binding to `AttachmentSealIndex.forMessage(messageId)` (`feat/attach-pipeline`) |
| `HistoryFlushJob.kt` | the 60-second timer that calls `maybeFlush` from the job manager |

Nothing else in the tree is touched. No `srcDirs` change: `../glue` is already in both source sets.

## The seam with the transport

`net/WorkerApi.kt` (a separate slice) implements this and nothing else:

```kotlin
interface WorkerChatSource {
  suspend fun fetchSince(id: Long): List<WorkerMessage>
}
```

`fetchSince` returns the messages with an id greater than `id`, oldest first. The Worker's endpoint
for that is `/api/thread?since=<id>&limit=<n>` (`src/api.js`), whose response is `messages` ordered by
id, plus `updates`, `removed`, `t` and `peer`.

**`/api/rec` is not this call.** It is the recovery-code box (`rec/for/<id>`, `rec/at/<id>`): a POST
and a GET of one sealed string. Nothing about messages. The sync call is `/api/thread`.

The same response carries the deletions, so a client that wants removals applied also implements
`WorkerRemovals` (`removedSince(): List<Long>`); `MessageSync` uses it when it is there and does not
ask when it is not.

## What a write does

`SignalStoreChatStore.write(threadId, message)` writes one row into their `message` table and then
keeps the thread's row current the way their own insert path does:

| Worker | `message` column |
| --- | --- |
| `id` | `server_guid` = `ph:<id>` |
| `createdAt` | `date_sent`, `date_received`, `date_server` |
| `mine` | `type` = `BASE_SENT_TYPE` (23) or `BASE_INBOX_TYPE` (20); `from_recipient_id` / `to_recipient_id` |
| `body` | `body` |
| `replyTo` | `quote_id` (the quoted row's `date_sent`), `quote_author`, `quote_body`, `quote_type` = 0 (normal) |
| `readAt` | `has_read_receipt`, `read`, `receipt_timestamp` |
| `deliveredAt` | `has_delivery_receipt` |
| `deletedAt` non-null | not written at all |

Then, in the same transaction: `threads.markAsActiveEarly`, `threads.updateForMessageInsert` (their
own snippet/date/count rebuild), and `threads.incrementUnread` for an unread incoming message. After
it commits, `AppDependencies.databaseObserver.notifyConversationListeners(threadId)`, so an open
conversation re-reads.

**Dedupe is the Worker's id.** It is looked up before the insert, and their unique index on
`(date_sent, from_recipient_id, thread_id)` backs it up: the second copy fails the insert and comes
back as `Duplicate` rather than appearing twice.

**Outgoing messages are written too.** `/api/thread` returns both directions, and a message that only
exists on the server is missing from the conversation. The send path must therefore write its own row
with the same `server_guid` (`ph:<id>`) so the echo is recognised as a duplicate instead of being
written a second time. `SignalStoreChatStore` exposes that convention through `guidFor`/`workerIdOf`
in its companion.

## What a read does

`messages(threadId)` is one projection over their table, oldest first, filtered the way
`MessageTable.getConversation` filters (no stories, no scheduled, current revisions only). It returns
`LocalMessage` rows, not `MessageRecord`s: this layer's reader is the sync and the bridge, and the
conversation screen reads through their own reader.

`lastWorkerId()` is the sync cursor: `MAX` of the ids behind `server_guid`, so it survives a restart
and is independent of the order rows were written in.

## What this layer does not do

- **No attachment rows.** A media message's row is written with its body and no attachment; the
  attachments slice inserts the attachment and links it to the row id `write` returns.
- **No sending.** Nothing here talks to the Worker except through `WorkerChatSource`.
- **No presentation.** No ticks, no grouping, no notification: the row and the thread's counters, and
  their own code decides what it looks like.
- **No notification state.** `notified` is left at its default; whoever owns notifications sets it.

## Wiring it

```kotlin
val store = SignalStoreChatStore(selfRecipientId, RecoveryHistoryWiring)   // the account's own recipient row
val sync = MessageSync(workerApi, store)                                  // workerApi : WorkerChatSource
withContext(Dispatchers.IO) { sync.sync(threadId) }                        // open, and on each long-poll wake
```

Both touch SQLite and the network, so neither belongs on the main thread. `sync` runs one pass at a
time and returns a `SyncReport` with the counts; errors from the Worker propagate to the caller.

When the recovery flow has an account's material and a server, it wires the snapshot in one call:

```kotlin
RecoveryHistoryWiring.install(server, material, store, store::peerE164, media)
```

`store::peerE164` is the thread's peer as the snapshot keys it; `media` is the attachments slice's
`HistoryMedia` (see below).

## The history snapshot

`RECOVERY-DESIGN.md` §6.5 leaves two things to the app: `HistorySync.append` where a message is
stored, and `maybeFlush` on a timer. This slice does both, and changes nothing in the recovery
package.

- **`append`** is called from `SignalStoreChatStore.write`, right after the row commits - not inside
the transaction, because sealing a body under the conversation key should not hold the write lock.
A failure there is logged, never thrown back into the write: the row is already stored, and the next
process's seed covers the message again.
- **`maybeFlush`** is `HistoryFlushJob`, registered in `JobManagerFactories` under `HistoryFlushJob`,
with a network constraint, a 60-second initial delay and a self re-arm while recovery is wired. It is
enqueued by `RecoveryHistoryWiring.install`, and ends itself (rather than waking every minute) while
recovery is not wired.
- **One writer per process.** `HistorySync` keeps the snapshot in memory between flushes, so
`RecoveryHistoryWiring` holds the only instance and serialises the store thread and the job thread
on one lock.
- **Seeded, not started empty.** The first write of a process replays the thread's existing messages
into the snapshot, oldest first. Without that, the first flush after every launch would upload a
snapshot holding only what arrived since launch, and the restore path takes the newest snapshot.

Nothing installs it until the app says so:

- **One call.** `RecoveryHistoryWiring.installFor(context, server, material)` builds the store, the
  peer lookup and the media binding, wires the snapshot, and returns the `ChatStore` to hand to
  `MessageSync`. `RecoveryInstaller` makes that call after enrolment and after a restore, once the
  account is in the store (it throws if the recipient row is missing).
- **Media is wired.** `SealIndexHistoryMedia` reads `AttachmentSealIndex.forMessage(messageId)`, whose
  rows carry exactly what `HistoryAttachment` holds: id, mime, ciphertext size, alg, iv, plainSize.
  There is no per-file key in this design; the nonce is what differs per file.
- **Ordering matters for media.** A record is sealed once and never revisited, so the attachment rows
  must exist when the message is recorded. Their own insert order is message row first, attachment
  second; a slice that keeps that order records the message without its picture, permanently.
- **Deletions travel with it.** `SignalStoreChatStore.delete` calls `HistorySink.forget`, which is
  `HistorySync.remove`: the record leaves the snapshot and its id is kept as a tombstone, so restoring
  an older snapshot cannot bring the message back.
