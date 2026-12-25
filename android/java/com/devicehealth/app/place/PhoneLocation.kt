package com.devicehealth.app.place

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.devicehealth.app.Trace
import org.signal.core.util.logging.Log
import java.util.Locale
import java.util.concurrent.Executors

/*
 * OURS. Where this phone is, once, for the place sheet.
 *
 * `org.thoughtcrime.securesms.maps.LocationRetriever` is a stub in this tree - the class exists so a
 * ported file compiles, and it never calls back. That is why the ported place picker sat on a blank
 * map forever: no fix ever arrived, so there was no address, no thumbnail and nothing to send.
 *
 * This asks the platform directly: the last known fix when it is recent enough to be the same place,
 * and otherwise one live update, with a timeout so the sheet is never left waiting on a phone that
 * has no signal indoors. The address comes from the platform geocoder, which is offline on many
 * phones; when it has nothing, the sheet still has the point, and a point is what a map app needs.
 */
object PhoneLocation {

  private val TAG = Log.tag(PhoneLocation::class.java)

  /** How old a last-known fix may be and still count as "here". */
  private const val RECENT_MS = 5 * 60 * 1000L

  /** How long to wait for a live fix before answering with nothing. */
  private const val TIMEOUT_MS = 12_000L

  /** One thread for geocoding: the platform call blocks, and the sheet is not worth a thread each. */
  private val io = Executors.newSingleThreadExecutor()

  fun hasPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

  /**
   * One fix, then [onFix] - on the main thread, once. Null when this phone cannot say where it is
   * (no provider, permission refused, or nothing arrived inside [TIMEOUT_MS]).
   */
  @Suppress("MissingPermission")
  fun current(context: Context, onFix: (Location?) -> Unit) {
    if (!hasPermission(context)) {
      Trace.mark("place.no-permission")
      onFix(null)
      return
    }

    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    if (manager == null) {
      onFix(null)
      return
    }

    val provider = when {
      manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
      manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
      else -> null
    }

    val last = try {
      if (provider == null) null else manager.getLastKnownLocation(provider)
    } catch (t: Throwable) {
      Log.w(TAG, "No last known fix", t)
      null
    }

    if (last != null && System.currentTimeMillis() - last.time <= RECENT_MS) {
      Trace.mark("place.last-known")
      onFix(last)
      return
    }

    val handler = Handler(Looper.getMainLooper())
    var answered = false

    lateinit var listener: LocationListener
    val answer: (Location?) -> Unit = { location ->
      if (!answered) {
        answered = true
        handler.removeCallbacksAndMessages(null)
        try {
          manager.removeUpdates(listener)
        } catch (t: Throwable) {
          Log.w(TAG, "Could not stop listening for a fix", t)
        }
        onFix(location ?: last)
      }
    }

    listener = object : LocationListener {
      override fun onLocationChanged(location: Location) {
        Trace.mark("place.fix")
        answer(location)
      }
    }

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        manager.getCurrentLocation(provider ?: LocationManager.NETWORK_PROVIDER, null, context.mainExecutor) { location ->
          answer(location)
        }
      } else {
        manager.requestLocationUpdates(provider ?: LocationManager.NETWORK_PROVIDER, 0L, 0f, listener, Looper.getMainLooper())
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not ask for a fix", t)
      answer(null)
      return
    }

    handler.postDelayed({
      Trace.mark("place.timeout")
      answer(null)
    }, TIMEOUT_MS)
  }

  /** The address of a point, in the phone's language. Null when the platform has none to give. */
  fun addressOf(context: Context, location: Location, then: (String?) -> Unit) {
    val work = Runnable {
      var found: String? = null
      try {
        val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
        @Suppress("DEPRECATION")
        val list: List<Address> = geocoder.getFromLocation(location.latitude, location.longitude, 1) ?: emptyList()
        found = list.firstOrNull()?.let { line ->
          (0..line.maxAddressLineIndex).mapNotNull { line.getAddressLine(it) }.joinToString(", ").takeIf { it.isNotBlank() }
        }
      } catch (t: Throwable) {
        Log.w(TAG, "The platform could not name this point", t)
      }
      val answer = found
      Handler(Looper.getMainLooper()).post { then(answer) }
    }
    io.execute(work)
  }
}
