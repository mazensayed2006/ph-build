/*
 * OURS, not theirs. Their `ExceptionHelper` is not in this slice, and the certificate job asks it one
 * question: is this IO failure worth another attempt.
 */

package org.thoughtcrime.securesms.util

import java.io.IOException

object ExceptionHelper {

  /** Whether an [IOException] is the kind that usually clears on its own. */
  @JvmStatic
  fun isRetryableIOException(e: IOException): Boolean {
    val message = e.message?.lowercase() ?: return true
    return !message.contains("certificate") && !message.contains("unknown host")
  }
}
