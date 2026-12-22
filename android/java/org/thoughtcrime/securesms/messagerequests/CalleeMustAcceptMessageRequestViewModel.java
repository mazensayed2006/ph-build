package org.thoughtcrime.securesms.messagerequests;

/**
 * OURS. A stand-in for CalleeMustAcceptMessageRequestViewModel, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. Members are
 * added as the call sites name them; nothing here does any work.
 */
public class CalleeMustAcceptMessageRequestViewModel {

  public CalleeMustAcceptMessageRequestViewModel() { }

  public CalleeMustAcceptMessageRequestViewModel(Object... args) { }

  public Object getRecipient() { return null; }

  /** OURS: the factory the call site builds this with. */
  public static class Factory {
    public Factory() { }
    public Factory(Object... args) { }
  }
}
