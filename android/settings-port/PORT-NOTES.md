# settings-port — their settings tree, stage 1 of port/account-settings

## What this is

Their `org.thoughtcrime.securesms.components.settings` package, copied verbatim from
`signalapp/Signal-Android` at commit `c05596c`, which is 8.40.2
(`app/build.gradle.kts:34` reads `canonicalVersionName = "8.40.2"`).

Measured at that commit, main source set only:

- `app/src/main/java/org/thoughtcrime/securesms/components/settings` — **518 files, 61,120 lines**
  (514 Kotlin, 4 Java).

That is the whole package: the settings DSL (`DSLConfiguration`, `DSLSettingsAdapter`,
`DSLSettingsText`, `SettingHeader`, `BaseSettingsAdapter`, `SingleSelectSetting`), the settings host
(`AppSettingsActivity`, `AppSettingsFragment`, `AppSettingsNavigationActivity`,
`AppSettingsRouterDelegate`), every settings screen under `app/`, and the conversation-settings
screens under `conversation/`.

## Where it lands

`android/settings-port/org/thoughtcrime/securesms/components/settings/` — parked, **not** in
`java.srcDirs` or `kotlin.srcDirs`, per the rule in `android/MERGE-NOTES.md`. Nothing outside this
directory is touched.

## Declared edits — one line in each of 157 files, nothing else

Their `org.thoughtcrime.securesms.R` becomes our `com.devicehealth.app.R`:

- `import org.thoughtcrime.securesms.R` → `import com.devicehealth.app.R` — 154 Kotlin files.
- `import org.thoughtcrime.securesms.R;` → `import com.devicehealth.app.R;` — 3 Java files
  (`BaseSettingsAdapter.java`, `SettingHeader.java`, `SingleSelectSetting.java`).

`diff -r` against the tarball reports exactly 157 files differing and 314 changed lines: those
imports and nothing else. No package path was rewritten, no resource key renamed, no body touched,
no line reordered.

## Left exactly as theirs, and what it needs at wiring

- Module `R` aliases are untouched, because each names a module we do not have under that name yet:
  `org.signal.core.ui.R as CoreUiR` (32 files), `org.signal.appsettings.R as AppSettingsR`
  (12 files, satisfied by stage 2), `org.signal.signallogin.R as SignalLoginR` (1),
  `org.signal.mediasend.R as MediaSendR` (1), `org.signal.core.util.R as CoreUtilsR` (1).
  `org.signal.core.ui.R` already has our forwarding shim in `android/glue` on the wiring branch;
  the other three need the same treatment before this package compiles.
- `org.thoughtcrime.securesms.BuildConfig` (6 files) is answered by the glue file
  `android/glue/org/thoughtcrime/securesms/BuildConfig.kt` on the wiring branch, except for two
  fields it does not carry yet: **`SIGNAL_SFU_INTERNAL_NAMES`** and **`DEFAULT_CURRENCIES`**
  (`app/internal/InternalSettingsFragment.kt:746`, `app/subscription/currency/SetCurrencyViewModel.kt:33`).
  Both are their app's build values; the wiring owner has to add them to that glue file. I did not
  add them: the glue file is outside my packages.

## Duplicates

None. No file of this package exists anywhere else in the tree: zero exact-path duplicates and zero
basename matches against `ui-port`, `editor-port`, `bubble-port` and the parked ports
(`attachments-port`, `audio-port`, `avatar-port`, `camera-port`, `dependencies-port`, `payments-port`,
`groups-port`, `storage-port`, and `staged/`).

Two neighbours are worth naming so nobody double-ports them later: `payments-port` holds their
`org.thoughtcrime.securesms.payments` package (a different package, no shared file), and
`android/res` already has ten of the string/color/dimen keys this package reads.

## The three features he removed — screens that belong to them

He took stories, payments and verify-identity out of this app on purpose and the entry points are
gone. The package is ported whole, so these files are the ones to drop at wiring rather than let
back in through the settings tree.

### Payments — 138 files, 14,650 lines

- `app/subscription/**` — 130 files, 14,601 lines: the donation and subscription flow
  (`donate/`, `donate/card/`, `donate/gateway/`, `donate/paypal/`, `donate/stripe/`,
  `donate/transfer/`), `manage/`, `receipts/` and `receipts/list/` and `receipts/detail/`,
  `completed/`, `currency/`, `errors/`, `permits/`, `boost/`, `subscribe/`, `thanks/`, `ui/`,
  plus the repositories the rest of the app talks to (`InAppPaymentsRepository`,
  `OneTimeInAppPaymentRepository`, `RecurringInAppPaymentRepository`, `StripeRepository`,
  `PayPalRepository`, `GooglePayRepository`).
- `app/internal/donor/**` — 4 files, their internal donor-error configuration screens.
- `app/internal/InternalPendingOneTimeDonationConfigurationFragment.kt` and
  `...ViewModel.kt`, `app/internal/InternalTerminalDonationConfigurationFragment.kt` — 3 files,
  internal debug screens for donations.
- `app/backups/remote/SubscriptionNotFoundBottomSheet.kt` — the "renew your subscription" sheet for
  their paid backup tier.

Not payments screens, but they carry a payments row or route and will need that row removed when the
feature goes: `app/AppSettingsRepository.kt`, `app/backups/BackupStateObserver.kt`,
`app/backups/remote/RemoteBackupsSettingsViewModel.kt`, `app/storage/ManageStorageSettingsRepository.kt`,
`app/internal/InternalSettingsFragment.kt`, `app/internal/InternalSettingsRepository.kt`,
`app/internal/InternalSettingsViewModel.kt`, `conversation/InternalConversationSettingsState.kt`.

### Stories — 3 whole files, plus story rows inside shared screens

- `app/internal/InternalStoryDialogLauncherFragment.kt` — whole file, their debug story-dialog launcher.
- `app/internal/InternalSettingsNavigation.kt:82` — the `StoryDialogs` route entry.
- `app/internal/InternalSettingsViewModel.kt:301` — the story-settings trigger
  (`Stories.onStorySettingsChanged`) and `StoryOnboardingDownloadJob` at `:303`.
- `app/AppSettingsFragment.kt:46` — the `StoriesRoute.Privacy` branch of the settings host.
- `app/labs/LabsSettingsRepository.kt:19` and `app/labs/LabsSettingsViewModel.kt:42` — the
  `storyArchive` labs toggle.
- `conversation/ConversationSettingsFragment.kt` (imports `StoryViewerArgs`, `StoryDialogs`,
  `AddToGroupStoryDelegate`, `StoryViewerActivity`), `conversation/ConversationSettingsAction.kt:31`
  (`ShowStoryOrAvatarDialog`) and `:65` (`AddToGroupStory`), `conversation/ConversationSettingsRepository.kt`
  (`StoryViewState`, `Stories`), `conversation/individual/IndividualSettingsScreen.kt:87,110`,
  `conversation/group/GroupSettingsScreen.kt:111,166,640`, `conversation/shared/ConversationHeader.kt`
  (`storyViewState`, the story ring) — story rows and rings inside screens that stay.

### Verify-identity — 1 file

- `conversation/ConversationSettingsFragment.kt` — imports `org.thoughtcrime.securesms.verify.VerifyIdentityActivity`
  (line 85) and starts it from the identity row (line 424). That row is the verify-identity entry
  point in this package; nothing else here belongs to it.

## Brand, left for the res stage rather than invented

- No string body was changed. `RESOURCES.md` in this directory lists all **973** resource keys the
  package reads, of which **968** do not exist in our `android/res` yet, and quotes the **46**
  string and plural bodies that name their app or advertise their product (Signal Secure Backups,
  "Donate to Signal", the donor badge, their `app_name`, and so on).
- Hardcoded brand text in the code, left exactly as theirs, each one a person-visible string:
  - `app/subscription/DonationPendingBottomSheet.kt:100` — `name = "Signal Star"`.
  - `app/subscription/receipts/ReceiptImageRenderer.kt:62` — receipt file name `"Signal-Donation-Receipt.png"`.
  - `app/account/passkey/PasskeySetupRepository.kt:41` — `RELYING_PARTY_NAME = "Signal"`.
  - `app/account/authenticator/TotpRepository.kt:42` — `ISSUER = "Signal"`.
  - `app/usernamelinks/main/UsernameLinkSettingsRepository.kt:91` — QR file name `"SignalUsernameQr.png"`.
  - `app/backups/local/LocalBackupsSettingsScreen.kt:313,330,349,372` — the default backup folder
    `/storage/emulated/0/Signal/Backups`, and `:395` `"Signal Backups"`.
  - `app/internal/InternalSettingsFragment.kt:1210` — "You'll have to re-register to use Signal again".
  - `conversation/individual/ReleaseNotesSettingsScreen.kt:186` — `ProfileName.fromParts("Signal", null)`.
  - Their `Log.*` lines that say "Signal service" are internal and are not person-visible; left alone.

## What this package needs that is still missing

414 imported symbols resolve to packages that are not in the tree yet. The largest, by import count:
`org.thoughtcrime.securesms` itself (58 — `FiatMoneyUtil`, `rememberRecipientField`, the backup
entry points), `org.signal.core.util` (35 — extension functions on their core types),
`org.signal.donations` (16 — their `lib/donations` module: `GooglePayApi`, `StripeError`,
`IDEALPaymentSource`), `org.thoughtcrime.securesms.database.model` (16 — `BodyRangeList`, `FiatValue`),
`org.signal.core.ui.compose` (10), `org.signal.libsignal.net` (10 — the TOTP/MFA credential types),
`org.thoughtcrime.securesms.backup.v2.ui` and `...ui.subscription` (14 together, parked in
`backup-port`), `org.signal.passwordmanager` (6), `com.google.accompanist.permissions` (6),
`org.signal.uicomponents.recentmediarail` (6), `org.thoughtcrime.securesms.groups.ui` (5),
`org.signal.registration.screens.signallogincredentials` (4), `org.signal.chatsettings.screens.grouppermissions` (4),
`org.signal.core.ui.compose.list` (4). Their settings DSL and host are self-contained; the screens
are not.

Same-package names that look unresolved in a naive import scan are sibling files that declare more
than one class per file; they are not missing.

## Glue for Args/Directions is temporary

A `XxxFragmentArgs` / `XxxFragmentDirections` written by hand (in `android/glue/`) exists only while the
navigation graph it stands in for is not ported. Once that graph lands in a res dir, Safe Args generates
the same class names in the same packages and the hand-written copy becomes a redeclaration. Wire/stack
ported the settings graphs, and nine of these stand-ins were deleted on `fix/settings` for that reason.
Write the glue, but expect to delete it the day the graph arrives.
