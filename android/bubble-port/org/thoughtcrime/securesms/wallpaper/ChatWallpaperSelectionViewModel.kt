/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import org.thoughtcrime.securesms.util.adapter.mapping.MappingModel

class ChatWallpaperSelectionViewModel(private val dimInDarkTheme: Boolean) : ViewModel() {

  private val internalWallpapers = MutableLiveData<List<MappingModel<*>>>()

  val wallpapers: LiveData<List<MappingModel<*>>> = internalWallpapers

  fun refreshWallpaper() {
    ChatWallpaperRepository.getAllWallpaper(dimInDarkTheme) { wallpapers ->
      internalWallpapers.postValue(wallpapers.map { ChatWallpaperSelectionMappingModel(it) })
    }
  }
}
