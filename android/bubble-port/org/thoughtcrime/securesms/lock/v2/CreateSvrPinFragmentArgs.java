package org.thoughtcrime.securesms.lock.v2;

/**
 * OURS. A stand-in for CreateSvrPinFragmentArgs, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class CreateSvrPinFragmentArgs {
  public static <T> T Builder(Object... args) { return null; }
  public static <T> T fromBundle(Object... args) { return null; }

  /** OURS: the builder the call site builds this with; it carries no state yet. */
  public static class Builder {
    public Builder() { }
    public Builder(Object... args) { }
  }

  public Object toBundle() { return null; }
}
