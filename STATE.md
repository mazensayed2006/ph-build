# STATE.md — bridge identity (app account ⇄ bridge account)

**One line:** the server-proven link is implemented and tested in source; nothing is deployed, the
migration has not been run, and no Android file was touched.

Written 2026-12-22. Contract: `docs/bridge-identity-contract.md` (that file is the thing the
Android side builds against; this one is for whoever picks the work up next).

---

## 1. Where the work stands

| | state |
| --- | --- |
| contract | done, `docs/bridge-identity-contract.md`, sent to main before any code |
| worker code | done: `src/bridge.js` (identity routes, link-derived `whoami`, send guard, re-registration revoke), `src/api.js` (app-facing read + revoke) |
| schema | done: `bridge_links` + 2 partial unique indexes in `schema-bridge.sql`, and a standalone migration |
| migration | no longer a manual step: `ensureLinks` in `src/bridge.js` creates `bridge_links` + its indexes on first use (the deployer has no Turso token). The file `migrations/2026-12-22-bridge-links.sql` stays as the reference DDL, and `bridge/migrate-bridge-links.mjs` still applies it by hand if anyone wants to |
| passkey block | done: `src/webauthn.mjs` (byte-identical to the deployed module, sha256 `58c806e8…50475`) + the mount in `src/bridge.js` before the TURSO guard |
| deploy wiring | `bridge/deploy.mjs` now uploads both modules and binds `DB` (d1 `80ff17ef-b36f-4fe4-be5c-17b98d8f7948`) |
| tests | 7 suites, all green (see §4) |
| deploy | **not done and not attempted** |
| Android | **not touched** — that is the other agent's half (§6) |

---

## 2. The model, in four lines

- A link row (`bridge_links`) says "app user *U* owns bridge account *A*". It is written only when
  the app's bearer session and the bridge account's password arrive in one request.
- `whoami`'s `peer` is now derived: the active link of the user's app-side peer. The old
  "any account but mine" query is **deleted**, not behind a flag.
- Revoking flips `state` to `revoked`; nothing is deleted and the bridge account keeps its keys,
  devices, envelopes and password.
- The database split is the deployment's: `sessions`/`users` in the app's **D1** (`env.DB`),
  `bridge_*` in **Turso**. The bridge reads both, each through its own accessor.

---

## 3. Files touched

| file | what changed |
| --- | --- |
| `src/bridge.js` | `import { passkeyRoutes } from './webauthn.mjs'`; the passkey/assetlinks block mounted ahead of the TURSO guard; `appDb` (one accessor for the app's D1, shared with the passkey mount); `bearerUser`/`sessionClaim`; `bridge_links` readers; `POST/GET/DELETE /v1/identity/session`; `whoami` peer from the link; send guard in `PUT /v1/messages/*`; revoke-on-re-registration |
| `src/webauthn.mjs` | **new**, byte-for-byte the module the deployer extracted from the deployed bundle |
| `src/api.js` | `bridge_links` in `ensureSchema` (schema stamp 14 → 15); `GET`/`DELETE /api/bridge/identity`; `bridgeDb` (Turso for `bridge_*`, because `db()` is D1-first) |
| `schema-bridge.sql` | `bridge_links` table + `idx_link_user_active`, `idx_link_account_active`, `idx_link_user`, `idx_link_account`; the `bridge_accounts.user_id` comment now says it is a display-only mirror |
| `migrations/2026-12-22-bridge-links.sql` | **new**, one statement per line, idempotent |
| `bridge/migrate-bridge-links.mjs` | **new**, applies the migration over the Hrana pipeline and reads the result back (optional now: the worker bootstraps the table itself) |
| `bridge/deploy.mjs` | uploads `webauthn.mjs` as a second module; binds `DB` (d1); `BRIDGE_D1_ID` overrides the id |
| `docs/bridge-identity-contract.md` | **new**, the contract |
| `test/bridge-identity.test.mjs` | **new**, 58 checks, the bridge worker against a Hrana shim |
| `test/bridge-identity-api.test.mjs` | **new**, 18 checks, the api-side read/revoke |
| `test/bridge-link-migration.test.mjs` | **new**, 11 checks, the migration and its indexes |
| `test/bridge-passkey-source.test.mjs` | **new**, 11 checks, the passkey block exists in source and nothing was shadowed |
| `test/bridge-links-bootstrap.test.mjs` | **new**, 19 checks, the table creates itself on first use and an existing table of another shape is left alone |
| `test/hrana-shim.mjs` | **new**, the shared Turso-on-SQLite shim the bridge suites use |
| `test/recovery-bridge-store.test.mjs` | **new**, 10 checks, the recovery routes read the bridge store and not D1 |

`dist/worker.js` is a build artefact (`node build.mjs`); it is not part of the change.

---

## 4. What is verified, and how

`node build.mjs` then `node test/<file>.test.mjs`:

| suite | checks | what it proves |
| --- | --- | --- |
| `bridge-identity` | 58 | no bearer/bad bearer → 401; unlinked → 409; a link needs both proofs; a wrong password / unknown number / half a proof are refused and write nothing; a stranger cannot read, claim or revoke someone else's link; `whoami` names no peer before a link and the right peer after; the send guard refuses a non-peer and a stranger, and queues nothing; revoke is state not a delete and closes the peer on both sides; re-link needs the proof; re-registration revokes; the signed-token fallback works only with `SESSION_KEY`; no response ever carries a password; devices and prekeys are untouched |
| `bridge-identity-api` | 18 | the api mirror: 401 / 409 / 200, peer from the chain, revoke is state, one account cannot touch another's link |
| `bridge-link-migration` | 11 | the SQL is valid, applies twice, creates nothing outside `bridge_*`, and the two partial unique indexes refuse a second active link per user and per account while a revoked row frees the slot |
| `bridge-links-bootstrap` | 19 | the table is absent before the first request and created by it (with both partial indexes) instead of a 500; the second request creates nothing twice; the linking path bootstraps it too; a `bridge_links` that already exists with an extra column and a row keeps its columns, its row and its value (no drop, no re-create) |
| `recovery-bridge-store` | 10 | with a Turso next to the harness D1 and a decoy account of the same number in each: Basic auth accepts the bridge-store password and refuses the D1 one, a verified session is found in the bridge store and the D1 decoy is not, and both aci<->e164 lookups answer the bridge row. Reverting the four `bridgeDb` calls to `db` makes 5 of the 10 fail, which is what proves the suite has teeth |
| `bridge-passkey-source` | 11 | `src/webauthn.mjs` is the deployed file (sha256), assetlinks answers with **no** database configured (that is why the block sits before the guard), no `RP_ID` → 503, passkey routes with no reachable tables → 503 `not-ready`, `/ping`, `whoami` 401 and the `TURSO_URL` 500 guard all still behave |
| the 10 pre-existing suites | — | unchanged and green (`pair`, `limits`, `session-edge`, `webauthn`, …) |

The bridge tests run the real `src/bridge.js` against an in-memory SQLite database through a Hrana
shim, with the app tables in a **second** in-memory database: a read from the wrong store fails
loudly instead of quietly finding the row.

---

## 5. Not done, on purpose

1. **No deploy.** No worker was uploaded, no secret set, no GitHub push, no codespace touched.
2. **The migration does not have to be run.** `ensureLinks` creates `bridge_links` and its indexes on
   the bridge's first link read or write, per isolate, cached on `env`, retried on the next request
   if it failed. It is `CREATE ... IF NOT EXISTS` only: an existing table keeps its columns and rows.
   The SQL file and the runner stay for anyone who prefers to apply it ahead of time.
3. **The Android half is untouched** (`ChatEntry.kt`, `BridgeSession.kt`, `BuildConfig.kt`,
   the seeder). Contract §6 is the brief for it.
4. **The recovery routes' `bridge_*` reads** were on the wrong side of the split (D1-first `db()`).
   Fixed: all four now read through `bridgeDb(env)`, with a suite that fails if they go back (§8).

---

## 6. What the Android side must do (contract §6, repeated because it is the next dependency)

1. Identity comes from `GET /v1/identity/session` with the app's bearer token, never from
   `BuildConfig.BRIDGE_ACI/PNI/E164`.
2. Open the conversation only when `link.state == "active"` and `peer != null`; every other
   `peerState`, and both `409`s, mean "do not open" and hand back to the page.
3. First launch: `POST` once with `{e164, password}`; afterwards a `GET`.
4. The seeder must **refuse a mismatch**: if the Native store already holds an account whose
   `aci`/`pni`/`e164` differ from the link's, return `IdentityMismatch` and write nothing — no
   overwrite, no clear, no `setRegistered(false)`. Log the fact, never the values.
5. `409 identity_link_revoked` closes the chat; it does not retry.
6. Never invent a peer on the device.

---

## 7. Decisions taken (and the ones still open)

**Taken**

- **`bridge_links` is the only authorization source.** `bridge_accounts.user_id` stays and is
  written as a display-only mirror at link time; nothing reads it for access. Enforced by two
  partial unique indexes, not by application code.
- **The link needs two proofs**, in one request: the app session and the bridge password.
- **Revoking is state, never a delete**, and it is idempotent.
- **Re-registration revokes the link it invalidates** (`revoked_reason = 'reregistration'`): the
  password the link was proven with no longer works, so the assertion is not left standing.
- **The send guard is symmetric and fails closed only once a link exists.** Unlinked accounts keep
  today's behaviour, so nothing breaks before the first link.
- **`503 identity_unavailable`** rather than 401 when the app database is unreachable: a missing
  `DB` binding must not look like a bad token.
- **The link table creates itself** (`ensureLinks`), because no Turso token exists for a manual
  migration. A read against a `bridge_links` of an unrecognised shape answers "nothing is linked"
  instead of 500 (a whoami that 500s takes the whole chat down; "no peer" keeps it closed). Writes
  are not covered by that tolerance: an explicit link that cannot be written fails loudly.
- **The passkey block lives in source** (`src/webauthn.mjs` + the mount), and `bridge/deploy.mjs`
  uploads both modules and binds `DB`. The block's inline `app` object was replaced by the shared
  `appDb(env)`; behaviour is identical (an unbound deployment still throws inside the query, where
  webauthn turns it into `503 not-ready`).

**Open — needs the user or the deployer, not me**

1. **Deploy order and who does it:** migration on Turso → bridge worker → api worker. Nobody has
   been asked to do it.
2. **Does the bridge worker already carry the `DB` binding in production?** The passkey routes need
   it, so it should; if it does not, the identity routes answer `503 identity_unavailable` until it
   is added. `bridge/deploy.mjs` now sets it for a source deploy.
3. **`bridge_accounts.user_id` on existing rows** is untouched (null). It is a mirror, so nothing
   needs a backfill; say if you want one written from the links.
4. **The api recovery routes** now read the bridge store (§8). Nothing left open there except the
   deploy itself.
5. **Two copies of `webauthn.mjs`** (`src/` for the worker, `bridge/` for the design docs). A test
   fails if they drift; if one should go, say which.

---

## 8. Recovery routes: fixed, and how

`src/api.js`'s `db()` is D1-first (`dbFor`: `env.DB` -> D1 REST -> Turso), and the recovery routes
read `bridge_*` through it. In the production split (`sessions`/`users` in D1, `bridge_*` in Turso)
every one of those reads landed on the wrong database. All four now use `bridgeDb(env)`:

| line | function -> route | statement |
| --- | --- | --- |
| `src/api.js:2982` | `recBasicAccount` -> `PUT`/`DELETE /v1/recovery/envelope`, `PUT /v1/recovery/history` | `SELECT id, e164, aci, pni, password FROM bridge_accounts WHERE aci = ? OR pni = ? OR e164 = ?` |
| `src/api.js:2997` | `recSessionAny` -> `GET /v1/recovery/envelope`, `POST /v1/recovery/temp/fetch`, `POST /v1/recovery/temp/burn` | `SELECT id, e164, verified FROM bridge_registration_sessions WHERE id = ?` |
| `src/api.js:3229` | `GET /v1/recovery/history` | `SELECT e164 FROM bridge_accounts WHERE aci = ?` |
| `src/api.js:3267` | `POST /v1/recovery/temp/fetch` | `SELECT aci FROM bridge_accounts WHERE e164 = ?` |

Those four reads are the whole surface: no recovery route **writes** a `bridge_*` table (their writes
go to KV under `rec/`).

Why it mattered, in the two branches it could have been in:

- If D1 had no `bridge_*` tables, every recovery call was a 500: the feature never worked in this
  split.
- If D1 held copies, `recBasicAccount` authenticated against them - a password changed on the bridge
  still opened a recovery read. That is the branch the suite reproduces as a decoy.

`test/recovery-bridge-store.test.mjs` is the guard: a Turso database behind the Hrana shim, the
harness D1 beside it, and a decoy account of the same number with a different password in each. With
the four `bridgeDb` calls reverted to `db`, 5 of its 10 checks fail.

One thing deliberately left alone: `ensureSchema` still creates `bridge_links` in D1
(`src/api.js:966-970`). That copy is for a standby or a test where the api worker is the only
database in play; the comment there now says so, and nothing authorizes against it.

---

## 9. Recovering the work

```
node build.mjs                     # dist/worker.js, needed by the api-side suites
for t in test/*.test.mjs; do node "$t"; done
```

The patch against the base tree is `bridge-identity.patch` (in this directory): `git apply` it on a
clean checkout of the same base, or read it as the diff.
