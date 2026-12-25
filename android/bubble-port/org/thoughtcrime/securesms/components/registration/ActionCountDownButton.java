package org.thoughtcrime.securesms.components.registration;


/**
 * OURS. A stand-in for ActionCountDownButton, which this tree does not carry.
 *
 * A layout names it, so the class has to exist for the build to get past inflation. The members
 * below are the ones the call sites use; nothing here draws anything.
 */
public class ActionCountDownButton extends androidx.appcompat.widget.AppCompatTextView {

  public ActionCountDownButton(android.content.Context context) { super(context); }

  public ActionCountDownButton(android.content.Context context, android.util.AttributeSet attrs) { super(context, attrs); }

  public ActionCountDownButton(android.content.Context context, android.util.AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

  /** stops the countdown the button was started with */
  public void cancelAction(boolean something) { }
}
