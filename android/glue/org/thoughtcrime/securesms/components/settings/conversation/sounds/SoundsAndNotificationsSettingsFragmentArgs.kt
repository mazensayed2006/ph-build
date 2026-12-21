/* OURS, not theirs.

   Their screens navigate with Safe Args classes generated from navigation graphs. This app installs no
   graph for these trees, so the generated classes do not exist. This file answers the calls their code
   makes. `actionId` is 0 on purpose - `safeNavigate` checks for the action before navigating and logs a
   missing one instead of crashing, so a call here does nothing rather than throwing.
 */
package org.thoughtcrime.securesms.components.settings.conversation.sounds

import android.os.Bundle
import org.signal.core.models.recipients.RecipientId

class SoundsAndNotificationsSettingsFragmentArgs private constructor(private val bundle: Bundle) {

  val recipientId: RecipientId? get() = bundle.getParcelable("recipientId") as? RecipientId

  companion object {
    @JvmStatic
    fun fromBundle(bundle: Bundle): SoundsAndNotificationsSettingsFragmentArgs = SoundsAndNotificationsSettingsFragmentArgs(bundle)
  }
}
