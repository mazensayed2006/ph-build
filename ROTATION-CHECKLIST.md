# Before any key rotation

Written 30/12 from production, after the ADMIN_KEY rotation at 15:27 raised the question "did any
name stop being readable". The answer that day was no - and this file is what has to be true for the
answer to stay no.

## 1. Every alias row carries a sealed name, not only an HMAC

`GET /api/admin/name-seal` must report `aliases_without_name: 0` before a rotation starts.

What it said on 30/12 (run 52800540027):

    users 8, unsealed 0, display_plain 0, aliases 1, aliases_unsealed 0,
    aliases_without_name 1, alias_rows_without_name [{user_id, created_at, kind: "hmac_only"}]

That one row has no sealed name, so `POST /api/admin/name-reseal` cannot move it under a new write
key - it reports it as `alias_unrecoverable` and leaves it tied to whatever key hashed it. As long as
the read key still holds that value the name still matches and nobody else can take it; the day the
read key changes, the name reads as free and another account can register it.

The repair, before the rotation and never after: rewrite the row with the name in plaintext
(`username` = the name, `name_hmac` = NULL, `name_enc` = ''), let the backfill seal it, then confirm
`aliases_without_name` is 0 again.

## 2. The owner pin is written under the key that will still be the read key

Order, as the runbook says: rows, then pin (`POST /api/admin/owner` with the owner name), then
rotate. The reseal does not touch `cfg/owner`, and an admin route answering 200 does not prove the pin
matches - a stale pin only shows up when an owner route refuses.

## 3. The proof of the day

`POST /api/admin/name-reseal?dry=1` answering `write_key: NAME_KEY`, `resealed: 0` and
`skipped: <users>` is the evidence that the names already verify under the key that is in place. An
admin route answering 200 is not.
