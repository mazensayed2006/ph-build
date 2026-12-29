package com.devicehealth.app.chat

import android.content.Context
import android.content.ContentValues
import com.devicehealth.app.Trace
import com.devicehealth.app.net.PollBody
import com.devicehealth.app.net.WorkerMessage as NetMessage
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.bridge.chatstore.MessageContent
import org.thoughtcrime.securesms.bridge.chatstore.WorkerMessage
import org.thoughtcrime.securesms.contactshare.Contact
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.recipients.Recipient

/*
 * OURS. What the other phone's poll and contact card need beyond the message row.
 *
 * The store writes the row; this writes the rows their own renderer reads (see `MessageContent`).
 * Two things are worth saying about the order:
 *
 * - the poll is created against the row id first, and only then are the votes applied: a vote needs
 *   the option ids, and those exist only once the poll is there;
 * - the body of a poll is replaced with its question, and the body of a contact with nothing at all.
 *   The JSON the Worker carries is a transport, not a message: the bubble draws the poll and the
 *   card, and what is left in the body is what the thread list, the notification and a reply quote
 *   read.
 *
 * A message whose body will not parse is left exactly as it arrived. It is not deleted and not
 * hidden: a row that says something odd is better than a message that disappears because this file
 * did not understand it.
 */
class WorkerContent(private val context: Context) : MessageContent {

  private val TAG = Log.tag(WorkerContent::class.java)

  override fun write(threadId: Long, rowId: Long, message: WorkerMessage) {
    val wrote = when (message.kind) {
      NetMessage.KIND_POLL -> writePoll(threadId, rowId, message)
      NetMessage.KIND_CONTACT -> writeContact(rowId, message)
      else -> false
    }

    /* the store told the conversation about the row *before* these rows existed, so a bubble that
       was drawn in between would show the JSON. One more word after the content is written is what
       makes an arriving poll appear as a poll. */
    if (wrote) {
      try {
        AppDependencies.databaseObserver.notifyMessageUpdateObservers(MessageId(rowId))
        AppDependencies.databaseObserver.notifyConversationListeners(threadId)
      } catch (t: Throwable) {
        Log.w(TAG, "Could not tell the conversation that row $rowId has its content", t)
      }
    }
  }

  private fun writePoll(threadId: Long, rowId: Long, message: WorkerMessage): Boolean {
    val body = PollBody.parse(opened(message.body, message.clientId)) ?: run {
      Trace.mark("content.poll.unparsed")
      return false
    }

    val self = Recipient.self().id.toLong()
    val peer = peerId(threadId)
    val author = if (message.mine) self else peer

    val pollId = ContentRows.writePoll(rowId, body.question, body.multi, body.options, author)
    if (pollId == null) {
      /* the poll rows would not take it. The bubble draws the body when there is no poll behind it,
         and the body is still the JSON the Worker carried - so the question goes in its place: a
         person reading the question is better than a person reading braces. */
      Trace.mark("content.poll.refused")
      setBody(rowId, body.question)
      return false
    }

    setBody(rowId, body.question)

    val tally = message.poll
    if (tally != null) {
      ContentRows.applyTally(rowId, tally, peer)
    }
    return true
  }

  private fun writeContact(rowId: Long, message: WorkerMessage): Boolean {
    /* every card in the body: a share can carry several (`{c: [...]}`), and the single `{n, p}` a
       build before this one wrote still reads as one card. */
    val cards = ContactBody.parseAll(opened(message.body, message.clientId))
    if (cards.isEmpty()) {
      Trace.mark("content.contact.unparsed")
      return false
    }

    val contacts = cards.map { body ->
      Contact(
        Contact.Name(body.name.takeIf { it.isNotBlank() }, null, null, null, null, null),
        null,
        if (body.phone.isBlank()) emptyList() else listOf(Contact.Phone(body.phone, Contact.Phone.Type.MOBILE, null)),
        emptyList(),
        emptyList(),
        null
      )
    }

    val written = ContentRows.writeContacts(rowId, contacts)
    if (!written) {
      /* no card on the row means the bubble draws the body, which is still the JSON: the names and
         numbers go there instead, so the message reads as a card rather than as braces. */
      Trace.mark("content.contact.row.failed.body")
      setBody(rowId, cards.joinToString(", ") { it.name.ifBlank { it.phone } })
    }
    return written
  }

  /**
   * The payload behind a sealed body.
   *
   * A poll's question and options, a contact's name and number, and the caption that came with a
   * file travel as the same envelope a typed message does (`BodySeal`, `E4:`): the worker never
   * reads them, so this is the one place that opens them on the way in. A body that will not open is left alone - the message is still
   * stored, and the bubble shows the envelope as the unopenable message it is.
   */
  private fun opened(body: String?, clientId: String?): String? {
    if (!BodySeal.isOurs(body)) return body
    val plain = BodySeal.open(context, body, clientId)
    if (plain == null) Trace.mark("content.unopened")
    return plain
  }

  /** The question, so the thread list and the notification say something a person can read. */
  private fun setBody(rowId: Long, body: String) {
    try {
      val values = ContentValues().apply { put(MessageTable.BODY, body) }
      SignalDatabase.writableDatabase.update(
        MessageTable.TABLE_NAME,
        values,
        "${MessageTable.ID} = ?",
        arrayOf(rowId.toString())
      )
    } catch (t: Throwable) {
      Log.w(TAG, "Could not set the question on row $rowId", t)
    }
  }

  /** The other phone's recipient row: with one peer, it is whoever this message is not from. */
  private fun peerId(threadId: Long): Long {
    return try {
      SignalDatabase.threads.getRecipientForThreadId(threadId)?.id?.toLong() ?: Recipient.self().id.toLong()
    } catch (t: Throwable) {
      Recipient.self().id.toLong()
    }
  }
}
