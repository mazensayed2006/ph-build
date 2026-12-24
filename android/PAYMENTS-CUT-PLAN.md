# The payment cut, planned

The tree is at 441 errors; 61 of them are the payment feature. This is the plan for removing it
without the cascade that cost us 470 errors the first time (827 -> 1297, reverted).

## What actually fails

- `donations-port/.../GooglePayApi.kt` (33 errors) and `GooglePayPaymentSource.kt` (7): the Google
  Play billing SDK is not a dependency and should not become one.
- `payments-port/payments/VerifierFactory.kt` (21): the MobileCoin SDK is not a dependency.

Everything else in those two packages compiles.

## What depends on it, in the order that matters

- `GooglePayRepository` is referenced from `ConversationActivity`, `AppSettingsActivity`,
  `AppSettingsNavigationActivity`, `GooglePayComponent`, `GatewaySelectorViewModel`. It is the
  Google Pay entry point, not a leaf.
- `StripeApi.Gateway` implements `GooglePayApi.Gateway`.
- `InAppPaymentsExtensions` branches on `GooglePayPaymentSource`.
- `Environment.Donations.GOOGLE_PAY_CONFIGURATION` builds a Google Pay configuration.
- `VerifierFactory` is referenced only by `MobileCoinMainNetConfig` and `MobileCoinTestNetConfig`.

## Order of work

1. **Google Pay out.** Delete `GooglePayApi.kt`, `GooglePayPaymentSource.kt`, `GooglePayRepository`,
   `GooglePayComponent`, and the `GatewaySelectorViewModel` branch that offers it. Drop
   `StripeApi.Gateway`, the `Environment.Donations.GOOGLE_PAY_CONFIGURATION` block and the
   `InAppPaymentsExtensions` branch. Keep the Stripe/PayPal payment sources: they compile.
2. **MobileCoin out.** Delete `payments-port/payments/` with `MobileCoinMainNetConfig` and
   `MobileCoinTestNetConfig`, then follow the wallet references in `database-port`, `jobs-port`,
   `keyvalue-port` and `settings-port` — the wallet tables and the ledger jobs go with it.
3. **Then the screens.** `settings/app/subscription/` keeps its state and its repositories (the
   backup and storage code reads them) and loses the checkout, boost, donate and completed screens.
4. **Then the strings.** The `DonateToSignal*` strings are the last thing that names their project
   in a resource file; they go when nothing reads them.

## The rule that made the first attempt fail

Deleting a package is not the same as removing a feature. Both times the feature was a column in a
table, a state value in the key-value store and a row in a settings screen, and the package was the
smallest part of it. Follow the references first, delete leaves before roots, and never delete a
package whose types appear in `AppDependencies`.
