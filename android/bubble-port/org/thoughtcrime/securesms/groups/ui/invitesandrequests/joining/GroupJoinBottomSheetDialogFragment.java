package org.thoughtcrime.securesms.groups.ui.invitesandrequests.joining;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentManager;

import org.thoughtcrime.securesms.groups.v2.GroupInviteLinkUrl;
import org.thoughtcrime.securesms.groups.GroupId;

/**
 * OURS. A stand-in for their GroupJoinBottomSheetDialogFragment, which was never ported.
 *
 * It asks whether to join the group behind a link. Groups are not part of this app, so the sheet
 * never opens: the type is here because the link handler names it, and a missing class stops the
 * build.
 */
public class GroupJoinBottomSheetDialogFragment {

  public static void show(@NonNull FragmentManager fragmentManager, @NonNull GroupInviteLinkUrl url) {
  }

  public static void show(@NonNull FragmentManager fragmentManager, @NonNull GroupId.V2 groupId) {
  }
  public static <T> T show(Object... args) { return null; }
}
