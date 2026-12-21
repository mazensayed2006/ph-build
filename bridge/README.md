# The bridge worker

The server half of `android/BRIDGE-DESIGN.md`: a Cloudflare Worker that speaks the
request-shaped half of Signal-Server's API (the half that carries messages and keys) over plain
HTTPS, backed by Turso. It stores key material and ciphertext. It never holds a message key and
never decrypts anything.

Live: **https://phone-health-bridge.studentmailmail28.workers.dev** (its own worker — the web app's
`phone-health-preview` worker is untouched, so the disguise keeps serving exactly the code it
served before this branch).

## What is in here

| File | What it is |
|---|---|
| `../src/bridge.js` | the whole worker: router, auth, Turso client, envelope encoder |
| `../schema-bridge.sql` | the six `bridge_*` tables (§4), verbatim; the web tables are not touched |
| `apply-schema.mjs` | creates those tables in Turso (idempotent) |
| `deploy.mjs` | uploads the worker, sets `TURSO_URL`/`TURSO_TOKEN`, enables the workers.dev route |
| `test/e2e.mjs` | the §5 proof offline: two accounts, one message, queue, ack — 32 checks |
| `test/live.mjs` | the same proof against the deployed worker and the real database, then removes its own rows — 15 checks |

## Endpoints

| Verb | Path | Answer |
|---|---|---|
| POST | `/v1/registration` | creates or re-registers an account; returns `uuid`, `pni`, `number`, `storageCapable:false` |
| GET | `/v1/accounts/whoami` | `uuid`, `pni`, `number` |
| PUT | `/v1/accounts/attributes` | 200, empty |
| PUT | `/v1/devices/capabilities` | 200, empty |
| PUT | `/v2/keys?identity=aci\|pni` | replaces the one-time prekeys, upserts the signed and last-resort PQ prekeys |
| GET | `/v2/keys/{identifier}/{device}` | a `PreKeyResponse`; the one-time prekeys it hands out are burned with an `UPDATE` |
| PUT | `/v1/messages/{destination}` | one `bridge_envelopes` row per destination device; `{needsSync:false}` |
| GET | `/v1/queue?timeout=n` | one envelope as `{id, verb, path, headers, body}` (body = base64 `Envelope`), `204` when empty |
| POST | `/v1/queue/ack` | sets `acked_at` |
| GET | `/v1/profile/{serviceId}` | `404` (no profile) |
| GET | `/v1/storage/auth` | `{username: aci, password: account password}` |
| GET | `/v1/storage/manifest` | `404` (no manifest) |
| GET | `/ping`, `/v1/keepalive` | `200` |

Auth is HTTP Basic, username `{aci}`, `{e164}` or `{aci}.{deviceId}`, password the account password
issued at registration. A send with no or bad auth is `401` — that is also the answer to a sealed
sender attempt, which is how the client falls back to an authenticated send. Groups
(`/v1/messages/multi_recipient`) are `400`: out of scope for this build.

`PUT /v2/keys` sends every prekey insert in one Turso pipeline request: a Worker gets 50
subrequests per invocation on the free plan, and a 100-key upload is 100 statements.

## Run the proof

```
node bridge/test/e2e.mjs      # offline: a local Hrana endpoint over node:sqlite + the worker over HTTP
```

```
BRIDGE_URL=https://phone-health-bridge.studentmailmail28.workers.dev \
TURSO_URL=https://phone-health-mazensayed2006.aws-eu-west-1.turso.io \
TURSO_TOKEN_FILE=/home/sandbox/.vault/turso-bridge/token \
node bridge/test/live.mjs     # the same flow against the deployed worker, then cleans up
```

## Deploy

```
TURSO_URL=https://phone-health-mazensayed2006.aws-eu-west-1.turso.io \
TURSO_TOKEN_FILE=/home/sandbox/.vault/turso-bridge/token \
node bridge/apply-schema.mjs
TURSO_URL=... TURSO_TOKEN_FILE=... node bridge/deploy.mjs
```

Both read secrets from files and never print them. `CF_TOKEN_FILE` defaults to the Cloudflare
deploy token in the vault.

## What this branch does not do yet

* **Registration sessions** (§3.2, B6): `POST /v1/registration` accepts the client's `sessionId`
  without checking it. The four `/v1/verification/session` endpoints are not implemented, so the
  code the user types is whatever the app is told out of band.
* **The client side**: `WorkerChatConnection`, `WorkerMessageApiV2` and the `KeysApiV2` setter
  bodies (B4, B5) are app work, not worker work; `BuildConfig.SIGNAL_URL` still has to point at this
  origin.
* **Push** (B8), **key backup** (B9), **attachments** (B10): tables exist, endpoints do not.
* **Purge**: acked envelopes are kept; the cron purge in §4 is not wired.
