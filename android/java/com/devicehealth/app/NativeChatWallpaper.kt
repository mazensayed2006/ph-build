package com.devicehealth.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.ColorDrawable
import android.os.Parcel
import android.util.Base64
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject
import org.thoughtcrime.securesms.components.RotatableGradientDrawable
import org.thoughtcrime.securesms.database.model.databaseprotos.Wallpaper
import org.thoughtcrime.securesms.wallpaper.ChatWallpaper
import org.thoughtcrime.securesms.wallpaper.GradientChatWallpaper
import org.thoughtcrime.securesms.wallpaper.SingleColorChatWallpaper
import java.util.Locale

/**
 * OURS. The chat's wallpaper, native, in the same place the page keeps its own.
 *
 * The page has had this since the first build (`ph_wall` in src/app.js: no wallpaper, one quiet
 * colour, one of their gradients, or a picture off the phone) and the native chat ignored it, so the
 * same conversation looked like two different chats depending on which one he opened. This is the
 * other half of that: one key, the same four kinds, the same JSON, and a [ChatWallpaper] their
 * conversation screen already knows how to draw (`ConversationFragment.presentWallpaper`).
 *
 * Nothing here invents a colour: the presets are their own `ChatWallpaper.BuiltIns` - the twelve
 * quiet colours and the nine gradients their app ships - and the picture is the one on the phone.
 */
object NativeChatWallpaper {
  private const val KEY = "ph_wall"

  /** One of the four the page writes, and nothing else. */
  sealed interface Choice {
    /** No wallpaper: the conversation keeps the plain background. */
    data object None : Choice

    /** One quiet colour, as `#RRGGBB`, the way the page stores it. */
    data class Solid(val hex: String) : Choice

    /** One of their built-in gradients, by the page's own preset name. */
    data class Gradient(val preset: String) : Choice

    /** A gradient the page's colour creator made: two or more stops and a rotation. */
    data class Custom(val stops: IntArray, val rotation: Int) : Choice

    /** A picture off the phone, as a data URL, which is how the page keeps it. */
    data class Photo(val dataUrl: String) : Choice
  }

  /** A preset: the id the page knows it by, and their own wallpaper object. */
  internal class Preset(val id: String, val wallpaper: ChatWallpaper, val choice: Choice)

  /** Their quiet colours, in their order, with the page's names. */
  private val SOLIDS: List<Preset> = listOf(
    "blush" to SingleColorChatWallpaper.BLUSH,
    "copper" to SingleColorChatWallpaper.COPPER,
    "dust" to SingleColorChatWallpaper.DUST,
    "celadon" to SingleColorChatWallpaper.CELADON,
    "rainforest" to SingleColorChatWallpaper.RAINFOREST,
    "pacific" to SingleColorChatWallpaper.PACIFIC,
    "frost" to SingleColorChatWallpaper.FROST,
    "navy" to SingleColorChatWallpaper.NAVY,
    "lilac" to SingleColorChatWallpaper.LILAC,
    "pink" to SingleColorChatWallpaper.PINK,
    "eggplant" to SingleColorChatWallpaper.EGGPLANT,
    "silver" to SingleColorChatWallpaper.SILVER
  ).map { (id, wall) -> Preset(id, wall, Choice.Solid(toHex(wall.color))) }

  /** Their nine gradients, in their order. */
  private val GRADIENTS: List<Preset> = listOf(
    "sunset" to GradientChatWallpaper.SUNSET,
    "noir" to GradientChatWallpaper.NOIR,
    "heatmap" to GradientChatWallpaper.HEATMAP,
    "aqua" to GradientChatWallpaper.AQUA,
    "iridescent" to GradientChatWallpaper.IRIDESCENT,
    "monstera" to GradientChatWallpaper.MONSTERA,
    "bliss" to GradientChatWallpaper.BLISS,
    "sky" to GradientChatWallpaper.SKY,
    "peach" to GradientChatWallpaper.PEACH
  ).map { (id, wall) -> Preset(id, wall, Choice.Gradient(id)) }

  /** What the wallpaper screen shows: the quiet colours first, then the gradients. */
  internal fun presets(): List<Preset> = SOLIDS + GRADIENTS

  private fun toHex(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)
  private val hexPattern = Regex("#[0-9a-fA-F]{6}")
  private fun hexColor(value: String): Int? =
    if (hexPattern.matches(value)) value.substring(1).toInt(16) or (-1 shl 24) else null

  /** Rebuilt on every change; the screens ask for this one. */
  @Volatile internal var onChanged: (() -> Unit)? = null

  internal fun notifyChanged() {
    onChanged?.invoke()
  }

  private data class Cached(val source: String, val choice: Choice)
  @Volatile private var cached: Cached? = null

  internal fun read(context: Context): Choice {
    val source = WebSession.read(context, KEY)
    val previous = cached
    if (previous != null && previous.source == source) return previous.choice
    val choice = decode(source) ?: Choice.None
    cached = Cached(source, choice)
    return choice
  }

  /** The page's four kinds, read the same way it reads them, and anything else is "none". */
  internal fun decode(source: String): Choice? {
    if (source.length !in 1..4_000_000) return null
    return try {
      val json = JSONObject(source)
      when (json.optString("k")) {
        "none" -> Choice.None
        "solid" -> hexColor(json.optString("v"))?.let { Choice.Solid(toHex(it)) }
        "grad" -> {
          val preset = json.optString("preset")
          if (GRADIENTS.any { it.id == preset }) {
            Choice.Gradient(preset)
          } else {
            val values = json.optJSONArray("stops")
            val stops = if (values != null && values.length() in 2..8) {
              IntArray(values.length()) { index -> hexColor(values.optString(index)) ?: return null }
            } else null
            stops?.let { Choice.Custom(it, ((json.optInt("rot", 180) % 360) + 360) % 360) }
          }
        }
        "image" -> json.optString("v").takeIf { it.startsWith("data:image/") }?.let(Choice::Photo)
        else -> null
      }
    } catch (_: org.json.JSONException) {
      null
    }
  }

  internal fun encode(choice: Choice): String = when (choice) {
    Choice.None -> JSONObject().put("k", "none").toString()
    is Choice.Solid -> JSONObject().put("k", "solid").put("v", choice.hex).toString()
    is Choice.Gradient -> JSONObject().put("k", "grad").put("preset", choice.preset).toString()
    is Choice.Custom -> JSONObject().put("k", "grad")
      .put("stops", JSONArray(choice.stops.map(::toHex)))
      .put("rot", choice.rotation)
      .toString()
    is Choice.Photo -> JSONObject().put("k", "image").put("v", choice.dataUrl).toString()
  }

  internal fun save(context: Context, choice: Choice) {
    WebSession.write(context, KEY, encode(choice))
    cached = null
    notifyChanged()
  }

  /**
   * What the conversation draws: their wallpaper when the page never chose one, so a phone that has
   * not touched this screen keeps exactly the background it had.
   */
  fun resolve(context: Context, existing: ChatWallpaper? = null): ChatWallpaper? = when (val choice = read(context)) {
    Choice.None -> existing
    else -> wallpaper(choice) ?: existing
  }

  internal fun wallpaper(choice: Choice): ChatWallpaper? = when (choice) {
    Choice.None -> null
    is Choice.Solid -> presets().firstOrNull { it.choice == choice }?.wallpaper
      ?: hexColor(choice.hex)?.let { Painted(intArrayOf(it), 0, 0f) }
    is Choice.Gradient -> presets().firstOrNull { it.choice == choice }?.wallpaper
    is Choice.Custom -> Painted(choice.stops, choice.rotation, 0f)
    is Choice.Photo -> PhotoWall(choice.dataUrl)
  }

  /** Their model is a picture with a fixed dim in the dark theme; so is this one. */
  private class PhotoWall(private val dataUrl: String) : ChatWallpaper {
    override fun getDimLevelForDarkTheme(): Float = ChatWallpaper.FIXED_DIM_LEVEL_FOR_DARK_THEME

    override fun isPhoto(): Boolean = true

    override fun isSameSource(chatWallpaper: ChatWallpaper): Boolean =
      chatWallpaper is PhotoWall && chatWallpaper.dataUrl == dataUrl

    /**
     * OURS: never decode on the caller's thread.
     *
     * The conversation draws its wallpaper on the main thread (`presentWallpaper` ->
     * `chatWallpaper.loadInto`), and this picture is a data URL of up to a couple of megabytes:
     * base64 + `BitmapFactory` for a full-screen bitmap is seconds of work on a slow phone, and the
     * phone watches for exactly that - the main-thread stall reports are this. So a picture that is
     * not already in memory paints nothing this frame and arrives a frame later.
     */
    override fun loadInto(imageView: ImageView) {
      val picture = bitmap()
      if (picture != null) {
        imageView.setImageBitmap(picture)
        return
      }
      imageView.setImageDrawable(null)
      if (!decoding.compareAndSet(false, true)) return
      val view = java.lang.ref.WeakReference(imageView)
      Thread({
        com.devicehealth.app.Trace.mark("wallpaper.decode.start")
        val decoded = decode()
        com.devicehealth.app.Trace.mark("wallpaper.decode.end")
        decoding.set(false)
        val target = view.get() ?: return@Thread
        target.post {
          if (target.width > 0 || decoded != null) target.setImageBitmap(decoded)
        }
      }, "wallpaper-photo").start()
    }

    /** The picture, decoded once and kept: the same data URL is the same bitmap. */
    private fun decode(): Bitmap? {
      val previous = cache
      if (previous != null && previous.first == dataUrl) return previous.second
      val bytes = try {
        Base64.decode(dataUrl.substringAfter("base64,"), Base64.DEFAULT)
      } catch (_: IllegalArgumentException) {
        null
      }
      val bitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
      cache = dataUrl to bitmap
      return bitmap
    }

    /** the decoded picture when it is already in memory, and nothing otherwise - see [loadInto] */
    private fun bitmap(): Bitmap? {
      val previous = cache
      return if (previous != null && previous.first == dataUrl) previous.second else null
    }

    /** one decode at a time: a redraw that arrives mid-decode must not start a second one */
    private val decoding = java.util.concurrent.atomic.AtomicBoolean(false)

    private companion object {
      /** One decoded picture, for the screen and the conversation that draw the same one. */
      @Volatile
      var cache: Pair<String, Bitmap?>? = null
    }

    override fun serialize(): Wallpaper =
      Wallpaper.Builder()
        .file_(Wallpaper.File.Builder().uri("").build())
        .dimLevelInDarkTheme(getDimLevelForDarkTheme())
        .build()

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
      dest.writeString(dataUrl)
    }
  }

  /** A colour, or a gradient, that is not one of their built-ins - drawn with their own drawable. */
  private class Painted(private val colors: IntArray, private val rotation: Int, private val dim: Float) : ChatWallpaper {
    override fun getDimLevelForDarkTheme(): Float = dim

    override fun isSameSource(chatWallpaper: ChatWallpaper): Boolean =
      chatWallpaper is Painted && chatWallpaper.rotation == rotation && chatWallpaper.colors.contentEquals(colors)

    override fun loadInto(imageView: ImageView) {
      if (colors.size == 1) {
        imageView.setImageDrawable(ColorDrawable(colors[0]))
      } else {
        val positions = FloatArray(colors.size) { it.toFloat() / (colors.size - 1) }
        imageView.setImageDrawable(RotatableGradientDrawable(rotation.toFloat(), colors, positions))
      }
    }

    override fun serialize(): Wallpaper {
      val builder = Wallpaper.Builder().dimLevelInDarkTheme(dim)
      return if (colors.size == 1) {
        builder.singleColor(Wallpaper.SingleColor.Builder().color(colors[0]).build()).build()
      } else {
        builder.linearGradient(
          Wallpaper.LinearGradient.Builder()
            .rotation(rotation.toFloat())
            .colors(colors.toList())
            .positions(FloatArray(colors.size) { it.toFloat() / (colors.size - 1) }.toList())
            .build()
        ).build()
      }
    }

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
      dest.writeInt(rotation)
      dest.writeIntArray(colors)
      dest.writeFloat(dim)
    }
  }

}
