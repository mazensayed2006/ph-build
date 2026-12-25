# Their `jobs` package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their `org.thoughtcrime.securesms.jobs` package: **205 of its 205 files, 38,586 of its 38,586 lines**. Nothing here is drawn, rewritten or approximated.

## Where it sits

`android/jobs-port/org/thoughtcrime/securesms/jobs/`, their own package path, following the rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/` directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles. No file outside this directory is touched.

Their `JobDatabase.kt` (535 lines) and `PendingRetryReceiptCache.kt` (90 lines) are here too, at
`android/jobs-port/org/thoughtcrime/securesms/database/`, keeping their package. `database-port`
left them out and named this port as their home: they are the job runner's own storage, not a
table, and `dependencies-port` and the job classes reference both.

## What it is

The job layer as their app package holds it: `BaseJob`, `MarkerJob`, `FailingJob`, `FastJobStorage`, `JobManagerFactories`, `MinimalJobSpec`, `SendJobExtensions`, `SendErrorJobResults`, and the job classes themselves: the sends and receipts, the backup and archive runs, multi-device sync, profile, prekey and capability refreshes, sticker and avatar downloads, and the cleanup jobs.

## The files

| file | lines |
| --- | --- |
| `AccountConsistencyWorkerJob.kt` | 115 |
| `AdminDeleteSendJob.kt` | 237 |
| `AnalyzeDatabaseJob.kt` | 100 |
| `ApkUpdateJob.kt` | 247 |
| `ArchiveAttachmentBackfillJob.kt` | 69 |
| `ArchiveAttachmentReconciliationJob.kt` | 619 |
| `ArchiveBackupIdReservationJob.kt` | 92 |
| `ArchiveCommitAttachmentDeletesJob.kt` | 195 |
| `ArchiveCredentialRefreshJob.kt` | 112 |
| `ArchiveThumbnailBackfillJob.kt` | 64 |
| `ArchiveThumbnailUploadJob.kt` | 426 |
| `AttachmentBackfill.kt` | 289 |
| `AttachmentCompressionJob.java` | 464 |
| `AttachmentCopyJob.java` | 116 |
| `AttachmentDownloadJob.kt` | 570 |
| `AttachmentHashBackfillJob.kt` | 111 |
| `AttachmentUploadJob.kt` | 389 |
| `AutomaticSessionResetJob.kt` | 111 |
| `AvatarGroupsV1DownloadJob.java` | 129 |
| `AvatarGroupsV2DownloadJob.java` | 211 |
| `BackfillCollapsedMessageJob.kt` | 143 |
| `BackfillDigestsForDataFileJob.kt` | 98 |
| `BackfillNotifiedStateJob.kt` | 96 |
| `BackupDeleteJob.kt` | 319 |
| `BackupMessagesJob.kt` | 783 |
| `BackupRefreshJob.kt` | 119 |
| `BackupRestoreMediaJob.kt` | 170 |
| `BackupSubscriptionCheckJob.kt` | 402 |
| `BackupTierDowngradeCheckJob.kt` | 121 |
| `BaseJob.java` | 109 |
| `BuildExpirationConfirmationJob.kt` | 92 |
| `CallLinkPeekJob.kt` | 77 |
| `CallLinkUpdateSendJob.kt` | 107 |
| `CallLogEventSendJob.kt` | 130 |
| `CallQualitySurveySubmissionJob.kt` | 130 |
| `CallSyncEventJob.kt` | 260 |
| `CallingAssetsDownloadJob.kt` | 63 |
| `CancelRestoreMediaJob.kt` | 52 |
| `CheckKeyTransparencyJob.kt` | 214 |
| `CheckRestoreMediaLeftJob.kt` | 128 |
| `CheckServiceReachabilityJob.kt` | 105 |
| `CleanPreKeysJob.java` | 61 |
| `ContactDeleteJob.kt` | 94 |
| `ConversationShortcutRankingUpdateJob.kt` | 106 |
| `ConversationShortcutUpdateJob.java` | 107 |
| `CopyAttachmentToArchiveJob.kt` | 301 |
| `CreateReleaseChannelJob.kt` | 123 |
| `DeleteAbandonedAttachmentsJob.kt` | 53 |
| `DeleteGroupDataAfterSendJob.kt` | 72 |
| `DeleteThreadMessagesJob.kt` | 87 |
| `DeprecatedNotificationJob.kt` | 81 |
| `DeviceNameChangeJob.kt` | 74 |
| `DirectoryRefreshJob.java` | 103 |
| `DownloadLatestEmojiDataJob.java` | 392 |
| `E164FormattingJob.kt` | 47 |
| `EmojiSearchIndexDownloadJob.java` | 206 |
| `FailingJob.java` | 47 |
| `FastJobStorage.kt` | 738 |
| `FcmRefreshJob.java` | 170 |
| `FetchRemoteMegaphoneImageJob.kt` | 82 |
| `FontDownloaderJob.kt` | 85 |
| `ForceUpdateGroupV2Job.java` | 88 |
| `ForceUpdateGroupV2WorkerJob.java` | 113 |
| `GenerateAudioWaveFormJob.kt` | 91 |
| `GroupCallPeekJob.java` | 81 |
| `GroupCallPeekWorkerJob.java` | 92 |
| `GroupCallUpdateSendJob.java` | 222 |
| `GroupDeletedBackfillWorkerJob.kt` | 71 |
| `GroupRingCleanupJob.kt` | 58 |
| `GroupSendJobHelper.java` | 92 |
| `GroupV2UpdateSelfProfileKeyJob.java` | 232 |
| `IdentityCheckJob.kt` | 141 |
| `InAppPaymentAuthCheckJob.kt` | 430 |
| `InAppPaymentGiftSendJob.kt` | 176 |
| `InAppPaymentKeepAliveJob.kt` | 453 |
| `InAppPaymentOneTimeContextJob.kt` | 344 |
| `InAppPaymentPayPalOneTimeSetupJob.kt` | 100 |
| `InAppPaymentPayPalRecurringSetupJob.kt` | 81 |
| `InAppPaymentPurchaseTokenJob.kt` | 234 |
| `InAppPaymentRecurringContextJob.kt` | 697 |
| `InAppPaymentRedemptionJob.kt` | 312 |
| `InAppPaymentRetryException.kt` | 13 |
| `InAppPaymentSetupJob.kt` | 257 |
| `InAppPaymentStripeOneTimeSetupJob.kt` | 111 |
| `InAppPaymentStripeRecurringSetupJob.kt` | 125 |
| `IndividualSendJob.kt` | 378 |
| `IndividualSendJobV2.kt` | 526 |
| `JobManagerFactories.java` | 534 |
| `LeaveGroupV2Job.kt` | 56 |
| `LeaveGroupV2WorkerJob.kt` | 77 |
| `LinkedDeviceInactiveCheckJob.kt` | 132 |
| `LocalArchiveJob.kt` | 238 |
| `LocalBackupJob.java` | 258 |
| `LocalBackupJobApi29.java` | 297 |
| `LocalBackupRestoreMediaJob.kt` | 77 |
| `LocalPlaintextArchiveJob.kt` | 240 |
| `MarkerJob.java` | 60 |
| `MessageFetchJob.java` | 178 |
| `MessageSendLogCleanupJob.kt` | 54 |
| `MinimalJobSpec.kt` | 28 |
| `MultiDeviceAttachmentBackfillMissingJob.kt` | 98 |
| `MultiDeviceAttachmentBackfillRequestJob.kt` | 132 |
| `MultiDeviceAttachmentBackfillUpdateJob.kt` | 148 |
| `MultiDeviceBlockedUpdateJob.kt` | 86 |
| `MultiDeviceCallLinkSyncJob.kt` | 79 |
| `MultiDeviceConfigurationUpdateJob.kt` | 117 |
| `MultiDeviceContactSyncJob.kt` | 141 |
| `MultiDeviceContactUpdateJob.kt` | 320 |
| `MultiDeviceDeleteContactSyncJob.kt` | 89 |
| `MultiDeviceDeleteSyncJob.kt` | 412 |
| `MultiDeviceKeysUpdateJob.kt` | 76 |
| `MultiDeviceMessageRequestResponseJob.kt` | 176 |
| `MultiDeviceOutgoingPaymentSyncJob.kt` | 120 |
| `MultiDeviceProfileContentUpdateJob.kt` | 69 |
| `MultiDeviceProfileKeyUpdateJob.kt` | 98 |
| `MultiDeviceReadUpdateJob.kt` | 127 |
| `MultiDeviceStickerPackOperationJob.kt` | 112 |
| `MultiDeviceStickerPackSyncJob.kt` | 88 |
| `MultiDeviceStorageSyncRequestJob.kt` | 69 |
| `MultiDeviceStorySendSyncJob.kt` | 108 |
| `MultiDeviceSubscriptionSyncRequestJob.kt` | 80 |
| `MultiDeviceSyncRequestJob.kt` | 86 |
| `MultiDeviceUsernameChangeSyncJob.kt` | 83 |
| `MultiDeviceVerifiedUpdateJob.kt` | 127 |
| `MultiDeviceViewOnceOpenJob.kt` | 97 |
| `MultiDeviceViewedUpdateJob.kt` | 121 |
| `NewLinkedDeviceNotificationJob.kt` | 94 |
| `NullMessageSendJob.kt` | 160 |
| `OptimizeMediaJob.kt` | 132 |
| `OptimizeMessageSearchIndexJob.kt` | 79 |
| `PaymentLedgerUpdateJob.java` | 125 |
| `PaymentNotificationSendJobV2.kt` | 92 |
| `PaymentSendJob.java` | 258 |
| `PaymentTransactionCheckJob.java` | 168 |
| `PollVoteJob.kt` | 264 |
| `PostRegistrationBackupRedemptionJob.kt` | 164 |
| `PreKeysSyncJob.kt` | 405 |
| `ProfileKeySendJob.java` | 227 |
| `ProfileUploadJob.java` | 93 |
| `ProfileUploadJobV2.kt` | 112 |
| `PushDistributionListSendJob.java` | 243 |
| `PushGroupSendJob.java` | 611 |
| `PushGroupSilentUpdateSendJob.java` | 221 |
| `PushProcessEarlyMessagesJob.kt` | 99 |
| `PushProcessMessageErrorJob.kt` | 106 |
| `PushProcessMessageJob.kt` | 193 |
| `PushSendJob.kt` | 555 |
| `QuoteThumbnailBackfillJob.kt` | 151 |
| `QuoteThumbnailReconstructionJob.kt` | 121 |
| `ReactionSendJob.java` | 303 |
| `RebuildMessageSearchIndexJob.kt` | 58 |
| `ReclaimUsernameAndLinkJob.kt` | 63 |
| `RefreshAttributesJob.java` | 196 |
| `RefreshCallLinkDetailsJob.kt` | 70 |
| `RefreshDonationSubscriptionStatusJob.kt` | 94 |
| `RefreshGroupsAfterRestoreJob.kt` | 84 |
| `RefreshOwnProfileJob.kt` | 503 |
| `RefreshSvrCredentialsJob.kt` | 77 |
| `RemoteConfigRefreshJob.kt` | 89 |
| `RemoteDeleteSendJob.java` | 276 |
| `ReportSpamJob.java` | 142 |
| `RequestGroupV2InfoJob.java` | 95 |
| `RequestGroupV2InfoWorkerJob.java` | 140 |
| `ResendMessageJob.kt` | 251 |
| `ResetSvrGuessCountJob.kt` | 202 |
| `RestoreAttachmentJob.kt` | 597 |
| `RestoreAttachmentThumbnailJob.kt` | 191 |
| `RestoreLocalAttachmentJob.kt` | 223 |
| `RestoreNotificationsJob.kt` | 44 |
| `RestoreOptimizedMediaJob.kt` | 106 |
| `RetrieveCapabilitiesJob.kt` | 234 |
| `RetrieveProfileAvatarJob.java` | 228 |
| `RetrieveProfileJob.kt` | 705 |
| `RetrieveProfileJobV2.kt` | 685 |
| `RetrieveRemoteAnnouncementsJob.kt` | 492 |
| `RetryPendingSendSecondCheckJob.kt` | 66 |
| `RetryPendingSendsJob.kt` | 71 |
| `RotateCertificateJob.java` | 123 |
| `RotateProfileKeyJob.java` | 70 |
| `SendDeliveryReceiptJob.kt` | 186 |
| `SendErrorJobResults.kt` | 144 |
| `SendJobExtensions.kt` | 63 |
| `SendPaymentsActivatedJob.kt` | 72 |
| `SendReadReceiptJob.kt` | 220 |
| `SendRetryReceiptJob.kt` | 159 |
| `SendViewedReceiptJob.kt` | 229 |
| `SenderKeyDistributionSendJob.java` | 162 |
| `ServiceOutageDetectionJob.java` | 98 |
| `StickerDownloadJob.java` | 169 |
| `StickerPackDownloadJob.java` | 262 |
| `StorageAccountRestoreJob.kt` | 169 |
| `StorageForcePushJob.kt` | 249 |
| `StorageRotateManifestJob.kt` | 126 |
| `StorageSyncJob.kt` | 779 |
| `StoryOnboardingDownloadJob.kt` | 196 |
| `SubmitRateLimitPushChallengeJob.java` | 80 |
| `Svr2MirrorJob.kt` | 151 |
| `Svr3MirrorJob.kt` | 139 |
| `SyncSystemContactLinksJob.kt` | 120 |
| `ThreadUpdateJob.java` | 85 |
| `TrimThreadJob.java` | 101 |
| `TypingSendJob.kt` | 157 |
| `UnpinMessageJob.kt` | 224 |
| `UnreadReminderJob.kt` | 246 |
| `UploadAttachmentToArchiveJob.kt` | 430 |

## Declared edits

41 lines in 26 files. Every other file in this directory is byte identical to their source, copyright headers included, as every earlier port here keeps them.

- 28 import lines: their `org.thoughtcrime.securesms.R` and `org.thoughtcrime.securesms.BuildConfig` are this app's `com.devicehealth.app.R` and `com.devicehealth.app.BuildConfig`, because this app has one of each.
- 13 resource references: keys that carried their brand in the name, renamed. `RESOURCES.md` lists them under the new names for the res stage.

| file | line | theirs | here |
| --- | --- | --- | --- |
| `ApkUpdateJob.kt` | 18 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `ArchiveAttachmentReconciliationJob.kt` | 28 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `AttachmentCompressionJob.java` | 26 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `AttachmentUploadJob.kt` | 25 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `BackupMessagesJob.kt` | 35 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `BackupRestoreMediaJob.kt` | 12 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `BuildExpirationConfirmationJob.kt` | 11 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `CreateReleaseChannelJob.kt` | 6 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `CreateReleaseChannelJob.kt` | 92 | `R.drawable.ic_signal_logo_large,` | `R.drawable.ic_app_logo_large,` |
| `DeprecatedNotificationJob.kt` | 14 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `DeprecatedNotificationJob.kt` | 15 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `DeprecatedNotificationJob.kt` | 64 | `.setContentTitle(context.getString(R.string.DeprecatedNotificationJob_update_signal))` | `.setContentTitle(context.getString(R.string.DeprecatedNotificationJob_update_app))` |
| `DeprecatedNotificationJob.kt` | 65 | `.setContentText(context.getString(R.string.DeprecatedNotificationJob_this_version_of_signal_has_expired))` | `.setContentText(context.getString(R.string.DeprecatedNotificationJob_this_version_has_expired))` |
| `IndividualSendJobV2.kt` | 25 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `LocalArchiveJob.kt` | 12 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `LocalArchiveJob.kt` | 61 | `context.getString(R.string.LocalBackupJob_creating_signal_backup),` | `context.getString(R.string.LocalBackupJob_creating_backup),` |
| `LocalBackupJob.java` | 17 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `LocalBackupJob.java` | 115 | `ProgressUpdater       updater      = new ProgressUpdater(context.getString(R.string.LocalBackupJob_verifying_signal_backup));` | `ProgressUpdater       updater      = new ProgressUpdater(context.getString(R.string.LocalBackupJob_verifying_backup));` |
| `LocalBackupJob.java` | 118 | `context.getString(R.string.LocalBackupJob_creating_signal_backup),` | `context.getString(R.string.LocalBackupJob_creating_backup),` |
| `LocalBackupJobApi29.java` | 18 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `LocalBackupJobApi29.java` | 83 | `ProgressUpdater updater = new ProgressUpdater(context.getString(R.string.LocalBackupJob_verifying_signal_backup));` | `ProgressUpdater updater = new ProgressUpdater(context.getString(R.string.LocalBackupJob_verifying_backup));` |
| `LocalBackupJobApi29.java` | 88 | `context.getString(R.string.LocalBackupJob_creating_signal_backup),` | `context.getString(R.string.LocalBackupJob_creating_backup),` |
| `LocalPlaintextArchiveJob.kt` | 16 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `LocalPlaintextArchiveJob.kt` | 77 | `context.getString(R.string.LocalBackupJob_creating_signal_backup),` | `context.getString(R.string.LocalBackupJob_creating_backup),` |
| `MessageFetchJob.java` | 10 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `MessageFetchJob.java` | 125 | `notificationController.set(GenericForegroundService.startForegroundTaskDelayed(context, context.getString(R.string.BackgroundMessageRetriever_checking_for_messages), 300, R.drawable.ic_signal_refresh));` | `notificationController.set(GenericForegroundService.startForegroundTaskDelayed(context, context.getString(R.string.BackgroundMessageRetriever_checking_for_messages), 300, R.drawable.ic_refresh));` |
| `MessageFetchJob.java` | 128 | `notificationController.set(GenericForegroundService.startForegroundTask(context, context.getString(R.string.BackgroundMessageRetriever_checking_for_messages), NotificationChannels.getInstance().OTHER, R.drawable.ic_signal_refresh));` | `notificationController.set(GenericForegroundService.startForegroundTask(context, context.getString(R.string.BackgroundMessageRetriever_checking_for_messages), NotificationChannels.getInstance().OTHER, R.drawable.ic_refresh));` |
| `NewLinkedDeviceNotificationJob.kt` | 8 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `PushSendJob.kt` | 20 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `ResetSvrGuessCountJob.kt` | 9 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `RestoreAttachmentJob.kt` | 29 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `RestoreOptimizedMediaJob.kt` | 9 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `RetrieveRemoteAnnouncementsJob.kt` | 13 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `ServiceOutageDetectionJob.java` | 7 | `import org.thoughtcrime.securesms.BuildConfig;` | `import com.devicehealth.app.BuildConfig;` |
| `Svr2MirrorJob.kt` | 9 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `SyncSystemContactLinksJob.kt` | 13 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `SyncSystemContactLinksJob.kt` | 14 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `SyncSystemContactLinksJob.kt` | 110 | `callPrompt = { e164 -> context.getString(R.string.ContactsDatabase_signal_call_s, e164) },` | `callPrompt = { e164 -> context.getString(R.string.ContactsDatabase_call_s, e164) },` |
| `SyncSystemContactLinksJob.kt` | 111 | `videoCallPrompt = { e164 -> context.getString(R.string.ContactsDatabase_signal_video_call_s, e164) },` | `videoCallPrompt = { e164 -> context.getString(R.string.ContactsDatabase_video_call_s, e164) },` |
| `UnreadReminderJob.kt` | 16 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `UploadAttachmentToArchiveJob.kt` | 24 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |

### The renamed resource keys

| their key | here | what their string or resource says |
| --- | --- | --- |
| `ic_signal_logo_large` | `ic_app_logo_large` | drawable, their app logo |
| `DeprecatedNotificationJob_update_signal` | `DeprecatedNotificationJob_update_app` | "Update Signal" |
| `DeprecatedNotificationJob_this_version_of_signal_has_expired` | `DeprecatedNotificationJob_this_version_has_expired` | "This version of Signal has expired. Tap to update to send and receive messages." |
| `LocalBackupJob_creating_signal_backup` | `LocalBackupJob_creating_backup` | "Creating Signal backup..." |
| `LocalBackupJob_verifying_signal_backup` | `LocalBackupJob_verifying_backup` | "Verifying Signal backup..." |
| `ContactsDatabase_signal_call_s` | `ContactsDatabase_call_s` | "Signal Voice Call %s" |
| `ContactsDatabase_signal_video_call_s` | `ContactsDatabase_video_call_s` | "Signal Video Call %s" |

## Brand

Two user-facing strings inside the code still name their brand, and the rule is to leave the body and report it rather than invent a replacement:

- `ApkUpdateJob.kt:164` `setTitle("Downloading Signal update")` and `:165` `setDescription("Downloading Signal $versionName")`, the notification for their self-update APK download.
- `CreateReleaseChannelJob.kt:82` `ProfileName.asGiven("Signal")`, the profile name they give the release-channel contact.

Internal names stay theirs, the same call `database-port` and `dependencies-port` made: `SignalStore`, `SignalDatabase`, `SignalServiceMessageSender`, the `signal-update.apk` download file name, and the log lines.

## What it resolves against today

4,155 imports in all. 722 are platform (android, androidx, java, kotlin). 49 are third party libraries. 1,423 resolve to their code that is already somewhere in this tree.

## What is still missing

1,933 imports point at their code that is not in this tree yet (one of them is this app's own generated `R`, which the tree does not hold as a source file).

| area | classes | examples |
| --- | --- | --- |
| `org.thoughtcrime.securesms` | 407 | AccountConsistencyMigrationJob, AccountRecordMigrationJob, AccountRecordProcessor, AccountValues, AdminDeleteJobData |
| `org.signal.core` | 66 | ACI, Badge, ByteSize, DeviceName, DeviceNameCipher |
| `org.signal.libsignal` | 46 | BackupForwardSecrecyToken, Badge, BaseUsernameException, ChallengeOption, CheckMode |
| `org.whispersystems.signalservice` | 42 | AddressableMessage, AttachmentData, AttachmentTransferProgress, BackupResponse, BodyRange |
| `org.signal.storage` | 12 | CertificateType, DatabaseSecret, DatabaseSecretProvider, EmojiValues, PhoneNumberDiscoverabilityMode |
| `org.signal.network` | 11 | ArchiveError, GroupSendDestination, IdProfilePair, ManifestIfDifferentVersionResult, ManifestResult |
| `org.signal.donations` | 8 | InAppPaymentType, PaymentSource, PaymentSourceType, StripeApi, StripeIntentAccessor |
| `org.signal.storageservice` | 3 | DecryptedGroup, DecryptedMember, SubmitCallQualitySurveyRequest |
| `org.signal.emoji` | 3 | EmojiData, EmojiImageRequest, EmojiJsonRequest |
| `org.signal.remoteconfig` | 2 | RemoteConfig, serverErrorMaxBackoff |
| `org.signal.contacts` | 2 | ContactLinkConfiguration, SystemContactsRepository |

Their runner core is their `org.thoughtcrime.securesms.jobmanager` package, 65 files: `JobManager`, `Job`, `JobSpec`, `JobStorage`, `JobLogger`, `JobPredicate`, the schedulers and the constraints. It is outside this port's scope and is not in this tree, so every file here imports code that does not exist yet. It is the largest single thing this package needs.

## Resources

Every resource reference that resolves through this app's `R` is listed in `RESOURCES.md` next to this file, under the names this port uses.

## Duplicates

None. No file in this directory has a byte-identical copy anywhere else in the tree.

## Deployer steps

1. Add `../jobs-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`, in the same step as this package's dependency set, per the wiring order in `MERGE-NOTES.md`.

## It does not compile in this tree yet

It is this layer without the layers it stands on, so it cannot compile. That is why it sits outside the source sets, the rule this repo already follows for every ported package.
