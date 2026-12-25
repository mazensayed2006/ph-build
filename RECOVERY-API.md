# Recovery endpoints, as the worker serves them

`RECOVERY-DESIGN.md` §4 (`android/RECOVERY-DESIGN.md` on `feat/recovery`) is the contract. This file
is the same contract as implemented, plus the three things the design left to the worker: how the
session is carried, where the bytes are kept, and what the limits actually are.

Implemented in `src/api.js` (`recoveryApi`), served by the **app worker**, not the bridge. The
routes read `bridge_accounts` and `bridge_registration_sessions` from the same database the bridge
writes (same `TURSO_URL` / `TURSO_TOKEN`), and never write to a bridge table.

## The four routes

| Verb | Path | Auth | Body / answer |
|---|---|---|---|
| `PUT` | `/v1/recovery/envelope` | `Basic` `{e164\|aci}:{account password}` | `{e164, aci, purpose, suite, envelope, expiresAt?}` -> `200 {stored:true}` |
| `GET` | `/v1/recovery/envelope?purpose=` (optionally `&e164=`) | `Bearer <registration session id>` | `200 {envelopes:[{purpose, suite, envelope, expiresAt}]}` |
| `POST` | `/v1/recovery/temp/fetch` | `Bearer <registration session id>` | `{e164}` -> `200 {aci, envelope, expiresAt}` or `204` |
| `POST` | `/v1/recovery/temp/burn` | `Bearer <registration session id>` | `{codeId}` (+ optional `e164`) -> `200 {burned:true}` or `410` |
| `POST` | `/v1/recovery/temp/claim` | `Bearer <registration session id>` | `{e164, codeId}` -> `200 {envelope, expiresAt}` or `410` (kept for compatibility: fetch and burn in one call) |
| `DELETE` | `/v1/recovery/envelope?purpose=` with `{e164}` in the body or `X-Recovery-E164` (a `?e164=` still works) | `Basic` `{e164\|aci}:{account password}` | `200 {deleted:n}` |
| `PUT` | `/v1/recovery/verify` | `Basic` `{e164\|aci}:{account password}` | `{e164, aci, proof}` -> `200 {stored:true}` |
| `POST` | `/v1/recovery/password` | none (the words are the proof) | `{username, proof, next}` -> `200 {ok, token, user}` |
| `PUT` | `/v1/recovery/history` | `Basic` `{e164\|aci}:{account password}` | `{aci, seq, blob}` -> `200 {stored:true, kept:n}` |
| `GET` | `/v1/recovery/history?aci=` | `Bearer <registration session id>` | `200 {snapshots:[{seq, blob}]}`, newest first, at most two |

`purpose` is optional on `GET` and `DELETE`; without it every purpose is answered. Values are the
design's own: purposes `1` SELF, `2` OWNER_ESCROW, `3` TEMP_PROVISION; suites `1` PAPER_CODE,
`2` PASSKEY_PRF, `3` TEMP_CODE, `4` OWNER_ESCROW.

## How each auth is carried

- **Basic, for `PUT` and `DELETE`.** The account acting on its own row. Same shape the bridge
  already accepts: username is `aci`, `pni` or `e164` (an optional `.deviceId` suffix is ignored),
  password is the account password in `bridge_accounts.password`. The compare does not stop at the
  first wrong byte.
- **Bearer, for `GET` and the claim.** A phone that has just been wiped has no password, so it
  presents the *verified registration session* the bridge's `/v1/verification/session` flow created:
  `Authorization: Bearer <session id>`. The row must exist, have `verified = 1`, and belong to the
  `e164` in the query or body. Anything else is `401`.

The design says "a verified registration session" without naming the header. Bearer is the choice
here because it is the one header shape this worker already uses for a session token
(`/api/*` uses `Authorization: Bearer <token>`). **The client must send it that way.**

## The number stays out of the URL

A number in a query string is a number in the request log, so nothing here needs one in the URL:
`GET` takes the number from the verified session and only compares an `e164` that was sent anyway
(`403` on a mismatch), `DELETE` reads it from the body or an `X-Recovery-E164` header, and `PUT`,
`fetch`, `burn` and `claim` all carry it in the body. The query parameter still works on `GET` and
`DELETE` because the design wrote it that way; the app does not have to use it.

No recovery route returns a number either: `fetch` answers `{aci, envelope, expiresAt}` and the
others answer counts and booleans.

## Where the bytes are

KV, under `rec/`, like `cfg/` and `idk/`, never the bucket:

| key | value |
|---|---|
| `rec/env/<e164>/<purpose>` | `{e164, purpose, items: {"<suite>": {envelope, expiresAt, updatedAt}}}` |
| `rec/temp/<e164>` | `{codeId, usedAt}` - the burn marker for the temporary code |
| `rec/rl/<e164>/<hour>` | the read counter, TTL one hour |
| `rec/hist/<aci>` | `{aci, items: [{seq, blob, updatedAt}]}`, newest first, at most two |

One document per (account, purpose), with the suites inside it, so a restore is one read per
purpose and a re-enrolment of one suite does not disturb the others.

## What the server enforces

- **Opaque.** Nothing parses, decodes or opens an envelope. The bytes handed back are the bytes
  stored. A wrong `purpose`, `suite` or account is caught by the client's own additional data, as
  the design says.
- **Own slot only.** `PUT` and `DELETE` require the body/query `e164` and `aci` to match the
  authenticated account (`403` otherwise). A sealed blob cannot be written into someone else's row.
- **Idempotent `PUT`.** A second `PUT` for the same (purpose, suite) replaces the first.
- **Temporary codes live an hour, work once, in two steps.** For suite `3` the worker sets
  `expiresAt = now + 1h` itself and ignores any expiry in the body: the envelope is opaque, so its
  own header cannot be read here and is not taken on trust.
  `fetch` hands the envelope over and **burns nothing**, because the client cannot know `codeId`
  before it has opened the envelope, and burning on fetch would spend the owner's code on a typing
  mistake. `burn {codeId}` is what spends it: it writes `rec/temp/<e164>`, reads it back, and a
  second burn, or one after the hour, answers `410`. A fresh temporary `PUT` clears the marker.
  `claim` is the old one-call shape and still works; the app uses `fetch` then `burn`.
  `fetch` keeps answering until the code is burned or the hour is up, so a mistyped code can be
  retried with the same envelope; it answers `204` when there is nothing to hand over.
- **Five reads an hour per number.** `GET` counts per `e164` per clock hour and answers `429` past
  five. KV has no atomic counter, so this is a read-modify-write: two simultaneous reads can both
  slip through. It is a speed bump on a ciphertext fetch, not a lock.
- **Size.** An envelope over 8 KB is refused (`400`); the design's blob is about 400 bytes.

## Forgot password, and signing out the other devices

Two routes that are about the account rather than the envelope. Neither touches the key material:
the password is a sign-in credential, and the key travels in the code (`69e470d3`).

### `PUT /v1/recovery/verify` - the value the words leave behind

The 24 words never reach this worker. The phone derives 32 bytes from them (`RecoveryVerifier.kt`:
the same PBKDF2 stretch the envelope uses, then HKDF under `ph/reset/verifier/v1`), and sends that
as `proof`.

- **Auth:** the account's app session, sent as `Bearer`. The row is the session's own: the worker
  resolves the account from the session and writes `rec/ver/<slot>`, where the slot is
  `recAppSlot(userId)` - the same slot the envelope uses. Nothing in the body names an account, so
  nothing in the body can name someone else's row.
- **Shape:** 16 to 200 base64url characters; the phone sends 43. Anything else is `400`.
- **Idempotent, and separate from the envelope on purpose.** It is sent on every enrolment and every
  sign-in, so it must never be able to disturb what a restore reads - and it cannot, because it
  writes one KV key that no restore path opens.
- **What a copy of KV gives an attacker:** the proof is one-way from the words and derived under its
  own label, so it opens no envelope and decrypts nothing. It is a verifier, not a key.

### `POST /v1/recovery/password` - the signed-out reset

No session and no old password, because the whole point is that the password is gone. The proof is
the words, through the value above.

- **Body:** `{username, proof, next}`. `username` is looked up the way `/api/login` finds it (its
  HMAC, and the alias table); `next` has to be 8 characters or more.
- **Where it reads:** `rec/ver/<recAppSlot(userId)>`, derived from the row the username resolves to.
  Never from anything in the body.
- **Refusals, one shape for all of them:** an unknown name, a wrong proof, and an account with no
  proof on file all answer `403 {error, code: "code_mismatch"}`. The compare is the constant-time one
  (`recSameText`), so a caller learns whether it can reset and never whether a name exists.
- **Rate limit:** five attempts per account per hour and twenty per address per hour, counted in KV
  (`rec/reset/<hmac>/<hour>`, `rec/reset-ip/<ip>/<hour>`), answering `429` with `retryAfterSeconds`.
  Unlike `qTry` these survive an isolate, which is what a route that changes a password needs. KV has
  no atomic increment, so two simultaneous attempts can both slip through; that is a speed bump on a
  256-bit guess, not a lock.
- **What it writes:** the salt and hash of the new password, `users.sess_after = now`, and a fresh
  session row. Every session of the account is deleted, so a reset also ends whoever else was in the
  account, and the phone that reset is handed a token minted after that moment, so it stays signed
  in. It writes nothing else: not the envelope, not the history, not the proof, and no key is
  re-wrapped or re-uploaded.
- **The proof is not spent.** The same 24 words are still the way in tomorrow, so a person who
  mistypes the new password can reset again with the same code. The reset only happens after the
  proof is verified; a refused attempt writes nothing.
- **No fallback, by design.** A user who has lost both the password and the code cannot recover.
  The screen says so in one line rather than offering a door that does not exist.

### `POST /api/sessions/revoke-others` - the other devices

Sessions live 180 days (`SESS_DAYS`), so a phone that signed in once stays signed in for half a
year. This route ends every session of the account except the one asking.

- **Auth:** the ordinary app session. `401` without one.
- **How it propagates:** `users.sess_after` is raised to now, which is the line `sessionUser` checks
  on both paths - the row (`created_at`) and the signed token (`iat`). It is raised rather than only
  deleting rows because the signed-token fallback accepts a token whose row is gone; without the
  line, deleting the row would not end anything.
- **The device that asked:** its row and its token are replaced by ones stamped at least a
  millisecond past that line (`makeSession(env, userId, after)`), and the new token comes back in
  the answer (`{ok, token, signedOut}`). The phone writes it where it keeps the old one, or its next
  request would be the one refused.
- **The others:** refused on their next request with `401`, which every screen already reads as a
  session that ended - so they are told rather than left looking signed in.

## History snapshots (§6.5)

`PUT /v1/recovery/history {aci, seq, blob}` with the account password stores one snapshot;
`GET /v1/recovery/history?aci=` with a verified session reads them back newest first. The session
is for a number, so the worker looks up which `e164` the `aci` belongs to and requires the session
to be for that number.

- **Two per account, no expiry.** A `PUT` keeps the two highest `seq` values and drops the rest; a
  re-sent `seq` replaces its own row rather than adding a third, so a retried upload is harmless.
- **Opaque.** The blob is sealed with the history key on the phone and is never opened here.
- **Size.** A blob over 4 MB is refused (`400`). The snapshot is compressed before it is sealed,
  and a measured one (2000 messages, each with an attachment) came to 499 KB, so 4 MB is room for
  roughly sixteen thousand messages rather than a target.
- **Same read budget.** `GET /v1/recovery/history` spends the same five-per-hour counter as
  `GET /v1/recovery/envelope`, because both are fetches that tell an attacker a number is enrolled.
  A whole restore (one envelope read, one history read) uses two of the five.
- **No `DELETE`.** The contract does not define one. Erasing history today means a new `seq` pair
  pushing the old ones out, or the account's own deletion path.

## What it does not do yet

- **No delta snapshots.** A full snapshot per flush is the design's choice at this size; the version
  byte in the blob is where a delta format would start, and the server would not change.
- **No audit trail.** Nothing records who fetched an envelope. Adding it means a row per read, and
  the 5/hour limit is what stands in for it today.
- **No rate limit on `PUT`/`DELETE`.** They need the account password, which is already the slow
  part.

## Checked

The reset and the sign-out are covered by `test/recovery-reset.test.mjs` (31 checks): the verifier
refused without Basic auth, for another number and at the wrong shape, then stored as a one-way
value; a reset refused for wrong words, an unknown name, a short password and a missing proof; the
right words setting the password and answering a token; the envelope and the verifier byte for byte
unchanged by it; the old password refused and the new one accepted; the phone that reset signed in
and both earlier sessions over; the words still working for a second reset; and sign-out-others
ending the second and third devices while the caller's new token works and its old one does not.

`node build.mjs` then `node --check dist/worker.js`, and an end-to-end test against the built worker
with a stubbed database and KV (21 checks): a `PUT` round trip with the bytes unchanged; a wrong
password `401`; another account's `e164` `403`; bad purpose/suite and an oversized blob `400`; a
verified session reading it back; no session, an unverified session and a session for another number
all `401`; the temporary envelope claimed once and `410` on the second claim and after expiry; the
expired one hidden from `GET`; the sixth read `429`; `DELETE` refusing a wrong password and then
deleting the key; an unknown `/v1/recovery/...` path answering JSON `404`; and the temporary flow end to end:
fetch twice without a burn, fetch refused without a session / with an unverified one / with a
session for another number, burn once then `410` for a second burn and for a different `codeId`,
`claim` agreeing with a burn, burn refusals, a re-issued envelope clearing the marker, an expired
`fetch` answering `204` and an expired `burn` answering `410`, and no envelope at all answering
`204`. `/api/ping` and `/` still answer after the router change.
