package org.thoughtcrime.securesms.reactions;

/**
 * OURS. A stand-in for ReactionsViewModel, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class ReactionsViewModel {
  public static <T> T Factory(Object... args) { return null; }

  /** OURS: the factory the call site builds this with; it carries no state yet. */
  public static class Factory {
    public Factory() { }
    public Factory(Object... args) { }
  }

  public Object getEmojiCounts() { return null; }

  public void removeReactionEmoji() { }
}
