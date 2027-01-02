package com.devicehealth.app

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Debug
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE FRAME, DECODED BOTH WAYS, ON A DEVICE (Main, 2/1).
 *
 * `dumpsys meminfo` around a tap could not answer this: two runs on one build with one video gave
 * +25,311 KB and -16,791 KB, so the process total was measuring the collector, not the frame. The
 * question itself is small and deterministic - is a video frame decoded at the clip's own resolution
 * or at the size it is drawn - so it is asked here, where both answers can be held at once.
 *
 * The clip is a one-second 1920x1080 asset. Full-size and scaled decodes of the same frame are taken
 * in the same process, and what is asserted is the bitmap the decoder returned: its width and height,
 * and therefore its bytes (width x height x 4). The native heap is printed beside them as context -
 * it moves with the collector too, so it is not the assertion.
 *
 * THIS IS THE EVIDENCE FOR THE MEDIA FIX: ThumbnailView and the media grid ask for a scaled frame now
 * (getScaledFrameAtTime), and this proves the platform honours that call with a bitmap that is smaller
 * than the full one by the ratio asked for.
 */
class MediaFrameDecodeTest {

  private fun clip(): File {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    /* THE TEST'S OWN ASSETS, NOT THE APP'S (first device run, 2/1). `targetContext.assets` is the
       app under test, and this clip lives in the androidTest apk, so the first run on the emulator
       died with FileNotFoundException: frame-test.mp4 before it decoded anything. A 1 MB test clip
       has no business in the shipping apk; it is read from the apk that carries it. */
    val testAssets = instrumentation.context.assets
    val out = File(instrumentation.targetContext.cacheDir, "frame-test.mp4")
    if (!out.exists() || out.length() == 0L) {
      testAssets.open("frame-test.mp4").use { input -> out.outputStream().use { input.copyTo(it) } }
    }
    return out
  }

  private fun heapKb(): Long = Debug.getNativeHeapAllocatedSize() / 1024L

  @Test
  fun a_scaled_frame_is_smaller_than_the_full_one_by_the_ratio_asked_for() {
    val file = clip()
    val retriever = MediaMetadataRetriever()
    var full: Bitmap? = null
    var scaled: Bitmap? = null
    try {
      retriever.setDataSource(file.absolutePath)

      val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
      val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
      assertEquals("the clip's own width is read from the file", 1920, w)
      assertEquals("the clip's own height is read from the file", 1080, h)

      val beforeFull = heapKb()
      full = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
      val afterFull = heapKb()
      assertTrue("a full-size frame is decoded", full != null)

      val beforeScaled = heapKb()
      scaled = retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
      val afterScaled = heapKb()
      assertTrue("a scaled frame is decoded", scaled != null)

      val fullBytes = full!!.width.toLong() * full!!.height.toLong() * 4L
      val scaledBytes = scaled!!.width.toLong() * scaled!!.height.toLong() * 4L
      println("FRAME full=${full!!.width}x${full!!.height} bytes=$fullBytes nativeKbDelta=${afterFull - beforeFull}")
      println("FRAME scaled=${scaled!!.width}x${scaled!!.height} bytes=$scaledBytes nativeKbDelta=${afterScaled - beforeScaled}")
      println("FRAME ratio=${fullBytes.toDouble() / scaledBytes.toDouble()}")

      /* THE ASSERTION IS THE BITMAP, NOT THE HEAP. A frame asked for at 480x270 has to come back at
         that size; anything else means the platform ignored the request and the call sites changed
         nothing. The bytes follow from the dimensions. */
      assertTrue(
        "the scaled frame must be at most the size asked for, not the clip's own ${full!!.width}x${full!!.height}",
        scaled!!.width <= 480 && scaled!!.height <= 270
      )
      assertTrue(
        "and it must be materially smaller: full $fullBytes bytes vs scaled $scaledBytes",
        fullBytes >= scaledBytes * 4
      )
    } finally {
      full?.recycle()
      scaled?.recycle()
      try { retriever.release() } catch (t: Throwable) { }
    }
  }
}
