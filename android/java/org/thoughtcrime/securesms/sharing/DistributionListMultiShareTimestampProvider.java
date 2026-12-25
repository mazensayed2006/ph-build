package org.thoughtcrime.securesms.sharing;

/**
 * OURS. The same clock as [MultiShareTimestampProvider], for a send that goes to a distribution
 * list: theirs keeps one timestamp for the whole list so every member sees the same send time.
 * This app has one conversation and no lists to fan out to, so it is the plain provider.
 */
public class DistributionListMultiShareTimestampProvider extends MultiShareTimestampProvider {

  public static DistributionListMultiShareTimestampProvider create() {
    return new DistributionListMultiShareTimestampProvider();
  }
}
