# Their conversation item, ported

Their message item and everything in their app module it reaches, copied from
Signal-Android v8.39.5. Nothing here is drawn, rewritten or approximated.

## What is theirs, verbatim

- 1,124 Java and Kotlin files (182,202 lines) under `org/thoughtcrime/securesms/`,
  starting from `conversation/ConversationItem.java` (3,220 lines),
  `conversation/ConversationItemBodyBubble.java` (117),
  `conversation/ConversationAdapter.java` (800) and
  `conversation/ConversationAdapterBridge.kt` (36), and following their imports
  through `conversation/` and `components/` into the rest of their app module.
- 41 layouts in `../bubble-res/layout`: their 30 `conversation_item_*.xml` plus
  the 11 nested layouts they inflate (audio_view, quote_view, shared_contact_view,
  sticker_view, document_view and the rest).
- Their resources in `../bubble-res/values` (191 entries: 48 colours, 38 dimens,
  60 strings, 5 styles, 39 declare-styleables with 237 attrs), their Arabic
  strings for the same names in `../bubble-res/values-ar`, 43 drawable files and
  the raw lottie the item plays.

## The only edit inside their files

The R import: `org.thoughtcrime.securesms.R` and `org.signal.core.ui.R` become
`com.devicehealth.app.R`, because this app has one R and their code was written
against their own. 132 of the 1,124 files needed that line changed; the other 992
are byte-identical to their source. No file differs in any other way.

## What is not here, and whose it is

- `MainActivity`, `PassphraseRequiredActivity`: the user's exemption (the app's
  own entry point and lock screen stay ours).
- `mediaviewer/`, `mediaoverview/`, `mediapreview/`: the media viewer group.
- `components/ConversationItemThumbnail.kt`, `components/ThumbnailView.java` and
  the six `conversation_item_*thumbnail*.xml` layouts: the thumbnail group.
- `components/settings/`, `stories/`, `payments/`: the settings tree, stories and
  payments, which the user excluded.
- Their store layer (`attachments/`, `database/`, `recipients/`): the store port.
- Their `core:*`, `lib:*` and `feature:*` modules: taken as modules, not files.

## What the merge needs

- `app/build.gradle`: `../bubble-port` in `java.srcDirs` and `kotlin.srcDirs`,
  `../bubble-res` in `res.srcDirs`.
- Their store layer compiling on main, and their modules included.
- Third-party dependencies their code names: kotlinx-coroutines,
  kotlinx-collections-immutable, kotlinx-serialization and parcelize, arrow-core,
  okio, dnsjava, xerial sqlite, materialishprogress, lottie, media3, glide,
  emoji2.

## State

Not compiled yet: their item cannot compile before their store layer and the
rest of their app spine do. The file list above is the bubble group's share; the
compile result follows when the store port lands on main.
