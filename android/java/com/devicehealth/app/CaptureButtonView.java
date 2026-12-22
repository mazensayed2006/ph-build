package com.devicehealth.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Their capture button, drawn from their own numbers.
 *
 * feature/camera/src/main/java/org/signal/camera/hud/CaptureButton.kt:66-104:
 * the outer circle is 76dp and every state shares it; the inner shape is 64dp idle, 56dp under a
 * finger, stays at 56dp while a held recording runs, and becomes a 44dp rounded square with 10dp
 * corners once the recording is locked. The press is a scale of the same two sizes, the shape
 * springs (dampingRatio MediumBouncy, stiffness Medium - drawn here with an overshoot curve), and
 * the colour moves over 200ms (ColorSpec = tween 200).
 *
 * The colours are theirs too, read from res/values/camera_colors.xml and not written here:
 * CameraHud_control_background for the ring, CameraHud_control_foreground for the idle shape,
 * CameraHud_control_red_background for a recording.
 */
public class CaptureButtonView extends View {

  public static final int IDLE = 0, PRESSED = 1, HELD = 2, LOCKED = 3;

  private static final float OUTER_DP = 76f;
  private static final float IDLE_DP = 64f;
  private static final float PRESSED_DP = 56f;
  private static final float LOCKED_DP = 44f;
  private static final float LOCKED_CORNER_DP = 10f;

  private final int colourRing;
  private final int colourIdle;
  private final int colourRecord;

  private static final long SHAPE_MS = 220;
  private static final long COLOR_MS = 200;

  private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF box = new RectF();
  private final ArgbEvaluator argb = new ArgbEvaluator();

  private float sizeDp = IDLE_DP;
  private float cornerDp = 0f;
  private int colour;
  private int state = IDLE;

  private ValueAnimator shapeAnim, cornerAnim, colourAnim;

  public CaptureButtonView(Context c) {
    super(c);
    colourRing = c.getResources().getColor(R.color.CameraHud_control_background, c.getTheme());
    colourIdle = c.getResources().getColor(R.color.CameraHud_control_foreground, c.getTheme());
    colourRecord = c.getResources().getColor(R.color.CameraHud_control_red_background, c.getTheme());
    colour = colourIdle;
    ringPaint.setColor(colourRing);
    fillPaint.setColor(colourIdle);
    setClickable(true);
    setFocusable(true);
  }

  public int getState() { return state; }

  public void setState(int s) {
    if (s == state) return;
    state = s;
    float targetSize = s == LOCKED ? LOCKED_DP : (s == IDLE ? IDLE_DP : PRESSED_DP);
    float targetCorner = s == LOCKED ? LOCKED_CORNER_DP : 0f;
    int targetColour = (s == HELD || s == LOCKED) ? colourRecord : colourIdle;
    animateSize(targetSize);
    animateCorner(targetCorner);
    animateColour(targetColour);
  }

  private void animateSize(float target) {
    if (shapeAnim != null) shapeAnim.cancel();
    shapeAnim = ValueAnimator.ofFloat(sizeDp, target);
    shapeAnim.setDuration(SHAPE_MS);
    /* their spring overshoots a little as it settles */
    shapeAnim.setInterpolator(new OvershootInterpolator(1.1f));
    shapeAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
      public void onAnimationUpdate(ValueAnimator a) {
        sizeDp = (Float) a.getAnimatedValue();
        invalidate();
      }
    });
    shapeAnim.start();
  }

  private void animateCorner(float target) {
    if (cornerAnim != null) cornerAnim.cancel();
    cornerAnim = ValueAnimator.ofFloat(cornerDp, target);
    cornerAnim.setDuration(SHAPE_MS);
    cornerAnim.setInterpolator(new LinearInterpolator());
    cornerAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
      public void onAnimationUpdate(ValueAnimator a) {
        cornerDp = (Float) a.getAnimatedValue();
        invalidate();
      }
    });
    cornerAnim.start();
  }

  private void animateColour(int target) {
    if (colourAnim != null) colourAnim.cancel();
    colourAnim = ValueAnimator.ofObject(argb, colour, target);
    colourAnim.setDuration(COLOR_MS);
    colourAnim.setInterpolator(new LinearInterpolator());
    colourAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
      public void onAnimationUpdate(ValueAnimator a) {
        colour = (Integer) a.getAnimatedValue();
        invalidate();
      }
    });
    colourAnim.start();
  }

  private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

  @Override
  protected void onDraw(Canvas canvas) {
    float cx = getWidth() / 2f, cy = getHeight() / 2f;
    canvas.drawCircle(cx, cy, dp(OUTER_DP) / 2f, ringPaint);
    float inner = dp(sizeDp);
    float corner = dp(cornerDp);
    fillPaint.setColor(colour);
    if (corner > 0.5f) {
      box.set(cx - inner / 2f, cy - inner / 2f, cx + inner / 2f, cy + inner / 2f);
      canvas.drawRoundRect(box, corner, corner, fillPaint);
    } else {
      canvas.drawCircle(cx, cy, inner / 2f, fillPaint);
    }
  }
}
