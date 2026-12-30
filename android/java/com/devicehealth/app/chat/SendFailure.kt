package com.devicehealth.app.chat

import com.devicehealth.app.net.WorkerException

/**
 * WHAT A FAILED SEND MEANS FOR THE ROW.
 *
 * This was five lines inside `TextSendBridge.send`'s catch block, which made it impossible to check
 * without a store, a context and a network - so it was never checked, and a 503 went down the
 * refusal path: `markAsSentFailed`, a red bubble, and him retrying a message the worker had already
 * agreed to take later.
 *
 * Three answers, and the difference matters to him:
 *
 * - [Outcome.Offline] - the call never left the phone, or the phone knows it has no link. The row
 *   stays in the outbox and the flush sends it when there is a network. Nothing to act on.
 * - [Outcome.Waiting] - the worker answered, and told us how long. That is not a refusal: the row
 *   stays in the outbox and the flush sends it once the wait it asked for has passed. Nothing to
 *   act on either, and a failed bubble here is a lie he has to work around.
 * - [Outcome.Refused] - a real answer that says no. The row is marked failed and he is told.
 *
 * Pure on purpose: no context, no clock, no store. The wait itself is [SendWait]'s, which takes the
 * clock as an argument so its window can be asserted without sleeping.
 */
object SendFailure {

  enum class Outcome { Offline, Waiting, Refused }

  /** The wait the worker asked for, in seconds, when [t] carries one on a "not now" status. */
  fun waitSeconds(t: Throwable): Long? {
    if (t !is WorkerException.Http) return null
    /* 429 and 503 are the two the worker uses for "not now" (the day's allowance, the governor, a
       fault). A 4xx with a retry-after is a different animal and is left as a refusal. */
    if (t.status != 429 && t.status != 503) return null
    val seconds = t.retryAfterSeconds ?: return null
    return if (seconds > 0) seconds else null
  }

  /**
   * Classify and act, in one call, so the app and a test run the same line.
   *
   * [classify] alone decides; this also holds a wait, because a wait that is classified and not held
   * is a row that keeps knocking. The hold lives in [SendWait] and is the whole app's, not the row's.
   */
  fun note(t: Throwable, online: Boolean): Outcome {
    val outcome = classify(t, online)
    if (outcome == Outcome.Waiting) holdWait(t)
    return outcome
  }

  /** Holds the wait [t] carries, if it carries one. Separate so a caller can hold without deciding. */
  fun holdWait(t: Throwable) {
    val seconds = waitSeconds(t) ?: return
    SendWait.hold(seconds)
  }

  fun classify(t: Throwable, online: Boolean): Outcome {
    /* the wait is read first: a 503 that carries a retry-after is an answer, and it must not be
       mistaken for a lost connection just because the phone also happens to be online */
    if (waitSeconds(t) != null) return Outcome.Waiting
    val offline = t is java.net.UnknownHostException ||
      t is java.net.ConnectException ||
      t is java.net.SocketTimeoutException ||
      t is java.net.NoRouteToHostException ||
      (t.cause is java.net.ConnectException) ||
      !online
    return if (offline) Outcome.Offline else Outcome.Refused
  }
}
