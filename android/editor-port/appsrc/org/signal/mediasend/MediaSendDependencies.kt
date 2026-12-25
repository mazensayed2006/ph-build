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
import androidx.media3.exoplayer.ExoPlayer
import org.signal.core.util.contentproviders.BlobProvider
import org.thoughtcrime.securesms.video.interfaces.MediaInputFactory
import org.signal.mediasend.preupload.PreUploadRepository
import org.signal.video.exo.ExoPlayerPool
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

  /**
   * Their dependency seam, verbatim: the app module supplies these and the module reads them. Only
   * the type is needed here, so the provider in the app module has something to implement.
   */
  interface Provider {
    fun provideMediaSendRepository(): MediaSendRepository
    fun providePreUploadRepository(): PreUploadRepository
    fun provideQrRepository(): MediaSendQrRepository
    fun provideExoPlayerPool(): ExoPlayerPool<ExoPlayer>
    fun provideBlobs(): BlobProvider
    fun provideMediaInputFactory(): MediaInputFactory
  }

  val mediaSendRepository: OurMediaSendDefaults = OurMediaSendDefaults

  /* their player pool, theirs and unmodified (lib/video exo/ExoPlayerPool.kt): the trim bar and the
     video page take a player from it rather than building one per view */
  val exoPlayerPool: OurExoPlayerPool by lazy { OurExoPlayerPool() }

  /*
   * OURS: their app module supplies the MediaInputFactory. Nothing in this build transcodes, so this
   * only has to answer honestly if their code ever asks for a source: an extractor over the Uri.
   */
  val mediaInputFactory: org.thoughtcrime.securesms.video.interfaces.MediaInputFactory by lazy { OurMediaInputFactory }

  /** The handful of answers their screen takes from their repository. Ours, and constant. */
  object OurMediaSendDefaults {
    val sentMediaQuality: SentMediaQuality = SentMediaQuality.STANDARD

    val brushWidths: BrushWidths = BrushWidths()

    val storyMaxVideoDuration: Duration = 30.seconds

    fun getMediaConstraints(quality: SentMediaQuality = SentMediaQuality.STANDARD): MediaConstraints =
      if (quality == SentMediaQuality.HIGH) HighConstraints else StandardConstraints

    fun getVideoTranscodingTiers(quality: SentMediaQuality): List<TranscodingConfig.QualityTier> = emptyList()

    /* their repository reports whether this build can transcode; ours cannot yet, so a clip is sent
       as it was recorded rather than promising a conversion that would not happen */
    fun isVideoTranscodeAvailable(): Boolean = false

    /* their two levels: the standard picture is 1600 px on the long edge, the high one 4096. The
       numbers are their own MediaConfig LEVEL_1 and LEVEL_3 (PushMediaConstraints holds the same
       table), and nothing here transcodes, so the video settings are empty. */
    private object StandardConstraints : MediaConstraints {
      override fun getImageMaxWidth(): Int = 1600
      override fun getImageMaxHeight(): Int = 1600
      override fun getImageMaxSize(): Int = 1 * 1024 * 1024
      override fun getImageDimensionTargets(): IntArray = intArrayOf(1600, 1024, 768, 512)
      override fun getImageCompressionQualitySetting(): Int = 70
      override fun getVideoTranscodingSettings(): List<TranscodingConfig.QualityTier> = emptyList()
    }

    private object HighConstraints : MediaConstraints {
      override fun getImageMaxWidth(): Int = 4096
      override fun getImageMaxHeight(): Int = 4096
      override fun getImageMaxSize(): Int = 3 * 1024 * 1024
      override fun getImageDimensionTargets(): IntArray = intArrayOf(4096, 3072, 2048, 1600, 1024, 768, 512)
      override fun getImageCompressionQualitySetting(): Int = 75
      override fun getVideoTranscodingSettings(): List<TranscodingConfig.QualityTier> = emptyList()
    }
  }
}
