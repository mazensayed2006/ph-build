/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.conversation.shared

import org.thoughtcrime.securesms.database.CallTable
import org.thoughtcrime.securesms.database.model.MessageRecord

/** A single call in the call-info variant of a conversation settings screen. */
data class CallEntry(
  val call: CallTable.Call,
  val record: MessageRecord
)
