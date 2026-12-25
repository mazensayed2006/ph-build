# Their storage package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their
`org.thoughtcrime.securesms.storage` package: **all 18 of its files, all 3,119 lines**. Every file is
byte identical to their source; this package needed no edit at all.

This is their storage service as the app runs it: the sync helper that builds the account record,
diffs it against the manifest and applies what comes back, the models the records are built from,
the validations, the loop detector, and one processor per record type.

## Where it sits

`android/storage-port/org/thoughtcrime/securesms/storage/`, their own package path, following the
rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/`
directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles.
No file outside this directory is touched.

## What is here

| area | files | lines |
| --- | --- | --- |
| the sync engine: `StorageSyncHelper`, `StorageSyncModels`, `StorageSyncValidations`, `StorageSyncLoopDetector`, `StorageKeyGenerator` | 5 | 1617 |
| the record-processor contract: `StorageRecordProcessor`, `DefaultStorageRecordProcessor`, `StorageRecordUpdate` | 3 | 146 |
| the ten record processors: account, call link, chat folder, contact, favorite sticker, group V2, hidden sticker pack, installed sticker pack, notification profile, story distribution list | 10 | 1356 |
| **total** | **18** | **3119** |

### Every file

| file | lines |
| --- | --- |
| `AccountRecordProcessor.kt` | 189 |
| `CallLinkRecordProcessor.kt` | 120 |
| `ChatFolderRecordProcessor.kt` | 105 |
| `ContactRecordProcessor.kt` | 330 |
| `DefaultStorageRecordProcessor.kt` | 106 |
| `FavoriteStickerRecordProcessor.kt` | 102 |
| `GroupV2RecordProcessor.kt` | 99 |
| `HiddenStickerPackRecordProcessor.kt` | 86 |
| `InstalledStickerPackRecordProcessor.kt` | 80 |
| `NotificationProfileRecordProcessor.kt` | 95 |
| `StorageKeyGenerator.java` | 11 |
| `StorageRecordProcessor.kt` | 13 |
| `StorageRecordUpdate.kt` | 27 |
| `StorageSyncHelper.kt` | 518 |
| `StorageSyncLoopDetector.kt` | 171 |
| `StorageSyncModels.kt` | 629 |
| `StorageSyncValidations.java` | 288 |
| `StoryDistributionListRecordProcessor.kt` | 150 |

## What is not here

Nothing from this package: all 18 files are here.

The key-value store the brief names next to it is **not** in this package in their tree, so it is
not in this port. It is `org.thoughtcrime.securesms.keyvalue.SignalStore` (with the `*Values`
classes it aggregates) plus `org.signal.storage.keyvalue.KeyValueStore` and
`PlainTextKeyValueStore` in their `lib/storage` module. That is a separate package and a separate
module; porting it is a decision for you, not something this port can carry silently. What this
package does read from it is listed under "still missing" below (`SignalStore.payments`,
`SignalStore.inAppPayments`, `AccountValues`, `SettingsValues`, `PhoneNumberPrivacyValues`).

## Declared edits

_None. Every file is byte identical to their source._

## What it resolves against today

287 imports. 37 are platform, 8 are third party libraries,
123 resolve to their code already in this tree (signal-service-port 49, database-port 27, editor-port 23, store-port-next 8, recipients-port 5, store-port 3, groups-port 3, dependencies-port 2, payments-port 1, util-port 1, core-util-port 1), and
119 point at their code that is not here yet, 37 packages:

| package | classes | examples |
| --- | --- | --- |
| `org.whispersystems.signalservice.api.storage` | 25 | safeSetBackupsSubscriber, safeSetPayments, safeSetSubscriber |
| `org.signal.core.util` | 16 | isNotEmpty, nullIfEmpty, isNotEmpty |
| `org.whispersystems.signalservice.internal.storage.protos` | 13 | ChatFolderRecord, Recipient, Recipient |
| `org.whispersystems.signalservice.api.util.OptionalUtil` | 6 | asOptional, asOptional, asOptional |
| `org.thoughtcrime.securesms.database.model` | 5 | StickerPackId, StickerPackId, StickerPackId |
| `org.thoughtcrime.securesms.jobs` | 5 | RetrieveProfileJob, BackupTierDowngradeCheckJob, RefreshAttributesJob |
| `org.signal.core.models` | 4 | ServiceId, ServiceId, ServiceId |
| `org.thoughtcrime.securesms.database.SignalDatabase.Companion` | 4 | callLinks, distributionLists, groups |
| `org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository` | 3 | getSubscriber, isUserManuallyCancelled, setSubscriber |
| `org.thoughtcrime.securesms.keyvalue` | 3 | AccountValues, SettingsValues, reactions |
| `org.thoughtcrime.securesms.notifications.profiles` | 3 | NotificationProfileId, NotificationProfileId, NotificationProfile |
| `org.signal.core.models.ServiceId` | 2 | ACI, PNI |
| `org.signal.libsignal.zkgroup.groups` | 2 | GroupMasterKey, GroupMasterKey |
| `org.thoughtcrime.securesms.components.settings.app.chats.folders` | 2 | ChatFolderId, ChatFolderRecord |
| `org.thoughtcrime.securesms.profiles` | 2 | ProfileAvatarUrl, ProfileAvatarUrl |
| `org.thoughtcrime.securesms.storage.StorageSyncHelper` | 2 | applyAccountStorageSyncUpdates, WriteOperationResult |
| `org.whispersystems.signalservice.internal.storage.protos.ContactRecord` | 2 | IdentityState, IdentityState |
| `org.signal.appsettings.usernamelinks` | 1 | UsernameQrCodeColorScheme |
| `org.signal.core.models.database` | 1 | FavoriteStickerSyncRecord |
| `org.signal.core.util.Base64` | 1 | encodeWithPadding |
| `org.signal.libsignal.net` | 1 | KeyTransparency |
| `org.signal.libsignal.zkgroup` | 1 | InvalidInputException |
| `org.signal.ringrtc` | 1 | CallLinkRootKey |
| `org.signal.storage.keyvalue` | 1 | PhoneNumberPrivacyValues |
| `org.signal.storage.keyvalue.PhoneNumberPrivacyValues` | 1 | PhoneNumberDiscoverabilityMode |
| `org.thoughtcrime.securesms.backup.v2` | 1 | MessageBackupTier |
| `org.thoughtcrime.securesms.conversation.colors` | 1 | AvatarColor |
| `org.thoughtcrime.securesms.crypto` | 1 | ProfileKeyUtil |
| `org.thoughtcrime.securesms.database.GroupTable` | 1 | ShowAsStoryState |
| `org.thoughtcrime.securesms.database.IdentityTable` | 1 | VerifiedStatus |
| `org.thoughtcrime.securesms.database.RecipientTable` | 1 | RecipientType |
| `org.thoughtcrime.securesms.database.model.databaseprotos` | 1 | InAppPaymentData |
| `org.thoughtcrime.securesms.recipients.Recipient.Companion` | 1 | self |
| `org.thoughtcrime.securesms.releasechannel` | 1 | ReleaseChannel |
| `org.thoughtcrime.securesms.service.webrtc.links` | 1 | CallLinkRoomId |
| `org.thoughtcrime.securesms.storage.StorageSyncModels` | 1 | localToRemoteRecord |
| `org.whispersystems.signalservice.internal.storage.protos.NotificationProfile` | 1 | DayOfWeek |

The first line is the one that matters for wiring: 25 classes in
`org.whispersystems.signalservice.api.storage` (`safeSetPayments`, `toSignalAccountRecord`,
`signalAci`, …) and the 13 generated record protos next to them are libsignal-service code, not a
package of theirs this repo ports. Until that module's storage API is in the tree, this package
cannot compile whatever else lands.

## Resources it needs

None. No file in this package references a resource.

## Deployer steps

1. Add `../storage-port` to `java.srcDirs` and `kotlin.srcDirs` when libsignal-service's storage API
   and the key-value store are in place.
2. Nothing to delete: no file in this tree duplicates any file here.

## It does not compile in this tree yet

It needs libsignal-service's storage API and protos, the key-value store, the database tables it
writes through (`SignalDatabase` and its companions), the job layer and the recipients and groups
models, so it cannot compile alone. That is why it sits outside the source sets, which is the rule
this repo already follows for every ported package.
