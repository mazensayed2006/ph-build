/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.Px;
import androidx.annotation.UiThread;
import androidx.appcompat.widget.AppCompatImageView;
import com.google.android.material.color.MaterialColors;

import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.Request;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.RequestOptions;
import com.bumptech.glide.request.transition.Transition;

import org.signal.core.models.media.TransformProperties;
import org.signal.core.util.concurrent.ListenableFuture;
import org.signal.core.util.concurrent.SettableFuture;
import org.signal.core.util.logging.Log;
import org.signal.blurhash.BlurHash;
import org.signal.core.ui.view.Stub;
import org.signal.apng.ApngDrawable;
import org.signal.glide.apng.ApngOptions;
import org.signal.glide.decryptableuri.DecryptableUri;
import org.signal.glide.load.SignalDownsampleStrategy;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.attachments.Attachment;
import org.thoughtcrime.securesms.attachments.DatabaseAttachment;
import org.thoughtcrime.securesms.components.transfercontrols.TransferControlView;
import org.thoughtcrime.securesms.components.transfercontrols.TransferControls;
import org.thoughtcrime.securesms.database.AttachmentTable;
import org.thoughtcrime.securesms.giph.mp4.GiphyMp4PlaybackPolicy;
import org.thoughtcrime.securesms.glide.targets.GlideBitmapListeningTarget;
import org.thoughtcrime.securesms.glide.targets.GlideDrawableListeningTarget;
import org.thoughtcrime.securesms.keyvalue.SignalStore;
import org.thoughtcrime.securesms.mms.ImageSlide;
import org.thoughtcrime.securesms.mms.PartAuthority;
import org.thoughtcrime.securesms.mms.Slide;
import org.thoughtcrime.securesms.stickers.StickerAnimationPolicy;
import org.thoughtcrime.securesms.mms.SlideClickListener;
import org.thoughtcrime.securesms.mms.SlidesClickedListener;
import org.thoughtcrime.securesms.mms.VideoSlide;
import org.thoughtcrime.securesms.stories.StoryTextPostModel;
import org.thoughtcrime.securesms.util.AttachmentUtil;
import org.thoughtcrime.securesms.util.MediaUtil;
import org.signal.core.util.Util;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

import static com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade;

public class ThumbnailView extends FrameLayout {

  private static final String TAG        = Log.tag(ThumbnailView.class);
  private static final int    WIDTH      = 0;
  private static final int    HEIGHT     = 1;
  private static final int    MIN_WIDTH  = 0;
  private static final int    MAX_WIDTH  = 1;
  private static final int    MIN_HEIGHT = 2;
  private static final int    MAX_HEIGHT = 3;

  private final ImageView          image;
  private final ImageView          blurHash;
  private final View               playOverlay;
  private final View               captionIcon;
  private final AppCompatImageView errorImage;

  private OnClickListener parentClickListener;

  private boolean slideHasPlayOverlay;
  private boolean playOverlayForced;

  private final int[] dimens        = new int[2];
  private final int[] bounds        = new int[4];
  private final int[] measureDimens = new int[2];

  private final CornerMask cornerMask;

  private final Stub<TransferControlView> transferControlViewStub;
  private       Boolean                   pendingControlsFocusable    = null;
  private       Boolean                   pendingControlsClickable    = null;
  private       Slide                     pendingControlsSlide        = null;
  private       SlideClickListener        thumbnailClickListener      = null;
  private       SlidesClickedListener     startTransferClickListener  = null;
  private       SlidesClickedListener     cancelTransferClickListener = null;
  private       SlideClickListener        playVideoClickListener      = null;
  private       Slide                     slide                       = null;


  public ThumbnailView(Context context) {
    this(context, null);
  }

  public ThumbnailView(Context context, AttributeSet attrs) {
    this(context, attrs, 0);
  }

  public ThumbnailView(final Context context, AttributeSet attrs, int defStyle) {
    super(context, attrs, defStyle);

    inflate(context, R.layout.thumbnail_view, this);

    this.image                   = findViewById(R.id.thumbnail_image);
    this.blurHash                = findViewById(R.id.thumbnail_blurhash);
    this.playOverlay             = findViewById(R.id.play_overlay);
    this.captionIcon             = findViewById(R.id.thumbnail_caption_icon);
    this.errorImage              = findViewById(R.id.thumbnail_error);
    this.cornerMask              = new CornerMask(this);
    this.transferControlViewStub = new Stub<>(findViewById(R.id.transfer_controls_stub));

    super.setOnClickListener(new ThumbnailClickDispatcher());

    if (attrs != null) {
      TypedArray typedArray = context.getTheme().obtainStyledAttributes(attrs, R.styleable.ThumbnailView, 0, 0);
      bounds[MIN_WIDTH]  = typedArray.getDimensionPixelSize(R.styleable.ThumbnailView_minWidth, 0);
      bounds[MAX_WIDTH]  = typedArray.getDimensionPixelSize(R.styleable.ThumbnailView_maxWidth, 0);
      bounds[MIN_HEIGHT] = typedArray.getDimensionPixelSize(R.styleable.ThumbnailView_minHeight, 0);
      bounds[MAX_HEIGHT] = typedArray.getDimensionPixelSize(R.styleable.ThumbnailView_maxHeight, 0);

      float radius = typedArray.getDimensionPixelSize(R.styleable.ThumbnailView_thumbnail_radius, getResources().getDimensionPixelSize(R.dimen.thumbnail_default_radius));
      cornerMask.setRadius((int) radius);

      int transparentOverlayColor = typedArray.getColor(R.styleable.ThumbnailView_transparent_overlay_color, -1);
      if (transparentOverlayColor > 0) {
        image.setColorFilter(new PorterDuffColorFilter(transparentOverlayColor, PorterDuff.Mode.SRC_ATOP));
      } else {
        image.setColorFilter(null);
      }

      typedArray.recycle();
    } else {
      float radius = getResources().getDimensionPixelSize(R.dimen.message_corner_collapse_radius);
      cornerMask.setRadius((int) radius);
      image.setColorFilter(null);
    }
  }

  @Override
  protected void onMeasure(int originalWidthMeasureSpec, int originalHeightMeasureSpec) {
    fillTargetDimensions(measureDimens, dimens, bounds);
    if (measureDimens[WIDTH] == 0 && measureDimens[HEIGHT] == 0) {
      /* THE LAST RESORT, AND THE ONE THAT ACTUALLY RUNS. `bounds` is only set by callers that set it,
         so the fallback inside fillTargetDimensions is skipped in the bubble - which is why the
         caption still collapsed to one letter per line after that fix. Here the parent's own
         measure spec is the box: a picture whose size nobody knows fills the width it is offered at
         four by three, and the caption gets that width instead of zero. */
      int offeredWidth = MeasureSpec.getSize(originalWidthMeasureSpec);
      if (offeredWidth > 0 && offeredWidth < 10000) {
        int fallbackWidth  = offeredWidth;
        int fallbackHeight = (fallbackWidth * 3) / 4;
        int offeredHeight  = MeasureSpec.getSize(originalHeightMeasureSpec);
        if (offeredHeight > 0 && offeredHeight < 10000 && fallbackHeight > offeredHeight) {
          fallbackHeight = offeredHeight;
        }
        com.devicehealth.app.Trace.mark("media.thumb.no-size-box " + fallbackWidth + "x" + fallbackHeight);
        super.onMeasure(MeasureSpec.makeMeasureSpec(fallbackWidth + getPaddingLeft() + getPaddingRight(), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(fallbackHeight + getPaddingTop() + getPaddingBottom(), MeasureSpec.EXACTLY));
        return;
      }
      super.onMeasure(originalWidthMeasureSpec, originalHeightMeasureSpec);
      return;
    }

    int finalWidth  = measureDimens[WIDTH] + getPaddingLeft() + getPaddingRight();
    int finalHeight = measureDimens[HEIGHT] + getPaddingTop() + getPaddingBottom();

    super.onMeasure(MeasureSpec.makeMeasureSpec(finalWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(finalHeight, MeasureSpec.EXACTLY));
  }

  @SuppressWarnings("SpellCheckingInspection")
  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);

    float playOverlayScale = 1;
    float captionIconScale = 1;
    int   playOverlayWidth = playOverlay.getLayoutParams().width;

    if (playOverlayWidth * 2 > getWidth()) {
      playOverlayScale /= 2;
      captionIconScale = 0;
    }

    playOverlay.setScaleX(playOverlayScale);
    playOverlay.setScaleY(playOverlayScale);

    captionIcon.setScaleX(captionIconScale);
    captionIcon.setScaleY(captionIconScale);
  }

  @Override
  protected void dispatchDraw(Canvas canvas) {
    super.dispatchDraw(canvas);

    cornerMask.mask(canvas);
  }

  public void setMinimumThumbnailWidth(@Px int width) {
    bounds[MIN_WIDTH] = width;
    invalidate();
  }

  public void setMaximumThumbnailHeight(@Px int height) {
    bounds[MAX_HEIGHT] = height;
    invalidate();
  }

  @SuppressWarnings("SuspiciousNameCombination")
  private void fillTargetDimensions(int[] targetDimens, int[] dimens, int[] bounds) {
    int     dimensFilledCount = getNonZeroCount(dimens);
    int     boundsFilledCount = getNonZeroCount(bounds);
    boolean dimensAreInvalid  = dimensFilledCount > 0 && dimensFilledCount < dimens.length;

    if (dimensAreInvalid) {
      Log.w(TAG, String.format(Locale.ENGLISH, "Width or height has been specified, but not both. Dimens: %d x %d", dimens[WIDTH], dimens[HEIGHT]));
    }

    /* A PICTURE WITH NO KNOWN SIZE IS NOT A ZERO-WIDE PICTURE. When the attachment row carries no
       width or height, this used to measure 0 x 0 - and the caption took its width from the
       thumbnail, so the bubble collapsed to one character per line (his screenshot), and a picture
       with no caption drew nothing at all. When bounds are known, the unknown picture gets the
       widest box those bounds allow, at four by three. */
    if (dimensFilledCount == 0) {
      /* A PARTIAL BOUNDS SET IS NORMAL. The bubble sets only the minimum width and the maximum
         height (ConversationItem.setMinimumThumbnailWidth / setMaximumThumbnailHeight), so the
         "all four filled" test below was false in exactly the case that matters and the picture
         measured 0 x 0. A missing bound is now the neutral value: min 1, max unbounded. */
      int fallbackWidth  = bounds[MAX_WIDTH] > 0 ? bounds[MAX_WIDTH] : 0;
      int fallbackHeight = bounds[MAX_HEIGHT] > 0 ? bounds[MAX_HEIGHT] : 0;
      if (fallbackWidth > 0) {
        int height = fallbackHeight > 0 ? Math.min(fallbackHeight, (fallbackWidth * 3) / 4) : (fallbackWidth * 3) / 4;
        targetDimens[WIDTH]  = fallbackWidth;
        targetDimens[HEIGHT] = Math.max(height, 1);
        com.devicehealth.app.Trace.mark("media.thumb.size-unknown " + fallbackWidth + "x" + targetDimens[HEIGHT]);
        return;
      }
      /* no maximum either: the caller's spec decides (see onMeasure) */
      targetDimens[WIDTH]  = 0;
      targetDimens[HEIGHT] = 0;
      return;
    }

    if (dimensAreInvalid || dimensFilledCount == 0 || boundsFilledCount == 0) {
      targetDimens[WIDTH]  = 0;
      targetDimens[HEIGHT] = 0;
      return;
    }

    double naturalWidth  = dimens[WIDTH];
    double naturalHeight = dimens[HEIGHT];

    int minWidth  = bounds[MIN_WIDTH];
    int maxWidth  = bounds[MAX_WIDTH];
    int minHeight = bounds[MIN_HEIGHT];
    int maxHeight = bounds[MAX_HEIGHT];

    /* NOT A CRASH. The bubble sets two of the four bounds, and this threw inside onMeasure on every
       picture it drew. A missing minimum is 1 and a missing maximum is the natural size: the
       picture is placed by the bounds that were given and no exception is thrown from a measure
       pass. */
    if (boundsFilledCount > 0 && boundsFilledCount < bounds.length) {
      if (minWidth  <= 0) minWidth  = 1;
      if (minHeight <= 0) minHeight = 1;
      if (maxWidth  <= 0) maxWidth  = (int) Math.max(naturalWidth, 1);
      if (maxHeight <= 0) maxHeight = (int) Math.max(naturalHeight, 1);
    }

    double measuredWidth  = naturalWidth;
    double measuredHeight = naturalHeight;

    boolean widthInBounds  = measuredWidth >= minWidth && measuredWidth <= maxWidth;
    boolean heightInBounds = measuredHeight >= minHeight && measuredHeight <= maxHeight;

    if (!widthInBounds || !heightInBounds) {
      double minWidthRatio  = naturalWidth / minWidth;
      double maxWidthRatio  = naturalWidth / maxWidth;
      double minHeightRatio = naturalHeight / minHeight;
      double maxHeightRatio = naturalHeight / maxHeight;

      if (maxWidthRatio > 1 || maxHeightRatio > 1) {
        if (maxWidthRatio >= maxHeightRatio) {
          measuredWidth /= maxWidthRatio;
          measuredHeight /= maxWidthRatio;
        } else {
          measuredWidth /= maxHeightRatio;
          measuredHeight /= maxHeightRatio;
        }

        measuredWidth  = Math.max(measuredWidth, minWidth);
        measuredHeight = Math.max(measuredHeight, minHeight);

      } else if (minWidthRatio < 1 || minHeightRatio < 1) {
        if (minWidthRatio <= minHeightRatio) {
          measuredWidth /= minWidthRatio;
          measuredHeight /= minWidthRatio;
        } else {
          measuredWidth /= minHeightRatio;
          measuredHeight /= minHeightRatio;
        }

        measuredWidth  = Math.min(measuredWidth, maxWidth);
        measuredHeight = Math.min(measuredHeight, maxHeight);
      }
    }

    targetDimens[WIDTH]  = (int) measuredWidth;
    targetDimens[HEIGHT] = (int) measuredHeight;
  }

  private int getNonZeroCount(int[] values) {
    int count = 0;
    for (int val : values) {
      if (val > 0) {
        count++;
      }
    }
    return count;
  }

  @Override
  public void setOnClickListener(OnClickListener l) {
    parentClickListener = l;
  }

  @Override
  public void setFocusable(boolean focusable) {
    super.setFocusable(focusable);
    if (transferControlViewStub.resolved()) {
      transferControlViewStub.get().setFocusable(focusable);
    } else {
      pendingControlsFocusable = focusable;
    }
  }

  @Override
  public void setClickable(boolean clickable) {
    super.setClickable(clickable);
    if (transferControlViewStub.resolved()) {
      transferControlViewStub.get().setClickable(clickable);
    } else {
      pendingControlsClickable = clickable;
    }
  }

  private @NonNull TransferControlView transferControls() {
    boolean inflating = !transferControlViewStub.resolved();
    TransferControlView controls = transferControlViewStub.get();

    if (inflating) {
      if (pendingControlsFocusable != null) {
        controls.setFocusable(pendingControlsFocusable);
      }
      if (pendingControlsClickable != null) {
        controls.setClickable(pendingControlsClickable);
      }
      if (pendingControlsSlide != null) {
        attachControls(controls, pendingControlsSlide);
      }
      pendingControlsFocusable = null;
      pendingControlsClickable = null;
      pendingControlsSlide     = null;
    }

    return controls;
  }

  private void attachControls(@NonNull TransferControlView controls, @NonNull Slide slide) {
    controls.setTransferClickListener(new DownloadClickDispatcher());
    controls.setCancelClickListener(new CancelClickDispatcher());
    if (MediaUtil.isInstantVideoSupported(slide)) {
      controls.setInstantPlaybackClickListener(new InstantVideoClickDispatcher());
    }
    controls.setSlides(List.of(slide));
  }

  public @Nullable Drawable getImageDrawable() {
    return image.getDrawable();
  }

  public void setBounds(int minWidth, int maxWidth, int minHeight, int maxHeight) {
    final int oldMinWidth  = bounds[MIN_WIDTH];
    final int oldMaxWidth  = bounds[MAX_WIDTH];
    final int oldMinHeight = bounds[MIN_HEIGHT];
    final int oldMaxHeight = bounds[MAX_HEIGHT];

    bounds[MIN_WIDTH]  = minWidth;
    bounds[MAX_WIDTH]  = maxWidth;
    bounds[MIN_HEIGHT] = minHeight;
    bounds[MAX_HEIGHT] = maxHeight;

    if (oldMinWidth != minWidth || oldMaxWidth != maxWidth || oldMinHeight != minHeight || oldMaxHeight != maxHeight) {
      Log.d(TAG, "setBounds: update {minW" + minWidth + ",maxW" + maxWidth + ",minH" + minHeight + ",maxH" + maxHeight + "}");
      forceLayout();
    }
  }

  /**
   * OURS: a picture message with no picture. The box the picture would have taken, with the state
   * inside it - see [MissingMediaDrawable]. The view is made visible on purpose: the alternative was
   * a row that drew nothing at all.
   */
  public void showMissing(@Nullable String label, boolean retryable) {
    setVisibility(VISIBLE);
    setAlpha(1f);
    blurHash.setImageDrawable(null);
    image.setImageDrawable(new MissingMediaDrawable(getContext(), label, retryable));
    com.devicehealth.app.Trace.mark("media.placeholder " + (retryable ? "retry" : "state"));
  }

  public void setImageDrawable(@NonNull RequestManager requestManager, @Nullable Drawable drawable) {
    requestManager.clear(image);
    requestManager.clear(blurHash);

    image.setImageDrawable(drawable);
    blurHash.setImageDrawable(null);

    /* THE ONE PLACE A PICTURE IS ACTUALLY HANDED TO A VIEW. Every "render ok" line in this app was
       a log about a row, not about a screen; this mark fires only when a real drawable reaches the
       ImageView, so a bubble that draws nothing cannot look like a success in the trace. */
    com.devicehealth.app.Trace.mark(drawable == null ? "media.bubble.empty" : "media.bubble.drawn");
  }

  @UiThread
  public ListenableFuture<Boolean> setImageResource(@NonNull RequestManager requestManager, @NonNull Slide slide,
                                                    boolean showControls, boolean isPreview)
  {
    return setImageResource(requestManager, slide, showControls, isPreview, 0, 0, Color.TRANSPARENT);
  }

  @UiThread
  public ListenableFuture<Boolean> setImageResource(@NonNull RequestManager requestManager, @NonNull Slide slide,
                                                    boolean showControls, boolean isPreview,
                                                    int naturalWidth, int naturalHeight, @ColorInt int missingBackgroundColor)
  {
    if (slide.asAttachment().isPermanentlyFailed()) {
      this.slide = slide;

      transferControlViewStub.setVisibility(View.GONE);
      slideHasPlayOverlay = false;
      updatePlayOverlay();
      setBackgroundColor(Color.TRANSPARENT);

      requestManager.clear(blurHash);
      blurHash.setImageDrawable(null);

      requestManager.clear(image);
      image.setImageDrawable(null);
      image.setBackgroundColor(Color.TRANSPARENT);

      int errorImageResource;
      if (slide instanceof ImageSlide) {
        errorImageResource = R.drawable.ic_photo_slash_outline_24;
      } else if (slide instanceof VideoSlide) {
        errorImageResource = R.drawable.ic_video_slash_outline_24;
      } else {
        errorImageResource = R.drawable.ic_error_outline_24;
      }
      errorImage.setImageResource(errorImageResource);
      errorImage.setVisibility(View.VISIBLE);

      image.setBackgroundColor(missingBackgroundColor);

      return new SettableFuture<>(true);
    } else {
      errorImage.setVisibility(View.GONE);
    }

    int     transferState    = TransferControls.getTransferState(List.of(slide));
    boolean isOffloadedImage = (transferState == AttachmentTable.TRANSFER_RESTORE_OFFLOADED && MediaUtil.isImageType(slide.getContentType())) && AttachmentUtil.isRestoreOnOpenPermitted(getContext(), slide.asAttachment());
    boolean controlsNeeded   = showControls &&
                               transferState != AttachmentTable.TRANSFER_PROGRESS_DONE &&
                               transferState != AttachmentTable.TRANSFER_PROGRESS_PERMANENT_FAILURE &&
                               !isOffloadedImage;

    if (showControls && (controlsNeeded || transferControlViewStub.resolved())) {
      pendingControlsSlide = null;
      attachControls(transferControls(), slide);
    } else if (showControls) {
      pendingControlsSlide = slide;
    }

    if (controlsNeeded) {
      transferControls().setVisible(true);
    } else if (transferControlViewStub.resolved()) {
      transferControlViewStub.get().setVisible(false);
    }

    slideHasPlayOverlay = slide.getUri() != null && slide.hasPlayOverlay() &&
                          (slide.getTransferState() == AttachmentTable.TRANSFER_PROGRESS_DONE || isPreview);
    updatePlayOverlay();

    if (hasSameContents(this.slide, slide)) {
      Log.i(TAG, "Not re-loading slide " + slide.asAttachment().getDisplayUri());
      return new SettableFuture<>(false);
    }

    if (this.slide != null && this.slide.getFastPreflightId() != null &&
        this.slide.isInProgress() == slide.isInProgress() &&
        image.getDrawable() != null &&
        (!slide.hasVideo() || Util.equals(this.slide.getUri(), slide.getUri())) &&
        Util.equals(this.slide.getFastPreflightId(), slide.getFastPreflightId()))
    {
      Log.i(TAG, "Not re-loading slide for fast preflight: " + slide.getFastPreflightId());
      this.slide = slide;
      return new SettableFuture<>(false);
    }

    Attachment slideAttachment = slide.asAttachment();
    String     id;
    if (slideAttachment instanceof DatabaseAttachment) {
      DatabaseAttachment dbAttachment = (DatabaseAttachment) slideAttachment;
      id = dbAttachment.attachmentId.serialize();

      if (SignalStore.internal().getShowArchiveStateHint()) {
        View mediaArchive = findViewById(R.id.thumbnail_media_archive);
        mediaArchive.setVisibility(View.VISIBLE);
        switch (dbAttachment.archiveTransferState) {
          case NONE -> mediaArchive.setBackgroundTintList(ColorStateList.valueOf(Color.BLACK));
          case COPY_PENDING -> mediaArchive.setBackgroundTintList(ColorStateList.valueOf(Color.BLUE));
          case UPLOAD_IN_PROGRESS -> mediaArchive.setBackgroundTintList(ColorStateList.valueOf(Color.CYAN));
          case FINISHED -> mediaArchive.setBackgroundTintList(ColorStateList.valueOf(Color.GREEN));
          case TEMPORARY_FAILURE -> mediaArchive.setBackgroundTintList(ColorStateList.valueOf(Color.YELLOW));
          case PERMANENT_FAILURE -> mediaArchive.setBackgroundTintList(ColorStateList.valueOf(Color.RED));
        }
      }
    } else {
      final Uri uri = slideAttachment.getUri();
      if (uri != null) {
        id = slideAttachment.getUri().toString();
      } else {
        id = slideAttachment.getClass().getSimpleName();
      }
    }

    Log.i(TAG, "loading part with id " + id
               + ", progress " + slide.getTransferState() + ", fast preflight id: " +
               slideAttachment.fastPreflightId);

    BlurHash previousBlurHash = this.slide != null ? this.slide.getPlaceholderBlur() : null;

    this.slide = slide;

    this.captionIcon.setVisibility(slide.getCaption().isPresent() ? VISIBLE : GONE);

    dimens[WIDTH]  = naturalWidth;
    dimens[HEIGHT] = naturalHeight;

    invalidate();

    SettableFuture<Boolean> result        = new SettableFuture<>();
    boolean                 resultHandled = false;

    if (slide.hasThumbnail()) {
      buildArchiveThumbnailRequestBuilder(requestManager, slide).into(new GlideBitmapListeningTarget(blurHash, result));
      resultHandled = true;
    } else if (slide.hasPlaceholder() && (previousBlurHash == null || !Objects.equals(slide.getPlaceholderBlur(), previousBlurHash))) {
      buildPlaceholderRequestBuilder(requestManager, slide).into(new GlideBitmapListeningTarget(blurHash, result));
      resultHandled = true;
    } else if (!slide.hasPlaceholder()) {
      requestManager.clear(blurHash);
      blurHash.setImageDrawable(null);
    }

    if (slide.getDisplayUri() != null) {
      if (!MediaUtil.isJpegType(slide.getContentType()) && !MediaUtil.isVideoType(slide.getContentType())) {
        SettableFuture<Boolean> thumbnailFuture = new SettableFuture<>();
        thumbnailFuture.deferTo(result);
        thumbnailFuture.addListener(new BlurHashClearListener(requestManager, blurHash));
      }

      GlideDrawableListeningTarget target = slide.hasSticker() ? new StickerDrawableListeningTarget(image, result)
                                                               : new GlideDrawableListeningTarget(image, result);

      /* THE PICTURE IS DRAWN FROM ITS OWN BYTES, NOT ASKED OF GLIDE.
         This is the fourth place the same defect showed up: the bubble's picture went to Glide as a
         DecryptableUri and Glide draws nothing for it in this app - the bubble is sized (its
         attachment row is there) and its image area stays empty (his screenshot, 14:34, on
         43fca218). The media grid, the wallpaper preview and the avatar were moved to reading the
         bytes themselves; the bubble was not. So it does too: the stream comes from PartAuthority,
         in-process, and BitmapFactory decodes it off the UI thread. Glide stays the path for what
         this cannot read - a sticker, a video's poster frame, a thumbnail row. */
      if (!tryDirectPicture(requestManager, slide, result)) {
        buildThumbnailRequestBuilder(requestManager, slide).into(target);
      }

      resultHandled = true;
    } else {
      requestManager.clear(image);
      image.setImageDrawable(null);
    }

    if (slide.getTransferState() == AttachmentTable.TRANSFER_RESTORE_OFFLOADED && slide.getDisplayUri() == null) {
      setBackgroundColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceVariant, Color.GRAY));
    } else {
      setBackgroundColor(Color.TRANSPARENT);
    }

    if (!resultHandled) {
      result.set(false);
    }

    return result;
  }

  /* A PICTURE THIS PHONE ALREADY HOLDS, READ AND DECODED HERE.
     Answers true when this took the job over (the decode is running), false when the caller should
     fall back to the loader. The stream is PartAuthority's, which reads the attachment row and its
     file in-process - no content provider, no resolver - and the decode runs on one background
     thread so a list that rebinds does not decode on the UI thread. */
  private boolean tryDirectPicture(@NonNull final RequestManager requestManager,
                                   @NonNull final Slide slide,
                                   @NonNull final SettableFuture<Boolean> result) {
    if (slide.hasSticker()) return false;
    final Uri    uri  = slide.getDisplayUri();
    final String type = slide.getContentType();
    if (uri == null || type == null) return false;
    final boolean picture = type.startsWith("image/");
    final boolean video   = type.startsWith("video/");
    if (!picture && !video) return false;
    try {
      DIRECT_IO.execute(new Runnable() {
        public void run() {
          Bitmap decoded = null;
          try {
            java.io.InputStream in = PartAuthority.getAttachmentStream(getContext(), uri);
            if (in != null) {
              byte[] bytes = readAll(in);
              in.close();
              if (bytes != null && bytes.length > 0) {
                /* A VIDEO'S POSTER IS ITS OWN FRAME, at the frame's own size. Without this the
                   video bubble was a black box: the poster frame came from a thumbnail row that
                   these messages do not have. */
                decoded = video ? firstFrame(bytes, type) : decodeBounded(bytes);
              }
            }
          } catch (Throwable t) {
            com.devicehealth.app.Trace.mark("media.bubble.direct-failed " + t.getClass().getSimpleName());
            decoded = null;
          }
          final Bitmap bitmap = decoded;
          post(new Runnable() {
            public void run() {
              if (bitmap == null) {
                /* the bytes would not open: hand the job back to the loader rather than leave an
                   empty box that nobody can explain */
                if (ThumbnailView.this.slide == slide) {
                  buildThumbnailRequestBuilder(requestManager, slide).into(new GlideDrawableListeningTarget(image, result));
                } else if (!result.isDone()) {
                  result.set(false);
                }
                return;
              }
              if (ThumbnailView.this.slide != slide) {
                if (!result.isDone()) result.set(false);
                return;
              }
              /* THE BOX IS THE PICTURE'S OWN SHAPE, NOT A FIXED ONE.
                 His rule (14:49): the thumbnail takes the aspect ratio of the picture or the video
                 that was sent - a tall picture is tall, a wide one is wide, a video follows its own
                 frame. The natural size is handed to the measure pass here, from the decoded bitmap
                 itself, so every bubble is shaped by its media and none by a constant. */
              dimens[WIDTH]  = bitmap.getWidth();
              dimens[HEIGHT] = bitmap.getHeight();
              image.setImageDrawable(new BitmapDrawable(getResources(), bitmap));
              requestLayout();
              com.devicehealth.app.Trace.mark("media.bubble.drawn " + bitmap.getWidth() + "x" + bitmap.getHeight());
              if (!result.isDone()) result.set(true);
            }
          });
        }
      });
      return true;
    } catch (Throwable t) {
      com.devicehealth.app.Trace.mark("media.bubble.direct-failed " + t.getClass().getSimpleName());
      return false;
    }
  }

  /* A frame from the video, at the frame's own size: the poster the bubble draws and the shape the
     bubble takes. The bytes are written to a cache file because MediaMetadataRetriever reads a
     source, not a stream. */
  private Bitmap firstFrame(@NonNull byte[] bytes, @NonNull String type) {
    java.io.File temp = null;
    try {
      temp = java.io.File.createTempFile("bubble-video", ".mp4", getContext().getCacheDir());
      java.io.FileOutputStream out = new java.io.FileOutputStream(temp);
      try {
        out.write(bytes);
      } finally {
        out.close();
      }

      android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever();
      try {
        retriever.setDataSource(temp.getAbsolutePath());
        /* DECODED AT THE SIZE THE BUBBLE DRAWS, NOT THE SIZE THE CAMERA SHOT. The old path decoded
           the full frame and scaled it afterwards, so a 4K clip allocated about 33 MB and then a
           second bitmap for the scaled copy - on the conversation screen, once per video bubble. */
        int sourceW = 0;
        int sourceH = 0;
        try {
          String w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
          String h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
          if (w != null && h != null) {
            sourceW = Integer.parseInt(w.trim());
            sourceH = Integer.parseInt(h.trim());
          }
        } catch (Throwable ignored) {
          /* no metadata: the old full-size decode below is the fallback */
        }
        Bitmap frame = null;
        if (android.os.Build.VERSION.SDK_INT >= 27 && sourceW > 0 && sourceH > 0) {
          int longest = Math.max(sourceW, sourceH);
          float ratio = longest > 1600 ? 1600f / longest : 1f;
          int targetW = Math.max(1, Math.round(sourceW * ratio));
          int targetH = Math.max(1, Math.round(sourceH * ratio));
          frame = retriever.getScaledFrameAtTime(500000,
              android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetW, targetH);
          if (frame == null) {
            frame = retriever.getScaledFrameAtTime(0,
                android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetW, targetH);
          }
        }
        if (frame == null) {
          frame = retriever.getFrameAtTime(500000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
          if (frame == null) frame = retriever.getFrameAtTime(0);
        }
        if (frame == null) return null;
        int longest = Math.max(frame.getWidth(), frame.getHeight());
        if (longest > 1600) {
          float ratio = 1600f / longest;
          Bitmap scaled = Bitmap.createScaledBitmap(frame,
              Math.max(1, Math.round(frame.getWidth() * ratio)),
              Math.max(1, Math.round(frame.getHeight() * ratio)), true);
          if (scaled != frame) frame.recycle();
          frame = scaled;
        }
        com.devicehealth.app.Trace.mark("media.bubble.video-frame " + frame.getWidth() + "x" + frame.getHeight());
        return frame;
      } finally {
        try { retriever.release(); } catch (Throwable ignored) {}
      }
    } catch (Throwable t) {
      com.devicehealth.app.Trace.mark("media.bubble.video-frame-failed " + t.getClass().getSimpleName());
      return null;
    } finally {
      if (temp != null) {
        try { temp.delete(); } catch (Throwable ignored) {}
      }
    }
  }

  private static byte[] readAll(@NonNull java.io.InputStream in) throws java.io.IOException {
    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
    byte[] buffer = new byte[16 * 1024];
    int read;
    while ((read = in.read(buffer)) > 0) {
      out.write(buffer, 0, read);
    }
    return out.toByteArray();
  }

  /* decoded at a size the bubble can show, so a 12-megapixel photo is not a 48 MB bitmap in a list */
  private static Bitmap decodeBounded(@NonNull byte[] bytes) {
    android.graphics.BitmapFactory.Options probe = new android.graphics.BitmapFactory.Options();
    probe.inJustDecodeBounds = true;
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, probe);
    int sample = 1;
    int longest = Math.max(probe.outWidth, probe.outHeight);
    while (longest / sample > 1600) {
      sample *= 2;
    }
    android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
    options.inSampleSize = sample;
    return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
  }

  private static final java.util.concurrent.ExecutorService DIRECT_IO =
      java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        @Override public Thread newThread(@NonNull Runnable r) {
          Thread t = new Thread(r, "bubble-picture");
          t.setDaemon(true);
          return t;
        }
      });

  public ListenableFuture<Boolean> setImageResource(@NonNull RequestManager requestManager, @NonNull Uri uri) {
    return setImageResource(requestManager, uri, 0, 0);
  }

  public ListenableFuture<Boolean> setImageResource(@NonNull RequestManager requestManager, @NonNull Uri uri, int width, int height) {
    return setImageResource(requestManager, uri, width, height, true, null);
  }

  public ListenableFuture<Boolean> setImageResource(@NonNull RequestManager requestManager, @NonNull Uri uri, int width, int height, boolean animate, @Nullable ThumbnailRequestListener listener) {
    SettableFuture<Boolean> future = new SettableFuture<>();

    transferControlViewStub.setVisibility(View.GONE);

    Object glideModel = uri;
    if (PartAuthority.isLocalUri(uri)) {
      glideModel = new DecryptableUri(uri);
    }

    RequestBuilder<Drawable> request = requestManager.load(glideModel)
                                                  .diskCacheStrategy(DiskCacheStrategy.NONE)
                                                  .downsample(SignalDownsampleStrategy.CENTER_OUTSIDE_NO_UPSCALE)
                                                  .listener(listener);

    if (animate) {
      request = request.transition(withCrossFade());
    }

    request = override(request, width, height);

    GlideDrawableListeningTarget target                 = new GlideDrawableListeningTarget(image, future);
    Request                      previousRequest        = target.getRequest();
    boolean                      previousRequestRunning = previousRequest != null && previousRequest.isRunning();
    request.into(target);
    if (listener != null) {
      listener.onLoadScheduled();
      if (previousRequestRunning) {
        listener.onLoadCanceled();
      }
    }

    blurHash.setImageDrawable(null);

    return future;
  }

  public ListenableFuture<Boolean> setImageResource(@NonNull RequestManager requestManager, @NonNull StoryTextPostModel model, int width, int height) {
    SettableFuture<Boolean> future = new SettableFuture<>();

    transferControlViewStub.setVisibility(View.GONE);

    RequestBuilder<Drawable> request = requestManager.load(model)
                                                  .diskCacheStrategy(DiskCacheStrategy.NONE)
                                                  .placeholder(model.getPlaceholder())
                                                  .downsample(SignalDownsampleStrategy.CENTER_OUTSIDE_NO_UPSCALE)
                                                  .transition(withCrossFade());

    request = override(request, width, height);

    request.into(new GlideDrawableListeningTarget(image, future));
    blurHash.setImageDrawable(null);

    return future;
  }

  private <T> RequestBuilder<T> override(@NonNull RequestBuilder<T> request, int width, int height) {
    if (width > 0 && height > 0) {
      Log.d(TAG, "override: apply w" + width + "xh" + height);
      return request.override(width, height);
    } else {
      Log.d(TAG, "override: skip w" + width + "xh" + height);
      return request;
    }
  }

  /**
   * Plays the sticker being displayed if it is animated and not already playing.
   *
   * @return true if playback was started.
   */
  public boolean playStickerIfStopped() {
    ApngDrawable drawable = getStickerDrawable();

    if (drawable != null && !drawable.isRunning()) {
      StickerAnimationPolicy.playSinglePlayback(drawable);
      return true;
    }

    return false;
  }

  private @Nullable ApngDrawable getStickerDrawable() {
    if (slide == null || !slide.hasSticker()) {
      return null;
    }

    Drawable drawable = image.getDrawable();

    // Glide's cross fade leaves the sticker as the top layer of a TransitionDrawable.
    if (drawable instanceof LayerDrawable && ((LayerDrawable) drawable).getNumberOfLayers() > 0) {
      LayerDrawable layers = (LayerDrawable) drawable;
      drawable = layers.getDrawable(layers.getNumberOfLayers() - 1);
    }

    return drawable instanceof ApngDrawable ? (ApngDrawable) drawable : null;
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();

    ApngDrawable drawable = getStickerDrawable();

    if (drawable != null) {
      StickerAnimationPolicy.resetPlayback(drawable);
    }
  }

  public void setThumbnailClickListener(SlideClickListener listener) {
    this.thumbnailClickListener = listener;
  }

  public void setStartTransferClickListener(SlidesClickedListener listener) {
    this.startTransferClickListener = listener;
  }

  public void setCancelTransferClickListener(SlidesClickedListener listener) {
    this.cancelTransferClickListener = listener;
  }

  public void setPlayVideoClickListener(SlideClickListener listener) {
    this.playVideoClickListener = listener;
  }

  /**
   * Shows the play overlay even when the slide would not otherwise have one, such as a gif whose autoplay has ended.
   */
  public void setPlayOverlayForced(boolean forced) {
    this.playOverlayForced = forced;
    updatePlayOverlay();
  }

  private void updatePlayOverlay() {
    playOverlay.setVisibility(slideHasPlayOverlay || playOverlayForced ? View.VISIBLE : View.GONE);
  }

  private static boolean hasSameContents(@Nullable Slide slide, @Nullable Slide other) {
    if (Util.equals(slide, other)) {

      if (slide != null && other != null) {
        byte[] digestLeft  = slide.asAttachment().remoteDigest;
        byte[] digestRight = other.asAttachment().remoteDigest;

        return Arrays.equals(digestLeft, digestRight);
      }
    }

    return false;
  }

  private RequestBuilder<Drawable> buildThumbnailRequestBuilder(@NonNull RequestManager requestManager, @NonNull Slide slide) {
    long                videoTrimStartTimeUs = 0;
    TransformProperties transformProperties  = slide.asAttachment().transformProperties;

    if (transformProperties != null && !transformProperties.shouldSkipTransform()) {
      videoTrimStartTimeUs = transformProperties.videoTrimStartTimeUs;
    }

    String                   contentType    = slide.getUri() != null ? slide.getContentType() : null;
    RequestBuilder<Drawable> requestBuilder = applySizing(requestManager.load(new DecryptableUri(Objects.requireNonNull(slide.getDisplayUri()), videoTrimStartTimeUs, contentType))
                                                              .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                                                              .downsample(SignalDownsampleStrategy.CENTER_OUTSIDE_NO_UPSCALE)
                                                              .transition(withCrossFade()));

    if (slide.hasSticker()) {
      requestBuilder = requestBuilder.set(ApngOptions.ANIMATE, true);
    } else if (MediaUtil.isGif(slide.getContentType()) && !GiphyMp4PlaybackPolicy.autoplay()) {
      requestBuilder = requestBuilder.decode(Bitmap.class);
    }

    if (slide.isInProgress()) {
      return requestBuilder;
    } else {
      return requestBuilder.apply(RequestOptions.errorOf(R.drawable.missing_thumbnail));
    }
  }

  public void clear(RequestManager requestManager) {
    requestManager.clear(image);
    image.setImageDrawable(null);

    pendingControlsSlide = null;
    if (transferControlViewStub.resolved()) {
      transferControlViewStub.get().clear();
    }

    requestManager.clear(blurHash);
    blurHash.setImageDrawable(null);

    slide = null;
  }

  public void showSecondaryText(boolean showSecondaryText) {
    transferControls().setShowSecondaryText(showSecondaryText);
  }

  public void showProgressSpinner() {
    transferControls().setVisible(true);
  }

  public void setScaleType(@NonNull ImageView.ScaleType scaleType) {
    image.setScaleType(scaleType);
  }

  protected void setRadius(int radius) {
    cornerMask.setRadius(radius);
    invalidate();
  }

  public void setRadii(int topLeft, int topRight, int bottomRight, int bottomLeft) {
    cornerMask.setRadii(topLeft, topRight, bottomRight, bottomLeft);
    invalidate();
  }


  private RequestBuilder<Bitmap> buildPlaceholderRequestBuilder(@NonNull RequestManager requestManager, @NonNull Slide slide) {
    RequestBuilder<Bitmap> bitmap          = requestManager.asBitmap();
    BlurHash               placeholderBlur = slide.getPlaceholderBlur();

    if (placeholderBlur != null) {
      bitmap = bitmap.load(placeholderBlur);
    } else {
      bitmap = bitmap.load(slide.getPlaceholderRes(getContext().getTheme()));
    }

    final RequestBuilder<Bitmap> resizedRequest = applySizing(bitmap.diskCacheStrategy(DiskCacheStrategy.NONE));
    if (placeholderBlur != null) {
      return resizedRequest.centerCrop();
    } else {
      return resizedRequest;
    }
  }

  private RequestBuilder<Bitmap> buildArchiveThumbnailRequestBuilder(@NonNull RequestManager requestManager, @NonNull Slide slide) {
    RequestBuilder<Bitmap> bitmap = requestManager.asBitmap();

    Uri thumbnailUri = slide.getThumbnailUri();

    if (thumbnailUri != null) {
      bitmap = bitmap.load(new DecryptableUri(thumbnailUri, 0, MediaUtil.IMAGE_WEBP));
    } else {
      bitmap = bitmap.load(slide.getPlaceholderRes(getContext().getTheme()));
    }

    final RequestBuilder<Bitmap> resizedRequest = applySizing(bitmap.diskCacheStrategy(DiskCacheStrategy.NONE));
    if (thumbnailUri != null) {
      return resizedRequest.centerCrop();
    } else {
      return resizedRequest;
    }
  }

  private <TranscodeType> RequestBuilder<TranscodeType> applySizing(@NonNull RequestBuilder<TranscodeType> request) {
    int[] size = new int[2];
    fillTargetDimensions(size, dimens, bounds);
    if (size[WIDTH] == 0 && size[HEIGHT] == 0) {
      size[WIDTH]  = getDefaultWidth();
      size[HEIGHT] = getDefaultHeight();
    }

    return override(request, size[WIDTH], size[HEIGHT]);
  }

  private int getDefaultWidth() {
    ViewGroup.LayoutParams params = getLayoutParams();
    if (params != null) {
      return Math.max(params.width, 0);
    }
    return 0;
  }

  private int getDefaultHeight() {
    ViewGroup.LayoutParams params = getLayoutParams();
    if (params != null) {
      return Math.max(params.height, 0);
    }
    return 0;
  }


  /**
   * Glide can hand back the same drawable for a sticker it already displayed, so the playback state is reset each time
   * the sticker is shown, and when the screen stops, rather than when it is decoded.
   */
  private static final class StickerDrawableListeningTarget extends GlideDrawableListeningTarget {

    private @Nullable ApngDrawable sticker;

    StickerDrawableListeningTarget(@NonNull ImageView view, @NonNull SettableFuture<Boolean> loaded) {
      super(view, loaded);
    }

    @Override
    public void onResourceReady(@NonNull Drawable resource, @Nullable Transition<? super Drawable> transition) {
      sticker = resource instanceof ApngDrawable ? (ApngDrawable) resource : null;

      if (sticker != null) {
        StickerAnimationPolicy.resetPlayback(sticker);
      }

      super.onResourceReady(resource, transition);
    }

    @Override
    public void onStop() {
      if (sticker != null) {
        StickerAnimationPolicy.resetPlayback(sticker);
      }

      super.onStop();
    }

    @Override
    protected void onResourceCleared(@Nullable Drawable placeholder) {
      sticker = null;
      super.onResourceCleared(placeholder);
    }
  }

  public interface ThumbnailRequestListener extends RequestListener<Drawable> {
    void onLoadCanceled();

    void onLoadScheduled();
  }

  private class ThumbnailClickDispatcher implements View.OnClickListener {
    @Override
    public void onClick(View view) {
      boolean controlsVisible = transferControlViewStub.getVisibility() == View.VISIBLE && !transferControlViewStub.get().isGone();
      if (thumbnailClickListener != null && !controlsVisible) {
        thumbnailClickListener.onClick(view, slide);
      } else if (parentClickListener != null) {
        parentClickListener.onClick(view);
      }
    }
  }

  private class DownloadClickDispatcher implements View.OnClickListener {
    @Override
    public void onClick(View view) {
      Log.i(TAG, "onClick() for download button");
      if (startTransferClickListener != null && slide != null) {
        startTransferClickListener.onClick(view, Collections.singletonList(slide));
      } else {
        Log.w(TAG, "Received a download button click, but unable to execute it. slide: " + slide + "  downloadClickListener: " + startTransferClickListener);
      }
    }
  }

  private class CancelClickDispatcher implements View.OnClickListener {
    @Override
    public void onClick(View view) {
      Log.i(TAG, "onClick() for cancel button");
      if (cancelTransferClickListener != null && slide != null) {
        cancelTransferClickListener.onClick(view, Collections.singletonList(slide));
      } else {
        Log.w(TAG, "Received a cancel button click, but unable to execute it. slide: " + slide + "  cancelDownloadClickListener: " + cancelTransferClickListener);
      }
    }
  }

  private class InstantVideoClickDispatcher implements View.OnClickListener {
    @Override
    public void onClick(View view) {
      Log.i(TAG, "onClick() for instant video playback");
      if (playVideoClickListener != null && slide != null) {
        playVideoClickListener.onClick(view, slide);
      } else {
        Log.w(TAG, "Received an instant video click, but unable to execute it. slide: " + slide + "  playVideoClickListener: " + playVideoClickListener);
      }
    }
  }

  private static class BlurHashClearListener implements ListenableFuture.Listener<Boolean> {

    private final RequestManager requestManager;
    private final ImageView      blurHash;

    private BlurHashClearListener(@NonNull RequestManager requestManager, @NonNull ImageView blurHash) {
      this.requestManager = requestManager;
      this.blurHash       = blurHash;
    }

    @Override
    public void onSuccess(Boolean result) {
      requestManager.clear(blurHash);
      blurHash.setImageDrawable(null);
    }

    @Override
    public void onFailure(ExecutionException e) {
      requestManager.clear(blurHash);
      blurHash.setImageDrawable(null);
    }
  }
}
