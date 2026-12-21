package org.signal.core.util;

import android.content.res.Resources;

/**
 * Their dp/sp conversion, which the editor's renderers call for their own paddings
 * (FillRenderer, InverseFillRenderer and MultiLineTextRenderer use DimensionUnit.DP.toPixels).
 * Ours because core:util is not in this app; the numbers it converts are theirs.
 */
public enum DimensionUnit {
  DP, SP;

  public float toPixels(float value) {
    float density = Resources.getSystem().getDisplayMetrics().density;
    if (this == SP) density = Resources.getSystem().getDisplayMetrics().scaledDensity;
    return value * density;
  }

  public float fromPixels(float pixels) {
    float density = Resources.getSystem().getDisplayMetrics().density;
    if (this == SP) density = Resources.getSystem().getDisplayMetrics().scaledDensity;
    return pixels / density;
  }
}
