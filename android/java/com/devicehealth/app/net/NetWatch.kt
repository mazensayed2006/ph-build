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
 *
 * TWO ANSWERS, NOT ONE. [isOnline] is "there is a network, so a send may be tried": it is what the
 * composer and this flush ask before posting. [isValidated] is "the network really reaches the
 * internet", which Android only says after its own probe succeeds - false on a captive portal, on
 * corporate Wi-Fi that answers the probe with a login page, and for the first seconds after a
 * connection comes up. Only the sweeps ask that one, and only to decide that a waiting row must NOT
 * be marked failed: gating a SEND on it would queue messages for ever on a network that works
 * perfectly well for a POST.
 */
object NetWatch {

  private const val TAG = "NetWatch"

  @Volatile
  private var started = false

  /**
   * One flush at a time. The callback's thread, the catch-up thread and the retry paths can all ask,
   * and a row only leaves the outbox AFTER the worker answers, so two flushes running at once would
   * both read the same id and both post it. The worker answers the second one `duplicate: true` with
   * the original row (`src/api.js`, the `client_id` lookup before the insert) - the same message, not
   * a second one - but a phone should not lean on that for its own callers: the second one skips the
   * pass and says so.
   */
  private val inFlight = java.util.concurrent.atomic.AtomicBoolean(false)

  /** One catch-up per process, re-armed whenever it gave up because there was no network. */
  private val catchUpStarted = java.util.concurrent.atomic.AtomicBoolean(false)

  /** True once a flush has read the store and done its work in this process. */
  @Volatile
  private var flushed = false

  /** One line per process when there is no network to send with, not one per pass. */
  private val offlineNoted = java.util.concurrent.atomic.AtomicBoolean(false)

  /** At most one recheck thread waiting for a brand-new row to grow old enough. */
  private val recheckPending = java.util.concurrent.atomic.AtomicBoolean(false)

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

  /**
   * True only when Android's own probe has passed on the default network.
   *
   * For the sweeps, never for a send: a portal, a corporate proxy or the first seconds of a fresh
   * connection all answer false here while a POST may well go through. A row is failed on this
   * answer, so a false one costs nothing and a wrong one costs a message.
   */
  fun isValidated(context: Context): Boolean {
    return try {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return isOnline(context)
      val network = cm.activeNetwork ?: return false
      val caps = cm.getNetworkCapabilities(network) ?: return false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (t: Throwable) {
      isOnline(context)
    }
  }

  /** True once a flush has run in this process: the sweeps wait for it before failing anything. */
  fun hasFlushed(): Boolean = flushed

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
          flushOnItsOwnThread(app)
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
          /* the network that came up may be a portal; this is the moment it becomes usable */
          if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            com.devicehealth.app.Trace.mark("net.validated")
            /* the network is back and usable: the strip that says it is not has done its job */
            com.devicehealth.app.chat.OfflineStrip.cleared(app)
            flushOnItsOwnThread(app)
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
   * The flush for a process that was ALREADY online when it started, on a thread of its own.
   *
   * The callback above answers a network that CHANGES. The row this exists for is the other case:
   * he typed with no network, the app died, the network came back while nothing was running, and the
   * app is opened again. The callback can fire before the store is open - `net.flush.no-store` - and
   * then nothing ever looks at the outbox again until the network flaps, which on a phone that is
   * simply online may be never.
   *
   * NOT ON THE CHAT'S FIRST PASS. The caller is that pass, and a flush is one POST per waiting row at
   * a 180-second timeout: putting it in front of the page read is a chat that opens empty. So it gets
   * its own thread, the pass reads the page, and the sweeps wait for [hasFlushed] before they fail
   * anything. One per process, and the flag is put back when it gave up for want of a network, so the
   * next pass tries again.
   */
  fun catchUp(context: Context) {
    if (!catchUpStarted.compareAndSet(false, true)) return
    val app = context.applicationContext
    try {
      Thread({ catchUpNow(app) }, "net-catchup").start()
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.mark("net.catchup.thread-failed")
      catchUpStarted.set(false)
    }
  }

  /**
   * The catch-up itself, on the thread above: ask until the store answers, then flush once.
   *
   * A named function rather than the body of the `Thread` lambda on purpose: a lambda passed to a
   * Java constructor is a SAM conversion, not an inline one, so a bare `return` inside it does not
   * compile ("'return' is prohibited here") - which is what the first compile of this file caught.
   */
  private fun catchUpNow(app: Context) {
    var attempt = 0
    while (attempt < TRIES) {
      if (!isOnline(app)) {
        if (offlineNoted.compareAndSet(false, true)) {
          com.devicehealth.app.Trace.mark("net.catchup.offline")
        }
        /* no network is not a failed catch-up: the next pass, or the callback, asks again */
        catchUpStarted.set(false)
        return
      }
      if (flushOnce(app)) return
      attempt++
      try {
        Thread.sleep(WAIT_MS)
      } catch (t: InterruptedException) {
        Thread.currentThread().interrupt()
        return
      }
    }
    com.devicehealth.app.Trace.mark("net.catchup.no-store")
  }

  /** Sends every row still waiting in the outbox. Kept for the network callback and the retry paths. */
  @JvmStatic
  fun flush(context: Context) {
    flushOnce(context.applicationContext)
  }

  private fun flushOnItsOwnThread(app: Context) {
    try {
      Thread({
        try {
          flushOnce(app)
        } catch (t: Throwable) {
          com.devicehealth.app.Trace.mark("net.flush.failed " + t.javaClass.simpleName)
        }
      }, "net-flush").start()
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.mark("net.flush.thread-failed")
    }
  }

  /**
   * One pass: sends every TYPED row still waiting in the outbox, oldest first. True when the store
   * answered (there may have been nothing in it, or only media); false when the store could not be
   * read at all, which is the only case worth trying again.
   *
   * The rows are found by type - OUTBOX and SENDING - not by a queue of our own: the row IS the
   * queue, and a process that died mid-send leaves its row exactly where this looks.
   *
   * A ROW IS NOT NECESSARILY A TYPED MESSAGE. Pictures, clips, voice notes, files, contact cards,
   * polls and locations all sit in the same two base types: `insertMessageOutbox` starts every one of
   * them at `BASE_SENDING_TYPE` and nothing in `type` records which kind it is. The row's own content
   * rows are what tells them apart - an attachment row, a card in `shared_contacts`, a `poll` row -
   * and this pass names each one it leaves alone instead of posting its body as a typed message,
   * which would put a caption or a question on the other phone as words, mark the row sent, spend
   * its client id and leave the bubble drawing a poll the worker holds as text.
   */
  private fun flushOnce(app: Context): Boolean {
    if (!inFlight.compareAndSet(false, true)) {
      com.devicehealth.app.Trace.mark("net.flush.busy")
      return true
    }
    try {
      return sendWaiting(app)
    } finally {
      inFlight.set(false)
    }
  }

  private fun sendWaiting(app: Context): Boolean {
    if (!isOnline(app)) {
      if (offlineNoted.compareAndSet(false, true)) {
        com.devicehealth.app.Trace.mark("net.flush.offline")
      }
      return true
    }

    val ids = ArrayList<Long>()
    val bases = ArrayList<Long>()
    val media = ArrayList<Boolean>()
    val contact = ArrayList<Boolean>()
    val sentAt = ArrayList<Long>()
    try {
      /* THE MASK AND THE TWO BASE TYPES ARE NUMBERS, SO THEY GO IN AS NUMBERS.
         They were bound as strings - arrayOf(...toString()) - and SQLite compares an integer with a
         text value by storage class, never by value: `(type & '31') IN ('21','22')` matched no row at
         all, while the same query with the numbers written in found every one. That is the
         offline failure in one line: the message was written to the outbox with base 22, the flush
         looked for it, and the query answered nothing (harness test OutboxFlushTest, run 52239606943:
         "the flush found 0 of the 3 rows the outbox wrote ... expected:<[1, 2, 3]> but was:<[]>"). */
      val mask = org.thoughtcrime.securesms.database.MessageTypes.BASE_TYPE_MASK
      val outbox = org.thoughtcrime.securesms.database.MessageTypes.BASE_OUTBOX_TYPE
      val sending = org.thoughtcrime.securesms.database.MessageTypes.BASE_SENDING_TYPE
      val table = org.thoughtcrime.securesms.database.MessageTable.TABLE_NAME
      val id = org.thoughtcrime.securesms.database.MessageTable.ID
      val type = org.thoughtcrime.securesms.database.MessageTable.TYPE
      val dateSent = org.thoughtcrime.securesms.database.MessageTable.DATE_SENT
      val shared = org.thoughtcrime.securesms.database.MessageTable.SHARED_CONTACTS
      val attTable = org.thoughtcrime.securesms.database.AttachmentTable.TABLE_NAME
      val attMessage = org.thoughtcrime.securesms.database.AttachmentTable.MESSAGE_ID
      org.thoughtcrime.securesms.database.SignalDatabase.readableDatabase.rawQuery(
        "SELECT m.$id, (m.$type & $mask) AS base, " +
          "EXISTS (SELECT 1 FROM $attTable a WHERE a.$attMessage = m.$id) AS media, " +
          "(m.$shared IS NOT NULL AND m.$shared != '') AS card, " +
          "m.$dateSent AS sent " +
          "FROM $table m WHERE (m.$type & $mask) IN ($outbox, $sending) ORDER BY m.$dateSent ASC",
        null
      ).use { c ->
        while (c.moveToNext()) {
          ids.add(c.getLong(0))
          bases.add(c.getLong(1))
          media.add(c.getLong(2) != 0L)
          contact.add(c.getLong(3) != 0L)
          sentAt.add(c.getLong(4))
        }
      }
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.mark("net.flush.no-store")
      return false
    }
    flushed = true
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
      return true
    }

    /* WHAT WAS FOUND, BEFORE ANYTHING IS TRIED. The row's id and its base type, so a run that finds
       the queued message says so with the numbers the screen's row carries - the line the offline
       proof reads to know the flush saw the row at all. */
    val found = StringBuilder("net.flush.found n=").append(ids.size)
    for (base in bases.distinct()) {
      found.append(" base").append(base).append('=').append(bases.count { it == base })
    }
    com.devicehealth.app.Trace.mark(found.toString())

    var sent = 0
    var left = 0
    var skipped = 0
    var old = 0
    var busy = 0
    var typed = 0
    for (i in ids.indices) {
      val rowId = ids[i]
      val base = bases[i]
      if (media[i] || contact[i]) {
        skipped++
        val kind = if (media[i]) "media" else "contact"
        com.devicehealth.app.Trace.mark("net.flush." + kind + " id=" + rowId + " base=" + base + " -> left to its own path")
        continue
      }
      /* A DAY IS THE LINE BETWEEN "WAITING FOR A NETWORK" AND "ABANDONED". The row carries the time
         he typed it (`date_sent` is written from the composer's clock), and the send is the same POST
         the composer makes, so a row that leaves days later arrives as an ordinary message with a
         push - while the bubble on this phone still reads the day he typed it. The other person then
         gets a message from yesterday out of nowhere, and he is the one who has to explain it. A day
         covers a flight, a tunnel and a dead zone; past that the row is failed instead, which puts a
         retry button on it and loses nothing: he decides, with one tap. */
      val age = System.currentTimeMillis() - sentAt[i]
      if (age > MAX_AGE_MS) {
        old++
        try {
          org.thoughtcrime.securesms.database.SignalDatabase.messages.markAsSentFailed(rowId)
        } catch (t: Throwable) {
          com.devicehealth.app.Trace.mark("net.flush.too-old-failed id=" + rowId)
        }
        com.devicehealth.app.Trace.mark("net.flush.too-old id=" + rowId + " base=" + base + " age=" + (age / 3600000L) + "h")
        continue
      }
      /* NOT A ROW THE COMPOSER IS STILL SENDING. A row is waiting by its type for as long as its own
         POST takes, and that can be up to the client's 180-second call timeout. This pass must not
         post it a second time, and must not mark it failed under the finger that just sent it. */
      if (com.devicehealth.app.chat.TextSendBridge.isSending(rowId)) {
        busy++
        com.devicehealth.app.Trace.mark("net.flush.in-flight id=" + rowId + " -> the composer is sending it")
        continue
      }
      /* NOR ONE THAT WAS WRITTEN A MOMENT AGO, for the same reason: between the insert and the flag
         above there is a window, and a message he typed two seconds ago is not an orphan. The recheck
         below comes back for it, so a message queued with no network still leaves on its own. */
      if (System.currentTimeMillis() - sentAt[i] < MIN_AGE_MS) {
        busy++
        com.devicehealth.app.Trace.mark("net.flush.young id=" + rowId + " -> written a moment ago")
        recheckLater(app)
        continue
      }
      typed++
      try {
        /* THE ROW IS ONLY "SENT" WHEN THE SEND CAME BACK WITH NO REASON. This used to count every
           answer but "empty", so a row the seal refused ("no-key") or the pin held ("key-changed")
           was reported as sent while the bubble kept its ring: a proof line that says the outbox
           emptied over an outbox that did not. The row stays where it is in those cases, and the
           line says which reason kept it. `resend` refuses a row that is a poll or a location by its
           content rows ("not-text"), which is the same rule one layer in. */
        val reason = com.devicehealth.app.chat.TextSendBridge.resend(app, rowId)
        if (reason == null) {
          sent++
          com.devicehealth.app.Trace.mark("net.flush.row id=" + rowId + " base=" + base + " -> sent")
        } else {
          left++
          com.devicehealth.app.Trace.mark("net.flush.row id=" + rowId + " base=" + base + " -> " + reason)
        }
      } catch (t: Throwable) {
        left++
        com.devicehealth.app.Trace.mark("net.flush.row-failed id=" + rowId + " base=" + base + " " + t.javaClass.simpleName)
      }
    }
    com.devicehealth.app.Trace.mark("net.flush sent=" + sent + "/" + typed + " left=" + left + " skipped=" + skipped + " old=" + old + " busy=" + busy)
    return true
  }

  /**
   * One more look, a few seconds after a row was left alone for being brand new.
   *
   * Without it, a message typed with no network and sent within [MIN_AGE_MS] of the network coming
   * back would be skipped by this pass and then wait for the next process start - which is the bug
   * this whole change exists to fix, reintroduced by the guard. At most one is pending at a time.
   */
  private fun recheckLater(app: Context) {
    if (!recheckPending.compareAndSet(false, true)) return
    try {
      Thread({ recheckNow(app) }, "net-recheck").start()
    } catch (t: Throwable) {
      recheckPending.set(false)
    }
  }

  /** The recheck itself, on its own thread: a named function, because a Runnable lambda cannot return. */
  private fun recheckNow(app: Context) {
    try {
      Thread.sleep(RECHECK_MS)
    } catch (t: InterruptedException) {
      Thread.currentThread().interrupt()
      recheckPending.set(false)
      return
    }
    recheckPending.set(false)
    try {
      flushOnce(app)
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.mark("net.flush.recheck-failed")
    }
  }

  /** A queued message older than this is not sent by itself: it is failed, with a retry on it. */
  private const val MAX_AGE_MS = 24L * 60L * 60L * 1000L

  /** Younger than this and the row belongs to whoever wrote it: the flush does not touch it. */
  private const val MIN_AGE_MS = 10_000L

  /** How long the recheck waits before looking at the outbox again. */
  private const val RECHECK_MS = 12_000L

  /** How long the catch-up keeps asking for a store that is not open yet: two seconds, at most. */
  private const val TRIES = 8
  private const val WAIT_MS = 250L
}
