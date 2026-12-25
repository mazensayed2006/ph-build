# Resources their `backup` package reads

The ported package makes **299** resource references that resolve through this app's `R`: 254 string, 6 plurals, 22 drawable, 4 layout, 12 id, 1 dimen.

Internal keys keep their names, per `android/MERGE-NOTES.md`. This port renames none. Every key below is
absent from `android/res` today except `ic_notification`, so the res stage declares all of them under these
exact names.

## Their brand inside these strings

**36** of the string and plural bodies name their app or advertise their product. The port keeps the keys and
leaves the bodies alone; the res stage owns the wording. Each one is listed with the body it must replace.

| key | their body |
| --- | --- |
| `BackupAlertBottomSheet__an_error_occurred` | An error occurred and your backup could not be completed. Make sure you're on the latest version of Signal and try again. If this problem persists, contact support. |
| `BackupAlertBottomSheet__reregistered_your_signal_account` | Re-registered your Signal account too many times. |
| `BackupAlertBottomSheet__to_finish_downloading_your_signal_backup` | To finish downloading your Signal Backup your device needs %1$s of storage space. |
| `BackupAlertBottomSheet__youll_continue_to_have_access_to_the_free` | You'll continue to have access to the free Signal Secure Backups plan. |
| `BackupAlertBottomSheet_network_failure_support_email` | Signal Android Backup export network error |
| `BackupSetupCompleteBottomSheet__body` | This could take a while. You can use Signal normally while backing up. |
| `BackupSetupCompleteBottomSheet__optimize_storage` | Optimize Signal storage |
| `BackupStatusRow__your_last_backup_latest_version` | Your last backup couldn't be completed. Make sure you're on the latest version of Signal and try again. |
| `BackupUpsellBottomSheet__body` | Paid Signal Secure Backup plans save all media you send and receive, up to a maximum of 100GB. Never lose a photo or video when you get a new phone or reinstall Signal. |
| `BackupUpsellBottomSheet__thanks_for_supporting` | Thanks for supporting Signal |
| `CouldNotCompleteBackupRestoreSheet__body_retry` | To try again, uninstall and re-install Signal on this device, and choose \"Restore or transfer\". |
| `GooglePlayServicesAvailability__service_disabled_message` | To subscribe to Signal Secure Backups, enable Google Play services on your phone and sign into the Google Play store. |
| `GooglePlayServicesAvailability__service_invalid_message` | You can't subscribe to Signal Secure backups because your phone does not support Google Play services. Contact the phone manufacturer for assistance. |
| `GooglePlayServicesAvailability__service_missing_message` | To subscribe to Signal Secure backups, you need to install Google Play services on your phone. |
| `GooglePlayServicesAvailability__service_update_required_message` | To subscribe to Signal Secure Backups, update Google Play service on your phone. |
| `GooglePlayServicesAvailability__service_updating_message` | To subscribe to Signal Secure backups please wait for Google Play services to finish updating. |
| `MessageBackupsConfirmRecoveryKeyScreen__your_recovery_key_could_not_be_confirmed` | Your recovery key could not be confirmed. Make sure you've saved your Signal Login in your password manager, or enter your recovery key manually. |
| `MessageBackupsConfirmRecoveryKeyScreen__your_recovery_key_is_a_64_character_code` | Your recovery key is a 64-character code you received with your Signal Login. It's required to restore your backup. If you forget your key, you will not be able to recover your account. |
| `MessageBackupsEducationScreen__backup_your_messages_and_media` | Back up your messages and media using Signal's secure, end-to-end encrypted storage service. Never lose a message when you get a new phone or reinstall Signal. |
| `MessageBackupsKeyEducationScreen__local_backup_with_remote_enabled_description_bold` | This is the same as your Signal Secure Backups recovery key. |
| `MessageBackupsKeyEducationScreen__remote_backup_with_local_enabled_description` | Your recovery key is a 64-character code that lets you restore your backups when you re-install Signal. |
| `MessageBackupsKeyEducationScreen__restore_a_signal_secure_backup` | Restore a Signal Secure Backup |
| `MessageBackupsKeyEducationScreen__restore_your_signal_secure_backup` | Restore your Signal Secure Backup |
| `MessageBackupsKeyRecordScreen__backup_key_password_manager_id` | Signal Secure Backups |
| `MessageBackupsKeyRecordScreen__confirm_save_to_password_manager_body` | Only store your recovery key in a password manager that you trust is secure. Signal does not make a recommendation on which password manager is right for you. |
| `MessageBackupsKeyRecordScreen__creating_a_new_key_is_only_necessary` | Creating a new key is only necessary if someone else knows your key. You will have to re-upload your backup, including media. If you are using \"Optimize Signal storage\" you will have to download offloaded media first. |
| `MessageBackupsKeyRecordScreen__password_save_prompt_disabled_message` | You previously chose not to save passwords for Signal to Google Password Manager. In your Google Password Manager settings, remove Signal from \"Declined sites and apps\" and try again. |
| `MessageBackupsKeyRecordScreen__signal_will_not` | Signal will not be able to help you restore your backup if you lose your key. Store it somewhere safe and secure, and do not share it with others. |
| `MessageBackupsKeyRecordScreen__to_create_a_new_backup_key` | To create a new recovery key, you must turn off \"Optimize Signal storage\" and wait until your media has been downloaded. When the download is complete, you can create a new key. |
| `MessageBackupsKeyVerifyScreen__enter_the_recovery_key_from_your_signal_login` | Enter the recovery key from your Signal Login |
| `MessageBackupsTypeSelectionScreen__all_backups_are_end_to_end_encrypted` | All backups are end-to-end encrypted. Signal is a non-profit—paying for backups helps support our mission. |
| `MessageBackupsTypeSelectionScreen__thanks_for_supporting_signal` | Thanks for supporting Signal! |
| `Notification_youve_reached_your_backup_storage_limit` | You've reached your backup storage limit. Free up space in Signal to continue backing up chats and media. |
| `RecoveryKeyWarningSheetContent__for_your_recovery_key_never_respond` | for your recovery key. Never respond to a chat pretending to be Signal. Store your recovery key somewhere safe and never share it with anyone. |
| `RecoveryKeyWarningSheetContent__signal_will_never_message_you` | Signal will never message you |
| `RemoteBackupsSettingsFragment__signal_backups` | Signal Secure Backups |

## string (254)

- `BackupAlertBottomSheet__an_error_occurred`
- `BackupAlertBottomSheet__an_error_occurred_and`
- `BackupAlertBottomSheet__back_up_now`
- `BackupAlertBottomSheet__backup_failed`
- `BackupAlertBottomSheet__check_for_update`
- `BackupAlertBottomSheet__check_to_make_sure_your_payment_method`
- `BackupAlertBottomSheet__contact_support`
- `BackupAlertBottomSheet__couldnt_complete_backup`
- `BackupAlertBottomSheet__couldnt_redeem_your_backups_subscription`
- `BackupAlertBottomSheet__dont_download_backup`
- `BackupAlertBottomSheet__download_backup_now`
- `BackupAlertBottomSheet__download_your_backup_data`
- `BackupAlertBottomSheet__download_your_backup_data_today`
- `BackupAlertBottomSheet__free_up_s_on_this_device`
- `BackupAlertBottomSheet__got_it`
- `BackupAlertBottomSheet__have_too_many_devices_using_the_same_subscription`
- `BackupAlertBottomSheet__if_you_skip_restore_the`
- `BackupAlertBottomSheet__learn_more`
- `BackupAlertBottomSheet__manage_backups`
- `BackupAlertBottomSheet__manage_subscription`
- `BackupAlertBottomSheet__not_now`
- `BackupAlertBottomSheet__reregistered_your_signal_account`
- `BackupAlertBottomSheet__skip`
- `BackupAlertBottomSheet__skip_restore`
- `BackupAlertBottomSheet__skip_restore_question`
- `BackupAlertBottomSheet__subscribe_for_s_month`
- `BackupAlertBottomSheet__to_finish_downloading_your_signal_backup`
- `BackupAlertBottomSheet__to_free_up_space_offload`
- `BackupAlertBottomSheet__too_many_devices_have_tried`
- `BackupAlertBottomSheet__try_later`
- `BackupAlertBottomSheet__you_can_begin_paying_for_backups_again`
- `BackupAlertBottomSheet__you_have_s_of_media_thats_not_on_this_device`
- `BackupAlertBottomSheet__youll_continue_to_have_access_to_the_free`
- `BackupAlertBottomSheet__your_backups_subscription_expired`
- `BackupAlertBottomSheet__your_backups_subscription_failed_to_renew`
- `BackupAlertBottomSheet__your_backups_subscription_has_expired`
- `BackupAlertBottomSheet__your_subscription_couldnt_be_renewed`
- `BackupAlertBottomSheet_export_failure_filter`
- `BackupAlertBottomSheet_network_failure_support_email`
- `BackupDialog_choose_folder`
- `BackupDialog_copied_to_clipboard`
- `BackupDialog_delete_backups`
- `BackupDialog_delete_backups_statement`
- `BackupDialog_disable_and_delete_all_local_backups`
- `BackupDialog_enable_backups`
- `BackupDialog_enable_local_backups`
- `BackupDialog_enter_backup_passphrase_to_verify`
- `BackupDialog_no_file_picker_available`
- `BackupDialog_passphrase_was_not_correct`
- `BackupDialog_please_acknowledge_your_understanding_by_marking_the_confirmation_check_box`
- `BackupDialog_verify`
- `BackupDialog_you_successfully_entered_your_backup_passphrase`
- `BackupKeyRotationDialogs__limit_exceeded_body_no_backups`
- `BackupProgressService_title`
- `BackupProgressService_title_downloading`
- `BackupSetupCompleteBottomSheet__back_up_now`
- `BackupSetupCompleteBottomSheet__body`
- `BackupSetupCompleteBottomSheet__optimize_storage`
- `BackupSetupCompleteBottomSheet__optimize_subtitle`
- `BackupSetupCompleteBottomSheet__title`
- `BackupStatusRow__backup_file_too_large`
- `BackupStatusRow__cancel_download`
- `BackupStatusRow__download_device_has_low_battery`
- `BackupStatusRow__download_no_internet`
- `BackupStatusRow__download_waiting_for_wifi`
- `BackupStatusRow__downloading_s_of_s_s`
- `BackupStatusRow__learn_more`
- `BackupStatusRow__not_backing_up_old_messages`
- `BackupStatusRow__not_enough_disk_space`
- `BackupStatusRow__not_enough_space`
- `BackupStatusRow__restore_device_has_low_battery`
- `BackupStatusRow__restore_no_internet`
- `BackupStatusRow__restore_waiting_for_wifi`
- `BackupStatusRow__restoring_s_of_s_s`
- `BackupStatusRow__skip_download`
- `BackupStatusRow__your_last_backup`
- `BackupStatusRow__your_last_backup_latest_version`
- `BackupStatus__cancel_restore_media`
- `BackupStatus__cancel_upload`
- `BackupStatus__details`
- `BackupStatus__free_up_s_of_space_to_download_your_media`
- `BackupStatus__hide`
- `BackupStatus__restore_complete`
- `BackupStatus__restore_paused`
- `BackupStatus__restoring_media`
- `BackupStatus__resume`
- `BackupStatus__status_creating_backup`
- `BackupStatus__status_device_has_low_battery`
- `BackupStatus__status_no_internet`
- `BackupStatus__status_size_of_size`
- `BackupStatus__status_waiting_for_wifi`
- `BackupStatus__upload_complete`
- `BackupStatus__upload_paused`
- `BackupStatus__uploading_backup`
- `BackupUpsellBottomSheet__body`
- `BackupUpsellBottomSheet__full_text_media_backup`
- `BackupUpsellBottomSheet__no_thanks`
- `BackupUpsellBottomSheet__price_per_month`
- `BackupUpsellBottomSheet__save_on_device_storage`
- `BackupUpsellBottomSheet__storage_100gb`
- `BackupUpsellBottomSheet__subscribe_for`
- `BackupUpsellBottomSheet__text_and_all_media`
- `BackupUpsellBottomSheet__thanks_for_supporting`
- `BackupUpsellBottomSheet__title`
- `CouldNotCompleteBackupRestoreSheet__body_error`
- `CouldNotCompleteBackupRestoreSheet__body_retry`
- `CouldNotCompleteBackupRestoreSheet__learn_more`
- `CouldNotCompleteBackupRestoreSheet__title`
- `CreateBackupBottomSheet__depending_on_the_size`
- `CreateBackupBottomSheet__free_tier`
- `CreateBackupBottomSheet__you_are_all_set`
- `DownloadYourBackupTodayDialog__dont_download`
- `DownloadYourBackupTodayDialog__download`
- `DownloadYourBackupTodayDialog__download_your_backup_today`
- `DownloadYourBackupTodayDialog__you_have_s_of_backup_data`
- `GooglePlayServicesAvailability__install_play_services`
- `GooglePlayServicesAvailability__learn_more`
- `GooglePlayServicesAvailability__service_disabled_message`
- `GooglePlayServicesAvailability__service_disabled_title`
- `GooglePlayServicesAvailability__service_invalid_message`
- `GooglePlayServicesAvailability__service_missing_message`
- `GooglePlayServicesAvailability__service_missing_title`
- `GooglePlayServicesAvailability__service_update_required_message`
- `GooglePlayServicesAvailability__service_update_required_title`
- `GooglePlayServicesAvailability__service_updating_message`
- `GooglePlayServicesAvailability__service_updating_title`
- `GooglePlayServicesAvailability__update`
- `LocalBackupJobApi29_backup_failed`
- `LocalBackupJobApi29_tap_to_manage_backups`
- `LocalBackupJobApi29_there_is_not_enough_space`
- `LocalBackupJobApi29_your_backup_contains_a_very_large_file`
- `LocalBackupJobApi29_your_backup_could_not_be_verified`
- `LocalBackupJobApi29_your_backup_directory_has_been_deleted_or_moved`
- `LocalBackupJobApi29_your_backup_file_is_too_large`
- `MessageBackupsConfirmRecoveryKeyScreen__confirm_recovery_key`
- `MessageBackupsConfirmRecoveryKeyScreen__confirm_your_recovery_key`
- `MessageBackupsConfirmRecoveryKeyScreen__enter_manually`
- `MessageBackupsConfirmRecoveryKeyScreen__error_confirming_recovery_key`
- `MessageBackupsConfirmRecoveryKeyScreen__recovery_key_confirmed`
- `MessageBackupsConfirmRecoveryKeyScreen__you_will_be_prompted_with_your_saved_password`
- `MessageBackupsConfirmRecoveryKeyScreen__your_recovery_key_could_not_be_confirmed`
- `MessageBackupsConfirmRecoveryKeyScreen__your_recovery_key_is_a_64_character_code`
- `MessageBackupsEducationScreen__backup_your_messages_and_media`
- `MessageBackupsEducationScreen__continue`
- `MessageBackupsEducationScreen__delete_your_backup_anytime`
- `MessageBackupsEducationScreen__end_to_end_encrypted`
- `MessageBackupsEducationScreen__not_now`
- `MessageBackupsEducationScreen__optional_always`
- `MessageBackupsFlowFragment__a_backup_deletion_is_in_progress`
- `MessageBackupsFlowFragment__a_network_failure_occurred`
- `MessageBackupsFlowFragment__authentication_required`
- `MessageBackupsFlowFragment__to_set_up_secure_backups_confirm_its_you`
- `MessageBackupsFlowFragment__unlock_to_set_up_secure_backups`
- `MessageBackupsKeyEducationScreen__if_you_lose_it`
- `MessageBackupsKeyEducationScreen__local_backup_upgrade_description`
- `MessageBackupsKeyEducationScreen__local_backup_upgrade_description_bold`
- `MessageBackupsKeyEducationScreen__local_backup_with_remote_enabled_description_bold`
- `MessageBackupsKeyEducationScreen__remote_backup_with_local_enabled_description`
- `MessageBackupsKeyEducationScreen__remote_backup_with_local_enabled_description_bold`
- `MessageBackupsKeyEducationScreen__restore_a_signal_secure_backup`
- `MessageBackupsKeyEducationScreen__restore_on_device_backup`
- `MessageBackupsKeyEducationScreen__restore_your_signal_secure_backup`
- `MessageBackupsKeyEducationScreen__store_your_recovery`
- `MessageBackupsKeyEducationScreen__use_this_key_to`
- `MessageBackupsKeyEducationScreen__view_recovery_key`
- `MessageBackupsKeyEducationScreen__your_backup_key_is_a`
- `MessageBackupsKeyEducationScreen__your_new_recovery_key`
- `MessageBackupsKeyEducationScreen__your_recovery_key`
- `MessageBackupsKeyRecordScreen__backup_key_password_manager_id`
- `MessageBackupsKeyRecordScreen__cant_save_to_password_manager_title`
- `MessageBackupsKeyRecordScreen__confirm_recovery`
- `MessageBackupsKeyRecordScreen__confirm_save_to_password_manager_body`
- `MessageBackupsKeyRecordScreen__confirm_that_your_recovery`
- `MessageBackupsKeyRecordScreen__continue`
- `MessageBackupsKeyRecordScreen__copy_to_clipboard`
- `MessageBackupsKeyRecordScreen__create_a_new_backup_key`
- `MessageBackupsKeyRecordScreen__create_new_key`
- `MessageBackupsKeyRecordScreen__creating_a_new_key_is_only_necessary`
- `MessageBackupsKeyRecordScreen__download_media`
- `MessageBackupsKeyRecordScreen__exit_backup_setup`
- `MessageBackupsKeyRecordScreen__exit_backup_setup_confirm`
- `MessageBackupsKeyRecordScreen__go_to_settings`
- `MessageBackupsKeyRecordScreen__keep_your_key_safe`
- `MessageBackupsKeyRecordScreen__limit_exceeded_body`
- `MessageBackupsKeyRecordScreen__limit_exceeded_title`
- `MessageBackupsKeyRecordScreen__missing_password_manager_message`
- `MessageBackupsKeyRecordScreen__next`
- `MessageBackupsKeyRecordScreen__ok`
- `MessageBackupsKeyRecordScreen__password_save_prompt_disabled_message`
- `MessageBackupsKeyRecordScreen__record_your_backup_key`
- `MessageBackupsKeyRecordScreen__recover_key_confirmed`
- `MessageBackupsKeyRecordScreen__recover_key_error`
- `MessageBackupsKeyRecordScreen__recover_key_error_body`
- `MessageBackupsKeyRecordScreen__save_key_manually`
- `MessageBackupsKeyRecordScreen__save_to_password_manager`
- `MessageBackupsKeyRecordScreen__save_to_password_manager_success`
- `MessageBackupsKeyRecordScreen__save_your_recovery_key`
- `MessageBackupsKeyRecordScreen__see_full_key`
- `MessageBackupsKeyRecordScreen__see_key_again`
- `MessageBackupsKeyRecordScreen__signal_will_not`
- `MessageBackupsKeyRecordScreen__this_key_is_required_to_recover`
- `MessageBackupsKeyRecordScreen__this_key_is_the_same_as_your_on_device_recovery_key`
- `MessageBackupsKeyRecordScreen__to_create_a_new_backup_key`
- `MessageBackupsKeyRecordScreen__turn_off_and_download`
- `MessageBackupsKeyRecordScreen__you_have_not_finished_setting_up_backups`
- `MessageBackupsKeyRecordScreen__your_recovery_key`
- `MessageBackupsKeyVerifyScreen__backup_key`
- `MessageBackupsKeyVerifyScreen__confirm_your_backup_key`
- `MessageBackupsKeyVerifyScreen__enter_the_backup_key_that_you_just_recorded`
- `MessageBackupsKeyVerifyScreen__enter_the_recovery_key_from_your_signal_login`
- `MessageBackupsKeyVerifyScreen__incorrect_backup_key`
- `MessageBackupsKeyVerifyScreen__see_key_again`
- `MessageBackupsTypeSelectionScreen__all_backups_are_end_to_end_encrypted`
- `MessageBackupsTypeSelectionScreen__change_backup_type`
- `MessageBackupsTypeSelectionScreen__choose_free_plan`
- `MessageBackupsTypeSelectionScreen__current_plan`
- `MessageBackupsTypeSelectionScreen__free`
- `MessageBackupsTypeSelectionScreen__full_media_backup`
- `MessageBackupsTypeSelectionScreen__full_text_message_backup`
- `MessageBackupsTypeSelectionScreen__learn_more`
- `MessageBackupsTypeSelectionScreen__more_about_this_plan`
- `MessageBackupsTypeSelectionScreen__paid`
- `MessageBackupsTypeSelectionScreen__s_month`
- `MessageBackupsTypeSelectionScreen__s_of_storage_s_photos`
- `MessageBackupsTypeSelectionScreen__subscribe`
- `MessageBackupsTypeSelectionScreen__subscribe_for_x_month`
- `MessageBackupsTypeSelectionScreen__text_plus_all_your_media`
- `MessageBackupsTypeSelectionScreen__thanks_for_supporting_signal`
- `MessagesBackupsTypeSelectionScreen__choose_your_backup_plan`
- `Notification_an_error_occurred_and_your_backup`
- `Notification_backup_failed`
- `Notification_backup_storage_full`
- `Notification_youve_reached_your_backup_storage_limit`
- `RecoveryKeyWarningSheetContent__do_not_share_key`
- `RecoveryKeyWarningSheetContent__do_not_share_your_recovery_key`
- `RecoveryKeyWarningSheetContent__for_your_recovery_key_never_respond`
- `RecoveryKeyWarningSheetContent__got_it`
- `RecoveryKeyWarningSheetContent__learn_more`
- `RecoveryKeyWarningSheetContent__learn_more_period`
- `RecoveryKeyWarningSheetContent__share_key`
- `RecoveryKeyWarningSheetContent__signal_will_never_message_you`
- `RegistrationActivity_next`
- `RemoteBackupsSettingsFragment__authentication_required`
- `RemoteBackupsSettingsFragment__signal_backups`
- `RemoteBackupsSettingsFragment__to_view_your_key`
- `RemoteBackupsSettingsFragment__unlock_to_view_backup_key`
- `VerifyBackupPinScreen__enter_the_backup_key_that_you_recorded`
- `VerifyBackupPinScreen__enter_your_backup_key`
- `VerifyBackupPinScreen__forgot_key`
- `backup_support_url`
- `cancel`
- `ok`
- `recovery_key_phishing_support_url`
- `remote_backup_support_url`

## plurals (6)

- `BackupAlertBottomSheet__your_backup_plan_has_expired`
- `BackupAlertBottomSheet__your_device_hasnt`
- `MessageBackupsTypeSelectionScreen__last_d_days_of_media`
- `MessageBackupsTypeSelectionScreen__text_plus_d_days_of_media`
- `NoManualBackupBottomSheet__no_backup_for_d_days`
- `NoManualBackupBottomSheet__you_have_not_completed_a_backup`

## drawable (22)

- `backup_confirm_80`
- `ic_notification`
- `ic_signal_backup`
- `ic_warning_40`
- `image_signal_backups`
- `image_signal_backups_clock`
- `image_signal_backups_key`
- `image_signal_backups_lock`
- `image_signal_backups_plans`
- `image_signal_backups_subscribed`
- `symbol_album_compact_bold_16`
- `symbol_backup_error_24`
- `symbol_backup_light`
- `symbol_check_square_compact_20`
- `symbol_folder_24`
- `symbol_heart_compact_bold_16`
- `symbol_lock_compact_20`
- `symbol_number_24`
- `symbol_tap_20`
- `symbol_thread_compact_bold_16`
- `symbol_trash_compact_20`
- `symbol_x_circle_24`

## layout (4)

- `backup_choose_location_dialog`
- `backup_enable_dialog`
- `backup_enable_dialog_v29`
- `enter_backup_passphrase_dialog`

## id (12)

- `backup_enable_dialog_folder_name`
- `code_fifth`
- `code_first`
- `code_fourth`
- `code_second`
- `code_sixth`
- `code_third`
- `confirmation_check`
- `confirmation_text`
- `content`
- `number_table`
- `restore_passphrase_input`

## dimen (1)

- `gutter`

