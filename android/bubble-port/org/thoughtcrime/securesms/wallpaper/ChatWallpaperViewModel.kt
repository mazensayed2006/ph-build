/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

/*
 * OURS: theirs, for the one conversation this app has.
 *
 * Their version observes a `Recipient` to know which portrait and which chat colours to draw, and
 * keeps two branches for "this chat" and "every chat". There is one chat here and the screen always
 * asks for the default, so what is left is the state: the wallpaper, whether the dark theme dims it,
 * the colours, and whether there is anything to clear.
 */

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import org.thoughtcrime.securesms.conversation.colors.ChatColors
import org.thoughtcrime.securesms.keyvalue.SignalStore

class ChatWallpaperViewModel : ViewModel() {

  private val wallpaper = MutableLiveData<ChatWallpaper?>()
  private val dimInDarkTheme = MutableLiveData<Boolean>()
  private val enableWallpaperControls = MutableLiveData<Boolean>()
  private val chatColors = MutableLiveData<ChatColors>()

  init {
    val current = ChatWallpaperRepository.getCurrentWallpaper()

    wallpaper.postValue(current)
    dimInDarkTheme.postValue(current == null || current.dimLevelForDarkTheme > 0f)
    enableWallpaperControls.postValue(current != null)
    chatColors.postValue(ChatWallpaperRepository.getCurrentChatColors())
  }

  fun refreshChatColors() {
    /* postValue, not setValue: this is the one method a repository callback can reach, and a
       background thread writing LiveData is an IllegalStateException, not a warning */
    chatColors.postValue(ChatWallpaperRepository.getCurrentChatColors())
  }

  fun setDimInDarkTheme(shouldDimInDarkTheme: Boolean) {
    dimInDarkTheme.postValue(shouldDimInDarkTheme)

    if (wallpaper.value != null) {
      ChatWallpaperRepository.setDimInDarkTheme(shouldDimInDarkTheme)
    }
  }

  fun setWallpaper(chatWallpaper: ChatWallpaper?) {
    wallpaper.postValue(chatWallpaper)
  }

  /** What the screen does on the way out: the wallpaper, with the dim the switch asks for. */
  fun saveWallpaperSelection() {
    val selected = wallpaper.value

    if (selected == null) {
      ChatWallpaperRepository.saveWallpaper(null, this::refreshChatColors)
      enableWallpaperControls.postValue(false)
      return
    }

    enableWallpaperControls.postValue(true)

    val dim = if (dimInDarkTheme.value == true) ChatWallpaper.FIXED_DIM_LEVEL_FOR_DARK_THEME else 0f
    ChatWallpaperRepository.saveWallpaper(ChatWallpaperFactory.updateWithDimming(selected, dim), this::refreshChatColors)
  }

  fun resetAllWallpaper() {
    ChatWallpaperRepository.resetAllWallpaper(this::refreshChatColors)
  }

  fun clearChatColor() {
    ChatWallpaperRepository.clearChatColor(this::refreshChatColors)
  }

  fun resetAllChatColors() {
    ChatWallpaperRepository.resetAllChatColors(this::refreshChatColors)
  }

  fun isDimInDarkTheme(): Boolean = dimInDarkTheme.value == true

  fun hasClearableWallpaper(): Boolean = SignalStore.wallpaper.hasWallpaperSet()

  val currentWallpaper: LiveData<ChatWallpaper?> get() = wallpaper
  val currentChatColors: LiveData<ChatColors> get() = chatColors
  val dimsInDarkTheme: LiveData<Boolean> get() = dimInDarkTheme
  val wallpaperControls: LiveData<Boolean> get() = enableWallpaperControls
}
