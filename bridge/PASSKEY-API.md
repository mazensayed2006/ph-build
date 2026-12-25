# Passkey API — the contract

Everything a client needs, without reading the server. All byte strings are **base64url without
padding** unless a field says otherwise. No route takes an account id, a user id or a phone number
from the caller: the account is the one the session belongs to.

Base URL: `https://phone-health-bridge.studentmailmail28.workers.dev`

**Origin in `clientDataJSON`.** Two forms are accepted: `RP_ORIGIN`
(`https://phone-health-bridge.studentmailmail28.workers.dev`) and, from the Android app,
`android:apk-key-hash:<base64url(sha256(certificate DER))>` — and the second only for the certificate
named by `ANDROID_SHA256_RELEASE`. Anything else is a 401, identical to any other bad origin.

**`GET /.well-known/assetlinks.json`** answers the statement Android checks before it hands a
credential to the app:
```json
[ { "relation": ["delegate_permission/common.get_login_creds",
                 "delegate_permission/common.handle_all_urls"],
    "target": { "namespace": "android_app",
                "package_name": "com.devicehealth.app",
                "sha256_cert_fingerprints": ["AA:BB:…:ZZ"] } } ]
```
With no fingerprint bound it answers `[]`.

---

## 1. `POST /v1/passkey/register/options`

Auth: `Authorization: Bearer <session>` — the app session token `/api/login` returns (a row in the
app's `sessions` table, joined to its `users` row). The bridge reads that table through its own D1
binding on the app database.
Body: `{}` (anything else in the body is ignored, including any account identifier).

**200**
```json
{
  "challengeId": "opaque-handle",          // send back on verify; the challenge itself is never repeated
  "publicKey": {
    "challenge": "b64u-32-bytes",
    "rp": { "id": "phone-health-bridge.studentmailmail28.workers.dev", "name": "Device Health" },
    "user": {
      "id": "b64u(utf8(aci))",             // stable per account, never a phone number
      "name": "account",
      "displayName": "Device Health"
    },
    "pubKeyCredParams": [ { "type": "public-key", "alg": -7 }, { "type": "public-key", "alg": -257 } ],
    "timeout": 300000,
    "attestation": "none",
    "authenticatorSelection": { "residentKey": "required", "requireResidentKey": true, "userVerification": "preferred" },
    "excludeCredentials": [ { "type": "public-key", "id": "b64u-credential-id" } ]
  }
}
```
Errors: `401 {"error":"unauthorized"}` (no session, unverified session, or an account row that is
gone), `400 {"error":"bad request"}`.

---

## 2. `POST /v1/passkey/register/verify`

Auth: none — the `challengeId` is the proof that options were issued here.

Request
```json
{
  "challengeId": "opaque-handle",
  "clientDataJSON": "b64u",
  "attestationObject": "b64u",
  "transports": ["internal", "hybrid"]        // optional
}
```
**200**
```json
{ "ok": true, "credentialId": "b64u", "userId": "aci" }
```
Errors: `401 {"error":"unauthorized"}` (unknown or used challenge, expired challenge, wrong type,
wrong origin, bad rpIdHash, UP flag clear, `fmt` not `none`, unsupported COSE algorithm),
`409 {"error":"already registered"}` (that credential id exists).

---

## 3. `POST /v1/passkey/login/options`

Auth: none. Body: `{}`.

**200**
```json
{
  "challengeId": "opaque-handle",
  "publicKey": {
    "challenge": "b64u-32-bytes",
    "rpId": "phone-health-bridge.studentmailmail28.workers.dev",
    "timeout": 300000,
    "userVerification": "preferred",
    "allowCredentials": []                  // always empty: discoverable, any passkey on the device
  }
}
```

---

## 4. `POST /v1/passkey/login/verify`

Auth: none.

Request
```json
{
  "challengeId": "opaque-handle",
  "credentialId": "b64u",
  "clientDataJSON": "b64u",
  "authenticatorData": "b64u",
  "signature": "b64u"
}
```
**200**
```json
{ "ok": true, "session": "<app session token>", "userId": "1" }
```
`session` is written into the app's own `sessions` table, in exactly the shape `/api/login` writes
(32 random bytes, hex, ninety days), so every `/api/*` call accepts it unchanged — the app does not
need to translate it, refresh it or log in again.

Errors: `401 {"error":"unauthorized"}` for every failure — unknown or used challenge, expired
challenge, wrong type or origin, bad rpIdHash, UP flag clear, bad signature, a sign count that did
not increase, or a credential whose account no longer exists. The answer never says which.

---

## 5. `GET /v1/passkey/status`

Auth: `Authorization: Bearer <session>` — the app session token, the same one `/api/*` accepts.

**200**
```json
{ "registered": true, "count": 1, "createdAt": 1734000000000, "lastUsedAt": 1734000900000 }
```
`createdAt` is the first passkey on the account, `lastUsedAt` the most recent successful login with
one; both are epoch milliseconds, and both are `null` when `count` is `0`.

That is the whole answer on purpose: no credential id, no public key, no AAGUID, no signature
counter, no phone number. The settings page needs one word — on or off — and a status endpoint that
carries detail is a leak with a friendly name.

Errors: `401 {"error":"unauthorized"}` with no session or an unverified one; `503 {"code":"not-ready"}`
when the database cannot be reached.

---

## Tables

`bridge/schema-passkey.sql`:

| table | columns |
| --- | --- |
| `passkey_credentials` | `credential_id` TEXT PK (b64u), `user_id` TEXT (the app account id, `users.id`), `public_key` TEXT (b64u SPKI DER), `alg` INTEGER (-7 ES256, -257 RS256), `sign_count` INTEGER, `transports` TEXT (comma separated), `aaguid` TEXT (b64u), `created_at` INTEGER, `last_used_at` INTEGER |
| `passkey_challenges` | `id` TEXT PK (the handle the client gets), `kind` TEXT (`register` \| `login`), `challenge` TEXT (b64u, 32 bytes), `user_id` TEXT nullable, `expires_at` INTEGER (ms), `used` INTEGER |

Both live in the bridge's Turso database. The accounts and sessions they point at live in the app's
own database, which the bridge reads through its D1 binding (`DB`). The bridge never reads
`bridge_registration_sessions` for a passkey: that table belongs to the registration flow, not to a
signed-in app.

---

## Timing and limits

- A challenge lives **five minutes** and is deleted the moment it is checked, so a second use of the
  same `challengeId` is a 401 even inside the window.
- `login/options` and `register/options` sweep expired rows on every call.
- Registration requires a verified session, so a passkey cannot be created without an existing
  account proving itself first.

## If the domain changes

`RP_ID` and `RP_ORIGIN` are bound per deployment. Changing either **invalidates every passkey that
was registered before** — the browser scopes a credential to its RP ID and will not present it to a
different one. That is the intended behaviour, not a bug: a new domain is a new origin, and old
credentials stay behind on the old one.

---

## User-facing messages

Two languages, one source. Android puts the English line in `values/` and the Arabic line in
`values-ar/`; the app never composes these strings itself, so a wording change happens here once.

| code on the wire | when | English | العربية |
| --- | --- | --- | --- |
| `unauthorized` | any failed check on the credential, the challenge or the session | «That passkey didn't work. Try again.» | «الباسكي ده ماشتغلش. جرّب تاني.» |
| `expired` | the ceremony took longer than five minutes | «This took too long. Start again.» | «خد وقت أكتر من اللازم. ابدأ من جديد.» |
| `already registered` | that credential is already on the account | «A passkey is already set up for this account.» | «فيه باسكي متسجل بالفعل على الحساب ده.» |
| `bad request` | the request was malformed before any check ran | «Something went wrong. Try again.» | «حصلت مشكلة. جرّب تاني.» |
| `counter regression` | the authenticator's counter did not move forward | «This passkey looks copied. Sign in another way, then set it up again.» | «الباسكي ده شكله منسوخ. ادخل بطريقة تانية وبعدين سجّله من جديد.» |
| `unknown credential` | the credential is not on this account | «This passkey isn't set up here. Set it up again.» | «الباسكي ده مش متسجل هنا. سجّله من جديد.» |

**What is on the wire and what is not.** The last two rows are situations the client can see for
itself — an authenticator whose counter did not move, or a credential the device offers that the
server does not know — and the server answers both as `unauthorized` on purpose: which check failed
is not something a caller should be able to probe. The client uses those two lines for the cases it
can tell apart locally, and shows the `unauthorized` line otherwise. `expired` is the single failure
the server does name, because "try again" is the only thing it can mean and it reveals nothing.

## Examples, captured from a real run

These are printed by `capture.mjs` while the four routes ran against an in-memory database with a
simulated authenticator, so every key and every shape is what the code answers. The random values
(`challenge`, `challengeId`, `credentialId`, `signature`, `session`) change on every run; the
structure does not. `clientDataJSON`, `attestationObject`, `authenticatorData` and `signature` are
base64url of raw bytes — a client sends what the authenticator produced, not a re-encoding.

### 1. register/options — response

```json
{
  "challengeId": "ryM9Nt7OJLjKy5ww__fTC8AC",
  "publicKey": {
    "challenge": "W-O-emwFtLD0-l4eTNI4Ui33TW9r7eQtSYn8xM2AVPI",
    "rp": {
      "id": "phone-health-bridge.studentmailmail28.workers.dev",
      "name": "Device Health"
    },
    "user": {
      "id": "YTFiMmMzZDQtMDAwMC00MDAwLTgwMDAtMDAwMDAwMDAwMDAx",
      "name": "account",
      "displayName": "Device Health"
    },
    "pubKeyCredParams": [
      {
        "type": "public-key",
        "alg": -7
      },
      {
        "type": "public-key",
        "alg": -257
      }
    ],
    "timeout": 300000,
    "attestation": "none",
    "authenticatorSelection": {
      "residentKey": "required",
      "requireResidentKey": true,
      "userVerification": "preferred"
    },
    "excludeCredentials": []
  }
}
```

### 2. register/verify — request

```json
{
  "challengeId": "ryM9Nt7OJLjKy5ww__fTC8AC",
  "clientDataJSON": "eyJ0eXBlIjoid2ViYXV0aG4uY3JlYXRlIiwiY2hhbGxlbmdlIjoiVy1PLWVtd0Z0TEQwLWw0ZVROSTRVaTMzVFc5cjdlUXRTWW44eE0yQVZQSSIsIm9yaWdpbiI6Imh0dHBzOi8vcGhvbmUtaGVhbHRoLWJyaWRnZS5zdHVkZW50bWFpbG1haWwyOC53b3JrZXJzLmRldiIsImNyb3NzT3JpZ2luIjpmYWxzZX0",
  "attestationObject": "o2NmbXRkbm9uZWdhdHRTdG10oGhhdXRoRGF0YViUEC5cg_MwpC18P933FQUwl8A5ODdovCPY1cCqRcYeLXFBAAAAAAAAAAAAAAAAAAAAAAAAAAAAEL7otss6IAzO7tYZE3R_k7ylAQIDJiABIVggnPKdDY9ZSroZwBrIsfxMTmBUWxG5zm3VMGeGAJ1YbyIiWCCWO5kDR3N1Oi2R851rCYgGa9I6gJUQpv9aGYtwh4RHZw",
  "transports": [
    "internal"
  ]
}
```

### 2. register/verify — response

```json
{
  "ok": true,
  "credentialId": "vui2yzogDM7u1hkTdH-TvA",
  "userId": "a1b2c3d4-0000-4000-8000-000000000001"
}
```

### 3. login/options — response

```json
{
  "challengeId": "eeHhT0fh8WAEKC7E4bDcNQjd",
  "publicKey": {
    "challenge": "L_XvnDVq8Tl_ArrX4-VgvL4J-1dqiUtBcnt9n2BNCbc",
    "rpId": "phone-health-bridge.studentmailmail28.workers.dev",
    "timeout": 300000,
    "userVerification": "preferred",
    "allowCredentials": []
  }
}
```

### 4. login/verify — request

```json
{
  "challengeId": "eeHhT0fh8WAEKC7E4bDcNQjd",
  "credentialId": "vui2yzogDM7u1hkTdH-TvA",
  "clientDataJSON": "eyJ0eXBlIjoid2ViYXV0aG4uZ2V0IiwiY2hhbGxlbmdlIjoiTF9Ydm5EVnE4VGxfQXJyWDQtVmd2TDRKLTFkcWlVdEJjbnQ5bjJCTkNiYyIsIm9yaWdpbiI6Imh0dHBzOi8vcGhvbmUtaGVhbHRoLWJyaWRnZS5zdHVkZW50bWFpbG1haWwyOC53b3JrZXJzLmRldiIsImNyb3NzT3JpZ2luIjpmYWxzZX0",
  "authenticatorData": "EC5cg_MwpC18P933FQUwl8A5ODdovCPY1cCqRcYeLXEBAAAAAQ",
  "signature": "VuxEixl8xKWwtMtRpuYjSdHn9Jie99BWxksfz92qXmEykkMOz213zCsFqnQPZrHm_KOeF4fHOlhhcMYRNw2eAg"
}
```

### 4. login/verify — response

```json
{
  "ok": true,
  "session": "PFZwpxno3-tfzuMeJZuSXg2T",
  "userId": "a1b2c3d4-0000-4000-8000-000000000001"
}
```

## 5. One credential per account, and the way to take one away

An account holds **one** passkey. `register/options` answers `409 {error:"already registered",
code:"already-registered"}` when it already has one, before a challenge is minted, and
`register/verify` answers the same for a challenge that was minted before the first credential
landed. This is why the account on this app ended up with two: the phone ignored
`excludeCredentials` (which the options route sends, and which the harness was never exercising
because its fake database answered no rows to a SELECT), so nothing on either side stopped a second
ceremony.

Removing one is a route of its own, because a person has to be able to see the state before they can
undo it.

### 5.1 list — request

```
GET /v1/passkey/list
Authorization: Bearer <app session>
```

### 5.1 list — response

```json
{
  "credentials": [
    { "id": "vui2yzogDM7u1hkTdH-TvA", "createdAt": 1798151211000, "lastUsedAt": 0, "transports": "" }
  ]
}
```

`id` is the handle that removes the row. It is not a secret - the phone presents the same value to
this server on every sign-in - and it is only ever visible to the session that owns it. The status
route keeps answering one word; this one answers what a person needs to choose between their own
passkeys. No public key, no fingerprint and no counter is ever returned.

### 5.2 remove — request

```json
{ "credentialId": "vui2yzogDM7u1hkTdH-TvA" }
```

### 5.2 remove — response

```json
{ "ok": true, "removed": 1, "remaining": 0 }
```

The delete is scoped to the session's account (`WHERE credential_id = ? AND user_id = ?`), so an id
that belongs to somebody else removes nothing and answers the same shape with `ok: false`. `remaining`
is the caller's own count, which is what a screen needs to say "you can set up a new one now".
