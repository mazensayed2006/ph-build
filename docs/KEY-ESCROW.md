# One key, carried between phones

His decision (Telegram 250700063): the key that counts is the one a phone already has, and another
phone inherits it the way a passkey is inherited - not a key derived from a password.

## The scheme

```
this phone     identity pair (id.priv, id.pub) in the Keystore-wrapped blob
               └── AES-GCM with KEK = PBKDF2(password, "ph-kek-v1", 210_000, 32)
                   └── escrow blob  "1:<iv>:<ciphertext>"  ->  POST /api/key/escrow
another phone  GET /api/key/escrow -> AES-GCM open with the same KEK -> install the pair
               -> the same conversation key, because it is ECDH over the same pair
```

* `chat/KeyEscrow.kt` - wrap, install, and `settle()` (what a sign-in does).
* `POST /api/key/escrow {blob}` / `GET /api/key/escrow` - `src/api.js`, one value per account in the
  media store under `esc/<user>`. The worker holds bytes it cannot open: the password never travels
  with the blob and is not kept anywhere on the server.
* The conversation key itself does not change: it is still ECDH between the identity pair and the
  other phone's published half, so everything already sealed on the worker opens with the inherited
  key, and nothing had to be re-sealed.

## What a phone does at sign-in

1. If this install has **no** identity pair, read the escrow blob and install it (inherit).
2. Wrap this phone's pair and leave it on the worker (keep) - so the next phone inherits this one.

A phone that already has a pair keeps it and only republishes; it is the source, not a follower.
Both accounts on one phone share one blob and therefore one pair, which is what he asked for.

## Security, plainly

* Whoever knows the password can open the escrow blob and read every sealed message and file.
* The worker takes the password in the clear at `/api/login` and `/api/register`, so the operator of
  the worker can do the same. Secrecy against the server is given up by this scheme on purpose; what
  remains is secrecy against anyone without the password or the database.
* The escrow blob is the whole secret: password + blob = the key. Treat a copy of the blob as
  sensitive as the password itself.

## When the two accounts have different passwords

The escrow belongs to the account that owns the key, and only that account's password opens it. So
the other side takes it the other way round:

```
other phone   GET /api/key/escrow?peer=1        -> the owner's wrapped blob
              the owner's password, typed once   -> KEK -> open -> install the pair
              KeyPublish.ensure()                -> this account now publishes that pair's public half
```

Both phones then hold the same pair, so the conversation key (ECDH over it) is the same on both,
while each account keeps its own login password. The typed password is used for that one call and
nothing else: it is not written to preferences, not kept in a field, and the KEK derived from it is
not stored either - what stays is the key it opened. The row is "The other phone key" on the account
screen.
