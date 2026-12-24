# The send path: compose bar -> worker -> thread

Written against `wire/stack` at `11b1642`. The contract below is read from `src/api.js`, not remembered.

## What the worker accepts

`POST /api/send`, authenticated, JSON body:

| field | meaning |
| --- | --- |
| `kind` | `text`, `voice`, `image`, `video`, `file`, `poll`, `contact`, `location`. Anything else is 400. |
| `body` | the text, cut at 12000 characters; an empty text body is 400. |
| `clientId` | up to 80 characters. A second send with a `client_id` the sender already used comes back as `{message, duplicate: true}` — the same row, not a new one. |
| `replyTo` | server id of the quoted message (`reply_to` on the row), or absent. |
| `mediaKey`, `mediaType`, `mediaSize`, `durationMs`, `trimStart`, `trimEnd`, `fwd`, `muted` | the rest of the row, only for the kinds that carry them. |

Answers: `200 {message: {id, mine, kind, body, mediaKey, mediaType, mediaSize, durationMs, createdAt, replyTo, fwd}, push}`.
`401 unauthorized`, `409` when there is no peer yet, `400` on a bad body.

A reaction is a different endpoint, same auth: `POST /api/msg/react` with `{id, emoji}`; an empty
`emoji` removes the reaction.

Reading the thread back is `GET /api/thread?since=<id>&limit=<n>` (also returns `updates`, `removed`
and `t`). `/api/rec` is not the sync call.

## What was added on this branch

| file | what it is |
| --- | --- |
| `android/java/com/devicehealth/app/net/SendTransport.kt` | `MessageId`, and the two-method seam `WorkerApi` implements: `send(text, replyTo, clientId): Result<MessageId>` and `react(serverId, emoji): Result<Unit>`. |
| `android/java/com/devicehealth/app/chat/OutgoingMessage.kt` | `SendStatus` (SENDING = «في الطريق», SENT = «اتبعت», FAILED = «فشل»), the store interface the send path writes through, and `PendingMessage` for the retry list. |
| `android/java/com/devicehealth/app/chat/MessageSender.kt` | The flow: row first, then the worker, then the status. `send`, `sendReply`, `retry`, `react`, and `guidFor` / `workerIdOf` for the `ph:<id>` guid. |

Nothing here talks HTTP. `WorkerApi` is expected to implement `SendTransport`; the send path is
written against the interface and does not need it to exist to be read.

## The contract with the message store

A row this app sent carries `server_guid = "ph:<id>"` with the id the worker returned
(`MessageSender.guidFor`). Without it the echo in `/api/thread` comes back as a second, incoming row.
`markSent` takes the id, the guid and the status together so a reader never sees one without the others.

## What is not done yet

- **The store.** `OutgoingMessageStore` has no implementation on this branch: `SignalStoreChatStore`
  lives on `feat/chat-message-store`. Its five calls (`insertOutgoing`, `markSent`, `markFailed`,
  `markSending`, `serverIdOf`) are the whole surface.
- **The two call sites.** `InputPanel`'s send button reaches `ConversationFragment`'s send, which
  builds an `OutgoingMessage` and calls `MessageSender.send(...)` in `sms/MessageSender.java` — that is
  Signal's sender, which queues jobs for Signal's servers. The swap is one call at that seam, and it
  needs the store above to land first, otherwise the bubble has nowhere to be written before the
  network call. Same for `ResendClickListener` (retry) and the reaction long-press menu (`react`).
- **Nothing was compiled.** There is no Android toolchain on this box; the files are written against
  the worker contract and the interfaces above, and want a `./gradlew :app:compileDebugKotlin` before
  they are trusted.
