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

## Third cut: registration screens, change-number, device transfer

This app has no phone number and no registration: people sign in with a username and a password on our
own server, and the app boots into the chat. Every screen in those flows was a door to a room we do
not have.

Screens removed (8):
- `registration/ui/captcha/CaptchaFragment.kt` - the registration captcha screen
- `registration/ui/countrycode/CountryCodeSelectScreen.kt` - the country picker for a phone number
- `registration/ui/shared/RegistrationScreen.kt` - the shared registration scaffold
- `registration/olddevice/preparedevice/PrepareDeviceScreen.kt` - device transfer, sending side
- `registration/olddevice/transferaccount/TransferScreen.kt` - device transfer, receiving side
- `registration/olddevice/QuickTransferOldDeviceActivity.kt` - the quick-transfer activity
- `registration/fragments/ContactSupportBottomSheetFragment.kt` - support sheet shown inside registration
- `registration/fragments/RegistrationViewDelegate.kt` - the view delegate those screens shared

Change-number flow removed (18 files): everything under
`components/settings/app/changenumber/` - the activity, lock screen, verify/enter-code fragments, the
captcha and country-code wrappers, the repository and the view model. It exists to change a phone
number this app never has.

Also removed: `migrations/FixChangeNumberErrorMigrationJob.kt` and its two version registrations plus
its job-factory entry. It repairs a desync caused by a server bug during a change-number the app can
no longer perform, and it skips at runtime on an unregistered account.

Edits made inside kept files, each one line of intent:
- `MediaSendV3Activity.kt` - the `GoToQuickTransfer` command no longer opens the transfer screen
- `PassphraseRequiredActivity.java` - the change-number lock state can no longer be reached, and its intent is null
- `AppSettingsNavigationActivity.kt` - the change-number routes are no longer registered
- `AccountSettingsFragment.kt`, `AccountSettingsViewModel.kt`, `AppSettingsActivity.kt` - the change-number
  destinations are unhandled
- `AccountSettingsScreen.kt` - the change-phone-number row is gone from the account screen
- `JobManagerFactories.java`, `ApplicationMigrations.java` - the repair job is unregistered

Kept, because kept code names them: the registration logic layer - `data/**`, `data/network/**`, the
three `v2` controllers, `NetworkController`, `RegistrationRoute`, `StorageController`, `RestoreDecision`,
`RegistrationDependencies`, `ReceiptCredentialResult`, `PreExistingRegistrationData`, `StoredProfileData`,
the proto types, `ui/RegistrationIntents`, `ui/RegistrationState`, `ui/countrycode/{Country,CountryUtils,
CountryCodeState,CountryCodeViewModel}`, `ui/restore/**`, `sms/**`, `util/**`, `viewmodel/**`.

## Fourth cut: the text-story editor

`mediasend/v2/text/TextStoryPostCreationFragment.kt` removed. Stories are off, and the editor was the
last story surface in media send. Its host, `MediaSendV3Activity`, lost the `Callback` supertype and
the three properties it forced (`textStoryDestinations`, `isAddToGroupStoryFlow`, `textStoryDraftText`);
its editor slot now passes an empty composable, because the slot is a required parameter of the media
send screen.

## Fifth cut: calls

This app is text and media between two people and has never placed a call. The call layer stays as
types because kept code names it in signatures (48 distinct webrtc/calls imports; `service.webrtc.*`,
`webrtc.audio`, `webrtc.locks`, `service.webrtc.links`, `CallLogRow`, `CallIntent`, `EglBaseWrapper`,
`CommunicationActions`). What goes is every surface a person could reach.

Surfaces removed, each with a one-line note:
- `ConversationFragment`: the call button handler, the join-group-call action and the call-link join action
- `NewConversationActivity`: the video-call action on a contact row
- the two call buttons on contact search rows, removed in the shared model (`ContactSearchModels`) so
  they disappear from all three flows that use it rather than being hidden at each call site
- the Calls and Stories tabs: `MainListRoute` is now Chats and Archive only, `MainNavigationViewModel`
  has one back stack, no calls back stack, no active-call observation and no call-link push, and the
  navigation bar destinations are whatever `ALL_DESTINATIONS` says with no per-tab filtering left
  behind. No empty slot and no dead index: the enum entries are gone, so nothing enumerates them.

Kept on purpose: `CallNotificationBuilder`. It is not a surface - it is the call service's notification
plumbing, named by `SignalCallManager` and `ActiveCallManager`, and a call notification cannot appear
because no call is ever placed. Cutting it would mean editing the call service, not removing a door.

## Sixth cut: groups, phone contacts, stickers

None of these are in this app. Two people, one conversation: no groups to create or manage, no phone
contact list to sync or delete from, and no sticker packs to preview.

- group management screens: everything under `groups/ui/` (17 files) - create group, add details,
  group member and permission screens. The group *model* (`groups-port/groups/**`, `GroupId`,
  `GroupManager`, `LiveGroup`) stays, because the conversation code names it.
- phone contacts: `contacts/management/**` (5 files) - the delete-contact activity, view model and its
  dialogs. The paged contact search the forward flow uses stays.
- sticker preview: `StickerPackPreviewActivityV2`, `StickerPreviewBottomSheet`,
  `StickerPackPreviewAction`, `StickerPackPreviewViewModelV2`, `StickerPackPreviewEvent`. The sticker
  models the emoji path names (`StickerPack`, `StickerLocator`, `StickerUrl`, the search repository)
  stay.

Edits in kept files, each one line: `NewConversationActivity` no longer opens the create-group screen,
and `ConversationFragment` no longer opens a sticker pack preview from three places (the media
keyboard action, a sticker message tap, and a sticker pack link).

## Group settings section, from the chat settings screen

This app has one conversation between two people and no groups, so a group section in settings is a room we do not have.

- `settings-port/.../settings/conversation/group/GroupSettingsScreen.kt` - the group settings screen itself. Cut.
- `settings-port/.../settings/conversation/group/GroupSettingsViewModel.kt` - its view model. Cut; nothing we keep names it in a signature any more.
- `settings-port/.../settings/conversation/group/GroupSettingsState.kt`, `GroupSettingsEvent.kt` - its state and events. Cut.
- `settings-port/.../settings/conversation/ConversationSettingsFragment.kt` - edited, not cut: the group view model, the add-members result listener, the `GroupContent` composable, the `group` half of `dispatch`, the add-members activity-result branch and the six `group = {...}` arguments came out, each with a one-line note where the branch was emptied. The individual, note-to-self and release-notes sections are untouched, and the group action arms in `handleAction` stay because `ConversationSettingsAction` is a type we keep.

## Screens that exist only to choose a conversation

His decision (Dec 21, 11:49 PM): one conversation is the whole app. There is no chat list and no person picker.

- No chat-list screen exists in this tree to remove; the ported tree had none.
- The recipient picker package (`recipients-ui-port`: `RecipientPicker`, `RecipientSelection`, `SelectedRecipientChips`, `RecipientLookupFailureMessage`, `findby/`) exists to feed new-conversation and forward-to. With one conversation there is nothing to pick, so it is queued for removal once the conversation and settings branches land, so the two do not collide.
- Kept, because a kept screen uses them: `bottomsheet/RecipientBottomSheetDialogFragment`, `about/AboutSheet` - both are reached from the chat's own settings.

## Call links: the behaviour, not the data

Calls are gone, so nothing in this app creates, joins or refreshes a call link. His decision: keep the data types (they are columns on the recipient and call tables), remove what talks to the server.

- `bubble-port/.../service/webrtc/links/SignalCallLinkManager.kt` - the manager that creates, peeks and updates links. Cut.
- `jobs-port/.../jobs/RefreshCallLinkDetailsJob.kt` - its refresh job. Cut.
- `SignalCallManager.getCallLinkManager()` - the only place the manager was constructed. Branch removed with a note; the class is otherwise untouched.
- `JobManagerFactories` - the job's registration line removed with a note.
- Kept on purpose: `CallLinkRoomId`, `CallLinkCredentials`, `CallLinkState`, `ReadCallLinkResult`. `CallLinkRoomId` is a field on `Recipient` and is queried by `RecipientTable` and `CallLinkTable`; removing it would change the recipient model rather than delete a call screen.

## The new registration layer

Their new registration is a Compose module (`org.signal.registration.*`) whose sources are not in this checkout at all. This app registers on our own screen, so the layer goes and every route that used to open it opens ours instead.

- `registration-port/org/signal/registration/screens/remotebackuprestore/RemoteBackupRestoreProgress.kt` - cut.
- `tail-port/org/signal/registration/NetworkController.kt` - cut.
- `registration-port/.../registration/v2/AppRegistrationStorageController.kt`, `AppRegistrationNetworkController.kt`, `AppContactSupportController.kt` - cut; they implement interfaces that only exist in the absent module.
- `ApplicationContext.initializeRegistrationDependencies()` - removed with its call and the four imports it alone used, with a note where the call was.
- `RegistrationIntents` - kept, and every factory now returns `NativeRegistrationActivity.intent(context)` instead of the module's activity. The four screens that call it (`UnregisteredNotifier`, `PassphraseRequiredActivity`, `Dialogs`, `AccountSettingsEntry`) are untouched.
- `PassphraseRequiredActivity` - its three registration routes now return our activity's intent.
- Kept: `org.signal.registration.proto.RegistrationProvisionMessage`, which is generated from `protowire/registration` and is used by the old registration package.
## Seventh cut: forwarding to another conversation

This app has one chat. There is nobody to forward to, so the forward sheet — its activity, its
bottom sheet, its fragment, its full-screen dialog, its screen, its bottom bar and its view model
(11 files under `conversation/mutiselect/forward`) — is gone. Kept, because it is the data layer and
nothing else names it any more: `MultiselectForwardRepository.kt` and `MultiselectForwardState.kt`.

Edits in kept files, each one line of intent:
- `ConversationFragment` - the `MultiselectForwardBottomSheet.Callback` supertype and its two
  callbacks, the sticker-pack send branch and `handleForwardMessageParts` are emptied with a note.
- `ShareActivity` - the `MultiselectForwardFragment.Callback` supertype, its six callbacks and the
  `ensureFragment` body are emptied with a note. Sharing into the app still resolves its data; it
  no longer shows a recipient list.

## Deferred, not cut: the media overview

`MediaOverviewActivity` is not in the app, and `ConversationFragment.handleViewMedia` no longer opens
it. This one is a **gap, not a silent cut**: the media overview is wanted, and it is deferred because
it needs the media layer underneath it - one glide module (ours is a version behind theirs:
`GlideStreamConfig` is missing `MIN_MARK_LIMIT`/`MAX_MARK_LIMIT`), `lib/apng`, `lib/blurhash`, the
fonts package (`TypefaceCache`, `TextToScript`) and the generated `databaseprotos`
(`BodyRangeList`, `StoryTextPost`) which our tree does not build. Porting the screen without them
adds errors instead of removing them.

## Eighth cut: sticker management and the sticker pack preview

Stickers are not part of this app, so the two screens behind the keyboard's sticker tab are gone.
The package stays: `mms/StickerSlide`, the migrations, the editor and `StickerPackRecord` all still
call into it, and `StickerPreviewPopup` and `StickerPreviewDataFactory` are not screens.

- `stickers/manage/StickerManagementScreen.kt` - the management screen itself (Compose). Cut.
- `stickers/manage/StickerManagementViewModel.kt`, `StickerPackListItems.kt` - its view model and
  list items. Cut.
- `stickers/preview/StickerPackPreviewAdapter.java`, `StickerPackPreviewRepository.java`,
  `StickerPackPreviewViewModel.java` - the pack preview list. Cut.
- `stickers/preview/StickerPreviewEvent.kt`, `StickerPreviewViewModel.kt` - the single-sticker
  preview state. Cut.
- `ConversationFragment` - edited, not cut: the `StickerManagementClicked` branch and
  `onStickerManagementClicked()` are emptied with a one-line note each. The `ViewStickerPackClicked`
  and `SendStickerPackClicked` branches were already emptied in the seventh cut.
- Kept on purpose: `StickerManagementRepository` (the keyboard's remove-pack action still uninstalls
  through it) and `StickerFavoriteRepository` (favouriting from the sticker keyboard).

## Ninth cut: the shared contact details screen

Sharing a contact is not part of this app; the `ContactShare` contracts were cut earlier.

- `contactshare/SharedContactDetailsActivityV2.kt` - the screen. Cut.
- `ConversationFragment` - edited, not cut: `onSharedContactDetailsClicked` is emptied with a
  one-line note, and the import goes. The contact card in a received message still renders, and
  "message this contact" / "add to contacts" stay.

## apkupdate (self-updater)

The app is distributed from its own download page, so it has no self-update channel of its own.

- `bubble-port/.../apkupdate/` (5 files: ApkUpdateDownloadManagerReceiver, ApkUpdateInstaller, ApkUpdateNotifications, ApkUpdatePackageInstallerReceiver, ApkUpdateRefreshListener) — removed.
- `jobs-port/.../jobs/ApkUpdateJob.kt` — removed, and its factory line in `JobManagerFactories`.
- `ApplicationContext.java` — the `ApkUpdateRefreshListener.schedule(this)` call and its import removed.
- `settings-port/.../updates/AppUpdatesSettingsViewModel.kt` — the check-for-updates action now a note instead of a job.

## stories: the text story renderer

- `bubble-port/.../stories/StoryTextPostView.kt` — removed; text stories are not part of this app.
- `StoryTextPostModel.kt` — the bitmap `Decoder` removed with it; the model itself stays because the quote view reads its text.
- `glide/SignalGlideComponents.java` — the two model registrations removed.

## donations and in-app payments

This app takes no payments, and a "donate to their project" screen is not ours to show.

- `donations-port/org/signal/donations/` — the whole package removed (payment sources, Stripe, PayPal, Google Pay, IDEAL, SEPA, permits).
- Kept as types only, moved to `glue/org/signal/donations/`: `InAppPaymentType`, `PaymentSourceType`, `StripeDeclineCode`, `StripeFailureCode`. Backup and subscription state name them; nothing charges anything.
- `settings-port/.../settings/app/subscription/` (38 files) — removed, with the donation routes in `AppSettingsActivity` and `EditProfileActivity` noted where they were.
- Eleven `InAppPayment*` jobs, `InAppPaymentTable`, `InAppPaymentSubscriberRecord`, `badges/gifts/flow/GooglePayButton.kt` — removed.
- `util/Environment.kt` — the Stripe and Google Pay configuration block removed.
- `glue/org/signal/donations/permits/DonationPermitsRepository.kt` — an empty seam so the dependency graph resolves.

## change number

- `settings-port/.../settings/app/changenumber/ChangeNumberRepository.kt` — removed.
- `SyncMessageProcessor` — the `PniChangeNumber` apply call replaced by a note; the sync-message bookkeeping around it stays.
- The settings route was already noted empty; the intent helper stays unused.

## Not definable here: the two core-ui styles the bottom sheets ask for

`Signal_Text_BodyMedium` and `Widget_Signal_FixedRoundedCorners_Messages` are referenced by the
ported bottom sheets, and neither exists in this app. Both were tried the way the merge agent did
`Signal_Text_BodyMedium` elsewhere: no `parent` line, the source's own attributes copied, only
framework attributes. Either one alone still makes `packageReleaseResources` write a `values.xml`
that `parseReleaseLocalResources` refuses to parse ("Failed to parse XML resource file
.../values/values.xml"), so this is not about a missing parent - adding a style of that name to
`ported-res/values/styles.xml` breaks the merge. `ConversationContextMenuAnimation`, added the same
way with `parent="@android:style/Animation"`, parses fine, so styles as such are not the problem.
They stay out until someone with the build config can look at the merge.

## the paid-backup purchase flow

Backups here are free; nothing is sold, so the flow that sold a plan is gone.

- `backup-port/.../backup/v2/ui/subscription/`: `MessageBackupsFlowFragment`, `MessageBackupsFlowViewModel`, `MessageBackupsFlowState`, `MessageBackupsTypeSelectionScreen` - removed. They were reachable only from each other, and the view model was the last place still asking `RecurringInAppPaymentRepository` for a subscription.
- Kept: `MessageBackupsType` (the state model names it), the recovery-key screens, `BackupUpgradeAvailabilityChecker` and `GooglePlayServicesAvailability` (the storage settings read them).

## the profile creation screen

`profiles/edit/CreateProfileFragment.java` and its `profiles/edit/pnp/` page come over verbatim with
`layout/create_profile_fragment.xml`, `layout/who_can_find_me_by_phone_number_fragment.xml`, the
`ic_group_24` drawable, `camera_icon_background_tint` (light and night), and the strings they read.

The nav graph is untouched: `navigation/create_profile.xml` already matches the source byte for byte,
with the `createProfileFragment` destination and its two actions (`_to_avatar_picker`,
`_to_phoneNumberPrivacy`). No other graph includes it upstream either - `CreateProfileActivity`
inflates it directly - so it is not an orphan destination.

One line is cut inside the fragment: the description field's link opened the source project's support
article, which is not this app's, so the click listener is empty and says so.

## Eleventh cut: the badge screens in the edit profile flow

Donations are not part of this app, and the badge screens are the donation surface: what you have
given, and what a monthly donation gets you.

- `EditProfileNavigation.kt` - edited, not cut: the `registerBadgeScreens(parentEventEmitter)` call
  and its import are gone, with a one-line note where the call was. The badge itself still renders
  on a profile; only the screen that manages it is gone.

## Twelfth cut: the call log's peek column and the GIF keyboard's pagination

- `CallLogRow.kt` - the `callLinkPeekInfo` field and its import are gone from both row types, and
  `CallLinkTable` no longer asks the (absent) call manager for a snapshot. Calls are not part of
  this app, so a call row has no live state to show.
- `ConversationGroupCallViewModel.kt` - the group call peek is emptied with a one-line note.
- `SignalGifKeyboardRepository.kt` - a page always comes back empty; `GiphyPagination` is not
  carried, and GIF search is not part of the first version.

## Thirteenth cut: the GIF tab

A GIF page that always comes back empty is a button that opens nothing, which reads as broken. The
tab is no longer offered; everything behind it stays where it is.

- `MediaKeyboardViewModel.kt` - edited, not cut: the offered tabs filter no longer lets
  `MediaKeyboardTab.GIF` through, where it used to depend on `RemoteConfig.gifSearchAvailable`. The
  `GifTab`, `GifPageScreen` and `GifPageViewModel` are untouched.
- `SignalGifKeyboardRepository.kt` - a page comes back empty (the twelfth cut), which is now
  unreachable from the keyboard.

## Fourteenth cut: the payment and contact buttons on the attachment keyboard

A button that opens nothing reads as a broken app, so the keyboard now offers only buttons that work.

- `AttachmentKeyboardButton.java` - the `PAYMENT` and `CONTACT` constants are gone. `PAYMENT` opened
  a payments flow this app does not have; `CONTACT` called `launchSelectContact`, which is already a
  no-op because contact sharing was cut. Left: `GALLERY`, `FILE`, `LOCATION`, `POLL`.
- `ConversationFragment` - the two matching `when` branches are gone.
- `AttachmentKeyboardFragment` - `removePaymentFilter` and the call that applied it are gone with
  them; `updateButtonsAvailable` is emptied with a note, since nothing is restricted any more.

## The contact card in a received message is no longer tappable

The card used to open `SharedContactDetailsActivityV2`, which the ninth cut removed, so the tap went
nowhere. `ConversationItem.SharedContactClickListener` now passes the tap through to the message
itself, the way a tap on any other part of the bubble behaves. The card still draws, and the
"add to contacts" and "message this contact" actions still work.

## Fifteenth cut: the call buttons in the conversation toolbar

The conversation's three-dot menu carried two always-visible icons - video call and call - and both
led to a no-op, because calls are not part of this app. A button that does nothing when tapped is
worse than a button that is not there.

- `bubble-res/menu/conversation_first_render.xml`, `conversation_callable_secure.xml`,
  `conversation_callable_groupv2.xml` - the `menu_video_secure` and `menu_call_secure` items are
  gone. The ids stay declared in `ported-res/values/ids.xml`, so the menu code that still names them
  compiles; they simply never appear.
- `ConversationFragment` - `presentGroupCallJoinButton()` is no longer called, with a note where the
  call was. The view model and the view are untouched.

## Sixteenth cut: the forward action in the selection bar and the reaction bar

Forwarding was cut in the seventh cut, but two entry points survived it: the forward action in the
multiselect bar and the forward chip in the long-press reaction row. Both called
`handleForwardMessageParts`, whose body is empty.

- `ConversationFragment` - the `shouldShowForwardAction()` block in the selection bar is gone.
- `ReactionMenu.kt` - the `ReactionAction.FORWARD` chip is gone. `ReactionAction.FORWARD` itself and
  the branch that handles it stay, because the enum is a type we keep and nothing reaches it now.

## Seventeenth cut: "reply privately"

The reaction row offered "Reply privately", which saves a quote draft in the author's chat and opens
that conversation. This app has one chat and no chat list, so the action promises a screen that does
not exist.

- `ReactionMenu.kt` - the `shouldShowReplyPrivatelyAction()` chip is gone.
- `ConversationFragment` - `handleReplyPrivately` is emptied with a note; the branch that reaches it
  stays because `ReactionAction` is a type we keep.

`NewConversationActivity` was checked too: nothing outside itself names it, so it has no entry point
to remove.

## The sticker in a message is no longer a dead tap

A sticker that was already playing called `onStickerClicked`, whose body is empty because the sticker
preview sheet was removed. `ConversationItem.StickerClickListener` now passes that tap through to the
message, the same way the contact card does. A stopped sticker still plays on tap.

## Eighteenth cut: anything that opens a conversation with someone else

This app talks to one person. An action that opens a thread with anybody else breaks that, even when
the screen it opens exists.

- `ConversationFragment.onMessageSharedContactClicked` - "Message this contact" is emptied with a
  note. The contact card's tap already passes through to the message.
- `ShowAdminsBottomSheetDialog` - tapping an admin only closes the sheet now, with a note.

## The link preview and the gift badge stop offering what they cannot open

- `ConversationItem` - a call link preview no longer shows a "Join call" action and a sticker pack
  link no longer shows a "View pack" action; both screens are gone, and the link itself still opens
  in a browser. A gift badge passes its tap through to the message instead of calling the removed
  gift sheets.

## Nineteenth cut: the manage-stickers button in the media keyboard

The sticker tab's top bar carried a "manage stickers" button that called
`MediaKeyboardAction.StickerManagementClicked`, whose handler is empty because the management screen
was removed. The button is gone; the sticker tab itself still lists what has been received.

## Twentieth cut: the call buttons, the call log, the badge and group sections, the "see all" row

His instruction (Dec 24): the app is one conversation; every screen he never opens is another crash
waiting for him. Entry points first, dead code second, and nothing that changes the chat, media,
voice or settings he does use.

What was still reachable, and is not any more:

- **The two call buttons in the chat's settings** (`IndividualSettingsViewModel.CallBarState`): they
  were shown whenever the peer was registered, which is always, and `ConversationSettingsAction
  .StartVideoCall/StartAudioCall` still called `CommunicationActions.startVideoCall`. Calls are not
  in this build, so both flags are now `false`. Message, mute and search stay.
- **The two call buttons on the recipient sheet** (`RecipientBottomSheetDialogFragment`), the sheet a
  tap on an avatar opens: same two flags, now `false`. The message button stays.
- **The call log section** in the same settings screen (`callLogSection(state.calls)`), and with it
  `shared/CallLogSection.kt`, which nothing else called. `CallRowResources.kt` stays (it is a mapping,
  not a surface) with its one doc line updated.
- **The internal-details row** (`InternalDetailsButton`): a debug screen this app does not ship.
- **The starred-messages row**: keeping messages is not part of this app; the screen it opened is now
  unreachable and stays where it is, as with every other cut screen.
- **The badge section and the groups-in-common section**: both returned early (no badges, no groups),
  so neither could paint anything; the three private composables behind them (`badgeSection`,
  `groupsInCommonSection`, `BadgeRow`) are deleted.
- **The shared media rail's "see all" row** (`SharedMediaSection`): it opened `MediaOverviewActivity`,
  whose view model is a stand-in, so the screen listed nothing (`KNOWN-GAPS.md`). The rail itself
  still opens each picture it shows. This is the one row whose removal touches a feature that is
  *wanted and deferred*, so it is noted here rather than done silently.

Four activities deleted with their manifest entries, because nothing in the tree starts them (checked
by name across every source directory, every layout and the page's own `src/`):

- `glue/.../NativeConversationActivity.kt` - the earlier host design. `ChatEntry` starts
  `ConversationHostActivity`; this one had only its own `intent()` factory naming it.
- `bubble-port/.../messagerequests/CalleeMustAcceptMessageRequestActivity.java`
- `settings-port/.../account/twofactor/verify/TwoFactorVerifyActivity.kt`
- `backup-port/.../backup/v2/ui/verify/VerifyBackupKeyActivity.kt`

Not touched, and why: `MediaEditActivity` (the editor screen he asked for; its only entry point,
`MainActivity.openEditor`, no longer exists, so it is unreachable but it is *his* screen, not Signal's
dead weight - reported rather than deleted). The attachment keyboard's POLL and LOCATION buttons, the
in-chat search, message requests and the sticker tab all stay: each is chat behaviour, and removing
one would change the screen he actually uses.

## Not a cut: `IdentityKey` is public

`check-public-cross-package.py` refused the tree before any of the above: 53 uses of a package-private
`com.devicehealth.app.IdentityKey` from `org.thoughtcrime.*`. Those ported files mean Signal's own
`IdentityKey` and the guard matches on the bare name, but the guard is right about the cost of being
wrong, and `public` costs nothing. One word, no behaviour.

## Second pass: the donation leaves nothing names (10 files)

After the screens went, the engine behind them came apart from the inside out. This commit is the
files that no other file in the tree names, in code or in a layout: every one was checked by
extracting its declared types and functions and searching the whole tree for the name.

- `donations-port/org/signal/donations/DonateWithGooglePayButton.kt` - the Google Pay button
- `settings-port/.../subscription/InAppPaymentsExtensions.kt` - `PaymentSource.toProto` and the
  two payment-source conversions; no call site anywhere
- `settings-port/.../subscription/DonationEvent.kt`
- `settings-port/.../subscription/DonationPendingBottomSheetViewModel.kt` - its sheet went in the first pass
- `settings-port/.../subscription/ui/CurrencySelection.kt`, `ui/IdealWeroButton.kt`, `ui/PayPalButton.kt`
- `settings-port/.../subscription/errors/DonationErrorDialogs.kt`
- `settings-port/.../subscription/currency/SetCurrencyViewModel.kt` - its fragment went in the first pass
- `settings-port/.../subscription/completed/TerminalDonationViewModel.kt` - its sheet went in the first pass

Kept because something still names them: `InAppPaymentsRepository` (17 files), `DonationError` and
`DonationErrorNotifications` (the error type is built in the repository), `DonationErrorParams`,
`DonationsConfigurationExtensions` (the gift repository and the donor config read it),
`NetworkFailure`, `BadgeImage`, the permit stack and `GooglePayRepository`/`GooglePayComponent`
(both named from `AppDependencies` and the conversation).

## Parked: the donation engine, behind the crypto rebuild

`489fcda2` takes the donation leaves nothing names. The rest of the engine - `InAppPaymentsRepository`
(17 files name it), `DonationError`/`DonationErrorNotifications`, `DonationErrorParams`,
`DonationsConfigurationExtensions`, the permit stack, `GooglePayRepository`/`GooglePayComponent`,
`InAppPaymentTable`, `InAppPaymentSubscriberRecord`, `InAppPaymentValues`, `donations-res`,
`RefreshDonationSubscriptionStatusJob` - stays where it is, on purpose.

The chain runs through `AppDependencies` + `ApplicationDependencyProvider`, `AppSettingsRoute.DonationsRoute`,
`ConversationFragment.onDonateClicked`, `ConversationSettingsFragment` `OpenDonate`, `EditProfileViewModel`,
`InternalSettingsRepository` and `RemoteBackupsSettingsViewModel`. The last link is the
`SUBSCRIPTION_STATUS` branch in `SyncMessageProcessor`: the job cannot go without that branch moving, and
the message path is being rewritten by the crypto rebuild. Cutting the engine now would leave the message
processor enqueueing a job that no longer exists, which is a crash on his phone, not a smaller app.
Reopen this after the crypto work is clear of `SyncMessageProcessor`.

## Group screens: the four nothing names (4 files)

Same test as the donation leaves: declared names extracted, every .kt/.java/.xml searched.

- `groups-port/org/thoughtcrime/securesms/groups/ui/GroupLimitDialog.java`
- `bubble-port/.../groups/ui/invitesandrequests/invite/EnableInviteLinkError.java`
- `bubble-port/.../groups/ui/invitesandrequests/requesting/RequestingMembersFragment.java`
- `bubble-port/.../groups/ui/migration/GroupsV1MigrationSuggestionsDialog.java`

The rest of the group screens stay for now because kept code opens them: `ChooseNewAdminActivity`
(from `LeaveGroupDialog`), `LeaveGroupDialog` and `GroupDescriptionDialog` (from the chat settings),
`GroupJoinBottomSheetDialogFragment` and `GroupJoinUpdateRequiredBottomSheetDialogFragment` (from
`CommunicationActions`), `RemoveFromGroupDialog` and `GroupErrors` (from the recipient bottom sheet).

### The sixteen group jobs: fifteen are parked with the donation engine

`AvatarGroupsV1DownloadJob` went on its own - nothing outside `jobs-port` names it, and the factory
registration went with it. The other fifteen stay, and for the same reason the donation engine stays:
they are enqueued from `GroupManagerV2`, `GroupTable`, `RecipientTable`, `ThreadTable`, `MessageSender`,
`ScheduledMessageManager`, `GroupsV2StateProcessor`, `DataMessageProcessor` and
`ApplicationDependencyProvider` - the group model and the message path this cut deliberately keeps.
Removing a job whose enqueue site stays is a `NoClassDefFoundError` on a phone, so they wait until the
message path is clear of the crypto rebuild, exactly like `RefreshDonationSubscriptionStatusJob`.
