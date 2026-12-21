# Their conversation item, ported

Their message item and everything in their app module it reaches, copied from
Signal-Android v8.39.5. Nothing here is drawn, rewritten or approximated.

## What is theirs, verbatim

- 1,123 Java and Kotlin files (182,202 lines) under `org/thoughtcrime/securesms/`,
  starting from `conversation/ConversationItem.java` (3,220 lines),
  `conversation/ConversationItemBodyBubble.java` (117),
  `conversation/ConversationAdapter.java` (800) and
  `conversation/ConversationAdapterBridge.kt` (36), and following their imports
  through `conversation/` and `components/` into the rest of their app module.
- `../bubble-res/layout`: their `conversation_item_*.xml` and every layout those
  inflate, 48 files.
- `../bubble-res/values` and `values-night`: 1,269 value entries and 45 night
  entries (their colours, dimens, strings, plurals, arrays, integers), their
  theme family (206 styles across light and night, every parent in their tree
  followed), and 39 declare-styleables with their attrs.
- `../bubble-res/values-ar`: 877 of their Arabic strings.
- `../bubble-res/drawable*`, `menu`, `anim`, `raw`: 237 drawables, 14 menus,
  9 animations and the lottie the item plays.

## The only edit inside their files

The R import: `org.thoughtcrime.securesms.R` and `org.signal.core.ui.R` become
`com.devicehealth.app.R`, because this app has one R and their code was written
against their own. 131 of the 1,123 files needed that line changed; the other
992 are byte-identical to their source. No file differs in any other way.

Nothing in `bubble-res` duplicates a name our own `res` already defines: 47
styles and 32 night colours came out for that reason, and our copy stays.

## The theme

Their theme family is in, because their chat surfaces are themed by it and our
own screens keep ours. The boundary is the host: whichever activity shows the
chat sets their theme.

## What is not here, and whose it is

Seventy-one files of their app module are referenced and deliberately left out.
Every one of them is another owner's or one of the user's exemptions:

- `MainActivity.kt`, `PassphraseRequiredActivity.java`: the user's exemption
  (the app's own entry point and lock screen stay ours).
- `components/ConversationItemThumbnail.kt`, `components/ThumbnailView.java`:
  the thumbnail group. The six `conversation_item_*thumbnail*.xml` layouts are
  here because the multimedia layouts inflate them.
- `mediaviewer/MediaViewerActivity.kt`, `mediaoverview/MediaOverviewActivity.java`,
  `mediapreview/MediaIntentFactory.kt`, `mediapreview/MediaPreviewCache.kt`: the
  media viewer group.
- the four `mediasend/v2/stories/` files and the twelve `stories/` files:
  stories.
- the nineteen `payments/` files and the twenty `components/settings/` files
  (the DSL adapters, `AppSettingsActivity`, the subscription and donation
  screens, the Signal login and two-factor verify activities): payments and the
  settings tree.
- `components/settings/conversation/ConversationSettingsNavigator.kt` and
  `MuteUntilTimePickerBottomSheet.kt`: the peer profile group.

Beyond their app module: their store layer (`attachments/`, `database/`,
`recipients/`) is the store port's, and their `core:*`, `lib:*` and `feature:*`
modules are taken as modules rather than as files.

## What the merge needs

- `app/build.gradle`: `../bubble-port` in `java.srcDirs` and `kotlin.srcDirs`,
  `../bubble-res` in `res.srcDirs`. Wire `bubble-res` together with `avatar-res`:
  38 of the drawables the bubble layouts name live in `avatar-res` now, because
  this port dropped every resource another res directory already carried.
- Their store layer compiling on main, and their modules included.
- Third-party dependencies their code names: kotlinx-coroutines,
  kotlinx-collections-immutable, kotlinx-serialization and parcelize, arrow-core,
  okio, dnsjava, xerial sqlite, materialishprogress, lottie, media3, glide,
  emoji2.

## State

Not compiled yet: their item cannot compile before their store layer and the
rest of their app spine do. Static checks pass: every file diffed against their
source, no malformed XML, every id and layout reference resolves, no resource
name collides with ours, no duplicate class across our source directories.
