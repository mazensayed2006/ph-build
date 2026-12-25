package org.thoughtcrime.securesms.groups.ui.invitesandrequests.invited;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import org.thoughtcrime.securesms.groups.GroupId;

/**
 * OURS. A stand-in for their PendingMemberInvitesFragment, which was never ported.
 *
 * It lists the people invited to a group who have not joined yet. Groups are not part of this app,
 * so the tab shows nothing: the type is here because the pending-members screen builds it.
 */
public class PendingMemberInvitesFragment extends Fragment {

  public static PendingMemberInvitesFragment newInstance(@NonNull GroupId groupId) {
    return new PendingMemberInvitesFragment();
  }
  public static <T> T newInstance(Object... args) { return null; }
  public PendingMemberInvitesFragment(Object... args) { }
}
