# Resources their `mms` package reads

The ported package makes 22 resource references that resolve through this app's `R`: 1 color, 2 drawable, 7 id, 12 string.

These keys are listed under the names this port uses. They were renamed because their brand was in the name, and the res stage must declare them under these names:

- `AttachmentManager_requires_contacts_permission_in_order_to_attach_contact_information`
- `AttachmentManager_requires_location_information_in_order_to_attach_a_location`
- `AttachmentManager_requires_the_external_storage_permission_in_order_to_attach_photos_videos_or_audio`
- `background_secondary`

Everything else is carried under their own key.

## color (1)

- `background_secondary`

## drawable (2)

- `ic_video`
- `symbol_speaker_fill_24`

## id (7)

- `action_directly_to_createPayment`
- `attachment_audio`
- `attachment_document`
- `attachment_editor_stub`
- `attachment_location`
- `attachment_thumbnail`
- `removable_media_view`

## string (12)

- `AttachmentManager__cancel`
- `AttachmentManager__not_activated_payments`
- `AttachmentManager__request_to_activate_payments`
- `AttachmentManager__send_request`
- `AttachmentManager_cant_open_media_selection`
- `AttachmentManager_requires_contacts_permission_in_order_to_attach_contact_information`
- `AttachmentManager_requires_location_information_in_order_to_attach_a_location`
- `AttachmentManager_requires_the_external_storage_permission_in_order_to_attach_photos_videos_or_audio`
- `Slide_audio`
- `Slide_image`
- `Slide_sticker`
- `Slide_video`
