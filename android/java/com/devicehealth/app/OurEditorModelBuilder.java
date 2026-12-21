package com.devicehealth.app;

/*
 * OURS, not theirs - but written to their own recipe, not invented.
 *
 * Their editor takes the picture as an EditorModel with an image element in it. Their own demo host
 * (demo/image-editor, MainActivity.initialModel) builds one exactly this way: EditorModel.create,
 * then an EditorElement wrapped around a renderer, marked not selectable, added with addElement.
 * The only thing we choose is the renderer, and it is their own UriGlideRenderer - the same class
 * their editor uses for a picture on disk.
 */

import android.net.Uri;

import androidx.annotation.ColorInt;

import org.signal.imageeditor.core.model.EditorElement;
import org.signal.imageeditor.core.model.EditorModel;
import org.signal.imageeditor.core.renderers.UriGlideRenderer;

public final class OurEditorModelBuilder {

  private OurEditorModelBuilder() {
  }

  /** The model plus the image element inside it, which their rotation dial needs to reach. */
  public static final class Built {
    public final EditorModel   model;
    public final EditorElement mainImage;

    Built(EditorModel model, EditorElement mainImage) {
      this.model     = model;
      this.mainImage = mainImage;
    }
  }

  /**
   * Their send constraints bound the editor's working bitmap (MediaSendFlowViewModel.kt:552-561:
   * "Bounded to what we would ever send, since an unbounded decode of something like a 50MP photo
   * produces a bitmap too large for a Canvas"), and their own level for a high-quality photo is
   * 4096 px (PushMediaConstraints LEVEL_3, cited in our page at src/app.js PHQ). The picture's own
   * size is used up to that bound - never a smaller fixed number, which is what capped the editor
   * at 2048 before and made every saved shot soft.
   */
  public static final int MAX_EDIT_DIMENSION = 4096;

  public static Built forImage(Uri uri, @ColorInt int blackoutColor) {
    return forImage(uri, blackoutColor, null);
  }

  /** The same, with their load-listener slot filled. */
  public static Built forImage(Uri uri, @ColorInt int blackoutColor,
                               com.bumptech.glide.request.RequestListener<android.graphics.Bitmap> listener) {
    int[] size = photoSize(uri);
    int   cap  = MAX_EDIT_DIMENSION;
    int   maxW = size[0];
    int   maxH = size[1];
    if (Math.max(maxW, maxH) > cap) {
      float s = cap / (float) Math.max(maxW, maxH);
      maxW = Math.max(1, Math.round(maxW * s));
      maxH = Math.max(1, Math.round(maxH * s));
    }
    return forImage(uri, maxW, maxH, blackoutColor, listener);
  }

  /** The picture's own pixel size, read from the file header, no decode. */
  private static int[] photoSize(Uri uri) {
    try (java.io.InputStream in = new java.io.FileInputStream(new java.io.File(uri.getPath()))) {
      android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      android.graphics.BitmapFactory.decodeStream(in, null, o);
      if (o.outWidth > 0 && o.outHeight > 0) return new int[]{ o.outWidth, o.outHeight };
    } catch (Throwable t) { }
    return new int[]{ MAX_EDIT_DIMENSION, MAX_EDIT_DIMENSION };
  }

  public static Built forImage(Uri uri, int maxWidth, int maxHeight, @ColorInt int blackoutColor) {
    return forImage(uri, maxWidth, maxHeight, blackoutColor, null);
  }

  /**
   * The same, with their own load listener slot (their fragment passes one here too,
   * ImageEditorFragment.java:279). Ours reports a load failure instead of leaving the canvas
   * silently empty: a picture that never arrives is otherwise indistinguishable from a dead screen.
   */
  public static Built forImage(Uri uri, int maxWidth, int maxHeight, @ColorInt int blackoutColor,
                               com.bumptech.glide.request.RequestListener<android.graphics.Bitmap> listener) {
    EditorModel model = EditorModel.create(blackoutColor);

    EditorElement image = new EditorElement(new UriGlideRenderer(uri, false, maxWidth, maxHeight,
            UriGlideRenderer.STRONG_BLUR, listener));
    image.getFlags().setSelectable(false).persist();
    model.addElement(image);

    return new Built(model, image);
  }
}
