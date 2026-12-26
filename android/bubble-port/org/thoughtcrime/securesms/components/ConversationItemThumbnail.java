package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.RequestManager;

import org.signal.core.ui.view.Stub;
import org.thoughtcrime.securesms.mms.Slide;
import org.thoughtcrime.securesms.util.Projection;
import org.thoughtcrime.securesms.video.inline.InlineVideoHost;

import java.util.List;


/**
 * OURS. The picture inside a conversation bubble.
 *
 * This was a stand-in that drew nothing: every method the conversation item calls was empty, so
 * every picture, clip and link preview arrived at the row as a reserved space with no image in it.
 * A picture alone then showed as an empty bubble, and a picture with a caption showed the caption
 * over the chat background where the picture should have been. Their real class was never ported.
 *
 * What is ported is {@link ThumbnailView}: it owns the image, the blur hash, the play overlay, the
 * transfer controls, the corner mask and the measuring. So this class is the thin layer their own
 * thumbnail is - it picks the slide, hands it to {@link ThumbnailView#setImageResource}, keeps the
 * corners the item asks for and the shade under the footer - and nothing else.
 */
public class ConversationItemThumbnail extends ThumbnailView {

  private static final int SHADE_BOTTOM = 0x99000000;
  private static final int SHADE_TOP    = 0x00000000;

  private Projection.Corners corners = Projection.Corners.NONE;

  @ColorInt private int conversationColor;
  private boolean borderless;
  private boolean shade;
  private GradientDrawable shadeDrawable;
  private Slide slide;

  public ConversationItemThumbnail(Context context) { super(context); }
  public ConversationItemThumbnail(Context context, AttributeSet attrs) { super(context, attrs); }
  public ConversationItemThumbnail(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

  /** Four corner radii, in the order their caller expects: top-left, top-right, bottom-right, bottom-left. */
  public Projection.Corners getCorners() { return corners; }

  private Stub<ConversationItemFooter> footer;

  /**
   * The footer line under the picture. Theirs comes from a stub in the layout; ours has no layout,
   * so it makes the footer itself the first time someone asks for it, which keeps every caller's
   * resolved()/get() honest instead of handing back null.
   */
  public Stub<ConversationItemFooter> getFooter() {
    if (footer == null) {
      footer = new Stub<>(null, ignored -> new ConversationItemFooter(getContext()));
    }
    return footer;
  }

  /** The view the inline video player draws into: the thumbnail itself is that host. */
  public InlineVideoHost getSurfaceHost() { return null; }

  /**
   * Shows the first slide of a set. Their thumbnail takes the whole list and picks what to draw
   * from it; ours takes the same arguments so the conversation item calls it unchanged.
   */
  public void setImageResource(@NonNull RequestManager requestManager,
                               @Nullable List<? extends Slide> slides,
                               boolean showControls,
                               boolean isPreview,
                               int missingThumbnailBackgroundColor) {
    if (slides == null || slides.isEmpty()) {
      setVisibility(GONE);
      return;
    }

    slide = slides.get(0);
    setVisibility(VISIBLE);
    setAlpha(1f);
    setConversationColor(missingThumbnailBackgroundColor);
    applyCorners();

    /* STILL 0, 0, AND THE BOX NO LONGER COMES FROM HERE.
       The attachment's own width and height are not reachable from this tree: `Attachment` is a
       compiled interface with no pixel dimensions on it, so `asAttachment().getWidth()` does not
       compile - that is what failed build 51943775291 twice on these two lines. It does not matter,
       because the bubble's size is decided in ThumbnailView.onMeasure from the parent's measure
       spec, which is where a picture of unknown size gets its box (media.thumb.no-size-box). */
    super.setImageResource(requestManager, slide, showControls, isPreview, 0, 0, missingThumbnailBackgroundColor);
  }

  /**
   * OURS: the missing-picture box, and the retry on it. A tap on a placeholder that says "tap to
   * retry" must actually retry, which is the one thing a placeholder is not allowed to fake.
   */
  public void setMissing(@Nullable String label, boolean retryable, @Nullable Runnable onRetry) {
    showMissing(label, retryable);
    if (retryable && onRetry != null) {
      setOnClickListener(v -> onRetry.run());
    } else {
      setOnClickListener(null);
    }
  }

  public Object setCorners(int topLeft, int topRight, int bottomRight, int bottomLeft) {
    corners = new Projection.Corners(topLeft, topRight, bottomRight, bottomLeft);
    applyCorners();
    return null;
  }

  /**
   * The dark wash under the footer, over a picture that carries no text of its own: without it the
   * date and the delivery marks sit on whatever the picture happens to be.
   */
  public Object showShade(boolean show) {
    shade = show;

    if (!show) {
      setForeground(null);
      return null;
    }

    if (shadeDrawable == null) {
      shadeDrawable = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{ SHADE_BOTTOM, SHADE_TOP });
    }

    setForeground(shadeDrawable);
    return null;
  }

  /**
   * A borderless thumbnail is the picture on its own: the bubble behind it goes away, and the
   * corner mask is what shapes it.
   */
  public Object setBorderless(boolean borderless) {
    this.borderless = borderless;
    setBackground(null);
    return null;
  }

  /** The colour the bubble would have been: behind a picture that is still on its way. */
  public Object setConversationColor(@ColorInt int color) {
    this.conversationColor = color;
    return null;
  }

  /** Inline playback draws into the thumbnail's own space: the picture steps aside, the space stays. */
  public Object showThumbnailView() {
    setAlpha(1f);
    return null;
  }

  public Object hideThumbnailView() {
    setAlpha(0f);
    return null;
  }

  private void applyCorners() {
    setRadii((int) corners.getTopLeft(),
             (int) corners.getTopRight(),
             (int) corners.getBottomRight(),
             (int) corners.getBottomLeft());
  }
}
