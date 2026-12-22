package org.thoughtcrime.securesms.mediaoverview;

/**
 * OURS. A stand-in for MediaOverviewViewModel, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class MediaOverviewViewModel {
  public static <T> T getMediaOverviewViewModel(Object... args) { return null; }

  public androidx.lifecycle.LiveData<Boolean> getDetailLayout() { return null; }

  public androidx.lifecycle.LiveData<org.thoughtcrime.securesms.database.MediaTable.Sorting> getSortOrder() { return null; }

  public void setDetailLayout(boolean a0) { }

  public void setSortOrder(org.thoughtcrime.securesms.database.MediaTable.Sorting a0) { }
}
