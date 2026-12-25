# Resources their `jobs` package reads

The ported package makes 35 resource references that resolve through this app's `R`: 1 color, 3 drawable, 5 plurals, 26 string.

These keys are listed under the names this port uses. They were renamed because their brand was in the name, and the res stage must declare them under these names:

- `ContactsDatabase_call_s`
- `ContactsDatabase_video_call_s`
- `DeprecatedNotificationJob_this_version_has_expired`
- `DeprecatedNotificationJob_update_app`
- `LocalBackupJob_creating_backup`
- `LocalBackupJob_verifying_backup`
- `ic_app_logo_large`
- `ic_refresh`

Everything else is carried under their own key.

## color (1)

- `notification_background_ultramarine`

## drawable (3)

- `ic_app_logo_large`
- `ic_notification`
- `ic_refresh`

## plurals (5)

- `UnreadReminderJob__mentions_many`
- `UnreadReminderJob__mentions_two`
- `UnreadReminderJob__messages`
- `UnreadReminderJob__replies_many`
- `UnreadReminderJob__replies_two`

## string (26)

- `AttachmentUploadJob_compressing_video_start`
- `AttachmentUploadJob_uploading_media`
- `BackgroundMessageRetriever_checking_for_messages`
- `BackupStatus__restoring_media`
- `ContactsDatabase_call_s`
- `ContactsDatabase_message_s`
- `ContactsDatabase_video_call_s`
- `DeprecatedNotificationJob_this_version_has_expired`
- `DeprecatedNotificationJob_update_app`
- `LocalArchiveJob__exporting_media`
- `LocalBackupJob_creating_backup`
- `LocalBackupJob_verifying_backup`
- `NewLinkedDeviceNotification__a_new_device_was_linked`
- `NewLinkedDeviceNotification__you_linked_new_device`
- `SingleRecipientNotificationBuilder_you`
- `UnreadReminderJob__authors_many`
- `UnreadReminderJob__authors_one`
- `UnreadReminderJob__authors_two`
- `UnreadReminderJob__calls_or_unread`
- `UnreadReminderJob__calls_or_unread_author`
- `UnreadReminderJob__mentions_one`
- `UnreadReminderJob__replies_one`
- `UnreadReminderJob__unread_both_summary`
- `UnreadReminderJob__unread_one_summary`
- `UploadAttachmentToArchiveJob_uploading_media`
- `app_name`
