package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.util.AttributeSet;

import androidx.cardview.widget.CardView;

/**
 * OURS. A card that clips its children to its own rounded shape.
 *
 * The typing indicator's layout names this class and it was never ported, so the indicator would
 * throw `InflateException` the first time somebody was typing. Their version clips the canvas to a
 * rounded rectangle before drawing; this is that, with the radius taken from the card's own corner
 * radius so it follows the theme.
 */
public class ClippedCardView extends CardView {

  private final Path clip = new Path();

  public ClippedCardView(Context context) {
    super(context);
    setWillNotDraw(false);
  }

  public ClippedCardView(Context context, AttributeSet attrs) {
    super(context, attrs);
    setWillNotDraw(false);
  }

  public ClippedCardView(Context context, AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);
    setWillNotDraw(false);
  }

  @Override
  protected void onDraw(Canvas canvas) {
    float radius = getRadius();
    clip.reset();
    clip.addRoundRect(0f, 0f, getWidth(), getHeight(), radius, radius, Path.Direction.CW);
    canvas.save();
    canvas.clipPath(clip);
    super.onDraw(canvas);
    canvas.restore();
  }
}
