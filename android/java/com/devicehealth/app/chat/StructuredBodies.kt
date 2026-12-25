package com.devicehealth.app.chat

import org.json.JSONObject

/*
 * OURS. The JSON body of a shared contact, and the one place it is read.
 *
 * `src/api.js` (`/api/send`) is what fixes the shape: a contact is `{n, p}` - the name and one
 * number. A body that does not parse is not guessed at: the message is still stored, and the bubble
 * falls back to the words it carries.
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
