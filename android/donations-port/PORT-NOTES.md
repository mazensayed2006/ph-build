# donations-port — their `:lib:donations`, the layer the payments data and jobs stand on

## What this is

Their `lib/donations` module, copied from `signalapp/Signal-Android` at commit `c05596c`, which is
8.40.2: **24 main Kotlin files, 1,720 lines**, byte identical to theirs except the two declared
import lines below. Their 8 test files (`src/test`, 658 lines) are not ported; see the end.

Measured at that commit: `lib/donations/src/main/java/org/signal/donations` is 24 Kotlin files and
1,720 lines; `lib/donations/src/main/res` is 111 resource files; the module's manifest is empty and
its `build.gradle.kts` is build configuration, not source.

**Why it is here.** 87 files outside this package already import `org.signal.donations`:
settings-port 56, jobs-port 13, bubble-port 9, dependencies-port 2, database-port 2, backup-port 2,
util-port 1, keyvalue-port 1, appsettings-port 1. They are the payment tables
(`InAppPaymentTable`, `InAppPaymentSubscriberRecord`), the fifteen in-app payment jobs
(`InAppPaymentSetupJob`, `InAppPaymentRedemptionJob`, `InAppPaymentStripeOneTimeSetupJob`,
`InAppPaymentStripeRecurringSetupJob`, `InAppPaymentPayPalOneTimeSetupJob`,
`InAppPaymentPayPalRecurringSetupJob`, `InAppPaymentPurchaseTokenJob`, `InAppPaymentAuthCheckJob`,
`InAppPaymentGiftSendJob`, `InAppPaymentOneTimeContextJob`, `InAppPaymentRecurringContextJob`,
`BackupSubscriptionCheckJob`, `PostRegistrationBackupRedemptionJob`, ...), the backup repository,
the key-value payment values, and the settings subscription tree (donate, gateway, card, paypal,
stripe, transfer, manage, errors, permits). Import counts by symbol: InAppPaymentType 51,
PaymentSourceType 24, StripeApi 19, StripeIntentAccessor 9, StripeDeclineCode 9, PaymentSource 9,
StripeFailureCode 6, DonationPermitsRepository 4, GooglePayApi 4, then one or two each for
StripeIntentStatus, StripeSetupIntent, StripePaymentIntent, PayPalPaymentSource,
GooglePayPaymentSource, DonationPermitIssuer, DonationPermitError, TokenPaymentSource, StripeError,
SEPADebitPaymentSource, IDEALPaymentSource, DonateWithGooglePayButton, CreditCardPaymentSource.
`ResponseFieldLogger` and `StripePaths` are used only inside the module.

## Where it lands

- `android/donations-port/org/signal/donations/` — the 24 Kotlin files, their own package path kept.
- `android/donations-res/` — the 111 resources in **a separate resource directory**, so the Google
  Pay drawables can be dropped at wiring without touching the rest of `android/res`. Inventory in
  `RESOURCES.md`.

Neither directory is in `java.srcDirs`, `kotlin.srcDirs` or `res.srcDirs`, per the rule in
`android/MERGE-NOTES.md`: a ported package is parked until its whole dependency set compiles.
Nothing outside these two directories is touched.

## What is here

| area | files | lines |
| --- | --- | --- |
| payment sources: `PaymentSource`, `PaymentSourceType`, `CreditCardPaymentSource`, `GooglePayPaymentSource`, `IDEALPaymentSource`, `PayPalPaymentSource`, `SEPADebitPaymentSource`, `TokenPaymentSource` | 8 | 192 |
| `InAppPaymentType` (the enum the payment table, the jobs and the key-value store all serialize) | 1 | 41 |
| the Stripe client: `StripeApi`, `StripePaths`, `StripeIntentAccessor`, `StripeError`, `StripeDeclineCode`, `StripeFailureCode`, `ResponseFieldLogger` | 7 | 905 |
| the Stripe JSON models: `json/StripeIntentStatus`, `json/StripePaymentIntent`, `json/StripeSetupIntent` | 3 | 74 |
| Google Pay: `GooglePayApi`, `DonateWithGooglePayButton` | 2 | 308 |
| donation permits: `permits/DonationPermitIssuer`, `permits/DonationPermitStore`, `permits/DonationPermitsRepository` | 3 | 202 |
| **total** | **24** | **1720** |

### Every file

| file | lines |
| --- | --- |
| `CreditCardPaymentSource.kt` | 15 |
| `DonateWithGooglePayButton.kt` | 87 (86 theirs + 1 declared import) |
| `GooglePayApi.kt` | 221 |
| `GooglePayPaymentSource.kt` | 28 |
| `IDEALPaymentSource.kt` | 13 |
| `InAppPaymentType.kt` | 41 |
| `PayPalPaymentSource.kt` | 10 |
| `PaymentSource.kt` | 19 |
| `PaymentSourceType.kt` | 72 |
| `ResponseFieldLogger.kt` | 27 |
| `SEPADebitPaymentSource.kt` | 13 |
| `StripeApi.kt` | 648 (647 theirs + 1 declared import) |
| `StripeDeclineCode.kt` | 65 |
| `StripeError.kt` | 17 |
| `StripeFailureCode.kt` | 43 |
| `StripeIntentAccessor.kt` | 54 |
| `StripePaths.kt` | 51 |
| `TokenPaymentSource.kt` | 22 |
| `json/StripeIntentStatus.kt` | 37 |
| `json/StripePaymentIntent.kt` | 18 |
| `json/StripeSetupIntent.kt` | 19 |
| `permits/DonationPermitIssuer.kt` | 36 |
| `permits/DonationPermitStore.kt` | 64 |
| `permits/DonationPermitsRepository.kt` | 102 |

## Declared edits — two lines, nothing else

| file | line | theirs | here | why |
| --- | --- | --- | --- | --- |
| `DonateWithGooglePayButton.kt` | 21 | (no `R` import; their module has its own `org.signal.donations.R`) | `import com.devicehealth.app.R` | the app is one module here, so `R` is ours |
| `StripeApi.kt` | 6 | (no `BuildConfig` import; their module has its own `org.signal.donations.BuildConfig`) | `import com.devicehealth.app.BuildConfig` | same: `BuildConfig.DEBUG` at line 213 is ours |

`diff -r` against their module reports exactly those two files, two added lines, and nothing else.
No package was rewritten (the package is `org.signal.donations` in both trees), no resource key was
renamed, no body, comment or line order was touched.

## The 111 resources

They sit in `android/donations-res/` under their own qualifier directories (`drawable-ar-night/`,
`drawable-hdpi/`, `values-night/`, ...), byte identical to theirs. 64 are
`donate_with_googlepay_button_content.xml` (the Google Pay wordmark in 31 locales plus the default
and night variants), 40 are the nine-patch button backgrounds in five densities plus night, and 7
are the overlay, the rounded background, the layout, two color files and one strings file. Only
`DonateWithGooglePayButton.kt` reads any of it, and it reads four keys: two colors, one drawable,
one string. Everything else belongs to the XML button (`layout/donate_with_googlepay_button.xml`),
which no Kotlin file in the module references. Details and the key list are in `RESOURCES.md`.

## What it resolves against today

74 unique imports across the 24 files: 23 platform, 32 third party, 8 resolve to code already in
this tree, 11 do not resolve to a file here (all accounted for below).

In this tree: `Buttons` and `Previews` (ui-port), `StripePaymentIntent` and `StripeSetupIntent`
(this package), `Serializer` (store-port-next), `Log` (editor-port), `FiatMoney` (core-util-port),
`RestStatusCodeError` (core-network-port). `DayNightPreviews` is declared in
`ui-port/org/signal/core/ui/compose/SignalPreviews.kt`, so it resolves too even though it has no
file of its own.

Third party: jackson (`databind`, `core`, `annotations`, `module-kotlin`), Google Play services
wallet, okhttp3 and okio, rxjava3, `org.json`, arrow-core, kotlinx-parcelize.

## What is still missing

1. **libsignal-android classes.** `org.signal.libsignal.net.RequestResult`,
   `org.signal.libsignal.net.ServerSideErrorException`,
   `org.signal.libsignal.zkgroup.{InvalidInputException, ServerPublicParams,
   VerificationFailedException}` and `org.signal.libsignal.zkgroup.donation.{DonationPermit,
   DonationPermitRequestContext, DonationPermitResponse}`. I checked libsignal `v0.109.2`, the
   version `wire/stack` pins: all of them are there. `RequestResult` and `ServerSideErrorException`
   are in `java/client/.../net/`; the zkgroup ones are in `java/shared/.../zkgroup/`, and the three
   donation classes (`DonationPermit`, `DonationPermitRequestContext`, `DonationPermitResponse`)
   are all declared in the single file `java/shared/.../zkgroup/donation/DonationPermit.kt`. So the
   permits package compiles against the pinned artifact; nothing has to be added for it.
2. **Three dependencies `android/app/build.gradle` does not carry today:** okhttp3 (the wire/stack
   pins are 5.3.2), `com.fasterxml.jackson.module:jackson-module-kotlin` (databind 2.12.0 is
   already there; `jsonMapper`, `kotlinModule` and `readValue` come from the Kotlin module), and
   `com.google.android.gms:play-services-wallet` (GooglePayApi, GooglePayPaymentSource,
   DonateWithGooglePayButton's callers). Compose, parcelize, arrow-core 2.2.2.1, rxjava 3.1.10,
   okio 3.17.0 and jackson-databind 2.12.0 are already in the app build.
3. `com.devicehealth.app.BuildConfig` and `com.devicehealth.app.R` are generated by the build, so
   the two declared imports resolve once the package is in a source set.

## Open decisions this port leaves to you (nothing invented)

- **`GooglePayApi.kt:129` — `private const val MERCHANT_NAME = "Signal"`.** This is not a resource
  and not a comment: it is the merchant name the Google Pay sheet shows the payer. It names their
  app, and our brand policy says nothing a person reads may. I left the body exactly as theirs
  because inventing a merchant name would be inventing behaviour, and because the same situation
  (their brand hardcoded in Kotlin) is already recorded in `MERGE-NOTES.md` as "replace at the
  resource stage rather than rebrand". The res stage cannot reach it, though: it needs a one-line
  edit here at wiring time, and the value has to be whatever merchant the payment processor holds
  for this app, not just our display name. Please decide.
- **`StripeApi.kt:49,52` — `RETURN_URL_SCHEME = "sgnlpay"` and
  `RETURN_URL_IDEAL = "https://signaldonations.org/stripe/return/ideal"`.** These are the URLs
  Stripe sends the payer back to after 3DS and after iDEAL. `sgnlpay` is their app's URL scheme and
  their manifest registers the intent filter for it; our app registers neither, and
  `signaldonations.org` is their donation host. I left both verbatim. Wiring needs a scheme of ours
  plus the matching intent filter in our manifest, otherwise a 3DS return goes nowhere.
- Nothing else in the module names their app: the remaining "Signal" occurrences are the
  `Copyright ... Signal Messenger, LLC` headers, which are theirs and stay.

## Deployer steps

1. Add `../donations-port` to `java.srcDirs` and `kotlin.srcDirs`.
2. Add `../donations-res` to `res.srcDirs` — or leave it out entirely if the Google Pay button is
   not wanted; nothing else in the module needs it.
3. Add okhttp3, `jackson-module-kotlin` and `play-services-wallet` to `android/app/build.gradle`.
4. Settle the two decisions above (`MERCHANT_NAME`, the Stripe return URLs and their intent filter).
5. Nothing to delete: no file in this tree duplicates any file here.

## What I could not port, and why

- **The 8 test files** (`src/test`, 658 lines): `ResponseFieldLoggerTest`, `StripeApiGetIntentTest`,
  `StripeIntentAccessorTest`, `StripePaymentIntentTest`, `StripeSetupIntentTest`,
  `DonationPermitStoreTest`, `DonationPermitsRepositoryTest`, `TestDonationPermitServer`. They are
  outside the stated scope (the 24 main files) and need their own test source set, robolectric and
  `testFixtures(project(":lib:libsignal-service"))`, none of which this app module has. Their
  content is unchanged and still at the tag if they are wanted later.
- **The module's `build.gradle.kts` and its empty `AndroidManifest.xml`** are build configuration,
  not source; the dependencies they declare are listed above instead.
