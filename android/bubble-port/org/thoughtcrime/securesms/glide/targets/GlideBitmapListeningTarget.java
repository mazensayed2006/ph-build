package org.thoughtcrime.securesms.glide.targets;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.request.target.CustomViewTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.common.util.concurrent.ListenableFuture;

/**
 * OURS. A stand-in for their GlideBitmapListeningTarget, which was not carried over.
 *
 * Their version draws the loaded bitmap into the view and then marks the future done, so the caller
 * knows the thumbnail arrived. This one does the same: it is small enough to keep whole, and a
 * thumbnail that never resolves would leave the conversation waiting on a spinner.
 */
public class GlideBitmapListeningTarget extends CustomViewTarget<ImageView, Bitmap> {

  private final ListenableFuture<Boolean> loaded;

  public GlideBitmapListeningTarget(@NonNull ImageView view, @NonNull ListenableFuture<Boolean> loaded) {
    super(view);
    this.loaded = loaded;
  }

  @Override protected void onResourceCleared(@Nullable Drawable placeholder) {
    getView().setImageDrawable(placeholder);
  }

  @Override public void onLoadFailed(@Nullable Drawable errorDrawable) {
    loaded.cancel(false);
  }

  @Override public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
    getView().setImageBitmap(resource);
    loaded.cancel(false);
  }
  public GlideBitmapListeningTarget(Object... args) { }
}
