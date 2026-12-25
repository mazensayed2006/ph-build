/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import org.signal.core.util.getParcelableExtraCompat

/**
 * OURS: their contract, without the recipient.
 *
 * Their preview screen carries a `RecipientId` so it can say "Set wallpaper for <name>" and swipe
 * through every wallpaper. This app has one chat and the picker already showed the list, so the
 * screen here previews the one wallpaper that was chosen, with the dim slider, and hands it back.
 */
class ChatWallpaperPreviewContract : ActivityResultContract<ChatWallpaperPreviewContract.Args, ChatWallpaperPickResult>() {

  companion object {
    private const val EXTRA_SELECTION = "extra.chat.wallpaper"
    private const val EXTRA_DIM_IN_DARK_THEME = "extra.dim.in.dark.mode"

    @JvmStatic
    fun parseArgs(intent: Intent): Args {
      return Args(
        selection = requireNotNull(intent.getParcelableExtraCompat(EXTRA_SELECTION, ChatWallpaper::class.java)),
        dimInDarkTheme = intent.getBooleanExtra(EXTRA_DIM_IN_DARK_THEME, false)
      )
    }
  }

  data class Args(
    val selection: ChatWallpaper,
    val dimInDarkTheme: Boolean
  )

  override fun createIntent(context: Context, input: Args): Intent {
    return Intent(context, ChatWallpaperPreviewActivity::class.java)
      .putExtra(EXTRA_SELECTION, input.selection)
      .putExtra(EXTRA_DIM_IN_DARK_THEME, input.dimInDarkTheme)
  }

  override fun parseResult(resultCode: Int, intent: Intent?): ChatWallpaperPickResult {
    return ChatWallpaperPickResult.fromActivityResult(resultCode, intent)
  }
}
