# BRIDGE-IDENTITY-CONTRACT.md

The server-proven join between an app account (`users.id`, the id `/api/me` returns) and a bridge
account (`bridge_accounts`: ACI / PNI / E164). It is the contract the Android side builds against.

Status: **drafted, not deployed.** The code in `src/bridge.js` and `src/api.js` implements it. The
table creates itself on the bridge's first link read or write (`ensureLinks`, `CREATE ... IF NOT
EXISTS` only, so an existing table is never altered); `migrations/2026-12-22-bridge-links.sql` and
`schema-bridge.sql` carry the same DDL for anyone who prefers to apply it ahead of time. Nothing on
the live workers has been touched.

---

## 0. The bug this replaces, with the evidence

| where | what it does today |
| --- | --- |
| `src/api.js:1635-1645` (`/api/me`) | proves the app user and its role from the bearer session, but never names a bridge account |
| `android/.../ChatEntry.kt:76-92` | takes the chat identity from the APK's `BuildConfig` (`BRIDGE_ACI`, `BRIDGE_PNI`, `BRIDGE_E164` - all empty at `BuildConfig.kt:43,45`), not from the session |
| `src/bridge.js:165-184` (`auth`) | Basic auth only: proves the caller holds a bridge password, never who they are in the app |
| `src/bridge.js:328-347` (registration) | writes `bridge_accounts` from the Basic username (E164); no app user is recorded |
| `src/bridge.js:394-407` (`whoami`) | answers `peer` with **any** account that is not me: "the one with the most received envelopes, oldest breaks the tie" |
| `schema-bridge.sql:5-9` | `bridge_accounts.user_id` is nullable, never written, never checked |

So three things are true at once: the app knows who the person is, the bridge knows which keys and
number are in use, and nothing on the server says those two are the same person. `whoami` then
guesses the peer, which is how a conversation can open on the wrong party.

---

## 1. The model

One new table, `bridge_links`. A link is the assertion "app user *U* is the owner of bridge account
*A*", and it is written in exactly two situations:

1. **Creation.** *U*'s session asks for an account and *U* has none: the server makes the account and
   links it in the same request. The session is the identity; there is nothing else to prove, because
   the account did not exist a moment ago. **No phone number is asked for, stored or invented** (see
   the note under §3.1).
2. **Claiming an account that already exists.** Then **two independent proofs** have to arrive in the
   same request:
   - **the app session** - `Authorization: Bearer <session token>` from `/api/login` or
     `/api/register`. This proves *U* (the server resolves the token to `users.id`).
   - **the bridge account's own credential** - its account password, checked against
     `bridge_accounts.password`. This proves the caller can already act as *A*.

Neither proof alone claims an existing account. A bearer session cannot take over a number that
already has one, and a stolen bridge password cannot attach itself to an app account it has no
session for.

```
users.id  ──< bridge_links.user_id      (state: active | revoked)
              bridge_links.account_id >── bridge_accounts.id
```

- `bridge_links.state` is the **only** thing authorization reads. `bridge_accounts.user_id` is kept
  as a display-only mirror written at link time (the column already exists in
  `schema-bridge.sql:6`); nothing may authorize on it.
- At most one **active** link per app user and one per bridge account, enforced by two partial
  unique indexes, not by application code alone.
- Revoking flips `state` to `revoked` and stamps `revoked_at` / `revoked_reason`. Rows are never
  deleted, and nothing about the bridge account (keys, devices, envelopes, password) is touched.

### The authorized peer

`peer` is **derived**, never guessed:

```
peer(A) = the bridge account actively linked to users.peer_id of the user actively linked to A,
          and only when that account is not A itself.
```

If any link in that chain is missing or revoked, `peer` is `null` and `peerState` says which step
failed. There is no "first other account" fallback anywhere in the code path.

---

## 2. Shapes

### `Identity` (the bridge account)

```json
{ "aci": "0f0e6c1a-...-9a", "pni": "5b2d...-31", "e164": "+201005613464", "deviceId": 1 }
```

`aci` and `pni` are UUIDs minted at registration; `deviceId` is 1 (one device). The account
**password is never returned by any endpoint in this contract** - the client generated it and keeps
it; the server only ever compares it.

### `Peer`

```json
{ "e164": "+201111111111", "aci": "7c4a...-02", "deviceId": 1, "appUserId": 4 }
```

`appUserId` is the other person's app account id. `null` peer means "there is no conversation to
open", never "use my own number".

### `Link`

```json
{ "id": 12, "state": "active", "createdAt": 1766433000000, "lastVerifiedAt": 1766433000000, "revokedAt": null }
```

### `peerState`

| value | meaning | what the app does |
| --- | --- | --- |
| `ok` | peer resolved | open the conversation |
| `unpaired` | this app user has no `users.peer_id` yet | do not open; the page's pairing flow |
| `peer_not_linked` | the other person's app account has no active link (their phone has not linked yet) | do not open; the page's chat |
| `self` | the peer's link points back at this same bridge account | do not open (refuse; this is a server-side inconsistency) |

---

## 3. Endpoints

All three live on the **bridge worker** - the same origin as `SIGNAL_URL` / `BRIDGE_URL`, the one
`BridgeSession.kt` already calls. JSON in, JSON out, `cache-control: no-store`.

The bridge worker reads **two** databases and the split is not optional:

| what | where | how the bridge reaches it |
| --- | --- | --- |
| `sessions`, `users` (the app account and its session) | the app's **D1** database (`env.DB`) | `appDb(env)` - the same `app.all` / `app.run` accessor the passkey routes get |
| `bridge_accounts`, `bridge_links` | **Turso** | `q` / `one`, the bridge's existing Turso accessor |

A bridge worker without the `DB` binding cannot verify an app session at all: it answers
`503 identity_unavailable` rather than 401, so a missing binding is never mistaken for a bad token.

### 3.1 `POST /v1/identity/session` - resume, link with proof, or create

```
Authorization: Bearer <app session token>
Content-Type: application/json

{ "e164": "+201005613464", "password": "<the bridge account password>", "deviceId": 1 }
```

**The order is fixed: create first, register second.**

1. `POST /v1/identity/session` with the app session - it creates the account and links it
   (`created: true`, `account.e164: null`).
2. `POST /v1/registration` with Basic `{aci}:{password}` (the `aci` and `password` from step 1) and the
   client's identity keys - it finds the account that already exists and creates the device row.
3. Every later launch: `GET /v1/identity/session`.

`POST /v1/registration` **before** step 1 does not create anything: with no account to find and no
number to key a new one on, it answers `400 {"error":"number required as basic-auth username"}`. That
is the deployed behaviour and it is correct for this order; a client that hits it is calling the two
in the wrong sequence.

Every field is optional. `deviceId` defaults to 1. What the body means depends on what the app account
already has:

| body | job |
| --- | --- |
| `{}` | resume if linked; **create** the account if this user has never had one |
| `{"password": "..."}` | create, with a credential the client generated itself |
| `{"e164": "...", "password": "..."}` | link an **existing** bridge account to this app account (the proof) |

**No number is involved.** An account created this way has no phone number. `bridge_accounts.e164`
is `NOT NULL UNIQUE` in the schema, so the row carries an internal placeholder
(`app:<userId>:<hex>`) that never leaves the server: not in a response, not on a screen, and never
in a comparison that decides who may talk to whom. `users.phone` and `POST /api/account/phone` stay
in the code for a deployment that wants numbers, but this path does not read them and never answers
`phone_missing`. The peer comes from `bridge_links` alone.

Behaviour, in order:

1. No / expired / revoked bearer -> `401 app_session_invalid`.
2. The app database is unreachable from this worker -> `503 identity_unavailable`.
3. Malformed body, an `e164` that is not `+` and 7-15 digits, or an `e164` with no password ->
   `400 bad_body`.
4. The user already has an **active** link -> resume: `200` with `created: false` (refreshes
   `lastVerifiedAt`). If a password came with it, it has to be that account's:
   - `e164` names a different account -> `409 identity_account_mismatch`.
   - the password does not match -> `403 identity_proof_invalid`.
5. No active link, **no password**:
   - the account has been linked before (its newest link is `revoked`) -> **re-open that account**:
     a new active link on the same `account_id`, same `aci`, same `pni`, same device row and keys,
     `200` with `created: false`. Nothing is copied, nothing is minted, and no password is returned
     (the client that revoked still holds it; a client that lost it lost the device keys with it).
   - no link history at all -> **create** the account, link it, `200` with `created: true`.
   No number is read or written, so nothing here can answer `phone_missing`.
6. No active link, **password but no e164** -> create the account with that password, `200`,
   `created: true`. Nothing secret is returned: the client already holds it.
7. No active link, **e164 + password** (the proof path):
   - unknown `e164` -> `404 bridge_account_unknown`.
   - wrong password -> `403 identity_proof_invalid`.
   - that account is actively linked to a **different** app user -> `409 identity_link_conflict`.
   - this user is actively linked to a **different** account -> `409 identity_link_conflict`
     (relinking to another account is an explicit `DELETE` first, never a silent overwrite).
   - otherwise insert the link, mirror `bridge_accounts.user_id`, `200` with `created: false`.

#### What an existing account with no link gets, exactly

The app needs one answer for "not linked", and there is exactly one:

| request | answer |
| --- | --- |
| `GET /v1/identity/session` (bearer) | `409 {"error":"identity_not_linked","code":"identity_not_linked","message":"no bridge account is linked to this app account yet"}` |
| `GET /v1/identity/session` after a revoke | `409 {"error":"identity_link_revoked","code":"identity_link_revoked","message":"the link was revoked; link again with the bridge password"}` |
| `POST /v1/identity/session {}` | `200` with `created: true` (no history) or `created: false` on the same account (a revoked link). This route never answers `identity_not_linked`. |
| `GET /api/bridge/identity` (bearer) | the same two `409`s |
| `whoami` (Basic on the bridge account) | `200` with `link.state: "none"` (or `"revoked"`), `peer: null`, `peerAci: null`. `whoami` reports state and never 409s. |

**`phone_missing` does not exist.** No route returns it. A client that maps a code to "not linked"
must map `409 identity_not_linked` (and treat `created: true` as success), not a 404.

`200` body:

```json
{
  "ok": true,
  "created": false,
  "link":    { "id": 12, "state": "active", "createdAt": 1766433000000, "lastVerifiedAt": 1766433000000, "revokedAt": null },
  "app":     { "id": 3, "username": "mazen" },
  "account": { "aci": "0f0e...", "pni": "5b2d...", "e164": "+201005613464", "deviceId": 1 },
  "peer":    { "e164": "+201111111111", "aci": "7c4a...", "deviceId": 1, "appUserId": 4 },
  "peerState": "ok"
}
```

- `created` is `true` only on the call that made the account.
- `peer` is `null` when `peerState` is not `ok`.
- `account.e164` is `null` for an account with no number. The internal placeholder is never part of a
  body.
- `account.password` appears **only** on a creation the server minted the password for (a body with
  no `password`), and only in that one response. A client that sends its own password gets nothing
  back, and no read, resume or `whoami` ever returns one.
- The endpoint is idempotent: calling it again returns the same link id and the same `aci`.

**An account a creation returns is not finished until the client registers its keys.** It has no
device row, and a device row is where the identity keys live, so `whoami` answers 401 until it exists.
The client completes setup with the call it already knows:

```
POST /v1/registration      (Basic {aci}:{password}   - or {e164}:{password} when the account has a number)
{ accountAttributes: {...}, aciIdentityKey, pniIdentityKey, aciSignedPreKey, pniSignedPreKey, ... }
```

An account with no number has no `e164` to present, so the Basic username is its **ACI**; the server
finds the row by ACI and keeps its existing (internal) number field untouched.

A registration that sends the **same** password keeps the link (the same owner finishing its setup).
A registration that replaces the password revokes it, because the proof the link was made with no
longer works.

### 3.2 `GET /v1/identity/session` - read the state, no proof

```
Authorization: Bearer <app session token>
```

- `200` with the same body as 3.1.
- `401 app_session_invalid`
- `503 identity_unavailable`
- `409 identity_not_linked` (bearer fine, nothing linked)
- `409 identity_link_revoked` (a link exists, revoked; re-link with a proof)

This is what a launch path calls: it costs one query and it never sends the account password.

### 3.3 `DELETE /v1/identity/session` - revoke

```
Authorization: Bearer <app session token>
```

- `200 {"ok":true,"revoked":true,"link":{...,"state":"revoked","revokedAt":1766...}}`
- `200 {"ok":true,"revoked":false}` when nothing was active (idempotent, not an error)
- `401 app_session_invalid`
- `503 identity_unavailable`

Revoking does not delete the row, does not clear the mirror, does not touch keys, devices,
envelopes or the password. It only means: this app account no longer names that bridge account, so
`peer` stops resolving on both sides.

**A revoke is kept, not a reset.** The account is not thrown away: `POST /v1/identity/session {}` from
the same session re-opens it (`created: false`, same `aci`/`pni`, same device and keys), the
conversation it had is still its own, and anything already in its queue is still there to read. A new
account is made only for an app account that has no link history at all. There is deliberately no
"start over" switch.

### 3.4 `GET /v1/accounts/whoami` - the Signal contract, peer from the link

Path, method and Basic auth are unchanged (`{aci|pni|e164}[.deviceId]:{account password}`). Two
fields change:

```json
{
  "uuid": "<aci>", "pni": "<pni>", "number": "+201005613464",
  "peer": "+201111111111",
  "link": { "state": "active", "appUserId": 3, "linkId": 12 },
  "peerState": "ok",
  "usernameHash": null, "entitlements": null
}
```

- `link.state`: `active` | `revoked` | `none`.
- `number` is the account's phone number, or `null` when it has none. The internal placeholder is
  never returned.
- `peer` is **only** the link-derived peer (section 1), and it is the peer's e164 or `null`.
- `peerAci` is the peer's ACI, added because two accounts with no numbers still have a conversation:
  a client uses `peer` when it is not null and `peerAci` otherwise.
- An unlinked account gets `peer: null`, `peerAci: null` and `link.state: "none"`.
- Every field that existed before still exists with the same meaning, so a client that ignores the
  new ones behaves exactly as before except that it can no longer be handed a stranger.

### 3.5 `PUT /v1/messages/{destination}` - the send guard

Unchanged shape. One rule is added:

- If the **destination** account has an active link, the send is allowed only when the sender's
  account is that link's peer (the symmetric pair). Otherwise `403 peer_not_authorized`.
- If the **sender** account has an active link, the destination must be its `peer`.
  Otherwise `403 peer_not_authorized`.
- If neither side is linked, the send behaves exactly as it does today (no deployment breaks
  before the first link exists).

`403` body: `{"error":"peer_not_authorized","code":"peer_not_authorized"}`.

`GET /v2/keys/*`, `GET /v1/queue`, `POST /v1/queue/ack`, `POST /v1/push/token`, `PUT /v2/keys`: these
were already scoped to the authenticated account and its own device rows; they stay that way. A
linked account reads and writes only itself.

### 3.6 App-facing mirror on the api worker

For the web app (state + revoke without the bridge origin):

- `GET /api/bridge/identity` (bearer) -> `200` with the 3.1 body, or `409 identity_not_linked` /
  `409 identity_link_revoked` / `401 app_session_invalid` / `503 identity_unavailable`.
- `DELETE /api/bridge/identity` (bearer) -> same as 3.3, with the same four failures.

The error body here is the §4 shape and the §4 codes, character for character the same as the
bridge's: a client branches on `code` and never has to know which worker answered.

There is deliberately **no** `POST` here: creating an account happens where the account lives, on
the bridge worker (`POST /v1/identity/session`). This worker reads the link and can revoke it.

The api worker's own `db()` is D1-first, so this route reads `bridge_*` through Turso explicitly
(`bridgeDb`), the same way the recovery routes were meant to. A deployment with no Turso configured
falls back to the single database, which is what the tests use.

---

## 4. Error codes

Every error body is `{"error":"<code>","code":"<code>","message":"<one short english line>"}`.
`code` is the stable contract; `message` is for a log, never for a screen.

| status | code | when |
| --- | --- | --- |
| 400 | `bad_body` | body is not JSON, or `e164` is not `+` and 7-15 digits |
| 401 | `app_session_invalid` | no bearer, expired, signed out, or revoked by `sess_after` |
| 403 | `identity_proof_invalid` | the account exists, the password does not match it |
| 403 | `peer_not_authorized` | a send to an account that is not this account's peer |
| 404 | `bridge_account_unknown` | `e164` has no `bridge_accounts` row |
| 405 | `method_not_allowed` | a method this path does not serve |
| 409 | `identity_not_linked` | bearer is valid, nothing is linked, no proof supplied |
| 409 | `identity_link_revoked` | a link exists but is revoked, no proof supplied |
| 409 | `identity_link_conflict` | that account, or this user, is actively linked elsewhere |
| 409 | `identity_account_mismatch` | proof names an account other than the active link's |
| 500 | `server_error` | anything unexpected; never carries ids, numbers or SQL |
| 503 | `identity_unavailable` | the bridge cannot reach the app's D1 database: the `DB` binding is missing or not answering. Not a bad token, and not a link error |

The bridge's existing routes keep their current statuses (401 for a bad Basic header, 404 for an
unknown path, 422 for a malformed registration).

---

## 5. Security rules this contract pins

1. **Two proofs to bind.** A link needs the app session *and* the bridge password in one request.
2. **Reads are scoped to the bearer.** Every identity route resolves the bearer to a `users.id`
   first and only ever reads or writes rows for that id. A bearer for user 3 cannot see, link,
   revoke or resolve user 4's account: the lookup is `WHERE user_id = ?`, and the proof is compared
   against the account the caller named, never returned.
3. **No number is invented and no placeholder is shown.** An account created by the identity path
   has no phone number; the value in `bridge_accounts.e164` is internal, never returned, and never
   used to decide who may talk to whom.
4. **No password in any response**, with one exception that is a creation, not a disclosure: when the
   server mints the credential for an account this very request created, that password is returned
   once, to the authenticated session that owns the new account, and never again. A client that
   supplies its own password gets nothing back.
5. **The peer is never guessed.** Only the link chain in section 1 produces a `peer`; the old
   "any account but mine" query is removed from the code, not disabled by a flag.
6. **Revocation is real, and only the same session undoes it.** After `DELETE`, `whoami` on that
   account answers `peer: null` with `link.state: "revoked"`, and `GET /v1/identity/session` answers
   `409 identity_link_revoked` until a `POST` arrives. That `POST` re-opens the same account (a new
   active link row, the old revoked row kept as history); it never silently reactivates the old row
   and never mints a replacement account.
7. **A re-registration revokes the link it invalidates.** `POST /v1/registration` on an account that
   has an active link marks that link `revoked` with reason `reregistration`: the password the link
   was proven with no longer works, so the old assertion is not left standing. The new client has to
   prove itself again with its app session.
8. **An account change cannot inherit the old conversation.** A different bridge account needs its
   own link; a link to account A never resolves peer for account B, and a link whose user's pairing
   changed resolves the *new* pairing or nothing at all.
9. **Nothing here deletes anything.** Links are state, never rows; keys, devices, envelopes,
   passwords and messages are untouched by every route above.

---

## 6. What the Android side must do (and must not)

1. **Identity comes from the session, not the APK.** `ChatEntry` (and the seeder) call
   `GET /v1/identity/session` with the app's bearer token; `BuildConfig.BRIDGE_ACI/PNI/E164` stop
   being a source of identity. Empty `BuildConfig` values are not a fallback - they are the bug.
   **First run on a phone with no bridge account:** `POST /v1/identity/session` once - it creates the
   account, links it and answers `created: true`. Then `POST /v1/registration` with the same password
   and the client's identity keys, then seed the store. After that a plain `GET` is enough.
   No number is needed anywhere in that flow: the setup registration presents the **ACI** as its
   Basic username, and the peer is opened by ACI when `peer` (an e164) is null.
2. **Open the conversation only when `link.state == "active"` and `peer != null`.** Every other
   `peerState` means "do not open"; the existing fallback (hand the chat back to the page) is the
   right answer for `unpaired`, `peer_not_linked`, `self`, and for both `409`s.
3. **First launch links, then resumes.** When the app has just registered a bridge account it holds
   the password, so it sends the proof once via `POST /v1/identity/session`; afterwards a plain
   `GET` is enough.
4. **The seeder refuses a mismatch, it does not wipe.** If the Native store already holds an account
   whose `aci` / `pni` / `e164` differ from the link's, `BridgeAccountSeeder.seed` must return a
   distinct `IdentityMismatch` result and write nothing - no overwrite, no clear, no
   `setRegistered(false)`. Recovering from a mismatch is a user decision (sign out of the native
   chat), never a silent store wipe. Log the fact, never the values.
5. **A `409 identity_link_revoked` closes the chat, it does not retry in a loop.** The native chat
   stays closed until a link exists again.
6. **Do not invent a peer locally.** No "the other account" heuristic on the device either: the
   server's `peer` or nothing.

---

## 7. Compatibility and rollout

- **Nothing is enforced for an unlinked account.** The current deployment has no links, so
  `whoami` behaves as today except that `peer` becomes `null` instead of a guess. That is the one
  behaviour change an existing single-account server sees, and it is the fix.
- **The tables are additive.** `CREATE TABLE IF NOT EXISTS` + partial indexes; no column is dropped
  or altered, `bridge_accounts.user_id` starts being written and stays optional.
- **Two databases, and the split is the deployment's.** `sessions` and `users` are in the app's D1
  database; `bridge_accounts`, `bridge_devices`, `bridge_envelopes`, `bridge_prekeys` and
  `bridge_links` are in Turso. The bridge worker reads the app session through the D1 binding
  (`DB`, the same accessor the passkey routes use) and the link through its own Turso accessor. The
  migration therefore runs **on Turso**, and a bridge worker without the `DB` binding answers
  `503 identity_unavailable` instead of pretending every token is bad.
- **The passkey block is a precondition for any deploy.** `src/bridge.js` now imports
  `src/webauthn.mjs` and mounts the four `/v1/passkey/*` routes plus `/.well-known/assetlinks.json`
  ahead of the database guard. Before that, those routes existed only in the deployed bundle, so a
  deploy built from source would have removed them. `bridge/deploy.mjs` uploads both modules and
  binds `DB`, and `test/bridge-passkey-source.test.mjs` fails if the two copies of `webauthn.mjs`
  drift apart or the mount moves.
- **Deploy order when it happens:** either worker can go first. The link table creates itself on the
  bridge's first use, so there is no migration step to forget and no Turso token to hold, and
  creation reads nothing from the app worker's schema. The old bridge answers `whoami` without
  `link`/`peerState`; the new Android build treats missing fields as `none` and does not open the
  chat.

---

## 8. Out of scope, on purpose

- No SMS verification of the number (unchanged from `BRIDGE-DESIGN.md` §3.2).
- No second device, no multi-device link, no group threads.
- No username/link handle, no storage service, no profile endpoints.
- No change to how messages are encrypted, stored or pushed.
- No deploy, no data deletion, no binding rewrite.

---

## 9. Pairing by invite code (app worker)

Pairing two app accounts without a username, a phone number or a server key. It lives on the **api
worker** (`/api/peer/*`), not the bridge: it writes `users.peer_id`, which is what the identity body's
`peerState` and the bridge's `peer` both read.

**Who may invite:** the owner account only. A code pairs two accounts; it never transfers ownership -
`isOwner` stays where it was, and it is in the login and register answer so the app can hide the owner
rows.

### 9.1 `POST /api/peer/invite` - make a code

```
Authorization: Bearer <owner session>
(no body)
```

`200`:

```json
{ "code": "AB12CD34", "expiresAt": 1766440200000, "expiresInSec": 3600 }
```

- 8 characters from a readable alphabet (`23456789ABCDEFGHJKLMNPQRSTUVWXYZ` - no 0/O, no 1/I/L),
  valid an hour, **one use**, and **one live code per owner**: issuing a new one retires the previous.
- No phone number is involved anywhere.

| status | code | when |
| --- | --- | --- |
| 401 | `unauthorized` | no session |
| 403 | `owner_only` | a session that is not the owner |
| 409 | `already_paired` | the owner is already paired (revoke first) |
| 429 | `rate_limited` | ten invites in ten minutes from one account |

### 9.2 `POST /api/peer/accept` - use one

```
Authorization: Bearer <invitee session>
{ "code": "AB12CD34" }
```

`200`:

```json
{ "ok": true, "peer": { "id": 1, "username": "mazen" }, "pairedAt": 1766436600000 }
```

The code is compared case-insensitively and ignores spaces and dashes.

| status | code | when |
| --- | --- | --- |
| 400 | `self_invite` | accepting your own code |
| 401 | `unauthorized` | no session |
| 404 | `invalid_code` | no such code (or it is too short to be one) |
| 409 | `already_paired` | this account is already paired, or the inviter is |
| 409 | `code_used` | the code was already taken (by anyone) |
| 410 | `code_expired` | past `expiresAt` |
| 429 | `rate_limited` | twenty attempts in ten minutes from one account |

**What accepting does not do:** it does not delete the invitee's sessions, does not revoke its device,
and does not set `needs_provision`. A code pairs; it does not hold an account. (Revoking is the
owner's separate action, `POST /api/manage/peer/revoke`, and that one does close the device - it is
unchanged.)

**One use is decided by the write**, not by a read: the row is claimed with
`UPDATE ... WHERE code = ? AND used_at IS NULL AND expires_at > ?` and only the request that changed
one row pairs.

### 9.3 Reading the pairing state

- `GET /api/me` now carries **`paired`** (boolean). Its `peer` field is the owner dashboard's view and
  names the other account even when nothing is paired, so a client that needs the truth reads
  `paired`, or the identity body's `peerState` (`ok` once both accounts have active bridge links,
  `unpaired` otherwise).
- After a revoke both rows have `peer_id` null, `paired` is false on both, and the identity body says
  `peerState: "unpaired"`.

## 10. Cleaning up the test accounts (`POST /api/admin/cleanup-test-accounts`)

The accounts made while testing this bridge are noise in a real database, and a person clicking
"delete" on a screen is not how they should go. This route deletes them and nothing else. It is the
only route that deletes an account: `POST /api/admin/reset` still exists for a wipe of the whole
database, but it is the owner's blunt tool, not a per-account one, and nothing here calls it.

### 10.1 Who may call it

| proof | result |
| --- | --- |
| header `x-cleanup-code` equal to the worker's binding `CLEANUP_CODE` | allowed |
| a session whose account is the owner | allowed |
| a session that is not the owner | `403 {code: "owner_only"}` |
| neither | `401 {code: "unauthorized"}` |

A wrong code never lifts a non-owner session: the two proofs are checked separately, and the header
alone decides nothing when the session says no. If `CLEANUP_CODE` is unset, only the owner's session
works, and an empty header is not a match.

### 10.2 What it may delete

The list is in the source (`CLEANUP_USERNAMES`, `CLEANUP_E164_EXACT`, `CLEANUP_E164_LIKE` in
`src/api.js`), not in the request. No body, query or header names a row, so there is nothing to get
wrong about which account was meant.

App accounts (D1 `users`, matched on the exact name, plus the `sessions` rows of each):

```
test_pk_19528f   nophone_1797987681   nophone_b_1291e8
```

Bridge accounts (matched on `bridge_accounts.e164`, plus their `bridge_links`, `bridge_devices`,
`bridge_prekeys`, `bridge_envelopes`, `bridge_push_tokens`, `bridge_key_backups`):

```
+20100000001 … +20100000012          the numbers used while testing registration
app:28:%   app:29:%                  the internal placeholders of those test accounts
```

A name that only starts the same (`test_pk_19528f2`) is not on the list. A real number is not on the
list. `app:2a:…` is not on the list.

### 10.3 What stops the run

Checked before anything is deleted, so a refusal costs nothing:

| condition | answer |
| --- | --- |
| a listed app account is the owner | `409 {code: "cleanup_blocked", blocked: [{kind:"app", id, username, reason:"owner"}]}` |
| a listed app account has a non-empty `peer_id` | `409 … reason: "paired"` |
| a listed bridge account is linked to, or mirrored by, an app account outside the list | `409 … reason: "in use outside the list"` |

`blocked` names every row that stopped it, so the next step is a person reading it, not a log hunt.
Nothing is deleted in a blocked run - not the safe rows either.

### 10.4 The answer

```json
{ "ok": true,
  "deleted": { "users": 3, "sessions": 3, "bridge_accounts": 14, "bridge_links": 0,
               "bridge_devices": 14, "bridge_prekeys": 14, "bridge_envelopes": 14,
               "bridge_push_tokens": 14, "bridge_key_backups": 14 },
  "accounts": [ { "kind": "app", "id": 4, "username": "test_pk_19528f" },
                { "kind": "bridge", "id": 9, "e164": "+20100000001", "aci": "…" } ],
  "skipped": [] }
```

Counts are per table (`meta.changes`, so a row that was not there is a 0), `accounts` is what went,
`skipped` is what was deliberately left with the reason. A run with nothing to delete is `200` with
zeros, not a 404: running it twice is safe.

### 10.5 What it does not touch

- `messages`, `push_subs`, `reactions` and the other conversation tables. A test account's messages
  are the other side of somebody's conversation, and the list does not name them. (Ask for them if
  they are wanted; they are not deleted today.)
- Any account not on the list, its sessions, its devices, its links.
- No deploy, no schema change, no binding change. `CLEANUP_CODE` is optional; the owner's session
  works without it.

### 10.6 The test

`test/admin-cleanup.test.mjs` (53 checks): who reaches it, that a request cannot name an account, the
three guards each stopping the whole run, the happy path with its counts, the rows left behind, and a
second run with zeros.

## 11. Attachments (`src/bridge.js`)

The client encrypts a file itself and uploads the ciphertext. The server stores bytes and hands them
back; it never reads them, never re-encrypts them, and never deletes one on its own. The key that
addresses an attachment is generated here, not by the client, and it travels to the other side
inside the message the client was already sending.

### 11.1 The four calls, in the order the app makes them

**1. The form** - `POST /v4/attachments/form/upload?uploadLength=<N>`, HTTP Basic `{aci}:{password}`
(the same auth as chat), no body.

```json
{ "cdn": 2, "key": "<64 hex chars>", "headers": {}, "signedUploadLocation": "/v1/cdn/<key>" }
```

`key` is 256 random bits from `crypto.getRandomValues`, in hex. It is a capability: whoever holds it
can fetch the bytes, and nobody can guess it. `uploadLength` must be a positive whole number;
otherwise `400 upload_length_invalid`. Over the ceiling is `413 attachment_too_large` with `max`.

**2. Start** - `POST /v1/cdn/<key>`, Basic, `Content-Length: 0` → `200` with
`Location: /v1/cdn/<key>/resume`. `404` for a key that was never issued, `403` for a key issued to
another account. A client that posts the bytes to this address instead of following `Location` is
also served: when the request has a body, it is the upload, and it is stored the same way (and
refused the same way if its length is not `uploadLength`).

**3. Upload** - `PUT /v1/cdn/<key>/resume`, Basic, `Content-Range`:

| request | answer |
| --- | --- |
| `bytes */<len>` and the object is complete | `200` |
| `bytes */<len>` and nothing has arrived | `308`, no `Range` (start at zero) |
| `bytes */<len>` and a partial object exists | `308` + `Range: bytes=0-<last>` |
| `bytes 0-<len-1>/<len>` + the body | `200`, stored |
| a span that does not start at zero | `416` + `Content-Range: bytes */<len>` |
| `Content-Range` missing or malformed | `400 content_range_invalid` |
| body length ≠ the span | `400 attachment_length_mismatch` |
| a total that is not the declared `uploadLength` | `416` + `Content-Range: bytes */<len>` |

This build sends the file in one PUT, so a partial span is refused rather than stitched together:
the store keeps whole objects. A client that retries simply sends the whole body again.

**4. Download** - `GET /attachments/<key>`, **no headers required**. `200` with
`content-type: application/octet-stream`, `accept-ranges: bytes`, `cache-control: private, no-store`,
`x-content-type-options: nosniff`. `Range: bytes=<n>-`, `bytes=<n>-<m>` and `bytes=-<n>` answer `206`
with `Content-Range`; a range past the end answers `416` with `Content-Range: bytes */<len>`. A key
that was never issued, was never uploaded to, or is not 64 hex characters answers `404`.

### 11.2 Why the key is the whole proof on download

The app fetches with no headers at all, so there is nothing to authenticate the request with. That
leaves the URL, and a 256-bit random key in a URL is a capability: unguessable, not enumerable, and
only ever known to the two sides of the conversation that exchanged the message carrying it. The
alternatives were worse - a header the app does not send, or a session the download does not carry -
and both would have broken the client. What this does not do is let a leaked key stay useful
forever; if that becomes a concern, the next step is a short-lived signed URL minted per fetch, which
the app would have to be changed to ask for.

Uploads are different: they carry Basic auth, and the key must belong to the account that asked for
it. An account cannot upload into another account's key (`403`), and cannot start it either.

### 11.3 Where the bytes live, and the ceiling

- R2 if the deployment binds a bucket (`ATTACHMENTS`, `R2` or `BUCKET`), KV (`MEDIA`) otherwise.
  A worker only sees a store it is bound to, so the deploy has to bind one: `bridge/deploy.mjs` takes
  `MEDIA_KV_ID` (binds `MEDIA`) or `R2_BUCKET_NAME` (binds `ATTACHMENTS`). With neither bound the
  four attachment routes answer `503 storage_unavailable`, which is the honest answer and the one
  thing to check first if uploads fail on a fresh deployment.
- Ceiling: 100 MiB on R2, 25 MiB on KV (a KV value cannot be larger), unless `ATTACH_MAX_BYTES`
  sets one. Over the ceiling is refused at the form, before any byte is sent.
- Two objects per attachment: `att/<key>/m` (the row: length, owner, times) and `att/<key>/b` (the
  bytes). Nothing else is stored, and nothing about the file's contents is read or indexed.

### 11.4 Nothing deletes an attachment

There is no delete route, no expiry and no sweep. An attachment goes away when its owner's client
asks for it to, which is a route that does not exist yet; adding one means deciding who may call it,
and that decision has not been made. `DELETE /attachments/<key>` and `DELETE /v1/cdn/<key>` both
answer 404 and the object stays.

### 11.5 The test

`test/bridge-attachments.test.mjs` (55 checks): the form and its refusals, the start and its
ownership, the query and the single-PUT upload, the download byte for byte, all three range shapes,
`416` past the end, keys that were never issued, a short body, a wrong total, another account's key,
the ceiling, a deployment with no store, the same flow over an R2-shaped bucket, a POST that
carries the bytes instead of following `Location`, and that no delete route exists.

## 12. The read-only account list (`GET /api/admin/accounts`)

The cleanup in §10 needs to know which accounts exist before it names any. The route that answered
that (`/api/admin/users`) opens with the admin key alone, and rotating that key re-signs sessions and
invalidates `pw_enc`, so a cleanup would have cost every account its login. This route is the same
answer, opened by the cleanup code as well.

| proof | result |
| --- | --- |
| header `x-cleanup-code` equal to the binding `CLEANUP_CODE` | allowed |
| header `x-key` equal to `ADMIN_KEY` | allowed |
| neither, or a wrong value | `401 {error:"unauthorized", code:"unauthorized"}` |

`CLEANUP_CODE` unbound closes the code path (an empty or absent header is not a match) and leaves
the admin key working.

```json
{ "owner": "alice",
  "users": [ { "id": 1, "username": "alice", "display_name": "Alice", "created_at": 1797… },
             { "id": 2, "username": "bob", "display_name": "bob", "created_at": 1797… } ] }
```

Ordered by `id`, which is creation order. `owner` is the owner's username, or null on a database
with no accounts. Read only: one `SELECT`, no parameters, no body, and a test asserts the call makes
no `run()` at all. It is a `GET`; a `POST` to it is not answered as a list.

`test/admin-accounts.test.mjs` (24 checks): the three refusals, both ways in, the shape of a row,
the owner, a query and a POST changing nothing, the call writing nothing, the unbound-code case, and
an empty database.

## 13. The cleanup by account id (`POST /api/admin/cleanup-accounts`)

The cleanup in §10 names its accounts by name and number. The accounts that were made on the
deployed server are known by id, so this route names them the same way they appear in the account
list (§12): as numbers in the source.

### 13.1 Who may call it

`x-cleanup-code` equal to the `CLEANUP_CODE` binding, or `x-key` equal to `ADMIN_KEY`. Anything else
is `401 {code:"unauthorized"}`. With `CLEANUP_CODE` unbound the code path is closed and the admin
key still works.

### 13.2 What it may delete

`CLEANUP_ACCOUNT_IDS` in `src/api.js`:

| id | account |
| --- | --- |
| 18 | test_1 |
| 19 | test_2 |
| 20 | test_emu_1 |
| 21 | test_emu_2 |
| 22 | test_pair_a |
| 23 | test_pair_b |
| 24 | test_lone |
| 26 | amoon |
| 27 | mazen-test |
| 30 | mazx |

Note that `ammon` (id 6) is not on this list and `amoon` (id 26) is: the names are one letter apart
and the ids are what decide. Nothing in a body or a query can add an id to the list.

What goes with each id: its `sessions`, and every bridge account that belongs to it - found through
`bridge_links.user_id` (any state) or the display-only `bridge_accounts.user_id` mirror - with that
account's `bridge_links`, `bridge_devices`, `bridge_prekeys`, `bridge_envelopes`,
`bridge_push_tokens` and `bridge_key_backups`. A bridge account that belongs to nobody on the list is
not touched, and neither is any account outside the list.

### 13.3 What stops the run

Checked before the first delete; a refusal deletes nothing at all:

| condition | reason in `blocked` |
| --- | --- |
| an id on the list is the owner | `owner` |
| an id on the list has a `peer_id` pointing **outside** the list | `paired`, with `peer` |
| an account **outside** the list has a `peer_id` pointing at one of these | `paired with an account on the list` |
| a bridge account that belongs to one of these is actively linked to an account outside the list | `in use outside the list`, with the user ids |

A pairing whose **two sides are both on the list** is not a block: both rows are going in this same
run. Their `peer_id` is cleared first, inside the run, so nothing is ever left pointing at a row that
has already been removed.

The third row is one step past the two guards that were asked for, and it is there for the same
reason the second one is: deleting an account that somebody else is paired with would leave that
account pointing at a row that no longer exists. If the id list is the only thing that should decide,
say so and it comes out.

The bridge rows and the app rows are two different stores, so there is no single transaction over
both. The order is children first (envelopes, prekeys, devices, links, tokens, backups, then the
bridge accounts, then sessions, then users), and a delete that fails part way answers
`409 {code:"cleanup_failed", deleted:{…}}` - the counts say exactly how far it got, and because the
rows are removed in that order the run can simply be repeated.

### 13.4 The answer

```json
{ "ok": true,
  "deleted": { "users": 10, "sessions": 10, "bridge_accounts": 2, "bridge_links": 2,
               "bridge_devices": 2, "bridge_prekeys": 2, "bridge_envelopes": 2,
               "bridge_push_tokens": 2, "bridge_key_backups": 2 },
  "accounts": [ { "kind": "app", "id": 18, "username": "test_1" }, { "kind": "bridge", "id": 101 } ],
  "skipped": [ { "kind": "app", "id": 27, "reason": "not found" } ] }
```

An id on the list that the server does not have is reported in `skipped` and does not stop the run -
a second run is a `200` with zeros and ten "not found" notes. `messages`, `push_subs` and the rest of
the conversation tables are not touched, for the reason in §10.5.

### 13.5 The test

`test/admin-cleanup-accounts.test.mjs` (53 checks): the refusals, the run with the ten ids and the
rows around them, the kept accounts still working, a pair inside the list going through while a pair
reaching outside it stops the run, each of the four guards proving it deletes nothing, a body and a
query naming kept accounts, a missing id, the unbound-code case, and a delete that fails part way
answering `cleanup_failed` with its counts.
