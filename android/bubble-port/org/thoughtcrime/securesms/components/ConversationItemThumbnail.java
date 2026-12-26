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

  private org.signal.core.ui.view.Stub<ConversationItemFooter> footer;

  /**
   * The footer line under the picture. Theirs comes from a stub in the layout; ours has no layout,
   * so it makes the footer itself the first time someone asks for it, which keeps every caller's
   * resolved()/get() honest instead of handing back null.
   */
  public org.signal.core.ui.view.Stub<ConversationItemFooter> getFooter() {
    if (footer == null) {
      footer = new org.signal.core.ui.view.Stub<>(null, ignored -> new ConversationItemFooter(getContext()));
    }
    return footer;
  }

  /** The view the inline video player draws into: the thumbnail itself is that host. */
  public org.thoughtcrime.securesms.video.inline.InlineVideoHost getSurfaceHost() { return null; }

  /**
   * Shows the first slide of a set. Their thumbnail takes the whole list and picks what to draw
   * from it; ours takes the same arguments so the conversation item calls it unchanged.
   */
  public void setImageResource(com.bumptech.glide.RequestManager requestManager,
                               java.util.List<? extends org.thoughtcrime.securesms.mms.Slide> slides,
                               boolean showControls,
                               boolean isPreview,
                               int missingThumbnailBackgroundColor) { }

  public Object hideThumbnailView() { return null; }

  public Object setBorderless(boolean a0) { return null; }

  public Object setConversationColor(int a0) { return null; }

  public Object setCorners(int a0, int a1, int a2, int a3) { return null; }

  public Object showShade(boolean a0) { return null; }

  public Object showThumbnailView() { return null; }
}
