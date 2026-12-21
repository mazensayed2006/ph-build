# Cut log: payment, donation, gift and internal-debug screens

Removed in one commit. Models, repositories, state, serialization, permits and the donations
library (`android/donations-port`, the `org.signal.donations` payment-source model) stay.
Backup key screens were kept: they sit under a subscription path but they are backup UI, and
backup is a feature we ship.

## Removed (46)

- `appsettings-port/org/signal/appsettings/badges/BadgesOverviewScreen.kt` - gift/badge screen
- `appsettings-port/org/signal/appsettings/badges/SelectFeaturedBadgeScreen.kt` - gift/badge screen
- `badges-port/org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowConfirmationFragment.kt` - gift/badge screen
- `badges-port/org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowRecipientSelectionFragment.kt` - gift/badge screen
- `badges-port/org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowStartFragment.kt` - gift/badge screen
- `badges-port/org/thoughtcrime/securesms/badges/view/ViewBadgeBottomSheetDialogFragment.kt` - gift/badge screen
- `bubble-port/org/thoughtcrime/securesms/badges/gifts/viewgift/received/ViewReceivedGiftBottomSheet.kt` - gift/badge screen
- `bubble-port/org/thoughtcrime/securesms/badges/gifts/viewgift/sent/ViewSentGiftBottomSheet.kt` - gift/badge screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalPendingOneTimeDonationConfigurationFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalSettingsFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalStoryDialogLauncherFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalTerminalDonationConfigurationFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/dataseeding/DataSeedingPlaygroundFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/donor/InternalDonorErrorConfigurationFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/issues/InternalIssuesFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/issues/InternalIssuesScreen.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/remoteconfig/InternalRemoteConfigFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/remoteconfig/InternalRemoteConfigScreen.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/search/InternalSearchFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/sqlite/InternalSqlitePlaygroundFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/storage/InternalStorageServicePlaygroundFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/svr/InternalSvrPlaygroundFragment.kt` - internal-debug screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/DonationPendingBottomSheet.kt` - donation screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/TerminalDonationBottomSheet.kt` - donation screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/currency/SetCurrencyFragment.kt` - donation currency screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/CheckoutFlowActivity.kt` - payment checkout screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/CheckoutNavHostFragment.kt` - payment checkout screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/DonateToSignalFragment.kt` - donation screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/card/CreditCardFragment.kt` - payment checkout screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/card/YourInformationIsPrivateBottomSheet.kt` - payment checkout screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/gateway/GatewaySelectorBottomSheet.kt` - donation screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/paypal/PayPalCompleteOrderBottomSheet.kt` - payment method screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/paypal/PayPalConfirmationDialogFragment.kt` - payment method screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/paypal/PayPalPaymentInProgressFragment.kt` - payment method screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/stripe/Stripe3DSDialogFragment.kt` - payment method screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/stripe/StripePaymentInProgressFragment.kt` - payment method screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/transfer/details/BankTransferDetailsFragment.kt` - payment method screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/transfer/ideal/IdealTransferDetailsFragment.kt` - payment method screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/transfer/mandate/BankTransferMandateFragment.kt` - payment method screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/manage/ManageDonationsFragment.kt` - donation screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/detail/DonationReceiptDetailFragment.kt` - donation receipt screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/detail/DonationReceiptDetailScreen.kt` - donation receipt screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/list/DonationReceiptListFragment.kt` - donation receipt screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/list/DonationReceiptListScreen.kt` - donation receipt screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/subscribe/SubscribeLearnMoreBottomSheetDialogFragment.kt` - donation screen
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/thanks/ThanksForYourSupportBottomSheetDialogFragment.kt` - donation screen

## References left in files we keep

Not edited. Each is a place where the cut forces an edit inside a kept file.

- `CheckoutFlowActivity` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/CheckoutFlowActivity.kt`)
    - backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsCheckoutActivity.kt
    - bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/InAppPaymentCheckoutDelegate.kt
    - settings-port/org/thoughtcrime/securesms/components/settings/conversation/ConversationSettingsFragment.kt
- `CreditCardFragment` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/card/CreditCardFragment.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/InAppPaymentCheckoutDelegate.kt
- `DataSeedingPlaygroundFragment` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/dataseeding/DataSeedingPlaygroundFragment.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalSettingsNavigation.kt
- `DonateToSignalFragment` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/DonateToSignalFragment.kt`)
    - bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt
- `DonationPendingBottomSheet` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/DonationPendingBottomSheet.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/InAppPaymentsBottomSheetDelegate.kt
- `DonationReceiptDetailScreen` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/detail/DonationReceiptDetailScreen.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/detail/DonationReceiptDetailState.kt
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/detail/DonationReceiptDetailViewModel.kt
- `DonationReceiptListScreen` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/list/DonationReceiptListScreen.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/list/DonationReceiptListState.kt
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/list/DonationReceiptListViewModel.kt
- `InternalIssuesScreen` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/issues/InternalIssuesScreen.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/internal/issues/InternalIssuesEntry.kt
- `InternalRemoteConfigScreen` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/remoteconfig/InternalRemoteConfigScreen.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/internal/remoteconfig/InternalRemoteConfigEntry.kt
- `InternalSettingsFragment` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalSettingsFragment.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalSettingsNavigation.kt
- `ManageDonationsFragment` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/manage/ManageDonationsFragment.kt`)
    - keyvalue-port/org/thoughtcrime/securesms/keyvalue/InAppPaymentValues.kt
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/DonationsNavigation.kt
- `PayPalPaymentInProgressFragment` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/paypal/PayPalPaymentInProgressFragment.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/InAppPaymentCheckoutDelegate.kt
- `StripePaymentInProgressFragment` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/stripe/StripePaymentInProgressFragment.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/InAppPaymentCheckoutDelegate.kt
- `TerminalDonationBottomSheet` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/TerminalDonationBottomSheet.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/InAppPaymentsBottomSheetDelegate.kt
- `ThanksForYourSupportBottomSheetDialogFragment` (removed: `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/thanks/ThanksForYourSupportBottomSheetDialogFragment.kt`)
    - settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/InAppPaymentsBottomSheetDelegate.kt
- `ViewBadgeBottomSheetDialogFragment` (removed: `badges-port/org/thoughtcrime/securesms/badges/view/ViewBadgeBottomSheetDialogFragment.kt`)
    - badges-port/org/thoughtcrime/securesms/badges/view/ViewBadgeSheet.kt
    - settings-port/org/thoughtcrime/securesms/components/settings/conversation/ConversationSettingsFragment.kt
- `ViewReceivedGiftBottomSheet` (removed: `bubble-port/org/thoughtcrime/securesms/badges/gifts/viewgift/received/ViewReceivedGiftBottomSheet.kt`)
    - bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt
- `ViewSentGiftBottomSheet` (removed: `bubble-port/org/thoughtcrime/securesms/badges/gifts/viewgift/sent/ViewSentGiftBottomSheet.kt`)
    - bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt

## Second cut: launchers whose only job was a removed screen

A launcher, delegate, navigation registrar or view model whose only job was a screen that no longer
exists is part of that screen. Removed in this commit:

- `settings-port/.../subscription/DonationsNavigation.kt` - navigated only to the donation screens
- `settings-port/.../internal/InternalSettingsNavigation.kt` - registered only the internal-debug screens
- `settings-port/.../internal/issues/InternalIssuesEntry.kt` - entry that opened the removed issues screen
- `settings-port/.../internal/remoteconfig/InternalRemoteConfigEntry.kt` - entry that opened the removed remote-config screen
- `settings-port/.../subscription/receipts/detail/DonationReceiptDetail{State,ViewModel}.kt` - state and model for the removed receipt detail screen
- `settings-port/.../subscription/receipts/list/DonationReceiptList{State,ViewModel}.kt` - state and model for the removed receipt list screen
- `badges-port/.../badges/view/ViewBadgeSheet.kt` - opened the removed badge sheet

Held back, because cutting them forces an edit in a file we keep: `InAppPaymentCheckoutDelegate`
(referenced by `MessageBackupsFlowFragment` and `UpgradeToPaidTierBottomSheet`) and
`InAppPaymentsBottomSheetDelegate` (referenced by `AppSettingsNavigationActivity` and
`AppSettingsFragment`). Reported to main, not edited.

## Edits made inside kept files

The cut made eight references inside kept files dangling. Each was a branch that opened a removed
screen, and each branch was emptied with a one-line comment saying the screen was removed on
purpose, so a gap is never read as a bug:

- `ConversationFragment.kt` - the `gift_badge` and `donate` call-to-action branches removed;
  `onDonateClicked` and `onViewGiftBadgeClicked` now do nothing (their own `EditMessageHistoryDialog`
  already implements both callbacks as `= Unit`, so this is their idiom); four imports dropped
- `ConversationSettingsFragment.kt` - `ShowBadgeSheet` and `OpenDonate` branches emptied; two imports dropped
