package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewpager.widget.ViewPager;

/**
 * OURS. A ViewPager that stops swiping while it is disabled.
 *
 * The media overview declares this class in its layout and it was never ported: the screen threw
 * `ClassNotFoundException: org.thoughtcrime.securesms.components.ControllableViewPager` the moment it
 * opened, because a layout tag is resolved by name at inflate time and nothing in the tree answered
 * to that name. Their own version extends HackyViewPager, which this tree does not carry either, so
 * this one sits directly on ViewPager and keeps the part the overview uses: the pager goes still
 * while a multi-select is running, and swipes normally otherwise.
 */
public class ControllableViewPager extends ViewPager {

  public ControllableViewPager(@NonNull Context context) {
    super(context);
  }

  public ControllableViewPager(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
  }

  @Override
  public boolean onTouchEvent(MotionEvent ev) {
    return isEnabled() && super.onTouchEvent(ev);
  }

  @Override
  public boolean onInterceptTouchEvent(MotionEvent ev) {
    return isEnabled() && super.onInterceptTouchEvent(ev);
  }
}
