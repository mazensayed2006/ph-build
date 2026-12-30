package com.devicehealth.app.chat

import com.devicehealth.app.Trace

/**
 * HOW LONG THE WORKER ASKED US TO WAIT, AND UNTIL WHEN.
 *
 * The number comes from the worker's own `retry-after` header ([SendFailure.waitSeconds] reads it off
 * the exception), never from a constant here: a fixed timer on the phone would disagree with the
 * server it is talking to, and the one thing worse than a message that waits is a message that keeps
 * knocking while the door says "in a minute".
 *
 * It is a hold, not a queue: while it is in force [held] is true, `resend` answers "waiting" and
 * posts nothing, and the row stays an outbox row. When it expires the next flush sends it. One hold
 * for the whole app rather than one per row, because the worker's answer is about the worker, not
 * about a message.
 *
 * The clock is an argument, so a test can assert the window without sleeping through it.
 */
object SendWait {

  @Volatile
  private var untilMs = 0L

  @Volatile
  private var lastAskedSeconds = 0L

  /** The worker asked for [seconds]; hold until then unless a longer hold is already in force. */
  fun hold(seconds: Long, now: Long = System.currentTimeMillis()) {
    if (seconds <= 0L) return
    lastAskedSeconds = seconds
    val until = now + seconds * 1000L
    if (until > untilMs) {
      untilMs = until
      Trace.mark("send.wait " + seconds + "s")
    }
  }

  fun held(now: Long = System.currentTimeMillis()): Boolean = now < untilMs

  fun msLeft(now: Long = System.currentTimeMillis()): Long {
    val left = untilMs - now
    return if (left > 0L) left else 0L
  }

  /** The last wait the worker asked for, in seconds. 0 when it never has. */
  fun lastAskedSeconds(): Long = lastAskedSeconds

  /** Only for a test, and for the one case where the worker's answer stops applying: a new session. */
  fun clear() {
    untilMs = 0L
  }
}
