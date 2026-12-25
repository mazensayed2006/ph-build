package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;


/**
 * OURS. A stand-in for their OutlinedThumbnailView, which was never ported.
 *
 * Their version draws a hairline around a rounded thumbnail. The link preview layout names the
 * class, so it has to exist as a real View; it draws the thumbnail and no outline, which is the
 * whole of the difference.
 */
public class OutlinedThumbnailView extends ThumbnailView {

  public OutlinedThumbnailView(Context context) { super(context); }
  public OutlinedThumbnailView(Context context, AttributeSet attrs) { super(context, attrs); }
  public OutlinedThumbnailView(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

  @Override protected void onDraw(Canvas canvas) { super.onDraw(canvas); }

  public Object setOutlineEnabled(boolean a0) { return null; }
}
