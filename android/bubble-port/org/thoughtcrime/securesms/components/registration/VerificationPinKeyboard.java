package org.thoughtcrime.securesms.components.registration;


/**
 * OURS. A stand-in for VerificationPinKeyboard, which this tree does not carry.
 *
 * A layout names it, so the class has to exist for the build to get past inflation. The members
 * below are the ones the call sites use; nothing here draws anything.
 */
public class VerificationPinKeyboard extends android.widget.FrameLayout {

  public VerificationPinKeyboard(android.content.Context context) { super(context); }

  public VerificationPinKeyboard(android.content.Context context, android.util.AttributeSet attrs) { super(context, attrs); }

  public VerificationPinKeyboard(android.content.Context context, android.util.AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }
}
