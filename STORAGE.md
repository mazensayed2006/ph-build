# The media bucket: B2, R2, or KV

`api.js` already had one door to the store: `bucketFor` asks which bucket holds a key, and the fifty
call sites go through `mStoreGet` / `mStorePut` / `mStoreDelete` / `mStoreRead`, all of which keep
KV as the fallback. This change adds a third backend to that door: **Backblaze B2** over its
S3-compatible API (10 GB free, no card, private bucket), preferred when it is configured.

Nothing else in the store moved. The piece splitting for files bigger than one KV value, the
read-through migration in `mStoreGetMeta`, the 200 MB ceiling and the KV fallback are the code that
was already there.

## Which backend answers

| in order | condition | backend |
|---|---|---|
| 1 | the four `B2_*` variables are set | B2 over S3 |
| 2 | `MEDIA_BUCKET` (the R2 binding) is bound | R2 |
| 3 | neither | KV |

Only `m/`, `p/` and `dl/` are ever asked about (`B2_PREFIXES`, the same three the R2 path used).
Everything else - `cfg/*`, `idk/`, `pb/`, `cap/`, `ver/`, `rs/`, `rec/`, `bak/` - stays on KV,
because the salt both phones derive their key from, the identity key and its bundle, and the
worker's own flags must not appear to vanish when a backend changes.

`bucketFor` returns an object with the three methods the R2 binding has (`get`, `put`, `delete`), and
`get` answers the same shape (`text()`, `arrayBuffer()`, `httpMetadata.contentType`). That is the
whole adapter: no caller above it knows which backend answered.

## Switching

Four variables, none of them in the repo:

| variable | value | kind |
|---|---|---|
| `B2_KEY_ID` | the application key id | secret |
| `B2_APP_KEY` | the application key | secret |
| `B2_BUCKET` | the private bucket's name | plain |
| `B2_ENDPOINT` | `https://s3.<region>.backblazeb2.com`, for example `https://s3.us-west-004.backblazeb2.com` | plain |

`make_meta.mjs` reads them from `.secrets/b2.json` (`{keyId, appKey, bucket, endpoint}`) and binds
them when that file exists. Without it nothing is bound and the worker keeps R2 or KV exactly as
before, so a deploy from a machine that has never seen the keys changes no behaviour.

The region is the endpoint's second label (`s3.us-west-004.backblazeb2.com` -> `us-west-004`); it
is not a fifth variable to keep in sync.

Rolling back is deleting the four variables and redeploying. A file written to B2 during the window
stays readable only while B2 is configured: the KV fallback behind the door is for files that were
already on KV, not a mirror.

## What happens to what is already stored

Read-through, exactly as before: a key that the bucket answers 404 for is read from KV, and
`mStoreGetMeta` copies it into the bucket once so the next read is a hit. A bucket that refuses a
write falls through to KV rather than losing the file. So turning B2 on does not need a migration
job, a copy step or downtime.

Two consequences worth knowing:

- An object deleted after the switch is deleted from the bucket it lives in. Anything still only on
  KV is deleted from KV by the same call, because `mStoreDelete` always reaches KV too.
- Nothing moves on its own beyond that copy-on-read. If KV is ever emptied, the files that were
  never read again go with it.

## Ciphertext in, ciphertext out

Nothing in `store.js` looks inside a value. The page seals a file before it uploads it
(`ratchetSeal` in `src/app.js`), so every object is already ciphertext and is stored as the bytes
that arrived. `content-type` is carried as `x-amz-meta-ct` so a download can hand it back; the bytes
are never inspected, re-encoded or rewritten. The bucket stays private: the only reader is the
worker, with the application key.

## How the signature was checked

The signer (`s3Sign`) is split out of the request so it can be tested without a network. Against
AWS's published SigV4 example (GET `/test.txt` on `examplebucket`, `range: bytes=0-9`,
`20130524T000000Z`, region `us-east-1`) it produces
`f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41`, the signature that example
documents, and an independent implementation of the same canonical request in Python agrees. That is
the part that would otherwise fail silently as a 403 at runtime.

Also checked locally, with a stubbed `fetch` and a stubbed R2/KV:

- the SigV4 vector above: match;
- `bucketFor` answers B2 when the four variables are set, R2 when only `MEDIA_BUCKET` is bound,
  `null` for `cfg/...` and for an environment with neither;
- `put` reaches B2 path-style with `x-amz-meta-ct`; `get` hands back that content type plus `text()`
  and `arrayBuffer()`; a 404 answers `null`; `delete` reaches B2 and treats 404 as success;
- key encoding: `! ' ( ) *` are percent-encoded, as S3's canonical URI requires;
- `node build.mjs` produces `dist/worker.js` and `node --check` parses it.

Not checked here: a real round trip against a bucket. That needs the keys, and it is the one step
only the machine holding `.secrets/b2.json` can do.
