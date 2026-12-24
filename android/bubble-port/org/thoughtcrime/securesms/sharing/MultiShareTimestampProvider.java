package org.thoughtcrime.securesms.sharing;

/**
 * OURS. The clock a multi-share stamps its messages with.
 *
 * Their version hands out one millisecond value per recipient so a fan-out looks like one send;
 * the ported code asks it for that number and nothing else, so this answers the number.
 */
public class MultiShareTimestampProvider {

  public static MultiShareTimestampProvider create() {
    return new MultiShareTimestampProvider();
  }

  /** The send time of the given message: the same instant for every recipient. */
  public long getMillis(int index) {
    return System.currentTimeMillis();
  }
}
