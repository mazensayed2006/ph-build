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
    val name = remembered(context)
    if (name.isEmpty()) return
    try {
      SignalDatabase.recipients.setProfileName(RecipientId.from(recipientId), ProfileName.asGiven(name))
    } catch (t: Throwable) {
      /* the header falls back to what the store has */
    }
  }
}
