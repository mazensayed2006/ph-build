# Their emoji packages, ported

Copied from Signal-Android `c05596c` (8.40.2): their `lib/emoji` module
(`org.signal.emoji`) and their app module's `components/emoji`
(`org.thoughtcrime.securesms.components.emoji`). Nothing here is drawn,
rewritten or approximated. 38 files, 3,741 lines in this branch; the remaining
7 files of `components/emoji` already exist on `port/bubbles` and are listed
below instead of being copied a second time.

## The packages, as theirs are laid out

| package | files | lines |
| --- | --- | --- |
| `lib/emoji`, `org.signal.emoji` (root: EmojiProvider, EmojiSource, EmojiFiles, EmojiSpan, Emojifier, EmojiText, EmojiTextField, JumboEmoji, EmojiUtil, EmojiStrings, EmojiFilter, EmojiDependencies, the page models, the downloader and the remote) | 26 | 2,453 |
| `lib/emoji/parsing/` - EmojiParser, EmojiTree, EmojiDrawInfo, Fitzpatrick | 4 | 416 |
| `components/emoji` - ported in this branch (AsciiEmojiView, EmojiItemDecoration, EmojiPageView, EmojiPageViewGridAdapter, EmojiTextTruncation, EmojiVariationSelectorPopup, SimpleEmojiTextView, WarningTextView) | 8 | 870 |
| `components/emoji` - already on `port/bubbles`, not copied (see below) | 7 | 1,407 |

Their own `lib/emoji` is 30 files and 2,867 lines; their `components/emoji` is
15 files and 2,277 lines. Both counts match the task.

## The only edits inside their files

Import lines only, in 7 of the 38 files:

- `EmojiCategory.kt` and `EmojiSpan.java`: added `import com.devicehealth.app.R`
  (their `R` was `org.signal.emoji.R`, resolved from their own package; this app
  has one `R`, so it has to be named).
- `AsciiEmojiView.java`: `org.signal.core.ui.R` becomes `com.devicehealth.app.R`.
- `EmojiPageView.java`, `EmojiPageViewGridAdapter.java`,
  `EmojiVariationSelectorPopup.java`, `WarningTextView.java`:
  `org.thoughtcrime.securesms.R` becomes `com.devicehealth.app.R`.

The other 31 files are byte-identical to their source, copyright headers
included, as every earlier port here keeps them. No behaviour is changed, no
string is rewritten and no import of another package is touched.

## Duplicates: 7 of their 15 `components/emoji` files are already on `port/bubbles`

Copied there by the bubbles port, at
`android/bubble-port/org/thoughtcrime/securesms/components/emoji/`:

| file | lines | compared with their `c05596c` file |
| --- | --- | --- |
| `EmojiEditText.java` | 163 | identical |
| `EmojiImageView.java` | 41 | identical |
| `EmojiKeyboardView.kt` | 176 | identical |
| `EmojiToggle.java` | 107 | identical |
| `RecentEmojiStore.java` | 82 | identical |
| `SignalEmojiTextInput.kt` | 188 | identical |
| `EmojiTextView.kt` | 650 | **not identical** (see below) |

`EmojiTextView.kt` on `port/bubbles` differs from their `c05596c` file by more
than the `R` import: it has no `android.text.TextUtils` import, no
`requestedEllipsize` field, no `setEllipsize` override, and no
`platformEllipsize()` / `applyPlatformEllipsize()` (23 lines of their
single-line ellipsize handling are missing). That copy was not taken from
`c05596c` verbatim. I did not touch it: it is another branch's file.

## Resources: `../emoji-res` (12 files)

Their two packages make 59 `R` references. What the 38 files ported here need
that this app's `res` does not already define:

- `values/emoji_attrs.xml`: their ten `emoji_category_*` attrs, word for word
  from `lib/emoji/src/main/res/values/attrs.xml`; their `EmojiImageView`
  styleable (`forceJumbo`) and their `WarningTextView` styleable
  (`warning_text_color`), from their app `attrs.xml`.
- `values/emoji_strings.xml`: their nine emoji category headers, word for word
  from `lib/emoji/src/main/res/values/strings.xml`, plus
  `ReactWithAnyEmojiBottomSheetDialogFragment__no_results_found` ("No results
  found"), which their `emoji_grid_no_results.xml` uses and their app strings
  define.
- `values/emoji_values.xml`: `emoji_default_text_size` (16sp) and
  `emoji_drawer_item_width` (46dp) at their values; the two colours their views
  draw with, `signal_text_secondary` (`@color/signal_colorOnSurfaceVariant`) and
  `signal_button_secondary_text_disabled` (`@color/core_grey_25`) as their own
  `light_colors.xml` defines them.
- `layout/`: `emoji_display_item_grid.xml`, `emoji_text_display_item_grid.xml`,
  `emoji_grid_header.xml`, `emoji_grid_no_results.xml`,
  `emoji_variation_selector.xml`, `emoji_variation_selector_item.xml` - the six
  layouts these eight views inflate.
- `drawable/`: `triangle_bottom_right_corner.xml`, `ic_emoji_smiley_24.xml`,
  `emoji_variation_selector_background.xml`.

Already in this app's `res`, not added: `signal_inverse_primary`,
`signal_colorOnSurfaceVariant`, `core_white`, `core_grey_25`,
`Signal.Text.LabelLarge`, `TextAppearance.Signal.Body1`.

Already defined on `port/bubbles` and deliberately **not** duplicated here:
the `EmojiTextView` styleable and `transparent_black_20` (both in
`bubble-res/values/bubble_values.xml`). One overlap is unavoidable:
`signal_text_secondary` is in my `emoji_values.xml` and also in
`bubble-res/values/bubble_values.xml`, because a layout I add uses it and this
branch has to stand on its own; drop one copy when the branches merge.

The colour names themselves are theirs (`signal_*`), and stay: the app's own
`res` already carries that family from the ui-core port (`ui_core_colors.xml`,
`ui_material3_colors.xml`), so renaming these two would be a repo-wide rename
outside this port.

## Assets: `../assets/emoji` (21 files, 2.6 MB)

Their `lib/emoji/src/main/assets/emoji/` copied whole: `emoji_data.json` plus
their twenty `.webp` sheets. `EmojiSource.loadAssetBasedEmojis()` opens
`emoji/emoji_data.json` from the app assets and builds every page URI as
`file:///android_asset/emoji/<name>.<format>`, so these are the built-in
fallback when no downloaded emoji version exists. The app's
`assets.srcDirs = ['../assets']` already points at that directory, so the assets
need no build change.

## What it needs from other ports

Already in our tree: `org.signal.core.ui.compose.{BottomSheets, Previews,
SignalIcons, DayNightPreviews}`, `core.ui.compose.theme.SignalTheme`,
`core.ui.util.ViewUtil`, `core.ui.compose.{navigationBarsCompat,
safeDrawingCompat}`, `core.util.{ServiceUtil, ThreadUtil, ThrottledDebouncer,
Util, EditTextUtil}`, `core.util.concurrent.{SignalExecutors, SimpleTask}`,
`core.util.logging.Log`, `components.mention.MentionAnnotation`,
`keyvalue.SignalStore`, `util.EditTextExtensionsKt`.

On `port/bubbles` only, so do not copy them here: `components.spoiler.
SpoilerRendererDelegate` (used by `SimpleEmojiTextView`),
`util.adapter.mapping.{MappingAdapter, MappingModel, MappingViewHolder,
LayoutFactory}` (used by `EmojiPageView` and `EmojiPageViewGridAdapter`).

Missing everywhere, and each one blocks a build of this branch:

- `org.signal.core.util`: `ScreenDensity` (EmojiSource), `StringUtil`
  (EmojiUtil), `Hex` (EmojiDownloader, EmojiJsonParser), `SoftHashMap`
  (EmojiPageCache, JumboEmoji), `ListenableFutureTask` (EmojiPageCache,
  JumboEmoji), `FutureTaskListener` (EmojiProvider), `DeviceProperties`
  (EmojiProvider), `PartAuthorityUris` (EmojiFiles, EmojiPageCache),
  `BreakIteratorCompat` (EmojiTextField), `ContextUtil` and `DrawableUtil`
  (EmojiPageView) - the core-util port.
- `org.signal.core.util.crypto`: `AttachmentSecretStore` and
  `AttachmentSecretProvider` (EmojiFiles, EmojiDependencies),
  `ModernDecryptingPartInputStream`, `ModernEncryptingPartOutputStream`
  (EmojiFiles).
- `org.thoughtcrime.securesms.util.InsetItemDecoration` (EmojiItemDecoration).
- `org.signal.mediakeyboard.*` - only the two files that are already on
  `port/bubbles` (`EmojiKeyboardView`, `EmojiToggle`) import it, so it is not a
  need of this branch.
- Gradle dependencies this app does not declare yet: `androidx.emoji2:emoji2`
  (`SystemEmojiDrawable` uses `EmojiCompat`), `com.squareup.okhttp3:okhttp`
  (`EmojiDependencies.RemoteSource` returns `okhttp3.Response`;
  `EmojiDownloader`), `com.fasterxml.jackson.module:jackson-module-kotlin`
  (`EmojiFiles`). Already present: glide, okio, accompanist-drawablepainter,
  jackson-databind, compose material3.
- `../emoji-port` in both `java.srcDirs` and `kotlin.srcDirs`, `../emoji-res` in
  `res.srcDirs` (the deployer's job, as with every other port).

## What I could not port

- Their emoji sheet from `feature/media-keyboard` (`EmojiSheet`,
  `EmojiKeyboardContent/Events/State`, `MediaKeyboardTab`,
  `MediaKeyboardRepository`): a different module, outside these two packages.
  It is the composer work, not this one.
- Their four unit tests and one test-fixture rule
  (`lib/emoji/src/test`, `src/testFixtures`): outside the 30-file scope.
- `lib/emoji/build.gradle.kts`: a Gradle module in their tree, meaningless here
  where the app is the only module; its dependency list is the one above.
- The theme wiring for the `emoji_category_*` attrs: their `themes.xml` assigns
  each one to an `ic_emoji_*_20` drawable (those nine drawables are already in
  this app's `res`), and our theme sets none of them. Until our theme does, the
  category strip draws no icons. Our theme file is outside my packages.
