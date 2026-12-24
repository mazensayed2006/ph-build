/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.privacy.expire

import androidx.annotation.StringRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.rx3.asFlow
import kotlinx.coroutines.withContext
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.groups.GroupChangeException
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.groups.GroupManager
import org.thoughtcrime.securesms.groups.ui.GroupChangeFailureReason
import org.thoughtcrime.securesms.groups.ui.GroupErrors
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import java.io.IOException

/**
 * Reads and saves disappearing messages timers, for new chats and for individual and group chats.
 */
object ExpireTimerSettingsRepository {

  private val TAG = Log.tag(ExpireTimerSettingsRepository::class)

  /** The default timer, in seconds, for new chats the user starts. */
  fun getUniversalExpireTimer(): Int = SignalStore.settings.universalExpireTimer

  /** The timer, in seconds, for [recipientId]'s chat, emitting again whenever it changes. */
  fun observeExpiration(recipientId: RecipientId): Flow<Int> {
    return Recipient.observable(recipientId).asFlow()
      .map { it.expiresInSeconds }
      .distinctUntilChanged()
  }

  suspend fun setUniversalExpireTimer(seconds: Int) = withContext(Dispatchers.Default) {
    SignalStore.settings.universalExpireTimer = seconds
    SignalDatabase.recipients.markNeedsSync(Recipient.self().id)
    StorageSyncHelper.scheduleSyncForDataChange()
  }

  /** Sets [recipientId]'s timer, updating the group for a group chat, or sending an update message for a 1:1 chat. */
  suspend fun setExpiration(recipientId: RecipientId, seconds: Int): SetExpirationResult = withContext(Dispatchers.IO) {
    val recipient = Recipient.resolved(recipientId)
    if (recipient.groupId.isPresent && recipient.groupId.get().isPush) {
      try {
        GroupManager.updateGroupTimer(AppDependencies.application, recipient.groupId.get().requirePush(), seconds)
        SetExpirationResult.Success
      } catch (e: GroupChangeException) {
        Log.w(TAG, e)
        SetExpirationResult.Failure(GroupErrors.getUserDisplayMessage(GroupChangeFailureReason.fromException(e)))
      } catch (e: IOException) {
        Log.w(TAG, e)
        SetExpirationResult.Failure(GroupErrors.getUserDisplayMessage(GroupChangeFailureReason.fromException(e)))
      }
    } else {
      SignalDatabase.recipients.setExpireMessagesAndIncrementVersion(recipientId, seconds)

      /* OURS: the timer is set, and no expiration-update message is sent.

         Their 1:1 path writes the timer and then hands the peer an "expiration update" through
         MessageSender, which is Signal's job queue talking to Signal's servers. This app has
         neither: that is the same queue that used to leave a typed message stuck at "sending"
         (see chat/TextSendBridge), so every change of the timer would add a bubble that failed.

         The timer is applied where it is read instead: an outgoing row takes it from the recipient
         (ConversationRepository.sendMessage), and a row the sync writes for the peer is stamped
         with it (SignalStoreChatStore), so on this phone both directions go after the time he
         picked. Telling the other phone would need a message kind this bridge does not have; a
         doomed Signal job is not a way to do it. */
      SetExpirationResult.Success
    }
  }

  sealed interface SetExpirationResult {
    data object Success : SetExpirationResult

    /** Saving failed, with [message] to show the user. */
    data class Failure(@param:StringRes val message: Int) : SetExpirationResult
  }
}
