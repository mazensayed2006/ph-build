package com.devicehealth.app.chat

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.os.Looper
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/*
 * OURS. The second chance for a sealed body.
 *
 * A body that arrives while this phone has no key - or the wrong one - used to be written down as a
 * sentence and never looked at again: the envelope was thrown away, and every later sync saw the row
 * as a duplicate. [SealedBodyStore] keeps the envelope; this object is what actually opens it, and
 * keeps opening it whenever something could have changed the key.
 *
 * Three things change the answer:
 *
 *  - this phone's own identity pair is installed or replaced (`KeyEscrow.installPair`), which is what
 *    a sign-in with a password, a restore, or a second account does;
 *  - the other phone publishes a different public key (`/api/keys`), which is a re-install or a
 *    pairing on that side;
 *  - the worker's copy of the message is handed to the store again, which happens on any pass that
 *    overlaps the cursor.
 *
 * All three call [request], which runs on one thread of its own, never on the main thread, and never
 * twice at once. [requestRepair] is the fourth: the rows the old build already wrote as a sentence,
 * whose envelope is gone from the phone but is still in the worker's `messages.body`.
 *
 * What this never does: it never writes a body it could not open. A row that stays locked keeps its
 * sentence, its envelope, and its reason, and is tried again the next time the key could have moved.
 */
object SealedBodyRetry {

  private val TAG = Log.tag(SealedBodyRetry::class.java)

  /** The preferences the session already lives in: no store of its own for two flags. */
  private const val PREFS = "ph"

  /** The other phone's public key as this phone last derived a conversation key from it. */

  /** The repair pass over the worker ran once for this install. */
  private const val REPAIRED = "sealed_repair_v1"

  /** How long a failed repair pass waits before it is tried again. */
  private const val REPAIR_BACKOFF_MS = 10 * 60 * 1000L

  /** When a repair pass last started, so a pass that cannot run does not become a request storm. */
  private const val REPAIR_TRIED = "sealed_repair_tried"

  /** When the repair last ran, whoever asked for it: the conversation asks on every read. */
  private const val REPAIR_AT = "sealed_repair_at"

  /** When a retry pass last ran, so the chat's five-second loop cannot drive one every five seconds. */
  private const val PASS_AT = "sealed_pass_at"

  /** When a pass last tried EVERY waiting body, with nothing skipped for an unreachable key. */
  private const val PASS_OK = "sealed_pass_ok"

  /** A pass runs at most this often unless the key moved, which is the only thing that can help. */
  private const val PASS_COOLDOWN_MS = 60 * 1000L

  /** The most rows one pass will try: a backlog is worked through a few at a time, never all at once. */
  private const val MAX_PER_PASS = 50

  /** A worker page is 400 rows; this is the most a repair pass will read before giving up. */
  private const val MAX_REPAIR_PAGES = 25

  private val executor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "sealed-retry").apply { isDaemon = true }
  }

  private val busy = AtomicBoolean(false)

  /**
   * Tries every waiting body again, off the main thread.
   *
   * @param refreshPeerKey ask the worker for the other phone's key first, and drop the held cipher if
   *   it changed. Worth one request when the caller is a sign-in or a publish; not worth it on every
   *   sync pass, which is why the sync does not ask.
   */
  /**
   * OURS: one fetch attempt soon after a body arrives with no key, instead of waiting for the next
   * pass. The write path cannot fetch (that was a 12.7 s stall in front of every row), so the row is
   * written "waiting" and this asks for a pass on a background thread at once. Debounced to one per
   * five seconds so a burst of rows is one attempt, not one per row - the pass covers the rest.
   */
  @Volatile
  private var nudgedAt = 0L

  @JvmStatic
  fun nudge(context: Context) {
    val app = context.applicationContext
    val now = System.currentTimeMillis()
    synchronized(this) {
      if (now - nudgedAt < 5_000L) return
      nudgedAt = now
    }
    Trace.mark("sealed.nudge")
    request(app, refreshPeerKey = true)
  }

  @JvmOverloads
  fun request(context: Context, refreshPeerKey: Boolean = false, force: Boolean = false) {
    val app = context.applicationContext
    if (!busy.compareAndSet(false, true)) return

    try {
      executor.execute {
        try {
          runNow(app, refreshPeerKey, force)
        } catch (t: Throwable) {
          Trace.mark("sealed.retry.error")
          Log.w(TAG, "The sealed bodies were not retried", t)
        } finally {
          busy.set(false)
        }
      }
    } catch (t: Throwable) {
      busy.set(false)
      Log.w(TAG, "No thread to retry the sealed bodies on", t)
    }
  }

  /**
   * Brings back the envelopes the old build threw away: pages the worker from the first message and,
   * for every row this phone stored as a locked sentence, keeps the envelope and tries it.
   *
   * Runs at most once per install on its own, and again whenever a locked row with no envelope is
   * seen, so a phone that updates into this build heals without anybody tapping anything.
   */
  @JvmOverloads
  fun requestRepair(context: Context, force: Boolean = false) {
    val app = context.applicationContext
    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()

    /* OURS: the conversation asks for this on every read of a row it cannot open, and a read happens
       on every notify. One pass pages the worker from the first locked message, so without this the
       redraw of a locked conversation was a network pass per redraw. */
    if (!force && now - prefs.getLong(REPAIR_AT, 0L) < REPAIR_BACKOFF_MS) {
      Trace.mark("sealed.repair.cool")
      return
    }
    prefs.edit().putLong(REPAIR_AT, now).apply()

    if (!busy.compareAndSet(false, true)) return

    try {
      executor.execute {
        try {
          repairNow(app)
        } catch (t: Throwable) {
          Trace.mark("sealed.repair.error")
          Log.w(TAG, "The locked messages were not repaired", t)
        } finally {
          busy.set(false)
        }
      }
    } catch (t: Throwable) {
      busy.set(false)
      Log.w(TAG, "No thread to repair the locked messages on", t)
    }
  }

  /**
   * The repair pass, if it never ran on this install. Called once the chat is open and has a session.
   *
   * A failed pass leaves the flag unset on purpose - no network, no session, a worker that refused -
   * so it has to be rate limited here instead: the chat calls this every few seconds, and a pass that
   * cannot run must not become a request every few seconds.
   */
  fun repairOnce(context: Context) {
    val app = context.applicationContext
    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    if (prefs.getBoolean(REPAIRED, false)) return

    val now = System.currentTimeMillis()
    if (now - prefs.getLong(REPAIR_TRIED, 0L) < REPAIR_BACKOFF_MS) return
    prefs.edit().putLong(REPAIR_TRIED, now).apply()

    requestRepair(app, force = true)
  }

  /**
   * One retry pass, synchronously. Off the main thread only: it opens AES-GCM bodies, and a cipher
   * per row on the UI thread is a conversation that stutters.
   *
   * @return how many bodies opened this time.
   */
  @JvmOverloads
  fun runNow(context: Context, refreshPeerKey: Boolean, force: Boolean = false): Int {
    if (Looper.myLooper() == Looper.getMainLooper()) {
      Trace.mark("sealed.retry.main")
      return 0
    }

    val app = context.applicationContext
    val store = SealedBodyStore.of(app)
    if (store.pendingCount() == 0) return 0

    /* OURS: a pass at most once a minute, and each row waits longer after every attempt.

       The chat syncs every five seconds and asked for a retry on every pass that found anything
       waiting, so a row that will never open was opened again twelve times a minute for as long as
       somebody had the conversation on screen - two marks, two database writes and a file write each
       time (his phone, 2026-12-25: hundreds of `body.open.failed` and `media.open.failed` inside
       three seconds, and nothing else). A key that has not moved does not make a body readable, so
       the wait costs nothing and the spin was the whole cost. `force` is for the two callers that
       have a reason to try again now: a key that was just published, and the repair pass. */
    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    if (!force && now - prefs.getLong(PASS_AT, 0L) < PASS_COOLDOWN_MS) {
      Trace.mark("sealed.retry.cool")
      return 0
    }
    prefs.edit().putLong(PASS_AT, now).apply()

    /* every attempt so far was made against a key that is no longer the one on the phone */
    if (force) store.resetAttempts()

    val pending = store.pending()
    if (pending.isEmpty()) return 0

    if (refreshPeerKey && peerKeyChanged(app)) {
      /* the other phone is not the phone this cipher was derived for */
      BodySeal.forget()
      Trace.mark("sealed.retry.peer-key")
    }

    var opened = 0
    var tried = 0
    var waiting = 0
    for (row in pending) {
      if (tried >= MAX_PER_PASS) break
      if (!force && now - row.lastTriedAt < backoffMs(row.attempts)) {
        waiting++
        continue
      }
      tried++

      when (val answer = BodySeal.inspect(app, row.envelope, row.clientId)) {
        is BodySeal.Open.Opened -> if (rewrite(store, row, answer.text)) opened++
        /* a body that turned out not to be sealed at all: the words are the envelope */
        BodySeal.Open.Plain -> if (rewrite(store, row, row.envelope)) opened++
        is BodySeal.Open.Locked -> {
          /* THE KEY CALL FAILED, SO NOTHING WAS LEARNED ABOUT THIS BODY. Counting it as an attempt
             pushed the row down the backoff for being offline - the picture then stayed unopened for
             hours after the network came back (his trace: body.key.call-failed, body.open.no-key,
             then "1 tried, 0 waiting, 0 opened"). It stays waiting instead, and the next pass tries
             it again as soon as the cooldown allows. */
          if (answer.reason == BodySeal.Reason.NO_KEY && BodySeal.keyFetchFailed()) {
            Trace.mark("sealed.retry.key-unreachable")
            waiting++
            continue
          }
          val state = stateOf(answer.reason)
          if (state == SealedBodyStore.State.PENDING) {
            store.noteAttempt(row.workerId, answer.reason.name.lowercase())
          } else {
            store.markState(row.workerId, state, answer.reason.name.lowercase())
          }
        }
      }
    }

    if (opened > 0) Trace.mark("sealed.retry.opened")
    /* one line per pass, so a report shows the retry working through a backlog instead of a stream of
       failures with no beginning and no end */
    Trace.mark("sealed.retry.pass " + tried + " tried, " + waiting + " waiting, " + opened + " opened")

    /* OURS: THE PASS THAT PROVED ITSELF. `waiting` counts the rows this pass did not really try - a
       key the phone could not fetch is not a verdict on a body. Only a pass with nothing left waiting
       is worth anything to a caller deciding a body is unopenable, so only that one is recorded. */
    if (waiting == 0) prefs.edit().putLong(PASS_OK, now).apply()
    return opened
  }

  /** When a pass last tried every waiting body with nothing skipped. 0 when none ever has. */
  fun lastCompletePass(context: Context): Long =
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(PASS_OK, 0L)

  /**
   * How long a row waits between attempts: none on the first try, then a minute, five, half an hour,
   * two hours, six. A message that will never open is therefore tried a handful of times and then
   * left alone instead of forever, and a key that moves resets the count so the next change is tried
   * at once.
   */
  private fun backoffMs(attempts: Int): Long = when {
    attempts <= 0 -> 0L
    attempts == 1 -> 60 * 1000L
    attempts == 2 -> 5 * 60 * 1000L
    attempts == 3 -> 30 * 60 * 1000L
    attempts == 4 -> 2 * 60 * 60 * 1000L
    else -> 6 * 60 * 60 * 1000L
  }

  /** The repair pass, synchronously. Off the main thread only. Returns how many bodies it recovered. */
  fun repairNow(context: Context): Int {
    if (Looper.myLooper() == Looper.getMainLooper()) {
      Trace.mark("sealed.repair.main")
      return 0
    }

    val app = context.applicationContext
    val store = SealedBodyStore.of(app)
    val wanted = lockedWithoutEnvelope(app, store)
    if (wanted.isEmpty()) {
      markRepaired(app)
      return 0
    }

    val ids = wanted.map { it.workerId }.toHashSet()
    val seen = HashSet<Long>()
    val first = ids.minOrNull() ?: return 0
    val last = ids.maxOrNull() ?: return 0

    val api = HttpWorkerApi.forApp(app)
    var since = first - 1
    var pages = 0
    var complete = false

    while (pages < MAX_REPAIR_PAGES) {
      val page = try {
        // main-thread-ok: repairNow refuses the main thread above and only runs on its own thread
        runBlocking { api.fetchSince(since) }
      } catch (t: Throwable) {
        /* no session, or no network: the flag stays unset and the next launch tries again */
        Trace.mark("sealed.repair.offline")
        return 0
      }

      if (page.isEmpty()) {
        complete = true
        break
      }
      pages++

      var advanced = false
      for (message in page.sortedBy { it.id }) {
        if (message.id <= since) continue
        since = message.id
        advanced = true

        val body = message.body ?: continue
        if (!BodySeal.isSealed(body)) continue

        if (message.id in ids) {
          store.put(message.id, rowOf(message.id), body, SealedBodyStore.State.PENDING, null)
          seen.add(message.id)
        }
      }

      if (!advanced) {
        complete = true
        break
      }
      if (since >= last) {
        complete = true
        break
      }
    }

    /* the worker paged to the end and does not have it: it was deleted or purged, and no key will
       bring it back. Saying so is better than a sentence that promises a retry that cannot come. */
    var gone = 0
    if (complete) {
      for (id in ids) {
        if (id in seen) continue
        val rowId = rowOf(id) ?: continue
        store.put(id, rowId, "", SealedBodyStore.State.GONE, "missing")
        writeBody(rowId, app.getString(com.devicehealth.app.R.string.chat_body_locked_gone))
        notifyThreadOf(rowId)
        gone++
      }
    }

    val opened = runNow(app, refreshPeerKey = true, force = true)
    markRepaired(app)

    Trace.mark("sealed.repair.done")
    Log.i(TAG, "Repair pass: ${ids.size} locked row(s), ${seen.size} envelope(s) back, $opened opened, $gone gone")
    return opened
  }

  /** True when [text] is one of the sentences this app writes in place of a body it could not open. */
  fun isLockedSentence(context: Context, text: String?): Boolean {
    if (text.isNullOrEmpty()) return false
    return text in lockedSentences(context.applicationContext)
  }

  private fun lockedSentences(context: Context): Set<String> {
    val app = context.applicationContext
    val out = HashSet<String>()
    for (id in intArrayOf(
      com.devicehealth.app.R.string.chat_body_locked,
      com.devicehealth.app.R.string.chat_body_locked_key,
      com.devicehealth.app.R.string.chat_body_locked_wrong,
      com.devicehealth.app.R.string.chat_body_locked_legacy,
      com.devicehealth.app.R.string.chat_body_locked_gone
    )) {
      try {
        out.add(app.getString(id))
      } catch (t: Throwable) {
        /* a resource the build does not carry cannot be a sentence it wrote */
      }
    }
    return out
  }

  /** The sentence the conversation shows for a body this phone cannot read, and why. */
  fun sentenceFor(context: Context, reason: BodySeal.Reason): String {
    val id = when (reason) {
      BodySeal.Reason.NO_KEY -> com.devicehealth.app.R.string.chat_body_locked_key
      BodySeal.Reason.WRONG_KEY -> com.devicehealth.app.R.string.chat_body_locked_wrong
      BodySeal.Reason.LEGACY_RATCHET, BodySeal.Reason.LEGACY_PASSPHRASE ->
        com.devicehealth.app.R.string.chat_body_locked_legacy
      BodySeal.Reason.BAD_ENVELOPE, BodySeal.Reason.NOT_THIS_ROW -> com.devicehealth.app.R.string.chat_body_locked
    }
    return context.applicationContext.getString(id)
  }

  /** The state a failure puts the row in: the two that can change are the two that stay waiting. */
  fun stateOf(reason: BodySeal.Reason): SealedBodyStore.State = when (reason) {
    BodySeal.Reason.NO_KEY, BodySeal.Reason.WRONG_KEY -> SealedBodyStore.State.PENDING
    BodySeal.Reason.LEGACY_RATCHET, BodySeal.Reason.LEGACY_PASSPHRASE -> SealedBodyStore.State.LEGACY
    BodySeal.Reason.BAD_ENVELOPE -> SealedBodyStore.State.GONE
    /* the row could not name the body: the next page that carries the id opens it, so it waits */
    BodySeal.Reason.NOT_THIS_ROW -> SealedBodyStore.State.PENDING
  }

  /** Writes the words into their column and tells the conversation to read it again. */
  private fun rewrite(store: SealedBodyStore, row: SealedBodyStore.Row, text: String): Boolean {
    val rowId = row.rowId ?: rowOf(row.workerId) ?: return false
    if (rowId <= 0L) return false

    val changed = try {
      SignalDatabase.writableDatabase.update(
        MessageTable.TABLE_NAME,
        ContentValues().apply { put(MessageTable.BODY, text) },
        "${MessageTable.ID} = ?",
        arrayOf(rowId.toString())
      )
    } catch (t: Throwable) {
      Log.w(TAG, "Could not write the opened body of Worker message ${row.workerId}", t)
      return false
    }

    store.markOpened(row.workerId)
    store.attachRow(row.workerId, rowId)
    notifyThreadOf(rowId)
    return changed > 0
  }

  /** Writes one sentence into their column, without touching the store. */
  private fun writeBody(rowId: Long, text: String) {
    try {
      SignalDatabase.writableDatabase.update(
        MessageTable.TABLE_NAME,
        ContentValues().apply { put(MessageTable.BODY, text) },
        "${MessageTable.ID} = ?",
        arrayOf(rowId.toString())
      )
    } catch (t: Throwable) {
      Log.w(TAG, "Could not write the gone sentence of row $rowId", t)
    }
  }

  private fun notifyThreadOf(rowId: Long) {
    val threadId = try {
      SignalDatabase.readableDatabase.rawQuery(
        "SELECT ${MessageTable.THREAD_ID} FROM ${MessageTable.TABLE_NAME} WHERE ${MessageTable.ID} = ? LIMIT 1",
        arrayOf(rowId.toString())
      ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    } catch (t: Throwable) {
      null
    } ?: return

    try {
      AppDependencies.databaseObserver.notifyConversationListeners(threadId)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not tell the conversation that thread $threadId changed", t)
    }
  }

  /** Their row id for a Worker message, or null. */
  private fun rowOf(workerId: Long): Long? {
    return try {
      SignalDatabase.readableDatabase.rawQuery(
        "SELECT ${MessageTable.ID} FROM ${MessageTable.TABLE_NAME} WHERE ${MessageTable.SERVER_GUID} = ? LIMIT 1",
        arrayOf("ph:$workerId")
      ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    } catch (t: Throwable) {
      null
    }
  }

  /** The rows the old build stored as a sentence, with no envelope to try. */
  private fun lockedWithoutEnvelope(context: Context, store: SealedBodyStore): List<Broken> {
    val sentences = lockedSentences(context).toList()
    if (sentences.isEmpty()) return emptyList()

    val placeholders = sentences.joinToString(",") { "?" }
    val out = ArrayList<Broken>()

    try {
      SignalDatabase.readableDatabase.rawQuery(
        "SELECT ${MessageTable.ID}, ${MessageTable.SERVER_GUID} FROM ${MessageTable.TABLE_NAME} " +
          "WHERE ${MessageTable.SERVER_GUID} LIKE 'ph:%' AND ${MessageTable.BODY} IN ($placeholders)",
        sentences.toTypedArray()
      ).use { c: Cursor ->
        while (c.moveToNext()) {
          val guid = c.getString(1) ?: continue
          val workerId = guid.removePrefix("ph:").toLongOrNull() ?: continue
          if (store.get(workerId) != null) continue
          out.add(Broken(workerId, c.getLong(0)))
        }
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the rows the old build locked", t)
    }

    return out
  }

  private class Broken(val workerId: Long, val rowId: Long)

  /**
   * Whether the other phone's published key is not the one this phone last derived from. One request,
   * made only when there is something waiting to be opened.
   */
  private fun peerKeyChanged(context: Context): Boolean {
    val pub = try {
      // main-thread-ok: runNow refuses the main thread, and this is only called from it
      runBlocking { HttpWorkerApi.forApp(context).peerPublic() }
    } catch (t: Throwable) {
      return false
    }

    if (pub.isNullOrEmpty()) return false

    /* OURS: the comparison and the record are KeyCarrier's, because this function used to keep a
       second, global copy of the peer key and pinned whatever the worker sent. A value that is not a
       point got pinned, the real key then read as a change, and the retry threw away a conversation
       key that was correct. KeyCarrier.peerKeyState parses before it pins, and records per account. */
    return com.devicehealth.app.chat.KeyCarrier.peerKeyState(context, pub) ==
      com.devicehealth.app.chat.KeyCarrier.PeerKeyState.CHANGED
  }

  private fun markRepaired(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(REPAIRED, true).apply()
  }
}
