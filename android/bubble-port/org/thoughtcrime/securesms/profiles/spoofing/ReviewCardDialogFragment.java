package org.thoughtcrime.securesms.profiles.spoofing;

import androidx.fragment.app.DialogFragment;

import org.thoughtcrime.securesms.recipients.RecipientId;

/**
 * OURS. A stand-in for their ReviewCardDialogFragment, which was never ported.
 *
 * It asks whether a name change is really the person you think it is - a safety prompt that only
 * matters once there is more than one person in a conversation. This app is two people, so the
 * dialog never opens; the type is here because the conversation screen names it and a missing
 * class stops the build.
 */
public class ReviewCardDialogFragment extends DialogFragment {

  public static ReviewCardDialogFragment createForReviewRequest(RecipientId recipientId) {
    return new ReviewCardDialogFragment();
  }

  public static ReviewCardDialogFragment createForReviewMembers(RecipientId groupId) {
    return new ReviewCardDialogFragment();
  }

  public static ReviewCardDialogFragment createForReviewName(RecipientId recipientId) {
    return new ReviewCardDialogFragment();
  }
}
