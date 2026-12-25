package org.signal.mediasend.util

/*
 * OURS, not theirs - one helper their media-send module carries and our slice does not: a length in
 * milliseconds written as m:ss for the trim bar.
 */

fun formatAsClock(ms: Long): String {
  val total = (ms / 1000L).coerceAtLeast(0L)
  val m = total / 60L
  val s = total % 60L
  return m.toString() + ":" + (if (s < 10) "0" else "") + s
}
