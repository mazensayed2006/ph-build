package org.thoughtcrime.securesms.components;

import android.graphics.Canvas;
import android.graphics.RectF;

/**
 * OURS. A stand-in for their CornerMask, which was never ported.
 *
 * Four views - the quote, the link preview, the shared contact and the thumbnail - keep one to
 * round their corners before drawing. The ported shapes are drawn without it, so this holds the
 * radii and masks nothing: the corners are square where their build rounds them, which is a
 * cosmetic difference on a screen the first version does not open.
 */
public class CornerMask {

  private final float[] radii = new float[4];

  public CornerMask() {}

  public CornerMask(int topLeft, int topRight, int bottomRight, int bottomLeft) {
    setRadii(topLeft, topRight, bottomRight, bottomLeft);
  }

  public void setRadius(int radius) { setRadii(radius, radius, radius, radius); }
  public void setRadius(float radius) { setRadii(radius, radius, radius, radius); }

  public void setTopLeftRadius(int r) { radii[0] = r; }
  public void setTopRightRadius(int r) { radii[1] = r; }
  public void setBottomRightRadius(int r) { radii[2] = r; }
  public void setBottomLeftRadius(int r) { radii[3] = r; }

  public void setRadii(int topLeft, int topRight, int bottomRight, int bottomLeft) {
    radii[0] = topLeft; radii[1] = topRight; radii[2] = bottomRight; radii[3] = bottomLeft;
  }

  public void setRadii(float topLeft, float topRight, float bottomRight, float bottomLeft) {
    radii[0] = topLeft; radii[1] = topRight; radii[2] = bottomRight; radii[3] = bottomLeft;
  }

  public float[] getRadii() { return radii; }

  /** The shape is drawn square; this keeps the call sites honest without pretending to mask. */
  public void mask(Canvas canvas) {}
  public void mask(Canvas canvas, RectF bounds) {}
  public CornerMask(Object... args) { }
}
