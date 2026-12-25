package com.devicehealth.app.chat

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
    fun parse(body: String?): ContactBody? {
      if (body.isNullOrBlank()) return null
      return try {
        val o = JSONObject(body)
        ContactBody(name = o.optString("n", ""), phone = o.optString("p", ""))
      } catch (e: Exception) {
        null
      }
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
