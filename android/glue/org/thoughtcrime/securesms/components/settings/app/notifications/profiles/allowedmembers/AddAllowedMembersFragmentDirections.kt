/* OURS, not theirs.

   Their screens navigate with Safe Args classes generated from navigation graphs. This app installs no
   graph for these trees, so the generated classes do not exist. This file answers the calls their code
   makes. `actionId` is 0 on purpose - `safeNavigate` checks for the action before navigating and logs a
   missing one instead of crashing, so a call here does nothing rather than throwing.
 */
package org.thoughtcrime.securesms.components.settings.app.notifications.profiles.allowedmembers

import android.os.Bundle
import androidx.navigation.NavDirections
import org.signal.core.models.recipients.RecipientId

object AddAllowedMembersFragmentDirections {

  fun actionAddAllowedMembersFragmentToSelectRecipientsFragment(profileId: Long): AddAllowedMembersDirection =
    AddAllowedMembersDirection("select_recipients").setLong("profileId", profileId)

  fun actionAddAllowedMembersFragmentToEditNotificationProfileScheduleFragment(profileId: Long, createMode: Boolean): AddAllowedMembersDirection =
    AddAllowedMembersDirection("edit_schedule").setLong("profileId", profileId).setBoolean("createMode", createMode)
}

class AddAllowedMembersDirection(private val routeName: String) : NavDirections {

  private val bundle: Bundle = Bundle()

  override val actionId: Int = 0

  override val arguments: Bundle get() = bundle

  internal fun setLong(key: String, value: Long): AddAllowedMembersDirection = apply { bundle.putLong(key, value) }

  internal fun setBoolean(key: String, value: Boolean): AddAllowedMembersDirection = apply { bundle.putBoolean(key, value) }

  internal fun setString(key: String, value: String): AddAllowedMembersDirection = apply { bundle.putString(key, value) }

  internal fun setStringArray(key: String, value: Array<String>): AddAllowedMembersDirection = apply { bundle.putStringArray(key, value) }

  internal fun setLongArray(key: String, value: LongArray): AddAllowedMembersDirection = apply { bundle.putLongArray(key, value) }

  internal fun setCurrentSelection(value: Array<RecipientId>): AddAllowedMembersDirection = apply { bundle.putParcelableArray("currentSelection", value) }

  internal fun setRecipientId(value: RecipientId): AddAllowedMembersDirection = apply { bundle.putParcelable("recipientId", value) }

  override fun toString(): String = "AddAllowedMembersDirection($routeName)"
}
