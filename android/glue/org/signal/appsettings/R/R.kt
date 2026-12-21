/* OURS, not theirs. Their modules each have their own R; this app is one module, so the
   names their ported code asks of org.signal.appsettings.R are forwarded to our own R.
   Generated from the call sites and filtered to names our own res defines in its base configuration. */
package org.signal.appsettings

object R {
    object anim {
        val conversation_scroll_date_header_slide_to_top = com.devicehealth.app.R.anim.conversation_scroll_date_header_slide_to_top
        val fade_scale_in = com.devicehealth.app.R.anim.fade_scale_in
        val slide_from_top = com.devicehealth.app.R.anim.slide_from_top
        val slide_to_end = com.devicehealth.app.R.anim.slide_to_end
    }
    object color {
        val conversation_navigation_wallpaper = com.devicehealth.app.R.color.conversation_navigation_wallpaper
        val release_notes_background = com.devicehealth.app.R.color.release_notes_background
        val release_notes_background_pattern = com.devicehealth.app.R.color.release_notes_background_pattern
        val signal_background_primary = com.devicehealth.app.R.color.signal_background_primary
        val sticky_header_foreground_wallpaper = com.devicehealth.app.R.color.sticky_header_foreground_wallpaper
        val wallpaper_compose_background = com.devicehealth.app.R.color.wallpaper_compose_background
    }
    object dimen {
        val conversation_bottom_padding = com.devicehealth.app.R.dimen.conversation_bottom_padding
        val default_custom_keyboard_size = com.devicehealth.app.R.dimen.default_custom_keyboard_size
        val signal_m3_toolbar_height = com.devicehealth.app.R.dimen.signal_m3_toolbar_height
    }
    object drawable {
        val ic_mic_24 = com.devicehealth.app.R.drawable.ic_mic_24
        val ic_notification = com.devicehealth.app.R.drawable.ic_notification
        val release_chat_background = com.devicehealth.app.R.drawable.release_chat_background
        val sticky_date_header_background = com.devicehealth.app.R.drawable.sticky_date_header_background
        val sticky_date_header_background_wallpaper = com.devicehealth.app.R.drawable.sticky_date_header_background_wallpaper
        val symbol_error_triangle_fill_24 = com.devicehealth.app.R.drawable.symbol_error_triangle_fill_24
        val symbol_folder_24 = com.devicehealth.app.R.drawable.symbol_folder_24
        val symbol_heart_24 = com.devicehealth.app.R.drawable.symbol_heart_24
        val symbol_star_outline_24 = com.devicehealth.app.R.drawable.symbol_star_outline_24
    }
    object id {
        val menu_search = com.devicehealth.app.R.id.menu_search
    }
    object layout {
        val conversation_item_received_audio = com.devicehealth.app.R.layout.conversation_item_received_audio
        val conversation_item_received_multimedia = com.devicehealth.app.R.layout.conversation_item_received_multimedia
        val conversation_item_received_thumbnail = com.devicehealth.app.R.layout.conversation_item_received_thumbnail
        val conversation_item_sent_audio = com.devicehealth.app.R.layout.conversation_item_sent_audio
        val conversation_item_sent_multimedia = com.devicehealth.app.R.layout.conversation_item_sent_multimedia
        val conversation_item_sent_thumbnail = com.devicehealth.app.R.layout.conversation_item_sent_thumbnail
        val conversation_item_update = com.devicehealth.app.R.layout.conversation_item_update
    }
    object string {
        val AttachmentManager_cant_open_media_selection = com.devicehealth.app.R.string.AttachmentManager_cant_open_media_selection
        val ChatStickerConfirmation__reply_to_s = com.devicehealth.app.R.string.ChatStickerConfirmation__reply_to_s
        val ChatStickerConfirmation__reply_to_yourself = com.devicehealth.app.R.string.ChatStickerConfirmation__reply_to_yourself
        val ConversationActivity_added_to_home_screen = com.devicehealth.app.R.string.ConversationActivity_added_to_home_screen
        val ConversationActivity_allow_access_microphone = com.devicehealth.app.R.string.ConversationActivity_allow_access_microphone
        val ConversationActivity_error_sending_media = com.devicehealth.app.R.string.ConversationActivity_error_sending_media
        val ConversationActivity_full = com.devicehealth.app.R.string.ConversationActivity_full
        val ConversationActivity_invalid_recipient = com.devicehealth.app.R.string.ConversationActivity_invalid_recipient
        val ConversationActivity_join = com.devicehealth.app.R.string.ConversationActivity_join
        val ConversationActivity_message_is_empty_exclamation = com.devicehealth.app.R.string.ConversationActivity_message_is_empty_exclamation
        val ConversationActivity_signal_needs_microphone_access_voice_message = com.devicehealth.app.R.string.ConversationActivity_signal_needs_microphone_access_voice_message
        val ConversationActivity_signal_requires_the_microphone_permission_in_order_to_send_audio_messages = com.devicehealth.app.R.string.ConversationActivity_signal_requires_the_microphone_permission_in_order_to_send_audio_messages
        val ConversationActivity_signal_to_send_audio_messages = com.devicehealth.app.R.string.ConversationActivity_signal_to_send_audio_messages
        val ConversationActivity_there_is_no_app_available_to_handle_this_link_on_your_device = com.devicehealth.app.R.string.ConversationActivity_there_is_no_app_available_to_handle_this_link_on_your_device
        val ConversationActivity_to_send_voice_messages_allow_signal_access_to_your_microphone = com.devicehealth.app.R.string.ConversationActivity_to_send_voice_messages_allow_signal_access_to_your_microphone
        val ConversationFragment__block_request = com.devicehealth.app.R.string.ConversationFragment__block_request
        val ConversationFragment__block_request_button = com.devicehealth.app.R.string.ConversationFragment__block_request_button
        val ConversationFragment__blocked = com.devicehealth.app.R.string.ConversationFragment__blocked
        val ConversationFragment__cancel = com.devicehealth.app.R.string.ConversationFragment__cancel
        val ConversationFragment__content_description_back_button = com.devicehealth.app.R.string.ConversationFragment__content_description_back_button
        val ConversationFragment__content_description_launch_signal_button = com.devicehealth.app.R.string.ConversationFragment__content_description_launch_signal_button
        val ConversationFragment__deleted_for_me = com.devicehealth.app.R.string.ConversationFragment__deleted_for_me
        val ConversationFragment__keep_pinned = com.devicehealth.app.R.string.ConversationFragment__keep_pinned
        val ConversationFragment__no_longer_verified = com.devicehealth.app.R.string.ConversationFragment__no_longer_verified
        val ConversationFragment__press_and_hold_a_sticker_to_add_to_favorites = com.devicehealth.app.R.string.ConversationFragment__press_and_hold_a_sticker_to_add_to_favorites
        val ConversationFragment__replace = com.devicehealth.app.R.string.ConversationFragment__replace
        val ConversationFragment__replace_body = com.devicehealth.app.R.string.ConversationFragment__replace_body
        val ConversationFragment__replace_title = com.devicehealth.app.R.string.ConversationFragment__replace_title
        val ConversationFragment__s_will_not_be_able_to_join_or_request_to_join_this_group_via_the_group_link = com.devicehealth.app.R.string.ConversationFragment__s_will_not_be_able_to_join_or_request_to_join_this_group_via_the_group_link
        val ConversationFragment_attachment_backfill_failed_title = com.devicehealth.app.R.string.ConversationFragment_attachment_backfill_failed_title
        val ConversationFragment_attachment_backfill_not_found = com.devicehealth.app.R.string.ConversationFragment_attachment_backfill_not_found
        val ConversationFragment_attachment_backfill_timeout = com.devicehealth.app.R.string.ConversationFragment_attachment_backfill_timeout
        val ConversationFragment_block = com.devicehealth.app.R.string.ConversationFragment_block
        val ConversationFragment_cannot_record_voice_message_during_call = com.devicehealth.app.R.string.ConversationFragment_cannot_record_voice_message_during_call
        val ConversationFragment_delete_for_everyone = com.devicehealth.app.R.string.ConversationFragment_delete_for_everyone
        val ConversationFragment_delete_for_everyone_title = com.devicehealth.app.R.string.ConversationFragment_delete_for_everyone_title
        val ConversationFragment_failed_to_open_message = com.devicehealth.app.R.string.ConversationFragment_failed_to_open_message
        val ConversationFragment_photo_failed = com.devicehealth.app.R.string.ConversationFragment_photo_failed
        val ConversationFragment_quoted_message_and_group_not_found = com.devicehealth.app.R.string.ConversationFragment_quoted_message_and_group_not_found
        val ConversationFragment_quoted_message_no_longer_available = com.devicehealth.app.R.string.ConversationFragment_quoted_message_no_longer_available
        val ConversationFragment_quoted_message_not_found = com.devicehealth.app.R.string.ConversationFragment_quoted_message_not_found
        val ConversationFragment_reply_directly_not_supported = com.devicehealth.app.R.string.ConversationFragment_reply_directly_not_supported
        val ConversationFragment_report_spam = com.devicehealth.app.R.string.ConversationFragment_report_spam
        val ConversationFragment_reported_as_spam = com.devicehealth.app.R.string.ConversationFragment_reported_as_spam
        val ConversationFragment_reported_as_spam_and_blocked = com.devicehealth.app.R.string.ConversationFragment_reported_as_spam_and_blocked
        val ConversationFragment_reported_spam = com.devicehealth.app.R.string.ConversationFragment_reported_spam
        val ConversationFragment_reported_spam_message = com.devicehealth.app.R.string.ConversationFragment_reported_spam_message
        val ConversationFragment_this_message_will_be_deleted_for_everyone_in_the_conversation = com.devicehealth.app.R.string.ConversationFragment_this_message_will_be_deleted_for_everyone_in_the_conversation
        val ConversationFragment_view_once_media_is_deleted_after_sending = com.devicehealth.app.R.string.ConversationFragment_view_once_media_is_deleted_after_sending
        val ConversationFragment_you_accepted_a_message_request_from_s = com.devicehealth.app.R.string.ConversationFragment_you_accepted_a_message_request_from_s
        val ConversationFragment_you_already_viewed_this_message = com.devicehealth.app.R.string.ConversationFragment_you_already_viewed_this_message
        val ConversationFragment_you_can_swipe_to_the_left_reply = com.devicehealth.app.R.string.ConversationFragment_you_can_swipe_to_the_left_reply
        val ConversationFragment_you_can_swipe_to_the_right_reply = com.devicehealth.app.R.string.ConversationFragment_you_can_swipe_to_the_right_reply
        val ConversationTitleView_you = com.devicehealth.app.R.string.ConversationTitleView_you
        val GiphyActivity_error_while_retrieving_full_resolution_gif = com.devicehealth.app.R.string.GiphyActivity_error_while_retrieving_full_resolution_gif
        val GroupManagement_invite_single_user = com.devicehealth.app.R.string.GroupManagement_invite_single_user
        val HelpSettingsFragment__debug_log = com.devicehealth.app.R.string.HelpSettingsFragment__debug_log
        val MultiselectForwardFragment__only_admins_can_send_messages_to_this_group = com.devicehealth.app.R.string.MultiselectForwardFragment__only_admins_can_send_messages_to_this_group
        val PaymentTombstoneLearnMoreDialog_message = com.devicehealth.app.R.string.PaymentTombstoneLearnMoreDialog_message
        val PaymentTombstoneLearnMoreDialog_title = com.devicehealth.app.R.string.PaymentTombstoneLearnMoreDialog_title
        val PinnedMessage__check_connection = com.devicehealth.app.R.string.PinnedMessage__check_connection
        val PinnedMessage__couldnt_pin = com.devicehealth.app.R.string.PinnedMessage__couldnt_pin
        val PinnedMessage__couldnt_unpin = com.devicehealth.app.R.string.PinnedMessage__couldnt_unpin
        val PinnedMessage__not_found = com.devicehealth.app.R.string.PinnedMessage__not_found
        val Poll__check_connection = com.devicehealth.app.R.string.Poll__check_connection
        val Poll__couldnt_end_poll = com.devicehealth.app.R.string.Poll__couldnt_end_poll
        val Poll__end_poll = com.devicehealth.app.R.string.Poll__end_poll
        val Poll__end_poll_body = com.devicehealth.app.R.string.Poll__end_poll_body
        val Poll__end_poll_title = com.devicehealth.app.R.string.Poll__end_poll_title
        val Poll__unable_poll = com.devicehealth.app.R.string.Poll__unable_poll
        val Poll__waiting_for_network = com.devicehealth.app.R.string.Poll__waiting_for_network
        val ScheduleMessageTimePickerBottomSheet__select_date_title = com.devicehealth.app.R.string.ScheduleMessageTimePickerBottomSheet__select_date_title
        val SharedContactDetailsScreen__join_me_on_signal = com.devicehealth.app.R.string.SharedContactDetailsScreen__join_me_on_signal
        val SharedContactView_add_s_to_s = com.devicehealth.app.R.string.SharedContactView_add_s_to_s
        val SharedContactView_add_to_group = com.devicehealth.app.R.string.SharedContactView_add_to_group
        val StickerFavorites__added_to_favorites = com.devicehealth.app.R.string.StickerFavorites__added_to_favorites
        val StickerFavorites__favorites_limit_reached = com.devicehealth.app.R.string.StickerFavorites__favorites_limit_reached
        val StickerFavorites__removed_from_favorites = com.devicehealth.app.R.string.StickerFavorites__removed_from_favorites
        val StickerFavorites__unknown_error = com.devicehealth.app.R.string.StickerFavorites__unknown_error
        val StickerManagement_share_sheet_title = com.devicehealth.app.R.string.StickerManagement_share_sheet_title
        val conversation_activity__group_action_not_allowed_group_ended = com.devicehealth.app.R.string.conversation_activity__group_action_not_allowed_group_ended
        val conversation_export__export_cancelled = com.devicehealth.app.R.string.conversation_export__export_cancelled
        val conversation_export__export_complete = com.devicehealth.app.R.string.conversation_export__export_complete
        val conversation_export__export_failed = com.devicehealth.app.R.string.conversation_export__export_failed
        val conversation_export__exporting = com.devicehealth.app.R.string.conversation_export__exporting
        val conversation_export__preparing = com.devicehealth.app.R.string.conversation_export__preparing
        val conversation_selection__menu_copy = com.devicehealth.app.R.string.conversation_selection__menu_copy
        val conversation_selection__menu_delete = com.devicehealth.app.R.string.conversation_selection__menu_delete
        val conversation_selection__menu_edit = com.devicehealth.app.R.string.conversation_selection__menu_edit
        val conversation_selection__menu_forward = com.devicehealth.app.R.string.conversation_selection__menu_forward
        val conversation_selection__menu_message_details = com.devicehealth.app.R.string.conversation_selection__menu_message_details
        val conversation_selection__menu_reply = com.devicehealth.app.R.string.conversation_selection__menu_reply
        val conversation_selection__menu_reply_directly = com.devicehealth.app.R.string.conversation_selection__menu_reply_directly
        val conversation_selection__menu_save = com.devicehealth.app.R.string.conversation_selection__menu_save
        val conversation_selection__menu_star = com.devicehealth.app.R.string.conversation_selection__menu_star
        val conversation_selection__menu_unstar = com.devicehealth.app.R.string.conversation_selection__menu_unstar
        val delete = com.devicehealth.app.R.string.delete
        val note_to_self = com.devicehealth.app.R.string.note_to_self
    }
}
