# Their `migrations` package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their
`org.thoughtcrime.securesms.migrations` package: **90 of its 90 files, 6,887 of its 6,887 lines**
(51 Kotlin, 39 Java). Every file came out of their tree. Every file is byte identical to theirs
except the six import lines listed under *Declared edits*.

## Where it sits

`android/migrations-port/org/thoughtcrime/securesms/migrations/`, their own package path, following
the rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/`
directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles.
No file outside this directory is touched.

## The copy that was already in the tree, and which one should survive

`android/bubble-port/org/thoughtcrime/securesms/migrations/` already holds 87 of these 90 files:

- **86 are byte identical** to their source and to this directory.
- **1 differs by one line.** `ContactLinkRebuildMigrationJob.kt` there imports
  `com.devicehealth.app.R` where their original imports `org.thoughtcrime.securesms.R`. This
  directory makes the same edit, so the two copies agree.
- **3 are absent there:** `ApplicationMigrationActivity.java`, `MigrationCompleteEvent.java`,
  `MigrationJob.java`.

**This directory is the copy that should survive, and `android/bubble-port/.../migrations/` should
be deleted in the same commit that adds `../migrations-port` to the source sets.** Two reasons:

1. `bubble-port`'s copy cannot compile as it stands. 85 of the 90 files here extend `MigrationJob`,
   and `MigrationJob` is one of the three files `bubble-port` does not have. That is the gap the
   wiring run reports: the Parameters group's 153 errors are the missing base class, not missing
   migration bodies.
2. It is the same call already taken for `jobmanager`: `MERGE-NOTES.md` records "keep
   jobmanager-port and drop bubble-port's copy of that package". `bubble-port` is not in a
   `srcDirs` path either, so nothing is lost by removing its copy.

## What it is

Their application-level migration chain, which runs before any other job.

`ApplicationMigrations` (1,068 lines) is the registry: a map from a canonical version code to one
migration, plus the `MigrationCompleteJob` that runs when the chain finishes and the `LiveData` the
spinner activity observes. `MigrationJob` is the base class for every migration: it forces the
migration queue, one instance per factory, immortal lifespan and unlimited attempts, and turns a
failure into a crash rather than a skip. `MigrationCompleteEvent` is the event bus payload.
`ApplicationMigrationActivity` is the spinner shown while a UI-blocking migration runs.
`LegacyMigrationJob` holds the work that used to run inside that activity before the job manager
existed. The remaining 85 files are the migrations themselves, one per version step.

## The files

| file | lines |
| --- | --- |
| `AccountConsistencyMigrationJob.kt` | 47 |
| `AccountRecordMigrationJob.java` | 64 |
| `AepMigrationJob.kt` | 52 |
| `ApplicationMigrationActivity.java` | 57 |
| `ApplicationMigrations.java` | 1068 |
| `ApplyUnknownFieldsToSelfMigrationJob.java` | 93 |
| `ArchiveBackupIdReservationMigrationJob.kt` | 35 |
| `AttachmentCleanupMigrationJob.java` | 54 |
| `AttachmentHashBackfillMigrationJob.kt` | 39 |
| `AttributesMigrationJob.java` | 58 |
| `AvatarColorStorageServiceMigrationJob.kt` | 46 |
| `AvatarIdRemovalMigrationJob.java` | 55 |
| `AvatarMigrationJob.java` | 97 |
| `BackfillCollapsedEventsMigrationJob.kt` | 34 |
| `BackfillDigestsForDuplicatesMigrationJob.kt` | 41 |
| `BackfillNotifiedStateMigrationJob.kt` | 32 |
| `BackupJitterMigrationJob.kt` | 42 |
| `BackupNotificationMigrationJob.java` | 68 |
| `BadE164MigrationJob.kt` | 176 |
| `BlobStorageLocationMigrationJob.java` | 77 |
| `CachedAttachmentsMigrationJob.java` | 62 |
| `ClearGlideCacheMigrationJob.kt` | 34 |
| `ClearZkCredentialsMigrationJob.kt` | 43 |
| `ContactLinkRebuildMigrationJob.kt` | 66 |
| `CopyUsernameToSignalStoreMigrationJob.kt` | 54 |
| `DatabaseMigrationJob.java` | 51 |
| `DeleteDeprecatedLogsMigrationJob.java` | 72 |
| `DirectoryRefreshMigrationJob.java` | 64 |
| `DisableUnreadReminderMigrationJob.kt` | 48 |
| `DuplicateE164MigrationJob.kt` | 207 |
| `E164FormattingMigrationJob.kt` | 181 |
| `EmojiDownloadMigrationJob.java` | 53 |
| `EmojiSearchEnglishLabelsMigrationJob.kt` | 38 |
| `EmojiSearchIndexCheckMigrationJob.java` | 57 |
| `EnableMutedCallsMigrationJob.kt` | 48 |
| `FixChangeNumberErrorMigrationJob.kt` | 133 |
| `GooglePlayBillingPurchaseTokenMigrationJob.kt` | 98 |
| `GroupDeletedBackfillMigrationJob.kt` | 35 |
| `IdentityTableCleanupMigrationJob.kt` | 74 |
| `KeyTransparencyFailureMigrationJob.kt` | 46 |
| `KeyTransparencyUsernameMigrationJob.kt` | 48 |
| `LegacyMigrationJob.java` | 274 |
| `LocalArchiveReconciliationMigrationJob.kt` | 61 |
| `MentionsStorageServiceMigrationJob.kt` | 45 |
| `MigrationCompleteEvent.java` | 14 |
| `MigrationCompleteJob.java` | 73 |
| `MigrationJob.java` | 87 |
| `OptimizeMessageSearchIndexMigrationJob.kt` | 34 |
| `PassingMigrationJob.java` | 46 |
| `PinOptOutMigration.java` | 71 |
| `PinReminderMigrationJob.java` | 50 |
| `PniAccountInitializationMigrationJob.java` | 106 |
| `PniMigrationJob.java` | 71 |
| `PnpLaunchMigrationJob.kt` | 40 |
| `PreKeysSyncMigrationJob.kt` | 36 |
| `ProfileMigrationJob.java` | 55 |
| `ProfileSharingUpdateMigrationJob.java` | 52 |
| `QuoteThumbnailBackfillMigrationJob.kt` | 65 |
| `RebuildMessageSearchIndexMigrationJob.kt` | 44 |
| `RecheckPaymentsMigrationJob.kt` | 50 |
| `RecipientSearchMigrationJob.java` | 54 |
| `ReleaseChannelRecipientFixMigrationJob.kt` | 38 |
| `ResetArchiveTierMigrationJob.kt` | 47 |
| `ResetKeyTransparencyMigrationJob.kt` | 37 |
| `SelfRegisteredStateMigrationJob.kt` | 49 |
| `SignalLoginReminderMigrationJob.kt` | 52 |
| `StickerAdditionMigrationJob.java` | 84 |
| `StickerDayByDayMigrationJob.java` | 52 |
| `StickerLaunchMigrationJob.java` | 73 |
| `StickerMyDailyLifeMigrationJob.java` | 52 |
| `StickerPackAddition2MigrationJob.kt` | 41 |
| `StorageCapabilityMigrationJob.java` | 83 |
| `StorageFixLocalUnknownMigrationJob.kt` | 65 |
| `StorageServiceMigrationJob.java` | 77 |
| `StorageServiceSystemNameMigrationJob.java` | 53 |
| `StoryViewedReceiptsStateMigrationJob.kt` | 40 |
| `SubscriberIdMigrationJob.kt` | 58 |
| `Svr2MirrorMigrationJob.kt` | 35 |
| `SyncCallLinksMigrationJob.kt` | 57 |
| `SyncChatFoldersMigrationJob.kt` | 49 |
| `SyncDistributionListsMigrationJob.java` | 80 |
| `SyncKeysMigrationJob.kt` | 40 |
| `SyncStickerPacksMigrationJob.kt` | 56 |
| `TrimByLengthSettingsMigrationJob.java` | 67 |
| `TwoFactorMethodsMigrationJob.kt` | 70 |
| `UpdateSmsJobsMigrationJob.kt` | 78 |
| `UserNotificationMigrationJob.java` | 142 |
| `UuidMigrationJob.java` | 90 |
| `WallpaperCleanupMigrationJob.kt` | 43 |
| `WallpaperStorageMigrationJob.kt` | 104 |
| **total (90 files)** | **6887** |

## Declared edits

Six import lines in five files. Every one of them names a class that exists in this tree under a
different path, and nothing else in any of the 90 files was touched.

| file | line | their line | our line | why |
| --- | --- | --- | --- | --- |
| `ContactLinkRebuildMigrationJob.kt` | 14 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` | their app's `R`; ours is `com.devicehealth.app` (the `namespace` in `android/app/build.gradle`) |
| `ApplicationMigrationActivity.java` | 26 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` | same |
| `UserNotificationMigrationJob.java` | 19 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` | same |
| `UserNotificationMigrationJob.java` | 26 | `import org.thoughtcrime.securesms.MainActivity;` | `import com.devicehealth.app.MainActivity;` | the notification's content intent points at the app's entry activity; ours is `com.devicehealth.app.MainActivity` |
| `CachedAttachmentsMigrationJob.java` | 10 | `import org.thoughtcrime.securesms.util.FileUtils;` | `import org.signal.core.util.FileUtils;` | see below |
| `LegacyMigrationJob.java` | 26 | `import org.thoughtcrime.securesms.util.FileUtils;` | `import org.signal.core.util.FileUtils;` | see below |

The three `R` edits match the one `bubble-port`'s copy of `ContactLinkRebuildMigrationJob.kt`
already declared, so the two copies stay identical.

The two `FileUtils` edits need their reasoning on the record. Their tree carries the same class
twice: `core/util/src/main/java/org/thoughtcrime/securesms/util/FileUtils.java` and
`editor-port`'s `org/signal/core/util/FileUtils.java` here. Both are `public final class FileUtils`
with the same static initializer, the same `deleteDirectoryContents` and the same `deleteDirectory`;
only the package differs. Our tree has the `org.signal.core.util` one and not the
`org.thoughtcrime.securesms.util` one, and these two files call nothing on it but
`deleteDirectoryContents`. The edit points at the copy we have. If the deployer would rather port
their duplicate class instead, revert these two lines and the package is unchanged otherwise.

The `MainActivity` edit carries a caveat that is not a port decision: their `MainActivity` reads the
extras this notification puts on the intent. Ours does not, so a tap on that notification opens the
app at its own entry point rather than at a conversation. That is glue, and it is not done here.

## What this package still needs before it compiles

Imports with no source anywhere in this tree:

| symbol | asked by | state |
| --- | --- | --- |
| `org.signal.contacts.SystemContactsRepository` | `ContactLinkRebuildMigrationJob.kt:11,38,49` | missing; the `org.signal.contacts` package is not ported and nothing here stands in for it |
| `org.signal.remoteconfig.RemoteConfig` | `MigrationJob.java:7,50` (`getDefaultMaxBackoff`) | on branch `port/remoteconfig-svr`, not in `main` |
| `org.thoughtcrime.securesms.BuildConfig` | `ContactLinkRebuildMigrationJob.kt:13`, `WallpaperStorageMigrationJob.kt:11` | the glue file on `wire/stack` supplies it; `main` has none |

Resolved by artifacts rather than source, so nothing to port: `org.signal.libsignal.protocol.*`
(`IdentityKey`, `IdentityKeyPair`, `PreKeyRecord`, `SignedPreKeyRecord`),
`org.signal.libsignal.net.RequestResult`, `okio.IOException`, `com.bumptech.glide.Glide`. Resolved by
generated protos: `Storage.proto` and `app/Database.proto` in `android/protowire` produce
`AccountRecord`, `Wallpaper` and `PendingChangeNumberMetadata`.

Everything else in the package's 147 distinct out-of-package imports resolves to a directory already
on `main`: `jobmanager-port`, `jobs-port`, `database-port`, `keyvalue-port`, `recipients-port`,
`storage-port`, `util-port`, `mms-port`, `notifications-port`, `store-port` (the SQL builder
extensions `select`, `update`, `delete`, `withinTransaction` live in
`store-port/org/signal/core/database/SQLiteDatabaseExtensions.kt`), `core-util-port` (`readToList`,
`readToMap`, `requireLong`, `requireNonNullString`) and `bubble-port` (stickers, profiles,
`BaseActivity`, `SystemWindowInsetsSetter`, the megaphone schedules).

## Resources this package asks for

| resource | asked by | state |
| --- | --- | --- |
| `layout/application_migration_activity` and `id/application_migration_root` | `ApplicationMigrationActivity.java:48,49` | missing from `android/res` |
| `drawable/ic_notification` | `UserNotificationMigrationJob.java:117` | missing from `android/res` |
| `plurals/UserNotificationMigrationJob_d_contacts_are_on_signal` | `UserNotificationMigrationJob.java:105` | missing. The key keeps their name; the body counts contacts "on Signal", so the body has to be our wording at the res stage |
| `string/app_name` | `ContactLinkRebuildMigrationJob.kt:38` | present in `android/res/values/strings.xml` |

The activity also needs a `<activity>` entry in the manifest, not exported, and that is outside this
package so it is not done here. Nothing else in the 90 files names their app in text a person reads:
every other `Signal` in the package is a code identifier (`SignalNetwork`, `SignalStore`,
`SignalE164Util`, `SignalAccountRecord`, `SignalLoginReminderSchedule`), and the only notification
body comes from the plural above.

## What was not ported

Nothing. The package is 90 files and 6,887 lines at `c05596c`, and all 90 files and all 6,887 lines
are here.
