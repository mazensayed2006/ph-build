package org.thoughtcrime.securesms.components.mention;

/**
 * OURS. A stand-in for MentionRenderer, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class MentionRenderer {
  public static <T> T MultiLineMentionRenderer(Object... args) { return null; }
  public static <T> T SingleLineMentionRenderer(Object... args) { return null; }
}
