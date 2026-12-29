package com.devicehealth.app.chat

import android.content.ContentValues
import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.attach.AttachmentKind
import com.devicehealth.app.attach.MediaPipeline
import com.devicehealth.app.attach.MediaSendBridge
import com.devicehealth.app.attach.OutgoingAttachment
import com.devicehealth.app.attach.UploadState
import com.devicehealth.app.net.HttpWorkerApi
import com.devicehealth.app.net.MessageKind
import com.devicehealth.app.net.SendRequest
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.contactshare.ContactUtil
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.mms.OutgoingMessage
import org.thoughtcrime.securesms.recipients.Recipient

/*
 * OURS. Where the composer's other buttons land, instead of Signal's job queue.
 *
 * `TextSendBridge` takes the words and `MediaSendBridge` takes the picked pictures, clips and voice
 * notes. Three things still built a Signal `OutgoingMessage` and handed it to `MessageSender`, which
 * writes a job for a server this app does not have: a shared contact, a poll, and a file picked
 * through the document picker. Each one appeared in the thread and then sat there, and the other
 * phone never heard about any of them.
 *
 * The order is the same one the words take, because it is the same Worker call:
 *
 * 1. the row goes into the outbox first, so the bubble is there before the network is;
 * 2. the content row the bubble reads is written against that row ([ContentRows]): the contact card
 *    in `shared_contacts`, the poll in `poll` / `poll_option`;
 * 3. `POST /api/send` with the Worker's own kind (`contact`, `poll`, `file`) and one client id;
 * 4. on the answer the row gets `ph:<id>` and is marked sent, which is what keeps the sync's echo of
 *    this same message from arriving as a second, incoming row.
 *
 * The body on the wire for a contact, a poll and a location is sealed exactly like the words of a
 * message: the Worker stores the envelope and cannot read the question, the options, the name, the
 * number or the coordinates (`src/api.js`, `/api/send`, the `poll`, `contact` and `location`
 * branches). A poll's tally is a map keyed by option index built from the picks table, so the Worker
 * never needs to know how many options the box holds. An envelope over the cap is refused rather
 * than cut: half a box is a message nobody can ever open.
 */
object ComposerSend {

  private val TAG = Log.tag(ComposerSend::class.java)

  /** The guid the store reads back as a worker id; `TextSendBridge` writes the same one. */
  private const val GUID_PREFIX = "ph:"

  /** `/api/send` refuses a body past this rather than slicing it (a sliced envelope cannot open). */
  private const val MAX_BODY = 4000

  /**
   * True when this message is one of ours to send: a contact card, or something the composer is
   * carrying as an attachment (a document). Words alone stay with [TextSendBridge], and the picked
   * media never reaches here at all ([MediaSendBridge] takes it before the send path runs).
   */
  fun handles(message: OutgoingMessage): Boolean =
    message.sharedContacts.isNotEmpty() || message.attachments.isNotEmpty()

  /**
   * Sends [message]. Null when it went; otherwise the few words a screen can say out loud.
   *
   * Blocking on purpose, like the other two bridges: the caller runs it on the IO scheduler.
   */
  fun send(context: Context, threadId: Long, message: OutgoingMessage): String? {
    val app = context.applicationContext
    if (message.sharedContacts.isNotEmpty()) return sendContacts(app, threadId, message)
    if (message.attachments.isNotEmpty()) return sendFiles(app, threadId, message)
    return null
  }

  /**
   * A poll the composer built ([org.thoughtcrime.securesms.polls.Poll]).
   *
   * The question is the row's body as well as the poll's, which is what their own send does and what
   * the notification and the thread list read.
   */
  fun sendPoll(context: Context, threadId: Long, message: OutgoingMessage): String? {
    val app = context.applicationContext
    val poll = message.poll ?: return "empty"
    if (poll.question.isBlank() || poll.pollOptions.size < 2) return "empty"

    val localId = insertOutbox(app, threadId, message) ?: return "insert-failed"

    /* the poll rows are the message: a bubble with the question and no options is a poll nobody can
       tap, and it would look as if the poll had been created. So a row that will not take them ends
       the send here, with a reason the screen can say. */
    val pollId = ContentRows.writePoll(
      localId,
      poll.question,
      poll.allowMultipleVotes,
      poll.pollOptions,
      Recipient.self().id.toLong()
    )
    if (pollId == null) {
      Trace.mark("composer.poll-rows")
      SignalDatabase.messages.markAsSentFailed(localId)
      return "poll-rows"
    }
    /* the row was announced before its poll rows existed, so a bubble drawn in between would show
       the question as plain text. One more word once the poll is there. */
    announce(threadId, localId)

    val payload = JSONObject().apply {
      put("q", poll.question)
      put("o", JSONArray(poll.pollOptions))
      put("multi", poll.allowMultipleVotes)
    }

    return deliver(app, localId, threadId, message, MessageKind.POLL, payload.toString())
  }

  /**
   * A place, from the location sheet: `{lat, lng, acc, a}` where `a` is the address as the phone
   * read it, sealed like a poll or a contact - where somebody is, and the name of the street they
   * are on, is not the worker's business. The address is carried so the other phone does not have to
   * geocode to say where it is.
   */
  fun sendLocation(
    context: Context,
    threadId: Long,
    recipient: Recipient,
    latitude: Double,
    longitude: Double,
    accuracy: Float,
    address: String?,
    replyTo: Long? = null
  ): String? {
    val app = context.applicationContext

    val payload = JSONObject().apply {
      put("lat", latitude)
      put("lng", longitude)
      put("acc", accuracy.toDouble())
      if (!address.isNullOrBlank()) put("a", address)
    }

    /* sealed before it leaves the phone, so the row says so: see MediaOutbox for why this bit is
       set rather than left at the port's default of false */
    val message = OutgoingMessage(
      threadRecipient = recipient,
      sentTimeMillis = System.currentTimeMillis(),
      body = payload.toString(),
      isSecure = true
    )

    val localId = insertOutbox(app, threadId, message) ?: return "insert-failed"
    return deliver(app, localId, threadId, message, MessageKind.LOCATION, payload.toString(), replyTo)
  }

  /**
   * The retry on a failed bubble.
   *
   * Their resend path (`MessageSender.resend`) re-reads the row and queues a Signal job, which for a
   * poll or a contact is a retry that can never land: the row is here, the payload is here, and the
   * only thing missing is a caller that posts it. So a row of ours is rebuilt from its own rows -
   * the poll's question and options from `poll`/`poll_option`, the card from `shared_contacts` - and
   * posted again with the same client id, which the worker treats as the same message.
   *
   * @return true when this was one of ours and was sent; false to let their path run.
   */
  fun resend(context: Context, record: org.thoughtcrime.securesms.database.model.MessageRecord): Boolean {
    val app = context.applicationContext
    val localId = record.id
    val threadId = record.threadId

    val poll = try {
      SignalDatabase.polls.getPoll(localId)
    } catch (t: Throwable) {
      null
    }

    if (poll != null) {
      val payload = JSONObject().apply {
        put("q", poll.question)
        put("o", JSONArray(poll.pollOptions.map { it.text }))
        put("multi", poll.allowMultipleVotes)
      }
      Trace.mark("composer.resend.poll")
      return deliverRow(app, localId, MessageKind.POLL, payload.toString(), null) == null
    }

    val contacts = (record as? org.thoughtcrime.securesms.database.model.MmsMessageRecord)?.sharedContacts
    val cards = cardsOf(contacts.orEmpty())
    if (cards.isNotEmpty()) {
      Trace.mark("composer.resend.contact")
      return deliverRow(app, localId, MessageKind.CONTACT, ContactBody.wire(cards), null) == null
    }

    return false
  }

  /** The Worker call for a row that already exists: no insert, just the seal, the post and the mark. */
  private fun deliverRow(
    app: Context,
    localId: Long,
    kind: MessageKind,
    body: String,
    replyTo: Long?
  ): String? {
    try {
      com.devicehealth.app.chat.KeyPublish.ensure(app)
    } catch (t: Throwable) {
      Trace.mark("composer.publish-failed")
    }
    val answer = BodySeal.sealChecked(app, body, clientIdFor(localId))
    if (answer is BodySeal.Sealed.KeyChanged) {
      /* the pin refused (see TextSendBridge): the row stays, marked failed, and says why */
      Trace.mark("composer.resend.key-changed")
      SignalDatabase.messages.markAsSentFailed(localId)
      com.devicehealth.app.chat.KeyCarrier.noteBlockedRow(app, localId)
      return "key-changed"
    }
    val sealed = (answer as? BodySeal.Sealed.Ok)?.body
    if (sealed == null || sealed.length > MAX_BODY) {
      SignalDatabase.messages.markAsSentFailed(localId)
      return "no-key"
    }

    val sent = try {
      // main-thread-ok: ResendClickListener runs this inside SignalExecutors.BOUNDED
      runBlocking {
        HttpWorkerApi.forApp(app).send(
          SendRequest(kind = kind, body = sealed, clientId = clientIdFor(localId), replyTo = replyTo)
        )
      }
    } catch (t: Throwable) {
      Trace.mark("composer.resend.failed")
      Log.w(TAG, "The worker did not take the resent " + kind.wire, t)
      SignalDatabase.messages.markAsSentFailed(localId)
      return "refused"
    }

    markSent(localId, sent.message.id)
    Trace.mark("composer.resend.ok")
    return null
  }

  private fun sendContacts(app: Context, threadId: Long, message: OutgoingMessage): String? {
    /* every card he picked, not the first one: a share of two contacts used to arrive as one, which
       reads on the other phone as a card having been lost. The row here already keeps all of them,
       so the wire carries all of them too - `ContactBody.wire` keeps `{n, p}` for a single card. */
    val cards = cardsOf(message.sharedContacts)
    if (cards.isEmpty()) return "empty"

    val localId = insertOutbox(app, threadId, message) ?: return "insert-failed"

    /* the card is what the bubble draws, so it goes on the row before anything leaves the phone */
    ContentRows.writeContacts(localId, message.sharedContacts)
    announce(threadId, localId)

    return deliver(app, localId, threadId, message, MessageKind.CONTACT, ContactBody.wire(cards))
  }

  /** The cards of a share, in the shape the wire takes, with the empty ones dropped. */
  private fun cardsOf(contacts: List<org.thoughtcrime.securesms.contactshare.Contact>): List<ContactBody> {
    return contacts.map {
      ContactBody(
        name = ContactUtil.getDisplayName(it),
        phone = it.phoneNumbers.firstOrNull()?.number ?: ""
      )
    }.filter { !it.empty }
  }

  /**
   * A document picked through the composer's file button.
   *
   * Nothing is inserted here: the attachments package owns the order a file needs (the row first
   * with no key, the sealed bytes up, then `/api/attach`), and it already knows how to read a
   * `content://` or a `file://` uri. This only turns the composer's attachments into the files that
   * package takes, with the caption the person typed and the quote they answered.
   */
  private fun sendFiles(app: Context, threadId: Long, message: OutgoingMessage): String? {
    val replyTo = TextSendBridge.replyIdFor(app, threadId, message.outgoingQuote)
    val uploader = MediaPipeline.outgoing(app)
    var taken = 0

    for (attachment in message.attachments) {
      val uri = attachment.uri ?: continue
      val mime = attachment.contentType
      val name = attachment.fileName ?: "file"
      val kind = AttachmentKind.of(mime, name)

      /* OURS: the caption goes sealed, exactly as a typed body does - a document picked here used
         to carry the words he typed next to it into the worker's database in the clear. Only the
         first file carries it, as before, and a phone that cannot seal refuses the send the way
         `deliver` does rather than dropping his words or leaving them readable. */
      val caption = when (val answer = CaptionSeal.of(app, message.body.takeIf { taken == 0 })) {
        is CaptionSeal.Answer.Both -> answer
        CaptionSeal.Answer.Unsealable -> {
          Trace.mark("composer.caption.no-key")
          return "no-key"
        }
        CaptionSeal.Answer.None -> null
      }

      val item = OutgoingAttachment(
        kind = kind,
        mime = mime ?: mimeOf(kind),
        name = name,
        size = attachment.size,
        replyTo = replyTo,
        body = caption?.wire,
        read = { readAll(app, uri) }
      )

      uploader.send(item) { state ->
        if (state.state == UploadState.State.FAILED) {
          MediaSendBridge.fail(app, state.reason)
        }
      }
      taken++
    }

    if (taken == 0) return "empty"
    Trace.mark("composer.file")
    return null
  }

  /**
   * The sentence a composer send that did not go gets, in the phone's language.
   *
   * The reasons this file returns are the ones a screen can act on: "no-key" means the other phone
   * has published nothing yet, and the rest are one sentence. Without this the screens said the
   * ported "error sending media" for a contact card, the location sheet said the file sentence, and
   * the poll said nothing at all.
   */
  fun reasonText(context: Context, reason: String?): String {
    val arabic = java.util.Locale.getDefault().language.startsWith("ar")
    return when (reason) {
      "no-key" -> com.devicehealth.app.attach.MediaSendBridge.reasonText(
        context, com.devicehealth.app.attach.AttachmentException.Reason.NO_KEY
      )
      "too-long" -> if (arabic) "أطول من المسموح" else "This is too long to send"
      "empty" -> if (arabic) "مفيش حاجة تتبعت" else "There is nothing to send"
      else -> if (arabic) "ما اتبعتش، جرّب تاني" else "It was not sent, try again"
    }
  }

  /** The row first, so the bubble exists before the network does. Null when the store refused it. */
  private fun insertOutbox(app: Context, threadId: Long, message: OutgoingMessage): Long? {
    return try {
      SignalDatabase.messages.insertMessageOutbox(message, threadId).messageId
    } catch (t: Throwable) {
      Trace.mark("composer.insert-failed")
      Log.w(TAG, "The outbox refused the row", t)
      null
    }
  }

  /** One Worker call, then the row's guid and state. The reason is what a screen can say. */
  private fun deliver(
    app: Context,
    localId: Long,
    threadId: Long,
    message: OutgoingMessage,
    kind: MessageKind,
    body: String,
    replyTo: Long? = null
  ): String? {
    val quote = replyTo ?: TextSendBridge.replyIdFor(app, threadId, message.outgoingQuote)

    /* OURS: the payload is sealed before it leaves the phone, the same envelope a typed message
       uses. A poll's question and options, and a contact's name and number, are nobody's business
       but the two phones': the worker stores the envelope and hands it back, and cannot read it.
       A phone that cannot seal does not send, exactly as `TextSendBridge` refuses - the alternative
       is the words in the worker's database in the clear. */
    /* this phone's own key goes up with the first thing it sends (see TextSendBridge) */
    try {
      com.devicehealth.app.chat.KeyPublish.ensure(app)
    } catch (t: Throwable) {
      Trace.mark("composer.publish-failed")
    }
    val sealed = when (val answer = BodySeal.sealChecked(app, body, clientIdFor(localId))) {
      is BodySeal.Sealed.Ok -> answer.body
      BodySeal.Sealed.KeyChanged -> {
        /* the pin refused: the row is kept and says it did not go (see TextSendBridge) */
        Trace.mark("composer.key-changed")
        SignalDatabase.messages.markAsSentFailed(localId)
        com.devicehealth.app.chat.KeyCarrier.noteBlockedRow(app, localId)
        return "key-changed"
      }
      BodySeal.Sealed.NoKey -> null
    }
    if (sealed != null && sealed.length > MAX_BODY) {
      /* the worker refuses an over-cap body rather than slicing it, on purpose: half an envelope is
         a message nobody can open. So the refusal is said here, where the row is. */
      Trace.mark("composer.too-long")
      SignalDatabase.messages.markAsSentFailed(localId)
      return "too-long"
    }
    if (sealed == null) {
      Trace.mark("composer.no-key")
      Log.w(TAG, "No conversation key: the " + kind.wire + " was not sent")
      SignalDatabase.messages.markAsSentFailed(localId)
      return "no-key"
    }

    /* NO NETWORK IS NOT A REFUSAL. A send that fails because the phone is on a plane used to be
       marked failed: the bubble turned into an error with a retry button, and the person had to
       press it after landing. Now the row stays where it is - in the outbox, waiting - the screen
       says there is no connection, and NetWatch's callback sends it the moment there is one. The
       row is the queue; nothing is thrown away. */
    if (!com.devicehealth.app.net.NetWatch.isOnline(app)) {
      Trace.mark("composer.send.offline " + kind.wire)
      return "offline"
    }

    Trace.mark("composer.send." + kind.wire)

    val sent = try {
      // main-thread-ok: the caller (ConversationRepository.sendMessage / sendPoll) submits this to SignalExecutors.BOUNDED_IO
      runBlocking {
        HttpWorkerApi.forApp(app).send(
          SendRequest(
            kind = kind,
            body = sealed,
            clientId = clientIdFor(localId),
            replyTo = quote
          )
        )
      }
    } catch (t: Throwable) {
      /* A CALL THAT NEVER LEFT THE PHONE IS THE SAME CASE AS NO NETWORK. The worker throws a
         connection exception rather than answering, and marking the row failed there is what made
         a lost signal look like a refused message. Only a real answer from the worker - a status,
         a refusal - is a failure the person has to act on. */
      val offline = t is java.net.UnknownHostException ||
        t is java.net.ConnectException ||
        t is java.net.SocketTimeoutException ||
        t is java.net.NoRouteToHostException ||
        (t.cause is java.net.ConnectException) ||
        !com.devicehealth.app.net.NetWatch.isOnline(app)
      if (offline) {
        Trace.mark("composer.send.offline " + kind.wire)
        Log.w(TAG, "No connection: the " + kind.wire + " stays in the outbox for the network to send")
        return "offline"
      }
      Trace.mark("composer.send.failed")
      Log.w(TAG, "The worker did not take the " + kind.wire, t)
      SignalDatabase.messages.markAsSentFailed(localId)
      return "refused"
    }

    markSent(localId, sent.message.id)
    Trace.mark("composer.send.ok")
    return null
  }

  /** Tells the open conversation that a row it already drew has its content now. */
  private fun announce(threadId: Long, localId: Long) {
    try {
      org.thoughtcrime.securesms.dependencies.AppDependencies.databaseObserver
        .notifyMessageUpdateObservers(org.thoughtcrime.securesms.database.model.MessageId(localId))
      org.thoughtcrime.securesms.dependencies.AppDependencies.databaseObserver
        .notifyConversationListeners(threadId)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not tell the conversation that row $localId has its content", t)
    }
  }

  /** Keyed on the row, so a retry the Worker already saw comes back as the same message. */
  private fun clientIdFor(localId: Long): String = "row:$localId"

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

  private fun readAll(context: Context, uri: android.net.Uri): ByteArray {
    return if (uri.scheme == "file") {
      val path = uri.path ?: throw java.io.IOException("the picked file has no path")
      java.io.File(path).readBytes()
    } else {
      context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw java.io.IOException("the picked file could not be read")
    }
  }

  private fun mimeOf(kind: AttachmentKind): String = when (kind) {
    AttachmentKind.IMAGE -> "image/jpeg"
    AttachmentKind.VIDEO -> "video/mp4"
    AttachmentKind.VOICE -> "audio/aac"
    AttachmentKind.FILE -> "application/octet-stream"
  }
}
