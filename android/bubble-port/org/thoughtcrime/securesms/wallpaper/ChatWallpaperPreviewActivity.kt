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
 *
 * OURS, 2026-12-25: a picture that cannot be opened says so.
 *
 * `loadInto` is asynchronous and reports nothing when it fails, so this screen answered a picture it
 * could not decode with a black field and no words at all - which reads as "the wallpaper feature is
 * broken", not as "that picture could not be read". A picture is decoded first, on a worker thread
 * with a bounded wait (`prefetch`), and only then handed to the view: a colour or a gradient is drawn
 * at once and cannot fail, a picture that decodes is drawn from the cache in the same frame and fills
 * the view, and a picture that does not decode is named on the screen instead of leaving it black.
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
import com.devicehealth.app.Trace
import com.devicehealth.app.attach.MediaDiag

class ChatWallpaperPreviewActivity : Activity() {

  private lateinit var preview: ImageView
  private lateinit var unavailable: TextView
  private lateinit var dimmer: View
  private lateinit var selected: ChatWallpaper

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    /* the diag channel needs the context before the first row: without it a step writes only to the
       ring, and a ring line is not what the report is read from */
    MediaDiag.install(applicationContext)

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
    unavailable = findViewById(R.id.preview_unavailable)
    dimmer = findViewById(R.id.preview_dim)

    val slider: SeekBar = findViewById(R.id.dim_slider)
    val set: Button = findViewById(R.id.preview_set_wallpaper)
    val cancel: TextView = findViewById(R.id.preview_cancel)
    val title: TextView = findViewById(R.id.preview_title)

    title.setText(R.string.ChatWallpaperPreviewActivity__set_wallpaper)
    showPicture()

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

  /**
   * OURS: the picture, or the reason there is none - see the note at the top of this file.
   *
   * A colour or a gradient draws with no decoding and cannot fail. A picture is decoded on a worker
   * thread first, because that is the only way to know whether there is anything to draw: the
   * asynchronous path this screen used to take draws nothing on failure and says nothing about it.
   */
  private fun showPicture() {
    unavailable.visibility = View.GONE
    dimmer.visibility = View.VISIBLE

    if (!selected.isPhoto()) {
      selected.loadInto(preview)
      return
    }

    val application = applicationContext
    Thread({
      val decoded = try {
        selected.prefetch(application, PICTURE_WAIT_MS)
      } catch (t: Throwable) {
        Trace.fail("wp.preview.decode", t)
        MediaDiag.step("wp.preview.decode-failed", "failed", t.javaClass.simpleName)
        false
      }

      runOnUiThread {
        if (isFinishing || isDestroyed) return@runOnUiThread

        val set = findViewById<Button>(R.id.preview_set_wallpaper)
        if (decoded) {
          /* the picture is in memory now, so this sets it in this frame - and it fills the view */
          selected.loadInto(preview)
          set.isEnabled = true
          Trace.mark("wp.preview.drawn")
          MediaDiag.step("wp.preview.drawn", "ok")
        } else {
          /* there is nothing to dim, and a field that says why instead of one that says nothing.
             AND THE BUTTON SAYS THE SAME THING: a screen that reports the picture unopenable and
             still offers to set it is asking him to do something that cannot work. */
          preview.setImageDrawable(null)
          dimmer.visibility = View.GONE
          unavailable.visibility = View.VISIBLE
          set.isEnabled = false
          set.alpha = 0.4f
          Trace.mark("wp.preview.nothing-to-draw")
          MediaDiag.step("wp.preview.nothing-to-draw", "failed", "prefetch said no")
        }
      }
    }, "wallpaper-preview").start()
  }

  private fun applyDim(progress: Int) {
    dimmer.setBackgroundColor(Color.BLACK)
    dimmer.alpha = progress / 100f
  }

  private companion object {
    /** Long enough for a picture off a phone, short enough that a broken one is not left silent. */
    const val PICTURE_WAIT_MS = 5_000L
  }
}
