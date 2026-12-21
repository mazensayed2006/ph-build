/* OURS, not theirs.

   Their screens navigate with Safe Args classes generated from navigation graphs. This app installs no
   graph for these trees, so the generated classes do not exist. This file answers the calls their code
   makes. `actionId` is 0 on purpose - `safeNavigate` checks for the action before navigating and logs a
   missing one instead of crashing, so a call here does nothing rather than throwing.
 */
package org.thoughtcrime.securesms.components.settings.app.subscription.donate.gateway

import android.os.Bundle
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.database.InAppPaymentTable

class GatewaySelectorBottomSheetArgs private constructor(private val bundle: Bundle) {

  val inAppPaymentId: InAppPaymentTable.InAppPaymentId
    get() = InAppPaymentTable.InAppPaymentId(bundle.getLong("inAppPaymentId"))

  companion object {
    @JvmStatic
    fun fromBundle(bundle: Bundle): GatewaySelectorBottomSheetArgs = GatewaySelectorBottomSheetArgs(bundle)
  }
}
