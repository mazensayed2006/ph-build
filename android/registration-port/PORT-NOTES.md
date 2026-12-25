# registration-port — their registration and session layer, stage 3 of port/account-settings

## What this is

Their `org.thoughtcrime.securesms.registration` package, copied verbatim from
`signalapp/Signal-Android` at commit `c05596c` (8.40.2, `app/build.gradle.kts:34` reads
`canonicalVersionName = "8.40.2"`).

Measured at that commit, main source set only:

- `app/src/main/java/org/thoughtcrime/securesms/registration` — **52 files, 8,023 lines**
  (44 Kotlin, 8 Java).

That is their registration and session layer: `data/` (the registration repository, quick
registration, quickstart credentials, the network result types), `data/network/`, `fcm/`
(the push challenge request), `fragments/`, `olddevice/` (the quick-transfer flow for an old device,
including its prepare and transfer screens), `sms/` (the SMS retriever receiver), `ui/` (the
registration state machine and view model, captcha, country code, link-device, restore, shared
registration screen), `util/` (registration and change-number input helpers), `v2/` (their app-side
network, storage and contact-support controllers), and `viewmodel/`.

This is the account layer the app package itself is missing: `org.thoughtcrime.securesms.account`
does not exist at c05596c, and nothing in their tree declares it.

## Where it lands

`android/registration-port/org/thoughtcrime/securesms/registration/` — parked, **not** in
`java.srcDirs` or `kotlin.srcDirs`, per `android/MERGE-NOTES.md`. Nothing outside this directory is
touched.

## Declared edits — one line in each of 11 files, nothing else

Their `org.thoughtcrime.securesms.R` becomes our `com.devicehealth.app.R`:

- `import org.thoughtcrime.securesms.R` → `import com.devicehealth.app.R` — 10 Kotlin files.
- `import org.thoughtcrime.securesms.R;` → `import com.devicehealth.app.R;` — 1 Java file
  (`util/RegistrationUtil.java`).

`diff -r` against the tarball reports exactly 11 files and 22 changed lines: those imports and
nothing else.

`org.signal.core.ui.R as CoreUiR` (2 files) is left alone, covered by the shim already in
`android/glue`. `org.thoughtcrime.securesms.BuildConfig` (2 files: `ui/captcha/CaptchaFragment.kt`,
`v2/AppRegistrationNetworkController.kt`) is answered by the glue `BuildConfig.kt` on the wiring
branch.

## Duplicates — 17 of these 52 files are already on main, in bubble-port

`android/bubble-port/org/thoughtcrime/securesms/registration/` holds 17 files of this same package:

- 14 are byte-identical to this port: `data/AccountRegistrationResult.kt`,
  `data/LocalRegistrationMetadataUtil.kt`, `data/RegistrationRepository.kt`,
  `data/network/BackupAuthCheckResult.kt`, `data/network/RegisterAccountResult.kt`,
  `data/network/RegistrationSessionResult.kt`, `data/network/VerificationCodeRequestResult.kt`,
  `fcm/PushChallengeRequest.java`, `ui/RegistrationIntents.kt`,
  `ui/restore/BackupKeyVisualTransformation.kt`, `ui/restore/StorageServiceRestore.kt`,
  `util/RegistrationUtil.java`, `v2/AppRegistrationNetworkController.kt`,
  `viewmodel/SvrAuthCredentialSet.kt`.
- 3 differ only in the R import, which bubble-port had already applied:
  `olddevice/QuickTransferOldDeviceActivity.kt`, `v2/AppContactSupportController.kt`,
  `v2/AppRegistrationStorageController.kt`.

So bubble-port's copies are the same c05596c content; nothing there came from an earlier commit.
This port is the complete 52. bubble-port is outside my package, so I did not touch it:
**delete `android/bubble-port/org/thoughtcrime/securesms/registration/` at wiring**, the same call
the backup port asked for its own duplicates.

Nothing else in the tree duplicates this package: the two `registration` files in
`signal-service-port` are `org.whispersystems.signalservice.api.registration` (their service API,
a different package).

## The three features he removed

Nothing in this package belongs to stories, payments or verify-identity: no story screen, no badge,
donation or subscription screen, no identity-verification screen. It does reference their
`org.signal.libsignal.zkgroup.receipts` types, which is the receipt credential a linked device is
issued during registration, not a payments screen.

## Brand, left for the res stage rather than invented

- No body changed. `RESOURCES.md` lists all **37** resource keys this package reads, none of which
  exist in our `android/res` yet, and quotes the **2** string bodies that name their app.
- One hardcoded brand literal, person-visible as a folder name on the device:
  `v2/AppRegistrationStorageController.kt:517,519` — the `"SignalBackups"` directory it looks for when
  restoring. Left exactly as theirs.

## What this package needs that is still missing

125 imported symbols resolve to packages not in the tree yet. The largest:
`org.signal.registration.NetworkController` (13 — `ProvisioningEvent`, `RestoreAccountRecordError`,
`GetSvrCredentialsError`), `org.signal.registration` itself (10 — `StorageController`,
`LinkAndSyncWaitResult`, `ReceiptCredentialResult`), `org.signal.storage.keyvalue` (9 — the SVR and
restore-decision values), `com.google.i18n.phonenumbers` (7 — the phone-number library, which is a
dependency not a package), `org.signal.core.util` (6), `org.thoughtcrime.securesms.jobs` (6),
`org.signal.libsignal.zkgroup.receipts` (6), `org.thoughtcrime.securesms.backup.v2` (4, parked in
`backup-port`), `org.signal.libsignal.protocol` (3), `org.signal.storage.protos` (3),
`org.signal.core.ui.compose` (3).
