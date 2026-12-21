/* OURS, not theirs.

   Their screens navigate with Safe Args classes generated from navigation graphs. This app installs no
   graph for these trees, so the generated classes do not exist. This file answers the calls their code
   makes. `actionId` is 0 on purpose - `safeNavigate` checks for the action before navigating and logs a
   missing one instead of crashing, so a call here does nothing rather than throwing.
 */
package org.thoughtcrime.securesms.components.settings.app.chats.folders

import android.os.Bundle
import androidx.navigation.NavDirections
import org.signal.core.models.recipients.RecipientId

object ChatFoldersFragmentDirections {

  fun actionChatFoldersFragmentToCreateFoldersFragment(folderId: Long, threadIds: LongArray): ChatFoldersDirection =
    ChatFoldersDirection("create_folders").setLong("folderId", folderId).setLongArray("threadIds", threadIds)
}

class ChatFoldersDirection(private val routeName: String) : NavDirections {

  private val bundle: Bundle = Bundle()

  override val actionId: Int = 0

  override val arguments: Bundle get() = bundle

  internal fun setLong(key: String, value: Long): ChatFoldersDirection = apply { bundle.putLong(key, value) }

  internal fun setBoolean(key: String, value: Boolean): ChatFoldersDirection = apply { bundle.putBoolean(key, value) }

  internal fun setString(key: String, value: String): ChatFoldersDirection = apply { bundle.putString(key, value) }

  internal fun setStringArray(key: String, value: Array<String>): ChatFoldersDirection = apply { bundle.putStringArray(key, value) }

  internal fun setLongArray(key: String, value: LongArray): ChatFoldersDirection = apply { bundle.putLongArray(key, value) }

  internal fun setRecipientId(value: RecipientId): ChatFoldersDirection = apply { bundle.putParcelable("recipientId", value) }

  override fun toString(): String = "ChatFoldersDirection($routeName)"
}
