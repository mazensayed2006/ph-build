package org.signal.imageeditor.core;

import android.graphics.RectF;

/** Renderer that can maintain a "selected" state. Theirs (SelectableRenderer.kt). */
public interface SelectableRenderer extends Renderer {
  void onSelected(boolean selected);

  /** The sub bounds in local coordinates, for a selection shown smaller than full bounds. */
  void getSelectionBounds(RectF bounds);
}
