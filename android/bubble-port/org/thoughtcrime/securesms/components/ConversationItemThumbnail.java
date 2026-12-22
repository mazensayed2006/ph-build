package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.util.AttributeSet;


/**
 * OURS. A stand-in for their ConversationItemThumbnail, which was never ported.
 *
 * Two conversation-item layouts name the class and ConversationItem asks it for its corners and
 * its size. It is a real View so the layouts inflate; the corners are square.
 */
public class ConversationItemThumbnail extends ThumbnailView {

  public ConversationItemThumbnail(Context context) { super(context); }
  public ConversationItemThumbnail(Context context, AttributeSet attrs) { super(context, attrs); }
  public ConversationItemThumbnail(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

  /** Four corner radii, in the order their caller expects: top-left, top-right, bottom-right, bottom-left. */
  public org.thoughtcrime.securesms.util.Projection.Corners getCorners() { return org.thoughtcrime.securesms.util.Projection.Corners.NONE; }

  public Object getFooter() { return null; }

  public Object getSurfaceHost() { return null; }

  public Object hideThumbnailView() { return null; }

  public Object setBorderless(boolean a0) { return null; }

  public Object setConversationColor(int a0) { return null; }

  public Object setCorners(int a0, int a1, int a2, int a3) { return null; }

  public Object showShade(boolean a0) { return null; }

  public Object showThumbnailView() { return null; }
}
