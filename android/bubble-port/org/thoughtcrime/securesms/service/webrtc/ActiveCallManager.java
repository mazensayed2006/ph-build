package org.thoughtcrime.securesms.service.webrtc;

/**
 * OURS. A stand-in for ActiveCallManager, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class ActiveCallManager {
  public static <T> T clearNotifications(Object... args) { return null; }
}
