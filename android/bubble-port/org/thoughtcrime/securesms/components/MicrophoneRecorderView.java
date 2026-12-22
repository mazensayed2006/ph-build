package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/**
 * OURS. A stand-in for MicrophoneRecorderView, which this tree does not carry.
 *
 * The composer's layout nests the record button inside it, and InputPanel drives it: lock, unlock,
 * cancel, save, and the two questions it asks about whether a recording is running. Recording is
 * deferred in this build, so every one of those answers is "no" and nothing is drawn.
 */
public class MicrophoneRecorderView extends FrameLayout {

  /** their slide animation, which the input panel reads for its own transitions */
  public static final long ANIMATION_DURATION = 200L;

  public MicrophoneRecorderView(Context context) { super(context); }

  public MicrophoneRecorderView(Context context, AttributeSet attrs) { super(context, attrs); }

  public MicrophoneRecorderView(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

  public void setHandler(Object handler) { }

  public void cancelAction(boolean something) { }

  public void saveAction() { }

  public void unlockAction() { }

  public boolean isRecordingLocked() { return false; }

  public boolean isRecording() { return false; }

  /** the view the panel swaps in while a note is being held */
  public android.view.View getInput() { return null; }
}
