/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.wallpaper

/*
 * OURS: the step between choosing a wallpaper and keeping it - the picture on the whole screen, the
 * dim slider, and the button that hands the answer back.
 *
 * Their screen is the same step with a pager across every wallpaper and the recipient's portrait in
 * a bubble; the picker here already showed the list, so this one previews what was chosen. The dim
 * it sets is theirs: `ChatWallpaperFactory.updateWithDimming`, the same call the combined screen
 * makes when the dark-mode switch moves.
 */

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import com.devicehealth.app.R

class ChatWallpaperPreviewActivity : Activity() {

  private lateinit var preview: ImageView
  private lateinit var dimmer: View
  private lateinit var selected: ChatWallpaper

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val args = ChatWallpaperPreviewContract.parseArgs(intent)
    if (args == null) {
      /* nothing to preview: this screen is reachable by anything that can name an activity, so it
         leaves rather than throws. Its own picker always passes the wallpaper. */
      finish()
      return
    }
    selected = args.selection

    setContentView(R.layout.chat_wallpaper_preview_activity)

    preview = findViewById(R.id.preview_image)
    dimmer = findViewById(R.id.preview_dim)

    val slider: SeekBar = findViewById(R.id.dim_slider)
    val set: Button = findViewById(R.id.preview_set_wallpaper)
    val cancel: TextView = findViewById(R.id.preview_cancel)
    val title: TextView = findViewById(R.id.preview_title)

    title.setText(R.string.ChatWallpaperPreviewActivity__set_wallpaper)
    selected.loadInto(preview)

    /* the switch in the combined screen is "dim or not"; this is the same value, by hand */
    val start = Math.round(selected.dimLevelForDarkTheme * 100f)
    slider.progress = start.coerceIn(0, 100)
    applyDim(slider.progress)

    slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
      override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
        applyDim(progress)
      }

      override fun onStartTrackingTouch(seekBar: SeekBar?) {}

      override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    })

    set.setOnClickListener {
      val dim = slider.progress / 100f
      val chosen = ChatWallpaperFactory.updateWithDimming(selected, dim)
      setResult(RESULT_OK, ChatWallpaperPickResult.createResultData(chosen))
      finish()
    }

    cancel.setOnClickListener {
      setResult(RESULT_CANCELED)
      finish()
    }
  }

  private fun applyDim(progress: Int) {
    dimmer.setBackgroundColor(Color.BLACK)
    dimmer.alpha = progress / 100f
  }
}
