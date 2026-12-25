package org.thoughtcrime.securesms.util.fragments

/*
 * OURS, not theirs.
 *
 * Their util.fragments.requireListener asks the parent fragment, then the activity, to implement a
 * listener interface and throws if neither does. Their editor fragment uses the same pattern with its
 * own Controller (ImageEditorFragment.java:196-202); TextEntryDialogFragment.kt:34 asks this way.
 */

import androidx.fragment.app.Fragment

inline fun <reified T : Any> Fragment.requireListener(): T {
  val parent = parentFragment
  val target: Any = when {
    parent is T -> parent
    activity is T -> activity as T
    else -> throw IllegalStateException("Parent must implement " + T::class.java.simpleName)
  }
  return target as T
}
