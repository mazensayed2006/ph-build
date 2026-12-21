# Merge notes — what the deployer must do for each ported branch

Every branch below adds only its own directories and touches no shared file. The deployer adds the
source directories, the dependencies and the manifest entries, then builds.

## port/bubbles (their conversation item, 1,473 files)
- `../bubble-port` in `java.srcDirs` and `kotlin.srcDirs`, `../bubble-res` in `res.srcDirs`.
- Dependencies: kotlinx-coroutines, kotlinx-collections-immutable, kotlinx-serialization, parcelize,
  arrow-core, okio, dnsjava, xerial sqlite, materialishprogress, lottie, media3, glide, emoji2.
- Their theme governs the chat surfaces; ours stays on the health, lock and profile screens.
- Declared edits in their ConversationItem: the entry points to their stories, payments and
  verify-identity screens are removed (his decision, «شيل الزرار»). Each removal is marked in the
  file with its line and the reason.

## port/thumbnail (2,037 lines + 25 resources)
- `../thumbnail-port` in both source sets, `../thumbnail-res` in `res.srcDirs`.
- Their thumbnail is used in two places by his decision: the chat bubble and the profile media grid.

## port/profile (their edit-profile screen, 31 + 6 files)
- `../profile-port` in both source sets; `com.devicehealth.app.OurProfileHost` in the manifest, not
  exported; one bridge method `openProfile()` from the settings sheet's «الحساب المرتبط» row.
- Declared edits: the About row and the Badges row are removed from their screen, their badge and
  about routes are removed from their navigation, and one row of ours (account password) is added.
- `OurProfileHost.kt` is ours and is deleted the moment their own EditProfileActivity compiles.

## port/save-share (16 files, 2,582 lines)
- `../share-port` in both source sets, `../share-res` in `res.srcDirs`.
- Dependencies: navigation safeargs 2.9.8 and navigation-fragment-ktx 2.9.8.
- Manifest: their MediaViewerActivity and ShareActivity with their intent filters.
- Do not duplicate ProgressCard, ProgressCardDialogFragment and ShareActivity (already in
  port/bubbles). Delete the old AttachmentSaver and SaveAttachmentUtil copies in `staged/editor`.
- Declared edit: their save folder and their permission dialog name the app, not Signal.

## Our own page pieces that their screens will replace
- The peer profile is ours today. Its pencil opens a small sheet that edits the peer's display name
  and username through `/api/manage/peer`. **When their 1:1 conversation settings lands, the pencil
  becomes their edit entry and the sheet goes** — the pencil must not stay ours by accident.
- The account-password block on the peer profile is ours and stays ours; it moves inside their
  screen as a row when it arrives, the same shape as the password row on their edit-profile screen.
- The drawn media viewer (`vp-*` and `mv-*` in the page) comes off the path once their viewer is
  hosted; their viewer needs their model layer, which is the deployer's store port.

## The rule for every port from here (deployer)

A ported package lands in its own directory at `android/<layer>-port/`, which is **not** in
`java.srcDirs` or `kotlin.srcDirs`. It is wired the day its whole dependency set compiles, never
before. `android/store-port-next` is compiled, so anything dropped there must compile on its own;
that is why the packages below live outside it.

## Parked in main today, and what each still needs

- `attachments-port` (17 files, 1,746 lines) — needs MediaUtil (app util), AttachmentTable
  (database), the audio package, and the `asPointer` extension.
- `audio-port` (14 files, 1,887 lines) — needs MediaUtil, the wire protos (already generated) and
  SignalServiceMessageLimits from libsignal-service.
- `avatar-port` (90 files, 5,924 lines, resources in `avatar-res`) — needs the database and the
  media layer.
- `dependencies-port` (15 files, 2,141 lines) — needs network, libsignal-service and the singletons
  its graph wires; it compiles only when those exist.

## Wiring order

core/util and emoji, then network, then libsignal-service, then app util and the database package,
then the model files, then attachments, audio, avatar and dependencies together. `SlideDeck.java`
and `PartAuthority.java` (parked in `/tmp/parked/batch3`) go back last: they are the two files that
pull the whole store layer in.

## Duplicates to settle at wiring time

`store-port-next` already holds `org/signal/core/util/{ParcelUtil.java, Serializer.kt, UuidUtil.kt}`
and `org/signal/core/models/recipients/RecipientId.kt`. The core-util port produces the same three
files: keep the compiled copies unless the ported version differs, and if it differs take theirs
and say so.
