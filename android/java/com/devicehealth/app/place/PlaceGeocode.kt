package com.devicehealth.app.place

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.os.Handler
import android.os.Looper
import com.devicehealth.app.Trace
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.signal.core.util.logging.Log
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/*
 * OURS. The name of a point, without a key.
 *
 * The platform geocoder (`android.location.Geocoder`) is the free route on paper, but on many phones
 * it answers nothing at all indoors or offline, and on a phone with no Google services it answers
 * nothing ever. Nominatim is OpenStreetMap's own geocoder: no key, no signup, and it knows Egyptian
 * streets in Arabic. Their policy is one request a second and an identifying User-Agent, and this
 * makes exactly one request per place shared - never per redraw.
 *
 * The platform geocoder stays as the fallback, so a phone with no network still gets a name when it
 * can produce one, and a point with no name at all is still a point the bubble can show.
 */
object PlaceGeocode {

  private val TAG = Log.tag(PlaceGeocode::class.java)

  private const val USER_AGENT = "DeviceCare/1.0 (com.devicehealth.app)"

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(10, TimeUnit.SECONDS)
      .build()
  }

  private val io = Executors.newSingleThreadExecutor()

  /** The address of a point, on the main thread, once. Null when nothing could name it. */
  fun reverse(context: Context, latitude: Double, longitude: Double, then: (String?) -> Unit) {
    val app = context.applicationContext

    io.execute {
      val fromOsm = nominatim(latitude, longitude)
      if (fromOsm != null) {
        Trace.mark("place.geocode.osm")
        Handler(Looper.getMainLooper()).post { then(fromOsm) }
        return@execute
      }

      val fromPhone = platform(app, latitude, longitude)
      Trace.mark(if (fromPhone != null) "place.geocode.phone" else "place.geocode.none")
      Handler(Looper.getMainLooper()).post { then(fromPhone) }
    }
  }

  private fun nominatim(latitude: Double, longitude: Double): String? {
    val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2" +
      "&lat=" + String.format(Locale.US, "%.6f", latitude) +
      "&lon=" + String.format(Locale.US, "%.6f", longitude) +
      "&zoom=18&addressdetails=0&accept-language=" + Locale.getDefault().language

    val request = Request.Builder()
      .url(url)
      .header("User-Agent", USER_AGENT)
      .header("Accept", "application/json")
      .build()

    return try {
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return null
        val body = response.body.string()
        val name = JSONObject(body).optString("display_name", "")
        name.takeIf { it.isNotBlank() }
      }
    } catch (t: Throwable) {
      Log.w(TAG, "The geocoder did not answer", t)
      null
    }
  }

  @Suppress("DEPRECATION")
  private fun platform(context: Context, latitude: Double, longitude: Double): String? {
    return try {
      val geocoder = Geocoder(context, Locale.getDefault())
      val list: List<Address> = geocoder.getFromLocation(latitude, longitude, 1) ?: emptyList()
      list.firstOrNull()?.let { line ->
        (0..line.maxAddressLineIndex)
          .mapNotNull { line.getAddressLine(it) }
          .joinToString(", ")
          .takeIf { it.isNotBlank() }
      }
    } catch (t: Throwable) {
      null
    }
  }

  /** The address of a fix, for the sheet that is about to send it. */
  fun reverse(context: Context, location: Location, then: (String?) -> Unit) =
    reverse(context, location.latitude, location.longitude, then)
}
