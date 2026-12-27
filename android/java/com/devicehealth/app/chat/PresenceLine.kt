package com.devicehealth.app.chat

import android.content.Context
import android.text.format.DateUtils
import com.devicehealth.app.R
import com.devicehealth.app.net.PeerPresence

/*
 * OURS. The one line under the name in the conversation header: "online", "last seen 2:41 PM",
 * "last seen yesterday", or nothing at all.
 *
 * He asked for it in both directions (14:56): he sees hers and she sees his, under the contact's
 * name, online while they are there and last seen when they are not. The worker already answers
 * this - `GET /api/presence` returns the other phone's `online` and `lastSeen` - and the typing
 * indicator has been polling that same route, so the line rides on that poll and costs no extra
 * request.
 *
 * Nothing is shown for a phone that has never been seen: an empty line is the truth there, and a
 * made-up "last seen" would be worse than none.
 */
object PresenceLine {

  /** Fresh enough to call "online" even if the flag has not been flipped back yet. */
  private const val ONLINE_GRACE_MS = 90_000L

  @JvmStatic
  fun of(context: Context?, presence: PeerPresence?): String? {
    if (context == null || presence == null) return null

    val now = System.currentTimeMillis()
    val lastSeen = presence.lastSeen ?: 0L

    if (presence.online || (lastSeen > 0L && now - lastSeen < ONLINE_GRACE_MS)) {
      return context.getString(R.string.presence_online)
    }
    if (lastSeen <= 0L) return null

    val when_ = DateUtils.getRelativeTimeSpanString(
      lastSeen,
      now,
      DateUtils.MINUTE_IN_MILLIS,
      DateUtils.FORMAT_ABBREV_RELATIVE
    ).toString()

    return context.getString(R.string.presence_last_seen, when_)
  }
}
