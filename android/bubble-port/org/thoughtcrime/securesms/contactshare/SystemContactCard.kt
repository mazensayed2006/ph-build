/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.contactshare

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import org.signal.core.util.logging.Log

/**
 * Reads one address book entry into the card we send.
 *
 * The picker hands back a contact URI, so everything here is a plain read of the system contacts
 * provider. A contact with nothing usable in it comes back null rather than as an empty card.
 */
object SystemContactCard {

  private val TAG = Log.tag(SystemContactCard::class.java)

  @JvmStatic
  fun read(context: Context, contactUri: Uri): Contact? {
    val contactId = readContactId(context, contactUri) ?: return null
    val name = readName(context, contactId)
    val phones = readPhones(context, contactId)
    val emails = readEmails(context, contactId)

    if (name.isEmpty && phones.isEmpty() && emails.isEmpty()) {
      Log.w(TAG, "Picked contact had nothing to share")
      return null
    }

    return Contact(
      name,
      null,
      phones,
      emails,
      emptyList(),
      null
    )
  }

  private fun readContactId(context: Context, contactUri: Uri): Long? {
    return try {
      context.contentResolver.query(contactUri, arrayOf(ContactsContract.Contacts._ID), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getLong(0) else null
      }
    } catch (e: SecurityException) {
      Log.w(TAG, "No access to the picked contact", e)
      null
    }
  }

  private fun readName(context: Context, contactId: Long): Contact.Name {
    var given: String? = null
    var family: String? = null
    var middle: String? = null
    var prefix: String? = null
    var suffix: String? = null

    try {
      context.contentResolver.query(
        ContactsContract.Data.CONTENT_URI,
        arrayOf(
          ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME,
          ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME,
          ContactsContract.CommonDataKinds.StructuredName.MIDDLE_NAME,
          ContactsContract.CommonDataKinds.StructuredName.PREFIX,
          ContactsContract.CommonDataKinds.StructuredName.SUFFIX
        ),
        "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
        arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE),
        null
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          given = cursor.getString(0)
          family = cursor.getString(1)
          middle = cursor.getString(2)
          prefix = cursor.getString(3)
          suffix = cursor.getString(4)
        }
      }
    } catch (e: SecurityException) {
      Log.w(TAG, "No access to the picked contact's name", e)
    }

    if (given.isNullOrEmpty() && family.isNullOrEmpty()) {
      val display = readDisplayName(context, contactId)
      if (display != null) {
        given = display
      }
    }

    return Contact.Name(given, family, prefix, suffix, middle, null)
  }

  private fun readDisplayName(context: Context, contactId: Long): String? {
    return try {
      context.contentResolver.query(
        ContactsContract.Contacts.CONTENT_URI,
        arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
        "${ContactsContract.Contacts._ID} = ?",
        arrayOf(contactId.toString()),
        null
      )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }
    } catch (e: SecurityException) {
      null
    }
  }

  private fun readPhones(context: Context, contactId: Long): List<Contact.Phone> {
    val phones = mutableListOf<Contact.Phone>()

    try {
      context.contentResolver.query(
        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
        arrayOf(
          ContactsContract.CommonDataKinds.Phone.NUMBER,
          ContactsContract.CommonDataKinds.Phone.TYPE,
          ContactsContract.CommonDataKinds.Phone.LABEL
        ),
        "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
        arrayOf(contactId.toString()),
        null
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val number = cursor.getString(0)
          if (!number.isNullOrBlank()) {
            phones += Contact.Phone(number, phoneType(cursor.getInt(1)), cursor.getString(2))
          }
        }
      }
    } catch (e: SecurityException) {
      Log.w(TAG, "No access to the picked contact's numbers", e)
    }

    return phones
  }

  private fun readEmails(context: Context, contactId: Long): List<Contact.Email> {
    val emails = mutableListOf<Contact.Email>()

    try {
      context.contentResolver.query(
        ContactsContract.CommonDataKinds.Email.CONTENT_URI,
        arrayOf(
          ContactsContract.CommonDataKinds.Email.ADDRESS,
          ContactsContract.CommonDataKinds.Email.TYPE,
          ContactsContract.CommonDataKinds.Email.LABEL
        ),
        "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
        arrayOf(contactId.toString()),
        null
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val address = cursor.getString(0)
          if (!address.isNullOrBlank()) {
            emails += Contact.Email(address, emailType(cursor.getInt(1)), cursor.getString(2))
          }
        }
      }
    } catch (e: SecurityException) {
      Log.w(TAG, "No access to the picked contact's email addresses", e)
    }

    return emails
  }

  private fun phoneType(type: Int): Contact.Phone.Type {
    return when (type) {
      ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> Contact.Phone.Type.HOME
      ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> Contact.Phone.Type.MOBILE
      ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> Contact.Phone.Type.WORK
      else -> Contact.Phone.Type.CUSTOM
    }
  }

  private fun emailType(type: Int): Contact.Email.Type {
    return when (type) {
      ContactsContract.CommonDataKinds.Email.TYPE_HOME -> Contact.Email.Type.HOME
      ContactsContract.CommonDataKinds.Email.TYPE_MOBILE -> Contact.Email.Type.MOBILE
      ContactsContract.CommonDataKinds.Email.TYPE_WORK -> Contact.Email.Type.WORK
      else -> Contact.Email.Type.CUSTOM
    }
  }
}
