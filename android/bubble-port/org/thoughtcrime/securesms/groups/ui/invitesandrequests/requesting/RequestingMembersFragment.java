package org.thoughtcrime.securesms.groups.ui.invitesandrequests.requesting;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import org.thoughtcrime.securesms.groups.GroupId;

/**
 * OURS. A stand-in for their RequestingMembersFragment, which was never ported.
 *
 * It lists the people asking to join a group. Groups are not part of this app, so the tab shows
 * nothing: the type is here because the pending-members screen builds it, and a missing class stops
 * the build.
 */
public class RequestingMembersFragment extends Fragment {

  public static RequestingMembersFragment newInstance(@NonNull GroupId groupId) {
    return new RequestingMembersFragment();
  }
  public static <T> T newInstance(Object... args) { return null; }
  public RequestingMembersFragment(Object... args) { }
}
