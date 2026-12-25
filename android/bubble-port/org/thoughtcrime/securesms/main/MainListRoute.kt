/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.main

import androidx.annotation.RawRes
import androidx.annotation.StringRes
import kotlinx.serialization.Serializable
import org.signal.core.ui.compose.split.ListNavKey
import com.devicehealth.app.R

/**
 * Main activity tabs that the user can select between. Calls and stories were removed on purpose:
 * this app has one conversation, no calls and no stories. This is basically tied to something we can show in the 'list'
 * panel of the main activity.
 */
@Serializable
enum class MainListRoute(
  @get:StringRes val label: Int,
  @get:RawRes val icon: Int,
  @get:StringRes val contentDescription: Int = label
) : ListNavKey {
  Chats(
    label = R.string.ConversationListTabs__chats,
    icon = R.raw.chats_28
  ),
  Archive(
    label = R.string.ConversationListTabs__chats,
    icon = R.raw.chats_28
  ),
  ;

  val isChatsTab: Boolean
    get() = this == Chats || this == Archive

  /**
   * The tab this list location is displayed under. The archive is a list pushed onto the chats stack
   * rather than a tab of its own.
   */
  val tab: MainListRoute
    get() = if (isChatsTab) Chats else this
}
