/* OURS, not theirs.

   Their screens navigate with Safe Args classes generated from navigation graphs. This app installs no
   graph for these trees, so the generated classes do not exist. This file answers the calls their code
   makes. `actionId` is 0 on purpose - `safeNavigate` checks for the action before navigating and logs a
   missing one instead of crashing, so a call here does nothing rather than throwing.
 */
package org.thoughtcrime.securesms.components.settings.app.privacy.expire

import android.os.Bundle
import org.signal.core.models.recipients.RecipientId

class ExpireTimerSettingsFragmentArgs private constructor(private val bundle: Bundle) {

  val recipientId: RecipientId? get() = bundle.getParcelable("recipientId") as? RecipientId
  val forResultMode: Boolean get() = bundle.getBoolean("forResultMode")
  val initialValue: Long? get() = if (bundle.containsKey("initialValue")) bundle.getLong("initialValue") else null

  companion object {
    @JvmStatic
    fun fromBundle(bundle: Bundle): ExpireTimerSettingsFragmentArgs = ExpireTimerSettingsFragmentArgs(bundle)
  }
}
