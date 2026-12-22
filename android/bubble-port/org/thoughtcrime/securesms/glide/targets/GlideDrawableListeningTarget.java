package org.thoughtcrime.securesms.glide.targets;

import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.request.target.CustomViewTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.common.util.concurrent.ListenableFuture;

/**
 * OURS. A stand-in for their GlideDrawableListeningTarget, which was not carried over.
 *
 * Same shape as {@link GlideBitmapListeningTarget}, for the requests that hand back a drawable
 * rather than a bitmap. ThumbnailView extends it for stickers.
 */
public class GlideDrawableListeningTarget extends CustomViewTarget<ImageView, Drawable> {

  private final ListenableFuture<Boolean> loaded;

  public GlideDrawableListeningTarget(@NonNull ImageView view, @NonNull ListenableFuture<Boolean> loaded) {
    super(view);
    this.loaded = loaded;
  }

  @Override protected void onResourceCleared(@Nullable Drawable placeholder) {
    getView().setImageDrawable(placeholder);
  }

  @Override public void onLoadFailed(@Nullable Drawable errorDrawable) {
    loaded.cancel(false);
  }

  @Override public void onResourceReady(@NonNull Drawable resource, @Nullable Transition<? super Drawable> transition) {
    getView().setImageDrawable(resource);
    loaded.cancel(false);
  }
  public GlideDrawableListeningTarget(Object... args) { }
}
