/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

import com.devicehealth.app.R
import org.thoughtcrime.securesms.util.adapter.mapping.MappingAdapter

class ChatWallpaperSelectionAdapter(eventListener: ChatWallpaperViewHolder.EventListener?) : MappingAdapter() {
  init {
    registerFactory(
      ChatWallpaperSelectionMappingModel::class.java,
      ChatWallpaperViewHolder.createFactory(R.layout.chat_wallpaper_selection_fragment_adapter_item, eventListener)
    )
  }
}
