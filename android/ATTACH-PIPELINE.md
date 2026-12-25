# Attachments: upload and download on the native path

Written on branch `feat/attach-pipeline`, based on `wire/stack` at `15e3bce`. Every endpoint,
parameter and limit below was read from `src/api.js` on that commit, not from memory.

## What was already there, and what this adds

Already in the tree: their attachment model (`android/attachments-port`), the app's own picker
(`MediaPickerActivity`), the editor and the video trim screens, and the bubble that draws a picture,
a clip or a file (`bubble-port`). The page's own send path (`src/app.js`, `sendMediaRowFirst`,
`sendVideoRowFirst`, `uploadBlob`) works and is the reference for the order below.

Missing on the native path, and added here in `android/java/com/devicehealth/app/attach/`:

| file | what it is |
| --- | --- |
| `AttachmentKind.kt` | image / video / voice / file, from mime or extension, with the ported `symbol_*` glyph |
| `AttachmentTransport.kt` | the seam the worker client sits behind: bytes up, bytes down |
| `WorkerAttachmentTransport.kt` | a working transport over the worker's own endpoints, replaced by `net/WorkerApi.kt` when it lands |
| `MessageSink.kt` | the seam the send path sits behind: the row, and the key that fills it in |
| `AttachmentCipher.kt` | seal before upload, open before display; `NoCipher` fails a send rather than leaking a file |
| `AttachmentUploader.kt` | the order, the percentage, the failure and the retry |
| `AttachmentDownloader.kt` | fetch once, open, write atomically, show from the local file, keep 200 MB |
| `AttachmentProgressView.kt` | the bar, the reason, retry and cancel on an outgoing bubble |
| `res/values/attach_strings.xml` | our own wording for those states |

## The order, read from `src/api.js`

- `POST /api/send` `{kind, body, mediaKey | pending, mediaType, mediaSize, durationMs, clientId, replyTo}`
  - `image` and `video` accept `pending: true` with no key, and refuse a message with neither.
  - `file` requires `mediaKey` at send time - it cannot be sent pending, so it takes the voice
    order (upload first, then the row carrying the key). `AttachmentKind.attachesAfterSend` is what
    says so, and it is the two kinds the worker accepts `pending` for, not "everything but voice".
  - `voice` has no media rule at all: the row is stored with whatever key it carries.
- `POST /api/attach` `{id, mediaKey, mediaType, mediaSize}` fills the key into an existing row, and
  **answers 400 unless the row is `image`, `video` or `file`**. That is why an audio clip is
  uploaded before its row is sent and a picture or a clip is sent first: the same order the page
  uses. A file is uploaded first too, for the reason above.
- `POST /api/upload` (one body) or `up/init` + `up/part` + `up/done` (pieces). `MAX_MEDIA` is 24 MB;
  the page switches to pieces above 8 MB because a 2.6 MB file took 1.07 s in one request and 3.4 s
  in two pieces.
- `GET /api/media/<key>?t=<token>` returns the stored bytes; it supports `Range`, so a download can
  resume. The upload can resume too: `GET /api/up/state?id=&n=` lists the pieces already stored.

## The two seams

- `AttachmentTransport` — `net/WorkerApi.kt` implements it. Nothing else in the package makes an
  HTTP call; `WorkerAttachmentTransport` is a default that speaks the same endpoints so the pipeline
  can be built before that file exists.
- `MessageSink` — the send path implements it (`sendPending`, `sendWithMedia`, `attach`).
- `AttachmentCipher` — whoever owns the keys implements it. The page's format is `'E'`, then `0x31`
  (passphrase key) or `0x32` (conversation key), then a 12-byte IV and AES-GCM ciphertext; a file
  that does not start with that header is passed through unopened.

## What is not here

- No keys: `NoCipher` is the default, so every send fails with `attach_no_key` until the key owner
  supplies an `AttachmentCipher`. That is deliberate; uploading plaintext is worse than failing.
- No bubble wiring: the conversation item that shows an attachment is theirs (`bubble-port`) and is
  not edited here. `AttachmentProgressView` is a plain view a host can drop into a bubble.
- Not compiled: there is no compiler on this box. The code uses only what `android/app/build.gradle`
  already declares (`org.json`, `java.net`, the platform), so it adds no dependency.

## The storage change of 22 December: ciphertext on B2, keys on the phone

The user's decision: media moves from R2 to Backblaze B2, and every file is sealed on the phone
before it leaves it. What that changes here, and what it requires of the worker:

**On the phone (in this package).**
- `AttachmentSeal` is what crosses the transport: the ciphertext plus the three things that open it,
  `algorithm` (`AES-256-GCM/ek` for the passphrase key, `AES-256-GCM/conv` for the conversation key),
  the 12-byte `nonce` (base64url) and `plainSize`. No key is ever part of it.
- The uploader seals first and uploads the sealed bytes only. `NoCipher` fails the send rather than
  sending a plaintext.
- The downloader asks for the file, gets ciphertext, opens it on the device and writes the plain
  copy to the phone. What is stored on B2 is never written to disk here.
- The metadata is sent with the upload (`alg`, `iv`, `plainSize` in the JSON of `up/init` and
  `up/done`, and in `x-media-alg` / `x-media-iv` / `x-media-plain-size` for a single body) and read
  back from the same headers on `/api/media/<key>`. If the headers are absent (a file stored before
  they existed) the envelope inside the file supplies them: `AttachmentSeal.fromEnvelope`.

**On the worker (not in this branch).** `src/api.js` still stores media in R2 (`env.MEDIA`) and
knows nothing about B2, so this branch does not change it: the file is shared and another agent owns
the worker. What it has to do to satisfy the contract above:
1. An S3 client against B2's S3 endpoint, one private bucket, credentials from the environment
   (`B2_KEY_ID`, `B2_APP_KEY`, `B2_BUCKET`, `B2_ENDPOINT`), never from the source.
2. `POST /api/upload` and `up/done` store the body bytes unchanged and persist `alg`, `iv`,
   `plainSize` beside the object (an object metadata header or a row keyed by the media key).
3. `GET /api/media/<key>` returns the stored bytes unchanged with `x-media-alg`, `x-media-iv` and
   `x-media-plain-size`, keeps `Range` support, and never decrypts anything.

## What a history snapshot carries for an attachment

The store work builds an encrypted snapshot so a new phone gets the chat back, and it wants one entry
per attachment: `(id, mime, size)` plus the key. The bytes stay on the worker; only the descriptor
travels.

There is **no per-attachment key** in this design, and this package does not hold one. `src/app.js`
(`encBytes`) seals every file with the same key, chosen once per phone: the passphrase key, or the
conversation key derived from the two identity keys (ECDH P-256, HKDF-SHA-256, info
`ph-conv-media-v1`). What differs per file is the 12-byte nonce. So the descriptor a snapshot needs
is exactly what `MediaMeta` holds:

| field | from |
| --- | --- |
| `key` | the media key the worker returned (`m/...`) |
| `mime` | the file's type |
| `size` | the plaintext size |
| `alg` | `AES-256-GCM/ek` or `AES-256-GCM/conv` |
| `iv` | the 12-byte nonce, base64url |
| `plainSize` | the plaintext size the cipher saw |

`AttachmentSealIndex` keeps that list on the phone (a small JSON file, atomic writes), filled by the
uploader after every upload and by the downloader after every download. `forSnapshot()` returns the
rows; `put(MediaMeta)` is what a restored phone writes before its first download; `get(key)` and
`all()` read it. The key material a restored phone needs is the same secret the rest of the restore
already needs (the passphrase key, or the identity private key and the peer's public key); it is not
carried per attachment and is not this package's to hold.

## Attachment rows: one per message, and who writes them

The store work asked two things, and both are now in the package.

`AttachmentSealIndex` is a small SQLite table (`attachments.db`, table `attachment`), not a JSON
list of everything: `id`, `message_id`, `media_key`, `mime`, `size`, `alg`, `iv`, `plain_size`,
`created_at`, one row per media key. It answers per message, which is what `HistoryMedia.forMessage`
needs:

- `forMessage(messageId)` - the attachments of one message, oldest first.
- `get(mediaKey)` / `has(mediaKey)` - the descriptor for one file.
- `all()` - every row, for a full export; not what a per-message lookup uses.
- `put(messageId, meta, mime, size)` - what a restored phone writes before its first download.

Nobody else in the tree wrote attachment rows, so the pipeline writes them:

- the uploader writes one after a picture, clip or file is attached to its row, and after an audio
  clip's row is sent (it has the message id at that point in both orders);
- the downloader writes one if the file was on the worker but not in the table.

`HistoryAttachment` in the restore package is `(id, mime, size, alg, iv, plainSize)`; no key travels
per file, for the reason above.
