# Chat status, read receipts, reactions and replies

The four things the bubble's footer and its pill row show, and the two calls that feed them. The
code is `android/java/com/devicehealth/app/chat/` (package `com.devicehealth.app.chat`), written
against two interfaces so it compiles and merges whatever order the transport and the store land in.

Everything below was read out of `src/api.js` on `wire/stack`. Where an endpoint does not do what it
was expected to do, that is written down here rather than worked around in code.

## The endpoints, as they actually are

| Call | Method | Body | Answer |
| --- | --- | --- | --- |
| `/api/read` | POST | `{id}` | `{ok:true}`. Marks every message of theirs with `id <= X`, `to_user = me`, `read_at` empty. One statement, no list. |
| `/api/msg/react` | POST | `{id, emoji}` | `{ok, id, reactions, reactedAt}`. Empty `emoji` removes mine. One reaction per person per message. |
| `/api/thread` | GET | `?since=&t=&limit=` | `{messages, updates, removed, t, peer, purge}` |
| `/api/wait` | GET | `?since=&t=&timeout=` | long poll; same `updates`/`removed` shape |

Three things in that table decide the design:

1. **`/api/read` takes one id, not a list.** The id to send is the newest message of theirs in the
   store; the server does the "and everything before it".
2. **The other phone's status changes arrive in `updates`.** `updatesSince` returns every message
   whose `upd_at` moved past the cursor, with its reactions attached. `deliveredAt` is written by the
   server when the other phone fetches the thread (`markDelivered`), and `readAt` when it calls
   `/api/read` - so both reach this phone as ordinary updates, with nothing to ask for.
3. **`/api/rec` is not this.** It is the recovery-code box: `GET` returns `{box, at}` and `POST`
   stores one sealed blob. It has never carried messages. The receive path is `/api/thread` (and
   `/api/wait` for the long poll).

## The status rule

`ChatStatusRules.of(mine, deliveredAt, readAt, pending, failed)`, the same order the web page has
shipped since 21 December (`src/app.js`, the tick block):

| | condition | status | drawable | who says so |
| --- | --- | --- | --- | --- |
| 1 | `!mine` | none | - | - |
| 2 | `failed` | `FAILED` | `!` + retry | this phone (the send failed) |
| 3 | `pending` | `SENDING` | `symbol_messagestatus_sending_24`, turning | this phone (row not acknowledged yet) |
| 4 | `readAt > 0` | `READ` | `symbol_messagestatus_read_24` | the other phone via `/api/read` |
| 5 | `deliveredAt > 0` | `DELIVERED` | `symbol_messagestatus_delivered_24` | the server, when the other phone fetched |
| 6 | otherwise | `SENT` | `symbol_messagestatus_sent_24` | the server has the row |

`pending` and `failed` are this phone's own two states. The worker reports neither, and a row the
server has finished with must not wear the ring because this phone has not caught up yet - that
combination ("Sending…" next to a sent tick) is the one thing the web page had to fix by hand.

## What the local row has to carry

The ported footer does not read our model; it reads `MessageRecord`:

- `ConversationItemFooter.presentDeliveryStatus()` -> `isPending()` / `hasReadReceipt()` /
  `isDelivered()` / else
- those three come from `MessageTable.HAS_READ_RECEIPT`, `MessageTable.HAS_DELIVERY_RECEIPT` and
  the `st` column (`MMS_STATUS`), read back in `store-port/.../database/MessageTable.kt`

`ChatStatus.localColumns()` is the mapping, in one place:

| status | `st` | `has_delivery_receipt` | `has_read_receipt` |
| --- | --- | --- | --- |
| `SENDING` | `STATUS_PENDING` (32) | 0 | 0 |
| `SENT` | `STATUS_COMPLETE` (0) | 0 | 0 |
| `DELIVERED` | `STATUS_COMPLETE` (0) | 1 | 0 |
| `READ` | `STATUS_COMPLETE` (0) | 1 | 1 |
| `FAILED` | `STATUS_FAILED` (64) | 0 | 0 |

The numbers are written as decimals in that file on purpose: the chat module must not depend on the
store layer to compile.

## The two interfaces

`ChatSeam.kt`:

```kotlin
interface ChatTransport {
  suspend fun markRead(id: Long): Boolean                        // POST /api/read
  suspend fun react(messageId: Long, emoji: String?): List<ChatReaction>?   // POST /api/msg/react
}

interface ChatStore {
  fun newestIncomingId(): Long
  fun setStatus(messageId: Long, status: ChatStatus)
  fun setReactions(messageId: Long, reactions: List<ChatReaction>)
}
```

- `ChatTransport` is `net/WorkerApi.kt`'s to implement. Its job is the HTTP and the session; it
  returns the settled reaction list (the server's `reactions` array, mapped) or null on failure.
- `ChatStore` is the message store's to implement. It writes the three columns above and the
  reaction rows (`store-port/.../database/ReactionTable.kt`, `ReactionRecord(emoji, author,
  dateSent, dateReceived)`), and it must call `notifyConversationListeners(threadId)` so the open
  screen repaints.

## Where the calls belong

- `ReadReceipts.seen()` - the conversation's `onResume`, and again when the newest incoming bubble
  actually comes into view (not when the list is merely built). It keeps a high-water mark, so
  calling it often costs nothing; a failed call leaves the mark alone and the next call retries.
- `StatusSync.apply(rows)` - every poll, with `updates` from `/api/thread` or `/api/wait`, and once
  with `messages` after the first fetch.
- `Reactions.toggle(id, emoji, current)` - the reaction picker's tap. The bubble changes before the
  call and goes back to exactly what it was if the call fails.
- `ReplyPreviews.of(context, replyTo, reply)` - where the store builds the row's `Quote`
  (`Quote(id, author, text, QuoteMissingState.None` or `.Original, SlideDeck(), emptyList(),
  QuoteModel.Type.NORMAL)`). `QuoteView` then draws it, and its tap already scrolls to the original.

## What is not here

- **No call sites yet.** There is no chat data layer to call these from: `net/WorkerApi.kt`, the
  message store and the send path are separate slices. Nothing in this branch wires into
  `ConversationHostActivity` or `ConversationFragment`, because a call there would need an instance
  of a class that does not exist yet.
- **No compile run.** This box cannot build the app (2 GB, one core; see `MERGE-NOTES.md`), and the
  codespace is the only compiler. These files have not been through it.
- **Reactions are written to the local store by the store's side**, not by this module: `setReactions`
  is a request, and the `ReactionRecord` write is the store's.
- **A reaction the other phone made on a message this phone has not fetched yet** arrives with that
  message, not before it: `updates` only carries rows that exist.
