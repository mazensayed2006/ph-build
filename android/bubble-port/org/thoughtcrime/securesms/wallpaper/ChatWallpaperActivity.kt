/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContract
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.getParcelableExtraCompat
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.components.NavGraphHostActivity

/**
 * Hosts the chat wallpaper and chat color screens, for a single chat or for the global default.
 */
class ChatWallpaperActivity : NavGraphHostActivity() {

  companion object {
    private const val EXTRA_RECIPIENT_ID = "extra.recipient.id"
  }

  override fun resolveNavGraphId(): Int = R.navigation.chat_wallpaper

  override fun resolveStartBundle(): Bundle {
    /* Safe-args is not generated in this tree, so the start bundle is built by hand. The graph
       declares exactly one argument on the start destination - recipient_id, nullable, of type
       org.signal.core.models.recipients.RecipientId - and that is the Parcelable the intent carries.
       When the fragment reads it with fromBundle, this is the shape it expects. */
    return Bundle().apply {
      putParcelable("recipient_id", intent.getParcelableExtraCompat(EXTRA_RECIPIENT_ID, RecipientId::class.java))
    }
  }

  /** Launches the wallpaper screens for the given chat, or for the global default when the input is null. */
  class Contract : ActivityResultContract<RecipientId?, Unit>() {
    override fun createIntent(context: Context, input: RecipientId?): Intent {
      return Intent(context, ChatWallpaperActivity::class.java).putExtra(EXTRA_RECIPIENT_ID, input)
    }

    override fun parseResult(resultCode: Int, intent: Intent?) = Unit
  }
}
