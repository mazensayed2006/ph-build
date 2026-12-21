/* OURS, not theirs.

   Their screens navigate with Safe Args classes generated from navigation graphs. This app installs no
   graph for these trees, so the generated classes do not exist. This file answers the calls their code
   makes. `actionId` is 0 on purpose - `safeNavigate` checks for the action before navigating and logs a
   missing one instead of crashing, so a call here does nothing rather than throwing.
 */
package org.thoughtcrime.securesms.components.settings.conversation

import android.os.Bundle
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.groups.GroupId

class ConversationSettingsFragmentArgs private constructor(private val bundle: Bundle) {

  val recipientId: RecipientId? get() = bundle.getParcelable("recipientId") as? RecipientId

  val groupId: GroupId.V2? get() = bundle.getParcelable("groupId") as? GroupId.V2

  val callMessageIds: LongArray? get() = bundle.getLongArray("callMessageIds")

  val kind: ConversationSettingsKind
    get() = ConversationSettingsKind.valueOf(bundle.getString("kind") ?: ConversationSettingsKind.INDIVIDUAL.name)

  fun toBundle(): Bundle = Bundle(bundle)

  companion object {
    @JvmStatic
    fun fromBundle(bundle: Bundle): ConversationSettingsFragmentArgs = ConversationSettingsFragmentArgs(bundle)
  }

  class Builder(
    private val recipientId: RecipientId?,
    private val groupId: GroupId.V2?,
    private val callMessageIds: LongArray?,
    private val kind: ConversationSettingsKind
  ) {
    fun build(): ConversationSettingsFragmentArgs {
      val bundle = Bundle()
      bundle.putParcelable("recipientId", recipientId)
      bundle.putParcelable("groupId", groupId)
      bundle.putLongArray("callMessageIds", callMessageIds)
      bundle.putString("kind", kind.name)
      return ConversationSettingsFragmentArgs(bundle)
    }
  }
}
