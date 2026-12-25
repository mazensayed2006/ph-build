/*
 * OURS, not theirs. Their `DrainResult` lives in a module this slice does not carry, and the job that
 * drains the message queue asks for it in one shape: `DRAINED`, `DEFERRED` or `MORE`.
 */

package org.thoughtcrime.securesms.messages

/** How a drain of the incoming queue ended. */
enum class DrainResult {
  DRAINED,
  DEFERRED,
  MORE
}
