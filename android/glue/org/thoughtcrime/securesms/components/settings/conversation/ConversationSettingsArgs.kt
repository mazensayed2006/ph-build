/* OURS, not theirs.

   Their screens hand this screen its four arguments through a Builder on the Safe Args class.
   The graph this app ports generates the Args class with the same properties but no Builder, so
   this builds the bundle the Builder built, under the same keys.
 */
package org.thoughtcrime.securesms.components.settings.conversation

import android.os.Bundle
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.groups.GroupId

object ConversationSettingsArgs {

  @JvmStatic
  fun bundle(
    recipientId: RecipientId?,
    groupId: GroupId?,
    callMessageIds: LongArray?,
    kind: ConversationSettingsKind
  ): Bundle {
    val bundle = Bundle()
    bundle.putParcelable("recipientId", recipientId)
    bundle.putParcelable("groupId", groupId)
    bundle.putLongArray("callMessageIds", callMessageIds)
    bundle.putString("kind", kind.name)
    return bundle
  }
}
