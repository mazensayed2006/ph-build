# Their save and share media path, ported

Copied from Signal-Android `c05596c` (8.40.2). Sixteen files, 2,582 lines, under
`android/share-port/` in their package paths. Nothing here is drawn, rewritten or
approximated.

## The path, as theirs runs it

**Save from the message bubble.** Their `ConversationItem`'s context menu offers
Save; their `ConversationFragment.handleSaveAttachment` (line 3677 of the port on
`port/bubbles`) calls `AttachmentSaver(fragment).saveAttachments(record)`. The
saver collects the record's image/video/audio/document slides (a voice note is the
only thing that gets saved if there is one), asks the save-to-storage warning with
its "don't show again" checkbox, asks for WRITE_EXTERNAL_STORAGE when the platform
needs it, shows the `ProgressCardDialogFragment` spinner, writes through
`SaveAttachmentUtil`, and toasts the result.

**Save from the media viewer.** Their `MediaViewerScreen`'s overflow Save emits
`MediaViewerEvent`; `MediaViewerViewModel` answers with
`MediaViewerAction.SaveMedia(uri, contentType, date)`; `MediaViewerActivity` builds
a `SaveAttachment` with `fileName = null` and runs the same `AttachmentSaver`, this
time through `AttachmentSaver.ActivityHost`.

**Share out to another app.** The viewer's Share emits `MediaViewerAction.ShareMedia`;
`MediaViewerActivity.share()` turns the attachment URI into a `PartAuthority` public
URI and opens `ShareCompat.IntentBuilder(...).createChooserIntent()` with read
permission, and on API < 34 puts `ShareActivity` itself on the chooser's exclude list.

**Share in from another app.** `ShareActivity` is their share target: it reads
`ACTION_SEND` / `ACTION_SEND_MULTIPLE` (`ShareRepository`, `ShareViewModel`,
`ResolvedShareData`/`UnresolvedShareData`), then hands the data to their contact
picker (`MultiselectForwardFragment`) for a recipient.

## The files

| file | lines |
| --- | --- |
| `attachments/AttachmentSaver.kt` | 234 |
| `util/SaveAttachmentUtil.kt` | 358 |
| `sharing/v2/ShareViewModel.kt` | 91 |
| `sharing/v2/ShareRepository.kt` | 171 |
| `sharing/v2/ShareState.kt` | 11 |
| `sharing/v2/ShareEvent.kt` | 24 |
| `sharing/v2/ResolvedShareData.kt` | 42 |
| `sharing/v2/UnresolvedShareData.kt` | 9 |
| `mediapreview/MediaIntentFactory.kt` | 103 |
| `mediapreview/MediaPreviewCache.kt` | 12 |
| `mediapreview/RecycledBitmapGuardDrawable.kt` | 55 |
| `mediapreview/VideoControlsDelegate.kt` | 92 |
| `mediaviewer/MediaViewerActivity.kt` | 416 |
| `mediaviewer/MediaViewerViewModel.kt` | 593 |
| `mediaviewer/MediaViewerRepository.kt` | 232 |
| `mediaviewer/MediaViewerPagedDataSource.kt` | 139 |

The viewer's four files are the host that turns the already-ported
`MediaViewerScreen` into a save and a share: without them the screen's `SaveMedia`
and `ShareMedia` actions have nobody to answer them. No other branch carries them.

## The only edit inside their files

The R import: `org.thoughtcrime.securesms.R` becomes `com.devicehealth.app.R` in 5
of the 16 files. The other 11 are byte-identical to their source. No file differs
in any other way.

## Resources (`android/share-res/`)

Byte-identical copies: `layout/dialog_save_attachment.xml`,
`layout/progress_card_dialog.xml`, `layout/progress_card.xml`,
`layout/media_viewer_activity.xml`, `navigation/progress_card.xml`,
`anim/stationary.xml`.

Their values, entry for entry, in `values/share_values.xml` (20 entries) and their
Arabic in `values-ar/share_strings.xml` (19 entries): the save dialog's strings and
plurals, the save-result messages, `ConversationFragment_saving_n_attachments_to_sd_card`,
`ConversationFragment_dont_show_again`, the media-preview error strings, `save`,
`AndroidManifest__media_preview`, and the `ProgressCard` declare-styleable.

Not repeated here because their bubble port already defines them in
`android/bubble-res` (`port/bubbles`): the colors `transparent` and
`signal_background_primary`, the strings `ShareActivity__could_not_get_share_data_from_intent`,
`MultiselectForwardFragment__share_with`, `MediaReviewFragment__send_to` (English
and Arabic), `anim/slide_fade_to_bottom.xml`, and the ten `ic_notification*.png`
drawables. My code needs all of them; they land with that branch.

## What is not here, and whose it is

- `components/ProgressCard.kt`, `components/ProgressCardDialogFragment.kt` and
  `sharing/v2/ShareActivity.kt`: their bubble port followed the same imports and
  already carries byte-identical copies in `android/bubble-port` (`port/bubbles`),
  so they are not duplicated here. `AttachmentSaver` and their
  `ProgressCardDialogFragment` both use `ProgressCardDialogFragmentArgs`, which is
  why the navigation XML and the safe-args plugin below are still needed.
- `conversation/mutiselect/forward/MultiselectForwardFragment` and its Args, and
  `layout/multiselect_forward_activity.xml`: their contact picker. Left out on
  purpose — this app is one conversation with one peer. `ShareActivity`'s inbound
  share and the viewer's Forward action both open it, so both stay unresolved until
  someone ports it.
- `PassphraseRequiredActivity`: ours (the lock-screen exemption). Both new
  activities extend it in their tree.
- `components/settings/app/AppSettingsActivity`: the settings tree.
- Their store and message layer: `database/MediaTable` (+ `MediaRecord`),
  `database/SignalDatabase`, `database/model/MessageRecord`, `MmsMessageRecord`,
  `recipients/Recipient`, `jobs/AttachmentDownloadJob`, `jobs/MultiDeviceDeleteSyncJob`,
  `notifications/NotificationChannels`, `sms/MessageSender`, `util/AttachmentUtil`,
  `util/MessageConstraintsUtil`, `longmessage.resolveBody`, `logsubmit/SubmitDebugLogActivity`,
  `sharing/InterstitialContentType`.
- Their libraries: `org.signal.core.util` (`StreamUtil`, `SignalDispatchers`, `Result`,
  `logTime`, `orNull`, `getParcelableExtraCompat`, `getParcelableArrayListCompat`,
  `getParcelableArrayListExtraCompat`), `org.signal.paging` (`PagedData`,
  `PagedDataSource`, `PagingConfig`, `ProxyPagingController`, `StateFlowPagedData`),
  `org.signal.remoteconfig.RemoteConfig`, `org.signal.libsignal.protocol.incrementalmac.InvalidMacException`.
- `components/ProgressCardDialogFragmentArgs`: generated by the navigation safe-args
  plugin from `res/navigation/progress_card.xml` (their version: safeargs 2.9.8).

## What the deployer must add

1. `sourceSets`: `'../share-port'` in both `java.srcDirs` and `kotlin.srcDirs`, and
   `'../share-res'` in `res.srcDirs`.
2. The navigation safe-args plugin (`androidx.navigation.safeargs` 2.9.8) and
   `androidx.navigation:navigation-fragment-ktx:2.9.8`, for
   `ProgressCardDialogFragmentArgs` and `by navArgs()`.
3. Manifest, from their manifest: `MediaViewerActivity` (`exported="false"`,
   `launchMode="singleTask"`, their configChanges, `label="@string/AndroidManifest__media_preview"`,
   `theme="@style/Signal.DayNight.NoActionBar.MediaViewer"`) and `ShareActivity`
   (`exported="true"`, `excludeFromRecents="true"`, `taskAffinity=""`,
   `theme="@style/Theme.Signal.DayNight.NoActionBar"`, the `SEND` and `SEND_MULTIPLE`
   intent filters, the chooser-target meta-data). Both styles are in `bubble-res`.
4. `android/bubble-res` (its colors, strings, anim and notification drawables above)
   and its res source dir, or the same entries copied in.

## Note on `android/staged/`

`android/staged/editor/fragment/` and `android/staged/editor/porting/` on `main`
hold earlier copies of `AttachmentSaver.kt` and `SaveAttachmentUtil.kt`. That
directory is not in `sourceSets`, so they never compile; if anyone adds `staged` to
the source set, they would duplicate these files. The copies here are the ones to
keep.
