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
import org.signal.core.models.ServiceId.ACI
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.SignalE164Util
import org.signal.emoji.EmojiStrings
import org.thoughtcrime.securesms.R

internal fun Contact.quoteText(context: Context): String {
  return context.getString(R.string.ConversationActivity_quoted_contact_message, EmojiStrings.BUST_IN_SILHOUETTE, ContactUtil.getDisplayName(this))
}

/** The card's claim about who it describes, absent for a card that predates ACI sharing. */
internal val Contact.signalAci: ACI?
  get() = this.aci?.let { ACI.parseOrNull(it) }?.takeIf { it.isValid }

/**
 * Whether the subject of the card is reachable on Signal. An ACI is proof on its own, so this is
 * answerable for someone we have no phone number and no recipient row for, which is the whole point
 * of carrying it.
 */
internal val Contact.isOnSignal: Boolean
  get() {
    val aci = this.signalAci ?: return this.resolveSignalRecipient() != null
    val existing = SignalDatabase.recipients.getByAci(aci).orElse(null) ?: return true

    return Recipient.resolved(existing).isRegistered
  }

/** A lookup rather than an insert, so browsing contacts does not create recipient rows. */
internal fun Contact.resolveSignalRecipient(): RecipientId? {
  this.signalAci
    ?.let { SignalDatabase.recipients.getByAci(it).orElse(null) }
    ?.takeIf { Recipient.resolved(it).isRegistered }
    ?.let { return it }

  return this.phoneNumbers
    .asSequence()
    .mapNotNull { phone -> SignalE164Util.formatAsE164(phone.number) }
    .mapNotNull { e164 -> SignalDatabase.recipients.getByE164(e164).orElse(null) }
    .firstOrNull { Recipient.resolved(it).isRegistered }
}
