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

  public void draw(Object a0, Object a1, int a2, int a3, int a4, int a5) { }

  /** OURS: the multi-line renderer a ported call site builds */
  public static class MultiLineMentionRenderer {
    public MultiLineMentionRenderer() { }
    public MultiLineMentionRenderer(Object... args) { }
  }

  /** OURS: the single-line renderer a ported call site builds */
  public static class SingleLineMentionRenderer {
    public SingleLineMentionRenderer() { }
    public SingleLineMentionRenderer(Object... args) { }
  }
}
