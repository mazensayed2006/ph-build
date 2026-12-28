/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation.v2

import org.thoughtcrime.securesms.database.GroupTable
import org.thoughtcrime.securesms.database.model.GroupRecord
import org.thoughtcrime.securesms.messagerequests.MessageRequestState
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Information necessary for rendering compose input.
 */
class InputReadyState(
  val conversationRecipient: Recipient,
  val messageRequestState: MessageRequestState,
  val groupRecord: GroupRecord?,
  val isClientExpired: Boolean,
  val isUnauthorized: Boolean,
  val threadContainsSms: Boolean
) {
  private val selfMemberLevel: GroupTable.MemberLevel? = groupRecord?.let {
    val level = it.memberLevel(Recipient.self())
    if (!it.isActive && level == GroupTable.MemberLevel.FULL_MEMBER) {
      GroupTable.MemberLevel.NOT_A_MEMBER
    }
    level
  }

  val isAnnouncementGroup: Boolean? = groupRecord?.isAnnouncementGroup
  val isActiveGroup: Boolean? = groupRecord?.isActive
  val isTerminatedGroup: Boolean = groupRecord?.isTerminated == true
  val isAdmin: Boolean? = selfMemberLevel?.equals(GroupTable.MemberLevel.ADMINISTRATOR)
  val isRequestingMember: Boolean? = selfMemberLevel?.equals(GroupTable.MemberLevel.REQUESTING_MEMBER)

  /**
   * OURS: never.
   *
   * This is Signal's directory question: `isRegistered` is answered by looking the number up on
   * Signal's own servers, which this app does not talk to, so it is false for the one peer on the
   * bridge - and the banner it drives ("This person is no longer using the app. Invite them to keep
   * the conversation here.") was telling him, in the middle of a working conversation, that the
   * other phone had left. Registration here is a worker fact: the peer exists on the worker, which
   * is what the thread is, and there is nobody to invite to anything. A check that cannot run says
   * nothing rather than raising an alarm.
   */
  fun shouldShowInviteToSignal(): Boolean = false

  fun shouldClearDraft(): Boolean {
    return isActiveGroup == false ||
      isRequestingMember == true ||
      (isAnnouncementGroup == true && isAdmin == false) ||
      conversationRecipient.isReleaseNotes ||
      shouldShowInviteToSignal()
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (javaClass != other?.javaClass) return false

    other as InputReadyState

    if (!conversationRecipient.hasSameContent(other.conversationRecipient)) return false
    if (messageRequestState != other.messageRequestState) return false
    if (groupRecord != other.groupRecord) return false
    if (isClientExpired != other.isClientExpired) return false
    if (isUnauthorized != other.isUnauthorized) return false

    return true
  }

  override fun hashCode(): Int {
    var result = conversationRecipient.hashCode()
    result = 31 * result + messageRequestState.hashCode()
    result = 31 * result + (groupRecord?.hashCode() ?: 0)
    result = 31 * result + isClientExpired.hashCode()
    result = 31 * result + isUnauthorized.hashCode()
    return result
  }
}
