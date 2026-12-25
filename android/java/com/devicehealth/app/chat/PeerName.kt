package com.devicehealth.app.chat

import android.content.Context
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.profiles.ProfileName

/* OURS: the other phone has a name, and the chat showed "Unknown".

   The conversation's header reads the recipient's display name, and the row is inserted from the
   ACI alone - no number, no profile, no name - so every screen that shows him showed "Unknown" and
   there was no way to tell who a message would go to. The bridge already knows the peer's username
   (the dashboard prints it), so it is kept here and written onto the recipient when the chat opens.
   That covers the store that is already seeded as well: the name is applied on the way into the
   conversation, not only when the row is first inserted. */
object PeerName {

  private const val PREFS = "ph"
  private const val KEY = "peer_username"

  /** Keeps the name the bridge reports for the other phone. Blank names are ignored. */
  @JvmStatic
  fun remember(context: Context, username: String?) {
    val name = username?.trim().orEmpty()
    if (name.isEmpty()) return
    try {
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, name).apply()
    } catch (t: Throwable) {
      /* a name is a nicety; the chat opens without it */
    }
  }

  @JvmStatic
  fun remembered(context: Context): String {
    return try {
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
    } catch (t: Throwable) {
      ""
    }
  }

  /**
   * Writes the remembered name onto [recipientId], so the header, the list and the notification all
   * read the same name. Never throws: a name that cannot be written is not a reason to stay out of
   * the chat.
   */
  @JvmStatic
  fun apply(context: Context, recipientId: String) {
    var name = remembered(context)
    if (name.isEmpty()) {
      /* nothing was ever remembered - the dashboard section that learns the name may not have been
         opened on this install. The account already knows who the peer is, so ask it here: the
         header showed "Unknown" while the bridge held the name all along. */
      name = fetchName(context)
      if (name.isNotEmpty()) remember(context, name)
    }
    if (name.isEmpty()) return
    try {
      SignalDatabase.recipients.setProfileName(RecipientId.from(recipientId), ProfileName.asGiven(name))
    } catch (t: Throwable) {
      /* the header falls back to what the store has */
    }
  }

  /**
   * A new name for the other phone, from the screen that edits that account.
   *
   * The account's name is the worker's (the peer screen posts it to `/api/manage/peer`), but the
   * header and every label in the chat read the recipient's profile name, which is kept here. So the
   * name is remembered AND written onto the conversation's recipient at once, and the recipient is
   * refreshed: the header changes now, not on the next open. A name that cannot be written stays
   * remembered, and the next open applies it.
   */
  @JvmStatic
  fun rename(context: Context, name: String?) {
    val clean = name?.trim().orEmpty()
    if (clean.isEmpty()) return
    remember(context, clean)
    try {
      val id = ChatPeer.recipientId() ?: return
      SignalDatabase.recipients.setProfileName(id, ProfileName.asGiven(clean))
      org.thoughtcrime.securesms.recipients.Recipient.live(id).refresh()
    } catch (t: Throwable) {
      /* the name is kept; the next open applies it */
    }
  }

  /**
   * The peer's name from `GET /api/me` (`peer.displayName`, then `peer.username`). Called from
   * `ChatEntry`, which is already off the main thread, so the one request is made inline.
   */
  private fun fetchName(context: Context): String {
    return try {
      // main-thread-ok: apply() is called from ChatEntry's "chat-entry" worker; the UI thread never fetches a name
      val account = kotlinx.coroutines.runBlocking {
        com.devicehealth.app.net.HttpWorkerApi.forApp(context).me()
      }
      val peer = account.peer ?: return ""
      peer.displayName.takeIf { it.isNotBlank() } ?: peer.username
    } catch (t: Throwable) {
      ""
    }
  }
}
