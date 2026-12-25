package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/**
 * OURS. A FrameLayout that is as tall as it is wide.
 *
 * The attachment keyboard's media row names this class in its layout and the class was never ported,
 * so the row threw `InflateException` the moment the keyboard opened (the same failure the "+"
 * button had with `ButtonStripItemView`). Their version is the standard square measure; this is it,
 * with the height pinned to the measured width so a thumbnail is never stretched.
 */
public class SquareFrameLayout extends FrameLayout {

  public SquareFrameLayout(Context context) {
    super(context);
  }

  public SquareFrameLayout(Context context, AttributeSet attrs) {
    super(context, attrs);
  }

  public SquareFrameLayout(Context context, AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);
  }

  @Override
  protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, widthMeasureSpec);
    int side = getMeasuredWidth();
    setMeasuredDimension(side, side);
  }
}
