/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

import android.view.View
import android.widget.ImageView
import com.devicehealth.app.R
import org.thoughtcrime.securesms.util.adapter.mapping.Factory
import org.thoughtcrime.securesms.util.adapter.mapping.LayoutFactory
import org.thoughtcrime.securesms.util.adapter.mapping.MappingViewHolder

/** One tile of the wallpaper picker: the wallpaper, dimmed the way the dark theme would dim it. */
class ChatWallpaperViewHolder(
  itemView: View,
  private val eventListener: EventListener?
) : MappingViewHolder<ChatWallpaperSelectionMappingModel>(itemView) {

  private val preview: ImageView = itemView.findViewById(R.id.chat_wallpaper_preview)

  override fun bind(model: ChatWallpaperSelectionMappingModel) {
    model.loadInto(preview)
    preview.colorFilter = ChatWallpaperDimLevelUtil.getDimColorFilterForNightMode(context, model.wallpaper)

    if (eventListener != null) {
      preview.setOnClickListener { eventListener.onClick(model.wallpaper) }
    }
  }

  /** `fun interface`: a Kotlin interface is not SAM-converted unless it says so. */
  fun interface EventListener {
    fun onClick(chatWallpaper: ChatWallpaper)
  }

  companion object {
    @JvmStatic
    fun createFactory(layout: Int, listener: EventListener?): Factory<ChatWallpaperSelectionMappingModel> {
      return LayoutFactory<ChatWallpaperSelectionMappingModel>({ view -> ChatWallpaperViewHolder(view, listener) }, layout)
    }
  }
}
