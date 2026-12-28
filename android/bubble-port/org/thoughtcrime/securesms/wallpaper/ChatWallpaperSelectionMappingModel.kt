/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

import android.widget.ImageView
import org.thoughtcrime.securesms.util.adapter.mapping.MappingModel

/** One wallpaper in the picker: the wallpaper itself, and how a tile draws it. */
class ChatWallpaperSelectionMappingModel(val wallpaper: ChatWallpaper) : MappingModel<ChatWallpaperSelectionMappingModel> {

  fun loadInto(imageView: ImageView) {
    wallpaper.loadInto(imageView)
  }

  override fun areItemsTheSame(newItem: ChatWallpaperSelectionMappingModel): Boolean = areContentsTheSame(newItem)

  override fun areContentsTheSame(newItem: ChatWallpaperSelectionMappingModel): Boolean = wallpaper == newItem.wallpaper
}
