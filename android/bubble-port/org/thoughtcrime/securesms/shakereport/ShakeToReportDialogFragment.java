package org.thoughtcrime.securesms.shakereport;

import androidx.fragment.app.FragmentManager;

/**
 * OURS. A stand-in for ShakeToReportDialogFragment, which this tree does not carry.
 *
 * Theirs asks whether the shake was meant to file a debug report. This build asks nothing, so the
 * sheet is never shown and the shake is treated as not handled.
 */
public class ShakeToReportDialogFragment {

  /** Theirs: returns whether the sheet was shown. */
  public static boolean show(FragmentManager fragmentManager) {
    return false;
  }
}
