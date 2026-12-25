package com.devicehealth.app

/*
 * OURS, not theirs.
 *
 * What the trim screen's answer means for a clip that is on its way out. Their own flow carries a
 * video's edits as `TransformProperties` on the `Media` and cuts the file once, in
 * `AttachmentCompressionJob` (jobs-port/.../jobs/AttachmentCompressionJob.java:255-266: `videoTrim`
 * becomes `TranscoderOptions(start,end)` and `videoMuted` becomes the transcoder's mute flag). This
 * file is that translation and nothing else: the screen's milliseconds in, the properties their
 * compressor reads out.
 *
 * Two rules are here rather than in the activity because they are the two ways this can be wrong:
 *
 * - a range that is not a range (an end at or before the start, a duration the file does not have)
 *   must not cut the clip to nothing. The whole clip is what such an answer means.
 * - a range that covers the whole clip is not a trim. Saying it is would send the clip through the
 *   transcoder for nothing, and a re-encode nobody asked for costs quality and battery.
 */

import org.signal.core.models.media.TransformProperties

object OurVideoClip {

  /** what the app records and what their transcoder writes: their camera's own container */
  const val MIME = "video/mp4"

  /* their two tiers, as SentMediaQuality codes (editor-port/.../models/media/SentMediaQuality.kt) */
  const val STANDARD = 0
  const val HIGH = 1

  /** their trim bar will not make a range shorter than this (VideoEditActivity MIN_RANGE_MS) */
  private const val MIN_RANGE_MS = 500L

  /**
   * What to carry for a clip the screen answered about, or null when the answer asks for nothing
   * and the clip should go out exactly as it was recorded.
   */
  @JvmStatic
  fun plan(durationMs: Long, startMs: Long, endMs: Long, muted: Boolean, high: Boolean): Plan? {
    val duration = if (durationMs > 0) durationMs else 0L
    var start = clamp(startMs, 0, duration)
    var end = if (endMs <= 0) duration else clamp(endMs, 0, duration)

    /* not a range: the whole clip is what this answer means */
    if (end - start < MIN_RANGE_MS) {
      start = 0
      end = duration
    }

    val trim = start > 0 || (duration > 0 && end < duration)

    /* nothing was chosen: no properties at all, so their compressor takes the clip as it is */
    if (!trim && !muted && !high) return null

    return Plan(start * 1000, end * 1000, trim, muted, if (high) HIGH else STANDARD)
  }

  /** The properties their compression job reads, for a plan this file made. */
  @JvmStatic
  fun properties(plan: Plan): TransformProperties {
    return TransformProperties(
      skipTransform = false,
      videoTrim = plan.trim,
      videoTrimStartTimeUs = plan.startUs,
      videoTrimEndTimeUs = plan.endUs,
      sentMediaQuality = plan.quality,
      mp4FastStart = false,
      videoMuted = plan.muted
    )
  }

  private fun clamp(v: Long, lo: Long, hi: Long): Long = when {
    v < lo -> lo
    v > hi -> hi
    else -> v
  }

  /**
   * A clip's edits: the range in microseconds (the unit their transcoder takes), whether that range
   * is a trim at all, the mute, and the quality tier the screen was left on.
   */
  data class Plan(
    @JvmField val startUs: Long,
    @JvmField val endUs: Long,
    @JvmField val trim: Boolean,
    @JvmField val muted: Boolean,
    @JvmField val quality: Int
  )
}
