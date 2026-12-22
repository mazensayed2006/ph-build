package org.thoughtcrime.securesms.reactions;

/**
 * OURS. A stand-in for EmojiCount, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. Members are
 * added as the call sites name them; nothing here does any work.
 */
public class EmojiCount {

  public EmojiCount() { }

  public EmojiCount(Object... args) { }

  public String getBaseEmoji() { return ""; }

  public int getCount() { return 0; }

  public String getDisplayEmoji() { return ""; }
}
