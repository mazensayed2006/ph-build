# BRIDGE-DESIGN.md

**What this is.** The design of the bridge between the ported Signal client and our own backend:
the API shape our Cloudflare Worker must speak, the Turso schema behind it, the smallest path that
proves one message end to end, and the four risks Mazen asked about (notifications, local data loss,
metadata, RAM/battery) with their cost and their recovery.

**What this is not.** It is not code, and it changes nothing on `wire/stack`. Written on branch
`bridge/design` off `wire/stack` at `bd7e35b`.

**Standing decisions it is built on** (his answers, Dec 21 11:28 PM, recorded in `MERGE-NOTES.md`
under "The bridge, settled"):

1. **No new crypto, and none of theirs rewritten.** The server stores and serves key material and
   ciphertext. It never holds a message key and never decrypts anything.
2. **History is expendable.** No migration of the 1,791 messages, no dual read. The native app starts
   with an empty local store and pulls from our server.
3. **The web app is untouched and is the disguise.** The native build is an addition.
4. **Size and upstream drift are not priorities.** This build must work, on this version, as long as
   it lasts.

Two build facts this design depends on:

* `applicationId` must differ from the live app's so the APK installs beside it. At `bd7e35b`
  `app/build.gradle:23` still reads `applicationId 'com.devicehealth.app'`; the build agent's pending
  change moves it to `com.devicehealth.wiring` with `namespace 'com.devicehealth.app'` unchanged. The
  Firebase app registration (§7.1) is keyed on the **applicationId**, so that rename has to land
  before any FCM work.
* Push does not exist in the port: `bubble-port/org/thoughtcrime/securesms/gcm/FcmUtil.java` and
  `FcmRefreshJob` are present, but there is no `google-services.json`, no Firebase Gradle plugin and
  no message receiver. Push is ours to build (§7.1).

---

## 1. What the ported client speaks today

### 1.1 The layer map, send path

```
compose send button
  └─ bubble-port/.../sms/MessageSender.java:85
      └─ jobs (jobs-port/.../jobs/*SendJob.kt)          e.g. IndividualSendJobV2.kt:424
          └─ org.signal.network.service.MessageService          (network-port/.../service/MessageService.kt)
              └─ IndividualMessageService                        (network-port/.../service/IndividualMessageService.kt)
                  ├─ SignalServiceCipher      encrypts        (signal-service-port/.../api/crypto/SignalServiceCipher.java)
                  ├─ SignalSessionBuilder     ratchet         (signal-service-port/.../api/crypto/SignalSessionBuilder.java)
                  ├─ MessageApiV2             transport       (network-port/.../api/MessageApiV2.kt)
                  └─ KeysApiV2                prekey fetch    (network-port/.../api/KeysApiV2.kt)
                      └─ SignalWebSocket / WebSocketConnection
                          └─ LibSignalChatConnection → libsignal-net (Rust, 0.109.2)
                              └─ wss Signal-Server
```

Encryption, session state and prekey handling are all above `MessageApiV2`. **The transport is the
only thing below it.** That is the whole reason the bridge is affordable.

A second, older path exists in the same tree and is still wired in DI: `SignalServiceMessageSender`
(`signal-service-port/.../api/SignalServiceMessageSender.java`), used by the call manager and the
group jobs, which talks to `MessageApi` and `KeysApi` (the Kotlin twins of `MessageApiV2`/`KeysApiV2`,
`signal-service-port/.../api/message/MessageApi.kt` and `.../api/keys/KeysApi.kt`).

### 1.2 Two kinds of server call, and why the difference decides the design

**(a) Request-shaped calls.** Kotlin builds a `WebSocketRequestMessage(verb, path, body, headers)` and
`SignalWebSocket.request()` returns a `WebsocketResponse(status, body)`. That is an ordinary HTTP
request carried over the socket. Examples, all read from the tree:

| Where | Request |
|---|---|
| `api/message/MessageApi.kt:64` | `PUT /v1/messages/{destination}?story=false` |
| `api/message/MessageApi.kt:95` | `POST /v1/messages/report/{serviceId}/{serverGuid}` |
| `api/keys/KeysApi.kt:89` | `PUT /v2/keys?identity={aci\|pni}` |
| `api/keys/KeysApi.kt:193` | `GET /v2/keys/{identifier}/{deviceSpecifier}` |
| `api/account/AccountApi.kt:51,83,94,155` | `GET /v1/accounts/whoami`, `PUT /v1/accounts/attributes`, `PUT /v1/devices/capabilities`, `GET /v1/accounts/me` |
| `internal/websocket/LibSignalChatConnection.kt:127` | `GET /v1/keepalive` |
| `api/websocket/SignalWebSocket.kt:388-393` | inbound: `PUT /api/v1/message`, `PUT /api/v1/queue/empty` |

**(b) libsignal-native calls.** The `*ApiV2` classes also call
`runWithChatConnection { AuthMessagesService(...) }` and friends. Those go into the libsignal 0.109.2
AAR (`build.gradle` pins `libsignal-client`/`libsignal-android` 0.109.2), and inside it:

* messages go over the chat websocket (`rust/net/chat/src/ws/messages.rs`: `/v1/messages/{}`,
  `/v1/messages/multi_recipient`; the socket itself at `rust/net/src/env.rs:978`
  `CHAT_WEBSOCKET_PATH = "/v1/websocket/"`);
* **keys, accounts, devices, profiles and remote config go over gRPC**
  (`rust/net/chat/src/grpc/keys.rs` imports `keys_client::KeysClient`; likewise `accounts.rs`,
  `devices.rs`, `profiles.rs`, `remote_configuration.rs`).

A Cloudflare Worker cannot serve (b): gRPC needs HTTP/2 with trailers end to end, which is not a
Worker capability, and the chat websocket would mean re-implementing Signal-Server's socket protocol
before the first message exists. So the bridge serves **(a)** and routes **(b)** onto it. That is the
design decision this document exists to record, and it is the one place where "our server speaks
their client's API shape" needs a qualifier: it speaks the shape of the *request-shaped* half, which
is the half that carries messages and keys.

### 1.3 Where the endpoint is configured

`glue/org/thoughtcrime/securesms/BuildConfig.kt` is ours (its own header says so) and every server
URL in it is an empty string: `SIGNAL_URL`, `SIGNAL_CDN_URL`, `SIGNAL_CDN2_URL`, `SIGNAL_CDN3_URL`,
`STORAGE_URL`, `SIGNAL_CDSI_URL`, `SIGNAL_SVR2_URL`. That is the single place our Worker's URL goes.

One trap: `bubble-port/.../push/SignalServiceNetworkAccess.kt` defaults to **censorship-circumvention
configs** for a list of country codes that includes `COUNTRY_CODE_EGYPT` (line ~240), and those
configs point at `https://www.google.com/service` with a `Host` header. On an Egyptian SIM the stock
app would route every service call at Google unless circumvention is switched off. The port must pin
`uncensoredConfiguration` (or make `CensorshipCircumventionEnabled.DISABLED` the default) before
anything else works.

Also empty: `UNIDENTIFIED_SENDER_TRUST_ROOTS` and `SIGNAL_AGENT`. With no trust roots, sealed sender
cannot validate, so the bridge **does not implement sealed sender**; see §3.7.

### 1.4 What the client will demand of a server on first launch

Grounded in `SignalServiceAccountManager.java` and the registration repository: a registration session
(3 calls), a registration, `whoami`, `PUT /v1/accounts/attributes`, `PUT /v1/devices/capabilities`,
prekey upload, then the queue. Profiles and storage are requested lazily and tolerate absence
(§3.7). Anything that returns 500 in that list shows up as a red banner or a retry loop, so each one
gets a defined answer in §3.

---

## 2. The seam, and the exact edits

### 2.1 One new class

`WebSocketConnection` (`signal-service-port/.../internal/websocket/WebSocketConnection.kt`) is a
10-method interface, and `LibSignalChatConnection` is its only production implementation. The bridge
adds a second implementation:

```kotlin
class WorkerChatConnection(baseUrl: String, credentials: CredentialsProvider) : WebSocketConnection
```

| Method | What it does against our Worker |
|---|---|
| `connect()` | no socket; emits `CONNECTED` and starts the queue poller |
| `sendRequestSuspend(req, timeout)` | `req` → `fetch(req.verb, req.path, req.body)` on the Worker with Basic auth → `WebsocketResponse(status, body)` |
| `sendRequest(req, timeoutSeconds)` | same, wrapped in a `Single` |
| `readRequest(timeoutMillis)` | long-poll `GET /v1/queue?timeout=…` → one `WebSocketRequestMessage(PUT /api/v1/message, body = Envelope)` |
| `readRequestIfAvailable()` | one non-blocking `GET /v1/queue?timeout=0` |
| `sendResponse(ack)` | `POST /v1/queue/ack` with the envelope id |
| `sendKeepAlive()` | `GET /v1/keepalive` (answered locally, no Worker call needed) |
| `runWithChatConnection` | throws `UnsupportedOperationException`; see §2.2 |
| `disconnect()`, `isDead()`, `shutdown()`, `awaitClosed()`, `name` | lifecycle bookkeeping |

Everything above this class, `SignalWebSocket`, `MessageApi`, `KeysApi`, `AccountApi`,
`PushServiceSocket`, `SignalServiceMessageSender` and `IndividualMessageService`, stays exactly as it is.

### 2.2 The four edits above it

`IndividualMessageService` takes `MessageApiV2` and `KeysApiV2`, and three of the methods it calls are
libsignal-native. Those three, and the four `KeysApiV2` setters, move onto the request-shaped path.
This is plumbing, not cryptography: each replacement builds the same JSON the Kotlin twin already
builds, and the crypto above it does not change.

| Class / method | Today | After |
|---|---|---|
| `MessageApiV2.sendUnsealedSenderMessage` (open) | `AuthMessagesService.sendMessage` (Rust) | `PUT /v1/messages/{serviceId}?story=false` + `OutgoingPushMessageList`, same as `MessageApi.kt:64` |
| `MessageApiV2.sendSyncMessage` (open) | `AuthMessagesService.sendSyncMessage` (Rust) | `PUT /v1/messages/{own aci}?story=false`, same shape |
| `MessageApiV2.sendSealedSenderMessage` (open) | `UnauthMessagesService.sendMessage` (Rust) | return `SealedSendFailure`: sealed sender is off (§3.7) |
| `MessageApiV2.sendMultiRecipientMessage` (open) | `UnauthMessagesService` (Rust) | return failure; groups are out of scope |
| `KeysApiV2.setOneTimeEcPreKeys` / `setOneTimeKemPreKeys` / `setSignedEcPreKey` / `setLastResortKemPreKey` | `AuthKeysService` (Rust → gRPC) | `PUT /v2/keys?identity={aci\|pni}` with `PreKeyState`, body code copied from `KeysApi.kt:50-92` |
| `KeysApiV2.getPreKey(s)` | already Kotlin (`GET /v2/keys/…`) | unchanged |
| `KeysApiV2.getPreKeyCounts`, `checkRepeatedUseKeysConsistency` | Rust → gRPC | return "unknown count" / skip; the client refills prekeys when an upload fails or a send returns `409`, and we always answer 200 to uploads |

`MessageApiV2` is `open class` with `open` methods, so the first four are a subclass. `KeysApiV2` is
final; the four setters get their bodies replaced in place (the Kotlin twin is the reference).

**Nothing else changes.** Not the stores, not `SignalServiceCipher`, not the jobs, not the UI.

---

## 3. The Worker API

Same origin as the web app (`https://phone-health-preview.studentmailmail28.workers.dev`). The web app
owns `/api/*`; the bridge owns `/v1/*` and `/v2/*`. No path collides, and no web route is touched.

**Auth.** HTTP Basic, exactly as `SignalRestClient.basicAuthHeader` builds it
(`network-port/.../rest/SignalRestClient.kt`): username `{aci}` or `{e164}`, and when the device is not
device 1, `{identifier}.{deviceId}`; password is the account password we issued at registration. A
missing or wrong password is `401` with an empty body.

**Content type.** `application/json` everywhere except the queue body and storage, which are protobuf.

### 3.1 Endpoint list (one screen)

| # | Verb | Path | Purpose | § |
|---|---|---|---|---|
| 1 | POST | `/v1/verification/session` | start a registration session | 3.2 |
| 2 | GET | `/v1/verification/session/{id}` | session status | 3.2 |
| 3 | POST | `/v1/verification/session/{id}/code` | "send" the code | 3.2 |
| 4 | PUT | `/v1/verification/session/{id}/code` | submit the code | 3.2 |
| 5 | POST | `/v1/registration` | create the account | 3.3 |
| 6 | GET | `/v1/accounts/whoami` | identity check at launch | 3.3 |
| 7 | PUT | `/v1/accounts/attributes` | device attributes | 3.3 |
| 8 | PUT | `/v1/devices/capabilities` | capabilities | 3.3 |
| 9 | PUT | `/v2/keys?identity={aci\|pni}` | upload prekeys | 3.4 |
| 10 | GET | `/v2/keys/{identifier}/{deviceSpecifier}` | fetch a prekey bundle | 3.4 |
| 11 | PUT | `/v1/messages/{destination}?story=false` | send | 3.5 |
| 12 | GET | `/v1/queue?timeout={s}` | receive (socket replacement) | 3.6 |
| 13 | POST | `/v1/queue/ack` | ack a delivered envelope | 3.6 |
| 14 | GET | `/v1/profile/{serviceId}` | profile fetch (optional) | 3.7 |
| 15 | GET | `/v1/storage/auth`, `/v1/storage/manifest` | storage service | 3.7 |
| 16 | GET | `/v1/keepalive` | answered locally | 3.6 |
| — | — | `/v4/attachments/*`, CDN | attachments | 3.8, phase 2 |

### 3.2 Registration session

Bodies are `CreateVerificationSessionRequestBody`, `UpdateVerificationSessionRequestBody` and
`VerificationCodeRequestBody` (`network-port/.../RegistrationApiV2.kt:914-960`).

**1. `POST /v1/verification/session`**: no auth.
```json
{ "number": "+201005613464", "pushToken": null, "pushTokenType": null, "mcc": "602", "mnc": "01" }
```
→ `200` with `SessionMetadata`:
```json
{ "id": "<uuid>", "nextSms": 0, "nextCall": 0, "nextVerificationAttempt": 0,
  "allowedToRequestCode": true, "requestedInformation": [], "verified": false }
```
`requestedInformation: []` is the important field: an empty list means no captcha and no push
challenge, so the registration screen goes straight to the code. Never return `captcha` or
`pushChallenge` here; the client would send the user to a captcha we cannot solve for them.

**2. `GET /v1/verification/session/{id}`** → same metadata, `404` if unknown.

**3. `POST /v1/verification/session/{id}/code`** body `{"transport":"sms","client":"android"}` →
`200` + metadata. Our server sends no SMS. It answers `200` and the user types the code we show them
out of band (§7.1 says what the code is and why this is not a hole for two phones that trust each
other).

**4. `PUT /v1/verification/session/{id}/code`** body `{"verificationCode":"123456"}` → `200` +
metadata with `"verified": true`. Wrong code → `409`.

### 3.3 Account creation, attributes, whoami

**5. `POST /v1/registration`**: Basic auth `{e164}:{password}`, where the password is one the **client**
generates and then keeps (this is the account password for every later call). Body, from
`RegisterAccountRequestBody` (`RegistrationApiV2.kt:949-966`). The fields our server must store or
honour:

```json
{
  "sessionId": "<session uuid>",
  "accountAttributes": {
    "signalingKey": null, "registrationId": 12345, "voice": true, "video": true,
    "fetchesMessages": true, "registrationLock": null, "unidentifiedAccessKey": null,
    "unrestrictedUnidentifiedAccess": false, "discoverableByPhoneNumber": true,
    "capabilities": { "storage": false, "versionedExpirationTimer": true, "attachmentBackfill": false, "spqr": false },
    "name": null, "pniRegistrationId": 54321, "recoveryPassword": null
  },
  "aciIdentityKey": "<base64, no padding>",
  "pniIdentityKey": "<base64, no padding>",
  "aciSignedPreKey":       { "keyId": 1, "publicKey": "<b64>", "signature": "<b64>" },
  "pniSignedPreKey":       { "keyId": 1, "publicKey": "<b64>", "signature": "<b64>" },
  "aciPqLastResortPreKey": { "keyId": 1, "publicKey": "<b64>", "signature": "<b64>" },
  "pniPqLastResortPreKey": { "keyId": 1, "publicKey": "<b64>", "signature": "<b64>" },
  "gcmToken": { "gcmRegistrationId": "<fcm token>", "webSocketChannel": true },
  "skipDeviceTransfer": true,
  "requireAtomic": true
}
```
→ `200` with `RegisterAccountResponse` (`RegistrationApiV2.kt:707-718`):
```json
{ "uuid": "<aci uuid>", "pni": "<pni uuid>", "number": "+201005613464",
  "usernameHash": null, "usernameLinkHandle": null, "storageCapable": false,
  "entitlements": null, "reregistration": false }
```
Server side: mint `aci` and `pni` (UUIDs), store the identity keys, the signed prekeys, the two
last-resort PQ prekeys, `registrationId`, `pniRegistrationId`, `fetchesMessages` and the FCM token.
`storageCapable: false` keeps the storage service cold. `reregistration: true` when the number already
has an account (a reinstall): the same ACI comes back with a new password.

Error codes the client distinguishes, so they must be right: `400` bad body, `401` session not found
or not verified, `422` invalid, `409` device transfer possible (we answer it by ignoring
`skipDeviceTransfer`), `429` rate limited. Never `423` (registration lock) and never `441` (2FA): both
open screens that have no server behind them.

**6. `GET /v1/accounts/whoami`** (auth required) → `WhoAmIResponse`:
```json
{ "uuid": "<aci>", "pni": "<pni>", "number": "+201005613464", "usernameHash": null, "entitlements": null }
```

**7. `PUT /v1/accounts/attributes`**: body is the same `accountAttributes` object; answer `200` with
an empty body. This is also where a capability change arrives after an upgrade.

**8. `PUT /v1/devices/capabilities`**: body `{"capabilities":{…}}`; `200`, empty body.

### 3.4 Keys

**9. `PUT /v2/keys?identity=aci`**: body `PreKeyState` (`internal/push/PreKeyState.kt`):
```json
{ "signedPreKey": { "keyId": 1, "publicKey": "<b64>", "signature": "<b64>" },
  "preKeys":      [ { "keyId": 100, "publicKey": "<b64>" } ],
  "pqLastResortPreKey": { "keyId": 1, "publicKey": "<b64>", "signature": "<b64>" },
  "pqPreKeys":    [ { "keyId": 100, "publicKey": "<b64>", "signature": "<b64>" } ] }
```
→ `200`, empty body. Server: replace the device's one-time prekeys with this list (1 to 100), upsert
the signed prekey and the last-resort PQ prekey. `identity=pni` writes the same rows for the PNI
identity. Base64 is **without padding** for keys and signatures (`PreKeyEntity` and
`SignedPreKeyEntity` serializers).

**10. `GET /v2/keys/{identifier}/{deviceSpecifier}`**: `{identifier}` is an aci, a pni or an e164;
`{deviceSpecifier}` is a device id or `*`. → `PreKeyResponse` (`internal/push/PreKeyResponse.kt`,
`PreKeyResponseItem.kt`):
```json
{ "identityKey": "<b64>",
  "devices": [ { "deviceId": 1, "registrationId": 12345,
                 "signedPreKey": { "keyId": 1, "publicKey": "<b64>", "signature": "<b64>" },
                 "preKey":       { "keyId": 100, "publicKey": "<b64>" },
                 "pqPreKey":     { "keyId": 100, "publicKey": "<b64>", "signature": "<b64>" } } ] }
```
`404` when the identifier is not an account (the client turns that into `UnregisteredUserException`,
which is the right behaviour for a number that never registered). `401` if auth is bad.
**The `preKey` handed out is consumed**: mark it used in the same statement that returns it, or two
simultaneous sends reuse a one-time key.

### 3.5 Sending

**11. `PUT /v1/messages/{destination}?story=false`**: auth required. `{destination}` is the
recipient's ACI (or `PNI:…`). Body `OutgoingPushMessageList`
(`internal/push/OutgoingPushMessageList.kt`):
```json
{ "destination": "<aci>", "timestamp": 1766350000000, "online": false, "urgent": true,
  "messages": [ { "type": 1, "destinationDeviceId": 1, "destinationRegistrationId": 12345,
                  "content": "<base64 ciphertext>" } ] }
```
`type` is the `Envelope.Type` the recipient must parse: `1` double-ratchet, `3` prekey message.
`content` is the already-encrypted `SignalMessage`/`PreKeySignalMessage`, base64 with padding.

→ `200` with `SendMessageResponse`: `{ "needsSync": false }`. We always answer `needsSync: false`:
the client's sync message to its own account is a separate send, which it issues itself.

Server side, per message: for each `destinationDeviceId`, insert one row in `bridge_envelopes` with
`type`, `content`, `client_timestamp = timestamp`, `server_timestamp = now`, and the source identity
taken from the auth header, never from the body. Then wake the queue poller for that account.

Errors the client acts on, and what we return:

| Status | Meaning | When |
|---|---|---|
| `200` | accepted | always, for a registered destination with the devices we have |
| `401` | not authorised | bad password, or an unauthenticated (sealed) request: this is also what makes the client retry authenticated |
| `404` | not a registered user | destination has no account |
| `409` | `MismatchedDevices` `{missingDevices:[],extraDevices:[]}` | the client sent a device we do not have; it refetches prekeys and retries |
| `410` | `StaleDevices` `{staleDevices:[]}` | a device was removed since the client's last fetch |
| `428` | proof required | never: we do not run spam challenges |

`PUT /v1/messages/multi_recipient` (groups) is not implemented: answer `400`. Groups are out of scope
for this build and the group screens are already cut (`CUT-LOG.md`, group section).

### 3.6 Receiving: the queue that replaces the socket

The client's inbound path is `PUT /api/v1/message` carrying a serialised `Envelope`, delivered as a
socket *request*; the client acks it with a `WebSocketResponseMessage(status=200)`
(`SignalWebSocket.kt:229-244, 388-404`). Our replacement keeps both shapes:

**12. `GET /v1/queue?timeout=30`** (auth required) → long-poll, capped at 25 s (the Worker's
subrequest budget is the limit, the same cap the web app's `/api/wait` already uses). One envelope per
response:
```json
{ "id": 918273, "verb": "PUT", "path": "/api/v1/message",
  "headers": { "X-Signal-Timestamp": "1766350000123" },
  "body": "<base64 of the Envelope protobuf>" }
```
`204` when the timeout expires with nothing. The adapter turns this into a `WebSocketRequestMessage`
whose `body` is the decoded bytes, so the client parses it exactly as it parses a socket delivery.

The `Envelope` is the proto in `protowire/libsignal-service/SignalService.proto:14-100`. The fields our
server sets, and only these:

| Field | Value |
|---|---|
| `type` | `1` double-ratchet or `3` prekey (copied from the send) |
| `sourceServiceId` | sender ACI as a string (`"<uuid>"`), or `"PNI:<uuid>"` |
| `sourceDeviceId` | sender device, always `1` |
| `destinationServiceId` | recipient ACI |
| `clientTimestamp` | the sender's timestamp (copied) |
| `content` | the ciphertext bytes, as sent |
| `serverTimestamp` | our clock at insert |
| `serverGuid` | a UUID we mint (needed for receipts and reports) |
| `urgent` | copied from the send |
| `ephemeral` | `false` |

`type=5` (`SERVER_DELIVERY_RECEIPT`) is a nicety: the real server mints one when the destination acks
an unsealed message. We can skip it at first. The sender then shows one tick until the recipient's own
receipt message arrives, which the recipient's client sends anyway.

**13. `POST /v1/queue/ack`** body `{"id": 918273}` → `200`. Sets `acked_at`. Acked rows are kept for a
short window (a resend after a crash) and purged after 7 days.

**16. `GET /v1/keepalive`**: the adapter answers it locally with `200`, no Worker call. `PUT
/api/v1/queue/empty` (the "socket drained" marker) is generated locally by the adapter when a poll
returns `204`.

### 3.7 The things we answer "nothing" to

* **Profiles.** `GET /v1/profile/{serviceId}` → `404`. The client treats that as "no profile" and
  shows the number. A real profile (name, avatar) is phase 3; the profile blob is `ProfileCipher` on
  the client, so the server would only store bytes.
* **Storage service.** `GET /v1/storage/auth` → `200 {"username":"<aci>","password":"<account
  password>"}` (the client turns that pair into the storage `Authorization` header,
  `api/storage/StorageServiceApi.kt:29-36`); `GET /v1/storage/manifest` → `404`, documented there as
  "no storage manifest was found" (`StorageServiceApi.kt:44`); `GET /ping` on the storage host → `200`
  (it is the account manager's connectivity check, `PushServiceSocket.pingStorageService`).
  `storageCapable: false` at registration keeps this cold.
* **Sealed sender.** Not implemented. With `UNIDENTIFIED_SENDER_TRUST_ROOTS` empty and no
  `unidentifiedAccessKey` in the account attributes, the app never obtains a `SealedSenderAccess`, so
  it sends unsealed. The Worker answers `401` to any unauthenticated send, which is also the trigger
  for the client's own fallback in `MessageApi.sendMessage`.
* **CDSI / contact discovery, groups, calls, backups, payments, donations, key transparency, SVR.**
  Not implemented, and not on any path a text message takes. The UI for most of them is already cut.

### 3.8 Attachments (phase 2, designed now so the schema does not have to change)

The bytes are encrypted on the client (`AttachmentCipherOutputStream`); the server is a dumb store.
Endpoints the client will use, from the libsignal and Kotlin trees: `POST /v4/attachments/form/upload`
(returns `{key, acl, policy, algorithm, credential, date, signature}`; the client posts the bytes to
our CDN URL with those form fields), then `PUT {cdn}/{key}` and `GET {cdn}/{key}`. In our design the
CDN URL is the same Worker (`BuildConfig.SIGNAL_CDN_URL`), and `attachments` rows hold
`(account_id, key, size, created_at, expires_at)`. Nothing in phase 1 depends on it.

---

## 4. Turso schema

The existing web tables (`users`, `sessions`, `messages`, `push_subs`) are **not touched**: same
columns, same meanings, same code paths. The bridge adds its own tables with a `bridge_` prefix. No
table is shared; even `users` is only read.

```sql
-- One row per registered native account. The ACI is our identity for the client;
-- user_id optionally links it to the web app's row for the same person (display name only).
CREATE TABLE IF NOT EXISTS bridge_accounts (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id               INTEGER,                       -- nullable link to users(id), display only
  e164                  TEXT UNIQUE NOT NULL,
  aci                   TEXT UNIQUE NOT NULL,          -- uuid v4, the account's service id
  pni                   TEXT UNIQUE NOT NULL,          -- uuid v4, the phone-number id
  password              TEXT NOT NULL,                 -- basic-auth secret issued at registration
  registration_id       INTEGER NOT NULL,
  pni_registration_id   INTEGER NOT NULL,
  fetches_messages      INTEGER NOT NULL DEFAULT 1,    -- 1: queue only, 0: expects an FCM push
  discoverable          INTEGER NOT NULL DEFAULT 1,
  created_at            INTEGER NOT NULL,
  last_seen_at          INTEGER
);

-- Signal's model is per-device. This build has exactly one device per account (device 1),
-- but the table keeps device_id so the shape does not have to change later.
CREATE TABLE IF NOT EXISTS bridge_devices (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  account_id            INTEGER NOT NULL REFERENCES bridge_accounts(id),
  device_id             INTEGER NOT NULL DEFAULT 1,
  aci_identity_key      TEXT NOT NULL,                 -- base64, no padding
  pni_identity_key      TEXT NOT NULL,
  signed_pre_key        TEXT,                          -- json {keyId, publicKey, signature}
  pq_last_resort_key    TEXT,                          -- json {keyId, publicKey, signature}
  created_at            INTEGER NOT NULL,
  UNIQUE (account_id, device_id)
);

-- One-time prekeys, consumed on read. Two kinds per identity: EC (X25519) and PQ (Kyber).
CREATE TABLE IF NOT EXISTS bridge_prekeys (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  device_row_id         INTEGER NOT NULL REFERENCES bridge_devices(id),
  identity              TEXT NOT NULL,                 -- 'aci' | 'pni'
  kind                  TEXT NOT NULL,                 -- 'ec' | 'pq'
  key_id                INTEGER NOT NULL,
  public_key            TEXT NOT NULL,                 -- base64, no padding
  signature             TEXT,                          -- pq only
  created_at            INTEGER NOT NULL,
  used_at               INTEGER
);
CREATE INDEX IF NOT EXISTS idx_prekeys_free ON bridge_prekeys (device_row_id, identity, kind, used_at);

-- The mailboxes. One row per destination device per message.
CREATE TABLE IF NOT EXISTS bridge_envelopes (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  destination_account   INTEGER NOT NULL REFERENCES bridge_accounts(id),
  destination_device    INTEGER NOT NULL DEFAULT 1,
  source_aci            TEXT NOT NULL,                 -- from the auth header, never from the body
  source_device         INTEGER NOT NULL DEFAULT 1,
  type                  INTEGER NOT NULL,              -- 1 double-ratchet, 3 prekey
  content               BLOB NOT NULL,                 -- ciphertext, exactly as received
  client_timestamp      INTEGER NOT NULL,
  server_timestamp      INTEGER NOT NULL,
  server_guid           TEXT NOT NULL,
  urgent                INTEGER NOT NULL DEFAULT 1,
  delivered_at          INTEGER,
  acked_at              INTEGER,
  created_at            INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_env_queue ON bridge_envelopes (destination_account, id)
  WHERE acked_at IS NULL;

-- FCM tokens for the background path (risk 1). One per account for now.
CREATE TABLE IF NOT EXISTS bridge_push_tokens (
  account_id            INTEGER PRIMARY KEY REFERENCES bridge_accounts(id),
  token                 TEXT NOT NULL,
  updated_at            INTEGER NOT NULL
);

-- The passphrase-wrapped identity-key backup (risk 2). The blob is encrypted on the phone;
-- the passphrase never reaches the server.
CREATE TABLE IF NOT EXISTS bridge_key_backups (
  account_id            INTEGER PRIMARY KEY REFERENCES bridge_accounts(id),
  kdf_salt              TEXT NOT NULL,
  kdf_iterations        INTEGER NOT NULL,
  wrapped_identity      BLOB NOT NULL,                 -- aci + pni private identity keys, sealed
  created_at            INTEGER NOT NULL,
  updated_at            INTEGER NOT NULL
);
```

Notes that matter more than the DDL:

* **Nothing in `bridge_envelopes` is readable.** No plaintext, no names, no client-side message ids.
  `source_aci` and `destination_account` are the metadata the server cannot avoid (risk 3).
* **One-time prekey consumption is a write, not a read.** `UPDATE bridge_prekeys SET used_at=? WHERE
  id=? AND used_at IS NULL`, then check `changes()=1`; if it is 0, pick another row.
* **Sizes.** An envelope is a few hundred bytes of ciphertext plus roughly 100 bytes of row overhead.
  The 1,791 web messages are irrelevant here: the native app starts empty, so two phones sending a few
  hundred messages a day is a few hundred kilobytes a month. Turso's free tier is not the constraint.
* **Purge.** Acked envelopes older than 7 days, used prekeys older than 30 days, the same cron pattern
  the web app already uses for `purgeAt`.

---

## 5. The smallest path: one message, end to end

The proof Mazen agreed to. Nothing in it needs attachments, profiles, groups or history.

**Step 0: one account.** Insert a `bridge_accounts` row by hand (aci, pni, password, registration id)
and a `bridge_devices` row with the two identity keys the phone will generate. Registration (§3.2/3.3)
comes later; for the proof, the account is seeded.

**Step 1: the app points at the Worker.** `BuildConfig.SIGNAL_URL = "https://<worker>"`, and pin
`uncensoredConfiguration` in `SignalServiceNetworkAccess`.

**Step 2: the adapter exists.** `WorkerChatConnection` implements `connect`, `sendRequestSuspend`,
`readRequest`, `sendResponse`, `isDead`. No polling loop yet: `readRequest` does one `GET /v1/queue`.

**Step 3: prekey upload works.** `KeysApiV2`'s four setters on the request path (§2.2). Expected:
`PUT /v2/keys?identity=aci` → `200`, and 100 rows in `bridge_prekeys`.

**Step 4: the app has a conversation.** A second account seeded the same way. The conversation list
reads its own SQLite, so one `thread`+`recipient` row is inserted through the ported store, or the
thread is opened from a debug entry point.

**Step 5: send.** Compose screen → `MessageSender` → `IndividualSendJobV2` →
`IndividualMessageService.sendMessage` → `SignalServiceCipher.encrypt` → our `MessageApiV2` →
`PUT /v1/messages/{aci}`. Expected on the server: one `bridge_envelopes` row with `type` 3 (first
message, prekey) and a `content` blob that is not plaintext. Expected in the app: the message row in
the ported database, one tick.

**Step 6: receive on the other phone.** Same build, second account. `GET /v1/queue` returns the
envelope, the app acks it, the receive path decrypts it and the message appears. This is the moment
the bridge is proven: their crypto produced the ciphertext, our server stored it, their crypto opened
it on the other side.

**Step 7: reply.** The reverse direction, which also proves prekey consumption: the reply is a
double-ratchet message (`type` 1) with no new session.

**Acceptance, one line each:** two rows in `bridge_envelopes`, both with `acked_at` set; both phones
show both messages; `SELECT content FROM bridge_envelopes` is not human-readable; the app's log shows
no call to any `*.signal.org` host.

**What can be stubbed for this proof:** profiles (404), storage (404), receipts, typing, attachments,
groups. What cannot: the queue, the ack, the prekey fetch, and the send.

---

## 6. What this costs, in the order it gets built

| # | Work | Where | Blocking? |
|---|---|---|---|
| 1 | `WorkerChatConnection` | new file, `signal-service-port/.../internal/websocket/` | yes |
| 2 | `WorkerMessageApiV2` subclass + `KeysApiV2` setter bodies | `network-port/.../api/` | yes |
| 3 | Worker routes: queue, ack, messages, keys, whoami, attributes, capabilities | `src/api.js` as a new module; no web route edited | yes |
| 4 | Turso schema | a new `schema-bridge.sql`, so the web schema file is untouched | yes |
| 5 | Registration session + registration | Worker | no (seed by hand for the proof) |
| 6 | FCM project, `google-services.json`, receiver, token upload | app + Worker | no (phase 4) |
| 7 | Key backup with a passphrase | app + Worker | no (phase 4) |
| 8 | Attachments | Worker + CDN path | no (phase 5) |

---

## 7. The four risks

### 7.1 Notifications while the app is closed

**What is true today.** There is no push in the port: no receiver, no `google-services.json`, no
plugin. `FcmUtil` and `FcmRefreshJob` exist and expect a registration id from Firebase. The
registration body already carries a token slot (`gcmToken: {gcmRegistrationId, webSocketChannel}`,
`GcmRegistrationId.kt`) and an attribute `fetchesMessages` that tells the client whether to expect a
push.

**Design.** One path, two speeds:

* **App open:** the queue long-poll *is* the socket. Foreground delivery is immediate (about a second),
  because the poll returns the moment a row lands.
* **App closed or phone asleep:** FCM. The Worker sends a data-only push
  (`{"type":"message","envelopeId":…}`) to the account's token; the app wakes, does one
  `GET /v1/queue`, decrypts, acks. The notification text is generated **on the phone after
  decryption**, never by the server, so the server keeps not knowing what the message says.
* **Safety net:** on every foreground start and every reconnect, one `GET /v1/queue?timeout=0`. A lost
  push costs latency, never a message.

**Prerequisites.** Our own Firebase project, because theirs is bound to their server. Concretely:
create the project, add an Android app with `applicationId com.devicehealth.wiring` (the rename in §0
must land first), drop the resulting `google-services.json` into `android/app/`, add the
`com.google.gms.google-services` plugin, write a `FirebaseMessagingService` that posts a local
notification and triggers the queue pull, and store the token in `bridge_push_tokens`. This needs
Mazen's Google account; it is the one thing in this document that cannot be done without him.

**Cost.** The free tier is enough for two phones. On some Android builds the OS throttles background
apps; the fix is excluding the app from battery optimisation, and the app should say so once.

**Recovery.** If a push is dropped, the next foreground pull collects everything unacked. The queue
never deletes an envelope before an ack, so "lost push" and "lost message" stay different events.

### 7.2 Losing the local data

**What breaks.** Not the messages: they are ciphertext on the server. What cannot be regenerated is
the **identity private key** and the **session state**. Lose the identity key and every message
already encrypted to it is unreadable forever. Lose the session state and each conversation re-runs a
prekey handshake, which works, but forward secrecy starts over.

**Design.** A key backup, encrypted with a passphrase only Mazen knows:

* On first run after registration the app derives a key from the passphrase (the ported crypto's own
  KDF; no new primitive) and stores `wrapped_identity` in `bridge_key_backups`.
* Restore: fresh install → number + passphrase → the app pulls the blob, unwraps the identity keys,
  registers with the same ACI (`reregistration: true`), and the server delivers the queued envelopes.
  Sessions rebuild themselves through prekey messages, so old ciphertext stays readable as long as the
  identity key survived.
* The server never sees the passphrase or the unwrapped key. It stores an opaque blob.

**Cost.** One extra field in the UI and one table. The honest downside: **if the passphrase is lost,
the backup is lost.** There is no recovery authority, by design, because there is nobody to hold one.
The second phone still reads what it already has and new messages still arrive; only the messages from
before the loss stay closed.

**Recovery.** Reinstall → number + passphrase → everything the server holds for that account comes
back. Without the passphrase: a new identity is generated, the account re-registers, and history
before that point is gone. That is the same trade Signal makes, and the app should say it once, in one
sentence.

### 7.3 Metadata

**What the server cannot avoid knowing.** Who talks to whom, and when. It has to route. What it must
not store: message text (it never sees it), names, contact lists, phone books, IP-derived location.

**Design.**

* `bridge_envelopes` holds `source_aci`, `destination_account`, `type`, `content` and timestamps. No
  names, no e164s, no message bodies.
* No request logging of bodies or query strings. The Worker logs a status code and a duration, nothing
  else. `source_aci` is written to the row, never to the log.
* Encryption at rest is Turso's (encrypted volumes). At the application level there is no plaintext
  column to encrypt.
* The auth password is per account and changes on re-registration. The FCM token is stored, and it is
  a device identifier: the one identifier in the schema that is not ours.
* Delivery receipts: skipping `type=5` keeps the moment of delivery out of the sender's server-side
  record. The cost is one tick until the recipient's client sends its own receipt, which is a
  client-side message and reveals timing to the recipient's phone, not to the server.

**Cost.** Hiding the sender from the server entirely (what real Signal does with sealed sender) costs
a certificate authority, a UAK per account and a trust root in the app. Not worth it here: the server
already knows the destination, and the sender is one of two people.

**Recovery.** Nothing to recover: storing less loses nothing. If metadata minimisation ever needs to go
further, the lever is dropping `source_aci` from the row and deriving it from the session, which is a
client change, not a server one.

### 7.4 RAM and battery

**Design.**

* Local store capped: keep the most recent N messages per thread in SQLite (the ported store already
  pages), and fetch older ones from the server on demand, since the server has the ciphertext.
* No background polling. The queue poll runs only while the app is in the foreground; in the
  background the FCM push is the only wake-up, and it triggers exactly one pull.
* No periodic sync loop and no periodic `JobManager` job for retrieval: the ported
  `IncomingMessageObserver` is driven by the adapter's connect and disconnect, not by a timer.
* Media is fetched on demand, never prefetched.

**Cost.** Older messages leave the device and come back over the network, which needs the server to
keep envelopes longer than 7 days; change the purge window to "acked and older than 90 days" if
scrollback matters. Battery: one long-poll in the foreground costs about what the web app's
`/api/wait` costs today.

**Recovery.** Nothing to recover; this is a tuning knob, not a decision.

---

## 8. Where this document is not certain

Listed so nobody has to guess which parts were read and which were reasoned.

1. **libsignal-internal paths.** The gRPC service names and message shapes come from the libsignal
   0.109.2 source (public, and the version `build.gradle` pins), not from this repo. They are cited,
   not guessed, but they are not in our tree.
2. **Whether the app calls `AuthAccountsService` or `AuthDevicesService` at launch.** If it does,
   those gRPC calls fail against a Worker and need the Kotlin `AccountApi` equivalents instead. This
   is the largest unknown in the design and it is settled by running the build with the adapter in
   place and reading the log.
3. **The exact profile and storage responses the client tolerates at launch.** `404` is the documented
   "no profile" and "no manifest" answer in the code paths I read, but I have not run the app against
   a server that returns them.
4. **`applicationId`.** `build.gradle` still says `com.devicehealth.app` at `bd7e35b`; the brief says
   the new id is `com.devicehealth.wiring`. The design is written against `wiring` and the
   discrepancy is flagged rather than fixed here.
5. **FCM payload and topic names.** Nothing in the tree defines them, because push does not exist yet.
   The shape in §7.1 is a proposal, not a reading.
6. **Numbers.** The size, RAM and battery statements in §7.4 are qualitative. No measurement was taken
   on this build.

---

## 9. Execution plan

This section is the working list. Read it instead of the document above; every step names the files it
touches, what it produces, and the one check that says it is done. Steps are in dependency order. If a
step's check fails, stop there: the next step assumes it.

### Ground rules for whoever executes this

* Branch off `wire/stack`, never commit to it. One commit per step, message `bridge: <step id> <what>`.
* Do not edit `src/index.html`, `src/app.js`, `src/styles.css`, the web routes in `src/api.js`, or
  `schema.sql`. The web app is the disguise and it must keep working exactly as it does now. The only
  change allowed in `src/api.js` is one dispatch line to the new bridge module, behind a `/v1/` or
  `/v2/` prefix.
* Do not touch `SignalServiceCipher`, `SignalSessionBuilder`, the stores, or anything under
  `api/crypto/`. If a change there looks necessary, it is a design change: stop and say so.
* Do not enable sealed sender, do not add `UNIDENTIFIED_SENDER_TRUST_ROOTS`, do not implement groups,
  calls, backups, payments or storage sync.
* Every step ends with the app building. A step that leaves the tree not building is not done.

### The steps

**B0. Baseline.** Branch `bridge/impl` off `wire/stack` at `bd7e35b`.
Files: none. Check: `git log --oneline -1` shows `bd7e35b` as the parent, and the build's current error
count is written down in the commit message so the next step has a number to compare against.

**B1. Point the app at our server, and turn off the Google detour.**
Files: `glue/org/thoughtcrime/securesms/BuildConfig.kt` (`SIGNAL_URL`, `SIGNAL_CDN_URL`,
`SIGNAL_CDN2_URL`, `SIGNAL_CDN3_URL`, `STORAGE_URL` = the Worker origin);
`bubble-port/.../push/SignalServiceNetworkAccess.kt` (`getConfiguration()` returns
`uncensoredConfiguration` unconditionally).
Check: the Worker's request log shows the app's first call arriving at our origin, and shows no request
to `google.com/service`. If the app's log mentions `www.google.com`, this step is not done.

**B2. Schema.**
Files: new `schema-bridge.sql` (the six tables in §4, copied verbatim); one appended block in
`migrate_turso.mjs` that applies it. Do not edit `schema.sql`.
Check: `SELECT name FROM sqlite_master WHERE type='table'` returns the six `bridge_*` tables plus the
four existing ones; `PRAGMA table_info(messages)` is identical to before the change.

**B3. The Worker's bridge module.**
Files: new `src/bridge.js`; in `src/api.js`, one line early in the fetch handler:
`const r = await bridge(req, env, url); if (r) return r;`.
Implements, in this order, because each is needed by the next: `whoami`, `PUT /v2/keys`,
`GET /v2/keys/…`, `PUT /v1/messages/…`, `GET /v1/queue`, `POST /v1/queue/ack`, `PUT
/v1/accounts/attributes`, `PUT /v1/devices/capabilities`. Registration (§3.2, §3.3) can land here too
or in B6.
Auth helper: parse `Authorization: Basic`, split on the first `:`, accept `{aci}` or `{e164}` or
`{aci}.{deviceId}` as the username.
Check, by `curl` in one script:
`whoami` with no header → 401; with the seeded account → 200 and the right `uuid`;
`PUT /v2/keys?identity=aci` with 100 prekeys → 200, `SELECT count(*) FROM bridge_prekeys` = 100;
`GET /v2/keys/{aci}/1` twice → two different `preKey.keyId` values and two rows with `used_at` set;
`PUT /v1/messages/{aci}` → 200 and one `bridge_envelopes` row whose `content` is not readable;
`GET /v1/queue` on the destination → the same ciphertext in base64; `POST /v1/queue/ack` → `acked_at`
set.

**B4. The adapter.**
Files: new `signal-service-port/.../internal/websocket/WorkerChatConnection.kt` (§2.1);
`dependencies-port/.../NetworkDependenciesModule.kt` and `ApplicationDependencyProvider.java`: the
`WebSocketFactory` provider returns this class instead of the libsignal one.
Check: with the app running, the Worker log shows `GET /v1/queue` arriving about once a second while
the app is in the foreground and stopping when it is not; a `PUT /v1/keepalive` never reaches the
Worker (it is answered locally); the app's own log has no `LibSignalChatConnection` and no websocket
connect attempt.

**B5. Move the last four libsignal-native calls onto the request path.**
Files: new `network-port/.../api/WorkerMessageApiV2.kt` (subclass of `MessageApiV2`, overriding the
four `open` methods, §2.2); edits in place to the four `KeysApiV2` setters, bodies copied from
`KeysApi.kt:50-92`; DI swap in `ApplicationDependencyProvider.java`.
Check: a send produces `PUT /v1/messages/…` in the Worker log and **no** gRPC attempt; a prekey refill
produces `PUT /v2/keys`. If the log shows `AuthKeysService` or a `grpc` host, a call was missed.

**B6. Registration.**
Files: `src/bridge.js` (the four session endpoints and `POST /v1/registration`).
Check: `curl` the four-step sequence and then `whoami` with the password the client sent; the row in
`bridge_accounts` has a `uuid`-shaped `aci` and `pni`; a second registration of the same number returns
the same `uuid` with `reregistration: true` and a new password works.

**B7. The proof: one message, both directions.**
This is §5 with real accounts instead of seeded rows. Files: none new.
Check: the four acceptance lines in §5, verbatim. Nothing after this step starts until they all pass.

**B8. FCM (needs Mazen's Google account).**
Files: `android/app/google-services.json` (from the Firebase console), `app/build.gradle` (the
`com.google.gms.google-services` plugin), a new `FirebaseMessagingService` subclass that posts a local
notification and triggers one queue pull, `POST /v1/devices/push_token` in `src/bridge.js`, and the
Worker's push send on envelope insert.
Check: with the app swiped away, a message from the other phone produces a notification within 10
seconds, and opening it shows the message with no duplicate.

**B9. Key backup with a passphrase.**
Files: `src/bridge.js` (`PUT`/`GET /v1/backup/keys`), the app's first-run and restore screens, and the
wrap/unwrap using the ported KDF.
Check: reinstall on the second phone → number + passphrase → same ACI as before
(`whoami` `uuid` unchanged) → the queued envelopes decrypt.

**B10. Attachments (phase 2).**
Files: `src/bridge.js` (`POST /v4/attachments/form/upload`, `PUT`/`GET {cdn}/{key}`), `attachments`
table.
Check: an image sent from one phone arrives and opens on the other; the stored bytes are not the
original file (they are the client's ciphertext).

**B11. Logging audit.**
Files: `src/bridge.js`, `src/api.js` (log lines only).
Check: `wrangler tail` shows method, path with ids redacted, status and duration, and nothing else. No
body, no query string, no `source_aci`.

### What "done" means for the bridge

Two phones, real registration, text both ways with the app open and with it closed, a reinstall that
recovers the identity, and a Worker log that contains no message content, no names and no numbers.

### Five things that will look like bugs and are not

1. A `401` on the first send attempt, followed by a `200`: that is the client's sealed-sender attempt
   falling back to authenticated. Expected.
2. `404` on `/v1/profile/…` and on `/v1/storage/manifest`: that is "no profile" and "no manifest".
   Expected until phase 3.
3. `204` from `/v1/queue` most of the time: that is an empty mailbox, not an error.
4. One tick and no second tick on a sent message: no server delivery receipt (§3.6). Expected until the
   recipient's client sends its own receipt.
5. `GET /v1/keepalive` missing from the Worker log: the adapter answers it locally. Expected.
