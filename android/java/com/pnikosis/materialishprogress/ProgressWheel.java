package com.pnikosis.materialishprogress;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

/**
 * OURS. A stand-in for the ProgressWheel library, which this build does not depend on.
 *
 * Two ported layouts name it and two views keep a reference to it. It is a real View so the
 * layouts inflate, and it draws nothing: a spinner that never appears is the honest state of a
 * build with no progress-wheel library in it.
 */
public class ProgressWheel extends View {

  public ProgressWheel(Context context) { super(context); }
  public ProgressWheel(Context context, AttributeSet attrs) { super(context, attrs); }
  public ProgressWheel(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

  public void setProgress(float progress) {}
  public float getProgress() { return 0f; }
  public void spin() {}
  public void stopSpinning() {}
  public boolean isSpinning() { return false; }
  public void setInstantProgress(float progress) {}
  public void setBarColor(int color) {}
  public void setRimColor(int color) {}
  public void setBarWidth(int width) {}
}
