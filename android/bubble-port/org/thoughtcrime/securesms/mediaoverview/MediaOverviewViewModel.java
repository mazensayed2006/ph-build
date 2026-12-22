package org.thoughtcrime.securesms.mediaoverview;

/**
 * OURS. A stand-in for MediaOverviewViewModel, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class MediaOverviewViewModel {
  public static <T> T getMediaOverviewViewModel(Object... args) { return null; }

  public Object getDetailLayout() { return null; }

  public Object getSortOrder() { return null; }

  public void setDetailLayout(Object a0) { }

  public void setSortOrder(Object a0) { }
}
