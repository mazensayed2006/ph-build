package org.thoughtcrime.securesms.components;

/**
 * OURS. A stand-in for ComposeTextStyleWatcher, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. Members are
 * added as the call sites name them; nothing here does any work.
 */
public class ComposeTextStyleWatcher implements android.text.TextWatcher {

  @Override
  public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

  @Override
  public void onTextChanged(CharSequence s, int start, int before, int count) { }

  @Override
  public void afterTextChanged(android.text.Editable s) { }


  public ComposeTextStyleWatcher() { }

  public ComposeTextStyleWatcher(Object... args) { }
}
