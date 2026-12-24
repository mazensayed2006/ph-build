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
    /* The names are the graph's (`navigation/conversation_settings.xml`), not this class's: the Safe
       Args class reads `recipient_id`, `group_id`, `call_message_ids` and `kind`, and every one of
       them is required - `recipient_id` even when it is null, which is why the key is written either
       way. `kind` is the enum itself: it is Serializable, and a String under that key is what the
       class cannot read. */
    bundle.putParcelable("recipient_id", recipientId)
    bundle.putParcelable("group_id", groupId)
    bundle.putLongArray("call_message_ids", callMessageIds)
    bundle.putSerializable("kind", kind)
    return bundle
  }
}
