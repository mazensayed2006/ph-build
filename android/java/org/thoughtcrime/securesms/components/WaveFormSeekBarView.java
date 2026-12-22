package org.thoughtcrime.securesms.components;

/**
 * OURS. A stand-in for WaveFormSeekBarView, which this tree does not carry.
 *
 * A layout or a generated binding names it, so the class has to exist for the build to get past
 * inflation. It draws nothing; members are added as the call sites name them.
 */
public class WaveFormSeekBarView extends androidx.appcompat.widget.AppCompatSeekBar {

  public WaveFormSeekBarView(android.content.Context context) { super(context); }

  public WaveFormSeekBarView(android.content.Context context, android.util.AttributeSet attrs) { super(context, attrs); }

  public WaveFormSeekBarView(android.content.Context context, android.util.AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

  public void setColors(int a0, int a1, int a2) { }

  public void setWaveData(Object a0) { }

  public void setWaveMode(boolean a0) { }
}
