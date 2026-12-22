package org.thoughtcrime.securesms.sharing.interstitial;

/**
 * OURS. A stand-in for ShareInterstitialViewModel, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class ShareInterstitialViewModel {
  public static <T> T Factory(Object... args) { return null; }

  /** OURS: the factory the call site builds this with; it carries no state yet. */
  public static class Factory {
    public Factory() { }
    public Factory(Object... args) { }
  }

  public Object getRecipients() { return null; }

  public boolean hasDraftText() { return false; }

  public Object onDraftTextChanged(String a0) { return null; }

  public Object onLinkPreviewChanged(Object a0) { return null; }

  public Object send(Object a0) { return null; }
}
