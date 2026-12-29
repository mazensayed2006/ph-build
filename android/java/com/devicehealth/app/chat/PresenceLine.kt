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

    /* WHAT WAS DRAWN, FROM WHICH ANSWER. His report is that after he turns Freeze updates off the
       other phone shows him online for a moment and then stays at the frozen moment. The worker is
       not doing that - measured, both directions, with the two CI accounts: frozen hands the frozen
       moment, unfreezing hands a live online true on the very next poll. So the question is what this
       phone is drawing and from what, and one line per draw answers it. */
    com.devicehealth.app.Trace.mark("presence.draw online=" + presence.online
      + " lastSeen=" + (presence.lastSeen ?: 0L))

    val now = System.currentTimeMillis()
    val lastSeen = presence.lastSeen ?: 0L

    if (presence.online || (lastSeen > 0L && now - lastSeen < ONLINE_GRACE_MS)) {
      return context.getString(R.string.presence_online)
    }
    if (lastSeen <= 0L) return null

    /* A CLOCK INSIDE THE DAY, A DAY NAME BEYOND IT. `getRelativeTimeSpanString` answers "1 hr. ago"
       for a phone seen forty minutes back and "yesterday" for one seen last night, and never a time
       of day - so the line could not say what he asked for ("12-hour with ص/م"). Inside the last
       day it is the clock now, in the format this phone uses for every other time in the chat; past
       that the day is the more useful fact and the relative string is kept. */
    val sameDay = now - lastSeen < DateUtils.DAY_IN_MILLIS &&
      android.text.format.DateUtils.isToday(lastSeen)
    val when_ = if (sameDay) {
      Clock.hm(context, lastSeen)
    } else {
      DateUtils.getRelativeTimeSpanString(
        lastSeen,
        now,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE
      ).toString()
    }

    return context.getString(R.string.presence_last_seen, when_)
  }
}
