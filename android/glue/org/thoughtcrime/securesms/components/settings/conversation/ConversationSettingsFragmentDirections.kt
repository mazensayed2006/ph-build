/* OURS, not theirs.

   Their screens navigate with Safe Args classes generated from navigation graphs. This app installs no
   graph for these trees, so the generated classes do not exist. This file answers the calls their code
   makes. `actionId` is 0 on purpose - `safeNavigate` checks for the action before navigating and logs a
   missing one instead of crashing, so a call here does nothing rather than throwing.
 */
package org.thoughtcrime.securesms.components.settings.conversation

import android.os.Bundle
import androidx.navigation.NavDirections
import org.signal.core.models.recipients.RecipientId

object ConversationSettingsFragmentDirections {

  fun actionConversationSettingsFragmentToInternalDetailsSettingsFragment(recipientId: RecipientId): ConversationSettingsDirection =
    ConversationSettingsDirection("internal_details_settings").setRecipientId(recipientId)

  fun actionConversationSettingsFragmentToAppSettingsExpireTimer(): ConversationSettingsDirection =
    ConversationSettingsDirection("app_settings_expire_timer")

  fun actionConversationSettingsFragmentToSoundsAndNotificationsSettingsFragment(recipientId: RecipientId): ConversationSettingsDirection =
    ConversationSettingsDirection("sounds_and_notifications_settings").setRecipientId(recipientId)
}

class ConversationSettingsDirection(private val routeName: String) : NavDirections {

  private val bundle: Bundle = Bundle()

  override val actionId: Int = 0

  override val arguments: Bundle get() = bundle

  internal fun setLong(key: String, value: Long): ConversationSettingsDirection = apply { bundle.putLong(key, value) }

  internal fun setBoolean(key: String, value: Boolean): ConversationSettingsDirection = apply { bundle.putBoolean(key, value) }

  internal fun setString(key: String, value: String): ConversationSettingsDirection = apply { bundle.putString(key, value) }

  internal fun setStringArray(key: String, value: Array<String>): ConversationSettingsDirection = apply { bundle.putStringArray(key, value) }

  internal fun setLongArray(key: String, value: LongArray): ConversationSettingsDirection = apply { bundle.putLongArray(key, value) }

  internal fun setInitialValue(value: Long?): ConversationSettingsDirection = apply { if (value != null) bundle.putLong("initialValue", value) }

  internal fun setForResultMode(value: Boolean): ConversationSettingsDirection = apply { bundle.putBoolean("forResultMode", value) }

  internal fun setRecipientId(value: RecipientId): ConversationSettingsDirection = apply { bundle.putParcelable("recipientId", value) }

  override fun toString(): String = "ConversationSettingsDirection($routeName)"
}
