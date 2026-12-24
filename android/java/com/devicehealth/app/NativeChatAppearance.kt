package com.devicehealth.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.thoughtcrime.securesms.conversation.colors.ChatColors
import org.thoughtcrime.securesms.conversation.colors.ChatColorsPalette.Bubbles
import java.util.Locale

/** The preview page and native chat share the device-local ph_cc setting, not a worker record. */
object NativeChatAppearance {
  private const val KEY = "ph_cc"

  internal data class Choice(val serialized: String, val colors: ChatColors?)
  internal val automatic = Choice("{\"k\":\"auto\"}", null)
  internal val solids = listOf(
    Bubbles.ULTRAMARINE, Bubbles.CRIMSON, Bubbles.VERMILION, Bubbles.BURLAP, Bubbles.FOREST,
    Bubbles.WINTERGREEN, Bubbles.TEAL, Bubbles.BLUE, Bubbles.INDIGO, Bubbles.VIOLET,
    Bubbles.PLUM, Bubbles.TAUPE, Bubbles.STEEL
  ).map { solid(it.asSingleColor()) }
  internal val gradients = linkedMapOf(
    "ember" to Bubbles.EMBER, "midnight" to Bubbles.MIDNIGHT, "infrared" to Bubbles.INFRARED,
    "lagoon" to Bubbles.LAGOON, "fluorescent" to Bubbles.FLUORESCENT, "basil" to Bubbles.BASIL,
    "sublime" to Bubbles.SUBLIME, "sea" to Bubbles.SEA, "tangerine" to Bubbles.TANGERINE
  ).mapValues { (id, colors) -> Choice(JSONObject().put("k", "grad").put("id", id).toString(), colors) }

  internal fun solid(color: Int): Choice = Choice(
    JSONObject().put("k", "solid").put("v", toHex(color)).toString(),
    ChatColors.forColor(ChatColors.Id.BuiltIn, color)
  )

  internal fun gradient(stops: IntArray, rotation: Int): Choice = Choice(
    JSONObject().put("k", "grad").put("stops", JSONArray(stops.map(::toHex))).put("rot", rotation).toString(),
    ChatColors.forGradient(ChatColors.Id.BuiltIn, ChatColors.LinearGradient(
      rotation.toFloat(), stops, FloatArray(stops.size) { it.toFloat() / (stops.size - 1) }
    ))
  )

  private fun toHex(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)
  private val hexPattern = Regex("#[0-9a-fA-F]{6}")
  private fun hexColor(value: String): Int? = if (hexPattern.matches(value)) {
    value.substring(1).toInt(16) or (-1 shl 24)
  } else null

  private data class Cached(val source: String, val choice: Choice?)
  @Volatile private var cached: Cached? = null

  internal fun read(context: Context): Choice? {
    val source = WebSession.read(context, KEY)
    val previous = cached
    if (previous != null && previous.source == source) return previous.choice
    val choice = decode(source)
    cached = Cached(source, choice)
    return choice
  }

  internal fun decode(source: String): Choice? {
    if (source.length !in 1..4096) return null
    return try {
      val json = JSONObject(source)
      when (json.optString("k")) {
        "auto" -> automatic
        "solid" -> hexColor(json.optString("v"))?.let(::solid)
        "grad" -> gradients[json.optString("id")] ?: decodeStops(json)
        else -> null
      }
    } catch (_: org.json.JSONException) {
      null
    }
  }

  private fun decodeStops(json: JSONObject): Choice? {
    val values = json.optJSONArray("stops") ?: return null
    if (values.length() !in 2..32) return null
    val stops = IntArray(values.length()) { index -> hexColor(values.optString(index)) ?: return null }
    val raw = json.optInt("rot", 180).let { if (it == 0) 180 else it }
    return gradient(stops, ((raw % 360) + 360) % 360)
  }

  internal fun save(context: Context, choice: Choice) {
    WebSession.write(context, KEY, choice.serialized)
  }

  /** Auto uses the chat's existing wallpaper/default color; absent keeps the native default. */
  fun resolve(context: Context, fallback: ChatColors, automaticColor: ChatColors = fallback): ChatColors {
    val choice = read(context) ?: return fallback
    return choice.colors ?: automaticColor
  }
}
