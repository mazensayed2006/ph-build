package org.thoughtcrime.securesms.profiles.spoofing;

import androidx.fragment.app.DialogFragment;

import org.signal.core.models.recipients.RecipientId;
import org.thoughtcrime.securesms.groups.GroupId;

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

  public static ReviewCardDialogFragment createForReviewMembers(GroupId.V2 groupId) {
    return new ReviewCardDialogFragment();
  }

  public static ReviewCardDialogFragment createForReviewName(RecipientId recipientId) {
    return new ReviewCardDialogFragment();
  }
  public static <T> T createForReviewMembers(Object... args) { return null; }
  public static <T> T createForReviewRequest(Object... args) { return null; }
  public ReviewCardDialogFragment(Object... args) { }
}
