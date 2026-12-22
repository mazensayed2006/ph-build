package org.thoughtcrime.securesms.components;

/**
 * OURS. A stand-in for their LinkPreviewViewThumbnailState, which was never ported.
 *
 * The link preview keeps this to remember how its thumbnail was last drawn. Nothing in this build
 * reads it, but the type is named by a field and a missing class stops the build.
 */
public class LinkPreviewViewThumbnailState {

  public boolean isVisible;
  public boolean hasThumbnail;
  public int     width;
  public int     height;
  public LinkPreviewViewThumbnailState(Object... args) { }

  public void applyState(Object a0) { }

  public org.thoughtcrime.securesms.mms.SlidesClickedListener getDownloadListener() { return null; }

  public LinkPreviewViewThumbnailState withDownloadListener(org.thoughtcrime.securesms.mms.SlidesClickedListener a0) { return this; }

  /** Theirs: the same state with the four corner radii replaced. */
  public LinkPreviewViewThumbnailState copy(int topLeft,
                                            int topRight,
                                            int bottomRight,
                                            int bottomLeft,
                                            org.thoughtcrime.securesms.mms.SlidesClickedListener downloadListener) {
    return this;
  }
}
