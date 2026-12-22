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
  public float[] getCorners() { return new float[4]; }
}
