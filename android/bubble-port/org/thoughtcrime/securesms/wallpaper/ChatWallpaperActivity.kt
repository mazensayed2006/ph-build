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
    // The recipient id travels as a navigation argument called "recipient_id", which both destinations
    // in chat_wallpaper declare. No safe-args class is generated for this graph's start destination in
    // this tree, so the bundle is built by hand.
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
