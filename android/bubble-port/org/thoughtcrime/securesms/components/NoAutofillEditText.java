package org.thoughtcrime.securesms.components;

/**
 * OURS. A stand-in for NoAutofillEditText, which this tree does not carry.
 *
 * A layout or a generated binding names it, so the class has to exist for the build to get past
 * inflation. It draws nothing; the members the call sites use are added as they are named.
 */
public class NoAutofillEditText extends android.widget.FrameLayout {

  public NoAutofillEditText(android.content.Context context) { super(context); }

  public NoAutofillEditText(android.content.Context context, android.util.AttributeSet attrs) { super(context, attrs); }

  public NoAutofillEditText(android.content.Context context, android.util.AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }
}
