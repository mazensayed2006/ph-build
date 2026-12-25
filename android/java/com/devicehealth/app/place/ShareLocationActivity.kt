package com.devicehealth.app.place

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.devicehealth.app.R
import com.devicehealth.app.Trace

/*
 * OURS. The composer's location button: one place, read off this phone, sent as a message.
 *
 * The ported flow opened Signal's place picker, which needs the Google Maps SDK and a Maps API key.
 * This build has neither (the stand-ins in `android/java/com/google/android/gms/maps` draw nothing
 * and `SignalMapView.snapshot` cannot produce the thumbnail the picker needs), so tapping the button
 * opened a blank map and nothing was ever sent. What a location message needs is a point and a name,
 * and both come from the platform: [PhoneLocation] for the fix, the geocoder for the name.
 *
 * The result is one intent: `lat`, `lng`, `acc` and `a` (the address, when the phone could name it).
 * `ConversationFragment` sends it through `ComposerSend.sendLocation`, which writes the row and posts
 * the Worker's `location` kind - the same body shape `src/api.js` validates.
 */
class ShareLocationActivity : AppCompatActivity() {

  companion object {
    const val EXTRA_LAT = "lat"
    const val EXTRA_LNG = "lng"
    const val EXTRA_ACCURACY = "acc"
    const val EXTRA_ADDRESS = "a"

    fun intent(context: Context): Intent = Intent(context, ShareLocationActivity::class.java)

    fun latitudeOf(data: Intent?): Double? = data?.let { if (it.hasExtra(EXTRA_LAT)) it.getDoubleExtra(EXTRA_LAT, Double.NaN) else null }?.takeIf { it.isFinite() }
    fun longitudeOf(data: Intent?): Double? = data?.let { if (it.hasExtra(EXTRA_LNG)) it.getDoubleExtra(EXTRA_LNG, Double.NaN) else null }?.takeIf { it.isFinite() }
    fun accuracyOf(data: Intent?): Float = data?.getFloatExtra(EXTRA_ACCURACY, 0f) ?: 0f
    fun addressOf(data: Intent?): String? = data?.getStringExtra(EXTRA_ADDRESS)
  }

  private lateinit var addressView: TextView
  private lateinit var coordinatesView: TextView
  private lateinit var sendButton: Button

  private var fix: Location? = null
  private var address: String? = null

  private val askPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
    if (granted.values.any { it }) {
      resolve()
    } else {
      unavailable(getString(R.string.place_share_permission))
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_share_location)

    addressView = findViewById(R.id.place_address)
    coordinatesView = findViewById(R.id.place_coordinates)
    sendButton = findViewById(R.id.place_send)

    sendButton.setOnClickListener { finishWithPlace() }
    findViewById<View>(R.id.place_cancel).setOnClickListener { finish() }

    Trace.mark("place.sheet")

    if (PhoneLocation.hasPermission(this)) {
      resolve()
    } else {
      askPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
  }

  private fun resolve() {
    addressView.setText(R.string.place_share_locating)
    coordinatesView.text = ""

    PhoneLocation.current(this) { location ->
      if (isFinishing) return@current
      if (location == null) {
        unavailable(getString(R.string.place_share_unavailable))
        return@current
      }

      fix = location
      coordinatesView.text = PlaceCard.coordinatesText(location.latitude, location.longitude)
      sendButton.isEnabled = true

      /* one geocode per share, never per redraw: the answer travels with the message */
      PlaceGeocode.reverse(this, location) { name ->
        if (isFinishing) return@addressOf
        address = name
        addressView.text = name ?: getString(R.string.place_share_unknown_address)
      }
    }
  }

  private fun unavailable(message: String) {
    addressView.text = message
    coordinatesView.text = ""
    sendButton.isEnabled = false
  }

  private fun finishWithPlace() {
    val location = fix ?: return
    Trace.mark("place.send")
    setResult(
      Activity.RESULT_OK,
      Intent().apply {
        putExtra(EXTRA_LAT, location.latitude)
        putExtra(EXTRA_LNG, location.longitude)
        putExtra(EXTRA_ACCURACY, location.accuracy)
        if (!address.isNullOrBlank()) putExtra(EXTRA_ADDRESS, address)
      }
    )
    finish()
  }
}
