package org.thoughtcrime.securesms.video

/*
 * OURS, not theirs - a reduced form of their lib/video TranscodingQuality.kt.
 *
 * Their file answers for a transcoder: a codec, a resolution, a video and an audio bitrate, a cap
 * against the source. Our app carries their transcoder only so that the build has it; MediaSendDependencies.isVideoTranscodeAvailable
 * is false and the tiers are empty, so nothing here is ever used to encode. The one thing their UI asks
 * for is the upload size it can promise for a trim, and that is the arithmetic below, kept exactly as
 * their file computes it: total bit rate from the tier's video and audio bit rates, times the duration.
 *
 * The codec, the resolution, `bitRate`, `cappedTo` and `createManuallyForTesting` are here because
 * StreamingTranscoder - which the build compiles, even though nothing reaches it - calls all of them.
 */

import org.thoughtcrime.securesms.video.TranscodingConfig.QualityTier
import org.thoughtcrime.securesms.video.TranscodingConfig.getQualityTier
import org.thoughtcrime.securesms.video.videoconverter.MediaConverter
import org.thoughtcrime.securesms.video.videoconverter.utils.VideoConstants
import kotlin.time.Duration.Companion.milliseconds

class TranscodingQuality private constructor(
  val codec: String,
  val outputResolution: Int,
  val targetVideoBitRate: Int,
  val targetAudioBitRate: Int,
  private val durationMs: Long
) {
  companion object {
    @JvmStatic
    fun createFromQualityTiers(transcodingConfig: List<QualityTier>, durationMs: Long): TranscodingQuality {
      val config = getQualityTier(transcodingConfig, durationMs.milliseconds)
      return TranscodingQuality(
        codec = MediaConverter.VIDEO_CODEC_H264,
        outputResolution = config.resolution,
        targetVideoBitRate = (config.videoBitrateMbps * VideoConstants.MB).toInt(),
        targetAudioBitRate = config.audioBitrateKbps * VideoConstants.KB,
        durationMs = durationMs
      )
    }

    /** Their factory for a transcode pinned to a codec, a resolution and both bitrates instead of a tier. */
    @JvmStatic
    fun createManuallyForTesting(codec: String, outputResolution: Int, videoBitRate: Int, audioBitRate: Int, durationMs: Long): TranscodingQuality {
      return TranscodingQuality(
        codec = codec,
        outputResolution = outputResolution,
        targetVideoBitRate = videoBitRate,
        targetAudioBitRate = audioBitRate,
        durationMs = durationMs
      )
    }

    /** Bits per second of [byteCount] over [durationMs], and zero when the duration is unknown. */
    @JvmStatic
    fun bitRate(byteCount: Long, durationMs: Long): Int {
      if (durationMs <= 0) {
        return 0
      }

      return ((byteCount * 8) / (durationMs / 1000.0)).toInt()
    }
  }

  val targetTotalBitRate = targetVideoBitRate + targetAudioBitRate
  val byteCountEstimate = ((targetTotalBitRate / 8f) * (durationMs / 1000f)).toInt()

  /**
   * Never asks for more than the source had. [SourceVideoLimits] carries the source's short edge and
   * its track bitrates; a null there means the property could not be determined, so that bound is
   * not applied.
   */
  fun cappedTo(limits: SourceVideoLimits): TranscodingQuality {
    return TranscodingQuality(
      codec = codec,
      outputResolution = limits.shortEdge?.let { minOf(outputResolution, it) } ?: outputResolution,
      targetVideoBitRate = limits.videoBitRate?.let { minOf(targetVideoBitRate, it) } ?: targetVideoBitRate,
      targetAudioBitRate = limits.audioBitRate?.let { minOf(targetAudioBitRate, it) } ?: targetAudioBitRate,
      durationMs = durationMs
    )
  }
}
