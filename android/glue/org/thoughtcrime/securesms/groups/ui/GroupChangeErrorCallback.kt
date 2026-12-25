/*
 * OURS, not theirs. Their `GroupChangeErrorCallback` is not in this slice, and the recipient dialog
 * repository takes it as a parameter in one shape: `onError(GroupChangeFailureReason)`.
 */

package org.thoughtcrime.securesms.groups.ui

/** Told when a group change fails, with the reason the group manager gave. */
fun interface GroupChangeErrorCallback {
  fun onError(reason: GroupChangeFailureReason)
}
