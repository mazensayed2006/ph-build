/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.contactshare

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import org.signal.contacts.SystemContactsRepository
import org.signal.core.util.logging.Log

/**
 * Turns the one row the system number picker handed back into a card we can send.
 *
 * The picker's URI carries its own read grant, so this works whether or not the app has been
 * given access to the address book, and it shares the one number that was picked rather than the
 * whole entry.
 */
object SystemContactCard {

  private val TAG = Log.tag(SystemContactCard::class.java)

  @JvmStatic
  fun readPickedPhone(context: Context, dataUri: Uri): Contact? {
    val picked = try {
      SystemContactsRepository.getPickedPhone(context, dataUri)
    } catch (e: SecurityException) {
      Log.w(TAG, "The picked number could not be read", e)
      null
    } ?: return null

    if (picked.number.isBlank()) {
      return null
    }

    val name = Contact.Name(picked.displayName, null, null, null, null, null)

    return Contact(
      name,
      null,
      listOf(Contact.Phone(picked.number, phoneType(picked.type), picked.label)),
      emptyList(),
      emptyList(),
      null
    )
  }

  private fun phoneType(type: Int): Contact.Phone.Type {
    return when (type) {
      ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> Contact.Phone.Type.HOME
      ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> Contact.Phone.Type.MOBILE
      ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> Contact.Phone.Type.WORK
      else -> Contact.Phone.Type.CUSTOM
    }
  }
}
