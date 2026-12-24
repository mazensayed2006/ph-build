# Their app util layer, ported

Copied from Signal-Android `c05596c` (8.40.2), package `org.thoughtcrime.securesms.util` and the
18 subpackages that live inside it: 176 files, 17,725 lines in their tree. 174 of them are here
(17,607 lines, 101 Java and 73 Kotlin). The two missing files are already compiled elsewhere in
this app; see Duplication.

## The package, as theirs is laid out

| area | files | lines |
| --- | --- | --- |
| the package root: `MediaUtil`, `DateUtils`, `FileUtils`, `MessageConstraintsUtil`, `ConversationUtil`, `GroupUtil`, `IdentityUtil`, `ImageCompressionUtil`, `SaveAttachmentUtil`, `SignalTrace`, `Environment`, `SupportEmailUtil`, `CommunicationActions`, `Dialogs`, `NetworkUtil`, `TelephonyUtil`, `UriUtil`, `WindowUtil`, the `MessageRecord` extensions, `LeakyBucket`, `EarlyMessageCache`, the exception handlers | 120 | 13,834 |
| `views/` - their progress dialog, the material progress button, the learn-more text, `NullableStub`, `CachedStubInflater`, the dark overflow toolbar, `TopToast` | 11 | 845 |
| `adapter/` and `adapter/mapping/` - their recycler adapters, mapping model and diff callback, the Compose mapping list | 18 | 1,380 |
| `livedata/` - `LiveDataUtil`, `SingleLiveEvent`, the transform helpers | 6 | 563 |
| `dualsim/` - their subscription info and manager compat | 3 | 223 |
| `concurrent/`, `task/`, `paging/`, `rx/`, `navigation/`, `fragments/`, `viewholders/`, `parcelers/`, `spans/`, `storage/`, `text/`, `cjkv/` | 16 | 762 |

## The only edits inside their files

40 files, 55 lines. Every other file (134 of the 174) is byte-identical to their source, copyright
headers included, as every earlier port here keeps them.

- **The R import, 33 files, 33 lines.** `org.thoughtcrime.securesms.R` becomes
  `com.devicehealth.app.R` in the 25 Java and 8 Kotlin files that import it. Nothing else in those
  files changed.
- **The core-ui R, 4 files, 5 lines.** Their core-ui library has its own `R`, and this app has one
  `R`, so `org.signal.core.ui.R` becomes `com.devicehealth.app.R`: the import alias in
  `Material3OnScrollHelper.kt`, and the four fully qualified uses in `CommunicationActions.java`
  (`symbol_phone_24`), `Dialogs.java` (`symbol_info_24`) and `views/LearnMoreTextView.java`
  (`LearnMoreTextView_learn_more`, `signal_colorOnSurface`). Same repoint `ui-port` already uses.
- **The BuildConfig import, 6 files, 6 lines.** `org.thoughtcrime.securesms.BuildConfig` becomes
  `com.devicehealth.app.BuildConfig` in `Environment.kt`, `FileProviderUtil.java`,
  `RemoteDeprecation.java`, `SignalTrace.kt`, `SupportEmailUtil.java` and `VersionTracker.kt`. The
  fields they read are not in our build; see What is still missing.
- **Their app name in a user-facing place, 1 file, 9 lines.** `SaveAttachmentUtil.kt` writes saved
  media into a folder named after the app. `"/Signal"` and `"Signal"` became `"Device Health"`,
  the app's own `app_name`, in the four directory picks, the `RELATIVE_PATH` write, and the four
  `File(...)` fallbacks. Nothing else in the file changed.
- **Their name in the file names a user sees, 2 files, 2 lines.** `SaveAttachmentUtil.kt` names every
  saved file `signal-<timestamp>.<ext>`, and `MessageUtil.kt` names the text attachment it splits out
  `signal-<timestamp>.txt`; both read `device-health-` now. Log tags, thread names, the wakelock
  prefix, the `signal.me` link parsing and the `signal.tube` proxy host are behaviour, not labels,
  and stay.

## What is still missing

### Other packages

The 174 files make 528 imports into other `org.*` packages. 150 of those classes are already in
the compiled tree (`java`, `editor-port`, `camera-port`, `ui-port`, `video-port`, `viewer-port`,
`store-port-next`), 32 are in parked port directories, and 346 distinct classes in 108 packages
are nowhere in this repo:

| owner | symbols | examples |
| --- | --- | --- |
| their core-util | 46 | `Log`, `Util`, `ContentTypeUtil`, `BitmapUtil`, `StreamUtil`, `Hex`, `E164Util`, `ResourceUtil`, `SignalDispatchers` |
| libsignal-service | 43 | `SignalServiceAddress`, `SignalServiceDataMessage`, `Envelope`, `ProfileCipher`, `PreKeyRepository`, `SignalServiceMessageLimits` |
| their store layer | 28 | `SignalDatabase`, `MessageRecord`, `MmsMessageRecord`, `RecipientTable`, `GroupTable`, `IdentityTable`, `Quote`, `MediaTable` |
| their mms package | 16 | `Slide`, `ImageSlide`, `AudioSlide`, `VideoSlide`, `PartAuthority`, `IncomingMessage`, `OutgoingMessage`, `MmsException` |
| libsignal | 15 | `IdentityKey`, `IdentityKeyPair`, `ProfileKey`, `GroupSessionBuilder`, `SessionRecord`, `SenderKeyDistributionMessage` |
| their jobs | 10 | `ProfileUploadJob`, `RefreshOwnProfileJob`, `MultiDeviceDeleteSyncJob`, `RemoteConfigRefreshJob` |
| their components | 7 | `AppSettingsActivity`, `SignalProgressDialog`, `AvatarImageView`, `RecyclerViewFastScroller`, `SpoilerAnnotation` |
| their network layer | 6 | `MessageService`, `NetworkResult`, `SealedSenderAccess`, `SignalProxy` |
| their profiles, notifications, crypto, jobmanager, conversation, contacts, groups, keyvalue, payments, recipients, backup, storage, polls and the rest | 175 | `Recipient`, `RecipientUtil`, `GroupId`, `AvatarHelper`, `ProfileName`, `NotificationChannels`, `SettingsValues`, `Job`, `JobManager`, `MobileCoinPublicAddress` |

Also missing from this repo, though not an `org.*` package: `org.signal.glide.decryptableuri.DecryptableUri`
and Glide 5.x (their `lib:glide`), which `MediaUtil` needs for every decryptable URI path.

### Resources

The files reference 126 resources through `R`, and none of them is in `android/res` today:

- 85 strings, e.g. `DateUtils_just_now`, `DateUtils_today`, `CommunicationActions_call`,
  `ConversationFragment_delete_for_everyone`, `AttachmentSaver__cant_save_media`,
  `HelpFragment__support_info`, `SupportEmailUtil_support_email`.
- 11 plurals (`DateUtils_minutes_ago_content_description`, `SaveAttachment_saved_success`, ...).
- 11 styles, all of them their `Signal_DayNight_*` themes used by the seven `Dynamic*Theme` classes.
- 7 ids, 5 layouts (`top_toast_popup`, `progress_dialog`, `circular_progress_material_button`,
  `null_recyclerview_header`, `base_settings_header_item`), 3 colors, 2 dimens, 2 styleables.

Those resources live in their `app/src/main/res`; they are not part of this package and were not
copied. The two core-ui ones that do exist here (`LearnMoreTextView_learn_more`,
`signal_colorOnSurface`) are in `android/res` from the ui port.

### BuildConfig fields

The six files above read twelve fields from their generated `BuildConfig`, none of which our module
generates today: `APPLICATION_ID`, `VERSION_CODE`, `VERSION_NAME`, `DEBUG`,
`BUILD_DISTRIBUTION_TYPE`, `BUILD_VARIANT_TYPE`, `BUILD_ENVIRONMENT_TYPE`, `SIGNAL_SFU_URL`,
`SIGNAL_STAGING_SFU_URL`, `STRIPE_PUBLISHABLE_KEY`, `STRIPE_BASE_URL`, `TRACING_ENABLED`.
`android/app/build.gradle` does not turn `buildConfig` on at all, so `com.devicehealth.app.BuildConfig`
does not exist yet either.

## Build wiring (deployer)

- `../util-port` in `java.srcDirs` and in `kotlin.srcDirs`. Nothing else.
- No manifest entry, no dependency, no resource: this package is a library of classes and views
  their screens inflate, and their layouts are not here.
- The database layer in `store-port` imports ten of these files: `MediaUtil`, `FileUtils`,
  `ImageCompressionUtil`, `DateUtils`, `MessageConstraintsUtil`, `SignalTrace`, `ConversationUtil`,
  and the `isStory`, `isPoll`, `isScheduled` extensions. Those `store-port` files are Kotlin and
  `kotlin.srcDirs` does not include `../store-port`, which is why they do not break main's build today; the day it
  does, this directory has to be in both source sets and the packages above have to exist.

## Duplication

- `CustomDrawWrapper.kt` and `ViewExtensions.kt` are already compiled in `editor-port` (that
  directory is in both source sets) and are byte-identical to their source, so they were **not**
  copied here. A second copy would define the same two classes twice.
- `android/staged/editor/fragment/` holds identical copies of `MediaUtil.java`,
  `SaveAttachmentUtil.kt`, `SystemWindowInsetsSetter.kt` and `views/SimpleProgressDialog.java`;
  `android/staged/editor/porting/` holds edited copies of `MediaUtil.java`, `SaveAttachmentUtil.kt`
  and `views/SimpleProgressDialog.java`. Neither staged directory is in `srcDirs`. Delete both
  copies when this directory is wired, as `MERGE-NOTES.md` already says for `SaveAttachmentUtil`.
- `port/bubbles` carries 96 of these files byte-identical under
  `android/bubble-port/org/thoughtcrime/securesms/util/`, plus 5 that were **edited** there:
  `AvatarUtil.java` (adds `isIconCompatContentUriBased()`), `MessageConstraintsUtil.kt` (calls
  `hasVoiceNote()` instead of `hasAudio()`), `MessageRecordUtil.kt` (adds `hasVoiceNote()`),
  `SignalLocalMetrics.java` (adds `onDeferred()`) and `SignalUncaughtExceptionHandler.java` (calls
  `ConnectionCooldown.recordCrashOrConnectionFailure()`). The copies here are their verbatim files;
  the five edits belong to the bubble port's own code and will have to move there when one copy of
  each file is kept.
- `port/global-search` carries 13 of these files byte-identical under
  `android/search-port/org/thoughtcrime/securesms/util/` (`SearchUtil` and the `adapter/mapping/`
  set, including `BindingFactory`, `BindingViewHolder`, `MappingDiffCallback`).
- `port/save-share` carries `SaveAttachmentUtil.kt`, which differs only in the app-name edit above.

## What could not be ported as-is

- Nothing in the package was rewritten, dropped or approximated. Every file that needs a class this
  repo does not have is here unchanged, and the missing class is listed above instead.
- `Environment.kt` keeps their hardcoded `GOOGLE_PLAY_BILLING_APPLICATION_ID = "org.thoughtcrime.securesms"`,
  so `supportsGooglePlayBilling()` is false for this app id. That is their behaviour, not a brand
  string, and changing it would be inventing behaviour; it needs a decision of its own.
- `MediaUtil.java` cannot compile without their `mms`, `attachments` and `database` packages, which
  are ported and parked in `attachments-port` and `store-port` but not compiled.

## Compilation

This sandbox has no Android SDK and no Gradle, so the package was not compiled. What was checked:
all 174 files are byte-identical to their source apart from the 55 lines listed above; every `R`
reference in them is enumerated above and none resolves yet; every import that is neither in this
package nor in the compiled tree is in the lists above.
