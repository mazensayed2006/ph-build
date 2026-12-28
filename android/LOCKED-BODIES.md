# Locked bodies: a message that will not open is waiting, not lost

OURS. The design and the migration of the fix for "this message can't be opened on this phone".

## What was wrong

`SignalStoreChatStore.bodyForDisplay` opened a sealed body **when it was written**, and on failure it
put a sentence into the row's `body` column. That column is the only place the words ever went: the
envelope was not kept anywhere, and every later sync saw the row as a duplicate and never looked at
it again. So a message that arrived while the two phones disagreed about keys was permanent damage,
and the sentence was the only trace of it.

The worker never had this problem. It still holds `messages.body` exactly as it was uploaded, so the
envelope of every one of those messages is still there to be fetched.

## The shape of the fix

- `SealedBodyStore` (`chat/SealedBodyStore.kt`) keeps the envelope, keyed by the Worker's message id.
  It is our own SQLite database (`sealed-bodies.db`); their `message` table is not touched, no column
  is added, and there is no schema migration on their side.
- The row's `body` column holds what the conversation draws: the words when they open, a sentence
  that says it is waiting when they do not.
- `SealedBodyRetry` (`chat/SealedBodyRetry.kt`) tries the waiting envelopes again whenever a key
  could have moved, and rewrites the row when one opens.

Four states:

| state | meaning | retried |
| --- | --- | --- |
| `PENDING` | sealed, not opened yet: no key, or the key this phone has does not open it | yes |
| `OPENED` | opened; the words are in their column | no |
| `LEGACY` | the page's own envelopes (`E2:` ratchet, `E1:` passphrase key). Their key lived in the page | no |
| `GONE` | the worker no longer holds it, so there is nothing left to open | no |

## When it tries again

- **The identity pair is installed or replaced** - `KeyEscrow.installPair`, which is a sign-in with a
  password, a restore, or a second account. It asks the worker for the other phone's key too, because
  a re-pairing on that side moves it.
- **This phone publishes its key** - `KeyPublish.publish`.
- **The other phone's published key changed** - one `GET /api/keys`, made only when something is
  waiting, compared with the last value this phone derived from.
- **The worker hands the same message to the store again** - the duplicate branch of `write`.
- **A read** - `messages()` tries a waiting body again, so a seed or a restore never records a
  sentence that has since become readable.

All of it runs on one thread of its own (`sealed-retry`), never on the main thread, and never twice at
once.

## The rows the old build already wrote

`SealedBodyRetry.repairNow` pages the worker from the oldest locked row to the newest, and for every
row this phone stored as a sentence it keeps the envelope again and tries it. It runs once per install
on its own, rate limited to one attempt per ten minutes when it cannot run (no session, no network),
and it is asked for again whenever a read finds a locked row with no envelope.

A row the worker no longer holds is marked `GONE` and its sentence becomes
`chat_body_locked_gone`, which says the original is gone instead of promising a retry that cannot
come. That only happens when the page ran to the end of the range it asked for.

## What the user sees

The four sentences, in `res/values/strings_chat_status.xml` and its Arabic pair:

- `chat_body_locked_key` - "Locked for now - its key has not arrived yet"
- `chat_body_locked_wrong` - "Locked for now - the key on this phone does not open it"
- `chat_body_locked_legacy` - "This message was sealed with the old version's key, which this app
  does not have"
- `chat_body_locked_gone` - "This message can't be opened - the original is no longer on the server"

`chat_body_locked` keeps its exact old wording: rows on the phone carry it verbatim and the repair
pass finds them by it.

## Trace marks

`body.locked` (one line to the worker's diag table, with the reason), `sealed.retry.opened`,
`sealed.retry.peer-key`, `sealed.retry.error`, `sealed.repair.done`, `sealed.repair.offline`,
`sync.body.retry-opened`.

## What this does not do

It does not change any key, any derivation, or any envelope format. One conversation key still seals
every body and every file, and the caption of a media message is still sent in the clear. Those are
the next phases: a key per message, a ratchet, and the recovery code becoming the real key.
