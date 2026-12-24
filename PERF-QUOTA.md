# الحدود اليومية، والحاكم، والاستبن

الفرع ده بيخلّي التطبيق يعرف استهلاكه اليومي بنفسه: يبطّأ العميل قبل ما الحد يقرب، ويرجّع
503 واضح لو الحد اتخطّى، ويقدر يتحوّل على عنوان تاني (استبن) لو طلبات الـWorkers خلصت.

---

## 1. What this branch changes

| File | Change |
| --- | --- |
| `src/api.js` | daily ledger (`usage_day`) + governor on every response, 503 on a D1 limit, PBKDF2 passwords, HMAC session tokens, D1 REST + KV REST for the standby, `purgeAt` cached 30 s, new indexes, the per-message `diag_upload` write removed |
| `src/app.js` | `phFetch`: two addresses with instant failover, `retryAfter` read from the response, a one-line "server reached its daily limit" note instead of an error screen, failed messages retried by themselves |
| `build.mjs` | stamps `PH_STANDBY` into the app bundle |
| `make_meta.mjs` | optional `STANDBY_URL`, `SESSION_KEY`, `TG_TOKEN`/`TG_CHAT` bindings |
| `schema.sql` | the indexes and the `usage_day` table |
| `api/[...path].mjs`, `vercel.json`, `package.json` | the standby: the same `src/api.js` on Vercel, over the D1 REST API |
| `test/harness.mjs`, `test/limits.test.mjs` | the worker on a real SQLite in memory, counting statements and bytes |

## 2. The governor

```
usage = max(requests / 100000, statements / 5000000)      (UTC day, resets at midnight UTC)

  < 50 %   retryAfter = 0     the client long-polls as before
  >= 50 %  retryAfter = 30 s
  >= 80 %  retryAfter = 120 s
  >= 95 %  retryAfter = 600 s
```

- Every response carries `x-ph-retry-after`, `x-ph-pct`, `x-ph-level` (and `retry-after` when > 0).
- The client never holds a number of its own: it polls again after the value in the last response.
- A D1 limit error becomes `503 {code:"quota", retryAfter}` with `x-ph-quota: 1` and `retry-after`.
  After that, every request for the next minute is answered without touching the database.
- Alerts at 70 % and 90 %: one conditional `UPDATE` claims the threshold, so only one isolate sends.
  Web Push to the owner always; Telegram as well when `TG_TOKEN` + `TG_CHAT` are set.

Counting costs quota too, so counters live in the isolate and are folded into one `usage_day`
row per minute: two queries a minute instead of one per request.

## 3. The standby (Vercel)

The standby is the same worker file reading the **same** D1 database over HTTPS instead of the
binding. Nothing is copied, so there is nothing to reconcile and no message can exist on one side only.

### Environment variables on the Vercel project

| Name | Value | Where it comes from |
| --- | --- | --- |
| `D1_ACCOUNT_ID` | Cloudflare account id | dashboard URL / `wrangler whoami` |
| `D1_DATABASE_ID` | D1 database id (`phone-health-db`) | `wrangler d1 list` |
| `D1_TOKEN` | API token with **D1 Read + D1 Edit** and **Workers KV Storage Read + Edit** | Cloudflare dashboard → My Profile → API Tokens |
| `KV_NAMESPACE_ID` | the id of the KV namespace the worker calls `MEDIA` | `wrangler kv namespace list` |
| `ADMIN_KEY` | same value as the worker | the existing secret |
| `SESSION_KEY` | new random value, **identical on the worker and the standby** | `openssl rand -hex 32` |
| `VAPID_PRIVATE`, `VAPID_PUBLIC`, `VAPID_SUB` | same values as the worker | the existing secrets |
| `STANDBY_URL` | this deployment's own URL | Vercel |
| `TG_TOKEN`, `TG_CHAT` | optional, the 70 %/90 % alert | BotFather |

### On the worker

| Name | Value |
| --- | --- |
| `STANDBY_URL` | the Vercel URL — handed to the phone by `/api/ping` |
| `SESSION_KEY` | the same value as the standby |

### At build time

`PH_STANDBY=<vercel url> node build.mjs` — the address travels inside the app bundle, so a phone
that has never seen it still knows where to go the first time the primary refuses. Without it the
phone learns the address from `/api/ping` on the first successful request.

## 4. The limit of this design — read this before promising anything

**The standby covers the Workers request allowance only.** The 100,000 requests/day are counted per
account, which is why a second worker on the same account does not help and why this standby runs
elsewhere.

**D1's own limits are shared**, because there is one database:

- 5,000,000 rows read/day and 100,000 rows written/day are the *same* allowance for the worker and
  for the standby. When D1 says no, both say no.
- The client therefore does **not** fail over on a `code:"quota"` answer: it backs off for the
  `retryAfter` in the answer and keeps working from the phone's own copy. It fails over on
  everything else — a 5xx, a timeout, the edge refusing because the day's requests are gone.

What actually keeps D1 inside its allowance: polling from the last known message (`since` + `limit`),
the long poll instead of a timer, the indexes on every filtered column, and the governor slowing the
client down before the wall.

## 5. How to measure

```bash
node test/limits.test.mjs                      # statements and bytes per request, on real SQLite
PH_API=/path/to/old/api.js node test/limits.test.mjs   # the same numbers for another build
curl -H "x-key: $ADMIN_KEY" https://<worker>/api/diag/kdf   # PBKDF2 ms on the edge that is serving
```

`KDF_ITER` is 50,000 (≈5.7 ms in WebCrypto; 100,000 ≈11.7 ms, over the free plan's 10 ms CPU).
If `/api/diag/kdf` reports more than about 8 ms on the edge, lower it to 30,000 — one line.

Today's usage, straight from the database:

```sql
SELECT day, req, stmt, a70, a90, datetime(updated_at/1000,'unixepoch') FROM usage_day ORDER BY day DESC LIMIT 7;
```

## 6. Rollout order

1. Deploy the worker (new `src/api.js`) — it runs exactly as before until the standby exists.
2. Set `SESSION_KEY` and `STANDBY_URL` on the worker.
3. Deploy the standby to Vercel with the variables above; open `<standby>/api/ping` and check it
   answers with the same build and `alt`.
4. Rebuild the app with `PH_STANDBY` and deploy.
5. Watch `usage_day` for a day; confirm the client obeys `retryAfter` in the logs of a limited run.
