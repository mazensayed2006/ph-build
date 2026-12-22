package org.thoughtcrime.securesms.megaphone;

/**
 * OURS. A stand-in for their MegaphoneText, which was never ported.
 *
 * The megaphone is switched off in this build, so the text it would have shown is never read;
 * the type is here because Megaphone names it in four fields and a missing class stops the build.
 */
public class MegaphoneText {

  private final String text;

  public MegaphoneText(String text) { this.text = text; }

  public boolean hasText() { return text != null && !text.isEmpty(); }
  public String getText() { return text; }
  @Override public String toString() { return String.valueOf(text); }
  public static <T> T from(Object... args) { return null; }
}
