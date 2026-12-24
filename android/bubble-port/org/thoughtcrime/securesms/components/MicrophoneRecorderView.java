/*
 * OURS. The record button's real behaviour: press to record, slide left to cancel, slide up to lock.
 *
 * This class used to be a stand-in that answered "no" to everything, so the composer's microphone was
 * a button that did nothing. The recorder itself was never missing - `AudioRecorder` is in the tree,
 * and `InputPanel` already implements `AudioRecordingHandler` and draws the timer, the slide-to-cancel
 * row and the locked state. What was missing is the piece between them: the view that turns a touch
 * into `startRecording`, `stopRecording` and `discardRecording`, and that tells the panel which of
 * those happened.
 *
 * So this is that piece, and only that piece:
 *
 * - a press starts the recorder (`AudioRecorder`, with the panel as its handler), after checking the
 *   microphone permission - the panel asks for it through `onRecordPermissionRequired`;
 * - a drag to the left marks the note as cancelled and keeps the panel's slide row moving;
 * - a drag upwards locks the note: the small round stop button appears and the finger can lift;
 * - releasing a note that was not cancelled saves it - `stopRecording` writes the draft the
 *   conversation already observes - and tells the panel `onRecordSaved`;
 * - a note that was cancelled is discarded, never saved, and the panel is told why.
 *
 * Nothing here writes a draft, sends a message or touches the store: the recorder does the first, and
 * the conversation screen owns the rest.
 */

package org.thoughtcrime.securesms.components;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.core.content.ContextCompat;

import com.devicehealth.app.Trace;

import org.signal.core.util.logging.Log;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.audio.AudioRecorder;
import org.thoughtcrime.securesms.audio.AudioRecordingHandler;

import io.reactivex.rxjava3.disposables.Disposable;

public class MicrophoneRecorderView extends FrameLayout {

  private static final String TAG = Log.tag(MicrophoneRecorderView.class);

  /** their slide animation, which the input panel reads for its own transitions */
  public static final long ANIMATION_DURATION = 200L;

  /** how far the finger has to travel before the note is cancelled, or locked */
  private static final float CANCEL_DISTANCE_DP = 80f;
  private static final float LOCK_DISTANCE_DP   = 60f;

  private AudioRecordingHandler handler;
  private AudioRecorder         recorder;
  private Disposable            starting;

  private boolean recording;
  private boolean locked;
  private boolean canceled;

  private float downX;
  private float downY;

  private View toggle;
  private View lockTarget;
  private View fab;

  public MicrophoneRecorderView(Context context) {
    this(context, null);
  }

  public MicrophoneRecorderView(Context context, AttributeSet attrs) {
    this(context, attrs, 0);
  }

  public MicrophoneRecorderView(Context context, AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);
  }

  @Override
  protected void onFinishInflate() {
    super.onFinishInflate();

    toggle     = findViewById(R.id.quick_audio_toggle);
    lockTarget = findViewById(R.id.lock_drop_target);
    fab        = findViewById(R.id.quick_audio_fab);

    if (toggle != null) {
      toggle.setOnTouchListener((view, event) -> onToggleTouch(event));
    }

    /* while a note is locked the round button is the way to finish it */
    if (fab != null) {
      fab.setOnClickListener(view -> {
        if (recording && locked) saveAction();
      });
    }
  }

  /** The panel, which is also the recorder's own handler: it draws the state this view reports. */
  public void setHandler(AudioRecordingHandler handler) {
    this.handler = handler;
  }

  public boolean isRecording() {
    return recording;
  }

  public boolean isRecordingLocked() {
    return locked;
  }

  /** The view the panel swaps in while a note is being held: the button under the finger. */
  public View getInput() {
    return toggle;
  }

  /**
   * The whole gesture, in one place. Every branch ends with the panel being told what happened, and
   * the recorder being either stopped or discarded - never both, never neither.
   */
  private boolean onToggleTouch(MotionEvent event) {
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        if (locked) {
          saveAction();
          return true;
        }
        downX = event.getRawX();
        downY = event.getRawY();
        canceled = false;
        start();
        return true;

      case MotionEvent.ACTION_MOVE: {
        if (!recording || locked) return true;

        float dx = event.getRawX() - downX;
        float dy = event.getRawY() - downY;

        if (dy < -dp(LOCK_DISTANCE_DP)) {
          unlockAction();
          return true;
        }

        if (dx < -dp(CANCEL_DISTANCE_DP)) {
          canceled = true;
        }

        if (handler != null) {
          handler.onRecordMoved(dx, event.getRawX());
        }
        return true;
      }

      case MotionEvent.ACTION_UP:
        if (!recording || locked) return true;

        if (canceled) {
          cancelAction(true);
          return true;
        }

        /* the panel decides what a release means - a tap that was too short is cancelled, a longer
           note is finished - and then calls saveAction() or cancelAction() back on this view */
        if (handler != null) handler.onRecordReleased();

        /* and if nothing came back, the note is finished rather than left recording */
        postDelayed(() -> { if (recording && !locked) saveAction(); }, 500L);
        return true;

      case MotionEvent.ACTION_CANCEL:
        if (recording && !locked) cancelAction(false);
        return true;

      default:
        return true;
    }
  }

  private void start() {
    if (recording) return;

    if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
      if (handler != null) handler.onRecordPermissionRequired();
      return;
    }

    try {
      if (recorder == null) {
        recorder = new AudioRecorder(getContext(), handler);
      }

      recording = true;
      locked    = false;
      canceled  = false;

      Trace.mark("voice.record.start");

      if (handler != null) handler.onRecordPressed();

      starting = recorder.startRecording().subscribe(
        draft -> { },
        throwable -> {
          Log.w(TAG, "the recorder did not start", throwable);
          Trace.fail("voice.record.start", throwable);
          recording = false;
          if (handler != null) handler.onRecorderAlreadyInUse();
        }
      );
    } catch (Throwable t) {
      /* a device that refuses the microphone refuses at the recorder, not at the button */
      Log.w(TAG, "the recorder could not be created", t);
      Trace.fail("voice.record.start", t);
      recording = false;
      if (handler != null) handler.onRecorderAlreadyInUse();
    }
  }

  /** Finish the note: the recorder writes the draft the conversation is already watching. */
  public void saveAction() {
    if (!recording) return;

    recording = false;
    locked    = false;
    canceled  = false;

    disposeStarting();
    showFab(false);

    Trace.mark("voice.record.saved");

    try {
      if (recorder != null) recorder.stopRecording();
    } catch (Throwable t) {
      Log.w(TAG, "the recording could not be stopped", t);
      Trace.fail("voice.record.saved", t);
    }

    if (handler != null) handler.onRecordSaved();
  }

  /** Throw the note away. A press that was never recording has nothing to cancel. */
  public void cancelAction(boolean byUser) {
    if (!recording) return;

    recording = false;
    locked    = false;
    canceled  = false;

    disposeStarting();
    showFab(false);

    Trace.mark("voice.record.cancel");

    try {
      if (recorder != null) recorder.discardRecording();
    } catch (Throwable t) {
      Log.w(TAG, "the recording could not be discarded", t);
    }

    if (handler != null) handler.onRecordCanceled(byUser);
  }

  /** The finger went up far enough: the note keeps recording without it. */
  public void unlockAction() {
    if (!recording || locked) return;

    locked = true;
    showFab(true);

    if (handler != null) handler.onRecordLocked();
  }

  private void showFab(boolean visible) {
    if (fab != null) fab.setVisibility(visible ? View.VISIBLE : View.GONE);
    if (lockTarget != null && visible) lockTarget.setVisibility(View.GONE);
  }

  private void disposeStarting() {
    if (starting != null) {
      try { starting.dispose(); } catch (Throwable t) { }
      starting = null;
    }
  }

  private float dp(float value) {
    return value * getResources().getDisplayMetrics().density;
  }

  @Override
  protected void onDetachedFromWindow() {
    /* leaving the screen mid-note: nothing is kept, and the recorder is not left running */
    if (recording) cancelAction(false);
    disposeStarting();
    super.onDetachedFromWindow();
  }
}
