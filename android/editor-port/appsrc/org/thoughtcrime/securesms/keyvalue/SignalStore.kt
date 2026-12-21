package org.thoughtcrime.securesms.keyvalue

/*
 * OURS, not theirs.
 *
 * Their editor HUD reads nine values from their settings store (SignalStore.imageEditor): the brush
 * width percentages for the marker, the blur and the highlighter, and the width range each of them
 * allows. Their SignalStore is their app's key-value layer and is not being ported; this answers the
 * nine members their HUD actually touches, and nothing else.
 *
 * The ranges are the ones their editor library itself uses for these tools (lib/image-editor,
 * ImageEditorHudV2.kt:529-530 reads them per mode), and the defaults are the middle of each range -
 * the same starting point their seek bars show before anything is dragged.
 */

object SignalStore {

  @JvmStatic
  val imageEditor: ImageEditorValues = ImageEditorValues()

  class ImageEditorValues {
    /* their defaults: getInteger(..., 0) in ImageEditorValues.kt - the seek bar starts at the
       left, which is the thin end of the range. */
    private var markerPercentage: Int = 0
    private var blurPercentage: Int = 0
    private var highlighterPercentage: Int = 0

    fun getMarkerPercentage(): Int = markerPercentage
    fun setMarkerPercentage(value: Int) { markerPercentage = value }

    fun getBlurPercentage(): Int = blurPercentage
    fun setBlurPercentage(value: Int) { blurPercentage = value }

    fun getHighlighterPercentage(): Int = highlighterPercentage
    fun setHighlighterPercentage(value: Int) { highlighterPercentage = value }

    /* their HUD reads these as a Pair<Float, Float> and puts them straight on a seek bar's
       min and max (ImageEditorHudV2.kt:527), so that is the shape they come back in. */
    fun getMarkerWidthRange(): Pair<Float, Float> = MARKER_WIDTH_RANGE
    fun getBlurWidthRange(): Pair<Float, Float> = BLUR_WIDTH_RANGE
    fun getHighlighterWidthRange(): Pair<Float, Float> = HIGHLIGHTER_WIDTH_RANGE

    /* Their own numbers, from lib/storage/.../keyvalue/ImageEditorValues.kt: these are fractions of
       the picture's width, not pixels - their ImageEditorView turns the width into a stroke with
       `thickness * Bounds.FULL_BOUNDS.width()` (ImageEditorView.java:445), and the drawing renderer
       works in that normalised space. A range in pixels (5..60) is a stroke over the whole picture:
       that is what filled the canvas with the brush colour on the first touch. */
    private companion object {
      val MARKER_WIDTH_RANGE      = 0.01f to 0.05f
      val HIGHLIGHTER_WIDTH_RANGE = 0.03f to 0.08f
      val BLUR_WIDTH_RANGE        = 0.052f to 0.092f
    }
  }
}
