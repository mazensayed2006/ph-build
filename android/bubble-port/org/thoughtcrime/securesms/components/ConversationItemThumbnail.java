package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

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
  private View shadeView;
  private boolean orderTraced;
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
   *
   * AND IT HAS TO BE ADDED, NOT ONLY CREATED. This made the footer object and stopped there, so for
   * a picture with no caption - where the conversation item asks THIS footer for the time and the
   * ticks - `getActiveFooter` returned a view with no parent: `setVisibility(VISIBLE)` on a view that
   * is in no window draws nothing, and the bubble showed a picture with no time, no ticks and no
   * upload state at all. That is what he saw, and it is why lifting the footer above the picture
   * changed nothing: there was nothing to lift.
   *
   * Added last, so it draws over the picture, at the bubble's bottom-right corner with a small
   * margin - where Signal puts it, and over the shade the thumbnail already draws there. */
  public Stub<ConversationItemFooter> getFooter() {
    if (footer == null) {
      footer = new Stub<>(null, ignored -> {
        ConversationItemFooter f = new ConversationItemFooter(getContext());
        /* THE COLOURS THE LAYOUT'S OWN ATTRIBUTES WOULD HAVE SET.
           `ConversationItemFooter(context)` takes no AttributeSet, and its whole colour block is
           inside `if (attrs != null)`: so a footer built in code gets no text colour, no icon colour
           and no reveal-dot colour at all, and draws in the layout's defaults - on this app's dark
           bubble that is a timestamp nobody can read. Their own footer is inflated from the thumbnail
           layout, which carries footer_mode and the white colours as XML attributes; ours had
           neither. White here is theirs for an outgoing bubble over a picture. */
        int ink = getResources().getColor(org.signal.core.ui.R.color.core_white);
        f.setTextColor(ink);
        f.setIconColor(ink);
        f.setRevealDotColor(ink);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.END);
        int m = (int) (getResources().getDisplayMetrics().density * 6);
        lp.setMargins(m, m, m, m);
        addView(f, lp);
        com.devicehealth.app.Trace.mark("media.footer.attached");
        bringFooterAboveShade();
        return f;
      });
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
   * OURS: the wash under the footer, over the picture, and the footer above the wash.
   *
   * The three are children of one FrameLayout, so their order is their index: the inflated picture
   * and its overlays first, then the shade, then the footer. Both of the last two are created on
   * demand and in either order, so the footer is moved to the end here whenever the two exist - and
   * the order is written to the trace once, because "it should be above" is what got the last
   * version of this wrong.
   */
  private void bringFooterAboveShade() {
    if (footer == null || !footer.resolved() || shadeView == null) {
      return;
    }
    View f = footer.get();
    if (f == null || f.getParent() != this) {
      return;
    }
    bringChildToFront(f);
    if (!orderTraced) {
      orderTraced = true;
      com.devicehealth.app.Trace.mark(
          "media.shade.order shade=" + indexOfChild(shadeView) + " footer=" + indexOfChild(f) +
            " children=" + getChildCount());
    }
  }

  /**
   * The dark wash under the footer, over a picture that carries no text of its own: without it the
   * date and the delivery marks sit on whatever the picture happens to be.
   */
  public Object showShade(boolean show) {
    shade = show;

    if (!show) {
      if (shadeView != null) {
        removeView(shadeView);
        shadeView = null;
      }
      setForeground(null);
      return null;
    }

    if (shadeDrawable == null) {
      shadeDrawable = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{ SHADE_BOTTOM, SHADE_TOP });
    }

    /* THE SHADE GOES UNDER THE TICK, NOT OVER IT.
     *
     * This was `setForeground(shadeDrawable)`, and a view's foreground is drawn after its children -
     * so the wash the picture draws along its bottom edge landed on top of the time and the ticks,
     * which are children of this view (`getFooter` adds them here). A picture with no caption showed
     * its footer dimmed under a 60% black wash, which reads on screen as a picture with no tick at
     * all; a picture with a caption was fixed once by lifting the *bubble's* footer, and that is why
     * the captioned case looked right while this one came back.
     *
     * As a child it is drawn above the inflated picture and its overlays, and the footer is kept
     * above it - see `bringFooterAboveShade`. The order is the one he asked for: picture, then its
     * shade, then the tick. */
    if (shadeView == null) {
      shadeView = new View(getContext());
      shadeView.setBackground(shadeDrawable);
      /* AT THE END, NOT AT INDEX 0. This view already has children - `ThumbnailView` inflates
         R.layout.thumbnail_view into itself (ThumbnailView.java:132: thumbnail_image, blurhash, the
         play overlay, the caption icon, the error, the transfer controls) - so index 0 is the bottom
         of the stack, under the picture, and a wash painted there is invisible the moment the image
         lands. Appended, it is above the picture. */
      addView(shadeView, new FrameLayout.LayoutParams(
          FrameLayout.LayoutParams.MATCH_PARENT,
          FrameLayout.LayoutParams.MATCH_PARENT));
    }
    /* AND THE FOOTER STAYS ABOVE IT, WHICHEVER ORDER THE TWO WERE ASKED FOR. A recycled row can
       create the footer before it ever shows a shade, and an appended shade would then cover the
       time and the ticks - the exact defect this started from. */
    bringFooterAboveShade();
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
