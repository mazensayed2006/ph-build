/*
 * OURS, not theirs. Their `org.signal.core.util.ContextUtil` is not in this slice, and the ported Java
 * calls it in two shapes:
 *
 *   ContextUtil.requireDrawable(context, res)
 *   ContextUtil.requireFragmentActivity(context)
 *
 * So the contract is those call sites. Both answer the same way: hand back the thing, or fail loudly
 * rather than pass a null into a drawable slot.
 */

package org.signal.core.util

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

object ContextUtil {

  @JvmStatic
  fun requireDrawable(context: Context, @DrawableRes res: Int): Drawable {
    return ContextCompat.getDrawable(context, res) ?: throw AssertionError("Missing drawable $res")
  }

  @JvmStatic
  fun requireFragmentActivity(context: Context): FragmentActivity {
    return context as? FragmentActivity ?: throw AssertionError("Context is not a FragmentActivity")
  }
}
