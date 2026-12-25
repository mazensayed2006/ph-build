# Their `backup` package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their
`app/src/main/java/org/thoughtcrime/securesms/backup` package: **113 files, 22,945 lines**. I measured it
myself at that commit (`find` over the package, `cat` through `wc -l`): 113 files, 22,945 lines in the main
source set. Nothing here is drawn, rewritten or approximated. `diff -r` against the tarball of that commit
reports no difference except the 38 declared lines listed below.

The commit is 8.40.2: `app/build.gradle.kts:34` at `c05596c` reads `val canonicalVersionName = "8.40.2"`.

## Where it sits

`android/backup-port/org/thoughtcrime/securesms/backup/`, their own package path, following the rule in
`android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/` directory and is **not**
in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles. No file outside this directory is
touched.

## What it is

Their whole backup engine, in two generations.

- The passphrase-based local backup that their app has carried since the beginning: `FullBackupExporter`,
  `FullBackupImporter`, `FullBackupBase`, `BackupFrameOutputStream`, `BackupRecordInputStream`,
  `BackupVersions`, `BackupVerifier`, `BackupDialog`, the passphrase formatter, the progress and state types.
- The v2 message-backup layer: the `exporters/` and `importer/` for chats, chat items, contacts, groups,
  calls, call links, distribution lists and ad-hoc calls; the `processor/` set that walks a restored frame
  stream into the database (account data, recipients, chat folders, stickers, notification profiles); the
  `database/` table extensions the exporters and processors write through; `local/ArchiveFileSystem` and
  `local/LocalArchiver` for the on-device archive; `stream`-facing helpers; and the `ui/` tree, which is
  their paid "Signal Secure Backups" subscription flow: the education, key-record and key-verify screens,
  the recovery-key warning sheets, the status banners and rows, and the upsell sheets.

## The package, measured

| package | files | lines |
| --- | --- | --- |
| `org.thoughtcrime.securesms.backup` | 17 | 2,754 |
| `org.thoughtcrime.securesms.backup.v2` | 14 | 3,926 |
| `org.thoughtcrime.securesms.backup.v2.database` | 9 | 638 |
| `org.thoughtcrime.securesms.backup.v2.exporters` | 5 | 2,663 |
| `org.thoughtcrime.securesms.backup.v2.importer` | 7 | 1,992 |
| `org.thoughtcrime.securesms.backup.v2.local` | 2 | 1,040 |
| `org.thoughtcrime.securesms.backup.v2.processor` | 10 | 1,384 |
| `org.thoughtcrime.securesms.backup.v2.ui` | 12 | 1,979 |
| `org.thoughtcrime.securesms.backup.v2.ui.status` | 6 | 1,119 |
| `org.thoughtcrime.securesms.backup.v2.ui.subscription` | 19 | 4,173 |
| `org.thoughtcrime.securesms.backup.v2.ui.verify` | 4 | 254 |
| `org.thoughtcrime.securesms.backup.v2.ui.warning` | 5 | 351 |
| `org.thoughtcrime.securesms.backup.v2.util` | 3 | 672 |
| **total** | **113** | **22,945** |

Their own tree files two of these under a package that does not match their directory:
`v2/exporters/AdHocCallArchiveExporter.kt` and `v2/exporters/CallLinkArchiveExporter.kt` both declare
`package org.thoughtcrime.securesms.backup.v2.database`. That is theirs, Kotlin allows it, and it is kept
verbatim. It is not an edit of mine and needs none.

## The files

| file | lines |
| --- | --- |
| `ArchiveUploadProgress.kt` | 392 |
| `BackupCountQueries.kt` | 27 |
| `BackupCreationProgress.kt` | 51 |
| `BackupDialog.java` | 187 |
| `BackupEvent.java` | 39 |
| `BackupFileIOError.java` | 90 |
| `BackupFrameOutputStream.java` | 244 |
| `BackupRecordInputStream.java` | 224 |
| `BackupVerifier.kt` | 92 |
| `BackupVersions.kt` | 21 |
| `DeletionState.kt` | 82 |
| `FullBackupBase.java` | 37 |
| `FullBackupExporter.java` | 678 |
| `FullBackupImporter.java` | 450 |
| `LocalExportProgress.kt` | 26 |
| `PassphraseAsYouTypeFormatter.java` | 74 |
| `RestoreState.kt` | 40 |
| `v2/ArchiveDatabaseExecutor.kt` | 62 |
| `v2/ArchiveErrorCases.kt` | 361 |
| `v2/ArchiveRestoreProgress.kt` | 409 |
| `v2/ArchiveRestoreProgressState.kt` | 75 |
| `v2/ArchiveTypeAliases.kt` | 10 |
| `v2/ArchiveValidator.kt` | 147 |
| `v2/BackupFrequency.kt` | 34 |
| `v2/BackupRepository.kt` | 2342 |
| `v2/BackupRestoreManager.kt` | 56 |
| `v2/DatabaseAttachmentArchiveUtil.kt` | 207 |
| `v2/LibSignalJsonBackupWriter.kt` | 62 |
| `v2/MessageBackupTier.kt` | 46 |
| `v2/RestoreV2Event.kt` | 23 |
| `v2/SignalStoreArchiveCacheStore.kt` | 92 |
| `v2/database/AttachmentTableArchiveExtensions.kt` | 14 |
| `v2/database/CallLinkTableArchiveExtensions.kt` | 19 |
| `v2/database/CallTableArchiveExtensions.kt` | 19 |
| `v2/database/DistributionListTablesArchiveExtensions.kt` | 40 |
| `v2/database/MessageTableArchiveExtensions.kt` | 231 |
| `v2/database/RecipientTableArchiveExtensions.kt` | 165 |
| `v2/database/ThreadTableArchiveExtensions.kt` | 46 |
| `v2/exporters/AdHocCallArchiveExporter.kt` | 42 |
| `v2/exporters/CallLinkArchiveExporter.kt` | 62 |
| `v2/exporters/ChatArchiveExporter.kt` | 86 |
| `v2/exporters/ChatItemArchiveExporter.kt` | 2112 |
| `v2/exporters/ContactArchiveExporter.kt` | 170 |
| `v2/exporters/DistributionListArchiveExporter.kt` | 128 |
| `v2/exporters/GroupArchiveExporter.kt` | 167 |
| `v2/importer/AdHodCallArchiveImporter.kt` | 45 |
| `v2/importer/CallLinkArchiveImporter.kt` | 63 |
| `v2/importer/ChatArchiveImporter.kt` | 81 |
| `v2/importer/ChatItemArchiveImporter.kt` | 1414 |
| `v2/importer/ContactArchiveImporter.kt` | 140 |
| `v2/importer/DistributionListArchiveImporter.kt` | 74 |
| `v2/importer/GroupArchiveImporter.kt` | 175 |
| `v2/local/ArchiveFileSystem.kt` | 552 |
| `v2/local/LocalArchiver.kt` | 488 |
| `v2/processor/AccountDataArchiveProcessor.kt` | 567 |
| `v2/processor/AdHocCallArchiveProcessor.kt` | 41 |
| `v2/processor/ChatArchiveProcessor.kt` | 58 |
| `v2/processor/ChatFolderArchiveProcessor.kt` | 158 |
| `v2/processor/ChatItemArchiveProcessor.kt` | 48 |
| `v2/processor/FavoriteStickerArchiveProcessor.kt` | 96 |
| `v2/processor/HiddenStickerPackArchiveProcessor.kt` | 65 |
| `v2/processor/InstalledStickerPackArchiveProcessor.kt` | 66 |
| `v2/processor/NotificationProfileArchiveProcessor.kt` | 144 |
| `v2/processor/RecipientArchiveProcessor.kt` | 141 |
| `v2/ui/BackupAlertBottomSheet.kt` | 587 |
| `v2/ui/BackupAlertDelegate.kt` | 65 |
| `v2/ui/BackupAlertSheetComponents.kt` | 227 |
| `v2/ui/BackupSetupCompleteBottomSheet.kt` | 127 |
| `v2/ui/BackupUpsellBottomSheet.kt` | 236 |
| `v2/ui/BackupsIconColors.kt` | 43 |
| `v2/ui/CouldNotCompleteBackupRestoreSheet.kt` | 80 |
| `v2/ui/CreateBackupBottomSheet.kt` | 157 |
| `v2/ui/DownloadYourBackupTodayDialog.kt` | 81 |
| `v2/ui/MediaBackupsAreOffBottomSheet.kt` | 176 |
| `v2/ui/NoManualBackupBottomSheet.kt` | 82 |
| `v2/ui/NoRemoteStorageSpaceAvailableBottomSheet.kt` | 118 |
| `v2/ui/status/ArchiveRestoreStatusBannerView.kt` | 368 |
| `v2/ui/status/ArchiveUploadStatusBannerView.kt` | 280 |
| `v2/ui/status/ArchiveUploadStatusBannerViewEvents.kt` | 12 |
| `v2/ui/status/ArchiveUploadStatusBannerViewState.kt` | 33 |
| `v2/ui/status/BackupCreateErrorRow.kt` | 141 |
| `v2/ui/status/BackupStatusRow.kt` | 285 |
| `v2/ui/subscription/BackupKeyRotationDialogs.kt` | 85 |
| `v2/ui/subscription/BackupUpgradeAvailabilityChecker.kt` | 36 |
| `v2/ui/subscription/ConfirmRecoveryKeyBottomSheet.kt` | 85 |
| `v2/ui/subscription/EnterKeyScreen.kt` | 177 |
| `v2/ui/subscription/GooglePlayServicesAvailability.kt` | 231 |
| `v2/ui/subscription/MessageBackupsCheckoutActivity.kt` | 57 |
| `v2/ui/subscription/MessageBackupsConfirmRecoveryKeyScreen.kt` | 217 |
| `v2/ui/subscription/MessageBackupsEducationScreen.kt` | 192 |
| `v2/ui/subscription/MessageBackupsFlowFragment.kt` | 379 |
| `v2/ui/subscription/MessageBackupsFlowState.kt` | 48 |
| `v2/ui/subscription/MessageBackupsFlowViewModel.kt` | 435 |
| `v2/ui/subscription/MessageBackupsKeyEducationScreen.kt` | 397 |
| `v2/ui/subscription/MessageBackupsKeyRecordScreen.kt` | 844 |
| `v2/ui/subscription/MessageBackupsKeyVerifyScreen.kt` | 226 |
| `v2/ui/subscription/MessageBackupsSignalLoginDetailsViewModel.kt` | 108 |
| `v2/ui/subscription/MessageBackupsStage.kt` | 46 |
| `v2/ui/subscription/MessageBackupsType.kt` | 34 |
| `v2/ui/subscription/MessageBackupsTypeFeature.kt` | 72 |
| `v2/ui/subscription/MessageBackupsTypeSelectionScreen.kt` | 504 |
| `v2/ui/verify/ConfirmBackupKeyDisplayFragment.kt` | 30 |
| `v2/ui/verify/ForgotBackupKeyFragment.kt` | 41 |
| `v2/ui/verify/ForgotBackupKeyViewModel.kt` | 24 |
| `v2/ui/verify/VerifyBackupKeyActivity.kt` | 159 |
| `v2/ui/warning/RecoveryKeyDetector.kt` | 35 |
| `v2/ui/warning/RecoveryKeyPasteGuard.kt` | 51 |
| `v2/ui/warning/RecoveryKeyPasteWarningFragment.kt` | 80 |
| `v2/ui/warning/RecoveryKeyWarningSheetContent.kt` | 172 |
| `v2/ui/warning/RecoveryKeyWarningSheetEvent.kt` | 13 |
| `v2/util/ArchiveConverterExtensions.kt` | 297 |
| `v2/util/ChatStyleConverter.kt` | 270 |
| `v2/util/FrameExtensions.kt` | 105 |

## Declared edits

**38 lines in 33 files.** Every other file in this directory is byte identical to their source, copyright
and SPDX headers included, as every earlier port here keeps them.

Both edits are the same two import lines, and nothing else in the package was touched:

- their `org.thoughtcrime.securesms.R` is this app's `com.devicehealth.app.R` (30 import lines in 30 files,
  plus the 6 fully-qualified references in `v2/ui/MediaBackupsAreOffBottomSheet.kt`, which imports no `R`);
- their `org.thoughtcrime.securesms.BuildConfig` is this app's `com.devicehealth.app.BuildConfig` (2 files).

This app's `namespace` is `com.devicehealth.app` (`android/app/build.gradle:16`), so it has one `R` and one
`BuildConfig` and neither of theirs exists. Their resource keys inside those references are untouched.

| file | line | theirs | here |
| --- | --- | --- | --- |
| `ArchiveUploadProgress.kt` | 26 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `BackupDialog.java` | 27 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `BackupFileIOError.java` | 18 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `v2/ArchiveRestoreProgress.kt` | 33 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `v2/BackupRepository.kt` | 91 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/BackupAlertBottomSheet.kt` | 45 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/BackupAlertSheetComponents.kt` | 37 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/BackupSetupCompleteBottomSheet.kt` | 36 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/BackupUpsellBottomSheet.kt` | 45 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/CouldNotCompleteBackupRestoreSheet.kt` | 15 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/CreateBackupBottomSheet.kt` | 33 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/DownloadYourBackupTodayDialog.kt` | 18 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/MediaBackupsAreOffBottomSheet.kt` | 102 | `imageVector = ImageVector.vectorResource(id = org.thoughtcrime.securesms.R.drawable.image_signal_backups),` | `imageVector = ImageVector.vectorResource(id = com.devicehealth.app.R.drawable.image_signal_backups),` |
| `v2/ui/MediaBackupsAreOffBottomSheet.kt` | 121 | `text = stringResource(org.thoughtcrime.securesms.R.string.BackupAlertBottomSheet__your_backups_subscription_expired),` | `text = stringResource(com.devicehealth.app.R.string.BackupAlertBottomSheet__your_backups_subscription_expired),` |
| `v2/ui/MediaBackupsAreOffBottomSheet.kt` | 127 | `text = pluralStringResource(id = org.thoughtcrime.securesms.R.plurals.BackupAlertBottomSheet__your_backup_plan_has_expired, daysUntilDeletion, daysUntilDeletion),` | `text = pluralStringResource(id = com.devicehealth.app.R.plurals.BackupAlertBottomSheet__your_backup_plan_has_expired, daysUntilDeletion, daysUntilDeletion),` |
| `v2/ui/MediaBackupsAreOffBottomSheet.kt` | 134 | `text = stringResource(id = org.thoughtcrime.securesms.R.string.BackupAlertBottomSheet__you_can_begin_paying_for_backups_again),` | `text = stringResource(id = com.devicehealth.app.R.string.BackupAlertBottomSheet__you_can_begin_paying_for_backups_again),` |
| `v2/ui/MediaBackupsAreOffBottomSheet.kt` | 147 | `Text(text = stringResource(org.thoughtcrime.securesms.R.string.BackupAlertBottomSheet__subscribe_for_s_month, pricePerMonth))` | `Text(text = stringResource(com.devicehealth.app.R.string.BackupAlertBottomSheet__subscribe_for_s_month, pricePerMonth))` |
| `v2/ui/MediaBackupsAreOffBottomSheet.kt` | 155 | `Text(text = stringResource(id = org.thoughtcrime.securesms.R.string.BackupAlertBottomSheet__not_now))` | `Text(text = stringResource(id = com.devicehealth.app.R.string.BackupAlertBottomSheet__not_now))` |
| `v2/ui/NoManualBackupBottomSheet.kt` | 18 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/NoRemoteStorageSpaceAvailableBottomSheet.kt` | 25 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/warning/RecoveryKeyPasteWarningFragment.kt` | 15 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/warning/RecoveryKeyWarningSheetContent.kt` | 39 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/BackupKeyRotationDialogs.kt` | 13 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/ConfirmRecoveryKeyBottomSheet.kt` | 25 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/EnterKeyScreen.kt` | 47 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/GooglePlayServicesAvailability.kt` | 16 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/MessageBackupsConfirmRecoveryKeyScreen.kt` | 51 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/MessageBackupsEducationScreen.kt` | 36 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/MessageBackupsFlowFragment.kt` | 47 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/MessageBackupsKeyEducationScreen.kt` | 51 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/MessageBackupsKeyRecordScreen.kt` | 83 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/MessageBackupsKeyVerifyScreen.kt` | 40 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/subscription/MessageBackupsTypeSelectionScreen.kt` | 62 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/status/ArchiveRestoreStatusBannerView.kt` | 43 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/status/ArchiveUploadStatusBannerView.kt` | 45 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/status/BackupCreateErrorRow.kt` | 38 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/status/BackupStatusRow.kt` | 28 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `v2/ui/verify/VerifyBackupKeyActivity.kt` | 29 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |

## Duplicates

**`android/bubble-port/org/thoughtcrime/securesms/backup/` already holds 43 files of this same package**
(10,819 lines), from the `port/bubbles` branch, now merged into main. It is a partial copy and it is older:

- 37 of the 43 are byte identical to this port.
- 4 differ only in the `R` import: that copy still says `org.thoughtcrime.securesms.R`, which is the same
  edit made earlier and less completely.
- 2 differ in behaviour, and this is the important part. `v2/importer/ContactArchiveImporter.kt` and
  `v2/importer/GroupArchiveImporter.kt` in bubble-port write `RecipientTable.BLOCKED_AT` unconditionally,
  while `c05596c` writes `0` when the record is not blocked. bubble-port's copies came from an earlier
  commit than `c05596c`.

This directory is the complete, verbatim copy of the package at `c05596c` and it should be the one that
counts. bubble-port's subtree is outside my package, so I did not touch it: **delete
`android/bubble-port/org/thoughtcrime/securesms/backup/` at wiring time**, the way `mms-port` handled its
duplicates, and take this directory.

**`org.signal.archive` is a different package** and nothing here duplicates it. Their archive library is 14
files under `lib/archive/`, already ported on branch `port/archive` at
`android/archive-port/org/signal/archive/`. Not one of the 113 files here shares a path with it. What this
package takes from it:

- `org.signal.archive.local.ArchivedFilesReader` and `ArchivedFilesWriter`, imported by
  `v2/local/ArchiveFileSystem.kt` and `v2/local/LocalArchiver.kt`, are in that port already.
- `org.signal.archive.proto.*` (55 imports) and `org.signal.archive.local.proto.{FilesFrame,Metadata}` are
  generated classes, not source. `Backup.proto` and `LocalArchive.proto` are already in
  `android/protowire/archive/` byte identical to `c05596c`, and `android/app/build.gradle:162` already lists
  `../protowire/archive` in the wire `srcDir` set. Nothing to add.

## Brand: what is left for the res stage

`RESOURCES.md` next to this file lists all **299** resource references this package makes, grouped by type,
with the **36** string and plural bodies that name their app or advertise their product, quoted so the res
stage can replace each one. No key was renamed: `android/MERGE-NOTES.md` settles that the jobs-mms renames
stand and no port renames another key.

Three things in the code itself are theirs and name their brand. I left all three exactly as they are rather
than invent a replacement:

| file | line | what it is |
| --- | --- | --- |
| `v2/database/RecipientTableArchiveExtensions.kt` | 162 | `setProfileName(releaseChannelId, ProfileName.asGiven("Signal"))` — the contact name of their release channel, a string a person sees in a chat list. This is the same case `android/MERGE-NOTES.md` already records for `CreateReleaseChannelJob`, in a second place. |
| `v2/ui/subscription/MessageBackupsTypeSelectionScreen.kt` | 271 | `body = "To subscribe to Signal Secure Backups, please sign into the Google Play store."` — a hardcoded English body in the source, not a resource, shown in a dialog when Play services are missing. |
| `v2/local/ArchiveFileSystem.kt` | 54 | `const val MAIN_DIRECTORY_NAME = "SignalBackups"` — the on-device folder their archives are written to, a name a person sees in a file manager. Renaming it is a data-layout decision for whoever owns the restore path, not a port edit. |

## What it resolves against today

2,455 import lines, 914 distinct. Of the distinct ones: 317 platform (`java`, `javax`, `kotlin`, `android`,
`androidx`, `kotlinx`), 39 from artifacts (`org.whispersystems.signalservice`, `org.signal.libsignal`,
`org.signal.ringrtc`, `okio`, `arrow-core`, `net.zetetic` sqlcipher, `com.google.android` play services and
material, `org.json`), 294 that resolve to source already somewhere in this tree (45 of them inside this
package), 2 that are this app's own generated `R` and `BuildConfig`, and 217 that point at their code this
tree does not have. Of those 217, 57 are the generated proto classes above, so **160 are real source gaps**.

## What is still missing

| area | imports | where it stands |
| --- | --- | --- |
| `org.thoughtcrime.securesms.database` | 30 | `port/database` carries 316 files under `securesms/database/`; not in main |
| `org.thoughtcrime.securesms.components` | 16 | main has 101 files under `securesms/components/`; the rest is ui-port work |
| `org.signal.core.util` | 52 | `port/core-util-jvm` carries 215 files under `core/util`; not in main |
| `org.signal.core.database` | 11 | the same branch and the database layer |
| `org.signal.core.ui` | 6 | their compose UI library module (`org.signal.core.ui.compose`); not ported anywhere yet |
| `org.signal.storageservice.storage` | 9 | their storage service protos and decrypted-group models; libsignal-service and network ports |
| `org.signal.core.models` | 3 | `port/core-util-jvm` |
| `org.signal.network.service` | 3 | `port/network` / `port/signal-service` |
| `org.signal.passwordmanager.*` | 6 | their password-manager library module; not ported anywhere yet |
| `org.signal.signallogin.*` | 5 | their Signal Login library module; not ported anywhere yet |
| `org.signal.storage.*` | 3 | `port/database` |
| `org.signal.appsettings.*` | 2 | their app-settings library module |
| `org.thoughtcrime.securesms.keyvalue` | 3 | `port/keyvalue` |
| `org.thoughtcrime.securesms.util` | 3 | `port/util` |
| `org.thoughtcrime.securesms.billing`, `.payments`, `.compose`, `PassphraseRequiredActivity` | 4 | their payments and compose layers |
| `org.signal.donations.InAppPaymentType`, `org.signal.remoteconfig.RemoteConfig` | 2 | their donations and remote-config modules |

The 56 classes inside their own app package that this tree does not have are all model, table or payments
layer: `Result`, `ChatFolderTable`, `ChatFolderMembershipTable`, `NotificationProfileTable`,
`NotificationProfileScheduleTable`, `NotificationProfileAllowedMembersTable`, `BodyRangeList`, `ChatColor`,
`DecryptedGroupV2Context`, `GV2UpdateDescription`, `MessageExtras`, `RecipientExtras`, `PinnedMessage`,
`PollTerminate`, `ProfileChangeDetails`, `PaymentTombstone`, `PaymentMetaData`, `GiftBadge`, `Wallpaper`,
`SessionSwitchoverEvent`, `ThreadMergeEvent`, `ArchiveMediaItem`, `StickerPackRecordReader`, the
`InAppPayment*` and `DonationError*` set, `BackupStateObserver`, `BackupKeyCredentialManagerHandler`,
`BackupKeySaveState`, `AppSettingsActivity`, `SignalLoginViewDetails*`, `ChatFolderRecord`,
`ArchiveUploadProgressState`, `BackupDownloadNotifierState`, `LocalBackupCreationProgress`, plus the
`DATE_RECEIVED`/`EXPIRES_IN`/`PARENT_STORY_ID`/`SCHEDULED_DATE`/`STORY_TYPE` column constants and the
`isStory`/`isStoryReaction`/`mb`/`serialize`/`toFiatValue`/`recipients` extensions. Most of them arrive with
the database and model layers; the payments ones arrive with their payments package, which is not ported.

## Not ported, on purpose

- **Their tests.** `app/src/test` and `app/src/androidTest` hold 25 files and 4,895 lines for this package
  (`FullBackupExporterTest`, `FullBackupImporterTest`, `ArchiveDatabaseExecutorTest`, the exporter/importer
  and stream tests, the recovery-key detector and view-model tests, and the archive round-trip androidTest).
  They are a separate source set, outside the 113 files measured above, and no port in this tree carries a
  test source set. Say the word and they come as a second directory.
- **Their resources.** Strings, plurals, four layouts (`backup_enable_dialog`, `backup_enable_dialog_v29`,
  `backup_choose_location_dialog`, `enter_backup_passphrase_dialog`), 22 drawables and 12 ids. `RESOURCES.md`
  is the list the res stage works from, under their own keys, with the brand bodies quoted.
- **Their build files.** Nothing of theirs to copy: this package is part of their `app` module.

## Deployer

1. Add `../backup-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`, in the same
   commit that lands the database and model layers this package stands on, never before.
2. Delete `android/bubble-port/org/thoughtcrime/securesms/backup/` (43 files) in that same commit.
3. Manifest entries the package needs when it is wired: `VerifyBackupKeyActivity` and
   `MessageBackupsCheckoutActivity`. The rest of `ui/` is fragments and compose sheets, which need none.
4. Dependencies already declared or listed for other ports: compose, kotlinx-coroutines, okio, arrow-core,
   xerial sqlcipher, guava, libsignal, signal-service, ringrtc, play services. `org.signal.core.ui` and the
   `org.signal.passwordmanager` / `org.signal.signallogin` / `org.signal.appsettings` library modules are
   not declared anywhere yet and are not in this tree.

## It does not compile in this tree yet

It is this layer without the layers it stands on, so it cannot compile. That is why it sits outside the
source sets, the rule this repo already follows for every ported package.
