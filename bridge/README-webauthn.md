# Passkeys on the bridge

`bridge/webauthn.mjs` is the server half of WebAuthn: five routes, no UI, no new auth system.

```
POST /v1/passkey/register/options   → PublicKeyCredentialCreationOptions
POST /v1/passkey/register/verify    → stores the credential
POST /v1/passkey/login/options      → challenge, discoverable (no allow list)
POST /v1/passkey/login/verify       → an app session, in the shape /api/login writes
GET  /v1/passkey/status             → { registered, count, createdAt, lastUsedAt } for the session
```

## Mounting it

One import and four lines in `bridge.js`, before its own router:

```js
import { passkeyRoutes } from './webauthn.mjs';

const passkeys = passkeyRoutes({ q, one, json, rpId: env.RP_ID, origin: env.RP_ORIGIN });
// inside fetch(), after the URL is parsed:
if (url.pathname.startsWith('/v1/passkey/')) return passkeys(req, env, url);
```

`q`, `one` and `json` are the bridge's own helpers, passed in rather than reached for, so the module
can be tested without a worker.

## Two variables, and they are not defaults

| variable | value | why |
| --- | --- | --- |
| `RP_ID` | `phone-health-bridge.studentmailmail28.workers.dev` | the host the credential is scoped to; `workers.dev` is on the public suffix list, so this is a registrable RP ID and not a shared parent |
| `RP_ORIGIN` | `https://phone-health-bridge.studentmailmail28.workers.dev` | compared to `clientDataJSON.origin` as an exact string, never with `startsWith` |

If either is missing the module refuses to build, rather than falling back to something plausible.

## Whose account, and who chooses it

The account a credential belongs to is the account whose session made the request: a row in the
app's own `sessions` table, the same token every `/api/*` call carries, reached through the bridge's
D1 binding on the app database. The identity is `users.id`, which is stable and is not a phone
number. No request body carries a user id or a number: `register/options` ignores anything the client
sends about the account, `register/verify` uses the account recorded on the challenge row, and
`login/verify` mints an app session for the account the credential was stored under.

`user.id` is therefore the same bytes on every call for the same account, and a different account
never shares it. `login/options` sends an empty `allowCredentials`, so any passkey on the device can
answer; nothing is bound to a particular authenticator or device.

## Android

An Android app never sends `https://...` as its origin. It sends

```
android:apk-key-hash:<base64url(sha256(the signing certificate DER))>
```

so the module accepts that shape **only for a certificate it already knows**: the accepted values are
derived from `ANDROID_SHA256_RELEASE` (the keystore's fingerprint, colon-separated hex), and any
other hash is refused like any other wrong origin. The https origin keeps working at the same time,
so the web page and the app can both register passkeys on the same RP ID.

The same fingerprint is what `/.well-known/assetlinks.json` publishes, together with
`ANDROID_PACKAGE`, and the statement carries both `get_login_creds` (the passkey) and
`handle_all_urls` (so the app can open this domain's links later without a second edit here) — that file is served by this module too, because Android will not hand a
credential to the app until the origin names the app's certificate. With no fingerprint bound the
file answers `[]` and no Android origin is accepted: an unenrolled deployment stays honest instead of
serving a half-filled entry.

Both values come from `.secrets/phonehealth.jks` (alias `phonehealth`) at deploy time. Nothing here
is typed into the source.

## Changing the domain invalidates every passkey

`RP_ID` and `RP_ORIGIN` are per-deployment bindings (`bridge/wrangler.toml`). A credential is scoped
by the browser to the RP ID it was created for, so **changing either value invalidates every passkey
registered before the change** - they simply stop being offered, and each account has to enrol again
on the new host. There is no migration path and there should not be one: a passkey for one origin is
not a passkey for another.

## What is checked, and where it fails closed

- **Registration**: `clientDataJSON.type === "webauthn.create"`, the challenge matches the one the
  server issued, the origin matches exactly, the `authData` `rpIdHash` is `SHA-256(RP_ID)`, the `UP`
  flag is set, the attestation format is `none` (the only format the options ask for), and the COSE
  key converts to SPKI for ES256 or RS256. Anything else is a 401 with no detail.
- **Login**: `type === "webauthn.get"`, same challenge and origin rules, the signature verifies over
  `authData || SHA-256(clientDataJSON)` with the stored key, and the sign count must move forward —
  a count that goes backwards, or stays equal above zero, is refused as a cloned authenticator.
- **Challenges** are 32 random bytes, live five minutes, are deleted the moment they are checked,
  and the row is looked up by an opaque handle rather than by the challenge itself.
- **Rate limiting**: the routes are cheap and single-use, so the existing per-account limits in the
  bridge cover them; the challenge table is swept on every options call.

## Storage

The exact column list and the JSON contract for each route are in `bridge/PASSKEY-API.md`.

`bridge/schema-passkey.sql` adds `passkey_credentials` and `passkey_challenges` to the bridge's Turso
database. A credential names its account by user id, never by a phone number, so nothing in these
tables or in any response has to be redacted.

## Tests

`test/webauthn.test.mjs` runs the four routes against a real SQLite database with a simulated
authenticator: a P-256 key pair, a real attestation object, and real ECDSA signatures. It covers a
successful registration and login, a replayed challenge, a look-alike origin, a counter that does
not advance, a signature from another key, an unknown credential, and an expired challenge.

```
node test/webauthn.test.mjs     # 19 checks
```
