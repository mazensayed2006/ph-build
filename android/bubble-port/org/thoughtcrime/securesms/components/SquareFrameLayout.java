package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/**
 * OURS. A FrameLayout that is as tall as it is wide.
 *
 * The media tile in the attachment keyboard (and the tile the media overview's grid reuses) is
 * declared with this class, and it was never ported: the tag resolved to nothing and the layout
 * threw at inflate time. Their version reads a `square_height` attribute; the two layouts that use
 * it here set no attributes at all, so this one squares by width, which is what they ask for.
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
    //noinspection SuspiciousNameCombination
    super.onMeasure(widthMeasureSpec, widthMeasureSpec);
  }
}
