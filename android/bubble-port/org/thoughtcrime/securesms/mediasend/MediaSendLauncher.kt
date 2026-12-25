/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.mediasend

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Parcelable
import org.signal.core.models.media.Media
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.getParcelableExtraCompat
import com.devicehealth.app.FeatureFlags
import com.devicehealth.app.OurMediaSendActivity
import org.thoughtcrime.securesms.contacts.paged.ContactSearchKey

/**
 * Single entry point for launching the media send flow.
 *
 * OURS: their media-send screens are not in this tree, so every entry point below builds an intent
 * for `com.devicehealth.app.OurMediaSendActivity`, which opens this app's own camera or picker and
 * answers in their [MediaSendActivityResult] shape. `parseResult` is unchanged.
 */
object MediaSendLauncher {

  @JvmStatic
  fun camera(context: Context): Intent {
    return camera(context, isStory = false)
  }

  @JvmStatic
  fun camera(context: Context, isStory: Boolean): Intent {
    if (isStory && !FeatureFlags.isEnabled(context, FeatureFlags.STORIES)) {
      return Intent()
    }
    return ourIntent(context, OurMediaSendActivity.MODE_CAMERA, null, isReply = false)
  }

  @JvmStatic
  fun camera(
    context: Context,
    recipientId: RecipientId,
    isReply: Boolean
  ): Intent {
    return ourIntent(context, OurMediaSendActivity.MODE_CAMERA, recipientId, isReply)
  }

  fun cameraForQuickRestore(context: Context): Intent {
    return ourIntent(context, OurMediaSendActivity.MODE_CAMERA, null, isReply = false)
  }

  fun addToGroupStory(context: Context, recipientId: RecipientId): Intent {
    /* no stories in this app: an empty intent, as it was, so the caller gets nothing to open.
       The flag is read first, so the day a story screen lands here it is already switchable off. */
    if (!FeatureFlags.isEnabled(context, FeatureFlags.STORIES)) {
      return Intent()
    }
    return Intent()
  }

  @JvmStatic
  fun gallery(
    context: Context,
    media: List<Media>,
    recipientId: RecipientId,
    message: CharSequence?,
    isReply: Boolean
  ): Intent {
    return ourIntent(context, OurMediaSendActivity.MODE_GALLERY, recipientId, isReply, media)
  }

  @JvmStatic
  fun editor(
    context: Context,
    media: List<Media>,
    recipientId: RecipientId,
    message: CharSequence?
  ): Intent {
    return ourIntent(context, OurMediaSendActivity.MODE_GALLERY, recipientId, isReply = false, media = media)
  }

  @JvmStatic
  fun editor(context: Context, media: List<Media>): Intent {
    return ourIntent(context, OurMediaSendActivity.MODE_GALLERY, null, isReply = false)
  }

  @JvmStatic
  fun share(
    context: Context,
    media: List<Media>,
    recipientSearchKeys: List<ContactSearchKey.RecipientSearchKey>,
    message: CharSequence?,
    asTextStory: Boolean
  ): Intent {
    /* one conversation, one recipient: a multi-recipient send has nowhere to go here */
    return Intent()
  }

  /**
   * Reads the payload the caller is expected to send itself, for either implementation.
   *
   * Returns null when the flow performed the send on its own, as it does whenever the destinations were chosen
   * inside the flow.
   */
  @JvmStatic
  fun parseResult(resultCode: Int, data: Intent?): MediaSendActivityResult? {
    if (resultCode != Activity.RESULT_OK || data == null) {
      return null
    }

    return data.getParcelableExtraCompat(MediaSendActivityResult.EXTRA_RESULT, Parcelable::class.java) as? MediaSendActivityResult
  }

  /**
   * The app's own camera or picker, through the one activity that speaks both languages: it opens
   * them and answers in the shape the conversation reads ([MediaSendActivityResult]).
   *
   * Their media-send screens are not in this tree, so the intent used to be empty - an attach button
   * that did nothing. It now points at [OurMediaSendActivity].
   */
  private fun ourIntent(
    context: Context,
    mode: String,
    recipientId: RecipientId?,
    isReply: Boolean,
    media: List<Media> = emptyList()
  ): Intent {
    val intent = OurMediaSendActivity.intent(context, mode, recipientId?.toLong() ?: 0L, isReply)
    /* The item the caller already has - a thumbnail from the attach strip, or a share - goes with it.
       Their flow opens the editor on the tapped item; without this the screen opened the gallery with
       nothing selected, which is what a tapped thumbnail did here. */
    if (media.isNotEmpty()) {
      intent.putStringArrayListExtra(
        OurMediaSendActivity.EXTRA_MEDIA,
        ArrayList(media.map { it.uri.toString() })
      )
    }
    return intent
  }

}
