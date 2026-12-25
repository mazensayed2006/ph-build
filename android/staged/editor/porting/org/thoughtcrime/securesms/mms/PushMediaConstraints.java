package org.thoughtcrime.securesms.mms;

/*
 * OURS, not theirs.
 *
 * Their PushMediaConstraints (167 lines) reads their remote config, their transcoding settings and
 * their job queue. Their editor uses it for one thing: the largest picture it may edit, chosen by
 * send quality (ImageEditorFragment.java:213-216). This answers that with their own numbers - the
 * high-quality level is 4096 px on the long edge (their MediaConfig LEVEL_3), the standard level
 * 1600 px - so nothing about the editor's resolution changes from what they do.
 */

import org.signal.core.models.media.SentMediaQuality;
import org.signal.mediasend.MediaConstraints;

public class PushMediaConstraints implements MediaConstraints {

  private final int maxDimension;

  public PushMediaConstraints(SentMediaQuality quality) {
    this.maxDimension = quality == SentMediaQuality.HIGH ? 4096 : 1600;
  }

  @Override
  public int getImageMaxWidth() {
    return maxDimension;
  }

  @Override
  public int getImageMaxHeight() {
    return maxDimension;
  }
}
