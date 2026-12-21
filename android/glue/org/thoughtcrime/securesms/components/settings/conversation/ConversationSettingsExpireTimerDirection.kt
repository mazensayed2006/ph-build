/* OURS, not theirs.

   The generated action for the disappearing-messages screen carries its three arguments, but the
   setter for the initial value does not survive that generation. This builds the same action by hand
   so the call site keeps passing the same three values.
 */
package org.thoughtcrime.securesms.components.settings.conversation

import android.os.Bundle
import androidx.navigation.NavDirections
import org.signal.core.models.recipients.RecipientId

object ConversationSettingsExpireTimerDirection {

  @JvmStatic
  fun toAppSettingsExpireTimer(initialValue: Int?, recipientId: RecipientId, forResultMode: Boolean): NavDirections =
    ExpireTimerDirection(initialValue, recipientId, forResultMode)
}

class ExpireTimerDirection(
  private val initialValue: Int?,
  private val recipientId: RecipientId,
  private val forResultMode: Boolean
) : NavDirections {

  override val actionId: Int = 0

  override val arguments: Bundle
    get() = Bundle().apply {
      if (initialValue != null) putInt("initialValue", initialValue)
      putParcelable("recipientId", recipientId)
      putBoolean("forResultMode", forResultMode)
    }
}
