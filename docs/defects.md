# Phone Health - defect register

One list for the whole app. The rule from the user (25 Dec, 20:51): **an item is closed only when it
is verified on the emulator against a built APK.** A patch that exists is not closed. A fix that is in
a build he has not installed is not closed either - it is "in code, unverified".

Last updated: 25 Dec 2026, 21:09 EET, by the build/gate agent.
Evidence for every line is either a run id, a commit, a patch file, or a dump in a run artifact.

## Counts

| state | count |
|---|---|
| closed, verified on the emulator | 0 |
| in code or deployed, waiting for a verified APK | 3 |
| patch ready, not applied to a build | 5 |
| open, no fix yet | 7 |
| blocked behind another item | 3 |
| not started (screen/button pass) | 1 |
| **app defects total** | **21** |
| infrastructure defects (not the app) | 7 |

## App defects

| # | defect | state | evidence / blocker |
|---|---|---|---|
| 0 | **PRIORITY 1 (after a launch crash): a cleared PIN still locks the app.** The server half is DONE: sign-in responses now carry `hasPin` (live, stamp 1798225414975, `test/login-has-pin.test.mjs`, 11 assertions). Fix in code: `9759ae36` (sessions track) - in `integ/night` `cf528f83`. A duplicate fix `6afdfb46` (pairing track, `fix/pin-cleared-lock`) was stood down by Main; do not re-port it. **Evidence corrected 21:08:** on run 51831563724 the lock WAS passed - `a-logcat.txt` shows PinActivity at 18:51:21 and ConversationHostActivity at 18:51:54, ending on "The chat is closed" - so that run failed on #12, not on the lock. On 51831563724/51833305048 the lock did not let go. If a gate run ends on "The chat is closed" again, chase #12, not the PIN. On a fresh install with the account PIN cleared server-side (`{"ok":true,"hasPin":false}` for both accounts), the app still shows its local "Device lock / Enter your PIN" screen and never reaches the chat | open, app-side | proved by the verifier on runs 51831563724 / 51833305048: three attempts, same screen, both emulators. A person installing the app can be locked out by a local PIN they cleared. Owner: the sessions track. Done = with `hasPin:false` from the server, the local lock accepts the typed digits and the chat opens; and clearing the PIN server-side unlocks an install that had one |
| 1 | Notification arrives, the message is not in the chat | patch ready | `0eddcbdf` (fix/pair-mismatch-screen). Needs the author's rebase onto `stage/stage0`: 3 of 4 files conflict there |
| 2 | Wallpaper crash `ChatWallpaperViewModel.refreshChatColors:40` from `saveWallpaper$lambda$0` on a SerialExecutor thread | in code, unverified | fixed by `d3b74e33` (setValue -> postValue), which IS in build 10's tree (blob 87ac01f7) and is NOT in build 6, the build he has. He must install build 10 |
| 3 | Wallpaper preview shows a blank picture and says nothing | patch ready | branch `queue/wallpaper-preview-says-why` `200dd9b0` on phone-health (applied clean onto `e05eba0f`) |
| 4 | `POST /api/keys` refused a key it accepted before ("Http 400 bad key") | in code, deployed, partly verified | worker fix deployed by the server agent; app side: gate check `0b` PASSES (88 chars / 65 bytes / 0x04 read back as the peer) on the x86_64 build of `34e3d77c` |
| 5 | Recovery/pairing code failed its own checksum at enrolment | patch ready | `stage1-05a` (one generator, BIP-39 checksum) + `stage1-05b` (failure visible in both languages); both apply clean on `stage/stage0`, base hashes match |
| 6 | Recovery envelope cannot be stored: `PUT /v1/recovery/envelope` answers 401 without a bridge row | open - DECISION: change the WORKER, not the app | the worker is ours: teach `PUT /v1/recovery/envelope` to accept the Basic `aci:servicePassword` the app already sends (or add the bridge-row lookup it wants). Changing the app's caller would mean shipping a new auth shape for a route that only the worker can verify, and the app is the side that is already right. Owning agent: the server agent; it takes #7 with it |
| 7 | Restore on a second device cannot work | blocked | blocked by #6: no envelope, no restore |
| 8 | Read ticks: the second tick never appears | patch ready | `d7d891f` (`isReadReceiptsEnabled` at store init). Not verified: the gate's tick check is blocked until the chat opens |
| 9 | Typing indicator never seen | open | never driven; the gate's check 7 is written and blocked on the chat opening |
| 10 | Chat takes ~98 s to open (`ui.fragment.start SLOW +98455ms`) | open | perf branch `bc7b21a9` is staged (job start measurement only - it measures, it does not fix) |
| 11 | Initialisers with no caller at startup | patch ready | `8b54ac30` (integration/chat) + `STARTUP-AUDIT.md`. Touches only BridgeIdentity.kt and the audit doc |
| 12 | The link flips to "revoked" / the app does not see a pair that exists server-side | open, CAUSE NAMED (worker, 25 Dec 20:57) | SAME DEFECT as #3 (pair mismatch). Cause: the pair route, when it replaces a pairing with `force`, nulls the previous partner's `peer_id` and never tells that account - so an account goes paired -> unpaired while doing nothing, which is the "revoked" line. Second half: `provision-pair` restores a pairing before the session is issued, so a `present` appears with no pairing call. **App-side consequences to fix:** "the link was revoked" must not be shown for a link someone else's pairing dropped; if the app cannot tell the difference, say so - the worker is adding a distinct result the app can display. **Reproduction for the verifier:** force-pair a third account onto one of the pair, then confirm the dropped account's app reports it correctly rather than as a revocation |
| 13 | Identity does not survive a sign-out (stage 0) | open, VERIFICATION GAP - no code change needed | `NativeSignOut.wipeLocal` calls `IdentityKey.keep(app)` before clearing preferences and the wrapped blob lives in `noBackupFilesDir/ph_ek.blob`, outside every preferences file, with nothing calling `Ek.clear()`. **The test was too weak:** `NativePeerProfileActivity.deriveSafetyNumber:425` is `SHA-256(peerId + ":" + username)` - the PEER's id and username, not this phone's key - so "same sixty digits" proves the link returned the same peer, not that the identity survived. `ci/stage0.sh` must compare this phone's own published public half (`IdentityKey.publicB64` / what `GET /api/keys` publishes for the account) before and after |
| 14 | A voice note records silence | open | never driven. The emulator microphone is synthetic, so a pass here proves the path, not the audio |
| 15 | Photo and video from the camera | open | never driven. The emulator camera is synthetic |
| 16 | Profile photo does not show on the peer's copy | open | never driven; the gate check is written |
| 17 | Wallpaper and chat colour do not survive a reopen without the crash | open | same root as #2; needs a verified APK |
| 18 | Media picker stores the file verbatim: no downscale, no crop, declares `image/webp` for whatever it is | open, deliberately | needs re-encoding with EXIF rotation; nobody should ship it unverified |
| 19 | Every button and screen in the build, one pass | not started | the feature gate covers 12 of them; the rest have never been opened |
| 20 | END-TO-END PASS, owned by the verifier - the release gate itself | not started | the app used like a person, start to finish: messages, media of every kind, a wallpaper from an image, a profile picture, every button and every branch. **A build that passes the item list but fails this pass does not ship.** The cases a test rarely does, and the ones he named: first install with no data, sign-in with a wrong password, an expired code, the app killed mid-send, airplane mode mid-send, a photo from the camera AND one from the gallery, a video long enough to need a thumbnail, switching accounts |

## Infrastructure defects (not the app)

| # | defect | state | evidence / blocker |
|---|---|---|---|
| I7 | `integration/chat @ 8b54ac3` does not compile | FIXED in `4fbe7e35`, not on that branch | `attach/ApiMediaTransport.kt:250` and `attach/AttachmentUploader.kt:177`, a nullable `code` passed to `why()`. Every branch cut from the integration line inherits it - **but a build-10 based branch does not**: `e05eba0f` already carries the `isNullOrEmpty` fix, so `integ/night` never had the break (verified by `git grep` and an empty cherry-pick). Expect non-zero `COMPILE_EXIT` on `integration/**` branches until the fix lands there |
| I1 | `ph-build` main's app tree does not compile | open, not mine | `WaveFormSeekBarView.java:71` and `AudioView.java:247`, `cannot find symbol`, on the mirror commit `3500b600`. Every branch cut from main inherits it |
| I2 | The emulator gate could not get past the PIN | PARTLY, corrected 21:06 | what is true: `POST /api/pin/clear` works (`{"ok":true,"hasPin":false}` both accounts) and on run 51830372463 both devices DID get past the local lock - A ended on "The chat is closed", B on "Waiting for the other phone". What is NOT true is any implication that the gate reached the chat: it did not, and on the later runs 51831563724 / 51833305048 the lock did not let go at all. The verifier was right to send this back. The real fix is app-side and is #0 |
| I3 | The merge gate is not wired into `gate.yml` | staged | `fix/gate-merge-step` `80b3b759`, blocked by I1 |
| I4 | No way to compile a branch without a full gate or release | closed | `compile-any.yml` (`8142b8be`): dispatch with `-f ref=<branch or sha>`, it prints `COMPILE_EXIT=<code>` and the exact error lines, nothing else. Built after the codespace route died |
| I6 | The JVM harness dies at `StoreInit.start`: `UnsatisfiedLinkError: no sqlcipher in java.library.path` | open, needs an owner | 50 rows on `/api/errors`, all `device=robolectric`, `app_version 1.4.2`, `SqlCipherLibraryLoader.load` -> `StoreInit.kt:52`. This is why `harness.sh` cannot prove "every layout, every activity, every nav graph" - the native library is not on the JVM path for `testDebug`. Not a missing-SDK problem and not the same as I1 |
| I5 | Three server-owned items on the worker's own list | 2 of 3 CLOSED, 1 open | CLOSED: codes burnt before the pairing is decided, and a stale code being a silent no-op - both `f3c6495`, live at stamp 1798225301200, `test/code-burn-order.test.mjs` (10 assertions). `POST /api/login` and `POST /api/passkey/login` now return `pairing`: none / paired / already_paired / code_unusable / pair_failed, which is what the app should display instead of nothing. OPEN: per-isolate rate limits |

## Credentials the verifier can use

A read-only diagnostics credential exists: header `x-key` or `?k=` with the diag constant, working on
`/api/errors`, `/api/admin/peer-writes` and `/api/diag/upload`; 403 on every write and admin route.
With it, `peer_writes` and the diag rows stop being BLOCKED checks.

## Decisions recorded

- **#6** is fixed by changing the WORKER's slot to accept the session token the app already sends -
  not by changing the app's auth shape.
- **`flags/kill-switch` `c3826821` stays OUT of tonight's build.** It is a new feature, not a defect
  fix: 19 files including `src/api.js`, a new settings screen, new feature-flag XML in both
  languages. The release rule is zero open defects plus a clean end-to-end pass, and adding a feature
  to that build adds risk to the one thing he wants - a clean build. It goes in the next one.

## What "verified" means here

A row moves to closed when a run on the x86_64 artifact shows the thing working on the screen: the
message arrived and rendered on the peer, the picture drew, the tick changed from one to two, the
safety number was identical across the sign-out. Until then the row stays open, whatever the patch
says.
