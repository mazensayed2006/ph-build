package org.thoughtcrime.securesms.util;

/*
 * OURS, not theirs.
 *
 * Their MediaUtil is 616 lines of MMS and media-type plumbing. Their editor uses exactly one thing
 * from it - the JPEG mime type it puts on the attachment record when the editor saves (see
 * ImageEditorFragment.java:629) - so that is all this answers. Anything else here is a bug.
 */

public final class MediaUtil {
  public static final String IMAGE_JPEG = "image/jpeg";

  private MediaUtil() {
  }
}
