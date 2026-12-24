package org.thoughtcrime.securesms.groups.ui.invitesandrequests.joining;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentManager;

/**
 * OURS. A stand-in for their GroupJoinUpdateRequiredBottomSheetDialogFragment, which was never
 * ported. It tells the reader the link needs a newer app. Groups are not part of this app, so the
 * sheet never opens; the type is here because the link handler names it.
 */
public class GroupJoinUpdateRequiredBottomSheetDialogFragment {

  public static void show(@NonNull FragmentManager fragmentManager) {
  }
  public static <T> T show(Object... args) { return null; }
}
