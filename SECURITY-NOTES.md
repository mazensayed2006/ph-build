# SECURITY-NOTES.md — keys that were published, and what was done about each

Written 2026-12-30. One entry per item that reached a public place. No values are recorded here and
none should be: the point of each entry is what the key was, where it leaked, whether the published
value still opens anything, and what the record now rests on.

---

## 1. The diagnostics read key (`DIAG_KEY`)

**What it was.** A read-only key for the verifier's diagnostics routes: `GET /api/diag/upload` and
the two admin read routes that take it. It opened reads and nothing else — no write path, no pairing,
no account route calls it, so handing it out could not change a row.

**Where it leaked.** It was a constant in `src/api.js`, and `mazensayed2006/phone-health` is a public
repository, so the value was public from the moment that line was committed. It was also copied into
every branch cut from that line — 316 of them at the last count, including `main` and every
`assemble/*` branch.

**Is the published value still live? No.** Measured on 2026-12-29 against the serving worker,
`https://phone-health-preview.studentmailmail28.workers.dev`:

| request | answer |
| --- | --- |
| `GET /api/diag/upload` with the published key in `x-key` | `403` |
| `GET /api/diag/upload` with no key | `403` |
| `GET /api/ping` | `200` |

The key was rotated on 2026-12-28; the value the repository carries is the dead one. The live worker
reads `env.DIAG_KEY` only (`diagReadOk`, in the deployed source), so a deployment with no such secret
has no key at all — it fails closed.

**What was done on 2026-12-30.** The literal was removed from the three places that could merge back
into the line: `main` (`275df5bd`), `verify/errors-no-test-rows` (`e62d9cdd`) and `server/v1-keys`
(`e9304699`). Each now reads the environment:

```js
const want = String(env.DIAG_KEY || '');
if(!want || url.searchParams.get('k') !== want) return j({error: 'no'}, 403);
```

**What was deliberately not done.** No sweep of the other 313 branches, and no second rotation.
Branch hygiene cannot reach the history — the value is in public history whatever the branches say —
and a rotation has to move the worker's `env.DIAG_KEY` and the repository's `DIAG_KEY` secret in the
same step, or `delivery.yml`, `freeze-probe.yml` and `ci/key-probe.sh` start getting 403 silently.
The 2026-12-28 rotation already made the published value worthless, which is the outcome a second
rotation would buy; the cost of getting it half-done is worse than the benefit.

**Where the record rests.** The serving worker's source is `deployed/api.js` on
`origin/server/live-parity` in `mazensayed2006/phone-health`, recorded in `deployed/deployments.json`
(`sha256_committed 5258d949…c6f688`, deploy stamp `1798566221000`). Anything that compares a tree to
a ref for the worker compares against that branch and those three files — `deployed/api.js`,
`deployed/webauthn.mjs`, `deployed/metadata.json` — not `src/api.js` and not `main`.
