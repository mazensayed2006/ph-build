# RECOVERY-DESIGN.md

**What this is.** New-device key recovery for the native build: how a phone that is lost, wiped or
replaced gets its account, its messages and its media back, without the server ever being able to
open anything. Written on branch `feat/recovery` off `wire/stack`.

**The decision it implements** (Mazen, Dec 22, messages 1797922869577, 1797923066338 and
1797923098576):

1. **Zero knowledge.** The server stores a sealed blob and cannot open it. No copy of the recovery
   code in the Instinct vault, no escrow the server can reach.
2. **Passkey first.** A WebAuthn passkey with the PRF extension, kept in Google Password Manager, is
   the everyday unlock. The 32 bytes the PRF returns, run through HKDF, are the key. A new phone
   signs into the same Google account, the passkey syncs, the same bytes come back, the keys return.
   The old phone is not needed.
3. **Written code second.** A 24-word code, kept on paper, seals a second copy of the same material.
   It is what survives losing the Google account itself.
4. **The owner controls the peers.** The owner's account seals the peer's material a second time,
   under a key only the owner's material holds. The owner can re-provision a peer's device remotely
   with an 8-character code that lives an hour and works once. He accepted the consequence: the owner
   can reach the peer's messages.

---

## 1. What is sealed

One blob per account, `RecoveryMaterial` (`glue/.../recovery/RecoveryMaterial.kt`):

| Field | Why losing it hurts |
|---|---|
| `aciIdentityPublic` / `aciIdentityPrivate` | the account's face to the network; without it a restore is a new account |
| `pniIdentityPublic` / `pniIdentityPrivate` | the phone-number identity, used for sealing to the number |
| `aci`, `pni`, `e164` | which account this is; also the AAD that binds the envelope to it |
| `servicePassword` | what the bridge worker authenticates with |
| `deviceId`, `registrationId`, `pniRegistrationId` | the device row and prekey ids the server knows |
| `profileKey` | avatar and profile, and the profile's shared secret |
| `accountEntropyPool` | what Signal's backup layer keys on; 64 alphanumeric characters, checked on parse |
| `historyKey` | seals the local history snapshot |
| `dbSecret` | the SQLCipher passphrase of the local store |
| `escrowKey` | seals peers' material for the owner; never leaves the owner's blob |

**Media is not a separate escrow.** An attachment is sealed under a key that travels inside the
message record, and the message is sealed under the conversation key, which is derived from
`aciIdentityPrivate` (`RecoveryMaterial.conversationKey`). Restore the identity and the media opens
with it.

## 2. The envelope

Binary, canonical, and every byte above the ciphertext is GCM additional data
(`glue/.../recovery/RecoveryEnvelope.kt`):

```
"PHRB" | version u8 | suite u8 | purpose u8 | flags u8
aci        u16 + UTF-8
salt       u8 + bytes (16)
nonce      u8 + bytes (12)
params     u8 + bytes   (PBKDF2 iteration count, 4 bytes; empty for the passkey suite)
expiresAt  u64          (0 = never)
codeId     u16 + UTF-8  (temporary codes only)
ciphertext u32 + AES-256-GCM output (tag appended)
```

Suites: `PAPER_CODE` (1), `PASSKEY_PRF` (2), `TEMP_CODE` (3), `OWNER_ESCROW` (4).
Purposes: `SELF` (1), `OWNER_ESCROW` (2), `TEMP_PROVISION` (3).

Because the header is authenticated, nobody can present the passkey envelope as a written-code
envelope, extend a temporary code's expiry, or move an envelope to another account: the open fails.

## 3. Key derivation

| Secret | Stretch | Then |
|---|---|---|
| Passkey PRF output (32 B) | none | HKDF-SHA256, salt = envelope salt, info = `ph/recovery/v1/passkey\|{aci}` |
| Written code (24 words, 256-bit) | PBKDF2-HMAC-SHA256, 600,000 iterations | HKDF-SHA256, salt = envelope salt, info = `ph/recovery/v1/paper\|{aci}` |
| Temporary code (8 chars, 40-bit) | PBKDF2-HMAC-SHA256, 600,000 iterations | HKDF-SHA256, salt = envelope salt, info = `ph/recovery/v1/temp\|{aci}` |
| Owner over a peer | none | HKDF-SHA256, salt = envelope salt, info = `ph/recovery/v1/owner\|{peerAci}` |

The iteration count lives in the envelope, so raising it later does not strand existing envelopes.

**A hand-written scrypt was tried first and is not shipped.** It failed the RFC 7914 vectors, so it
was removed rather than debugged into production. What ships is the platform's own PBKDF2. Argon2id
remains the better function and replaces one call (`RecoveryKdf.stretchCode`) the day the build is
allowed a native library; the envelope format already carries the parameters to distinguish them.

**The PRF evaluation salt is fixed** (`RecoveryUnlock.prfEvalSalt() = SHA-256("phone-health/recovery/v1")`).
It must never be random per device: the PRF output is a function of (credential, salt), so a new salt
would silently return different bytes and the envelope would never open again.

## 4. The server contract

The worker keeps one row per (account, purpose, suite). It stores the envelope as an opaque base64
blob and never parses the inside.

| Verb | Path | Body / answer |
|---|---|---|
| `PUT` | `/v1/recovery/envelope` | `{e164, aci, purpose, suite, envelope}`; auth: the account password. `200 {stored:true}` |
| `GET` | `/v1/recovery/envelope?e164=&purpose=` | `{envelopes:[{purpose,suite,envelope,expiresAt}]}`; auth: a **verified registration session** for that number, not a password (a new phone has no password yet) |
| `POST` | `/v1/recovery/temp/fetch` | `{e164}`; auth: a verified session. `200 {aci, envelope}` or `204`; does **not** burn |
| `POST` | `/v1/recovery/temp/burn` | `{codeId}`; auth: a verified session. `200`, or `410` when already used |
| `DELETE` | `/v1/recovery/envelope?e164=&purpose=` | auth: the account password; `200 {deleted:n}` |

**Authentication, as the worker implements it** (`RecoveryHttpServer.kt` matches it exactly):

| Verb | Header |
|---|---|
| `PUT`, `DELETE` | `Authorization: Basic base64(aci:servicePassword)` |
| `GET`, `POST /v1/recovery/temp/fetch`, `POST /v1/recovery/temp/burn` | `Authorization: Bearer <verified session id>` |

A new phone has no password yet, which is why the reads are session-bound and the writes are
password-bound.

**Worker limits**, mirrored on the device before the request goes out: 8 KiB per envelope, 1 MiB per
snapshot, 5 reads per number per hour (`429` with `Retry-After`). The client turns `429` into
`RecoveryRateLimited`, `413` into `RecoveryTooLarge`, and refuses an oversized snapshot locally rather
than failing halfway through an upload.

Rules the worker must enforce, because the client cannot:

- a temporary envelope is handed out only before `expiresAt`, and `claim` burns the `codeId` so a
  second `claim` answers `410`;
- at most 5 `GET /v1/recovery/envelope` per number per hour (the blob is ciphertext, but a fetch
  still tells an attacker that a number is enrolled);
- a `PUT` for a suite that already exists replaces it, so re-enrolling is idempotent.

The blob is ~400 bytes; it fits the existing `bridge_*` table shape as a `TEXT` column plus
`(aci, purpose, suite)` as the key. **This branch does not touch `src/api.js` or `src/bridge.js`.**
The endpoint above is the contract the worker owner implements.

## 5. Restore on a fresh phone

1. Install, open, choose *I already have an account*.
2. Enter the phone number. The app runs the normal registration verification session (the bridge's
   `/v1/verification/session` flow) and keeps the verified session id.
3. `GET /v1/recovery/envelope?e164=…` with that session.
4. **Passkey path (default).** The app asks for the passkey with
   `prf.eval.first = base64url(prfEvalSalt())`, takes `results.first`, derives the key, opens the
   `PASSKEY_PRF` envelope. The passkey syncs through Google Password Manager, so a new phone with the
   same Google account gets the same credential and the same bytes. The old phone is not involved.
5. **Written-code path.** *I have my recovery code* → 24 words typed (or pasted). Same envelope
   shape, PBKDF2 instead of PRF. This is the path when the Google account is gone.
6. **Temporary-code path.** *I have a code from the owner* → 8 characters → `POST /v1/recovery/temp/claim`.
7. The material is written back into the store (`AccountValues`: aci, pni, e164, service password,
   device id, registration ids, identity keypairs, profile key, entropy pool; `dbSecret` opens the
   local store; `historyKey` opens the history snapshot), prekeys are re-uploaded, and the app opens
   normally.

Nothing in this path blocks the app: a phone with no passkey and no code still registers fresh (the
old behaviour) and simply starts without history. That is the "does not freeze" requirement.

## 6. The owner re-provisioning a peer

1. The peer's device was set up by the owner, so the owner's device sealed the peer's material at
   setup time (`ownerSealPeer`, suite `OWNER_ESCROW`).
2. Later the owner opens his own app (passkey or written code), which restores his material,
   including `escrowKey`.
3. *Peer devices → Re-provision* → the owner's phone opens the peer's escrow envelope, generates an
   8-character Crockford code, re-seals the material under it (`TEMP_CODE`, expiry now + 3600 s, a
   fresh `codeId`) and uploads it. **The server cannot mint this code: it never has the material.**
4. The owner sends the code over WhatsApp. The peer installs, chooses *I have a code*, types it, and
   the account opens with chat and media.
5. The code dies after one claim or after the hour, whichever comes first.

## 6.5 History: what makes a restore feel like a restore

Identity alone brings the account back and lets the new phone read everything sent after it arrives.
The conversation before it exists only on the old phone, so the old phone keeps a copy
(`glue/.../recovery/RecoveryHistory.kt`):

- **Every stored message is appended** to the snapshot, and a background job calls `maybeFlush` on a
  timer (60 s in the default). Nothing waits for the screen or for a backup button.
- **Two layers of sealing.** The snapshot is sealed with `historyKey` (AES-256-GCM, AAD =
  `ph/history/v1|aci|seq`), and inside it each body is sealed with the conversation key and each
  attachment key rides inside its message. So a snapshot on the server is useless without the restored
  identity, and the media path is genuinely "the key derives from the conversation".
- **Compressed before it is sealed.** The snapshot is deflated, then encrypted, so the server still
  sees noise and the worker's 1 MiB cap goes a long way: **2000 messages with an attachment each seal
  to 378 KiB**, measured by the test.
- **Full snapshot per flush, not a delta.** Fine at the measured size; the version byte is where a
  delta format starts if a conversation ever outgrows the cap.
- **The worker keeps the newest two** snapshots per account, so a torn upload never costs the history;
  the restore path walks them newest first and takes the first that opens.
- **Attachments carry no key of their own.** Every file is sealed with the conversation key and only
  the nonce differs per file, so the snapshot keeps `(id, mime, size, alg, iv, plainSize)` — the nonce
  is what a restored phone needs and what it cannot invent. The bytes stay in object storage by id.
- **Deletions stick.** `HistorySync.remove(id)` drops the message and records its id; snapshots carry
  those ids, and the restore path unions them across every readable snapshot, so a deleted message
  cannot come back even when the restore falls back to an older snapshot.

Endpoints this adds to §4:

| Verb | Path | Body / answer |
|---|---|---|
| `PUT` | `/v1/recovery/history` | `{aci, seq, blob}`; auth: the account password. `200 {stored:true}` |
| `GET` | `/v1/recovery/history?aci=` | `{snapshots:[{seq,blob}]}` newest first, at most two; auth: a verified registration session |

Retention: two snapshots, no expiry. They are ciphertext, and the only thing they reveal is that an
account has history.

## 7. Revoking a device

`DELETE /v1/devices/{id}` plus a password rotation on the account is the whole mechanism: the revoked
device's Basic auth stops working, the queue stops serving it envelopes, and new messages are sealed
to the remaining device ids only. Because the identity keypair is unchanged, the owner does not have
to re-provision the other devices. This is a bridge endpoint, so it is **contract only in this
branch** (see §9).

## 8. The passkey, in the app

`RecoveryPasskey.kt` is the Android half, and it encodes three rules from the decision:

- **Always on-device.** The hybrid/QR path returns different bytes from the local path, so every PRF
  call here is a local `CredentialManager` call. A credential that can only be reached through a
  cross-device flow is refused rather than used.
- **Google Password Manager, not a Chrome profile.** The creation request asks for a passkey in the
  password manager; when the system offers to save it to the browser profile instead, the app refuses
  and explains where to save it. The Chrome profile does not implement PRF at all, so a passkey saved
  there would look fine and then return no bytes.
- **If Credential Manager cannot deliver PRF in-app**, the flow opens a Custom Tab once, completes the
  passkey there, returns to the app with the derived key, and never repeats it. The code detects the
  missing `prf` result and takes that path automatically.

That last point is the one thing this branch could not verify on a device: it is written to fall back,
not assumed to work. It needs one run on the real phone.

### The shape the store and the attachments layer hand over

```kotlin
HistoryAttachment(id: String, mime: String, size: Long, alg: String, iv: String, plainSize: Long)
HistoryRecord.create(material, id, peer, timestamp, outgoing, body, attachments: List<HistoryAttachment>, random)
```

`iv` is base64url, `alg` is `AES-256-GCM/conv`, `size` is the stored ciphertext size and `plainSize`
the original. Nothing per-file is secret: the key is the conversation key, which comes back with the
identity.

## 9. What the test proved, and what it did not

`glue/.../recovery/RecoverySelfTest.kt` is a JVM `main`, compiled with `kotlinc` 2.0.21 and run here.
62 checks, all passing, in ~2 s:

```
PBKDF2 is PBKDF2 (vectors computed with Python's hashlib)    3/3
HKDF is HKDF (RFC 5869 test case 1)                          1/1
the written code (24 words, checksum, messy typing)          4/4
the material the store hands over (pool shape, codec)        3/3
the install path end to end, store-shaped material           5/5
the temporary code (alphabet, O->0, dashes)                  3/3
device A enrols, is wiped, comes back from the passkey alone 8/8
the same device comes back from the paper code alone         2/2   (117 ms for 600k PBKDF2)
a wrong passkey opens nothing                                1/1
the owner re-provisions a peer from far away                 6/6
history comes back on a new device                           6/6
the snapshot is written on a timer, not on demand            3/3
a deleted message stays deleted                              3/3
the client speaks the worker's auth, and its limits          8/8
size: envelope 528 B, 2000 messages 378 KiB sealed           4/4
an envelope cannot be re-labelled                            1/1
```

The flow that matters, in the order it ran: device A enrols with a passkey and a written code; its
material, a sealed message and a 4 KiB sealed attachment exist; `deviceA = null` (the wipe); device B
calls `restoreWithPasskey` with only the 32-byte PRF output; the identity fingerprint matches, the
conversation key re-derives, the message decrypts to the original Arabic text, and the attachment key
carried in that message decrypts the 4 KiB back byte for byte. The same runs again with only the 24
words.

The history run, in order: device A stores two messages, one of them with a 2 KiB attachment whose
key rides inside the message, and the attachment ciphertext sits in an object store by id; the
snapshot reaches the server; a stranger account's key cannot open it; `device = null`; device B
restores from the passkey alone; both message ids come back in order, the Arabic text decrypts, the
attachment key comes back inside the message, and the media decrypts out of object storage byte for
byte. A second run shows the timer: nothing is uploaded at append time or at 59 s, and the snapshot
lands at 60 s.

**What it did not prove.** No Android build here (no SDK, no Gradle): the recovery package compiles and
runs on a plain JVM 11, but the four Android files have not been compiled by anything, and the first
`gradle assembleDebug` is their first real check. The PRF path is proven with a 32-byte
value standing in for the PRF output, not with a real passkey on a real phone. The worker endpoints
in §4 do not exist yet, so the flows ran against `InMemoryRecoveryServer`, which enforces the same
expiry and single-use rules. The message and attachment in the test are the app's shape (conversation
key over the message, attachment key inside it), not the app's real `AttachmentSeal` types.

## 10. Files

| File | What it is |
|---|---|
| `glue/.../recovery/RecoveryMaterial.kt` | the sealed blob and its codec |
| `glue/.../recovery/RecoveryEnvelope.kt` | the envelope, seal and open, suites and purposes |
| `glue/.../recovery/RecoveryKdf.kt` | HKDF-SHA256 and the PBKDF2 stretch |
| `glue/.../recovery/RecoveryUnlock.kt` | secret -> key, for all four suites |
| `glue/.../recovery/RecoveryCodes.kt` | the 24-word code and the 8-character code |
| `glue/.../recovery/RecoveryWords.kt` | the 2048-word list, generated from `src/wordlist.js` |
| `glue/.../recovery/RecoveryService.kt` | enrol, restore, owner escrow, temporary codes, server interface |
| `glue/.../recovery/RecoveryHistory.kt` | the sealed history snapshot, the writer job and the restore path |
| `glue/.../recovery/RecoveryHttpServer.kt` | the worker client: Basic vs Bearer, limits, 429/413 handling |
| `glue/.../recovery/RecoverySelfTest.kt` | the proof above |
| `glue/.../recovery/RecoveryPasskey.kt` | the passkey half (Credential Manager, PRF, Custom Tab fallback) |
| `glue/.../recovery/RecoveryLocalKeys.kt` | `historyKey`, `escrowKey`, `dbSecret`, sealed by an Android Keystore key |
| `glue/.../recovery/RecoveryStoreBridge.kt` | reads and writes `AccountValues` |
| `glue/.../recovery/RecoveryInstaller.kt` | the entry point: enroll at registration, restore on a new phone |

All fourteen files are in `glue/`, which is in both `java.srcDirs` and `kotlin.srcDirs`, so they are
part of the app module: nothing has to be added to `build.gradle`. The four Android files are the only
ones that touch Android APIs; the rest is plain JVM and is what the self-test compiles.

Run the proof:

```
cd android/glue/org/thoughtcrime/securesms/recovery
kotlinc -include-runtime -d /tmp/recovery.jar $(ls *.kt | grep -v -E 'RecoveryPasskey|RecoveryLocalKeys|RecoveryStoreBridge|RecoveryInstaller')
java -jar /tmp/recovery.jar
```

The four Android files are excluded because they import `android.*` and `androidx.credentials`. They
are compiled by the app module, not by the JVM.

## 11. Open items

1. The six endpoints in §4 are the worker's (`feat/recovery-api`, `0abdbc6b`); the client in
   `RecoveryHttpServer.kt` matches its auth shapes and limits and was tested against a local server,
   not against the deployed worker.
2. One run on the real phone to settle whether Android Credential Manager returns PRF in-app, or the
   Custom Tab path is the one that ships.
3. History is wired: `SignalStoreChatStore` appends on every stored message, `HistoryFlushJob` flushes
   every 60 s, and `RecoveryInstaller` calls `RecoveryHistoryWiring.installFor(...)` after enrol and
   after each restore. Media reaches the snapshot through `SealIndexHistoryMedia(AttachmentSealIndex)`.
4. The store now exposes `setProfileKey(ByteArray)` (must run after the account row is written) and
   `restoreAccountEntropyPoolFromBackup(String)`; `RecoveryStoreBridge.write` calls them in that order.
   The pool is 64 alphanumeric characters, not hex, and the material validates the shape on parse.
4. Revoke (§7) is contract only.
