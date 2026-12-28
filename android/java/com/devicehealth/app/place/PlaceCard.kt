package com.devicehealth.app.place

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.devicehealth.app.R
import com.devicehealth.app.Trace
import com.devicehealth.app.chat.PlaceBody
import org.signal.core.util.logging.Log
import java.util.Locale

/*
 * OURS. How a place is written down, and how it opens.
 *
 * The bubble shows the address the sender's phone read, and under it the point itself, which is the
 * part that is true even when a geocoder had nothing to say. Tapping it hands the point to whichever
 * map app the phone has: `geo:` is the platform's own scheme and every map app answers it, and the
 * web form is the fallback for a phone with no map app at all. Nothing here talks to a server, and
 * no map imagery is drawn - this build has no Maps SDK and no key, which is the one thing a location
 * message cannot have and does not need.
 */
object PlaceCard {

  private val TAG = Log.tag(PlaceCard::class.java)

  /** `28.10991, 30.75031` - five decimals is about a metre, and the same digits on both phones. */
  fun coordinatesText(latitude: Double, longitude: Double): String =
    String.format(Locale.US, "%.5f, %.5f", latitude, longitude)

  /** The address when there is one, and a neutral word for a point nobody could name. */
  fun title(context: Context, place: PlaceBody): String =
    place.address?.takeIf { it.isNotBlank() } ?: context.getString(R.string.place_share_unknown_address)

  fun subtitle(place: PlaceBody): String = coordinatesText(place.lat, place.lng)

  /**
   * Hands the point to a map app. `geo:` first, because it opens the installed app on the pin rather
   * than a browser; the web form is what is left when no app answers.
   */
  fun open(context: Context, place: PlaceBody) {
    val label = place.address?.let { Uri.encode(it) }
    val geo = "geo:${place.lat},${place.lng}" + if (label != null) "?q=${place.lat},${place.lng}($label)" else "?q=${place.lat},${place.lng}"

    Trace.mark("place.open")

    try {
      context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(geo)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      return
    } catch (e: ActivityNotFoundException) {
      Log.w(TAG, "No map app answered geo:, falling back to the web form", e)
    } catch (t: Throwable) {
      Log.w(TAG, "geo: could not be opened", t)
    }

    /* OpenStreetMap's own page, the same map the bubble's picture is drawn from: this build has no
       Google key and no Google account, and a phone with no map app should not need one */
    val web = "https://www.openstreetmap.org/?mlat=${place.lat}&mlon=${place.lng}#map=17/${place.lat}/${place.lng}"
    try {
      context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (t: Throwable) {
      Trace.mark("place.open.failed")
      Log.w(TAG, "No app could open this place", t)
    }
  }
}
