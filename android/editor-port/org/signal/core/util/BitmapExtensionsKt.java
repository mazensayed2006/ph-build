package org.signal.core.util;

import android.graphics.Bitmap;

/** The one extension the editor calls: scale to fit a box, keeping the aspect ratio (theirs). */
public final class BitmapExtensionsKt {
  public static Bitmap scaleWithAspectRatio(Bitmap source, int maxWidth, int maxHeight) {
    if (source == null || source.getWidth() <= 0 || source.getHeight() <= 0) return source;
    float ratio = Math.min((float) maxWidth / source.getWidth(), (float) maxHeight / source.getHeight());
    if (ratio >= 1f) return source;
    int w = Math.max(1, Math.round(source.getWidth() * ratio));
    int h = Math.max(1, Math.round(source.getHeight() * ratio));
    return Bitmap.createScaledBitmap(source, w, h, true);
  }
}
