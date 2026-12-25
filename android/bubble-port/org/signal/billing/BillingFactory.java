package org.signal.billing;

/**
 * OURS. A stand-in for BillingFactory, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class BillingFactory {
  public static <T> T create(Object... args) { return null; }
}
