package com.devicehealth.app.chat

import android.content.Context
import java.util.Date

/*
 * OURS. One clock format for every time the app prints itself.
 *
 * The times inside the conversation come from the ported Signal code, which asks the platform how
 * this phone wants the hour written - so they read "9:40 AM", or "٩:٤٠ ص" in Arabic. The lines this
 * app draws itself did not ask: they used `SimpleDateFormat("HH:mm")`, which is 24-hour in every
 * language, and that is the one field he noticed ("last seen 18:41" beside "9:40 AM").
 *
 * `DateFormat.getTimeFormat` is the platform's own answer for this phone and this locale: 12-hour
 * with ص/م when that is how the device is set, 24-hour when it is not. Nothing here decides; it asks.
 */
object Clock {

  @JvmStatic
  fun hm(context: Context?, at: Long): String {
    if (at <= 0L) return ""
    val c = context ?: return ""
    return try {
      android.text.format.DateFormat.getTimeFormat(c).format(Date(at))
    } catch (t: Throwable) {
      android.text.format.DateFormat.getTimeFormat(c).format(Date(at))
    }
  }
}
