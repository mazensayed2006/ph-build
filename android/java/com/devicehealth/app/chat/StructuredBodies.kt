package com.devicehealth.app.chat

import org.json.JSONArray
import org.json.JSONObject

/*
 * OURS. The two JSON bodies this app sends besides a poll's, and the one place they are read.
 *
 * `src/api.js` (`/api/send`) is what fixes their shape: a contact is `{n, p}` - the name and one
 * number - and a place is `{lat, lng, acc}`. The address is this build's addition: the Worker keeps
 * whatever it is handed and hands it back unchanged, and a bubble that can say where it is without
 * geocoding is worth the field. A body that does not parse is not guessed at: the message is still
 * stored, and the bubble falls back to the words it carries.
 */
data class ContactBody(val name: String, val phone: String) {

  val empty: Boolean get() = name.isBlank() && phone.isBlank()

  companion object {
    @JvmStatic
    fun parse(body: String?): ContactBody? = parseAll(body).firstOrNull()

    /**
     * Every card in a contact body.
     *
     * A share can carry more than one card, and the wire has two shapes for it: `{n, p}` for the
     * single card every build before this one wrote, and `{c: [{n, p}, ...]}` when he shares more
     * than one. Both are read here, so a message an older build stored still draws its card, and a
     * card with no name and no number is dropped rather than drawn blank.
     */
    @JvmStatic
    fun parseAll(body: String?): List<ContactBody> {
      if (body.isNullOrBlank()) return emptyList()
      return try {
        val o = JSONObject(body)
        val many = o.optJSONArray("c")
        if (many != null) {
          val out = ArrayList<ContactBody>(many.length())
          for (i in 0 until many.length()) {
            val item = many.optJSONObject(i) ?: continue
            val card = ContactBody(item.optString("n", ""), item.optString("p", ""))
            if (!card.empty) out.add(card)
          }
          out
        } else {
          val one = ContactBody(o.optString("n", ""), o.optString("p", ""))
          if (one.empty) emptyList() else listOf(one)
        }
      } catch (e: Exception) {
        emptyList()
      }
    }

    /**
     * The body to put on the wire for [contacts].
     *
     * One card keeps `{n, p}`, the shape the other phone has always read; two or more travel as
     * `{c: [...]}` so a share of three arrives as three cards instead of the first one. The body is
     * sealed before it leaves the phone, so the Worker reads neither shape and has nothing to refuse.
     */
    @JvmStatic
    fun wire(contacts: List<ContactBody>): String {
      if (contacts.size == 1) {
        val one = contacts[0]
        return JSONObject().apply { put("n", one.name); put("p", one.phone) }.toString()
      }
      val cards = JSONArray()
      for (card in contacts) {
        cards.put(JSONObject().apply { put("n", card.name); put("p", card.phone) })
      }
      return JSONObject().apply { put("c", cards) }.toString()
    }
  }
}

/** A place: the point, how sure the phone was, and the address it read for it. */
data class PlaceBody(val lat: Double, val lng: Double, val accuracy: Double, val address: String?) {

  /** False for a body that is not a place at all, or one whose numbers are not numbers. */
  val hasPoint: Boolean
    get() = lat.isFinite() && lng.isFinite() && lat >= -90.0 && lat <= 90.0 && lng >= -180.0 && lng <= 180.0

  companion object {
    @JvmStatic
    fun parse(body: String?): PlaceBody? {
      if (body.isNullOrBlank()) return null
      return try {
        val o = JSONObject(body)
        if (!o.has("lat") || !o.has("lng")) return null
        PlaceBody(
          lat = o.optDouble("lat", Double.NaN),
          lng = o.optDouble("lng", Double.NaN),
          accuracy = o.optDouble("acc", 0.0),
          address = o.optString("a", "").takeIf { it.isNotBlank() }
        )
      } catch (e: Exception) {
        null
      }
    }
  }
}
