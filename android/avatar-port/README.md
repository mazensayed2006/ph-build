# Their avatar package, ported

Copied from Signal-Android `c05596c` (8.40.2), package
`org.thoughtcrime.securesms.avatar`, 43 Kotlin files, 4,488 lines. Nothing here is
drawn, rewritten or approximated.

## The package, as theirs is laid out

| area | files | lines |
| --- | --- | --- |
| model and helpers (`Avatar`, `Avatars`, `AvatarBundler`, `AvatarRenderer`, `AvatarImage`, `AvatarImageNode`, `AvatarImageState`, `AvatarImageRepository`, `AvatarPickerStorage`, `StoryRing`, `TextAvatarDrawable`) | 11 | 1,336 |
| `compose/` - their Compose avatar and colour grid | 2 | 350 |
| `fallback/` - the fallback avatar model, drawable, Compose and renderer | 4 | 606 |
| `photo/` - their photo editor activity and fragment | 2 | 126 |
| `picker/` - their avatar picker: navigation, routes, actions, events, entry, fragment, repository, screen, state, view model, test tags | 11 | 1,273 |
| `text/` and `vector/` - their text-avatar and vector-avatar creation flows | 12 | 690 |
| `view/AvatarView` - the view wrapper around their `AvatarImageView` | 1 | 107 |

## The only edits inside their files

The R import, in 11 files, 14 lines:

- `org.thoughtcrime.securesms.R` becomes `com.devicehealth.app.R` (11 files).
- `org.signal.core.ui.R as CoreUiR` becomes `com.devicehealth.app.R as CoreUiR` in
  `StoryRing.kt`, `fallback/FallbackAvatar.kt` and `picker/AvatarPickerScreen.kt`,
  which import both.

The other 32 files are byte-identical to their source, copyright headers included,
as every earlier port here keeps them.

## Resources: `../avatar-res` (46 files)

Their package makes 72 resource references; 66 of them are not in this app's `res`,
and 3 of those 66 are ids their own two layouts declare, so 63 resources are added
here in `../avatar-res`, their names and their values:

- `drawable/`: 41 files - the 24 `ic_avatar_*` default avatars, their two
  `avatar_story_ring_*`, `circle_profile_photo`, `ic_profile_outline_40`,
  `ic_group_outline_40`, and the twelve `symbol_*` icons the fallback avatars draw.
- `layout/`: `avatar_view.xml` (what `AvatarView` inflates) and
  `avatar_photo_editor_fragment.xml` (what `PhotoEditorFragment` inflates).
- `values/avatar_strings.xml`: their 16 strings, word for word.
- `values/avatar_values.xml`: `avatar_picker_image_width` (100dp) and the two
  colours their drawables use, `signal_inverse_transparent_25` (#40000000) and
  `signal_text_toolbar_subtitle` (#e6ffffff). In their tree those two point at
  `@color/transparent_black_25` and `@color/transparent_white_90`; the literals are
  inlined here so this package does not redefine two generic colour names that other
  ported branches also carry. The colour names themselves are theirs and stay, as
  the app's own `res` already carries that family from the ui-core port.
- `values/avatar_attrs.xml`: their `AvatarView` styleable with `storyRingScale`.

Nothing here duplicates a name the app's own `res` defines today.

## What it needs from other ports

Sixteen of the classes it imports are already on `port/bubbles` and must not be
copied twice: `components/AvatarImageView`, `components/FragmentWrapperActivity`,
`components/emoji/SignalEmojiTextInput`, `contacts/avatars/{ContactPhoto,
ProfileContactPhoto,SystemContactPhoto}`, `conversation/colors/{AvatarColor,
AvatarColorPair,AvatarGradientColors}`, `groups/GroupId`,
`jobs/RetrieveProfileAvatarJob`, `mms/PartAuthority`, `profiles/{AvatarHelper,
ProfileName}`, `util/NameUtil`, `util/storage/FileStorage`.

Already in our tree: `org.signal.core.ui.{WindowBreakpoint,
rememberWindowBreakpoint}`, `core/ui/compose/{TitledTabRow, DayNightPreviews,
AllDevicePreviews}`, `core/ui/navigation/LocalResultEventBus`,
`core/ui/compose/keyboard/...visible`, `org.signal.glide.compose.GlideImageScaleType`,
`GlideDrawSlot`, and `org.signal.core.models.recipients.RecipientId`.

Still missing everywhere, and blocking a build of this package:

- store: `database/SignalDatabase`, `database/model/StoryViewState`,
  `recipients/Recipient`, `recipients/LiveRecipient`.
- emoji: `org.signal.emoji.{EmojiProvider, EmojiSpan, EmojiTextInputParams,
  Emojifier, LocalEmojiTextInput}`.
- app settings: `org.signal.appsettings.appSettingsScreen` and
  `org.signal.appsettings.routes.{AppSettingsRoute, AppSettingsNavigationEvent}` -
  their picker routes are typed against their app-settings routes.
- core util: `org.signal.core.util.{StreamUtil, getParcelableCompat,
  getParcelableExtraCompat}`, `org.signal.core.util.concurrent.SignalDispatchers`.
- core ui compose: `horizontalGutters`, `requestFocusWhenReady`,
  `compose/split/detailEntry`.
- glide compose: `GlideImage`.
- other owners: `mediasend/AvatarSelectionActivity` (media picker),
  `stories/Stories` (stories).

## What cannot be ported as-is

- `photo/PhotoEditorActivity.kt` and `photo/PhotoEditorFragment.kt` use
  `PhotoEditorActivityArgs`, which their build generates from their navigation graph;
  there is no such generated class here. Either their nav-args generation comes in or
  that args class is written by hand - it is outside this package either way.
- `PhotoEditorActivity` needs a manifest entry, and both source dirs need
  `../avatar-port` (and `../avatar-res` in `res.srcDirs`) in `android/app/build.gradle`.
  Both are the deployer's files, not touched here.
- `AvatarPickerFragment` is a `ComposeFragment` and `AvatarPickerNavigation` registers
  its screens on their `NavRouter`/navigation3 graph, so the picker only opens once
  the app-settings routes above exist.

## Duplication with `port/bubbles`

That branch already carries eight of these files, byte-identical, under
`android/bubble-port/org/thoughtcrime/securesms/avatar/`: `Avatar.kt`,
`Avatars.kt`, `AvatarImage.kt`, `AvatarRenderer.kt`, `AvatarPickerStorage.kt`,
`TextAvatarDrawable.kt`, `fallback/FallbackAvatar.kt`,
`fallback/FallbackAvatarDrawable.kt`; and 38 of the 46 resources in
`android/bubble-res` are the same files. Keep one copy of each.

## Compilation

This sandbox has no Android SDK and no Gradle toolchain, so the package was not
compiled. What was checked: all 43 files are byte-identical to their source apart
from the 14 R-import lines above; every `R.` reference in them resolves to a name in
`android/res` or in `../avatar-res`; and every import that is neither in this package
nor in the app tree is listed above.
