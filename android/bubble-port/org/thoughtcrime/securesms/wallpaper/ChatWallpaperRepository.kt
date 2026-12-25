/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

/*
 * OURS: theirs, cut down to the one conversation this app has.
 *
 * Their file carries a `RecipientId` through every call and branches on it: a wallpaper of one chat
 * lives on that chat's recipient row, the global one in `SignalStore`. This app has a single chat
 * and no recipient rows of its own, and the screen that opens this file passes nothing, which is
 * their own "the default for every chat" - so the global branch is the only one that can run, and it
 * is the one kept. Every call it makes is theirs: `SignalStore.wallpaper` for the value,
 * `WallpaperStorage` for the pictures, `ChatWallpaperFactory` for the dimming.
 */

import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import androidx.core.util.Consumer
import org.signal.core.util.concurrent.SignalExecutors
import org.signal.core.util.concurrent.SerialExecutor
import org.thoughtcrime.securesms.conversation.colors.ChatColors
import org.thoughtcrime.securesms.conversation.colors.ChatColorsPalette
import org.thoughtcrime.securesms.keyvalue.SignalStore
import java.util.concurrent.Executor

object ChatWallpaperRepository {

  private val EXECUTOR: Executor = SerialExecutor(SignalExecutors.BOUNDED)

  private val MAIN = Handler(Looper.getMainLooper())

  /**
   * OURS: every answer this file gives is delivered on the main thread.
   *
   * The work is done on their executor, but the callers are view models that write LiveData, and a
   * `setValue` from an executor thread throws IllegalStateException the moment it runs - which is
   * what every wallpaper save did. The thread a caller lands on is this file's business, not theirs,
   * so it is settled here once instead of at each call site.
   */
  private fun onMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) block() else MAIN.post(block)
  }

  @MainThread
  @JvmStatic
  fun getCurrentWallpaper(): ChatWallpaper? {
    return SignalStore.wallpaper.wallpaper
  }

  @MainThread
  @JvmStatic
  fun getCurrentChatColors(): ChatColors {
    val chosen = SignalStore.chatColors.chatColors
    if (chosen != null) return chosen

    val wallpaper = SignalStore.wallpaper.wallpaper
    if (wallpaper != null) return wallpaper.autoChatColors

    return ChatColorsPalette.Bubbles.default.withId(ChatColors.Id.Auto)
  }

  /** Their built-ins first, then the pictures kept on this phone, all dimmed the same way. */
  @JvmStatic
  fun getAllWallpaper(dimInDarkTheme: Boolean, consumer: Consumer<List<ChatWallpaper>>) {
    EXECUTOR.execute {
      val dimLevel = if (dimInDarkTheme) ChatWallpaper.FIXED_DIM_LEVEL_FOR_DARK_THEME else 0f
      val wallpapers = ArrayList<ChatWallpaper>(ChatWallpaper.BuiltIns.INSTANCE.allBuiltIns)
      wallpapers.addAll(WallpaperStorage.getAll())
      val dimmed = wallpapers.map { ChatWallpaperFactory.updateWithDimming(it, dimLevel) }
      onMain { consumer.accept(dimmed) }
    }
  }

  @JvmStatic
  fun saveWallpaper(chatWallpaper: ChatWallpaper?, onWallpaperSaved: Runnable) {
    EXECUTOR.execute {
      SignalStore.wallpaper.wallpaper = chatWallpaper
      onMain { onWallpaperSaved.run() }
    }
  }

  @JvmStatic
  fun resetAllWallpaper(onWallpaperReset: Runnable) {
    EXECUTOR.execute {
      SignalStore.wallpaper.wallpaper = null
      onMain { onWallpaperReset.run() }
    }
  }

  @JvmStatic
  fun setDimInDarkTheme(dimInDarkTheme: Boolean) {
    SignalStore.wallpaper.setDimInDarkTheme(dimInDarkTheme)
  }

  @JvmStatic
  fun clearChatColor(onChatColorCleared: Runnable) {
    SignalStore.chatColors.chatColors = null
    onMain { onChatColorCleared.run() }
  }

  @JvmStatic
  fun resetAllChatColors(onColorsReset: Runnable) {
    SignalStore.chatColors.chatColors = null
    onMain { onColorsReset.run() }
  }
}
