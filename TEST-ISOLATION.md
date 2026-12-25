# Testing without touching the real accounts

A test account has to exist somewhere. Two things decide whether that "somewhere" can hurt the
real ones: which database the rows land in, and whether anything in the code is willing to delete
them afterwards. This file covers both, and the route that does the deleting.

## The account cap is a deploy variable

`accountCap(env)` reads `MAX_ACCOUNTS` and falls back to 2. Raising it for one deployment is an
argument, not a source change:

```
node make_meta.mjs <account-id> <d1-id> <kv-id> 4
```

`make_meta.mjs` binds `MAX_ACCOUNTS=4` (and, with it, `ALLOW_EXPORT=1`, so a test deployment can
take a copy before a wipe). A deployment that names no cap keeps its two.

## Test accounts are named `test_...`

The purge route below selects accounts with exactly one condition:

```sql
SELECT id, username FROM users WHERE substr(lower(username), 1, 5) = 'test_'
```

Every delete after it is by the ids that select returned. There is no other selector and no way to
name an account on the command line, so the prefix is the safety property: a real account cannot be
deleted by this route even if the caller asks for it by name.

## `POST /api/admin/purge-test`

Three locks, all required:

| lock | value | without it |
| --- | --- | --- |
| `TEST_MODE` binding | `1` (bound only by `TEST_DEPLOY=1`, i.e. `push-test.sh`) | `403 not a test deployment` |
| `x-key` header | the deployment's `ADMIN_KEY` | `403 forbidden` |
| body | `{"confirm":"PURGE-TEST"}` | `400 confirm required` |

`{"dryRun":true}` lists the accounts it would delete and touches nothing.

It deletes, for the selected accounts: their messages and everything keyed to them
(`reactions`, `poll_picks`, `poll_votes`, `msg_hidden`, `attach_index`, `link_index`), then
`sessions`, `devices`, `passkeys`, `push_subs`, `username_alias`, and the `users` row itself. It
removes the media files those messages point at, and the per-account objects under `idk/`, `pb/`,
`cap/`, `ver/` and `rs/`. It answers with what it deleted, per table.

Run it:

```bash
KEY="$(cat .secrets/admin.txt)"
HOST=https://phone-health-test.studentmailmail28.workers.dev

# 1. look first: the names it would delete, and nothing else
curl -s -X POST "$HOST/api/admin/purge-test" -H "x-key: $KEY" \
  -H 'content-type: application/json' -d '{"confirm":"PURGE-TEST","dryRun":true}'
# {"ok":true,"dryRun":true,"wouldDelete":["test_1","test_2"],"users":2}

# 2. then for real
curl -s -X POST "$HOST/api/admin/purge-test" -H "x-key: $KEY" \
  -H 'content-type: application/json' -d '{"confirm":"PURGE-TEST"}'
# {"ok":true,"deleted":["test_1","test_2"],"users":2,"messages":12,"media":3,"rows":{...}}
```

## Two ways to isolate, and what each one buys

**A. Its own deployment on its own database (real isolation).**
Create a D1 database and a KV namespace, then:

```bash
./push-test.sh <d1-id> <kv-id>     # deploys phone-health-test, cap 4, TEST_MODE on
```

The new database starts empty and the worker builds its own schema on the first request. Nothing a
test account does can reach the real rows, because they are in a different database. The deploy
token in the vault carries Workers Scripts:Edit but not D1:Edit or Workers KV Storage:Edit, so the
two ids have to come from the dashboard (or from a token that has those permissions).

Delete it when the test is over: the script, the D1 database, and the KV namespace, all by name in
the dashboard.

**B. The same deployment with the `test_` prefix (cleanup, not isolation).**
The test accounts live next to the real ones for the length of the test, and the purge route removes
them afterwards. Only use this when nothing else is in that database, or when the accounts are
throwaway on a deployment you are about to replace anyway. This is what the production worker
supports today; it does not have `TEST_MODE`, so the purge route there answers 403 by design.

## What the worker never does

No phone number is written into any answer, log or error from this route, or from any other: the
numbers live in the session, and the responses name accounts by username only.
