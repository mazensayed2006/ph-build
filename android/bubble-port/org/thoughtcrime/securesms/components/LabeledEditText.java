package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.text.Editable;
import android.util.AttributeSet;
import android.widget.EditText;
import android.widget.FrameLayout;

/**
 * OURS. The labelled field the phone number screens type into.
 *
 * Their version is a FrameLayout holding a hint above an EditText; this one holds the EditText and
 * nothing else, because the hint is drawn by the screen. What matters for the build is the type:
 * getInput() hands back the real EditText, so every listener and IME call on it is the framework's
 * own rather than a method invented on an Object.
 */
public class LabeledEditText extends FrameLayout {

  private final EditText input;

  public LabeledEditText(Context context) {
    this(context, null);
  }

  public LabeledEditText(Context context, AttributeSet attrs) {
    super(context, attrs);
    input = new EditText(context);
    addView(input);
  }

  public EditText getInput() {
    return input;
  }

  public Editable getText() {
    return input.getText();
  }

  public void setText(CharSequence text) {
    input.setText(text);
  }
}
