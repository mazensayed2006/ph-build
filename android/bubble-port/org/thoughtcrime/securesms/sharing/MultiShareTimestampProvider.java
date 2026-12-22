package org.thoughtcrime.securesms.sharing;

/**
 * OURS. A stand-in for MultiShareTimestampProvider, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class MultiShareTimestampProvider {
  public static <T> T create(Object... args) { return null; }

  public Object getMillis(int a0) { return null; }
}
