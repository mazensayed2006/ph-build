package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * OURS. The box a picture message shows when there is no picture to draw.
 *
 * His screen showed two picture messages as nothing but a timestamp and a padlock - no bubble, no
 * image, no state. The row existed and the words around it existed; only the picture was missing, and
 * a missing picture was drawn as nothing at all. Someone reading that screen could not tell that two
 * photos had been sent, or that they had failed, or that they were on their way.
 *
 * So this is the picture's place: the same box the picture would have taken, with what is happening
 * to it written inside. Drawn rather than laid out on purpose - the thumbnail view already measures
 * the box for an unknown-size picture, and a Drawable fills it without adding a second layout pass to
 * a list that scrolls.
 *
 * The padlock is not drawn here: the footer already carries the lock, and a lock as the whole message
 * was half of what looked broken.
 */
public class MissingMediaDrawable extends Drawable {

  private final Paint fill   = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint text   = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF box    = new RectF();
  private final String label;
  private final boolean retryable;

  public MissingMediaDrawable(@NonNull Context context, @Nullable String label, boolean retryable) {
    this.label     = label == null ? "" : label;
    this.retryable = retryable;

    fill.setColor(0xFF26262B);
    stroke.setStyle(Paint.Style.STROKE);
    stroke.setStrokeWidth(context.getResources().getDisplayMetrics().density * 1.5f);
    stroke.setColor(retryable ? 0xFF6E6E78 : 0xFF3A3A42);

    text.setColor(0xFFE2E1E5);
    text.setTextAlign(Paint.Align.CENTER);
    text.setTextSize(context.getResources().getDisplayMetrics().scaledDensity * 13f);
  }

  @Override public void draw(@NonNull Canvas canvas) {
    Rect b = getBounds();
    float radius = Math.min(b.width(), b.height()) * 0.08f;
    box.set(b);
    canvas.drawRoundRect(box, radius, radius, fill);
    canvas.drawRoundRect(box, radius, radius, stroke);

    /* the text is wrapped by hand: one line is the state, and it must not be cut off in a box that
       can be as narrow as a third of the screen */
    float cx = b.exactCenterX();
    float cy = b.exactCenterY();
    float lineHeight = text.getTextSize() * 1.35f;

    String[] words = label.split(" ");
    StringBuilder line = new StringBuilder();
    java.util.List<String> lines = new java.util.ArrayList<>();
    for (String w : words) {
      String candidate = line.length() == 0 ? w : line + " " + w;
      if (text.measureText(candidate) > b.width() - 24 * 3 && line.length() > 0) {
        lines.add(line.toString());
        line = new StringBuilder(w);
      } else {
        line = new StringBuilder(candidate);
      }
    }
    if (line.length() > 0) lines.add(line.toString());

    float startY = cy - ((lines.size() - 1) * lineHeight) / 2f;
    for (int i = 0; i < lines.size(); i++) {
      canvas.drawText(lines.get(i), cx, startY + i * lineHeight, text);
    }
  }

  @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); text.setAlpha(alpha); stroke.setAlpha(alpha); }
  @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { }
  @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
