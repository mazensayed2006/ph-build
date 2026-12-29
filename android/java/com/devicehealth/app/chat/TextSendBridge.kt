package com.devicehealth.app.chat

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import com.devicehealth.app.PinStore
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import com.devicehealth.app.net.MessageKind
import com.devicehealth.app.net.SendRequest
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.AttachmentTable
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.mms.OutgoingMessage

/*
 * OURS. Where a typed message goes, instead of Signal's job queue.
 *
 * The composer builds a Signal `OutgoingMessage` and hands it to `MessageSender.send`, which writes
 * the row and enqueues `IndividualSendJobV2` - a job that talks to Signal's servers. This app has
 * none, so a typed message appeared, sat at "sending", and was finally marked failed: it never left
 * the phone. `MediaSendBridge` already takes the picked files off that path; this is the same thing
 * for the words.
 *
 * The order is Signal's own, minus the server:
 *
 * 1. the row goes into the outbox (`insertMessageOutbox`) before the network, so the bubble appears
 *    at once and the text is in the store if the send fails - the same reason their code inserts
 *    first;
 * 2. the body is sealed on this phone ([BodySeal]); a phone that cannot seal does not send, because
 *    the alternative is the words in the worker's database in the clear;
 * 3. `POST /api/send` with the sealed body, the quoted message's worker id and one client id, so a
 *    repeat cannot become a second message;
 * 4. on the answer the row gets `ph:<id>` in `server_guid` and is marked sent. The guid is what keeps
 *    the sync's echo of this same message from arriving as a second, incoming row;
 * 5. a refusal marks the row failed (`markAsSentFailed`), which is the state their own retry button
 *    already reads.
 *
 * The row's body stays the plain words: it is what this phone shows. Only what goes on the wire is
 * sealed.
 */
object TextSendBridge {

  private val TAG = Log.tag(TextSendBridge::class.java)

  /** The guid the store reads back as a worker id (`SignalStoreChatStore.guidFor`). */
  private const val GUID_PREFIX = "ph:"

  /**
   * THE ROWS THIS PROCESS IS POSTING RIGHT NOW.
   *
   * The flush finds a waiting row by its type, and a row the composer has just written is waiting by
   * its type for as long as its own POST takes - up to the client's 180-second call timeout. Nothing
   * else may touch it in that window: a second POST of the same row, a `markAsSentFailed` racing the
   * composer's `markAsSent`, or a `markAsSent` overwriting the id the other one got are all ways for
   * the bubble under his finger to flicker or end up in a state he did not cause. So every send adds
   * its row here before it posts and takes it out afterwards, and the flush asks [isSending] and
   * leaves the row alone.
   */
  private val sendingNow: MutableSet<Long> =
    java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Long, Boolean>())

  /** True while this process is posting [rowId]: the flush must not touch it. */
  @JvmStatic
  fun isSending(rowId: Long): Boolean = sendingNow.contains(rowId)

  /**
   * True when this message is one this bridge owns: words only, nothing for the media path, no
   * scheduled time and no edit. Everything else keeps Signal's own path.
   */
  fun handles(message: OutgoingMessage): Boolean =
    message.body.isNotBlank() &&
      message.attachments.isEmpty() &&
      message.linkPreviews.isEmpty() &&
      message.sharedContacts.isEmpty() &&
      message.poll == null &&
      !message.isViewOnce &&
      message.scheduledDate == -1L &&
      message.messageToEdit == 0L

  /**
   * Sends [message] to the worker. Null when it went; otherwise the reason it did not, in the few
   * words a screen can say out loud ("no-key", "insert-failed", "refused").
   *
   * Blocking on purpose: it is one small request, and the caller runs it on the IO scheduler, the
   * same place their own send ran. A reason leaves a failed row in the thread, which is the honest
   * answer - the words are still there to retry.
   */
  fun send(context: Context, threadId: Long, message: OutgoingMessage): String? {
    val app = context.applicationContext

    /* READ-ONLY, AND IT SAYS SO. A stale record opened offline gives the history but not the sending:
       the words would leave sealed with a key the account may have moved on from, and he has already
       been told the PIN is out of date. The row is not written, so there is nothing to retry by hand
       until the server has seen the new PIN. */
    if (PinStore.readOnly(app)) {
      Trace.mark("text.send.readonly")
      android.os.Handler(android.os.Looper.getMainLooper()).post {
        try {
          android.widget.Toast.makeText(app, com.devicehealth.app.R.string.pin_readonly_sending_off,
            android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {}
      }
      return "readonly"
    }

    /* NO NETWORK IS NOT A REFUSAL, AND IT IS NOT A SEAL EITHER.
       The seal needs the other phone's public key, and that key is fetched from the worker: with the
       radio off there is nothing to derive from, so sealing first turned every offline message into
       `text.send.no-key` and dropped it - the row was never written, so nothing could be queued and
       nothing could flush. The row goes into the outbox with the words it was given, and the flush
       seals it at the moment there is a network again (`resend` reads the row and seals it then). */
    if (!com.devicehealth.app.net.NetWatch.isOnline(app)) {
      val queued = try {
        SignalDatabase.messages.insertMessageOutbox(message, threadId).messageId
      } catch (t: Throwable) {
        Trace.mark("text.send.insert-failed")
        Log.w(TAG, "The outbox refused the row", t)
        return "insert-failed"
      }
      /* WHAT WAS WRITTEN, AND AS WHAT. The flush then found no outbox row while the screen still
         showed this one waiting (offline proof, 28/12 00:12: `net.flush.scan rows=35` and
         `net.flush.none`), so the question is whether the row exists and what base type it carries.
         One line answers it: the id the insert answered, and the type read back from the table. */
      Trace.mark("text.send.queued id=" + queued + " type=" + typeOf(app, queued))
      Trace.mark("composer.send.offline text")
      Log.w(TAG, "No connection: the message stays in the outbox, sealed when the network returns (row $queued)")
      return "offline"
    }

    /* OURS: this phone's own key goes up before the first send, not only when a screen happens to
       open. Sealing needs the OTHER phone's key, so a phone that only ever sends used to publish
       nothing at all, and the other side could open none of its messages. It is an enqueue, and a
       failure is traced inside KeyPublish - a message going out beats a key that could not be
       posted.

       AND IT IS AN ENQUEUE THAT MUST NOT COST THE SEND A ROUND TRIP. `ensure` re-posts the key
       whenever the record is older than half an hour, so in front of every message it opened a
       second connection to the worker beside the POST: his trace has the PUT finishing at +3845 ms
       inside a send that took 8047 ms, for a key that had not moved. `ensureIfChanged` posts only
       when the value differs from the recorded one, with the same comparison `publishOnce` makes. */
    try {
      com.devicehealth.app.chat.KeyPublish.ensureIfChanged(app)
    } catch (t: Throwable) {
      Trace.mark("text.send.publish-failed")
    }

    /* OURS: THE ROW FIRST, SO THE BODY CAN BE BOUND TO IT.

       The envelope used to be built before the row existed, so the AAD could say which conversation
       a body belonged to but not which message - and the worker, which stores every envelope and
       hands it back, could serve message A's words under message B's row and the phone drew them as
       genuine. The row's own client id (`row:<local id>`, the value the worker dedupes on) is what
       fixes that, and it does not exist until the row does. The insert carries the words, not the
       envelope, so moving it above the seal changes nothing about what the row holds.

       The cost is the failure path: a seal that cannot happen now leaves a row that says the message
       did not go, instead of no row at all. That is the same treatment the key-changed branch has
       always given, and it is better than the words vanishing from the thread. */
    val localId = try {
      SignalDatabase.messages.insertMessageOutbox(message, threadId).messageId
    } catch (t: Throwable) {
      Trace.mark("text.send.insert-failed")
      Log.w(TAG, "The outbox refused the row", t)
      return "insert-failed"
    }

    val sealStart = android.os.SystemClock.elapsedRealtime()
    val sealAnswer = BodySeal.sealChecked(app, message.body, clientIdFor(localId))
    com.devicehealth.app.Perf.note("send.seal", android.os.SystemClock.elapsedRealtime() - sealStart, true)
    if (sealAnswer is BodySeal.Sealed.KeyChanged) {
      /* OURS: the other phone's key moved and nobody accepted it. The words are kept as a row - he
         typed them - and the row says it did not go, with a reason the screen can say out loud.
         Sealing anyway would hand them to a key no person agreed to, which is what the pin is for.
         Accepting the key in the chat is the way back. */
      Trace.mark("text.send.key-changed")
      try {
        SignalDatabase.messages.markAsSentFailed(localId)
        com.devicehealth.app.chat.KeyCarrier.noteBlockedRow(app, localId)
      } catch (t: Throwable) {
        Log.w(TAG, "the held row could not be written", t)
      }
      return "key-changed"
    }
    val sealed = (sealAnswer as? BodySeal.Sealed.Ok)?.body
    if (sealed == null) {
      Trace.mark("text.send.no-key")
      Log.w(TAG, "No conversation key: the message was not sent")
      try {
        SignalDatabase.messages.markAsSentFailed(localId)
      } catch (t: Throwable) {
        Log.w(TAG, "the row could not be marked failed", t)
      }
      return "no-key"
    }

    /* OURS: the disappearing-messages clock on the user's own message.

       Their footer starts that clock for an incoming message (ConversationItemFooter.presentTimer)
       and, for an outgoing one, waits for the peer's read receipt - which this Worker never sends.
       A message written with a timer set therefore kept its timer in the row and never counted down,
       so the setting looked like it was saved and nothing else. What this app promises is "N after
       it was sent", so the clock starts here, where the row is written; the manager deletes the row
       when it runs out, and reads expire_started back on the next start, so a restart keeps it. */
    if (message.expiresIn > 0) {
      startExpiryClock(localId, message.expiresIn)
    }

    val replyTo = message.outgoingQuote?.let { quote ->
      serverIdOf(app, threadId, quote.id, quote.author.toLong())
    }

    Trace.mark("text.send")

    val postStart = android.os.SystemClock.elapsedRealtime()
    sendingNow.add(localId)
    val sent = try {
      // main-thread-ok: the only caller is ConversationRepository.sendMessage, which submits it to SignalExecutors.BOUNDED_IO
      runBlocking {
        HttpWorkerApi.forApp(app).send(
          SendRequest(
            kind = MessageKind.TEXT,
            body = sealed,
            clientId = clientIdFor(localId),
            replyTo = replyTo
          )
        )
      }
    } catch (t: Throwable) {
      /* OURS: A CALL THAT NEVER LEFT THE PHONE IS NOT A REFUSAL. This marked the row failed for any
         throw, so a send that lost its signal became an error with a retry on it - his report, word
         for word ("unreachable"). The row is still in the outbox with its words; it stays there, the
         screen says there is no connection, and the flush sends it when there is one. Only a real
         answer from the worker is a failure he has to act on. */
      /* OURS: AND A WAIT THE WORKER ASKED FOR IS NOT A REFUSAL EITHER.
       *
       * A 503 or a 429 that carries `retry-after` is the worker saying "not now, in N". This used to
       * be classified as a refusal - it is not a socket exception and the phone was online - so the
       * row was marked failed and he was shown a message that did not go, for a message the worker
       * had already agreed to take. The number comes off the header ([SendFailure.waitSeconds] reads
       * it from the answer); nothing here invents one. The row is not marked anything: it stays in
       * the outbox, and the flush sends it once the wait has passed. */
      when (com.devicehealth.app.chat.SendFailure.classify(t, com.devicehealth.app.net.NetWatch.isOnline(app))) {
        com.devicehealth.app.chat.SendFailure.Outcome.Offline -> {
          Trace.mark("text.send.offline")
          Log.w(TAG, "No connection: the message stays in the outbox for the network to send")
          return "offline"
        }
        com.devicehealth.app.chat.SendFailure.Outcome.Waiting -> {
          val seconds = com.devicehealth.app.chat.SendFailure.waitSeconds(t) ?: 0L
          com.devicehealth.app.chat.SendWait.hold(seconds)
          Trace.mark("text.send.waiting " + seconds + "s")
          Log.w(TAG, "The worker asked for " + seconds + "s: the row stays in the outbox")
          return "waiting"
        }
        com.devicehealth.app.chat.SendFailure.Outcome.Refused -> Unit
      }
      Trace.mark("text.send.failed")
      Log.w(TAG, "The worker did not take the message", t)
      SignalDatabase.messages.markAsSentFailed(localId)
      /* OURS: a send that fails may be a send with no link behind it. Ask the route once, here on the
         failure path and never on a timer: a link revoked while he is typing turned into one failed
         row after another, each saying "the message did not go", and nothing ever said the link was
         gone - the closed chat with "Link it again" only appeared the next time the screen was read.
         One call, and only when a send has already failed. */
      try {
        if (org.thoughtcrime.securesms.bridge.ChatEntry.route(app) is org.thoughtcrime.securesms.bridge.Route.Revoked) {
          Trace.mark("text.send.link-revoked")
          app.startActivity(
            com.devicehealth.app.ConversationHostActivity.noticeIntent(app, com.devicehealth.app.ConversationHostActivity.NOTICE_LINK_REVOKED)
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          )
        }
      } catch (t2: Throwable) {
        Log.w(TAG, "the link could not be re-read after a failed send", t2)
      }
      return "refused"
    } finally {
      sendingNow.remove(localId)
    }

    val postMs = android.os.SystemClock.elapsedRealtime() - postStart
    com.devicehealth.app.Perf.note("send.post", postMs, true)
    /* OURS: THE SENDER'S HALF OF THE DELAY, IN THE TABLE THE WORKER KEEPS.
     *
     * "It takes eight seconds" could be the key publish, the seal, the POST or the pass that carries
     * the reply, and the diag table had no text-send row at all - the Perf ring is on the phone and
     * nobody can read it from outside. This row carries the one number the sender owns: how long the
     * worker took to accept the message. Paired with the receiver's sync row below, the two halves of
     * the delay are both in the table. */
    com.devicehealth.app.attach.MediaDiag.step("send", "ok", "post=" + postMs + "ms",
      sealed.length.toLong(), "", localId)
    markSent(localId, sent.message.id)
    /* a send in this thread is an acceptance of it: the bar must not come back on the next open */
    AcceptedThreads.mark(app, threadId)
    Trace.mark("text.send.ok")
    return null
  }

  /**
   * The retry on a failed message this app wrote.
   *
   * Their resend (`sms/MessageSender.resend`) re-reads the row and queues a job for Signal's servers,
   * and there is no transport behind it here: a failed message stayed failed however many times the
   * retry was pressed. This is the same send the first attempt made - the stored words, sealed on
   * this phone, the same client id - so a row the Worker did in fact take comes back as a duplicate
   * instead of arriving twice on the other phone.
   *
   * Null when it went; otherwise the few words a screen can say, as [send] answers.
   */
  fun resend(context: Context, localId: Long): String? {
    val app = context.applicationContext

    /* A row this process is posting right now is not posted a second time: the composer's own send
       owns it until it answers (see [sendingNow]). */
    if (isSending(localId)) {
      Trace.mark("text.resend.in-flight")
      return "in-flight"
    }

    /* OURS: DO NOT KNOCK WHILE THE WORKER HAS SAID "IN N".
       The hold is the worker's own retry-after, set when a send was answered with one. It is checked
       here rather than on a timer of ours, and the row is left alone: it is still an outbox row, and
       the flush that runs after the window is the one that sends it. Returning "waiting" is not a
       failure - [SendRetry] keeps a row that is not "empty" and tries again on the next pass. */
    if (com.devicehealth.app.chat.SendWait.held()) {
      Trace.mark("text.resend.waiting " + com.devicehealth.app.chat.SendWait.msLeft() + "ms")
      return "waiting"
    }

    /* OURS: ONLY THE WORDS. This used to send whatever row it was handed, and a row is not
       necessarily a typed message: a poll's body is the question, a location's body is the raw
       `{lat,lng,acc}` payload, and a picture's body is its caption. The `message` table records no
       kind for any of them - every outbox row is `BASE_SENDING_TYPE` with the same secure and push
       bits (`MessageTable.insertMessageOutbox`) - so the content rows are what tells them apart:
       an attachment row, a shared-contact card on the row, or a poll. Posting one of those as
       `kind=TEXT` would put the question, the JSON or the caption on the other phone as a message,
       mark the row sent, and spend its `row:<id>` client id - and `markAsSent` only rewrites the
       base-type bits, so the bubble would stay a poll while the worker held text and the echo would
       be dropped as a duplicate: a disagreement that never heals. So a row that is not the words is
       refused here, with a reason, and left to the path that knows how to send it. */
    val other = otherKind(localId)
    if (other != null) {
      Trace.mark("text.resend.not-text " + other)
      return "not-text"
    }

    val body = storedBody(localId)
    if (body.isNullOrBlank()) {
      Trace.mark("text.resend.empty")
      return "empty"
    }

    val sealed = when (val answer = BodySeal.sealChecked(app, body, clientIdFor(localId))) {
      is BodySeal.Sealed.Ok -> answer.body
      BodySeal.Sealed.KeyChanged -> {
        /* left in the outbox on purpose: it goes the moment the key is accepted */
        Trace.mark("text.resend.key-changed")
        return "key-changed"
      }
      BodySeal.Sealed.NoKey -> null
    }
    if (sealed == null) {
      Trace.mark("text.resend.no-key")
      return "no-key"
    }

    Trace.mark("text.resend")

    sendingNow.add(localId)
    val sent = try {
      // main-thread-ok: the only caller is the send-failed dialog, which submits it to SignalExecutors.BOUNDED
      runBlocking {
        HttpWorkerApi.forApp(app).send(
          SendRequest(kind = MessageKind.TEXT, body = sealed, clientId = clientIdFor(localId))
        )
      }
    } catch (t: Throwable) {
      Trace.mark("text.resend.failed")
      Log.w(TAG, "The worker did not take the resent message", t)
      SignalDatabase.messages.markAsSentFailed(localId)
      return "refused"
    } finally {
      sendingNow.remove(localId)
    }

    markSent(localId, sent.message.id)
    Trace.mark("text.resend.ok")
    return null
  }

  /**
   * The non-text content [localId] carries, or null when the row is the words only.
   *
   * Three of the four things the composer writes without a typed message are on the row's own
   * content rows: a picture, a clip, a voice note or a file has an attachment row ("media"); a
   * shared contact card is the row's `shared_contacts` column with the body emptied ("contact"); a
   * poll has its `poll` row against the message ("poll"). The fourth, a location, has nothing on
   * the row at all - `ComposerSend.sendLocation` writes a plain row whose body is the JSON payload -
   * so it cannot be told from a typed message here. That gap is real and is written down rather than
   * papered over; the flush names it when it happens.
   */
  private fun otherKind(localId: Long): String? {
    return try {
      val db = SignalDatabase.readableDatabase
      val hasAttachment = db.rawQuery(
        "SELECT 1 FROM ${AttachmentTable.TABLE_NAME} WHERE ${AttachmentTable.MESSAGE_ID} = ? LIMIT 1",
        arrayOf(localId.toString())
      ).use { it.moveToFirst() }
      if (hasAttachment) return "media"

      val card = db.rawQuery(
        "SELECT ${MessageTable.SHARED_CONTACTS} FROM ${MessageTable.TABLE_NAME} WHERE ${MessageTable.ID} = ? LIMIT 1",
        arrayOf(localId.toString())
      ).use { c -> c.moveToFirst() && !c.isNull(0) && !c.getString(0).isNullOrEmpty() }
      if (card) return "contact"

      val pollId = try {
        SignalDatabase.polls.getPollId(localId)
      } catch (t: Throwable) {
        null
      }
      if (pollId != null) return "poll"
      null
    } catch (t: Throwable) {
      /* a store that cannot answer leaves the row to whoever asked: the caller's own rules apply */
      null
    }
  }

  /** The words this phone stored for a row: what the thread shows, and what goes back out. */
  private fun storedBody(localId: Long): String? {
    return try {
      SignalDatabase.readableDatabase.rawQuery(
        "SELECT ${MessageTable.BODY} FROM ${MessageTable.TABLE_NAME} WHERE ${MessageTable.ID} = ? LIMIT 1",
        arrayOf(localId.toString())
      ).use { cursor ->
        if (!cursor.moveToFirst() || cursor.isNull(0)) null else cursor.getString(0)
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the body of row $localId", t)
      null
    }
  }

  /**
   * The worker id of the message [quote] points at, for a caller that is not a typed message (the
   * media path builds its own request). Null when there is no quote, or when the quoted row is not
   * one of ours yet - a reply to a message still on its way is sent without a quote rather than
   * pointing at something the other phone cannot resolve.
   */
  fun replyIdFor(context: Context, threadId: Long, quote: org.thoughtcrime.securesms.mms.QuoteModel?): Long? =
    quote?.let { serverIdOf(context.applicationContext, threadId, it.id, it.author.toLong()) }

  /**
   * The worker id of the message a reply quotes.
   *
   * Signal's quote carries the quoted row's `date_sent`, not its id (`MessageTable.QUOTE_ID` is
   * written from `sentAt`, and `getQuotedMessagePosition` matches on `date_sent`). The row holds the
   * worker id in `server_guid` as `ph:<id>`, which is what the worker wants back as `replyTo`.
   *
   * Null when the quoted row is not one of ours (a message still on its way) - the reply is then
   * sent without a quote rather than pointing at a message the other phone cannot resolve.
   */
  private fun serverIdOf(context: Context, threadId: Long, sentAt: Long, authorRowId: Long): Long? {
    val sql = "SELECT ${MessageTable.SERVER_GUID} FROM ${MessageTable.TABLE_NAME} " +
      "WHERE ${MessageTable.DATE_SENT} = ? AND ${MessageTable.FROM_RECIPIENT_ID} = ? " +
      "AND ${MessageTable.THREAD_ID} = ? AND ${MessageTable.SERVER_GUID} LIKE ? LIMIT 1"
    return try {
      SignalDatabase.readableDatabase.rawQuery(
        sql,
        arrayOf(sentAt.toString(), authorRowId.toString(), threadId.toString(), "$GUID_PREFIX%")
      ).use { cursor ->
        if (!cursor.moveToFirst()) return null
        val guid = cursor.getString(0) ?: return null
        guid.removePrefix(GUID_PREFIX).toLongOrNull()
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not resolve the quoted message's worker id", t)
      null
    }
  }

  /**
   * Starts the disappearing-messages clock on a row this phone wrote, and asks the manager to delete
   * it when it runs out. Both halves matter: the column is what survives a restart (the manager reads
   * `expire_started` back), and the manager is what deletes it while the app is open.
   */
  private fun startExpiryClock(rowId: Long, expiresInMillis: Long) {
    try {
      val now = System.currentTimeMillis()
      SignalDatabase.messages.markExpireStarted(rowId, now)
      AppDependencies.expiringMessageManager.scheduleDeletion(rowId, false, now, expiresInMillis)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not start the disappearing-messages clock for row $rowId", t)
    }
  }

  /**
   * The idempotency key for a row: the row's own id, not a fresh random one.
   *
   * A send that failed leaves its row in the thread with the retry button on it, and the retry goes
   * back over the same row. With a new UUID per attempt the worker could not tell the retry from a
   * second message, so a message that had in fact landed but whose answer was lost came back twice on
   * the other phone. Keyed on the row, a repeat of the same row is the same message to the worker
   * (`duplicate: true`), which is what the endpoint was built for.
   */
  private fun clientIdFor(localId: Long): String = "row:$localId"

  /** The row is on the worker: give it the guid the sync dedupes on, and the sent state. */
  private fun markSent(localId: Long, workerId: Long) {
    try {
      val values = ContentValues().apply { put(MessageTable.SERVER_GUID, GUID_PREFIX + workerId) }
      SignalDatabase.writableDatabase.update(
        MessageTable.TABLE_NAME,
        values,
        "${MessageTable.ID} = ?",
        arrayOf(localId.toString())
      )
      SignalDatabase.messages.markAsSent(localId)
    } catch (t: Throwable) {
      Log.w(TAG, "The row was sent but could not be marked", t)
    }
  }

  /** The base type a row actually carries, read back after the insert. -1 when it is not there. */
  private fun typeOf(context: android.content.Context, rowId: Long): Long {
    return try {
      org.thoughtcrime.securesms.database.SignalDatabase.readableDatabase.rawQuery(
        "SELECT type FROM message WHERE _id = ? LIMIT 1", arrayOf(rowId.toString())
      ).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
    } catch (t: Throwable) {
      -2L
    }
  }
}
