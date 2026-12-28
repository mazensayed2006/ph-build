package org.thoughtcrime.securesms.conversation.v2

import android.view.View
import androidx.annotation.ColorRes
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import com.devicehealth.app.R
import org.thoughtcrime.securesms.util.Material3OnScrollHelper
import org.thoughtcrime.securesms.wallpaper.ChatWallpaper
import org.signal.core.ui.R as CoreUiR

/**
 * Scroll helper to manage the color state of the top bar and status bar.
 *
 * @param onSetToolbarColor Receives every animated frame, for scrims drawn outside the view hierarchy.
 */
class ConversationToolbarOnScrollHelper(
  activity: FragmentActivity,
  toolbarBackgrounds: List<View>,
  onSetToolbarColor: (Int) -> Unit,
  private val wallpaperProvider: () -> ChatWallpaper?,
  private val releaseNotesProvider: () -> Boolean,
  lifecycleOwner: LifecycleOwner,
  private val incognito: Boolean = false
) : Material3OnScrollHelper(
  activity = activity,
  views = toolbarBackgrounds,
  onSetToolbarColor = onSetToolbarColor,
  lifecycleOwner = lifecycleOwner
) {
  override val activeColorSet: ColorSet
    get() = when {
      incognito -> ColorSet(R.color.conversation_toolbar_color_incognito)
      releaseNotesProvider() -> ColorSet(R.color.release_notes_toolbar_scrolled)
      else -> ColorSet(getActiveToolbarColor(wallpaperProvider() != null))
    }

  override val inactiveColorSet: ColorSet
    get() = when {
      incognito -> ColorSet(R.color.conversation_toolbar_color_incognito)
      releaseNotesProvider() -> ColorSet(R.color.release_notes_toolbar_transparent)
      else -> ColorSet(getInactiveToolbarColor(wallpaperProvider() != null))
    }

  /* OURS: A SOLID BAR, WALLPAPER OR NOT.

     With a wallpaper the ported code painted the bar `#0D000000` - five percent black - so the
     picture ran behind the name and the last-seen and the header read as a hole in the screen rather
     than a bar. His reference is a solid bar with the picture below it, so the two wallpaper colours
     are no longer used here: the bar is the surface, and the conversation starts under it. */
  /* FIXED, IN BOTH THEMES (his instruction, 28/12 12:17): the header is a dark bar with the title and
     the presence line on fixed colours, the same on a light theme and on a dark one, and the same
     scrolled or not. The wallpaper and the theme no longer reach it. */
  @ColorRes
  private fun getActiveToolbarColor(hasWallpaper: Boolean): Int {
    return R.color.ph_fixed_surface
  }

  @ColorRes
  private fun getInactiveToolbarColor(hasWallpaper: Boolean): Int {
    return R.color.ph_fixed_surface
  }
}
