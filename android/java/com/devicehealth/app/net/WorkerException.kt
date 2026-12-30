/*
 * What can go wrong, in the four shapes a caller can act on.
 *
 * The worker answers a refusal as JSON `{error: "..."}` with a status (`j()` in `src/api.js` line
 * 5). Its text is Arabic and it is the text the user should see: "بيانات الدخول غير صحيحة" from a
 * wrong password, "لا يوجد جهاز آخر مرتبط" when this account has no peer yet. That string is kept
 * verbatim in [serverMessage]; the [message] of the exception is the same string, so a screen that
 * only prints `e.message` still shows the worker's words rather than "HTTP 409".
 */
package com.devicehealth.app.net

import java.io.IOException

sealed class WorkerException(message: String, cause: Throwable? = null) : Exception(message, cause) {

  /** A call needed a token and none is stored: nobody is signed in. */
  class NoToken : WorkerException("no session token is stored")

  /**
   * 401. [sessionEnded] is true when `/api/me` refused the token too, which is the case a caller
   * answers by showing the sign-in screen. It is false only for a refused sign-in, where the
   * credentials are the problem, not the session.
   */
  class Unauthorized(val serverMessage: String?, val sessionEnded: Boolean) :
    WorkerException(serverMessage ?: "unauthorized")

  /**
   * Any other non-2xx. [status] is the HTTP code, [code] the worker's own machine-readable tag.
   *
   * [retryAfterSeconds] is the `retry-after` header the answer carried, in seconds, or null when it
   * carried none. It is the worker saying "not now, in N" - a wait, not a refusal - and it used to
   * be dropped here, which is why the send path had no choice but to call a 503 a failure.
   */
  class Http(
    val status: Int,
    val serverMessage: String?,
    val code: String?,
    val retryAfterSeconds: Long? = null
  ) : WorkerException(serverMessage ?: "HTTP $status")

  /** The call did not reach the worker, and the one retry did not help either. */
  class Network(val error: IOException) : WorkerException(error.message ?: "network failed", error)

  /** The worker answered with something that is not the JSON this layer reads. */
  class Malformed(val detail: String, val parseError: Throwable? = null) :
    WorkerException(detail, parseError)
}
