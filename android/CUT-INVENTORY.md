# What can come out of this app, measured on `build/next4` (`bcafe980`)

His list: stories, groups, calls, donations, subscriptions. This file is the measurement before any
deletion: every file group, manifest entry, service, job, notification channel, permission and
settings row each one drags, and the decision for each. Read it against `CUT-LOG.md`, which is what
has already been cut on the `integration/chat` line - this tree is a different head and still carries
some of it.

## The one finding that changes the plan: no permission belongs to a cut feature

The manifest asks for 22 permissions. Not one of them exists for stories, groups, calls, donations or
subscriptions:

| permission | who needs it | verdict |
| --- | --- | --- |
| `RECORD_AUDIO` | voice notes (`AudioRecorder`, the recording session) | keep - he uses voice notes |
| `CAMERA` | `CameraActivity`, the capture path | keep - he uses the camera |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | the location attachment (`PlacePickerActivity`) | keep unless he drops location attachments |
| `READ_CONTACTS` | contact search and the system-contact row | keep |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` | the picker, the saver | keep |
| `POST_NOTIFICATIONS`, `VIBRATE`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `FOREGROUND_SERVICE*`, `ACCESS_NETWORK_STATE`, `INTERNET` | the health page, the watch service, the socket, media playback | keep |
| `USE_BIOMETRIC` | **the biometric unlock feature** - `BioUnlock.java` calls `android.hardware.biometrics.BiometricManager.canAuthenticate(BIOMETRIC_WEAK)` and `androidx.biometric.BiometricManager.canAuthenticate(...)`, and `BioPrompt28.java` builds a `BiometricPrompt` | **keep** - see the note under this table |

So the "set of permissions" each feature drags is, for all five, empty. Cutting them buys surface,
APK size and jobs, not permissions.

### Correction, 2026-12-25: `USE_BIOMETRIC` is not dead weight

An earlier reading of this file said nothing in the tree names `USE_BIOMETRIC`, and that is true only
of the string: no source file writes `Manifest.permission.USE_BIOMETRIC`. The feature is there all the
same. `java/com/devicehealth/app/BioUnlock.java` asks `android.hardware.biometrics.BiometricManager`
and `androidx.biometric.BiometricManager` whether a `BIOMETRIC_WEAK` authenticator is available, and
`BioPrompt28.java` builds a `BiometricPrompt` from API 28 up. `androidx.biometric` returns an error from
`canAuthenticate` when the app has not declared the permission, so removing it does not shrink the app:
it turns biometric unlock into a switch that never works and never says why. It stays unless the unlock
feature itself is removed first, and that is a product decision, not a cut.

## Notification channels: already collapsed

`NotificationChannels.java` has exactly two real channels, `DEVICE_ALERTS` and `DEVICE_BACKUP`;
`CALLS`, `FAILURES`, `APP_UPDATES` and `OTHER` are constants that alias `DEVICE_ALERTS`. There is no
story channel and no group channel. Cutting calls therefore changes no channel - only the `CALLS`
constant becomes unused.

## Calls - 49 files, one dependency, 6 jobs, 1 manifest activity

- code: `bubble-port/.../service/webrtc/` (7), `bubble-port/.../components/webrtc/` (2),
  `bubble-port/.../calls/` (4), `bubble-port/.../service/webrtc/links/` (kept: `CallLinkRoomId` is a
  column on `Recipient`), `CallNotificationBuilder`, `SignalCallManager`, `ActiveCallManager`.
- dependency: `org.signal:ringrtc-android:2.78.2` (`android/app/build.gradle:222`) - the only reason
  the APK carries ringrtc.
- jobs: `CallLinkUpdateSendJob`, `CallLogEventSendJob`, `CallQualitySurveySubmissionJob`,
  `GroupCallUpdateSendJob`, `MultiDeviceCallLinkSyncJob`, plus the migrations
  `SyncCallLinksMigrationJob`, `EnableMutedCallsMigrationJob`, `GroupCallPeekJobDataMigration`.
- manifest: `CallInfoActivity` (the only call activity still declared).
- channel: none (see above). Permissions: none.
- **Decision: cut.** `cut/calls` (`9494ce9f`, two commits) already does exactly this and is folded in
  rather than redone.

## Stories - 22 files, 2 jobs, 1 migration, no manifest entry, no channel

- code: `stories-port/` (9), `bubble-port/.../stories/` (3, incl. `viewer/StoryViewerActivity` -
  **not declared in the manifest**, so it has no entry point), `avatar/StoryRing`, `messages/
  StorySendUtil`, `messages/StoryMessageProcessor`, `keyvalue/StorySend`, `keyvalue/StoryValues`,
  `mediasend/v2/text/StoryTextBackgroundColors`, `contacts/paged/collections/StoriesSearchCollection`,
  `service/ExpiringStoriesManager`, `service/ExpiringArchivedStoriesManager`.
- jobs: `MultiDeviceStorySendSyncJob`, `StoryOnboardingDownloadJob`; migration
  `StoryViewedReceiptsStateMigrationJob`.
- database: `StorySendTable`, `SentStorySyncManifest`, the model (`StoryViewState`, `StoryType`,
  `StoryResult`, `ParentStoryId`) and five schema migrations (V151, V152, V153, V161, V305).
- resources: `stories-res/`, three story-ring drawables in `avatar-res/`, `stories_28.json`.
- entry points that exist today: the story ring on the chat header (data-driven, never populated) and
  `IndividualSettingsEvent.AddToStoryClicked`, whose handler is already `{}`.
- **Decision: cut the screens, services, jobs and the ring; keep the database table, the model and the
  migrations.** A schema migration that has shipped cannot be deleted - the phone has the column - and
  `MessageRecord` names `StoryType`. Deleting them is a database change, which is not this task.

## Groups - 151 files, 12 jobs, 3 migrations, 2 manifest activities

- code: `groups-port/` (40: the model `GroupId`/`GroupManager`/`LiveGroup`, plus `ui/`),
  `bubble-port/.../groups/` (22: `ui/`, `memberlabel/`), the group screens in
  `recipients-ui-port`, `contacts/management/`, `groups/ui/managegroup/**`.
- jobs: `AvatarGroupsV1DownloadJob`, `AvatarGroupsV2DownloadJob`, `DeleteGroupDataAfterSendJob`,
  `ForceUpdateGroupV2Job`, `ForceUpdateGroupV2WorkerJob`, `GroupCallUpdateSendJob`,
  `GroupDeletedBackfillWorkerJob`, `GroupV2UpdateSelfProfileKeyJob`, `LeaveGroupV2Job`,
  `LeaveGroupV2WorkerJob`, `PushGroupSendJob`, `PushGroupSilentUpdateSendJob`,
  `RefreshGroupsAfterRestoreJob`, `RequestGroupV2InfoJob`, `RequestGroupV2InfoWorkerJob`; migrations
  `GroupDeletedBackfillMigrationJob` and friends.
- manifest: `ManagePendingAndRequestingMembersActivity`, `MemberLabelActivity`.
- entry points: the groups-in-common section and "add to a group" row in the chat settings, the
  `GROUP` arm of `ConversationSettingsFragment` (already `Unit`), the group arms of
  `ConversationSettingsAction`.
- **Decision: cut the screens, the jobs and the two activities; keep the model.** `GroupId` is a
  column on `Recipient`, `ConversationRepository` and the database name it, and this is the same
  reason calls kept `CallLinkRoomId`: removing a model means editing the conversation and the schema,
  which is a different job from removing a screen.

## Donations, subscriptions, badges - 150 files

- `donations-port/` (22: payment sources, Stripe, PayPal, Google Pay, IDEAL, SEPA, permits),
  `donations-res/`, `badges-port/` (16), the subscription screens under
  `settings-port/.../app/subscription/**`, `BadgeImageView`/`BadgeImageSize`, the gift flow,
  `RefreshDonationSubscriptionStatusJob`, `DonationReceiptRedemptionJobMigration`, `InAppPayment*`
  jobs, `InAppPaymentTable`, `donation_webview_fragment`.
- permissions: none. channels: none.
- **Decision: cut the lot, and keep the four type files the kept code names** (`InAppPaymentType`,
  `PaymentSourceType`, `StripeDeclineCode`, `StripeFailureCode`), which is the shape the
  `integration/chat` line already used.

## Stickers - 82 files, not on his list

Sticker management and the pack preview are already gone on the other line; the keyboard's sticker
tab stays here because it is what he sees when a sticker arrives. Not cutting without a word from him.

## Order of work, each step its own commit

1. calls (`cut/calls` folded in) - the biggest single win, already written, and it drops a dependency.
2. stories - screens, services, jobs, ring; keep the table and the model.
3. groups - screens, jobs, two activities; keep the model.
4. donations/subscriptions/badges - the lot, minus the four type files.
5. the harness baseline numbers after each step, so a red build is never read as mine.

Nothing here touches the crypto, the message format, the server, the chat, the account screen, the
linking, the recovery, the media picker or the settings he uses.
