package org.thoughtcrime.securesms.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.core.content.ContextCompat;

/**
 * OURS. The three dots that say the other phone is typing.
 *
 * The call sites are theirs and were already written: [ConversationTypingView] asks it to start when
 * a typist appears, to stop when the last one goes, and for a tint that follows the bubble it sits
 * in; the conversation list item does the same from `conversation_list_item_view.xml`. What was
 * missing was the view itself - `isActive()` answered false and both animation calls were empty, so
 * the bubble was drawn with three still dots that never pulsed.
 *
 * Nothing here is theirs: Signal's own class is a view with its own drawable and a handler loop, and
 * this tree does not carry it. Three round views and one repeating animator say the same thing in a
 * way that cannot leak a resource name, and the state they expose is exactly the three methods the
 * call sites use.
 *
 * The dots are staggered by a third of the cycle, so one is always rising while the others rest:
 * a wave travelling across the bubble, which is what the screen is meant to show.
 */
public class TypingIndicatorView extends FrameLayout {

  private static final int   DOT_COUNT     = 3;
  private static final long  CYCLE_MS      = 1200L;
  private static final float RESTING_ALPHA = 0.35f;
  private static final float RISE_DP       = 2f;
  private static final int   DOT_DP        = 6;
  private static final int   GAP_DP        = 3;

  private final View[]  dots    = new View[DOT_COUNT];
  private final float   density = getResources().getDisplayMetrics().density;

  private ValueAnimator animator;
  private boolean       active;

  public TypingIndicatorView(Context context) {
    this(context, null);
  }

  public TypingIndicatorView(Context context, AttributeSet attrs) {
    this(context, attrs, 0);
  }

  public TypingIndicatorView(Context context, AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);

    buildDots();
    applyThemeTint();
  }

  private void buildDots() {
    LinearLayout row = new LinearLayout(getContext());
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER);

    int size = Math.round(DOT_DP * density);
    int gap  = Math.round(GAP_DP * density);

    for (int i = 0; i < DOT_COUNT; i++) {
      View dot = new View(getContext());

      GradientDrawable shape = new GradientDrawable();
      shape.setShape(GradientDrawable.OVAL);
      dot.setBackground(shape);

      LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
      if (i > 0) {
        params.setMarginStart(gap);
      }

      row.addView(dot, params);
      dots[i] = dot;
    }

    addView(row, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
  }

  /**
   * The colour the dots are drawn in before a call site sets one. The bubble tint arrives from
   * [ConversationTypingView] on every typist change; this is only what a caller that never sets one
   * sees, and it follows the theme rather than a colour written here.
   */
  private void applyThemeTint() {
    TypedValue value = new TypedValue();

    if (!getContext().getTheme().resolveAttribute(android.R.attr.textColorSecondary, value, true)) {
      return;
    }

    if (value.resourceId != 0) {
      setDotTint(ContextCompat.getColor(getContext(), value.resourceId));
    } else if (value.data != 0) {
      setDotTint(value.data);
    }
  }

  /** Theirs: the bubble decides the colour, the wallpaper decides which colour. */
  public void setDotTint(int color) {
    for (View dot : dots) {
      if (dot != null && dot.getBackground() instanceof GradientDrawable) {
        ((GradientDrawable) dot.getBackground().mutate()).setColor(color);
      }
    }
  }

  /** True while the dots are moving. [ConversationTypingView] asks this to know if it is showing. */
  public boolean isActive() {
    return active;
  }

  /** Idempotent: a second call while it is already running changes nothing. */
  public void startAnimation() {
    if (active) {
      return;
    }

    active = true;

    if (animator == null) {
      animator = ValueAnimator.ofFloat(0f, 1f);
      animator.setDuration(CYCLE_MS);
      animator.setRepeatCount(ValueAnimator.INFINITE);
      animator.setInterpolator(new LinearInterpolator());
      animator.addUpdateListener(animation -> step((float) animation.getAnimatedValue()));
    }

    animator.start();
  }

  /** Idempotent, and puts the dots back at rest so a stopped bubble does not hold a raised dot. */
  public void stopAnimation() {
    if (!active) {
      return;
    }

    active = false;

    if (animator != null) {
      animator.cancel();
    }

    step(0f);
  }

  @Override
  protected void onDetachedFromWindow() {
    super.onDetachedFromWindow();
    stopAnimation();
  }

  /**
   * One frame of the wave. [progress] runs 0 to 1 over one cycle; each dot is a third of a cycle
   * behind the one before it, and rises for half its own phase and falls for the other half.
   */
  private void step(float progress) {
    float rise = RISE_DP * density;

    for (int i = 0; i < DOT_COUNT; i++) {
      float phase = (progress + (i / (float) DOT_COUNT)) % 1f;
      float lift  = phase < 0.5f ? phase * 2f : (1f - phase) * 2f;

      dots[i].setTranslationY(-rise * lift);
      dots[i].setAlpha(RESTING_ALPHA + (1f - RESTING_ALPHA) * lift);
    }
  }
}
