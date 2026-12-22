/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * The one line of their contact-share formatting this app still needs: the text a received
 * contact card shows when it is quoted. Sharing a contact is not part of this app, so the rest of
 * ContactShareFormatting.kt stays out.
 */

package org.thoughtcrime.securesms.contactshare

import android.content.Context
import org.signal.emoji.EmojiStrings
import org.thoughtcrime.securesms.R

internal fun Contact.quoteText(context: Context): String {
  return context.getString(R.string.ConversationActivity_quoted_contact_message, EmojiStrings.BUST_IN_SILHOUETTE, ContactUtil.getDisplayName(this))
}
