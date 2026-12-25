package com.devicehealth.app

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import org.signal.core.ui.util.ThemeUtil
import org.thoughtcrime.securesms.conversation.colors.ChatColors
import org.thoughtcrime.securesms.conversation.colors.ChatColorsPalette.Bubbles
import org.thoughtcrime.securesms.wallpaper.ChatWallpaper
import org.thoughtcrime.securesms.wallpaper.ChatWallpaperDimLevelUtil
import kotlin.math.roundToInt

/**
 * OURS. The wallpaper half of the chat's appearance, native, with their library and no web view.
 *
 * Their app has two screens here and so does this one: the colour picker next door chooses the
 * bubbles, and this chooses what is behind them. The choices are the ones their own build ships -
 * twelve quiet colours and nine gradients (`ChatWallpaper.BuiltIns`), the same list the page already
 * offers - plus one picture off the phone. Nothing here invents a colour of its own.
 *
 * The preview is the conversation itself: the chosen background, the dim their dark theme puts over
 * a picture, and the two bubbles in the colour the chat is already using. Saving writes the one
 * `ph_wall` setting the page writes, so the page's chat and the native one show the same background.
 */
object NativeChatWallpaperScreen {
  @JvmStatic fun show(activity: Activity) = show(activity) {}

  fun show(activity: Activity, changed: () -> Unit) {
    if (activity.isFinishing || activity.isDestroyed) return
    Screen(activity, changed).show()
  }

  private class Screen(private val host: Activity, private val changed: () -> Unit) {
    private val dialog = ComponentDialog(
      host,
      if (ThemeUtil.isDarkTheme(host)) android.R.style.Theme_Material_NoActionBar
      else android.R.style.Theme_Material_Light_NoActionBar
    )
    private val surface = host.getColor(R.color.signal_colorSurface)
    private val card = host.getColor(R.color.signal_colorSurface2)
    private val ink = host.getColor(R.color.signal_colorOnSurface)
    private val secondary = host.getColor(R.color.signal_colorOnSurfaceVariant)
    private val outgoingInk = host.getColor(R.color.signal_colorNeutral)
    private val accent = host.getColor(R.color.native_accent)
    private val shade = host.getColor(R.color.black)
    private val entries: List<NativeChatWallpaper.Choice> =
      listOf(NativeChatWallpaper.Choice.None) + NativeChatWallpaper.presets().map { it.choice }
    private val cells = mutableListOf<FrameLayout>()
    private var picked: NativeChatWallpaper.Choice = NativeChatWallpaper.Choice.None
    private var backdrop: ImageView? = null
    private var dimmer: View? = null

    fun show() {
      picked = NativeChatWallpaper.read(host)
      dialog.onBackPressedDispatcher.addCallback(dialog) { dialog.dismiss() }
      page()
      dialog.show()
      dialog.window?.let { window ->
        window.setLayout(MATCH_PARENT, MATCH_PARENT)
        window.statusBarColor = surface
        window.navigationBarColor = surface
      }
    }

    private fun dp(n: Int) = (host.resources.displayMetrics.density * n).roundToInt()
    private fun column() = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun shape(fill: Int, corner: Int) = GradientDrawable().apply {
      setColor(fill)
      cornerRadius = dp(corner).toFloat()
    }

    private fun label(id: Int, size: Float = 15f) = TextView(host).apply {
      setText(id)
      textSize = size
      setTextColor(ink)
    }

    private fun button(id: Int) = Button(host).apply {
      setText(id)
      setTextColor(ink)
      backgroundTintList = ColorStateList.valueOf(card)
      isAllCaps = false
    }

    private fun page() {
      cells.clear()
      val root = column().apply { setBackgroundColor(surface) }

      val bar = row()
      bar.addView(ImageButton(host).apply {
        setImageResource(R.drawable.symbol_arrow_start_24)
        scaleType = ImageView.ScaleType.CENTER
        setColorFilter(ink)
        contentDescription = host.getString(R.string.native_cw_back)
        setOnClickListener { dialog.dismiss() }
      }, LinearLayout.LayoutParams(dp(56), MATCH_PARENT))
      bar.addView(label(R.string.native_cw_title, 20f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
      root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(56)))

      val scroll = ScrollView(host).apply { isFillViewport = true }
      val body = column().apply { setPaddingRelative(dp(16), dp(12), dp(16), dp(24)) }
      scroll.addView(body, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
      root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

      preview(body)
      body.addView(label(R.string.native_cw_presets).apply { setTextColor(secondary) },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4); bottomMargin = dp(8) })

      entries.chunked(3).forEach { line ->
        val strip = row()
        line.forEach { choice ->
          val cell = cell(choice)
          cells += cell
          strip.addView(cell, LinearLayout.LayoutParams(0, dp(72), 1f))
        }
        repeat(3 - line.size) { strip.addView(View(host), LinearLayout.LayoutParams(0, dp(72), 1f)) }
        body.addView(strip, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
      }

      body.addView(button(R.string.native_cw_photo).apply { setOnClickListener { pickPhoto() } },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(16) })

      body.addView(button(R.string.native_cw_save).apply {
        setOnClickListener {
          NativeChatWallpaper.save(host, picked)
          changed()
          dialog.dismiss()
        }
      }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })

      dialog.setContentView(root)
      paint()
    }

    /** One choice: its picture, the ring when it is the chosen one, and a name for a reader. */
    private fun cell(choice: NativeChatWallpaper.Choice): FrameLayout {
      val cell = FrameLayout(host).apply {
        isFocusable = true
        setOnClickListener {
          picked = choice
          paint()
        }
      }
      val rim = FrameLayout(host).apply {
        background = shape(surface, 50)
        setPaddingRelative(dp(4), dp(4), dp(4), dp(4))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
      }
      val wallpaper = NativeChatWallpaper.wallpaper(choice)
      if (wallpaper == null) {
        rim.addView(TextView(host).apply {
          setText(R.string.native_cw_none)
          textSize = 13f
          gravity = Gravity.CENTER
          setTextColor(secondary)
          background = shape(card, 50)
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
      } else {
        val swatch = ImageView(host).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        wallpaper.loadInto(swatch)
        val round = FrameLayout(host).apply {
          clipToOutline = true
          background = shape(card, 50)
        }
        round.addView(swatch, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rim.addView(round, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
      }
      cell.addView(rim, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER))
      return cell
    }

    /** The conversation in miniature: the background, the dim a picture gets in the dark, the bubbles. */
    private fun preview(parent: LinearLayout) {
      val frame = FrameLayout(host).apply {
        background = shape(card, 20)
        clipToOutline = true
      }
      val picture = ImageView(host).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
      }
      frame.addView(picture, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

      val dim = View(host).apply {
        setBackgroundColor(shade)
        visibility = View.GONE
      }
      frame.addView(dim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

      val bubbles = column().apply { setPaddingRelative(dp(14), dp(12), dp(14), dp(12)) }
      val colors = NativeChatAppearance.read(host)?.colors ?: Bubbles.ULTRAMARINE
      bubble(bubbles, R.string.native_cc_sample_first, false, colors)
      bubble(bubbles, R.string.native_cc_sample_second, true, colors)
      frame.addView(bubbles, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER_VERTICAL))

      parent.addView(frame, LinearLayout.LayoutParams(MATCH_PARENT, dp(190)).apply { bottomMargin = dp(12) })
      backdrop = picture
      dimmer = dim
    }

    private fun bubble(parent: LinearLayout, text: Int, sent: Boolean, colors: ChatColors) {
      val message = TextView(host).apply {
        setText(text)
        textSize = 15f
        setPaddingRelative(dp(12), dp(8), dp(12), dp(8))
        if (sent) {
          setTextColor(outgoingInk)
          background = colors.chatBubbleMask
        } else {
          setTextColor(ink)
          background = shape(card, 17)
        }
      }
      parent.addView(message, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
        gravity = if (sent) Gravity.END else Gravity.START
        topMargin = dp(4)
        bottomMargin = dp(4)
      })
    }

    /** The rings and the background follow the choice as it is made, before anything is saved. */
    private fun paint() {
      cells.forEachIndexed { index, cell ->
        val chosen = entries[index] == picked
        (cell.getChildAt(0) as? FrameLayout)?.background = shape(surface, 50).apply {
          if (chosen) setStroke(dp(2), accent)
        }
        cell.isSelected = chosen
        val name = name(index)
        cell.contentDescription = if (chosen) host.getString(R.string.native_cw_selected, name) else name
      }

      val picture = backdrop ?: return
      val dim = dimmer ?: return
      val wallpaper: ChatWallpaper? = NativeChatWallpaper.wallpaper(picked)
      if (wallpaper == null) {
        picture.setImageDrawable(null)
        picture.setBackgroundColor(surface)
        dim.visibility = View.GONE
      } else {
        picture.setBackgroundColor(card)
        wallpaper.loadInto(picture)
        ChatWallpaperDimLevelUtil.applyDimLevelForNightMode(dim, wallpaper)
      }
    }

    private fun name(index: Int): String {
      val names = host.resources.getStringArray(R.array.native_cw_names)
      return names.getOrNull(index) ?: host.getString(R.string.native_cw_none)
    }

    private fun pickPhoto() {
      NativeChatWallpaper.onChanged = {
        picked = NativeChatWallpaper.read(host)
        page()
      }
      try {
        host.startActivity(Intent(host, NativeWallpaperPickActivity::class.java))
      } catch (t: Throwable) {
        NativeChatWallpaper.onChanged = null
        Log.w("NativeChatWallpaper", "The photo picker did not start", t)
      }
    }
  }
}
