package org.thoughtcrime.securesms.components.webrtc.v2;

/**
 * OURS. A stand-in for CallIntent, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class CallIntent {
  public static Object getActivityClass = null;
  public static <T> T Builder(Object... args) { return null; }

  /** OURS: the builder the call site builds this with; it carries no state yet. */
  public static class Builder {
    public Builder() { }
    public Builder(Object... args) { }

    /** Theirs: the flags the active-call intent is started with. */
    public Builder withIntentFlags(int flags) { return this; }

    /** Theirs: whether the call came from a call link rather than a person. */
    public Builder withStartedFromCallLink(boolean startedFromCallLink) { return this; }

    /** Theirs: whether the call opens with video when the device can. */
    public Builder withEnableVideoIfAvailable(boolean enableVideo) { return this; }

    public android.content.Intent build() { return null; }
  }
}
