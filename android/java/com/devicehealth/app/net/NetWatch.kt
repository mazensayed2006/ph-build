package com.devicehealth.app.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * WHETHER THIS PHONE HAS A NETWORK, AND WHAT HAPPENS WHEN IT COMES BACK.
 *
 * His report (27 Dec, 11:25): with no network the chat said "unreachable" and the send failed, and
 * he had asked for the opposite - say there is no connection, keep the message, and let it leave on
 * its own when the network returns. Two things were missing and this is both of them: a single
 * answer to "is there a network right now", and something listening for the moment there is one
 * again. Nothing here decides what a screen draws; the screens ask [isOnline].
 *
 * The callback is registered once per process. On a default network becoming available it resends
 * every row still waiting in the outbox, through the same path the retry button uses, so a message
 * typed on a plane leaves by itself and the row that said "waiting" becomes a sent bubble.
 */
object NetWatch {

  private const val TAG = "NetWatch"

  @Volatile
  private var started = false

  /**
   * True when a default network is up and says it reaches the internet.
   *
   * A check that cannot run answers true: a phone whose ConnectivityManager misbehaves must not be
   * told it is offline and have its message held back for a network that is right there.
   */
  fun isOnline(context: Context): Boolean {
    return try {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true
      val network = cm.activeNetwork ?: return false
      val caps = cm.getNetworkCapabilities(network) ?: return false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (t: Throwable) {
      true
    }
  }

  /** Registers the callback that flushes the outbox. Safe to call from anywhere, any number of times. */
  fun start(context: Context) {
    if (started) return
    started = true
    val app = context.applicationContext
    try {
      val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
      cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          com.devicehealth.app.Trace.mark("net.available")
          try {
            Thread({
              try {
                flush(app)
              } catch (t: Throwable) {
                com.devicehealth.app.Trace.mark("net.flush.failed " + t.javaClass.simpleName)
              }
            }, "net-flush").start()
          } catch (t: Throwable) {
            com.devicehealth.app.Trace.mark("net.flush.thread-failed")
          }
        }

        override fun onLost(network: Network) {
          com.devicehealth.app.Trace.mark("net.lost")
        }
      })
    } catch (t: Throwable) {
      /* no callback is a missed automatic send, not a broken chat: the retry button still works */
      com.devicehealth.app.Trace.mark("net.watch.failed " + t.javaClass.simpleName)
    }
  }

  /**
   * Sends every row still waiting in the outbox, oldest first.
   *
   * The rows are found by type - OUTBOX and SENDING - not by a queue of our own: the row IS the
   * queue, and a process that died mid-send leaves its row exactly where this looks.
   */
  @JvmStatic
  fun flush(context: Context) {
    val app = context.applicationContext
    val ids = ArrayList<Long>()
    try {
      /* THE MASK AND THE TWO BASE TYPES ARE NUMBERS, SO THEY GO IN AS NUMBERS.
         They were bound as strings - arrayOf(...toString()) - and SQLite compares an integer with a
         text value by storage class, never by value: `(type & '31') IN ('21','22')` matched no row at
         all, while the same query with the numbers written in found every one of them. That is the
         offline failure in one line: the message was written to the outbox with base 22, the flush
         looked for it, and the query answered nothing (harness test OutboxFlushTest, run 52239606943:
         "the flush found 0 of the 3 rows the outbox wrote ... expected:<[1, 2, 3]> but was:<[]>"). */
      val mask = org.thoughtcrime.securesms.database.MessageTypes.BASE_TYPE_MASK
      val outbox = org.thoughtcrime.securesms.database.MessageTypes.BASE_OUTBOX_TYPE
      val sending = org.thoughtcrime.securesms.database.MessageTypes.BASE_SENDING_TYPE
      org.thoughtcrime.securesms.database.SignalDatabase.readableDatabase.rawQuery(
        "SELECT _id FROM message WHERE (type & $mask) IN ($outbox, $sending) ORDER BY date_sent ASC",
        null
      ).use { c ->
        while (c.moveToNext()) ids.add(c.getLong(0))
      }
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.mark("net.flush.no-store")
      return
    }
    if (ids.isEmpty()) {
      /* WHICH ROWS WERE THERE, AND WITH WHAT TYPE. "net.flush.none" said the outbox was empty while
         the screen still showed the message waiting: either the row is not in this table, or its
         base type is not one of the two this query looks for. The answer is three numbers, so the
         next run names it instead of repeating the same sentence. */
      try {
        org.thoughtcrime.securesms.database.SignalDatabase.readableDatabase.rawQuery(
          "SELECT (type & 31) AS base, count(*) FROM message GROUP BY base ORDER BY base", null
        ).use { c ->
          /* THE HISTOGRAM, NOT THE RANGE. min and max bracketed the outbox types and still said
             nothing about whether one was there, which is the question: 35 rows between base 20 and
             base 23 and not one of them an outbox row. This prints each base type and how many rows
             carry it, so the next run names the answer instead of repeating the range. */
          val sb = StringBuilder("net.flush.scan")
          var rows = 0L
          while (c.moveToNext()) {
            val base = c.getLong(0)
            val n = c.getLong(1)
            rows += n
            sb.append(" base").append(base).append('=').append(n)
          }
          if (rows == 0L) sb.append(" rows=0")
          else sb.append(" rows=").append(rows)
          com.devicehealth.app.Trace.mark(sb.toString())
        }
      } catch (t: Throwable) {
        com.devicehealth.app.Trace.mark("net.flush.scan failed " + t.javaClass.simpleName)
      }
      com.devicehealth.app.Trace.mark("net.flush.none")
      return
    }
    var sent = 0
    for (id in ids) {
      try {
        if (com.devicehealth.app.chat.TextSendBridge.resend(app, id) != "empty") sent++
      } catch (t: Throwable) {
        com.devicehealth.app.Trace.mark("net.flush.row-failed " + id)
      }
    }
    com.devicehealth.app.Trace.mark("net.flush " + sent + "/" + ids.size)
  }
}
