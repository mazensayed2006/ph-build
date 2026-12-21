# tail-port — the last ten classes the wiring build was missing

Their tree: Signal-Android at `c05596c` (8.40.2). Everything here is a byte-for-byte copy of the
file named below, at the path shown, except where a declared edit says otherwise. Nothing in this
directory is in `java.srcDirs` or `kotlin.srcDirs`; it lands parked, like every other port.

| Class | Their path at c05596c | Lines | Lands at |
| --- | --- | --- | --- |
| PassphraseRequiredActivity | `app/src/main/java/org/thoughtcrime/securesms/PassphraseRequiredActivity.java` | 358 | `org/thoughtcrime/securesms/` |
| NetworkController | `feature/registration/src/main/java/org/signal/registration/NetworkController.kt` | 691 | `org/signal/registration/` |
| StickerRecord | `core/util/src/main/java/org/signal/core/models/database/StickerRecord.kt` | 40 | `org/signal/core/models/database/` |
| VoteState | `app/src/main/java/org/thoughtcrime/securesms/polls/VoteState.kt` | 27 | `org/thoughtcrime/securesms/polls/` |
| TypefaceHelper | `app/src/main/java/org/thoughtcrime/securesms/fonts/TypefaceHelper.kt` | 38 | `org/thoughtcrime/securesms/fonts/` |
| StickerPack | declared inside `app/src/main/java/org/thoughtcrime/securesms/stickers/manage/StickerManagementViewModel.kt` | 30 | `org/thoughtcrime/securesms/stickers/manage/` |
| StickerPackPreviewEvent | `app/src/main/java/org/thoughtcrime/securesms/stickers/preview/StickerPackPreviewEvent.kt` | 29 | `org/thoughtcrime/securesms/stickers/preview/` |
| Subscription | `app/src/main/java/org/thoughtcrime/securesms/subscription/Subscription.kt` | 149 | `org/thoughtcrime/securesms/subscription/` |
| SignalLoginViewDetailsScreenEvents | `lib/signal-login/src/main/java/org/signal/signallogin/viewdetails/SignalLoginViewDetailsScreenEvents.kt` | 41 | `org/signal/signallogin/viewdetails/` |
| LocalMetricsDatabase | `app/src/main/java/org/thoughtcrime/securesms/database/LocalMetricsDatabase.kt` | 267 | `org/thoughtcrime/securesms/database/` |
| MasterSecretListener | `app/src/main/java/org/thoughtcrime/securesms/MasterSecretListener.java` | 5 | `org/thoughtcrime/securesms/` |

`MasterSecretListener` is not in the build log's list. It came because `PassphraseRequiredActivity`
implements it, it is in the same package, and the tree has no copy of it anywhere.

## Declared edits

One, in `StickerPack.kt`: their `StickerPack` has no file of its own — it is declared at the end of
`StickerManagementViewModel.kt` (lines 295-309). The declaration is lifted into its own file
unchanged, in the same package, with the three imports it needs, and a header saying so. Nothing
else from the view model came with it. No other file here was edited: packages, imports, resource
keys and identifiers are theirs, untouched.

No file here names their app in a string a person reads. One on-disk name does: `LocalMetricsDatabase`
creates `signal-local-metrics.db`. It is an internal file name, not a resource key, and the brand rule
does not obviously reach it, so it is left verbatim and flagged for the wiring owner rather than
rebranded here.

## What each still needs from elsewhere in the tree

- **PassphraseRequiredActivity**: BaseActivity and PassphrasePromptActivity (bubble-port), MasterSecretUtil
  (bubble-port), KeyCachingService (bubble-port), OldDeviceTransferActivity (bubble-port),
  ApplicationMigrationActivity and ApplicationMigrations (migrations-port), ClockSkewDetector (bubble-port),
  SignalStore (keyvalue-port), AppForegroundObserver (editor-port), EventBus (core-util-port),
  AppStartup (util-port), RegistrationIntents (registration-port). Still missing from the tree:
  MasterSecretListener (here), AppDependencies, ClockSkewActivity, PassphraseCreateActivity,
  PinRestoreActivity, CreateSvrPinActivity, CreateProfileActivity, ApplicationMigrationActivity's
  siblings it starts, RestoreDecisionStateUtil, SignalServiceNetworkAccess, RegistrationActivity,
  RegistrationRoute, TransferStatus, Tracer, and MainActivity (ours, see below).
- **NetworkController**: self-contained (one interface plus one sealed interface at file level). It needs
  the registration API types (`org.signal.network.api.RegistrationApiV2`, `UsernameService`), core models,
  libsignal-client's `RequestResult` and zkgroup, and `ProvisionMessage` from libsignal-service.
- **StickerRecord**: `PartAuthorityUris` (core-util-port). The file also carries `FavoriteStickerSyncRecord`,
  which is theirs and came with it.
- **VoteState**: nothing.
- **TypefaceHelper**: nothing.
- **StickerPack**: `StickerPackRecord`, `StickerPackId`, `StickerPackKey` from `database.model`
  (`database/model-port` has `StickerPackRecord.kt`).
- **StickerPackPreviewEvent**: `StickerManifest` (bubble-port).
- **Subscription**: Badge (core-util-port), FiatMoneyUtil (payments-port), DateUtils and the mapping
  adapter classes (util-port), `PreferenceModel` (not in the tree), `FiatMoney` (not in the tree),
  the generated `SubscriptionPreferenceBinding`, `R.layout.subscription_preference_loader`, and four
  string keys (`Subscription__renews_s`, `Subscription__expires_s`, `Subscription__get_a_s_badge`,
  `Subscription__s_per_month`) whose values must be our wording at the resource stage.
- **SignalLoginViewDetailsScreenEvents**: nothing.
- **LocalMetricsDatabase**: `SqlCipherDeletingErrorHandler` (database-port), `LocalMetricsEvent`
  (not in the tree), and the storage database layer — `DatabaseSecret`, `DatabaseSecretProvider`,
  `SignalDatabaseOpenHelper`, `SqlCipherDatabaseHook`, `SqlCipherLibraryLoader` (not in the tree),
  plus `SqlUtil` and `CursorUtil` (core-util-port / database-port).

## The two decisions

- **MainActivity**: not ported. Our `com.devicehealth.app.MainActivity` stays ours. What the referencing
  files call on theirs is three static helpers and the class itself, all listed in the report to main.
- **AppSettingsFragmentDirections**: not ported, because it is generated. Safe Args 2.9.8
  (`id("androidx.navigation.safeargs")` in their app module) generates it from
  `app/src/main/res/navigation/app_settings_with_change_number.xml` — root id `app_settings`, start
  destination `appSettingsFragment`, whose 26 `action_direct_to_*` actions become
  `actionDirectTo*()` methods on the class. Our tree has no Safe Args plugin and no navigation XML at
  all; it builds on navigation3 1.1.4, and `appsettings-port` carries `AppSettingsRoute` for the same
  destinations. The 25 call sites in `settings-port`'s `AppSettingsActivity.kt` (byte-identical to
  their file except the `R` import) need either that plugin plus the graph, or to be rewritten against
  our route model. The build owner picks.
