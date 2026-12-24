package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/**
 * OURS. A FrameLayout that is as tall as it is wide.
 *
 * The media tiles in the attachment keyboard are declared with this class, and it was never ported:
 * the tag resolved to nothing and the layout threw at inflate time.
 *
 * The side comes from whichever measurement is pinned. Both layouts that use it pin the height
 * (96dp) and let the width follow, with a match_parent thumbnail inside - so measuring the width
 * from the width spec, which is what their version does, would leave the tile as wide as a
 * match_parent child measures inside a wrap_content parent, which is nothing. A pinned height is
 * the side here; with no pinned height the width spec is, which is their behaviour and the right
 * one inside a grid that sizes its columns.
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
    if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
      //noinspection SuspiciousNameCombination
      super.onMeasure(heightMeasureSpec, heightMeasureSpec);
    } else {
      //noinspection SuspiciousNameCombination
      super.onMeasure(widthMeasureSpec, widthMeasureSpec);
    }
  }
}
