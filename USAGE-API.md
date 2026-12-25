# `GET /api/usage`: how far the day has gone

One line for the dashboard, and the honest answer to "how close are we to the limit".

```
GET /api/usage          Authorization: Bearer <session>
200 {
  "used": 2369,
  "limit": 100000,
  "percent": 2.4,
  "resetsAt": 1797984000000,      // next UTC midnight, ms
  "resetsInSeconds": 53712,
  "level": "ok",                  // ok | half | high | critical
  "retryAfter": 0,                // what the client should wait before its next poll
  "requests": {"used": 2369, "limit": 100000},
  "reads":    {"used": 2710, "limit": 5000000},
  "writes":   {"used": null, "limit": 100000},
  "exact": false,
  "source": "ledger",
  "degraded": false
}
```

`401` without a session. The four fields the dashboard needs are `used`, `limit`, `percent`,
`resetsAt`; the rest is what makes them trustworthy.

## Where the number comes from

The worker already keeps this for its own governor (`api.js`, "the daily ledger and the governor"):

- `usage_day(day, req, stmt, …)` in D1, one row per **UTC** day, written by every isolate at most
  once a minute;
- this isolate's unflushed requests and statements added on top;
- `Q_LIMIT` = the Workers Free allowance the code was written against: **100,000 requests a day**,
  5,000,000 D1 rows read, 100,000 rows written.

So the answer costs one row read, at most once a minute, with no secret and no outbound call. It is
the same number the `x-ph-pct` header carries on every response.

## What it is not

- **Not Cloudflare's own counter.** A request the edge refused before the script ran is one we never
  counted, so `used` can read a little low and never high. `exact: false` and `source: "ledger"`
  say so.
- **Not rows written.** Nothing counts them; `writes.used` is `null` rather than a guess.
- **Not the whole account.** The bridge worker and the standby deployment count against the same
  Cloudflare allowance but keep their own ledgers. Two workers, two lines.

If an exact number is ever needed, the Cloudflare GraphQL analytics do have it
(`workersInvocationsAdaptive` by `scriptName`, `d1AnalyticsAdaptiveGroups`,
`kvOperationsAdaptiveGroups`) and it needs an API token with Account Analytics read. That is a
secret in the worker plus a network call plus a cache, for a number the ledger already approximates
to within a few percent. It is not in this endpoint.

## When the day is spent

`/api/usage` is handled in the router, before the governor's refusal and before the session lookup,
because at the cap the database itself refuses and this is the one answer that still has to arrive.
If the session cannot be read for that reason the reply is the in-memory count with
`"degraded": true` instead of a `401`; the percentage is already public on every response header, so
nothing new is disclosed.

`resetsAt` is the next UTC midnight, which is also when Cloudflare resets the allowance.

## Checked

`node build.mjs`, `node --check dist/worker.js`, and 14 checks against the built worker with a
stubbed database: the four fields and their arithmetic, `used` coming from the ledger row, `resetsAt`
being the next UTC midnight and within a day, no phone number anywhere in the body, the read and
write allowances labelled, `exact:false`/`source:ledger`, the governor's `x-ph-pct` header still
stamped, `401` for no session and for a bad one, the count growing by the requests made rather than
by a second ledger read, `/api/me` answering `503` at the cap, and `/api/usage` still answering.
