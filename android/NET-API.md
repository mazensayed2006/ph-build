# The worker API, as the native side uses it

The one reference for `android/java/com/devicehealth/app/net/`. Every row below is read from
`src/api.js` in this repository (handler name and line number given), not from a guess, and the code
in `net/` is written against this table. When the worker changes, this file changes in the same
commit as the client.

- Client: `net/WorkerApi.kt` (interface), `net/HttpWorkerApi.kt` (OkHttp, the only implementation),
  `net/WorkerMessage.kt` (the message and its parts), `net/TokenStore.kt` (the session),
  `net/WorkerException.kt` (the four failures).
- Base: `https://phone-health-preview.studentmailmail28.workers.dev` (`MainActivity.BASE` line 76,
  `WatchService` line 100). `ph`/`base` in SharedPreferences, written by the page, wins over it.
- Auth: `Authorization: Bearer <token>`, a 64-hex session token good for 90 days
  (`makeSession`, line 83). Read from `ph`/`token`.
- Every JSON answer is `content-type: application/json; charset=utf-8` with `cache-control: no-store`
  (`JH`, line 4). Every refusal is `{"error": "..."}`, in Arabic, and that string is the exception's
  message here.
- All calls are `suspend` and run on `Dispatchers.IO`. One retry on `IOException` only.

## The endpoints in this layer

| # | Call | Method and path | Request | 200 answer | Errors |
|---|---|---|---|---|---|
| 1 | `ping` | `GET /api/ping` | none, **no auth** | `{ok, t, v, b}` | none it can raise itself |
| 2 | `login` | `POST /api/login` | `{username, password}` | `{token, user:{id, username, displayName}}` | `401 بيانات الدخول غير صحيحة` |
| 3 | `me` | `GET /api/me` | none | `{user:{id, username, displayName, isOwner}, hasPin, avatar, peer:{id, username, displayName, avatar}}` | `401 unauthorized` |
| 4 | `logout` | `POST /api/logout` | none | `{ok:true}` | `401` |
| 5 | `send` | `POST /api/send` | see below | `{message, push}` or `{message, duplicate:true}` | `400` (bad kind/body), `401`, `409 لا يوجد جهاز آخر مرتبط` |
| 6 | `thread` | `GET /api/thread?since&t&limit[&tail=1]` | query only | `{messages, updates, removed, t, peer, purge}` | `401` |
| 7 | `wait` | `GET /api/wait?since&t&timeout` | query only | same as `thread` plus `waited`, `timeout` | `401` |
| 8 | `fetchSince` | `GET /api/thread?since=<id>&limit=400` | query only | the `messages` array of #6 | `401` |
| 9 | `removedSince` | `GET /api/removed` | none | `{ids:[...], t}` | `401` |
| 10 | `markRead` | `POST /api/read` | `{id}` | `{ok:true}` | `401` |
| 11 | `react` | `POST /api/msg/react` | `{id, emoji}` | `{ok, id, reactions:[{e, n, mine, users:[{id, name, avatar, me}]}], reactedAt}` | `404 not found`, `401` |
| 12 | `attach` | `POST /api/attach` | `{id, mediaKey, mediaType, mediaSize}` | `{ok, id, mediaKey}` | `400 bad attach`, `403` (not the sender), `400 not media` |
| 13 | `upload` (bytes) | `POST /api/upload` | the file as the body, `content-type` set | `{key, type, size}` | `400 ملف فارغ`, `413 الملف أكبر من 24 ميجا`, `500 store failed` |
| 14 | `upload` (file) | `POST /api/up/init` → `GET /api/up/state` → `PUT /api/up/part` → `POST /api/up/done` | `{size, type}` / `?id&n` / raw piece / `{id, parts, type}` | `{id, chunk, size, type}` / `{id, have:[...]}` / `{ok, n, got}` / `{key, type, size}` | `400`/`413` on size, `409 missing part N` |
| 15 | `download` | `GET /api/media/<key>` | `Range: bytes=a-b` optional | the bytes; `206` + `content-range` for a slice | `401 Unauthorized` (plain text), `400 Bad key`, `404 Not found` |

Line numbers: `ping` 774, `login` 814, `me` 840, `logout` 851, `thread` 1026, `wait` 1073, `removed`
1143, `read` 1150, `send` 1324, `attach` 1412, `msg/react` 1465, `upload` 1632, `up/init` 1573,
`up/part` 1583, `up/state` 1595, `up/done` 1607, `media` 1681. `/api/rec` (1206) is **not** the
message sync: it is the sealed recovery-code box (`rec/for/<id>`, `rec/at/<id>`).

### `POST /api/send`

```json
{"kind":"text","body":"...","clientId":"<uuid>","replyTo":12,"fwd":true,
 "mediaKey":"m/abc-1f2e.jpg","mediaType":"image/jpeg","mediaSize":81234,"durationMs":4200,
 "muted":true,"pending":true,"trimStart":0,"trimEnd":9000}
```

- `kind` is one of `text`, `voice`, `image`, `video`, `file`, `poll`, `contact`, `location`
  (line 1330); anything else is `400 نوع غير مدعوم`.
- `body` caps: text 12000, image/video caption 4000, file 200 (lines 1337, 1345, 1356).
- `clientId` is the dedupe key: the same id twice is one message and the second answer carries
  `duplicate: true` (line 1369). `SendRequest` fills it with a UUID, which is what makes the retry
  in this layer safe for a send.
- `image`/`video` accept `pending: true` and **no** `mediaKey`: the row lands first and
  `/api/attach` fills the file in after the upload (lines 1339-1341). `file` needs a `mediaKey`
  up front (line 1355).
- `poll` body is `{"q": "...", "o": ["...","..."], "multi": false}` (2 to 12 options, line 1360).
  `contact` is `{"n": name, "p": phone}`. `location` is `{"lat": n, "lng": n, "acc": n}`.
- `video` trim bounds are dropped unless `trimEnd - trimStart >= 400` ms (line 1349).

### `GET /api/thread` and `GET /api/wait`

- `since` is the highest message id the phone holds; `limit` defaults to 200 and caps at 400
  (line 1029); `tail=1` reads the newest messages instead of the oldest.
- `t` is the change cursor, in milliseconds. Send back the `t` of the last answer: `updates` carries
  the rows that changed since then (edits, reactions, delivery and read marks, the key that arrives
  after an upload) and `removed` the ids deleted since then. `t = 0` on a cold start returns every
  deletion the worker still knows about.
- `wait` clamps `timeout` to 3..25 seconds (line 1077) and answers `timeout: true` when nothing
  happened. It is the long poll; `thread` is the one-shot read.
- Both mark what they return as delivered (`markDelivered`, line 610), which is where the first tick
  on the other phone comes from.

### The message

`mapMsgRow` (line 214) is the only source. `net/WorkerMessage.kt` carries the same fields, plus the
four the same answer adds: `reactedAt`, `reactions`, `reply`, `poll`.

| field | meaning |
|---|---|
| `id` | the worker's global message id: dedupe key, sync cursor |
| `mine` | this account wrote it |
| `kind` | the wire string; `MessageKind` is the typed read |
| `body` | text, or the JSON of a poll/contact/location; null for a file with no caption |
| `createdAt` | milliseconds |
| `editedAt`, `deletedAt` | milliseconds or null |
| `deliveredAt`, `readAt` | the peer's marks on a message this account sent (the two ticks) |
| `replyTo`, `reply` | the id answered, and that message as `{id, kind, body, mine, deleted}` |
| `mediaKey`, `mediaType`, `mediaSize`, `durationMs` | the attachment |
| `fwd`, `trimStart`, `trimEnd`, `muted` | forwarded flag, video trim, muted send |
| `reactions` | `[{e, n, mine, users:[{id, name, avatar, me}]}]` |
| `poll` | `{votes:[...], myVotes:[...], myVote}`; the question and options are in `body` |

### Limits the client has to respect

| Limit | Value | Where |
|---|---|---|
| media per file | 24 MB (`MAX_MEDIA`) | line 25 |
| upload piece | 2 MB (`CHUNK`) | line 24 |
| thread page | 400 messages, 200 default | line 1029 |
| long-poll timeout | 3..25 s | line 1077 |
| session | 90 days | line 85 |
| accounts per worker | 2 (`/api/register` refuses the third) | line 800 |

## Sealing: not this layer's job

`src/app.js` seals every text body before it sends it (`ratchetSeal`, line 5115; the older
passphrase path is `ekEnc`, line 5060) and refuses to send plaintext when it cannot seal
(line 5423). So on the wire, `body` for a text message is `E2:...` or `E1:...`, and
`WorkerMessage.isSealed` answers which. This layer encrypts and decrypts nothing. A caller that holds
plain words and has no sealing path must not call `send`: the worker would store the words in the
clear, in its own database and in the other phone's.

## Wiring

Nothing to add. `../java` is already in `java.srcDirs` and `kotlin.srcDirs`
(`app/build.gradle` lines 58-59), so a new package under `android/java/com/devicehealth/app/net/`
compiles with no build change, no manifest entry and no resource. No colours, no drawables, no
layout: this layer has no UI, so `@color/signal_color*`, `@drawable/symbol_*` and the device font do
not come into it.

```kotlin
val api = HttpWorkerApi.forApp(context)          // token from ph/token, base from ph/base
val session = api.login("mazen", "…")            // token stored before this returns
val page = api.wait(since = lastId, changesSince = lastT, timeoutSeconds = 20)
```

`HttpWorkerApi` also carries `fetchSince(id)` and `removedSince()` with the exact signatures the
storage slice's `WorkerChatSource` / `WorkerRemovals` declare
(`android/glue/.../bridge/chatstore/WorkerMessage.kt`, `feat/chat-message-store`). When that branch
merges, `class HttpWorkerApi(...) : WorkerApi, WorkerChatSource, WorkerRemovals` is the only line
that has to change, and the two `WorkerMessage` types collapse into one.

## Not in this layer yet

Listed so the next caller adds them the same way instead of inventing a second client. All are in
`src/api.js` with the shapes shown:

- `POST /api/typing` (1313), `GET /api/presence` (1319): the "typing…" line.
- `POST /api/vote` (1443): poll votes, `{id, opt}` or `{id, opts:[...]}`.
- `POST /api/msg/edit` (1483), `POST /api/msg/delete` (1500): edit and delete (`scope: me|all`).
- `POST /api/msg/media` (1523), `POST /api/media-put` (1555): re-point or rewrite a stored file.
- `GET /api/profile` (1051): every picture, file and link in the thread.
- `GET /api/ek` (1131), `GET|POST /api/reset` (1173), `GET|POST /api/rec` (1206): the key salt, the
  re-send list, the recovery-code box.
- `POST /api/backup` (1226), `POST /api/push/subscribe` (1727), `GET /api/push/key` (779).
- `POST /api/account/avatar` (832), `POST /api/account/display` (856),
  `POST /api/account/username` (870), `POST /api/password` (981), `GET|POST /api/manage/peer` (886),
  the `pin/*` calls (929-981): account and pairing, already partly done natively in
  `NativeAccount.java`, `NativeProfile.java`, `NativePeerProfile.java`.
