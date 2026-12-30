package org.thoughtcrime.securesms.conversation

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.content.ContextCompat
import com.devicehealth.app.R
import org.thoughtcrime.securesms.components.menu.ActionItem
import org.thoughtcrime.securesms.components.menu.ContextMenuList

/**
 * The context menu shown after long pressing a message in ConversationActivity.
 */
class ConversationContextMenu(
  private val anchor: View,
  items: List<ActionItem>,
  /**
   * A press that landed outside this popup but on the emoji strip, in the popup's own coordinates.
   * True means the overlay took it and the popup must NOT dismiss.
   */
  private val onOutsideTouchOnStrip: ((MotionEvent) -> Boolean)? = null
) : PopupWindow(
  LayoutInflater.from(anchor.context).inflate(R.layout.signal_context_menu, null),
  ViewGroup.LayoutParams.WRAP_CONTENT,
  ViewGroup.LayoutParams.WRAP_CONTENT
) {

  val context: Context = anchor.context

  private val contextMenuList = ContextMenuList(
    recyclerView = contentView.findViewById(R.id.signal_context_menu_list),
    onItemClick = { dismiss() }
  )

  init {
    setBackgroundDrawable(ContextCompat.getDrawable(context, R.drawable.signal_context_menu_background))
    animationStyle = R.style.ConversationContextMenuAnimation

    isFocusable = false
    isOutsideTouchable = true

    elevation = 20f

    /* OURS: NO TOUCH INTERCEPTOR, AND THAT IS THE FIX FOR "TAPPING OUTSIDE DOES NOTHING".
     *
     * This used to return true for ACTION_OUTSIDE. A popup's touch interceptor runs before the
     * popup's own touch handling, and returning true ends the event there - so the one event that
     * dismisses a non-focusable popup was swallowed and the menu stayed on screen for ever. Nothing
     * else in the app dismisses it: the overlay's own gesture relay only sees the scrubber's drags.
     *
     * With the interceptor gone, ACTION_OUTSIDE reaches PopupDecorView.onTouchEvent, which dismisses -
     * and the dismiss listener the controller sets on this menu takes the reaction strip with it.
     *
     * 30/12, AND THE INTERCEPTOR IS BACK, NARROWLY. The strip is NOT in this popup: it is drawn by the
     * overlay (ChatReactionOverlayController holds it and places it), so a press on an emoji arrives
     * here as ACTION_OUTSIDE and dismissed the whole menu before the emoji was ever committed - which
     * is what he saw: "the menu treats it as a tap in the chat, so it throws me out". The interceptor
     * below claims exactly one kind of event, an ACTION_OUTSIDE whose point is inside the strip's
     * rectangle, and hands it to the overlay to commit. Every other ACTION_OUTSIDE returns false and
     * dismisses as it did before, so the fix that removed the old interceptor still holds.
     */
    if (onOutsideTouchOnStrip != null) {
      /* PopupWindow's interceptor is a View.OnTouchListener: it hands over the decor view and the
         event, and only the event is ours. The first version of this took one argument and did not
         compile - the compiler said so in the gate rather than in a build, which is the right place. */
      setTouchInterceptor { _, event ->
        event.action == MotionEvent.ACTION_OUTSIDE && onOutsideTouchOnStrip(event)
      }
    }

    contextMenuList.setItems(items)

    contentView.measure(
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    )
  }

  fun getMaxWidth(): Int = contentView.measuredWidth
  fun getMaxHeight(): Int = contentView.measuredHeight

  /**
   * OURS: placed where the overlay measured it, in window coordinates.
   *
   * `showAsDropDown` measures its offsets from the ANCHOR'S BOTTOM, not its top-left, so the menu
   * landed a whole anchor-height below the point the placement had worked out - and because the anchor
   * is the conversation view, that point is fixed, which is why the menu looked pinned to the screen
   * instead of belonging to the message he long-pressed.
   *
   * `showAtLocation` takes the window's own coordinates, which is exactly what the placement produces.
   */
  fun show(windowX: Int, windowY: Int) {
    showAtLocation(anchor, Gravity.TOP or Gravity.START, windowX, windowY)
  }
}
