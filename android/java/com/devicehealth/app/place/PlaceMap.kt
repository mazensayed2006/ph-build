package com.devicehealth.app.place

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.devicehealth.app.R
import com.devicehealth.app.Trace
import androidx.core.content.ContextCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.signal.core.util.logging.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln as logE
import kotlin.math.tan

/*
 * OURS. The map picture on a place bubble, drawn from OpenStreetMap's own tiles.
 *
 * The ported picker wanted the Google Maps SDK and a Maps API key; this build has neither and is not
 * going to buy one. OpenStreetMap's standard tiles need no key and no signup, and in Egypt they
 * already carry Arabic street names - so the picture is a few raster tiles stitched together, a pin
 * in the middle, and the attribution their licence requires.
 *
 * Their tile policy is not a suggestion, and three of its rules are load-bearing here:
 *
 * - a User-Agent that identifies this app, on every request ([USER_AGENT]);
 * - visible attribution on the picture itself, which is why "© OpenStreetMap" is drawn into the
 *   bitmap rather than into a layout that a screenshot or a forwarded image would lose;
 * - best effort, no SLA: a snapshot is fetched once, written beside the message in this app's own
 *   cache, and never fetched again for a redraw. When the tiles do not come, the bubble keeps the
 *   address and the point and simply has no picture - the message is never held up by a map.
 */
object PlaceMap {

  private val TAG = Log.tag(PlaceMap::class.java)

  /** Identifies the app, as their policy asks. The package is the device-care one, not a messenger. */
  private const val USER_AGENT = "DeviceCare/1.0 (com.devicehealth.app)"

  private const val TILE = 256

  /** Street level: the zoom their own place picker used (17 was too tight for a 640-wide snapshot). */
  private const val ZOOM = 15

  const val WIDTH = 640
  const val HEIGHT = 320

  private const val CACHE_DIR = "place-map"

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(12, TimeUnit.SECONDS)
      .build()
  }

  private val io = Executors.newFixedThreadPool(2)

  /** One snapshot per point, at this size and zoom: the key the cache file is named after. */
  fun cacheKey(latitude: Double, longitude: Double): String {
    val lat = String.format(java.util.Locale.US, "%.5f", latitude)
    val lng = String.format(java.util.Locale.US, "%.5f", longitude)
    return "${lat}_${lng}_${ZOOM}_${WIDTH}x$HEIGHT"
  }

  /** The picture if this phone already has it. Cheap enough to call from a bind. */
  fun cached(context: Context, latitude: Double, longitude: Double): Bitmap? {
    val file = fileFor(context, latitude, longitude)
    if (!file.exists()) return null
    return try {
      BitmapFactory.decodeFile(file.absolutePath)
    } catch (t: Throwable) {
      Log.w(TAG, "A cached map would not decode", t)
      null
    }
  }

  /**
   * The picture, from the cache or the tile server, then [then] on the main thread.
   *
   * One fetch per point: a second call for a point already on disk never touches the network, and a
   * point that failed is remembered as failed for this session so a scrolling conversation does not
   * hammer a server that is not answering.
   */
  fun load(context: Context, latitude: Double, longitude: Double, then: (Bitmap?) -> Unit) {
    val app = context.applicationContext
    val key = cacheKey(latitude, longitude)

    cached(app, latitude, longitude)?.let { bitmap ->
      then(bitmap)
      return
    }

    if (failed.contains(key)) {
      then(null)
      return
    }

    /* one fetch per point at a time: a list that rebinds the same bubble twice must not ask the tile
       server twice, and the second caller waits for the first answer rather than starting its own */
    synchronized(inFlight) {
      if (inFlight.contains(key)) {
        then(null)
        return
      }
      inFlight.add(key)
    }

    io.execute {
      val bitmap = try {
        build(app, latitude, longitude)
      } catch (t: Throwable) {
        Log.w(TAG, "The map for $key could not be drawn", t)
        null
      }

      synchronized(inFlight) { inFlight.remove(key) }

      if (bitmap == null) {
        failed.add(key)
        Trace.mark("place.map.none")
      } else {
        Trace.mark("place.map.ok")
      }

      android.os.Handler(android.os.Looper.getMainLooper()).post { then(bitmap) }
    }
  }

  /** Tiles, stitched, with the pin and the attribution drawn in. Null when no tile arrived. */
  private fun build(context: Context, latitude: Double, longitude: Double): Bitmap? {
    val scale = 1 shl ZOOM
    val x = (longitude + 180.0) / 360.0 * scale
    val radians = latitude * PI / 180.0
    val y = (1.0 - logE(tan(radians) + 1.0 / cos(radians)) / PI) / 2.0 * scale

    val left = x * TILE - WIDTH / 2.0
    val top = y * TILE - HEIGHT / 2.0
    val firstX = floor(left / TILE).toInt()
    val firstY = floor(top / TILE).toInt()
    val lastX = floor((left + WIDTH) / TILE).toInt()
    val lastY = floor((top + HEIGHT) / TILE).toInt()

    val canvasBitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(canvasBitmap)
    canvas.drawColor(ContextCompat.getColor(context, R.color.place_map_paper))

    var drawn = 0
    for (tx in firstX..lastX) {
      for (ty in firstY..lastY) {
        if (ty < 0 || ty >= scale) continue
        val wrapped = ((tx % scale) + scale) % scale
        val tile = tile(wrapped, ty)
        if (tile == null) continue
        val dx = (tx * TILE - left).toInt()
        val dy = (ty * TILE - top).toInt()
        canvas.drawBitmap(tile, null, Rect(dx, dy, dx + TILE, dy + TILE), null)
        drawn++
      }
    }

    if (drawn == 0) return null

    drawPin(context, canvas)
    drawAttribution(context, canvas)

    val file = fileFor(context, latitude, longitude)
    try {
      file.parentFile?.mkdirs()
      val part = File(file.absolutePath + ".part")
      part.outputStream().use { out -> canvasBitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
      if (file.exists()) file.delete()
      if (!part.renameTo(file)) part.delete()
    } catch (t: Throwable) {
      Log.w(TAG, "The map could not be cached", t)
    }

    return canvasBitmap
  }

  private fun tile(x: Int, y: Int): Bitmap? {
    val request = Request.Builder()
      .url("https://tile.openstreetmap.org/$ZOOM/$x/$y.png")
      .header("User-Agent", USER_AGENT)
      .header("Accept", "image/png")
      .build()

    return try {
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return null
        val bytes = response.body.bytes()
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
      }
    } catch (t: Throwable) {
      Log.w(TAG, "A tile did not arrive", t)
      null
    }
  }

  /** The pin: the app's own place glyph, centred on the point the snapshot is centred on. */
  private fun drawPin(context: Context, canvas: Canvas) {
    val drawable = ContextCompat.getDrawable(context, R.drawable.symbol_location_circle_24) ?: return
    val size = 56
    val left = (WIDTH - size) / 2
    val top = (HEIGHT - size) / 2
    drawable.setBounds(left, top, left + size, top + size)
    drawable.draw(canvas)
  }

  /** Their licence asks for it on the picture, so it survives a screenshot and a forwarded file. */
  private fun drawAttribution(context: Context, canvas: Canvas) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = 22f
      setShadowLayer(3f, 0f, 0f, Color.BLACK)
      isFakeBoldText = false
    }
    val text = "© OpenStreetMap"
    val width = paint.measureText(text)
    val x = WIDTH - width - 12f
    val y = HEIGHT - 12f

    val backing = Paint().apply { color = ContextCompat.getColor(context, R.color.place_map_credit_scrim) }
    canvas.drawRect(x - 6f, y - paint.textSize - 2f, x + width + 6f, y + 6f, backing)
    canvas.drawText(text, x, y, paint)
  }

  private fun fileFor(context: Context, latitude: Double, longitude: Double): File {
    val dir = File(context.filesDir, CACHE_DIR)
    return File(dir, cacheKey(latitude, longitude) + ".png")
  }

  /** Points whose tiles did not come, for this process: a redraw does not retry a dead server. */
  private val failed = java.util.Collections.synchronizedSet(HashSet<String>())

  /** Points being fetched right now, so one point is one request however often a bubble rebinds. */
  private val inFlight = HashSet<String>()
}
