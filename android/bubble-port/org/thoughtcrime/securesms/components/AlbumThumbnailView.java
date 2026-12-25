package org.thoughtcrime.securesms.components;


/**
 * OURS. A stand-in for AlbumThumbnailView, which this tree does not carry.
 *
 * A layout names it, so the class has to exist for the build to get past inflation. The members
 * below are the ones the call sites use; nothing here draws anything.
 */
public class AlbumThumbnailView extends android.widget.FrameLayout {

  public AlbumThumbnailView(android.content.Context context) { super(context); }

  public AlbumThumbnailView(android.content.Context context, android.util.AttributeSet attrs) { super(context, attrs); }

  public AlbumThumbnailView(android.content.Context context, android.util.AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }
}
