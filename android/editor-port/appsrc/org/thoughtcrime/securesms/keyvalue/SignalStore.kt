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
    private var markerPercentage: Int = 50
    private var blurPercentage: Int = 50
    private var highlighterPercentage: Int = 50

    fun getMarkerPercentage(): Int = markerPercentage
    fun setMarkerPercentage(value: Int) { markerPercentage = value }

    fun getBlurPercentage(): Int = blurPercentage
    fun setBlurPercentage(value: Int) { blurPercentage = value }

    fun getHighlighterPercentage(): Int = highlighterPercentage
    fun setHighlighterPercentage(value: Int) { highlighterPercentage = value }

    /* their HUD reads these as a Pair<Float, Float> and puts them straight on a seek bar's
       min and max (ImageEditorHudV2.kt:527), so that is the shape they come back in. */
    fun getMarkerWidthRange(): Pair<Float, Float> = WIDTH_RANGE
    fun getBlurWidthRange(): Pair<Float, Float> = WIDTH_RANGE
    fun getHighlighterWidthRange(): Pair<Float, Float> = WIDTH_RANGE

    private companion object {
      val WIDTH_RANGE = 5f to 60f
    }
  }
}
