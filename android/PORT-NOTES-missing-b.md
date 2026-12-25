# PORT-NOTES — port/missing-b: rows 81-159 of the missing-type list

Their tree: Signal-Android at `c05596c` (8.40.2). The list is `port-from-upstream.csv` (159 rows,
one row per type the wiring build cannot resolve). This branch takes rows 81-159 only: 79 rows,
65 files copied, 14 rows skipped with the reason recorded below.

Every copied file is byte-for-byte identical to their file at `c05596c`. Nothing here is edited:
packages, imports, identifiers and resource keys are theirs. No file here names their app in a string
a person reads.

## Copied (65)

| Class | Their path at c05596c | Lines | Lands at |
| --- | --- | --- | --- |
| AdvancedPinSettingsEntry | `app/src/main/java/org/thoughtcrime/securesms/preferences/AdvancedPinSettingsEntry.kt` | 71 | `android/bubble-port/org/thoughtcrime/securesms/preferences/AdvancedPinSettingsEntry.kt` |
| ApkUpdateInstaller | `app/src/main/java/org/thoughtcrime/securesms/apkupdate/ApkUpdateInstaller.kt` | 197 | `android/bubble-port/org/thoughtcrime/securesms/apkupdate/ApkUpdateInstaller.kt` |
| AssistantScreenSecurityBottomSheet | `app/src/main/java/org/thoughtcrime/securesms/components/AssistantScreenSecurityBottomSheet.kt` | 134 | `android/bubble-port/org/thoughtcrime/securesms/components/AssistantScreenSecurityBottomSheet.kt` |
| BackupsPreferenceFragment | `app/src/main/java/org/thoughtcrime/securesms/preferences/BackupsPreferenceFragment.java` | 381 | `android/bubble-port/org/thoughtcrime/securesms/preferences/BackupsPreferenceFragment.java` |
| BlockedUsersActivity | `app/src/main/java/org/thoughtcrime/securesms/blocked/BlockedUsersActivity.java` | 225 | `android/bubble-port/org/thoughtcrime/securesms/blocked/BlockedUsersActivity.java` |
| ByteArrayMediaDataSource | `app/src/main/java/org/thoughtcrime/securesms/video/ByteArrayMediaDataSource.java` | 40 | `android/bubble-port/org/thoughtcrime/securesms/video/ByteArrayMediaDataSource.java` |
| CallAudioRecordingCallback | `app/src/main/java/org/thoughtcrime/securesms/webrtc/audio/CallAudioRecordingCallback.kt` | 45 | `android/bubble-port/org/thoughtcrime/securesms/webrtc/audio/CallAudioRecordingCallback.kt` |
| CallMessageProcessor | `app/src/main/java/org/thoughtcrime/securesms/messages/CallMessageProcessor.kt` | 212 | `android/bubble-port/org/thoughtcrime/securesms/messages/CallMessageProcessor.kt` |
| ClockSkewActivity | `app/src/main/java/org/thoughtcrime/securesms/clockskew/ClockSkewActivity.kt` | 75 | `android/bubble-port/org/thoughtcrime/securesms/clockskew/ClockSkewActivity.kt` |
| ConnectionCooldown | `app/src/main/java/org/thoughtcrime/securesms/messages/ConnectionCooldown.kt` | 135 | `android/bubble-port/org/thoughtcrime/securesms/messages/ConnectionCooldown.kt` |
| ConnectivityStateCalculator | `app/src/main/java/org/thoughtcrime/securesms/net/ConnectivityStateCalculator.kt` | 90 | `android/bubble-port/org/thoughtcrime/securesms/net/ConnectivityStateCalculator.kt` |
| ConscryptSignal | `app/src/main/java/org/conscrypt/ConscryptSignal.java` | 800 | `android/bubble-port/org/conscrypt/ConscryptSignal.java` |
| ContactModelMapper | `app/src/main/java/org/thoughtcrime/securesms/contactshare/ContactModelMapper.java` | 252 | `android/bubble-port/org/thoughtcrime/securesms/contactshare/ContactModelMapper.java` |
| ContactSupportDialog | `app/src/main/java/org/thoughtcrime/securesms/components/contactsupport/ContactSupportDialog.kt` | 100 | `android/bubble-port/org/thoughtcrime/securesms/components/contactsupport/ContactSupportDialog.kt` |
| ConversationFilterSource | `app/src/main/java/org/thoughtcrime/securesms/conversationlist/chatfilter/ConversationFilterSource.kt` | 16 | `android/bubble-port/org/thoughtcrime/securesms/conversationlist/chatfilter/ConversationFilterSource.kt` |
| DataMessageProcessor | `app/src/main/java/org/thoughtcrime/securesms/messages/DataMessageProcessor.kt` | 1824 | `android/bubble-port/org/thoughtcrime/securesms/messages/DataMessageProcessor.kt` |
| DataSaverNotificationBottomSheet | `app/src/main/java/org/thoughtcrime/securesms/components/compose/DataSaverNotificationBottomSheet.kt` | 163 | `android/bubble-port/org/thoughtcrime/securesms/components/compose/DataSaverNotificationBottomSheet.kt` |
| DecryptableStreamFactory | `app/src/main/java/org/thoughtcrime/securesms/glide/DecryptableStreamFactory.kt` | 36 | `android/bubble-port/org/thoughtcrime/securesms/glide/DecryptableStreamFactory.kt` |
| DeleteAccountCountryCodeEntry | `app/src/main/java/org/thoughtcrime/securesms/delete/DeleteAccountCountryCodeEntry.kt` | 41 | `android/bubble-port/org/thoughtcrime/securesms/delete/DeleteAccountCountryCodeEntry.kt` |
| DeleteAccountCountrySelected | `app/src/main/java/org/thoughtcrime/securesms/delete/DeleteAccountCountrySelected.kt` | 12 | `android/bubble-port/org/thoughtcrime/securesms/delete/DeleteAccountCountrySelected.kt` |
| DeleteAccountEntry | `app/src/main/java/org/thoughtcrime/securesms/delete/DeleteAccountEntry.kt` | 53 | `android/bubble-port/org/thoughtcrime/securesms/delete/DeleteAccountEntry.kt` |
| DeprecatedBuildBanner | `app/src/main/java/org/thoughtcrime/securesms/banner/banners/DeprecatedBuildBanner.kt` | 69 | `android/bubble-port/org/thoughtcrime/securesms/banner/banners/DeprecatedBuildBanner.kt` |
| DomainFrontingDigicertTrustStore | `app/src/main/java/org/thoughtcrime/securesms/push/DomainFrontingDigicertTrustStore.java` | 28 | `android/bubble-port/org/thoughtcrime/securesms/push/DomainFrontingDigicertTrustStore.java` |
| DomainFrontingTrustStore | `app/src/main/java/org/thoughtcrime/securesms/push/DomainFrontingTrustStore.java` | 29 | `android/bubble-port/org/thoughtcrime/securesms/push/DomainFrontingTrustStore.java` |
| EditMessageProcessor | `app/src/main/java/org/thoughtcrime/securesms/messages/EditMessageProcessor.kt` | 206 | `android/bubble-port/org/thoughtcrime/securesms/messages/EditMessageProcessor.kt` |
| EditProfileEntry | `app/src/main/java/org/thoughtcrime/securesms/profiles/manage/editprofile/EditProfileEntry.kt` | 126 | `android/bubble-port/org/thoughtcrime/securesms/profiles/manage/editprofile/EditProfileEntry.kt` |
| EditProxyFragment | `app/src/main/java/org/thoughtcrime/securesms/preferences/EditProxyFragment.java` | 239 | `android/bubble-port/org/thoughtcrime/securesms/preferences/EditProxyFragment.java` |
| EditReactionsFragment | `app/src/main/java/org/thoughtcrime/securesms/reactions/edit/EditReactionsFragment.kt` | 181 | `android/bubble-port/org/thoughtcrime/securesms/reactions/edit/EditReactionsFragment.kt` |
| EmptyDetailScreen | `app/src/main/java/org/thoughtcrime/securesms/main/EmptyDetailScreen.kt` | 41 | `android/bubble-port/org/thoughtcrime/securesms/main/EmptyDetailScreen.kt` |
| ExpirationTimerView | `app/src/main/java/org/thoughtcrime/securesms/components/ExpirationTimerView.java` | 123 | `android/bubble-port/org/thoughtcrime/securesms/components/ExpirationTimerView.java` |
| FcmJobService | `app/src/main/java/org/thoughtcrime/securesms/gcm/FcmJobService.java` | 101 | `android/bubble-port/org/thoughtcrime/securesms/gcm/FcmJobService.java` |
| FullSignalAudioManagerApi31 | `app/src/main/java/org/thoughtcrime/securesms/webrtc/audio/FullSignalAudioManagerApi31.kt` | 331 | `android/bubble-port/org/thoughtcrime/securesms/webrtc/audio/FullSignalAudioManagerApi31.kt` |
| GroupMemberOrder | `app/src/main/java/org/thoughtcrime/securesms/groups/ui/GroupMemberOrder.kt` | 57 | `android/bubble-port/org/thoughtcrime/securesms/groups/ui/GroupMemberOrder.kt` |
| HelpEntry | `app/src/main/java/org/thoughtcrime/securesms/help/HelpEntry.kt` | 59 | `android/bubble-port/org/thoughtcrime/securesms/help/HelpEntry.kt` |
| IncomingRinger | `app/src/main/java/org/thoughtcrime/securesms/webrtc/audio/IncomingRinger.java` | 205 | `android/bubble-port/org/thoughtcrime/securesms/webrtc/audio/IncomingRinger.java` |
| LinkDeviceRepository | `app/src/main/java/org/thoughtcrime/securesms/linkdevice/LinkDeviceRepository.kt` | 579 | `android/bubble-port/org/thoughtcrime/securesms/linkdevice/LinkDeviceRepository.kt` |
| MemberLabelFragment | `app/src/main/java/org/thoughtcrime/securesms/groups/memberlabel/MemberLabelFragment.kt` | 465 | `android/bubble-port/org/thoughtcrime/securesms/groups/memberlabel/MemberLabelFragment.kt` |
| MessageDetailsFragment | `app/src/main/java/org/thoughtcrime/securesms/messagedetails/MessageDetailsFragment.kt` | 456 | `android/bubble-port/org/thoughtcrime/securesms/messagedetails/MessageDetailsFragment.kt` |
| PassphraseChangeActivity | `app/src/main/java/org/thoughtcrime/securesms/PassphraseChangeActivity.java` | 173 | `android/attachments-port/org/thoughtcrime/securesms/PassphraseChangeActivity.java` |
| PhoneNumberVisualTransformation | `app/src/main/java/org/thoughtcrime/securesms/phonenumbers/PhoneNumberVisualTransformation.kt` | 58 | `android/bubble-port/org/thoughtcrime/securesms/phonenumbers/PhoneNumberVisualTransformation.kt` |
| PushContactSelectionActivity | `app/src/main/java/org/thoughtcrime/securesms/PushContactSelectionActivity.java` | 72 | `android/attachments-port/org/thoughtcrime/securesms/PushContactSelectionActivity.java` |
| QrCrosshair | `app/src/main/java/org/thoughtcrime/securesms/qr/QrCrosshair.kt` | 58 | `android/bubble-port/org/thoughtcrime/securesms/qr/QrCrosshair.kt` |
| QrProcessor | `lib/qr/src/main/java/org/signal/qr/QrProcessor.kt` | 84 | `android/bubble-port/org/signal/qr/QrProcessor.kt` |
| ReceiptMessageProcessor | `app/src/main/java/org/thoughtcrime/securesms/messages/ReceiptMessageProcessor.kt` | 148 | `android/bubble-port/org/thoughtcrime/securesms/messages/ReceiptMessageProcessor.kt` |
| RemoteMegaphoneRepository | `app/src/main/java/org/thoughtcrime/securesms/megaphone/RemoteMegaphoneRepository.kt` | 160 | `android/bubble-port/org/thoughtcrime/securesms/megaphone/RemoteMegaphoneRepository.kt` |
| ReviewBannerView | `app/src/main/java/org/thoughtcrime/securesms/profiles/spoofing/ReviewBannerView.java` | 99 | `android/bubble-port/org/thoughtcrime/securesms/profiles/spoofing/ReviewBannerView.java` |
| RingRtcDynamicConfiguration | `app/src/main/java/org/thoughtcrime/securesms/service/webrtc/RingRtcDynamicConfiguration.kt` | 135 | `android/bubble-port/org/thoughtcrime/securesms/service/webrtc/RingRtcDynamicConfiguration.kt` |
| SafetyNumberBottomSheetFragment | `app/src/main/java/org/thoughtcrime/securesms/safety/SafetyNumberBottomSheetFragment.kt` | 84 | `android/bubble-port/org/thoughtcrime/securesms/safety/SafetyNumberBottomSheetFragment.kt` |
| SharedContactDetailsFragment | `app/src/main/java/org/thoughtcrime/securesms/contactshare/SharedContactDetailsFragment.kt` | 178 | `android/bubble-port/org/thoughtcrime/securesms/contactshare/SharedContactDetailsFragment.kt` |
| ShareSelectionAdapter | `app/src/main/java/org/thoughtcrime/securesms/sharing/ShareSelectionAdapter.java` | 11 | `android/bubble-port/org/thoughtcrime/securesms/sharing/ShareSelectionAdapter.java` |
| ShareSelectionMappingModel | `app/src/main/java/org/thoughtcrime/securesms/sharing/ShareSelectionMappingModel.java` | 40 | `android/bubble-port/org/thoughtcrime/securesms/sharing/ShareSelectionMappingModel.java` |
| ShortcutLauncherActivity | `app/src/main/java/org/thoughtcrime/securesms/ShortcutLauncherActivity.java` | 59 | `android/attachments-port/org/thoughtcrime/securesms/ShortcutLauncherActivity.java` |
| SignalConnectionsBottomSheetDialogFragment | `app/src/main/java/org/thoughtcrime/securesms/stories/settings/my/SignalConnectionsBottomSheetDialogFragment.kt` | 21 | `android/bubble-port/org/thoughtcrime/securesms/stories/settings/my/SignalConnectionsBottomSheetDialogFragment.kt` |
| SignalDataSource | `app/src/main/java/org/thoughtcrime/securesms/video/exo/SignalDataSource.java` | 121 | `android/bubble-port/org/thoughtcrime/securesms/video/exo/SignalDataSource.java` |
| StarredMessagesActivity | `app/src/main/java/org/thoughtcrime/securesms/starred/StarredMessagesActivity.kt` | 406 | `android/bubble-port/org/thoughtcrime/securesms/starred/StarredMessagesActivity.kt` |
| StoryMessageProcessor | `app/src/main/java/org/thoughtcrime/securesms/messages/StoryMessageProcessor.kt` | 169 | `android/bubble-port/org/thoughtcrime/securesms/messages/StoryMessageProcessor.kt` |
| SyncMessageProcessor | `app/src/main/java/org/thoughtcrime/securesms/messages/SyncMessageProcessor.kt` | 2304 | `android/bubble-port/org/thoughtcrime/securesms/messages/SyncMessageProcessor.kt` |
| TransferProgressIndicator | `app/src/main/java/org/thoughtcrime/securesms/components/transfercontrols/TransferProgressIndicator.kt` | 322 | `android/bubble-port/org/thoughtcrime/securesms/components/transfercontrols/TransferProgressIndicator.kt` |
| Unbindable | `app/src/main/java/org/thoughtcrime/securesms/Unbindable.java` | 5 | `android/attachments-port/org/thoughtcrime/securesms/Unbindable.java` |
| UnreadPaymentsLiveData | `app/src/main/java/org/thoughtcrime/securesms/conversationlist/model/UnreadPaymentsLiveData.java` | 70 | `android/bubble-port/org/thoughtcrime/securesms/conversationlist/model/UnreadPaymentsLiveData.java` |
| UnverifiedBannerView | `app/src/main/java/org/thoughtcrime/securesms/components/identity/UnverifiedBannerView.java` | 105 | `android/bubble-port/org/thoughtcrime/securesms/components/identity/UnverifiedBannerView.java` |
| VerificationCodeRequestedSafetyTipsBottomSheet | `app/src/main/java/org/thoughtcrime/securesms/components/verificationrequested/VerificationCodeRequestedSafetyTipsBottomSheet.kt` | 178 | `android/bubble-port/org/thoughtcrime/securesms/components/verificationrequested/VerificationCodeRequestedSafetyTipsBottomSheet.kt` |
| ViewNoteSheet | `app/src/main/java/org/thoughtcrime/securesms/nicknames/ViewNoteSheet.kt` | 170 | `android/bubble-port/org/thoughtcrime/securesms/nicknames/ViewNoteSheet.kt` |
| VoiceNotePlaybackService | `app/src/main/java/org/thoughtcrime/securesms/components/voice/VoiceNotePlaybackService.java` | 375 | `android/bubble-port/org/thoughtcrime/securesms/components/voice/VoiceNotePlaybackService.java` |
| WebRtcCallActivity | `app/src/main/java/org/thoughtcrime/securesms/components/webrtc/v2/WebRtcCallActivity.kt` | 1602 | `android/bubble-port/org/thoughtcrime/securesms/components/webrtc/v2/WebRtcCallActivity.kt` |

## Skipped (14), and why

| Row | Class | Reason |
| --- | --- | --- |
| 88 | RegistrationLockReminders | duplicate: identical copy already in store-port/.../lock/RegistrationLockReminders.java |
| 90 | ViewBadgeBottomSheetDialogFragment | cut by CUT-LOG first cut: gift/badge screen (badges/view/ViewBadgeBottomSheetDialogFragment.kt) |
| 92 | CountryCodeSelectScreen | cut by CUT-LOG third cut: registration country picker screen |
| 93 | PrepareDeviceScreen | cut by CUT-LOG third cut: device-transfer sending screen |
| 103 | EndGroupDialog | cut by CUT-LOG sixth cut: group management screen under groups/ui/ |
| 104 | GroupLimitDialog | cut by CUT-LOG sixth cut: group management screen under groups/ui/ |
| 118 | GroupsV1MigrationInfoBottomSheetDialogFragment | cut by CUT-LOG sixth cut: group management screen under groups/ui/ |
| 143 | MessageBackupsCheckoutLauncher | launcher whose only job is the cut MessageBackupsCheckoutActivity (CUT-LOG first cut, second-cut rule) |
| 145 | GroupsInCommonActivity | cut by CUT-LOG sixth cut: group management screen under groups/ui/ |
| 154 | MemberSearchFragment | cut by CUT-LOG sixth cut: group management screen under groups/ui/ |
| 155 | GroupsLearnMoreBottomSheetDialogFragment | cut by CUT-LOG sixth cut: group management screen under groups/ui/ |
| 157 | AddToGroupsActivity | cut by CUT-LOG sixth cut: group management screen under groups/ui/ |
| 158 | AddMembersActivity | cut by CUT-LOG sixth cut: group management screen under groups/ui/ |
| 159 | GroupInviteSentDialog | cut by CUT-LOG sixth cut: group management screen under groups/ui/ |

Two of the skips are decisions rather than absences, and they are the ones to check first:

- The nine `groups/ui/` screens (rows 103, 104, 118, 145, 154, 155, 157, 158, 159) are the group
  management screens CUT-LOG's sixth cut removed on purpose ("Two people, one conversation: no groups
  to create or manage"). Porting them back would put a group section into an app that has none, so they
  were left out. The files that still name them are in kept code: `ConversationSettingsFragment.kt`
  (EndGroupDialog, GroupLimitDialog, MemberSearchFragment, GroupsLearnMoreBottomSheetDialogFragment,
  AddToGroupsActivity, AddMembersActivity, GroupInviteSentDialog), `ConversationFragment.kt`
  (GroupsV1MigrationInfoBottomSheetDialogFragment), `AboutSheet.kt` (GroupsInCommonActivity),
  `RecipientDialogViewModel.java` (AddToGroupsActivity). The cut's own edits were supposed to empty
  those branches; the references are still there, so the compile errors those rows describe stay until
  the kept files are edited or the decision is reversed.
- Row 143 `MessageBackupsCheckoutLauncher` is a launcher whose only job is `MessageBackupsCheckoutActivity`,
  which CUT-LOG's first cut removed. By the second-cut rule ("a launcher whose only job was a screen that
  no longer exists is part of that screen") it went with it.

Row 105 `GroupMemberOrder` was kept despite being under `groups/ui/`: it is not a screen, it is the
comparator `groups-port/groups/LiveGroup.java` and `ConversationSettingsRepository.kt` both build.

`MemberLabelFragment` (row 121) was ported although it is a group surface: the sixth cut named
`groups/ui/` only, and `groups/memberlabel/` is outside it. Nothing in the tree references it yet.

`WebRtcCallActivity` (row 116) was ported although it is the in-call screen: CUT-PLAN listed the
in-call UI under `components/webrtc` as to-cut, but CUT-LOG's applied fifth cut kept the call layer
and did not remove it, and it is unreachable for the same reason `CallNotificationBuilder` is kept -
no call is ever placed. If the user wants the in-call UI gone, this file goes with it.

## Declared edit: the R forwarder

`glue/org/thoughtcrime/securesms/R.kt` gained 26 entries, every one a name our res dirs already
define and the forwarder did not carry yet: 2 color, 5 drawable, 3 id, 1 layout, 15 string. The files
below import `org.thoughtcrime.securesms.R` unchanged; the forwarder is what resolves them.

## What these files still need from elsewhere

181 resource names these files read do not exist in any of our res dirs yet
(string 102, id 39, drawable 21, layout 8, plurals 6, raw 2, anim 2, array 1). They belong to the
resource pass, not to a type port: adding them means copying their values and files and applying the
brand rewrites.

- layout: `blocked_users_activity`, `change_passphrase_activity`, `edit_proxy_fragment`, `edit_reactions_fragment`, `fragment_backups`, `message_details_fragment`, `stories_signal_connection_bottom_sheet`, `unverified_banner_view`
- raw: `censorship_digicert`, `censorship_fronting`
- anim: `rock`, `rock_start`
- array: `HelpFragment__categories_6`
- plurals: `WebRtcCallActivity__approve_d_requests`, `WebRtcCallActivity__d_people`, `WebRtcCallActivity__d_people_waiting`, `WebRtcCallActivity__d_people_will_be_added_to_the_call`, `WebRtcCallActivity__d_people_will_not_be_added_to_the_call`, `WebRtcCallActivity__deny_d_requests`
- string: 102 names
- id: 39 names
- drawable: 21 names
