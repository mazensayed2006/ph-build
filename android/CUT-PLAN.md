# Cut plan: payments, donations and internal-debug screens

Generated, not yet applied. Rule: a file goes only if it is a screen (Fragment, Activity,
Compose Screen, bottom sheet or dialog) in a payments/donations/gift/badge path, or an
internal-debug screen. Models, repositories, state, serialization and permit code stay.

## Screens to remove (58 files)

- `appsettings-port/org/signal/appsettings/badges/BadgesOverviewScreen.kt`
- `appsettings-port/org/signal/appsettings/badges/SelectFeaturedBadgeScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/ConfirmRecoveryKeyBottomSheet.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/EnterKeyScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsCheckoutActivity.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsConfirmRecoveryKeyScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsEducationScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsFlowFragment.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsKeyEducationScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsKeyRecordScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsKeyVerifyScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsTypeSelectionScreen.kt`
- `badges-port/org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowConfirmationFragment.kt`
- `badges-port/org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowRecipientSelectionFragment.kt`
- `badges-port/org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowStartFragment.kt`
- `badges-port/org/thoughtcrime/securesms/badges/view/ViewBadgeBottomSheetDialogFragment.kt`
- `bubble-port/org/thoughtcrime/securesms/badges/gifts/viewgift/received/ViewReceivedGiftBottomSheet.kt`
- `bubble-port/org/thoughtcrime/securesms/badges/gifts/viewgift/sent/ViewSentGiftBottomSheet.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/remote/SubscriptionNotFoundBottomSheet.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalPendingOneTimeDonationConfigurationFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalSettingsFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalStoryDialogLauncherFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalTerminalDonationConfigurationFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/backup/InternalBackupPlaygroundFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/dataseeding/DataSeedingPlaygroundFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/donor/InternalDonorErrorConfigurationFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/issues/InternalIssuesFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/issues/InternalIssuesScreen.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/remoteconfig/InternalRemoteConfigFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/remoteconfig/InternalRemoteConfigScreen.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/search/InternalSearchFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/sqlite/InternalSqlitePlaygroundFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/storage/InternalStorageServicePlaygroundFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/svr/InternalSvrPlaygroundFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/DonationPendingBottomSheet.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/TerminalDonationBottomSheet.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/currency/SetCurrencyFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/CheckoutFlowActivity.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/CheckoutNavHostFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/DonateToSignalFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/card/CreditCardFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/card/YourInformationIsPrivateBottomSheet.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/gateway/GatewaySelectorBottomSheet.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/paypal/PayPalCompleteOrderBottomSheet.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/paypal/PayPalConfirmationDialogFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/paypal/PayPalPaymentInProgressFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/stripe/Stripe3DSDialogFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/stripe/StripePaymentInProgressFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/transfer/details/BankTransferDetailsFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/transfer/ideal/IdealTransferDetailsFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/transfer/mandate/BankTransferMandateFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/manage/ManageDonationsFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/detail/DonationReceiptDetailFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/detail/DonationReceiptDetailScreen.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/list/DonationReceiptListFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/list/DonationReceiptListScreen.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/subscribe/SubscribeLearnMoreBottomSheetDialogFragment.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/thanks/ThanksForYourSupportBottomSheetDialogFragment.kt`

## References from files we keep (25 symbols)

Each one is a place where removing the screen would force an edit inside a kept file.

- `CheckoutFlowActivity` -> `bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/InAppPaymentCheckoutDelegate.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/conversation/ConversationSettingsFragment.kt`
- `CreditCardFragment` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/InAppPaymentCheckoutDelegate.kt`
- `DataSeedingPlaygroundFragment` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalSettingsNavigation.kt`
- `DonateToSignalFragment` -> `bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt`
- `DonationPendingBottomSheet` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/InAppPaymentsBottomSheetDelegate.kt`
- `DonationReceiptDetailScreen` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/detail/DonationReceiptDetailState.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/detail/DonationReceiptDetailViewModel.kt`
- `DonationReceiptListScreen` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/list/DonationReceiptListState.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/receipts/list/DonationReceiptListViewModel.kt`
- `EnterKeyScreen` -> `backup-port/org/thoughtcrime/securesms/backup/v2/ui/verify/VerifyBackupKeyActivity.kt`
- `InternalBackupPlaygroundFragment` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalSettingsNavigation.kt`
- `InternalIssuesScreen` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/issues/InternalIssuesEntry.kt`
- `InternalRemoteConfigScreen` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/remoteconfig/InternalRemoteConfigEntry.kt`
- `InternalSettingsFragment` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/InternalSettingsNavigation.kt`
- `ManageDonationsFragment` -> `keyvalue-port/org/thoughtcrime/securesms/keyvalue/InAppPaymentValues.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/DonationsNavigation.kt`
- `MessageBackupsCheckoutActivity` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/MessageBackupsCheckoutLauncher.kt`
- `MessageBackupsKeyEducationScreen` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/local/LocalBackupsEntry.kt`
- `MessageBackupsKeyRecordScreen` -> `backup-port/org/thoughtcrime/securesms/backup/v2/ui/verify/ForgotBackupKeyFragment.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/local/LocalBackupsEntry.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/remote/BackupKeyDisplayEntry.kt`
- `MessageBackupsKeyVerifyScreen` -> `backup-port/org/thoughtcrime/securesms/backup/v2/ui/verify/ConfirmBackupKeyDisplayFragment.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/local/LocalBackupsEntry.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/remote/BackupKeyDisplayEntry.kt`
- `PayPalPaymentInProgressFragment` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/InAppPaymentCheckoutDelegate.kt`
- `StripePaymentInProgressFragment` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/donate/InAppPaymentCheckoutDelegate.kt`
- `SubscriptionNotFoundBottomSheet` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/remote/RemoteBackupsSettingsFragment.kt`
- `TerminalDonationBottomSheet` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/InAppPaymentsBottomSheetDelegate.kt`
- `ThanksForYourSupportBottomSheetDialogFragment` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/InAppPaymentsBottomSheetDelegate.kt`
- `ViewBadgeBottomSheetDialogFragment` -> `badges-port/org/thoughtcrime/securesms/badges/view/ViewBadgeSheet.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/conversation/ConversationSettingsFragment.kt`
- `ViewReceivedGiftBottomSheet` -> `bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt`
- `ViewSentGiftBottomSheet` -> `bubble-port/org/thoughtcrime/securesms/conversation/v2/ConversationFragment.kt`

## Needs a look before cutting (17)

These matched the path pattern but are backup-key screens that sit under a subscription path. They are not payment screens; either they stay or they are a separate decision.

- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/ConfirmRecoveryKeyBottomSheet.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/EnterKeyScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsCheckoutActivity.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsConfirmRecoveryKeyScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsEducationScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsFlowFragment.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsKeyEducationScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsKeyRecordScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsKeyVerifyScreen.kt`
- `backup-port/org/thoughtcrime/securesms/backup/v2/ui/subscription/MessageBackupsTypeSelectionScreen.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/remote/SubscriptionNotFoundBottomSheet.kt`
- `settings-port/org/thoughtcrime/securesms/components/settings/app/internal/backup/InternalBackupPlaygroundFragment.kt`
- `EnterKeyScreen` -> `backup-port/org/thoughtcrime/securesms/backup/v2/ui/verify/VerifyBackupKeyActivity.kt`
- `MessageBackupsKeyEducationScreen` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/local/LocalBackupsEntry.kt`
- `MessageBackupsKeyRecordScreen` -> `backup-port/org/thoughtcrime/securesms/backup/v2/ui/verify/ForgotBackupKeyFragment.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/local/LocalBackupsEntry.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/remote/BackupKeyDisplayEntry.kt`
- `MessageBackupsKeyVerifyScreen` -> `backup-port/org/thoughtcrime/securesms/backup/v2/ui/verify/ConfirmBackupKeyDisplayFragment.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/local/LocalBackupsEntry.kt`, `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/remote/BackupKeyDisplayEntry.kt`
- `SubscriptionNotFoundBottomSheet` -> `settings-port/org/thoughtcrime/securesms/components/settings/app/backups/remote/RemoteBackupsSettingsFragment.kt`

## Calls and webrtc: the scope, before cutting

Decision: calls are cut. This app is text and media between two people and has never placed a call.

What the code says, measured before touching anything: 48 distinct `org.thoughtcrime.securesms.{calls,
service.webrtc, components.webrtc, webrtc}.*` symbols are imported by files we keep, and the heaviest
are `service.webrtc.links` (31 imports), `webrtc.audio` (21), `service.webrtc` (18) and
`service.webrtc.state` (11). By the rule that has held all night, that means the webrtc layer is named
in signatures across the conversation and notification code, so the layer stays and only the screens go.

To cut (screens and their surfaces): the call log (`CallLogActivity`, `CallLogFragment`,
`CallLogAdapter`), the in-call UI under `components/webrtc`, the call notification builders, and the
`calls/log` + `calls/links` screens.

To keep: `service.webrtc.*` (the controllers and state the conversation code names), `webrtc.audio`,
`webrtc.locks`, `service.webrtc.links` (call-link credentials are referenced by the backup importer).

Before cutting, list every place a person can start a call: the call button in the conversation header,
the call entry in the conversation menu, call notifications, and the call log entry in settings. Those
are product surfaces, so they come back as a list to main rather than as edits made on the strength of
a general instruction.

Not yet applied.
