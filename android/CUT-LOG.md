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
