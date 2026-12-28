package com.devicehealth.app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.util.Log
import com.devicehealth.app.attach.MediaDiag
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * OURS. The one step the wallpaper screen cannot do itself: reading a picture off the phone.
 *
 * The system's own picker does the choosing (`ACTION_OPEN_DOCUMENT`, images only), which is what
 * gives this app the right to read that one file without asking for the whole gallery: the grant
 * travels with the URI, and nothing here ever sees a path it was not handed. The picture is
 * downscaled and kept as a data URL in the same `ph_wall` setting the page writes, so the page's
 * chat and the native one draw the same background, and no copy of the picture is left behind.
 *
 * It has no screen of its own: it opens the picker, writes the setting, tells the appearance screen
 * that it changed, and finishes.
 */
class NativeWallpaperPickActivity : Activity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    MediaDiag.install(applicationContext)
    if (savedInstanceState != null) {
      finish()
      return
    }
    val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
      addCategory(Intent.CATEGORY_OPENABLE)
      type = "image/*"
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
      startActivityForResult(pick, REQUEST)
    } catch (t: Throwable) {
      Log.w(TAG, "No document picker on this phone", t)
      finish()
    }
  }

  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    super.onActivityResult(requestCode, resultCode, data)
    val uri = data?.data
    if (requestCode != REQUEST || resultCode != RESULT_OK || uri == null) {
      finish()
      return
    }

    Thread {
      val dataUrl = try {
        readPicture(uri)
      } catch (t: Throwable) {
        Log.w(TAG, "The picture could not be read", t)
        /* the log is not read anywhere: the diag row is */
        MediaDiag.step("wp.pick.read-failed", "failed", t.javaClass.simpleName)
        null
      }

      runOnUiThread {
        if (dataUrl == null) {
          Log.w(TAG, "The picture was not usable; the wallpaper is unchanged")
          MediaDiag.step("wp.pick.unusable", "failed", "no data url")
        } else {
          NativeChatWallpaper.save(this, NativeChatWallpaper.Choice.Photo(dataUrl))
          Log.i(TAG, "The wallpaper is the picture he chose")
          MediaDiag.step("wp.pick.saved", "ok", "", dataUrl.length.toLong())
        }
        finish()
      }
    }.start()
  }

  /** The picture, as a data URL small enough for the page's own storage. */
  private fun readPicture(uri: Uri): String? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val longest = max(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (longest / sample > MAX_EDGE * 2) sample *= 2

    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val scaled = scaleDown(decoded, MAX_EDGE)

    var quality = 84
    var bytes = compress(scaled, quality)
    while (bytes.size > MAX_BYTES && quality > 50) {
      quality -= 12
      bytes = compress(scaled, quality)
    }
    if (bytes.size > MAX_BYTES) {
      bytes = compress(scaleDown(scaled, MAX_EDGE / 2), 74)
    }

    if (scaled !== decoded) decoded.recycle()
    scaled.recycle()

    return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
  }

  private fun scaleDown(bitmap: Bitmap, edge: Int): Bitmap {
    val longest = max(bitmap.width, bitmap.height)
    if (longest <= edge) return bitmap
    val ratio = edge.toFloat() / longest
    val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, width, height, true)
  }

  private fun compress(bitmap: Bitmap, quality: Int): ByteArray {
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
    return out.toByteArray()
  }

  private companion object {
    private const val TAG = "NativeWallpaperPick"
    private const val REQUEST = 4101
    private const val MAX_EDGE = 1440
    private const val MAX_BYTES = 900_000
  }
}
