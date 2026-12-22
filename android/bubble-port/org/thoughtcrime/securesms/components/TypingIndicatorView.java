package org.thoughtcrime.securesms.components;

/**
 * OURS. A stand-in for TypingIndicatorView, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class TypingIndicatorView extends android.widget.FrameLayout {

  public TypingIndicatorView(android.content.Context context) { super(context); }

  public TypingIndicatorView(android.content.Context context, android.util.AttributeSet attrs) { super(context, attrs); }

  public boolean isActive() { return false; }

  public void setDotTint(int a0) { }

  public void startAnimation() { }

  public void stopAnimation() { }
}
