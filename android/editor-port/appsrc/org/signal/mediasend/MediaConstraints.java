package org.signal.mediasend;

/*
 * OURS, not theirs.
 *
 * Their MediaConstraints interface is the media-send module's contract, and their PushMediaConstraints
 * answers it from their remote config, their transcoding config and their job queue. Their editor
 * asks it one question - how large a picture it may work on - so this is that one question, with the
 * same numbers their own high-quality level uses (their MediaConfig LEVEL_3, 4096 px).
 */

public interface MediaConstraints {
  int getImageMaxWidth();
  int getImageMaxHeight();

  /* The size ceilings the editor's validator asks about, in bytes. These are the values their own
     high-quality level allows; nothing here transcodes, so an uncompressed clip is bounded by the
     same number as a compressed one. */
  long GIF_MAX_SIZE = 25L * 1024 * 1024;
  long VIDEO_MAX_SIZE = 100L * 1024 * 1024;
  long DOCUMENT_MAX_SIZE = 100L * 1024 * 1024;

  default long getGifMaxSize() {
    return GIF_MAX_SIZE;
  }

  default long getVideoMaxSize() {
    return VIDEO_MAX_SIZE;
  }

  default long getUncompressedVideoMaxSize() {
    return getVideoMaxSize();
  }

  default long getDocumentMaxSize() {
    return DOCUMENT_MAX_SIZE;
  }

  /* OURS: their contract also reports whether this build can transcode a clip before sending it.
     Ours cannot yet, so the trim timeline asks nothing of a converter that would not run. */
  static boolean isVideoTranscodeAvailable() {
    return false;
  }

  public default boolean canResize(String a0) { return false; }

  public default Object getImageCompressionQualitySetting() { return null; }

  public default Object getImageDimensionTargets() { return null; }

  public default Object getImageMaxSize() { return null; }

  public default Object getVideoTranscodingSettings() { return null; }

  public default boolean isSatisfied(Object a0, Object a1, String a2, long a3) { return false; }
}
