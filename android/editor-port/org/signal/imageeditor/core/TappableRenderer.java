package org.signal.imageeditor.core;

/** A renderer that can handle a tap event. Theirs (TappableRenderer.kt). */
public interface TappableRenderer extends Renderer {
  void onTapped();
}
