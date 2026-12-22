package org.thoughtcrime.securesms.webrtc.locks;

/**
 * OURS. A stand-in for ProximityLock, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class ProximityLock {
  public ProximityLock(Object... args) { }

  public void acquire() { }

  public void release() { }
}
