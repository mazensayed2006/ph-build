# Resources their `notifications` package reads

The ported package makes 76 resource references that resolve through this app's `R`: 1 color, 1 dimen, 5 drawable, 2 plurals, 66 string, 1 style.

These keys are listed under the names this port uses. They were renamed because their brand was in the name, and the res stage must declare them under these names:

- `AppTheme_LightTheme`
- `MessageNotifier_new_message`
- `MessageNotifier_verify_to_continue_messaging`
- `NotificationChannel_contact_joined`
- `SingleRecipientNotificationBuilder_app_name`
- `ic_app_logo_large`

Everything else is carried under their own key.

## color (1)

- `notification_background_ultramarine`

## dimen (1)

- `contact_photo_target_size`

## drawable (5)

- `ic_app_logo_large`
- `ic_notification`
- `illustration_toggle_switch`
- `symbol_error_triangle_fill_32`
- `symbol_reply_36`

## plurals (2)

- `MessageNotifier_d_chats`
- `MessageNotifier_d_messages`

## string (66)

- `GrantFullScreenIntentPermission_bottomsheet_step2`
- `GrantFullScreenIntentPermission_bottomsheet_subtitle`
- `GrantFullScreenIntentPermission_bottomsheet_title`
- `LoggedOutNotification_you_have_been_logged_out`
- `MessageNotifier_error_delivering_message`
- `MessageNotifier_failed_to_deliver_message`
- `MessageNotifier_group_story_title`
- `MessageNotifier_locked_message`
- `MessageNotifier_mark_all_as_read`
- `MessageNotifier_mark_read`
- `MessageNotifier_message_delivery_failed`
- `MessageNotifier_message_delivery_paused`
- `MessageNotifier_most_recent_from_s`
- `MessageNotifier_new_message`
- `MessageNotifier_reacted_s_to_s`
- `MessageNotifier_reacted_s_to_your_audio`
- `MessageNotifier_reacted_s_to_your_file`
- `MessageNotifier_reacted_s_to_your_gif`
- `MessageNotifier_reacted_s_to_your_image`
- `MessageNotifier_reacted_s_to_your_payment`
- `MessageNotifier_reacted_s_to_your_sticker`
- `MessageNotifier_reacted_s_to_your_video`
- `MessageNotifier_reacted_s_to_your_view_once_media`
- `MessageNotifier_reply`
- `MessageNotifier_s_in_s`
- `MessageNotifier_s_voted_in_poll`
- `MessageNotifier_story_delivery_failed`
- `MessageNotifier_this_message_was_deleted`
- `MessageNotifier_turn_off_these_notifications`
- `MessageNotifier_verify_to_continue_messaging`
- `MessageNotifier_view_once_photo`
- `MessageNotifier_view_once_video`
- `NotificationChannel_additional_message_notifications`
- `NotificationChannel_app_updates`
- `NotificationChannel_background_connection`
- `NotificationChannel_backups`
- `NotificationChannel_call_alerts`
- `NotificationChannel_call_status`
- `NotificationChannel_calls`
- `NotificationChannel_channel_messages`
- `NotificationChannel_contact_joined`
- `NotificationChannel_critical_app_alerts`
- `NotificationChannel_failures`
- `NotificationChannel_group_chats`
- `NotificationChannel_internal_issues`
- `NotificationChannel_locked_status`
- `NotificationChannel_missing_display_name`
- `NotificationChannel_new_linked_device`
- `NotificationChannel_other`
- `NotificationChannel_unread_reminders`
- `NotificationChannel_voice_notes`
- `NotificationChannels__no_activity_available_to_open_notification_channel_settings`
- `NotificationProfileSelection__on_until_s`
- `NotificationProfilesFragment__on`
- `SingleRecipientNotificationBuilder__s_dot_story`
- `SingleRecipientNotificationBuilder_app_name`
- `SingleRecipientNotificationBuilder_message_request`
- `SingleRecipientNotificationBuilder_new_message`
- `SingleRecipientNotificationBuilder_you`
- `TurnOnNotificationsBottomSheet__1_tap_settings_below`
- `TurnOnNotificationsBottomSheet__2_s_turn_on_notifications`
- `TurnOnNotificationsBottomSheet__settings`
- `TurnOnNotificationsBottomSheet__to_receive_notifications`
- `TurnOnNotificationsBottomSheet__turn_on_notifications`
- `app_name`
- `note_to_self`

## style (1)

- `AppTheme_LightTheme`
