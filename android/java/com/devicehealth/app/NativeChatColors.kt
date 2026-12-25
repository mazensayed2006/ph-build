package com.devicehealth.app

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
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
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.core.graphics.ColorUtils
import org.thoughtcrime.securesms.conversation.colors.ChatColors
import org.thoughtcrime.securesms.conversation.colors.ChatColorsPalette.Bubbles
import kotlin.math.roundToInt

/** Two native screens hosted by the already-open private chat or peer profile. */
object NativeChatColors {
  @JvmStatic fun show(activity: Activity) = show(activity) {}

  fun show(activity: Activity, changed: () -> Unit) {
    /* OURS: their screen is the one he asked for - the conversation preview, Chat color, Reset chat
       color, Set wallpaper, the dim toggle and Reset wallpaper (`ChatColorSelectionFragment` behind
       `ChatWallpaperActivity`). This file's own picker stays as the fallback for a build where the
       activity cannot start. */
    try {
      /* null is their own "the default for every chat", which in this app is the one conversation:
         the screen then paints the same preview and writes the same values the chat reads. */
      activity.startActivity(
        org.thoughtcrime.securesms.wallpaper.ChatWallpaperActivity.Contract().createIntent(activity, null)
      )
      return
    } catch (t: Throwable) {
      android.util.Log.w("NativeChatColors", "their wallpaper screen did not start", t)
    }

    if (activity.isFinishing || activity.isDestroyed) return
    Picker(activity, changed).show()
  }

  private class Picker(private val host: Activity, private val changed: () -> Unit) {
    private val dialog = ComponentDialog(host, android.R.style.Theme_Material_NoActionBar)
    private val surface = host.getColor(R.color.signal_dark_colorSurface)
    private val card = host.getColor(R.color.signal_dark_colorSurface2)
    private val ink = host.getColor(R.color.signal_dark_colorOnSurface)
    private val secondary = host.getColor(R.color.signal_dark_colorOnSurfaceVariant)
    private val outgoingInk = host.getColor(R.color.signal_dark_colorNeutral)
    private val accent = host.getColor(R.color.native_accent)
    private var editing = false
    private var gradient = false
    private val hue = intArrayOf(214, 280)
    private val sat = intArrayOf(88, 70)
    private val baselineStops = arrayOfNulls<Int>(2)
    private var rotation = 180
    private val outgoing = mutableListOf<FrameLayout>()

    fun show() {
      dialog.setTitle(R.string.native_cc_title)
      dialog.onBackPressedDispatcher.addCallback(dialog) {
        if (editing) palette() else dialog.dismiss()
      }
      palette()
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
    private fun dest(title: Int): LinearLayout {
      outgoing.clear()
      val root = column().apply { setBackgroundColor(surface) }
      val bar = row()
      val back = ImageButton(host).apply {
        setImageResource(R.drawable.symbol_arrow_start_24)
        scaleType = ImageView.ScaleType.CENTER
        setColorFilter(ink)
        contentDescription = host.getString(R.string.native_cc_back)
        setOnClickListener { if (editing) palette() else dialog.dismiss() }
      }
      bar.addView(back, LinearLayout.LayoutParams(dp(56), MATCH_PARENT))
      bar.addView(label(title, 20f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
      root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(56)))
      val scroll = ScrollView(host).apply { isFillViewport = true }
      val body = column().apply { setPaddingRelative(dp(16), dp(12), dp(16), dp(24)) }
      scroll.addView(body, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
      root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
      dialog.setContentView(root)
      return body
    }

    private fun preview(parent: LinearLayout, four: Boolean, colors: ChatColors) {
      val area = column().apply {
        background = shape(card, 20)
        setPaddingRelative(dp(14), dp(12), dp(14), dp(12))
      }
      fun bubble(text: Int, sent: Boolean) {
        val holder = FrameLayout(host).apply {
          background = shape(surface, 17)
          clipToOutline = true
        }
        val message = label(text).apply {
          if (sent) setTextColor(outgoingInk)
          setPaddingRelative(dp(12), dp(8), dp(12), dp(8))
        }
        holder.addView(message)
        if (sent) outgoing.add(holder)
        area.addView(holder, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
          gravity = if (sent) Gravity.END else Gravity.START
          topMargin = dp(4)
          bottomMargin = dp(4)
        })
      }
      bubble(R.string.native_cc_sample_first, false)
      bubble(R.string.native_cc_sample_second, true)
      if (four) {
        bubble(R.string.native_cc_sample_third, false)
        bubble(R.string.native_cc_sample_fourth, true)
      }
      parent.addView(area, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(16) })
      paintPreview(colors)
    }

    private fun paintPreview(colors: ChatColors) {
      outgoing.forEach { holder -> holder.getChildAt(0)?.background = colors.chatBubbleMask }
    }

    private fun palette() {
      editing = false
      val current = NativeChatAppearance.read(host) ?: NativeChatAppearance.automatic
      val body = dest(R.string.native_cc_title)
      preview(body, false, current.colors ?: Bubbles.ULTRAMARINE)
      body.addView(button(R.string.native_cw_title).apply {
        setOnClickListener { NativeChatWallpaperScreen.show(host) { changed() } }
      }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
      val choices: List<NativeChatAppearance.Choice?> = listOf(NativeChatAppearance.automatic) +
        NativeChatAppearance.solids + NativeChatAppearance.gradients.values + listOf(null)
      val names = host.resources.getStringArray(R.array.native_cc_swatches)
      choices.chunked(4).forEachIndexed { y, line ->
        val strip = row()
        line.forEachIndexed { x, value ->
          val index = y * 4 + x
          val selected = current == value || value == null && !choices.contains(current)
          val cell = FrameLayout(host).apply {
            isFocusable = true
            isSelected = selected
            contentDescription = if (selected) host.getString(R.string.native_cc_selected, names[index]) else names[index]
            setOnClickListener { if (value == null) openCustom(current) else save(value) }
          }
          val rim = FrameLayout(host).apply {
            background = shape(surface, 50).apply { if (selected) setStroke(dp(2), accent) }
            setPaddingRelative(dp(4), dp(4), dp(4), dp(4))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
          }
          val swatch = value?.colors
          if (swatch == null) {
            rim.addView(label(R.string.native_cc_auto, 13f).apply {
              if (value == null) text = "+"
              gravity = Gravity.CENTER
              background = shape(card, 50)
            }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
          } else {
            rim.addView(View(host).apply { background = swatch.asCircle() }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
          }
          cell.addView(rim, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
          strip.addView(cell, LinearLayout.LayoutParams(0, dp(64), 1f))
        }
        repeat(4 - line.size) { strip.addView(View(host), LinearLayout.LayoutParams(0, dp(64), 1f)) }
        body.addView(strip, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
      }
    }

    private fun openCustom(current: NativeChatAppearance.Choice) {
      gradient = current.colors?.isGradient() == true
      val stops = current.colors?.getColors()
      val first = stops?.firstOrNull()
      val last = stops?.takeIf { it.size > 1 }?.lastOrNull()
      listOf(first, last).forEachIndexed { i, color ->
        baselineStops[i] = color
        if (color == null) {
          hue[i] = if (i == 0) 214 else 280
          sat[i] = if (i == 0) 88 else 70
        } else {
          val hsl = FloatArray(3)
          ColorUtils.colorToHSL(color, hsl)
          hue[i] = hsl[0].roundToInt()
          sat[i] = (hsl[1] * 100).roundToInt()
        }
      }
      rotation = current.colors?.getDegrees()?.roundToInt()?.takeIf { it in 1..359 } ?: 180
      custom()
    }

    private fun custom() {
      editing = true
      val body = dest(R.string.native_cc_custom)
      val tabs = row()
      listOf(R.string.native_cc_single, R.string.native_cc_gradient).forEachIndexed { i, text ->
        val active = (i == 1) == gradient
        val tab = button(text).apply {
          isSelected = active
          if (active) setTextColor(accent)
          setOnClickListener { if (!active) { gradient = i == 1; custom() } }
        }
        tabs.addView(tab, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
      }
      body.addView(tabs, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) })
      preview(body, true, requireNotNull(draft().colors))
      slider(body, R.string.native_cc_hue, 360, hue[0]) { hue[0] = it; baselineStops[0] = null }
      slider(body, R.string.native_cc_sat, 100, sat[0]) { sat[0] = it; baselineStops[0] = null }
      if (gradient) {
        slider(body, R.string.native_cc_hue_2, 360, hue[1]) { hue[1] = it; baselineStops[1] = null }
        slider(body, R.string.native_cc_sat_2, 100, sat[1]) { sat[1] = it; baselineStops[1] = null }
        slider(body, R.string.native_cc_angle, 358, rotation - 1) { rotation = it + 1 }
      }
      body.addView(button(R.string.native_cc_save).apply { setOnClickListener { save(draft()) } },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
    }

    private fun button(id: Int) = Button(host).apply {
      setText(id)
      setTextColor(ink)
      backgroundTintList = ColorStateList.valueOf(card)
      isAllCaps = false
    }

    private fun slider(parent: LinearLayout, text: Int, hi: Int, value: Int, edit: (Int) -> Unit) {
      parent.addView(label(text).apply { setTextColor(secondary) })
      parent.addView(SeekBar(host).apply {
        max = hi
        progress = value
        minHeight = dp(44)
        contentDescription = host.getString(text)
        thumbTintList = ColorStateList.valueOf(accent)
        progressTintList = ColorStateList.valueOf(accent)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
          override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
            if (!fromUser) return
            edit(value)
            paintPreview(requireNotNull(draft().colors))
          }
          override fun onStartTrackingTouch(bar: SeekBar) = Unit
          override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
      }, LinearLayout.LayoutParams(MATCH_PARENT, dp(44)))
    }

    private fun draft(): NativeChatAppearance.Choice {
      fun stop(i: Int): Int {
        baselineStops[i]?.let { return it }
        val h = (hue[i] % 360).toFloat()
        val l = when {
          h < 60 -> 0.45f - h / 60f * 0.15f
          h < 180 -> 0.3f
          h < 240 -> 0.3f + (h - 180) / 60f * 0.2f
          h < 300 -> 0.5f - (h - 240) / 60f * 0.1f
          else -> 0.4f + (h - 300) / 60f * 0.05f
        }
        return ColorUtils.HSLToColor(floatArrayOf(h, sat[i] / 100f, l))
      }
      return if (gradient) NativeChatAppearance.gradient(intArrayOf(stop(0), stop(1)), rotation)
      else NativeChatAppearance.solid(stop(0))
    }

    private fun save(choice: NativeChatAppearance.Choice) {
      NativeChatAppearance.save(host, choice)
      changed()
      palette()
    }
  }
}
