/* OURS, not theirs.

   Their screens navigate with Safe Args classes generated from navigation graphs. This app installs no
   graph for these trees, so the generated classes do not exist. This file answers the calls their code
   makes. `actionId` is 0 on purpose - `safeNavigate` checks for the action before navigating and logs a
   missing one instead of crashing, so a call here does nothing rather than throwing.
 */
package org.thoughtcrime.securesms.components.settings.conversation.sounds

import android.os.Bundle
import androidx.navigation.NavDirections
import org.signal.core.models.recipients.RecipientId

object SoundsAndNotificationsSettingsFragmentDirections {

  fun actionSoundsAndNotificationsSettingsFragmentToCustomNotificationsSettingsFragment(recipientId: RecipientId): SoundsAndNotificationsDirection =
    SoundsAndNotificationsDirection("custom_notifications").setRecipientId(recipientId)

  fun actionSoundsAndNotificationsSettingsFragmentToMutedNotificationsFragment(recipientId: RecipientId): SoundsAndNotificationsDirection =
    SoundsAndNotificationsDirection("muted_notifications").setRecipientId(recipientId)
}

class SoundsAndNotificationsDirection(private val routeName: String) : NavDirections {

  private val bundle: Bundle = Bundle()

  override val actionId: Int = 0

  override val arguments: Bundle get() = bundle

  internal fun setLong(key: String, value: Long): SoundsAndNotificationsDirection = apply { bundle.putLong(key, value) }

  internal fun setBoolean(key: String, value: Boolean): SoundsAndNotificationsDirection = apply { bundle.putBoolean(key, value) }

  internal fun setString(key: String, value: String): SoundsAndNotificationsDirection = apply { bundle.putString(key, value) }

  internal fun setStringArray(key: String, value: Array<String>): SoundsAndNotificationsDirection = apply { bundle.putStringArray(key, value) }

  internal fun setLongArray(key: String, value: LongArray): SoundsAndNotificationsDirection = apply { bundle.putLongArray(key, value) }

  internal fun setRecipientId(value: RecipientId): SoundsAndNotificationsDirection = apply { bundle.putParcelable("recipientId", value) }

  override fun toString(): String = "SoundsAndNotificationsDirection($routeName)"
}
