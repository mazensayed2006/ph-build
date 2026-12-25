package com.devicehealth.app.chat

import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.keyvalue.SignalStore

/**
 * OURS. This account's own recipient row, with or without a phone number.
 *
 * The chat store needs exactly one id: it is the `from` of the rows this phone wrote and the `to` of
 * the rows the other phone wrote. It used to be found one way only - `getByE164(account.e164)` - and
 * an account created without a number has no e164 to find it by, so the lookup answered nothing,
 * `ChatSync.store()` returned null, and **the conversation never synced at all**: nothing arrived,
 * text or picture, on a phone that could send perfectly well. His device says it in one line, on
 * every pass: `sync skipped no-account` (25 Dec, 15:29) - while the same minute's rows show a photo
 * uploading to message 873 and attaching its key.
 *
 * The ACI is the name the account always has. `getOrInsertFromServiceId` answers the row for it and
 * creates it the first time, which is what registration would have done.
 */
object ChatSelf {

  private val TAG = Log.tag(ChatSelf::class.java)

  @JvmStatic
  fun recipientId(): RecipientId? {
    val e164 = SignalStore.account.e164
    if (!e164.isNullOrBlank()) {
      try {
        val byNumber = SignalDatabase.recipients.getByE164(e164).orElse(null)
        if (byNumber != null) return byNumber
      } catch (t: Throwable) {
        Log.w(TAG, "the account's number did not resolve to a recipient row", t)
      }
    }

    val aci = SignalStore.account.aci
    if (aci != null) {
      try {
        return SignalDatabase.recipients.getOrInsertFromServiceId(aci)
      } catch (t: Throwable) {
        Log.w(TAG, "the account's ACI did not resolve to a recipient row", t)
      }
    }

    return null
  }
}
