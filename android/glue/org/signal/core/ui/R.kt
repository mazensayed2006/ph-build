/* OURS, not theirs. Their modules each have their own R; this app is one module, so the
   names their ported code asks of org.signal.core.ui are forwarded to our own R.
   Generated from the call sites - including the ones that import it under an alias such as
   CoreUiR - and filtered to names our res dirs define. */
package org.signal.core.ui

object R {
    object color {
        val blue_500 = com.devicehealth.app.R.color.blue_500
        val core_grey_25 = com.devicehealth.app.R.color.core_grey_25
        val core_grey_45 = com.devicehealth.app.R.color.core_grey_45
        val core_grey_95 = com.devicehealth.app.R.color.core_grey_95
        val core_ultramarine = com.devicehealth.app.R.color.core_ultramarine
        val core_ultramarine_33 = com.devicehealth.app.R.color.core_ultramarine_33
        val core_white = com.devicehealth.app.R.color.core_white
        val cyan_500 = com.devicehealth.app.R.color.cyan_500
        val green_500 = com.devicehealth.app.R.color.green_500
        val pink_500 = com.devicehealth.app.R.color.pink_500
        val red_500 = com.devicehealth.app.R.color.red_500
        val signal_accent_primary = com.devicehealth.app.R.color.signal_accent_primary
        val signal_colorBackground = com.devicehealth.app.R.color.signal_colorBackground
        val signal_colorError = com.devicehealth.app.R.color.signal_colorError
        val signal_colorNeutral = com.devicehealth.app.R.color.signal_colorNeutral
        val signal_colorNeutralInverse = com.devicehealth.app.R.color.signal_colorNeutralInverse
        val signal_colorNeutralVariant = com.devicehealth.app.R.color.signal_colorNeutralVariant
        val signal_colorNeutralVariantInverse = com.devicehealth.app.R.color.signal_colorNeutralVariantInverse
        val signal_colorOnCustom = com.devicehealth.app.R.color.signal_colorOnCustom
        val signal_colorOnSurface = com.devicehealth.app.R.color.signal_colorOnSurface
        val signal_colorOnSurfaceVariant = com.devicehealth.app.R.color.signal_colorOnSurfaceVariant
        val signal_colorOnSurfaceVariant1 = com.devicehealth.app.R.color.signal_colorOnSurfaceVariant1
        val signal_colorOutline = com.devicehealth.app.R.color.signal_colorOutline
        val signal_colorOutline_38 = com.devicehealth.app.R.color.signal_colorOutline_38
        val signal_colorPrimary = com.devicehealth.app.R.color.signal_colorPrimary
        val signal_colorSurface2 = com.devicehealth.app.R.color.signal_colorSurface2
        val signal_colorSurface5 = com.devicehealth.app.R.color.signal_colorSurface5
        val signal_colorSurfaceVariant = com.devicehealth.app.R.color.signal_colorSurfaceVariant
        val signal_light_colorNeutralInverse = com.devicehealth.app.R.color.signal_light_colorNeutralInverse
        val signal_light_colorOnPrimary = com.devicehealth.app.R.color.signal_light_colorOnPrimary
        val signal_light_colorOnSurface = com.devicehealth.app.R.color.signal_light_colorOnSurface
        val signal_light_colorPrimary = com.devicehealth.app.R.color.signal_light_colorPrimary
        val yellow_500 = com.devicehealth.app.R.color.yellow_500
    }
    object dimen {
        val gutter = com.devicehealth.app.R.dimen.gutter
    }
    object drawable {
        val ic_document_large = com.devicehealth.app.R.drawable.ic_document_large
        val ic_signal_backup = com.devicehealth.app.R.drawable.ic_signal_backup
        val ic_unidentified_delivery = com.devicehealth.app.R.drawable.ic_unidentified_delivery
        val image_signal_backups = com.devicehealth.app.R.drawable.image_signal_backups
        val image_signal_logo_wordmark = com.devicehealth.app.R.drawable.image_signal_logo_wordmark
        val qrcode_logo = com.devicehealth.app.R.drawable.qrcode_logo
        val symbol_arrow_start_24 = com.devicehealth.app.R.drawable.symbol_arrow_start_24
        val symbol_at_24 = com.devicehealth.app.R.drawable.symbol_at_24
        val symbol_backup_24 = com.devicehealth.app.R.drawable.symbol_backup_24
        val symbol_badge_multi_24 = com.devicehealth.app.R.drawable.symbol_badge_multi_24
        val symbol_block_24 = com.devicehealth.app.R.drawable.symbol_block_24
        val symbol_brush_highlighter_24 = com.devicehealth.app.R.drawable.symbol_brush_highlighter_24
        val symbol_brush_pen_24 = com.devicehealth.app.R.drawable.symbol_brush_pen_24
        val symbol_check_24 = com.devicehealth.app.R.drawable.symbol_check_24
        val symbol_check_circle_24 = com.devicehealth.app.R.drawable.symbol_check_circle_24
        val symbol_chevron_right_24 = com.devicehealth.app.R.drawable.symbol_chevron_right_24
        val symbol_color_24 = com.devicehealth.app.R.drawable.symbol_color_24
        val symbol_copy_android_24 = com.devicehealth.app.R.drawable.symbol_copy_android_24
        val symbol_crop_lock_24 = com.devicehealth.app.R.drawable.symbol_crop_lock_24
        val symbol_crop_unlock_24 = com.devicehealth.app.R.drawable.symbol_crop_unlock_24
        val symbol_device_phone_24 = com.devicehealth.app.R.drawable.symbol_device_phone_24
        val symbol_edit_24 = com.devicehealth.app.R.drawable.symbol_edit_24
        val symbol_error_circle_24 = com.devicehealth.app.R.drawable.symbol_error_circle_24
        val symbol_forward_24 = com.devicehealth.app.R.drawable.symbol_forward_24
        val symbol_help_24 = com.devicehealth.app.R.drawable.symbol_help_24
        val symbol_info_24 = com.devicehealth.app.R.drawable.symbol_info_24
        val symbol_info_fill_24 = com.devicehealth.app.R.drawable.symbol_info_fill_24
        val symbol_invite_24 = com.devicehealth.app.R.drawable.symbol_invite_24
        val symbol_lock_24 = com.devicehealth.app.R.drawable.symbol_lock_24
        val symbol_more_vertical_24 = com.devicehealth.app.R.drawable.symbol_more_vertical_24
        val symbol_open_20 = com.devicehealth.app.R.drawable.symbol_open_20
        val symbol_pause_24 = com.devicehealth.app.R.drawable.symbol_pause_24
        val symbol_person_24 = com.devicehealth.app.R.drawable.symbol_person_24
        val symbol_person_circle_24 = com.devicehealth.app.R.drawable.symbol_person_circle_24
        val symbol_person_key_24 = com.devicehealth.app.R.drawable.symbol_person_key_24
        val symbol_person_reply_24 = com.devicehealth.app.R.drawable.symbol_person_reply_24
        val symbol_phone_24 = com.devicehealth.app.R.drawable.symbol_phone_24
        val symbol_play_fill_24 = com.devicehealth.app.R.drawable.symbol_play_fill_24
        val symbol_plus_24 = com.devicehealth.app.R.drawable.symbol_plus_24
        val symbol_reply_24 = com.devicehealth.app.R.drawable.symbol_reply_24
        val symbol_save_android_24 = com.devicehealth.app.R.drawable.symbol_save_android_24
        val symbol_search_24 = com.devicehealth.app.R.drawable.symbol_search_24
        val symbol_send_24 = com.devicehealth.app.R.drawable.symbol_send_24
        val symbol_settings_android_24 = com.devicehealth.app.R.drawable.symbol_settings_android_24
        val symbol_share_android_24 = com.devicehealth.app.R.drawable.symbol_share_android_24
        val symbol_speaker_24 = com.devicehealth.app.R.drawable.symbol_speaker_24
        val symbol_stories_24 = com.devicehealth.app.R.drawable.symbol_stories_24
        val symbol_trash_24 = com.devicehealth.app.R.drawable.symbol_trash_24
        val symbol_x_24 = com.devicehealth.app.R.drawable.symbol_x_24
        val symbol_x_circle_24 = com.devicehealth.app.R.drawable.symbol_x_circle_24
    }
    object plurals {
        val BackupAlertBottomSheet__your_backup_plan_has_expired = com.devicehealth.app.R.plurals.BackupAlertBottomSheet__your_backup_plan_has_expired
    }
    object string {
        val BackupAlertBottomSheet__not_now = com.devicehealth.app.R.string.BackupAlertBottomSheet__not_now
        val BackupAlertBottomSheet__subscribe_for_s_month = com.devicehealth.app.R.string.BackupAlertBottomSheet__subscribe_for_s_month
        val BackupAlertBottomSheet__you_can_begin_paying_for_backups_again = com.devicehealth.app.R.string.BackupAlertBottomSheet__you_can_begin_paying_for_backups_again
        val BackupAlertBottomSheet__your_backups_subscription_expired = com.devicehealth.app.R.string.BackupAlertBottomSheet__your_backups_subscription_expired
        val CloseButton__content_description = com.devicehealth.app.R.string.CloseButton__content_description
        val DefaultTopAppBar__navigate_up_content_description = com.devicehealth.app.R.string.DefaultTopAppBar__navigate_up_content_description
        val LearnMoreTextView_learn_more = com.devicehealth.app.R.string.LearnMoreTextView_learn_more
        val StickerFavorites__add_to_favorites = com.devicehealth.app.R.string.StickerFavorites__add_to_favorites
        val StickerFavorites__remove = com.devicehealth.app.R.string.StickerFavorites__remove
        val StickerFavorites__remove_from_favorites = com.devicehealth.app.R.string.StickerFavorites__remove_from_favorites
        val StickerFavorites__remove_from_favorites_question = com.devicehealth.app.R.string.StickerFavorites__remove_from_favorites_question
        val StickerFavorites__you_cant_send_it_or_add_it_to_favorites_again = com.devicehealth.app.R.string.StickerFavorites__you_cant_send_it_or_add_it_to_favorites_again
        val preferences__none = com.devicehealth.app.R.string.preferences__none
        val preferences_off = com.devicehealth.app.R.string.preferences_off
        val preferences_on = com.devicehealth.app.R.string.preferences_on
    }
    object style {
        val Signal_Text_Body = com.devicehealth.app.R.style.Signal_Text_Body
        val Signal_Text_BodyLarge = com.devicehealth.app.R.style.Signal_Text_BodyLarge
        val Signal_Text_Headline = com.devicehealth.app.R.style.Signal_Text_Headline
        val Signal_Text_HeadlineMedium = com.devicehealth.app.R.style.Signal_Text_HeadlineMedium
        val Signal_Text_LabelLarge = com.devicehealth.app.R.style.Signal_Text_LabelLarge
        val Signal_Text_TitleLarge = com.devicehealth.app.R.style.Signal_Text_TitleLarge
        val Signal_Text_TitleMedium = com.devicehealth.app.R.style.Signal_Text_TitleMedium
    }
}
