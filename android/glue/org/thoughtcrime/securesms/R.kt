/* OURS, not theirs. Their modules each have their own R; this app is one module, so the
   names their ported code asks of org.thoughtcrime.securesms are forwarded to our own R.
   Generated from the call sites - including the ones that import it under an alias such as
   CoreUiR - and filtered to names our res dirs define. */
package org.thoughtcrime.securesms

object R {
    object drawable {
        val ic_color_preview = com.devicehealth.app.R.drawable.ic_color_preview
        val ic_width_slider_bg = com.devicehealth.app.R.drawable.ic_width_slider_bg
    }
    object id {
        val checkbox = com.devicehealth.app.R.id.checkbox
        val fragment_container = com.devicehealth.app.R.id.fragment_container
        val image_editor_bottom_guide = com.devicehealth.app.R.id.image_editor_bottom_guide
        val image_editor_hud_aspect_lock_button = com.devicehealth.app.R.id.image_editor_hud_aspect_lock_button
        val image_editor_hud_blur_button = com.devicehealth.app.R.id.image_editor_hud_blur_button
        val image_editor_hud_blur_help_text = com.devicehealth.app.R.id.image_editor_hud_blur_help_text
        val image_editor_hud_blur_toast = com.devicehealth.app.R.id.image_editor_hud_blur_toast
        val image_editor_hud_blur_toggle = com.devicehealth.app.R.id.image_editor_hud_blur_toggle
        val image_editor_hud_blur_toggle_container = com.devicehealth.app.R.id.image_editor_hud_blur_toggle_container
        val image_editor_hud_brush_preview = com.devicehealth.app.R.id.image_editor_hud_brush_preview
        val image_editor_hud_cancel_button = com.devicehealth.app.R.id.image_editor_hud_cancel_button
        val image_editor_hud_clear_all = com.devicehealth.app.R.id.image_editor_hud_clear_all
        val image_editor_hud_color_indicator = com.devicehealth.app.R.id.image_editor_hud_color_indicator
        val image_editor_hud_crop_rotation_dial = com.devicehealth.app.R.id.image_editor_hud_crop_rotation_dial
        val image_editor_hud_done_button = com.devicehealth.app.R.id.image_editor_hud_done_button
        val image_editor_hud_draw_brush = com.devicehealth.app.R.id.image_editor_hud_draw_brush
        val image_editor_hud_draw_button = com.devicehealth.app.R.id.image_editor_hud_draw_button
        val image_editor_hud_draw_color_bar = com.devicehealth.app.R.id.image_editor_hud_draw_color_bar
        val image_editor_hud_draw_width_bar = com.devicehealth.app.R.id.image_editor_hud_draw_width_bar
        val image_editor_hud_flip_button = com.devicehealth.app.R.id.image_editor_hud_flip_button
        val image_editor_hud_rotate_button = com.devicehealth.app.R.id.image_editor_hud_rotate_button
        val image_editor_hud_sticker_button = com.devicehealth.app.R.id.image_editor_hud_sticker_button
        val image_editor_hud_text_button = com.devicehealth.app.R.id.image_editor_hud_text_button
        val image_editor_hud_text_style_button = com.devicehealth.app.R.id.image_editor_hud_text_style_button
        val image_editor_hud_undo = com.devicehealth.app.R.id.image_editor_hud_undo
    }
    object layout {
        val avatar_photo_editor_fragment = com.devicehealth.app.R.layout.avatar_photo_editor_fragment
        val dialog_save_attachment = com.devicehealth.app.R.layout.dialog_save_attachment
        val v2_media_image_editor_hud = com.devicehealth.app.R.layout.v2_media_image_editor_hud
    }
    object plurals {
        val AttachmentSaver__this_media_will_be_saved = com.devicehealth.app.R.plurals.AttachmentSaver__this_media_will_be_saved
        val ConversationFragment_saving_n_attachments_to_sd_card = com.devicehealth.app.R.plurals.ConversationFragment_saving_n_attachments_to_sd_card
        val SaveAttachment_error_while_saving_attachments_to_sd_card = com.devicehealth.app.R.plurals.SaveAttachment_error_while_saving_attachments_to_sd_card
        val SaveAttachment_saved_success = com.devicehealth.app.R.plurals.SaveAttachment_saved_success
        val SaveAttachment_saved_success_n_failures = com.devicehealth.app.R.plurals.SaveAttachment_saved_success_n_failures
    }
    object string {
        val AttachmentSaver__media_no_longer_available = com.devicehealth.app.R.string.AttachmentSaver__media_no_longer_available
        val AttachmentSaver__save_to_phone = com.devicehealth.app.R.string.AttachmentSaver__save_to_phone
        val AttachmentSaver__signal_needs_the_storage_permission_in_order_to_write_to_external_storage_but_it_has_been_permanently_denied = com.devicehealth.app.R.string.AttachmentSaver__signal_needs_the_storage_permission_in_order_to_write_to_external_storage_but_it_has_been_permanently_denied
        val AttachmentSaver__unable_to_write_to_external_storage_without_permission = com.devicehealth.app.R.string.AttachmentSaver__unable_to_write_to_external_storage_without_permission
        val ImageEditorHud_new_blur_faces_or_draw_anywhere_to_blur = com.devicehealth.app.R.string.ImageEditorHud_new_blur_faces_or_draw_anywhere_to_blur
        val SaveAttachment_unable_to_write_to_sd_card_exclamation = com.devicehealth.app.R.string.SaveAttachment_unable_to_write_to_sd_card_exclamation
        val save = com.devicehealth.app.R.string.save
    }
}
