package org.thoughtcrime.securesms.video

/*
 * OURS, not theirs - a reduced form of their lib/video TranscodingQuality.kt.
 *
 * Their file answers for a transcoder: a codec, a resolution, a video and an audio bitrate, a cap
 * against the source. Our app does not carry their transcoder (MediaSendDependencies.isVideoTranscodeAvailable
 * is false and the tiers are empty), so nothing here is ever used to encode. The one thing their UI asks
 * for is the upload size it can promise for a trim, and that is the arithmetic below, kept exactly as
 * their file computes it: total bit rate from the tier's video and audio bit rates, times the duration.
 */

import org.thoughtcrime.securesms.video.TranscodingConfig.QualityTier
import org.thoughtcrime.securesms.video.TranscodingConfig.getQualityTier
import org.thoughtcrime.securesms.video.SourceVideoLimits
import org.thoughtcrime.securesms.video.videoconverter.utils.VideoConstants
import kotlin.time.Duration.Companion.milliseconds

class TranscodingQuality private constructor(
  val targetVideoBitRate: Int,
  val targetAudioBitRate: Int,
  private val durationMs: Long
) {
  companion object {
    /**
     * The bit rate a file already carries, from its size and duration. Nothing is chosen here - the
     * source video's own rate is what the reader reports, and that is what the transcoder would have
     * to match.
     */
    @JvmStatic
    fun bitRate(sizeBytes: Long, durationMs: Long): Int {
      if (durationMs <= 0L || sizeBytes <= 0L) return 0
      return ((sizeBytes * 8) / (durationMs / 1000.0)).toInt()
    }

    /**
     * Their testing entry point: the caller states the rates it wants, nothing is chosen. The codec
     * and the short edge are part of their signature and of nothing this reduced form carries - this
     * app has no transcoder, so the two rates are the whole of a quality here.
     */
    @JvmStatic
    fun createManuallyForTesting(
      @Suppress("UNUSED_PARAMETER") codec: String,
      @Suppress("UNUSED_PARAMETER") shortEdge: Int,
      videoBitRate: Int,
      audioBitRate: Int,
      durationMs: Long
    ): TranscodingQuality {
      return TranscodingQuality(videoBitRate, audioBitRate, durationMs)
    }

    @JvmStatic
    fun createFromQualityTiers(transcodingConfig: List<QualityTier>, durationMs: Long): TranscodingQuality {
      val config = getQualityTier(transcodingConfig, durationMs.milliseconds)
      return TranscodingQuality(
        targetVideoBitRate = (config.videoBitrateMbps * VideoConstants.MB).toInt(),
        targetAudioBitRate = config.audioBitrateKbps * VideoConstants.KB,
        durationMs = durationMs
      )
    }
  }

  /**
   * The same quality, no higher than what the source can actually give. Their file caps resolution
   * and both rates; this reduced form carries no codec or short edge, so the two rates are what can
   * be capped - and nothing here encodes, because this app has no transcoder.
   */
  fun cappedTo(limits: SourceVideoLimits): TranscodingQuality {
    val video = limits.videoBitRate?.let { minOf(targetVideoBitRate, it) } ?: targetVideoBitRate
    val audio = limits.audioBitRate?.let { minOf(targetAudioBitRate, it) } ?: targetAudioBitRate
    return TranscodingQuality(video, audio, durationMs)
  }

  val targetTotalBitRate = targetVideoBitRate + targetAudioBitRate
  val byteCountEstimate = ((targetTotalBitRate / 8f) * (durationMs / 1000f)).toInt()
}
