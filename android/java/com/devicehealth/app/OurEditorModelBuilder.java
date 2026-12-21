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

  public static EditorModel forImage(Uri uri, int maxWidth, int maxHeight, @ColorInt int blackoutColor) {
    EditorModel model = EditorModel.create(blackoutColor);

    EditorElement image = new EditorElement(new UriGlideRenderer(uri, false, maxWidth, maxHeight));
    image.getFlags().setSelectable(false).persist();
    model.addElement(image);

    return model;
  }
}
