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

  /* OURS: their contract also reports whether this build can transcode a clip before sending it.
     Ours cannot yet, so the trim timeline asks nothing of a converter that would not run. */
  static boolean isVideoTranscodeAvailable() {
    return false;
  }
}
