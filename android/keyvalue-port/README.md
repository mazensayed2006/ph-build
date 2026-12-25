# Their key-value store, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2): their
`org.thoughtcrime.securesms.keyvalue` package (22 files, 5,280 lines) and the key-value half of
their `lib/storage` module, `org.signal.storage.keyvalue` (30 files, 3,107 lines).
**48 files, 5,950 lines landed here.** Everything is byte identical to their source except the one
declared line below.

This is the store `storage-port` writes through: `SignalStore` and the `*Values` classes that hang
off it, the `KeyValueStore` that persists them, `PlainTextKeyValueStore` for the pre-database case,
the value delegates and the preference data store.

## Where it sits

`android/keyvalue-port/`, with their two package paths inside it:
`org/thoughtcrime/securesms/keyvalue/` and `org/signal/storage/keyvalue/`. Following the rule in
`android/MERGE-NOTES.md`, the directory is **not** in `java.srcDirs` or `kotlin.srcDirs` until its
dependency set compiles. No file outside this directory is touched.

## What is here

| area | files | lines |
| --- | --- | --- |
| `org/thoughtcrime/securesms/keyvalue`: `SignalStore`, the values classes, the change listeners, the serializers | 18 | 2843 |
| `org/signal/storage/keyvalue`: `KeyValueStore`, `PlainTextKeyValueStore`, the data set, the reader, the delegates, the `*Values` of the library | 30 | 3107 |
| **total** | **48** | **5950** |

### `org/thoughtcrime/securesms/keyvalue`

| file | lines |
| --- | --- |
| `BackupDownloadNotifierUtil.kt` | 107 |
| `ChatColorsValues.kt` | 60 |
| `EmojiValuesExt.kt` | 33 |
| `GroupsV2AuthorizationSignalStoreCache.java` | 125 |
| `InAppPaymentValues.kt` | 551 |
| `InternalValues.kt` | 261 |
| `MiscellaneousValues.kt` | 492 |
| `PaymentsAvailability.java` | 33 |
| `PaymentsValues.kt` | 373 |
| `PendingChangeNumberMetadataSerializer.kt` | 12 |
| `PinValuesExt.kt` | 63 |
| `ProxyValuesExt.kt` | 17 |
| `RateLimitValues.java` | 57 |
| `SignalStore.kt` | 339 |
| `SignalStoreChangeListeners.kt` | 28 |
| `StorageServiceValuesExt.kt` | 15 |
| `StoryValues.kt` | 151 |
| `WallpaperValues.java` | 126 |

### `org/signal/storage/keyvalue`

| file | lines |
| --- | --- |
| `ApkUpdateValues.kt` | 81 |
| `CallQualityValues.kt` | 29 |
| `CertificateType.kt` | 6 |
| `CertificateValues.kt` | 71 |
| `EmojiValues.kt` | 113 |
| `ImageEditorValues.kt` | 43 |
| `KeyValueDataSet.kt` | 149 |
| `KeyValueDatabase.kt` | 214 |
| `KeyValuePersistentStorage.kt` | 11 |
| `KeyValueReader.kt` | 23 |
| `KeyValueStore.kt` | 313 |
| `LabsValues.kt` | 37 |
| `LegacySharedPrefs.kt` | 72 |
| `NotificationProfileValues.kt` | 34 |
| `OnboardingValues.kt` | 79 |
| `PhoneNumberPrivacyValues.kt` | 134 |
| `PinValues.kt` | 104 |
| `PlainTextKeyValueStore.kt` | 86 |
| `ProxyValues.kt` | 48 |
| `RegistrationValues.kt` | 124 |
| `ReleaseChannelValues.kt` | 46 |
| `RemoteConfigValues.kt` | 41 |
| `RestoreDecisionStateExt.kt` | 78 |
| `SignalPreferenceDataStore.kt` | 55 |
| `SignalStoreValueDelegates.kt` | 285 |
| `SignalStoreValues.kt` | 118 |
| `StorageServiceValues.kt` | 49 |
| `SvrValues.kt` | 249 |
| `TooltipValues.kt` | 122 |
| `UiHintValues.kt` | 293 |

## What is not here

Four files of their keyvalue package, 2437 lines, are **already in this tree** and are not
duplicated. `bubble-port/org/thoughtcrime/securesms/keyvalue/` holds them, byte identical to their
source (the `SettingsValues.kt` copy there carries the same one-line `R` edit this port would have
carried):

| file | lines | already at |
| --- | --- | --- |
| `AccountValues.kt` | 812 | `bubble-port/org/thoughtcrime/securesms/keyvalue/AccountValues.kt` |
| `BackupValues.kt` | 844 | `bubble-port/org/thoughtcrime/securesms/keyvalue/BackupValues.kt` |
| `SettingsValues.kt` | 748 | `bubble-port/org/thoughtcrime/securesms/keyvalue/SettingsValues.kt` |
| `StorySend.kt` | 33 | `bubble-port/org/thoughtcrime/securesms/keyvalue/StorySend.kt` |

Also not here, and deliberately: the other half of their `lib/storage` module,
`org.signal.storage.database` (`DatabaseSecret`, `DatabaseSecretProvider`, `SignalDatabaseOpenHelper`,
`SqlCipherDatabaseHook`, `SqlCipherErrorHandler`, `SqlCipherLibraryLoader`, 6 classes). That is the
encrypted-database secret layer, not the key-value store; it is what `KeyValueDatabase` is handed
rather than part of it. It is reported as missing below and is a separate decision.

**Scope note.** The instruction named two `lib/storage` files, `KeyValueStore` and
`PlainTextKeyValueStore`. Those two alone reference more than twenty classes in their own package:
`SignalStoreValues`, the value delegates (`booleanValue`, `stringValue`, `protoValue`, …),
`LegacySharedPrefs`, `SignalPreferenceDataStore`, `KeyValueDataSet`, `KeyValueReader`,
`KeyValuePersistentStorage` and every `*Values` class the store exposes. Shipping the two without
the rest would leave the storage port exactly as dead as it was, so the whole
`org/signal/storage/keyvalue` package is here and the two named files are in it.

## Duplicates to settle at merge

- `editor-port/appsrc/org/thoughtcrime/securesms/keyvalue/SignalStore.kt` is **ours, not theirs**: a
  54-line stub written for their editor HUD, answering nine `SignalStore.imageEditor` members.
  `org/thoughtcrime/securesms/keyvalue/SignalStore.kt` here is their real store. The stub must be
  deleted the moment this port is wired, or the two `SignalStore` objects collide.
- The four files listed under "What is not here" are theirs, byte identical, already in
  `bubble-port`. One set goes at wiring; it should be the `bubble-port` set only if that directory is
  dropped, otherwise keep that set and delete nothing here, since this port does not carry them.

## Declared edits

| file | line | theirs | here |
| --- | --- | --- | --- |
| `org/thoughtcrime/securesms/keyvalue/InternalValues.kt` | 14 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |

That is the app name: this app has one `BuildConfig`, at `com.devicehealth.app`. Two of their
`BuildConfig` fields are read there, `SIGNAL_SFU_URL` and `SIGNAL_SFU_INTERNAL_URLS`; this app does
not define them yet, so the wiring commit has to add them or the two calls have to go. No resource
reference in this port, so no brand rename.

## What it resolves against today

293 imports. 79 are platform (android, androidx, java, kotlin), 11
are third party libraries, 109 resolve to their code already in this tree
(keyvalue-port 44, editor-port 22, bubble-port 13, payments-port 7, signal-service-port 6, database-port 5, core-util-jvm-port 3, core-network-port 2, store-port-next 1, staged 1, jobs-port 1, recipients-port 1, storage-port 1, core-util-port 1, groups-port 1), and 94 point at their code that is not here yet,
28 packages:

| package | classes | examples |
| --- | --- | --- |
| `org.signal.storage.keyvalue` | 23 | booleanValue, longValue, protoValue |
| `org.signal.core.util` | 13 | forEach, requireBlob, requireFloat |
| `org.thoughtcrime.securesms.database.model.databaseprotos` | 9 | ChatColor, TemporalAuthCredentialResponse, TemporalAuthCredentialResponses |
| `org.signal.storage.protos` | 8 | CallQualitySurveyRequest, LocalRegistrationMetadata, RestoreDecisionState |
| `org.signal.storage.database` | 6 | DatabaseSecret, DatabaseSecretProvider, SignalDatabaseOpenHelper |
| `org.signal.core.database` | 5 | delete, deleteAll, insertInto |
| `org.signal.remoteconfig` | 4 | RemoteConfig, RemoteConfig, RemoteConfig |
| `org.thoughtcrime.securesms.keyvalue.protos` | 4 | BackupDownloadNotifierState, IssueNotifyTimes, ConnectionCooldownState |
| `org.signal.donations` | 2 | PaymentSourceType, StripeApi |
| `org.thoughtcrime.securesms.lock.v2` | 2 | PinKeyboardType, PinKeyboardType |
| `org.signal.appsettings.usernamelinks` | 1 | UsernameQrCodeColorScheme |
| `org.signal.archive.proto` | 1 | BackupDebugInfo |
| `org.signal.core.models.badges` | 1 | Badge |
| `org.signal.libsignal.zkgroup` | 1 | InvalidInputException |
| `org.signal.libsignal.zkgroup.auth` | 1 | AuthCredentialWithPniResponse |
| `org.signal.libsignal.zkgroup.calllinks` | 1 | CallLinkAuthCredentialResponse |
| `org.signal.libsignal.zkgroup.internal` | 1 | ByteArray |
| `org.signal.ringrtc.CallManager` | 1 | DataMode |
| `org.thoughtcrime.securesms` | 1 | BuildConfig |
| `org.thoughtcrime.securesms.components.settings.app.subscription` | 1 | InAppPaymentsRepository |
| `org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository` | 1 | toPaymentMethodType |
| `org.thoughtcrime.securesms.components.settings.app.subscription.donate.stripe` | 1 | Stripe3DSData |
| `org.thoughtcrime.securesms.database.model` | 1 | isExpired |
| `org.thoughtcrime.securesms.keyvalue.BackupValues.Companion` | 1 | TAG |
| `org.thoughtcrime.securesms.lock` | 1 | RegistrationLockReminders |
| `org.thoughtcrime.securesms.payments.proto` | 1 | MobileCoinLedger |
| `org.thoughtcrime.securesms.stories.archive` | 1 | StoryArchiveDuration |
| `org.thoughtcrime.securesms.util.Environment.Calling` | 1 | defaultSfuUrl |

Two of those are false misses and are worth naming: `booleanValue`, `stringValue`, `longValue`,
`integerValue`, `protoValue`, `nullableBlobValue` and `withPrecondition` are top-level functions in
`SignalStoreValueDelegates.kt`, which is here, and `keyvalue.BackupValues.Companion` comes from the
`BackupValues.kt` that lives in `bubble-port`. The rest are real gaps: `org.signal.storage.protos`
and `org.thoughtcrime.securesms.keyvalue.protos` are generated from their `.proto` files and arrive
with the proto build, not with a directory; `org.signal.storage.database` is the other half of
`lib/storage` named above; `org.signal.donations`, `org.signal.remoteconfig` and
`org.signal.core.database` are modules this tree does not carry yet.

## Resources it needs

None. No file in this port references a resource.

## Deployer steps

1. Add `../keyvalue-port` to `java.srcDirs` and `kotlin.srcDirs` together with `../storage-port`
   (they are one layer; `storage-port` cannot compile without this).
2. Delete `editor-port/appsrc/org/thoughtcrime/securesms/keyvalue/SignalStore.kt`, our stub.
3. Add `SIGNAL_SFU_URL` and `SIGNAL_SFU_INTERNAL_URLS` to the app's `BuildConfig`, or drop the two
   reads in `InternalValues.kt`.
4. Decide on `org.signal.storage.database` (the SQLCipher secret layer) and on the generated protos;
   neither is in this branch.

## It does not compile in this tree yet

It needs the storage protos, `lib/storage`'s database secret layer, their donations and remote-config
modules, the database model protos and the core database helpers, so it cannot compile alone. That is
why it sits outside the source sets, which is the rule this repo already follows for every ported
package.
