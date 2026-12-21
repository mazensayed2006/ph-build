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
