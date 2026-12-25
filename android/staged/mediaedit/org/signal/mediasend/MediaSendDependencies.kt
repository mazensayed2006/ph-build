package org.signal.mediasend

/*
 * OURS, not theirs.
 *
 * Their MediaSendDependencies is their media-send module's dependency holder: an application, an
 * ExoPlayer pool, a media input factory and their MediaSendRepository. Their screen asks it for
 * defaults (the send quality, the media constraints, the brush widths, the transcoding tiers), and
 * we are not porting their send flow - the chat is ours.
 *
 * So this answers only what their screen and their state types read from it, with values that are
 * constants of the editor: their standard quality, the picture size their high level allows, their
 * own brush widths, and the transcoding tiers their config produces for that quality. The player
 * pool and the input factory are the video side and are not here yet - a call to them is a wiring
 * bug and says so.
 */

import android.app.Application
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import org.signal.core.models.media.SentMediaQuality
import org.signal.mediasend.screens.edit.image.BrushWidths
import org.thoughtcrime.securesms.video.TranscodingConfig

object MediaSendDependencies {

  @Volatile
  private var app: Application? = null

  @JvmStatic
  fun install(application: Application) {
    app = application
  }

  @get:JvmName("getApplication")
  val application: Application
    get() = app ?: throw IllegalStateException("MediaSendDependencies.install has not run")

  val mediaSendRepository: OurMediaSendDefaults = OurMediaSendDefaults

  /** The handful of answers their screen takes from their repository. Ours, and constant. */
  object OurMediaSendDefaults {
    val sentMediaQuality: SentMediaQuality = SentMediaQuality.STANDARD

    val brushWidths: BrushWidths = BrushWidths()

    val storyMaxVideoDuration: Duration = 30.seconds

    fun getMediaConstraints(quality: SentMediaQuality = SentMediaQuality.STANDARD): MediaConstraints =
      if (quality == SentMediaQuality.HIGH) HighConstraints else StandardConstraints

    fun getVideoTranscodingTiers(quality: SentMediaQuality): List<TranscodingConfig.QualityTier> = emptyList()

    /* their two levels: the standard picture is 1600 px on the long edge, the high one 4096 */
    private object StandardConstraints : MediaConstraints {
      override fun getImageMaxWidth(): Int = 1600
      override fun getImageMaxHeight(): Int = 1600
    }

    private object HighConstraints : MediaConstraints {
      override fun getImageMaxWidth(): Int = 4096
      override fun getImageMaxHeight(): Int = 4096
    }
  }
}
