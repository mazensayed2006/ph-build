/*
 * OURS, not theirs. The one binding from [ChatStore] to the ported store: their `message` table, their
 * `thread` table and their own entry points for keeping a thread's row current.
 *
 * The Worker is not Signal: it has no envelope, no ciphertext and no address book, so a message from
 * it is not an `IncomingMessage` and cannot go through `MessageTable.insertMessageInbox`. What it can
 * do is what that method ends up doing - one row in `message`, then the thread's snippet, date and
 * unread count - and that is all this class does. The table, its columns and its unique index are
 * theirs; the row is written with their constants, never with a name of our own.
 *
 * The dedupe is the Worker's message id, kept in `server_guid` as `ph:<id>`. That column is theirs and
 * unused by this build (there is no Signal server to give a guid), it survives a restart, and the
 * thread's own unique index on (date_sent, from_recipient_id, thread_id) backs it up: the same message
 * inserted twice fails the insert instead of appearing twice.
 */

package org.thoughtcrime.securesms.bridge.chatstore

import android.content.ContentValues
import android.content.Context
import org.signal.core.database.withinTransaction
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.AttachmentTable
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.dependencies.AppDependencies

import java.util.concurrent.TimeUnit

/**
 * @param selfRecipientId this account's own recipient row. It is the `from` of a message we wrote and
 *   the `to` of one the peer wrote; the bridge seeds it, so it is passed in rather than looked up
 *   through `Recipient.self()`, which needs the whole recipient graph.
 * @param history told about every row this store writes, so the recovery snapshot never lags the
 *   conversation. [RecoveryHistoryWiring] is the wired sink; [HistorySink.None] is a build with no
 *   recovery, and is the default so a caller that knows nothing about it still gets a working store.
 * @param media told about every row this store writes, so a message that carries a picture, a clip,
 *   a voice note or a file gets its attachment row. [MessageMedia.None] is a build with no media
 *   slice, and is the default for the same reason.
 * @param content told about every row this store writes, so a poll gets its poll rows and a contact
 *   card goes on the row. [MessageContent.None] is a build with neither, and is the default for the
 *   same reason again.
 */
class SignalStoreChatStore(
  private val selfRecipientId: RecipientId,
  private val history: HistorySink = HistorySink.None,
  private val media: MessageMedia = MessageMedia.None,
  private val content: MessageContent = MessageContent.None
) : ChatStore {

  private val TAG = Log.tag(SignalStoreChatStore::class)

  override fun messages(threadId: Long): List<LocalMessage> {
    /* the conversation's own load, with its number: the rows, then one open per row for a body that
       arrived sealed - the second half is the one that costs, and it happens on the caller's thread */
    val startedAt = android.os.SystemClock.elapsedRealtime()
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      """
      SELECT $ID, $BODY, $DATE_SENT, $DATE_RECEIVED, $TYPE, $READ, $SERVER_GUID
      FROM ${MessageTable.TABLE_NAME}
      WHERE $THREAD_ID = ? AND $STORY_TYPE = 0 AND $PARENT_STORY_ID <= 0 AND $SCHEDULED_DATE = -1 AND $LATEST_REVISION_ID IS NULL
      ORDER BY $DATE_RECEIVED ASC, $ID ASC
      """.trimIndent(),
      arrayOf(threadId.toString())
    )

    val rows = cursor.use {
      val out = ArrayList<LocalMessage>(it.count)
      while (it.moveToNext()) {
        val type = it.getLong(it.getColumnIndexOrThrow(TYPE))
        out += LocalMessage(
          rowId = it.getLong(it.getColumnIndexOrThrow(ID)),
          workerId = workerIdOf(it.getString(it.getColumnIndexOrThrow(SERVER_GUID))),
          body = if (it.isNull(it.getColumnIndexOrThrow(BODY))) null else it.getString(it.getColumnIndexOrThrow(BODY)),
          sentAt = it.getLong(it.getColumnIndexOrThrow(DATE_SENT)),
          receivedAt = it.getLong(it.getColumnIndexOrThrow(DATE_RECEIVED)),
          mine = MessageTypes.isOutgoingMessageType(type),
          read = it.getInt(it.getColumnIndexOrThrow(READ)) != 0,
          type = type
        )
      }
      out
    }

    /* OURS: a body that is still waiting for its key is tried again on every read.

       The cursor above is closed first: opening a body can write the words back into the row it came
       from, and a write under an open cursor is how a conversation ends up half drawn. A row that
       opens here is readable on the next draw even if nothing else ever calls the retry pass. */
    val opened = rows.map { resolve(it) }
    com.devicehealth.app.Perf.note("chat.messages+" + rows.size, android.os.SystemClock.elapsedRealtime() - startedAt, true)
    return opened
  }

  override fun write(threadId: Long, message: WorkerMessage): WriteResult {
    if (message.deletedAt != null) {
      return WriteResult.Skipped(message.id, "the Worker holds it deleted")
    }

    val guid = guidFor(message.id)
    if (rowFor(guid) != null) {
      /* The row is here, but the page may carry a mark it did not have when it was written: the
         worker writes the delivery mark *after* the page that first delivered the message, so the
         copy on this phone was stored without it and every later page skipped the row as a
         duplicate. A duplicate is still worth the status write - that is the second tick. */
      applyStatus(message.id, message.deliveredAt, message.readAt)

      /* OURS: and a duplicate is where a picture, a clip or a voice note finally gets its file.

         A picture and a clip are sent row-first: /api/send creates the row before the bytes exist,
         and /api/attach fills `media_key` in afterwards and bumps `upd_at` so a polling client reads
         the row again. That second read used to stop at this return, so `media.write` was never
         called for it: the row had no body and no attachment, and a row with neither is drawn as
         nothing at all. Every file this phone sent was written once without a key and never
         completed. The same line retries one whose file did not arrive, because the next pass asks
         again instead of leaving the row empty for good. */
      retryMedia(threadId, message, guid)
      /* OURS: and a duplicate is where a body this phone could not open gets its second chance.

         The page carries the same envelope it carried the first time. If the keys moved in between -
         a sign-in that installed the pair, the other phone publishing a new key - this is the moment
         the words become readable, and it costs one open on a body already in hand. */
      retryLocked(threadId, message)

      return WriteResult.Duplicate(message.id, guid)
    }

    val peer = recipientForThread(threadId)
      ?: return WriteResult.Skipped(message.id, "thread $threadId has no recipient row")

    /* OURS: the envelope is kept before the body is opened. Whatever the open answers, the bytes are
       on the phone and can be tried again; the sentence in their column is only what the conversation
       draws until they open. */
    val sealedBody = message.body?.takeIf { com.devicehealth.app.chat.BodySeal.isSealed(it) }
    val display = if (sealedBody == null) message.body else prepareBody(message, sealedBody)

    val values = ContentValues().apply {
      put(MessageTable.DATE_SENT, message.createdAt)
      put(MessageTable.DATE_RECEIVED, message.createdAt)
      put(MessageTable.DATE_SERVER, message.createdAt)
      put(MessageTable.THREAD_ID, threadId)
      put(MessageTable.FROM_RECIPIENT_ID, (if (message.mine) selfRecipientId else peer).toLong())
      put(MessageTable.TO_RECIPIENT_ID, (if (message.mine) peer else selfRecipientId).toLong())
      /* OURS. The secure and push bits are what makes a row a message of this app's transport
         rather than a bare database row. Without them `isSecure()` is false, and three things
         read that flag: the reaction menu (ConversationFragment.kt:4724 through
         isValidReactionTarget), the actions in MenuState that are gated on it, and the
         "insecure" warning the footer draws on every bubble. The backup importer sets exactly
         these two bits on the rows it writes (ChatItemArchiveImporter.kt:812). */
      put(MessageTable.TYPE,
        (if (message.mine) MessageTypes.BASE_SENT_TYPE else MessageTypes.BASE_INBOX_TYPE) or
          MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT)
      put(MessageTable.BODY, display)
      put(MessageTable.READ, if (message.mine || message.readAt != null) 1 else 0)
      put(MessageTable.HAS_DELIVERY_RECEIPT, if (message.deliveredAt != null) 1 else 0)
      put(MessageTable.HAS_READ_RECEIPT, if (message.readAt != null) 1 else 0)
      put(MessageTable.RECEIPT_TIMESTAMP, message.readAt ?: message.deliveredAt ?: -1L)
      put(MessageTable.SERVER_GUID, guid)

      /* OURS: the conversation's disappearing-messages timer, on the peer's messages too.

         Their rows take the timer from the envelope, which this Worker does not send: a message
         that arrived here carried 0, so setting a timer made the user's own words disappear and
         left the other side's in place - the setting looked like it only half worked. The timer
         the user picked lives on the recipient row, and it applies to both directions of one
         conversation, so it is stamped here and their own footer starts the clock on the first
         draw (presentTimer, for an incoming row). Zero stays zero: no timer, no stamp. */
      val expireSeconds = expireSecondsFor(peer)
      if (expireSeconds > 0) {
        put(MessageTable.EXPIRES_IN, TimeUnit.SECONDS.toMillis(expireSeconds))
      }
    }

    /* A reply is a quote in their schema: the quoted row's sent time is the id they render it by, so
       the row has to be here already. A reply to a message this phone does not hold (deleted, or
       older than the first page) is stored as a plain message rather than as a reply to nothing. */
    val quoted = message.replyTo?.let { rowFor(guidFor(it)) }
    if (quoted != null) {
      values.put(MessageTable.QUOTE_ID, quoted.sentAt)
      values.put(MessageTable.QUOTE_AUTHOR, quoted.fromRecipientId)
      values.put(MessageTable.QUOTE_BODY, quoted.body)
      values.put(MessageTable.QUOTE_TYPE, QUOTE_TYPE_NORMAL)
    }

    val rowId = try {
      SignalDatabase.writableDatabase.withinTransaction { db ->
        val id = db.insert(MessageTable.TABLE_NAME, null, values)

        if (id >= 0) {
          SignalDatabase.threads.markAsActiveEarly(threadId)
          SignalDatabase.threads.updateForMessageInsert(threadId, unarchive = true)
          if (!message.mine && message.readAt == null) {
            SignalDatabase.threads.incrementUnread(threadId, 1, 0)
          }
        }

        id
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not write Worker message ${message.id} into thread $threadId", t)
      return WriteResult.Failed(message.id, t)
    }

    if (rowId < 0) {
      /* their unique index on (date_sent, from_recipient_id, thread_id) refused it: the row is there
         under another guid, which is a duplicate by every measure that matters */
      Log.w(TAG, "The store refused Worker message ${message.id} as a duplicate of a row it already holds")
      return WriteResult.Duplicate(message.id, guid)
    }

    if (sealedBody != null) {
      /* the envelope was written before the row existed; now it knows which row it belongs to */
      try {
        com.devicehealth.app.chat.SealedBodyStore.of(AppDependencies.application).attachRow(message.id, rowId)
      } catch (t: Throwable) {
        Log.w(TAG, "Could not attach Worker message ${message.id} to its sealed body", t)
      }
    }

    /* THE ROW IS BUILT ONCE, AND IT IS BUILT COMPLETE.
       The notifications below reach the conversation before `media.write` has finished - that call
       downloads on its own thread - so the item was built from a record with no attachment, drawn as
       an empty text bubble, and nothing afterwards rebuilt it as a media bubble. So the attachment
       row goes in FIRST, as an undownloaded row carrying the size and type the Worker already
       knows; the media slice replaces that same row with the real one when the file arrives, and the
       update notification then rebinds a media bubble instead of a text one. */
    if (!message.mediaKey.isNullOrEmpty()) {
      try {
        val placeholder = org.thoughtcrime.securesms.attachments.UriAttachment(
          /* no file yet: the row carries no uri until the media slice writes the real one */
          dataUri = android.net.Uri.EMPTY,
          contentType = message.mediaType ?: "application/octet-stream",
          transferState = org.thoughtcrime.securesms.database.AttachmentTable.TRANSFER_PROGRESS_PENDING,
          size = message.mediaSize ?: -1L,
          width = 0,
          height = 0,
          fileName = null,
          fastPreflightId = null,
          voiceNote = false,
          borderless = false,
          videoGif = false,
          quote = false,
          quoteTargetContentType = null,
          /* THE CAPTION IS THE WORDS, NEVER THE ENVELOPE. A media message's body on the wire is the
             sealed caption (`E4:` + base64, ComposerSend.kt:286) and anything that draws an
             attachment caption would print that ciphertext as text. His phone showed exactly that
             (14:35): a picture caption rendered as a long base64 line. The placeholder has no words
             of its own; the real row is written with the caption opened. */
          caption = if (com.devicehealth.app.chat.BodySeal.isSealed(message.body)) null else message.body,
          stickerLocator = null,
          blurHash = null,
          audioHash = null,
          transformProperties = null
        )
        SignalDatabase.attachments.insertAttachmentsForMessage(rowId, listOf(placeholder), emptyList())
        com.devicehealth.app.Trace.mark("sync.media.placeholder")
      } catch (t: Throwable) {
        Log.w(TAG, "Could not write the placeholder attachment for Worker message ${message.id}", t)
      }
    }

    notifyChanged(threadId)

    /* OURS: and the row itself, by id.

       `notifyChanged` only says "thread $threadId changed", which invalidates the conversation's
       paging source; their own insert path also tells the screen that THIS row is new
       (`notifyMessageInsertObservers`), which is what makes the list insert the item instead of
       re-reading and diffing into the same list. Without it a message written here - a picture
       especially, because it also has an attachment row - could be on the phone, with its
       attachment, and never drawn (her device, message 877: `receive.row ok msg=10` and nothing on
       the screen). */
    try {
      AppDependencies.databaseObserver.notifyMessageInsertObservers(threadId, MessageId(rowId))
    } catch (t: Throwable) {
      Log.w(TAG, "Could not announce the new row $rowId in thread $threadId", t)
    }

    /* OURS: the notification, and this is the line that was missing.

       A row written here is a message that arrived, and until this call nothing told the notification
       layer that it existed: the store wrote the row, the conversation (if it was open) redrew, and
       the phone stayed silent. Every other arrival path in this tree ends with the same call - their
       `DataMessageProcessor` does it after `insertMessageInbox` - so this is the same hand-off, on the
       path this build actually uses. Only for a message from the other side: our own sends are drawn
       by the open screen and never notified. */
    if (!message.mine && message.readAt == null) {
      notifyArrived(threadId)
    }

    /* after the commit, not inside it: the snapshot seals each body, and holding the write transaction
       for that would keep the conversation's own writes waiting on a hash */
    com.devicehealth.app.Trace.mark("sync.write")

    history.record(threadId, rowId, message)

    /* the attachment row goes in after the message row it belongs to: their attachment table is keyed
       by that row id, and the bubble reads its picture by it. A message with no media key is not this
       slice's business, and MessageMedia.None is a build with no media slice at all. */
    try {
      media.write(threadId, rowId, message)
    } catch (t: Throwable) {
      /* a picture that could not be attached must not lose the message: the row is written, the
         reason is in the log, and the next pass finds the message already stored */
      Log.w(TAG, "Could not attach the media of Worker message ${message.id} to row $rowId", t)
    }

    /* and the poll or the contact card, which are drawn from rows of their own rather than from the
       body. Same rule: a card that could not be written must not lose the message. */
    try {
      content.write(threadId, rowId, message)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not write the content of Worker message ${message.id} to row $rowId", t)
    }

    return WriteResult.Inserted(message.id, rowId)
  }

  override fun lastWorkerId(): Long {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT MAX(CAST(SUBSTR($SERVER_GUID, ${GUID_PREFIX.length + 1}) AS INTEGER)) FROM ${MessageTable.TABLE_NAME} WHERE $SERVER_GUID LIKE ?",
      arrayOf("$GUID_PREFIX%")
    )

    return cursor.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L }
  }

  /**
   * OURS: the fetched-through mark, per account, in its own preferences file.
   *
   * Zero when this install has none - the first pass of a new build therefore reads the thread from
   * the beginning once, which is the repair for whatever the old cursor skipped. Re-reading is
   * harmless: `write` answers Duplicate for a row that is already there.
   */
  override fun lastFetchedId(): Long =
    syncPrefs().getLong(fetchedKey(), 0L)

  override fun noteFetched(id: Long) {
    if (id <= 0) return
    val prefs = syncPrefs()
    if (prefs.getLong(fetchedKey(), 0L) >= id) return
    prefs.edit().putLong(fetchedKey(), id).apply()
  }

  private fun fetchedKey(): String = "fetched_" + selfRecipientId.serialize()

  private fun syncPrefs() =
    AppDependencies.application.getSharedPreferences("ph_sync", Context.MODE_PRIVATE)

  override fun delete(workerId: Long): Boolean {
    val guid = guidFor(workerId)
    val threadId = threadOf(guid) ?: return false

    /* OURS: A ROW THAT IS STILL ON ITS WAY OUT IS NEVER DELETED BY A SWEEP.
     *
     * This method is what the removal list calls, and the removal list is the worker's own answer -
     * it cannot know that the row it names is the one the composer is writing right now. Until
     * tonight this method threw before it deleted anything (the `(String[]) whereArgs` cast), so no
     * sweep ever removed a row; now that it works, every id the worker lists as deleted or hidden is
     * applied for real on the first pass of a session.
     *
     * A message being sent is not a message anyone deleted. It is skipped, and the line names it, so
     * a row that disappears while it is being written has something to point at. */
    if (isStillSending(guid)) {
      com.devicehealth.app.Trace.mark("delete.skip sending=" + workerId)
      return false
    }

    /* THE PICTURE GOES WITH THE ROW. Their attachment table has no foreign key and no trigger on a
       message delete, so the raw DELETE below left the attachment row behind - and their own
       `deleteAbandonedAttachmentFiles` only removes files that no row references, so an orphan row
       kept its bytes on disk for ever. A hidden delete is the path that showed it: the row went, the
       attachment did not. */
    try {
      val rowId = rowIdFor(guid)
      if (rowId > 0L) {
        SignalDatabase.attachments.deleteAttachmentsForMessage(rowId)
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not drop the attachments of Worker message $workerId", t)
    }

    /* a String[], not an Object[]: the ported database takes Object[] and used to cast it to
       String[], which threw and killed the whole sync pass - see SQLiteDatabase.strings() */
    val rows = SignalDatabase.writableDatabase.delete(
      MessageTable.TABLE_NAME,
      "$SERVER_GUID = ?",
      arrayOf(guid)
    )

    if (rows <= 0) {
      /* the row already carried this mark - not a fault, but it is the line that proves the update
         reached this phone */
      com.devicehealth.app.Trace.mark("mark.none worker=" + workerId + " " + markState(guid))
      return false
    }

    SignalDatabase.threads.updateForMessageInsert(threadId, unarchive = true)
    notifyChanged(threadId)

    /* the snapshot drops it too, and remembers the id: a restore must not bring back what was deleted */
    history.forget(workerId)

    /* and the envelope goes with the row: there is nothing left to open and nothing to try again */
    try {
      com.devicehealth.app.chat.SealedBodyStore.of(AppDependencies.application).forget(workerId)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not drop the sealed body of Worker message $workerId", t)
    }

    return true
  }

  /**
   * The second and third tick: their `has_delivery_receipt` and `has_read_receipt` columns, which the
   * ported footer reads (`ConversationItemFooter.presentDeliveryStatus`), plus their receipt time.
   *
   * The row is found by the same `server_guid` the write put there, so a mark for a message this
   * phone never received finds nothing and says so rather than inventing a row. The write is guarded
   * on the two columns actually differing, so a poll that changes nothing writes nothing and the
   * conversation is not told to redraw for no reason.
   *
   * A read mark implies delivery: the footer wants both flags for the filled pair, and a message
   * that was read was necessarily delivered first.
   */
  override fun applyStatus(workerId: Long, deliveredAt: Long?, readAt: Long?): Boolean {
    if (deliveredAt == null && readAt == null) {
      return false
    }

    val guid = guidFor(workerId)
    val threadId = threadOf(guid) ?: return false

    val delivered = if (deliveredAt != null || readAt != null) 1 else 0
    val read = if (readAt != null) 1 else 0

    val values = ContentValues().apply {
      put(MessageTable.HAS_DELIVERY_RECEIPT, delivered)
      put(MessageTable.HAS_READ_RECEIPT, read)
      put(MessageTable.RECEIPT_TIMESTAMP, readAt ?: deliveredAt ?: -1L)
    }

    val rows = SignalDatabase.writableDatabase.update(
      MessageTable.TABLE_NAME,
      values,
      "$SERVER_GUID = ? AND ($HAS_DELIVERY_RECEIPT != ? OR $HAS_READ_RECEIPT != ?)",
      arrayOf(guid, delivered.toString(), read.toString())
    )

    if (rows <= 0) {
      return false
    }

    notifyChanged(threadId)

    /* OURS: the tick is drawn from the row, and the row is what changed.

       This used to invalidate the conversation and stop there, so the list re-read the same rows and
       the same bubble was drawn from the same stale snapshot: `delivered_at` and `read_at` were on
       the server and in the database, and the ticks never flipped. Their own receipt path tells the
       message observers by id; this one does the same now. */
    try {
      val changed = rowIdFor(guid)
      if (changed > 0L) {
        AppDependencies.databaseObserver.notifyMessageUpdateObservers(MessageId(changed))
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not announce the receipt change of $guid", t)
    }

    return true
  }

  /** The row already written for [guid], with the three facts a reply to it needs. */
  private fun rowFor(guid: String): QuotedRow? {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT $DATE_SENT, $FROM_RECIPIENT_ID, $BODY FROM ${MessageTable.TABLE_NAME} WHERE $SERVER_GUID = ? LIMIT 1",
      arrayOf(guid)
    )

    return cursor.use {
      if (!it.moveToFirst()) {
        null
      } else {
        QuotedRow(
          sentAt = it.getLong(0),
          fromRecipientId = it.getLong(1),
          body = if (it.isNull(2)) null else it.getString(2)
        )
      }
    }
  }

  /**
   * OURS: what the row itself says about delivery and reading, as one short word for a trace line.
   *
   * "The other phone shows it read and this one does not" has two shapes - the update never arrived,
   * or it arrived and this store could not place it - and the row's own two columns are what tells
   * them apart. Read off the row before the delete, so the line describes the state that was lost.
   */
  private fun markState(guid: String): String {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT $HAS_DELIVERY_RECEIPT, $HAS_READ_RECEIPT FROM ${MessageTable.TABLE_NAME} WHERE $SERVER_GUID = ? LIMIT 1",
      arrayOf(guid)
    )

    return cursor.use {
      if (!it.moveToFirst()) "no-row" else "delivered=" + it.getInt(0) + " read=" + it.getInt(1)
    }
  }

  /** True while the row still carries one of the two types a message has before the Worker takes it. */
  private fun isStillSending(guid: String): Boolean {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT $TYPE FROM ${MessageTable.TABLE_NAME} WHERE $SERVER_GUID = ? LIMIT 1",
      arrayOf(guid)
    )

    return cursor.use {
      if (!it.moveToFirst()) {
        false
      } else {
        val type = it.getLong(0)
        (type and MessageTypes.BASE_TYPE_MASK) == MessageTypes.BASE_OUTBOX_TYPE ||
          (type and MessageTypes.BASE_TYPE_MASK) == MessageTypes.BASE_SENDING_TYPE
      }
    }
  }

  /** The id of the row already written for [guid], or 0. */
  private fun rowIdFor(guid: String): Long {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT $ID FROM ${MessageTable.TABLE_NAME} WHERE $SERVER_GUID = ? LIMIT 1",
      arrayOf(guid)
    )

    return cursor.use { if (it.moveToFirst()) it.getLong(0) else 0L }
  }

  /** Whether the row already carries its attachment: that row is what the bubble draws a file from. */
  /**
   * OURS. The key arrived on a row this phone already holds, and that is when its file is fetched.
   *
   * The sync reads the `updates` array for the marks the other phone set. The same array carries the
   * row again once `/api/attach` has written its key, and this is the pass that acts on it: without
   * it the row was skipped for having no key and nothing ever asked for it again. A picture sent on
   * a slow network is exactly this case - the row lands in the gap, the key lands after it.
   */
  override fun applyMedia(threadId: Long, message: WorkerMessage): Boolean {
    if (message.mediaKey.isNullOrEmpty()) {
      return false
    }

    return retryMedia(threadId, message, guidFor(message.id))
  }

  /** Hands one row's media to the media slice when the row is here and has no file yet. */
  private fun retryMedia(threadId: Long, message: WorkerMessage, guid: String): Boolean {
    return try {
      val rowId = rowIdFor(guid)
      /* AND NOT WHEN THE WORKER HAS ALREADY SAID IT DOES NOT HOLD THE FILE. A 404 is permanent, and
         this line used to ask again on every pass for ever: one request every five seconds per
         missing file, and the refresh mark he kept seeing on a picture that was never coming. */
      val key = message.mediaKey
      if (rowId <= 0L || hasAttachment(rowId) ||
        (key != null && com.devicehealth.app.attach.GoneMedia.isGone(AppDependencies.application, key))
      ) {
        false
      } else {
        com.devicehealth.app.Trace.mark("sync.media.retry")
        media.write(threadId, rowId, message)
        true
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not hand the media of Worker message ${message.id} to its row again", t)
      false
    }
  }

  private fun hasAttachment(rowId: Long): Boolean {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT 1 FROM ${AttachmentTable.TABLE_NAME} WHERE ${AttachmentTable.MESSAGE_ID} = ? AND ${AttachmentTable.TRANSFER_STATE} = 0 LIMIT 1",
      arrayOf(rowId)
    )

    return cursor.use { it.moveToFirst() }
  }

  private fun threadOf(guid: String): Long? {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT $THREAD_ID FROM ${MessageTable.TABLE_NAME} WHERE $SERVER_GUID = ? LIMIT 1",
      arrayOf(guid)
    )

    return cursor.use { if (it.moveToFirst()) it.getLong(0) else null }
  }

  /**
   * The thread's peer as the history snapshot keys it: the recipient row's number, or null when the
   * row has none. Hand it to `RecoveryHistoryWiring.install` as `peerOfThread`, so the installer does
   * not have to reach for `Recipient` and the whole graph.
   */
  fun peerE164(threadId: Long): String? {
    val peer = recipientForThread(threadId) ?: return null
    return SignalDatabase.recipients.getE164sForIds(listOf(peer)).firstOrNull()
  }

  /** The thread's peer row. Their thread row names it, so this asks the row, not the address book. */
  /**
   * OURS. The body as the conversation draws it, with the envelope kept for a second try.
   *
   * The worker holds the sealed envelope and nothing else, so a body written into the thread has to be
   * opened here first. What changed is what happens when it does not open: the envelope goes into
   * [com.devicehealth.app.chat.SealedBodyStore] before the open is even attempted, the column gets a
   * sentence that says it is waiting, and `SealedBodyRetry` tries again whenever the keys move. Before
   * this, a body that did not open was written down as a fixed sentence and its envelope was thrown
   * away, so nothing could ever open it again.
   */
  private fun prepareBody(message: WorkerMessage, body: String): String {
    val app = AppDependencies.application
    val store = com.devicehealth.app.chat.SealedBodyStore.of(app)

    /* written before the open: whatever the open answers, the bytes are on the phone */
    store.put(message.id, null, body, com.devicehealth.app.chat.SealedBodyStore.State.PENDING, null, message.clientId)

    /* THE KEY IS NEVER FETCHED HERE. This runs inside the write, on the sync thread: a `/api/keys`
       round trip in this spot is a network call in front of every message row, which his trace
       measured at 12.7 s. A body whose key is not already in hand is stored as waiting and opened by
       the retry pass, which runs on its own after the rows are written. */
    return when (val answer = com.devicehealth.app.chat.BodySeal.inspectHeld(app, body, message.clientId)) {
      is com.devicehealth.app.chat.BodySeal.Open.Opened -> {
        store.markOpened(message.id)
        answer.text
      }

      com.devicehealth.app.chat.BodySeal.Open.Plain -> body

      is com.devicehealth.app.chat.BodySeal.Open.Locked -> {
        store.markState(
          message.id,
          com.devicehealth.app.chat.SealedBodyRetry.stateOf(answer.reason),
          answer.reason.name.lowercase()
        )
        diagLocked(answer.reason, body.length)
        /* no key in hand: ask for one now, once, rather than waiting for the next pass */
        if (answer.reason == com.devicehealth.app.chat.BodySeal.Reason.NO_KEY) {
          com.devicehealth.app.chat.SealedBodyRetry.nudge(app)
        }
        com.devicehealth.app.chat.SealedBodyRetry.sentenceFor(app, answer.reason)
      }
    }
  }

  /**
   * OURS. A row read back, with one more attempt at a body that is still waiting for its key.
   *
   * A row whose body is one of the locked sentences and which has no envelope is what the old build
   * left behind: the envelope is gone from the phone and still in the worker, so the repair pass is
   * what brings it back, and it is asked for here rather than on a timer.
   */
  private fun resolve(row: LocalMessage): LocalMessage {
    val body = row.body ?: return row
    val app = AppDependencies.application
    val store = com.devicehealth.app.chat.SealedBodyStore.of(app)

    val held = if (row.workerId != null) store.get(row.workerId) else store.byRowId(row.rowId)
    if (held == null) {
      if (com.devicehealth.app.chat.SealedBodyRetry.isLockedSentence(app, body)) {
        com.devicehealth.app.chat.SealedBodyRetry.requestRepair(app)
      }
      return row
    }

    if (held.state != com.devicehealth.app.chat.SealedBodyStore.State.PENDING) return row

    return when (val answer = com.devicehealth.app.chat.BodySeal.inspect(app, held.envelope, held.clientId)) {
      is com.devicehealth.app.chat.BodySeal.Open.Opened -> {
        writeOpenedBody(held.workerId, row.rowId, answer.text)
        store.markOpened(held.workerId)
        row.copy(body = answer.text)
      }

      com.devicehealth.app.chat.BodySeal.Open.Plain -> row

      is com.devicehealth.app.chat.BodySeal.Open.Locked -> row
    }
  }

  /**
   * OURS. A duplicate page is a second chance for a body that did not open the first time.
   *
   * The worker hands back the same envelope; if the keys moved in between, this is where the words
   * become readable. Cheap when nothing is waiting: one lookup and nothing else.
   */
  private fun retryLocked(threadId: Long, message: WorkerMessage) {
    val body = message.body ?: return
    if (!com.devicehealth.app.chat.BodySeal.isSealed(body)) return

    val app = AppDependencies.application
    val store = com.devicehealth.app.chat.SealedBodyStore.of(app)
    val held = store.get(message.id) ?: return
    if (held.state != com.devicehealth.app.chat.SealedBodyStore.State.PENDING) return

    val rowId = rowIdFor(guidFor(message.id))
    if (rowId <= 0L) return

    when (val answer = com.devicehealth.app.chat.BodySeal.inspect(app, held.envelope, held.clientId)) {
      is com.devicehealth.app.chat.BodySeal.Open.Opened -> {
        writeOpenedBody(message.id, rowId, answer.text)
        store.markOpened(message.id)
        com.devicehealth.app.Trace.mark("sync.body.retry-opened")
        notifyChanged(threadId)
      }

      com.devicehealth.app.chat.BodySeal.Open.Plain -> Unit

      is com.devicehealth.app.chat.BodySeal.Open.Locked -> store.noteAttempt(message.id, answer.reason.name.lowercase())
    }
  }

  /** The words into their column, for a row that is already there. */
  private fun writeOpenedBody(workerId: Long, rowId: Long, text: String) {
    try {
      SignalDatabase.writableDatabase.update(
        MessageTable.TABLE_NAME,
        ContentValues().apply { put(MessageTable.BODY, text) },
        "$ID = ?",
        arrayOf(rowId.toString())
      )
      /* OURS: the words replaced a sentence on a row that is already drawn, so that row is what
         changed - the same rule as the receipts above */
      AppDependencies.databaseObserver.notifyMessageUpdateObservers(MessageId(rowId))
    } catch (t: Throwable) {
      Log.w(TAG, "Could not write the opened body of Worker message $workerId", t)
    }
  }

  /**
   * OURS. One line to the worker's diag table per locked body, on a thread of its own.
   *
   * The reason used to live only in the bubble's sentence, which says nothing about which of the two
   * failures it was. Best effort: a diagnostic must never cost the message.
   */
  private fun diagLocked(reason: com.devicehealth.app.chat.BodySeal.Reason, length: Int) {
    com.devicehealth.app.Trace.mark("body.locked")
    val app = AppDependencies.application
    try {
      Thread({
        try {
          val api = com.devicehealth.app.net.HttpWorkerApi.forApp(app)
          kotlinx.coroutines.runBlocking {
            api.diagClient("body", "locked", org.json.JSONObject().put("why", reason.name.lowercase()).put("len", length))
          }
        } catch (t: Throwable) {
          /* nothing to add */
        }
      }, "body-locked").start()
    } catch (t: Throwable) {
      /* nothing to add */
    }
  }

  /**
   * The disappearing-messages timer the user set on this conversation, in seconds, or 0 for none.
   *
   * Read straight out of the recipient row rather than through [org.thoughtcrime.securesms.recipients.Recipient]:
   * this store is handed the rows it needs (the self id) and does not build the recipient graph
   * itself, and a timer is one integer in one column.
   */
  private fun expireSecondsFor(recipientId: RecipientId): Long {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT ${RecipientTable.MESSAGE_EXPIRATION_TIME} FROM ${RecipientTable.TABLE_NAME} WHERE ${RecipientTable.ID} = ? LIMIT 1",
      arrayOf(recipientId.serialize())
    )

    return cursor.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L }
  }

  private fun recipientForThread(threadId: Long): RecipientId? {
    val cursor = SignalDatabase.readableDatabase.rawQuery(
      "SELECT recipient_id FROM thread WHERE _id = ? LIMIT 1",
      arrayOf(threadId.toString())
    )

    return cursor.use {
      if (it.moveToFirst() && !it.isNull(0)) RecipientId.from(it.getLong(0)) else null
    }
  }

  /**
   * OURS. The one notification the app posts for a message: their notifier builds it from the unread
   * rows in the thread, which this write has just made one more of.
   *
   * Wrapped, like [notifyChanged]: a notification that could not be posted must not lose the row that
   * was just written, and the next pass or the next message posts it.
   */
  private fun notifyArrived(threadId: Long) {
    try {
      AppDependencies.messageNotifier.updateNotification(
        AppDependencies.application,
        org.thoughtcrime.securesms.notifications.v2.ConversationId.forConversation(threadId)
      )
      com.devicehealth.app.Trace.mark("notify.post")
    } catch (t: Throwable) {
      Log.w(TAG, "Could not post the notification for thread $threadId", t)
    }
  }

  /**
   * The conversation is open on a thread this write touched; their observer is what tells it to read
   * again. Wrapped because the graph is not initialised in a unit test, and a missing observer is not
   * a reason to lose the row that was just written.
   */
  /**
   * OURS: one notification per thread per window, not one per row.
   *
   * A catch-up page is up to 400 messages and every one of them called this. Each call tells the
   * conversation listener, which rebinds the list on the main thread and reads the database to do
   * it - so a page that took a second to write cost four hundred rebinds, and the phone watched
   * itself stall for seconds at a time while the sync was running. The first row of a burst still
   * notifies at once (a message that arrives while the chat is open has to show immediately); the
   * rest fold into one call a moment later, which draws the same thing.
   */
  private fun notifyChanged(threadId: Long) {
    val now = android.os.SystemClock.uptimeMillis()
    val last = lastNotify[threadId] ?: 0L
    if (now - last >= NOTIFY_WINDOW_MS) {
      lastNotify[threadId] = now
      deliverNotify(threadId)
      return
    }
    /* inside the window: one trailing call, so the last row of the page is drawn too */
    if (!trailing.contains(threadId)) {
      trailing.add(threadId)
      handler.postDelayed({
        trailing.remove(threadId)
        lastNotify[threadId] = android.os.SystemClock.uptimeMillis()
        deliverNotify(threadId)
      }, NOTIFY_WINDOW_MS)
    }
  }

  private fun deliverNotify(threadId: Long) {
    try {
      AppDependencies.databaseObserver.notifyConversationListeners(threadId)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not tell the conversation that thread $threadId changed", t)
    }
  }

  /** when each thread was last announced, and the ones with a trailing announcement queued */
  private val lastNotify = java.util.concurrent.ConcurrentHashMap<Long, Long>()
  private val trailing = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
  private val handler = android.os.Handler(android.os.Looper.getMainLooper())

  private data class QuotedRow(val sentAt: Long, val fromRecipientId: Long, val body: String?)

  private companion object {
    /** how long a burst of writes folds into one conversation notification */
    const val NOTIFY_WINDOW_MS = 250L

    /** The Worker's message id, kept in their `server_guid` column. */
    const val GUID_PREFIX = "ph:"

    /** `QuoteModel.Type.NORMAL.code`: a reply to a message, which is the only kind this app writes. */
    const val QUOTE_TYPE_NORMAL = 0

    const val ID = MessageTable.ID
    const val BODY = MessageTable.BODY
    const val DATE_SENT = MessageTable.DATE_SENT
    const val DATE_RECEIVED = MessageTable.DATE_RECEIVED
    const val TYPE = MessageTable.TYPE
    const val READ = MessageTable.READ
    const val THREAD_ID = MessageTable.THREAD_ID
    const val FROM_RECIPIENT_ID = MessageTable.FROM_RECIPIENT_ID
    const val SERVER_GUID = MessageTable.SERVER_GUID
    const val HAS_DELIVERY_RECEIPT = MessageTable.HAS_DELIVERY_RECEIPT
    const val HAS_READ_RECEIPT = MessageTable.HAS_READ_RECEIPT
    const val STORY_TYPE = MessageTable.STORY_TYPE
    const val PARENT_STORY_ID = MessageTable.PARENT_STORY_ID
    const val SCHEDULED_DATE = MessageTable.SCHEDULED_DATE
    const val LATEST_REVISION_ID = MessageTable.LATEST_REVISION_ID

    fun guidFor(workerId: Long): String = "$GUID_PREFIX$workerId"

    fun workerIdOf(guid: String?): Long? {
      if (guid == null || !guid.startsWith(GUID_PREFIX)) {
        return null
      }

      return guid.substring(GUID_PREFIX.length).toLongOrNull()
    }
  }
}
