package com.devicehealth.app.chat

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import com.devicehealth.app.Trace
import com.devicehealth.app.attach.AttachmentKind
import com.devicehealth.app.attach.MediaBytes
import com.devicehealth.app.attach.MediaDiag
import com.devicehealth.app.attach.UploadState
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.attachments.UriAttachment
import com.devicehealth.app.attach.AttachmentSealIndex
import org.thoughtcrime.securesms.database.AttachmentTable
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.mms.OutgoingMessage
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.MediaUtil
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/*
 * OURS. The row a picture, a clip or a voice note gets before anything leaves the phone.
 *
 * A typed message has had one since `TextSendBridge`: `insertMessageOutbox` writes it first, so the
 * bubble is on the screen while the network thinks, and a send that is refused leaves a row that says
 * so. The media path had none of that - `MediaSendBridge` went straight to the uploader - and the
 * consequence was the worst possible one: a photo that failed to send left **nothing at all** on the
 * screen. Not a pending row, not a failed row. The person could not tell whether it had been sent,
 * lost, or never picked.
 *
 * The row is Signal's own shape, built the way their media send builds it: an `OutgoingMessage` with
 * one `UriAttachment`, inserted through `insertMessageOutbox`, which writes the attachment row too.
 * The attachment points at a copy of the picked file in this app's cache, because the bubble draws
 * that file through the platform loader and the picker's own uri is a blob this app serves no
 * provider for.
 *
 * Then the worker's row arrives: [markSent] puts `ph:<id>` in `server_guid` (the guid the sync
 * dedupes on, so the echo of this same message cannot become a second row) and flips the state to
 * sent. A refusal is [markFailed], which is the state their own retry button reads.
 *
 * Nothing here touches a typed message: it is the same three calls `TextSendBridge` already makes,
 * on rows this file created.
 */
object MediaOutbox {

  private val TAG = Log.tag(MediaOutbox::class.java)

  /** The guid the store reads back as a worker id (`SignalStoreChatStore.guidFor`). */
  private const val GUID_PREFIX = "ph:"

  private const val CACHE_DIR = "media-outbox"

  /**
   * The row for [uri], before the upload starts. Null when the store refused it, which must not stop
   * the send: the message would then appear from the sync instead, one pass later.
   */
  /**
   * The picture's or the clip's size, read from the file itself: no authority, no content provider,
   * no key.
   *
   * A video is a different route from an image - the metadata extractor, not a bitmap header - and
   * asking the image route about a video answers nothing, which is how a clip ended up as a 0 x 0
   * row and therefore as an invisible rectangle in the bubble and in the grid.
   */
  private fun fileDimensions(file: android.net.Uri, mime: String): Pair<Int, Int> {
    val path = file.path ?: return Pair(0, 0)
    return try {
      if (mime.startsWith("video/")) {
        val retriever = android.media.MediaMetadataRetriever()
        try {
          retriever.setDataSource(path)
          val w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
          val h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
          if (w > 0 && h > 0) {
            MediaDiag.step("outbox", "info", "video dimensions " + w + "x" + h + " from the file's own metadata")
          } else {
            MediaDiag.step("outbox", "info", "video dimensions unreadable from the file - the bubble and the grid fall back to a box")
          }
          Pair(w, h)
        } finally {
          retriever.release()
        }
      } else {
        val options = android.graphics.BitmapFactory.Options()
        options.inJustDecodeBounds = true
        android.graphics.BitmapFactory.decodeFile(path, options)
        if (options.outWidth > 0 && options.outHeight > 0) Pair(options.outWidth, options.outHeight) else Pair(0, 0)
      }
    } catch (t: Throwable) {
      MediaDiag.step("outbox", "failed", "dimensions: " + t.javaClass.simpleName + (t.message?.let { ": " + it } ?: ""))
      Pair(0, 0)
    }
  }

  fun insert(
    context: Context,
    threadId: Long,
    uri: Uri,
    kind: AttachmentKind,
    mime: String,
    name: String,
    size: Long,
    body: String?
  ): Long? {
    val app = context.applicationContext
    return try {
      val recipientId = SignalDatabase.threads.getRecipientIdForThreadId(threadId) ?: run {
        Trace.mark("media.outbox.no-thread")
        MediaDiag.step("outbox", "skipped", "no-thread", size, mime)
        return null
      }
      val local = copyToCache(app, uri, name)
      /* THE PICTURE'S OWN SIZE, OR THE BUBBLE CANNOT DRAW IT. This asked MediaUtil, which reads the
         picture through PartAuthority - Signal's content-uri authority. Our file is a file:// in the
         app's cache, so that route answers nothing and the row went in as 0 x 0. A 0 x 0 attachment
         is what collapsed the caption to one letter per line and left a media bubble with nothing in
         it. The file itself is right here, so it is decoded directly when the first route is empty. */
      val dimensions: Pair<Int, Int> = try {
        val asked = MediaUtil.getDimensions(app, mime, local)
        if (asked != null && asked.first > 0 && asked.second > 0) {
          asked
        } else {
          val direct = fileDimensions(local, mime)
          MediaDiag.step("outbox", "info", "dimensions " + direct.first + "x" + direct.second
              + (if (asked == null || asked.first <= 0) " (MediaUtil answered " + (asked?.first ?: -1) + "x" + (asked?.second ?: -1) + ")" else ""))
          direct
        }
      } catch (t: Throwable) {
        fileDimensions(local, mime)
      }
      val attachment = UriAttachment(
        dataUri = local,
        contentType = mime,
        /* the file is already here: there is nothing to download, and the bubble draws it at once */
        transferState = AttachmentTable.TRANSFER_PROGRESS_DONE,
        size = if (size > 0L) size else fileLength(app, local),
        width = dimensions.first,
        height = dimensions.second,
        fileName = name,
        fastPreflightId = null,
        voiceNote = kind == AttachmentKind.VOICE,
        borderless = false,
        videoGif = false,
        quote = false,
        quoteTargetContentType = null,
        caption = body,
        stickerLocator = null,
        blurHash = null,
        audioHash = null,
        transformProperties = null
      )
      /* SECURE BY THE ROW'S OWN TYPE, BECAUSE IT IS.

         The footer draws an open padlock on any row whose type lacks the secure/push bits
         (ConversationItemFooter: isSecure() is `TYPE & (SECURE_MESSAGE_BIT|PUSH_MESSAGE_BIT)`), and
         the port's OutgoingMessage defaults isSecure to false - so every picture he sent carried an
         open padlock. That icon is Signal's "this did not travel sealed" marker, and it was true to
         the column while being false to the facts: this app seals the words and the file with the
         conversation key before either leaves the phone. The bit is set here so the indicator tells
         the truth and disappears for that reason - not because the view stopped drawing. A row that
         really did travel unsealed keeps its padlock. */
      val message = OutgoingMessage(
        threadRecipient = Recipient.resolved(recipientId),
        sentTimeMillis = System.currentTimeMillis(),
        body = body ?: "",
        attachments = listOf(attachment),
        isSecure = true
      )
      val localId = SignalDatabase.messages.insertMessageOutbox(message, threadId).messageId
      Trace.mark("media.outbox+" + localId)
      MediaDiag.step("outbox", "ok", "inserted", size, mime, localId)

      /* OURS: the frame the bubble draws. Their app gets one from the send pipeline, which this
         path does not go through, so the clip drew as a placeholder square. The extraction runs on
         its own thread: the message leaves at the speed it did before, and the picture lands a
         moment later. A frame that cannot be taken leaves the row exactly as it is. */
      if (kind == AttachmentKind.VIDEO) {
        /* OURS: the frame is taken from the copy this row already points at.

           `copyToCache` writes the picked bytes into `cache/media-outbox/<uuid>.<ext>` and hands the
           row a `file://` uri for that file, so the file is exactly the one the bubble draws - not a
           guess and not a second copy. The extractor wants a File (it opens it as a file uri itself),
           so it gets that file. A picker uri that could not be copied is left as it came, and no
           frame is taken from it: the row stays as it is, and the report says which shape it was. */
        val frameFile = if (local.scheme == "file") local.path?.let { File(it) } else null
        if (frameFile != null && frameFile.isFile && frameFile.length() > 0L) {
          thumbnailLater(app, frameFile, localId)
        } else {
          MediaDiag.step("outbox.thumbnail", "skipped", "not-a-file:" + (local.scheme ?: "?"),
            -1L, "video", localId)
        }
      }

      localId
    } catch (t: Throwable) {
      Trace.mark("media.outbox.failed")
      Log.w(TAG, "The outbox refused the media row", t)
      MediaDiag.step("outbox", "failed", t.javaClass.simpleName, size, mime)
      null
    }
  }

  /**
   * The idempotency key for a row: the row's own id.
   *
   * A retry goes back over the same row, so the worker can tell it from a second message - the same
   * key `TextSendBridge` uses, for the same reason.
   */
  fun clientIdFor(localId: Long): String = MEDIA_CLIENT_PREFIX + localId

  /**
   * OURS: A MEDIA ROW'S CLIENT ID IS NOT A TEXT ROW'S.
   *
   * Both bridges used `row:<local id>`, and the worker treats a client id as the identity of a
   * message: `POST /api/send` answers with the row it already holds for that id, whatever kind that
   * row is (`src/api.js`, the duplicate branch: `SELECT ... WHERE client_id = ?` then
   * `return {message: dup, duplicate: true}`). So one `/api/send` with kind `text` under
   * `row:<n>` - a caption resent through [com.devicehealth.app.chat.TextSendBridge] for a row whose
   * attachment rows were not there - and every later media send for that row is handed the TEXT
   * row. The upload then finishes and `/api/attach` answers exactly what his trace shows:
   * `400 not-media`, because the row it fills is not image, video or file. The file was thrown away
   * and the message marked failed, on every retry, forever.
   *
   * A separate prefix makes the two namespaces unable to meet: a text send can no longer claim a
   * media row's identity, and a media send can no longer be handed a text row.
   */
  private const val MEDIA_CLIENT_PREFIX = "media:row:"

  /**
   * The worker took the row: put its id on the local one, and nothing else.
   *
   * As early as it exists, because the guid is what stops the sync's echo of this same message from
   * arriving as a second row - but **not** the sent state: a row that says "sent" before its file is
   * up would be the same lie this whole file exists to remove.
   */
  fun rememberWorkerId(localId: Long, workerId: Long) {
    if (localId <= 0L || workerId <= 0L) return
    try {
      val values = ContentValues().apply { put(MessageTable.SERVER_GUID, GUID_PREFIX + workerId) }
      SignalDatabase.writableDatabase.update(
        MessageTable.TABLE_NAME,
        values,
        "${MessageTable.ID} = ?",
        arrayOf(localId.toString())
      )
      Trace.mark("media.outbox.worker+" + localId)
      MediaDiag.step("outbox.worker", "ok", "", -1L, "", localId)
    } catch (t: Throwable) {
      Log.w(TAG, "The media row could not be given its worker id", t)
    }
  }

  /** The file is up and attached: the row is sent. */
  fun markSent(localId: Long) {
    if (localId <= 0L) return
    try {
      SignalDatabase.messages.markAsSent(localId)
      Trace.mark("media.outbox.sent+" + localId)
      MediaDiag.step("outbox.sent", "ok", "", -1L, "", localId)
      /* the counters the gate reads back: one picture must leave one row, and a run that shows more
         says so here rather than being argued about from a screenshot */
      com.devicehealth.app.DbCounters.mark("after-send")
    } catch (t: Throwable) {
      Log.w(TAG, "The media row could not be marked sent", t)
    }
  }

  /**
   * A PICTURE CANNOT STAY "SENDING" FOR EVER.
   *
   * The send path writes its row before a byte goes up, and the row is only moved to sent or failed
   * by the uploader. If the process dies in between - and it does, the gate caught it dying of an
   * OutOfMemoryError in the middle of a media send - the row keeps its sending state with nothing
   * left to move it. His phone showed exactly that: two picture messages with no bubble, no failure
   * and no way to retry, and the trace stopped between `send.upload ok` and the attach.
   *
   * So on every chat open this sweeps the outgoing media rows that are still pending and older than
   * [STALE_AFTER_MS] and marks them failed. A failed row is a row the bubble can draw with a retry
   * on it, which is the difference between "a picture that did not arrive" and "two timestamps
   * floating over the composer".
   *
   * WITH NO NETWORK NOTHING IS SWEPT. A picture picked with no connection is queued exactly as a
   * typed message is ([com.devicehealth.app.net.NetWatch.flush] sends the words, this path sends the
   * file), and three minutes after it was picked it was marked failed - so the photo he took in a
   * tunnel could never go up when the signal came back, which is the same defect `StaleSends` had
   * for text. The sweep is asked again on the next chat open, and the uploader is still holding the
   * row's job while this process lives. "No network" here is `NetWatch.isValidated`: a portal that
   * answers the reachability probe with a login page still has a row waiting, not a row dead.
   */
  private const val STALE_AFTER_MS = 3L * 60L * 1000L

  /** One line per process when the sweep is held back, not one every chat open. */
  private val offlineNoted = java.util.concurrent.atomic.AtomicBoolean(false)

  @JvmStatic
  fun reconcile(context: Context) {
    if (!com.devicehealth.app.net.NetWatch.isValidated(context)) {
      if (offlineNoted.compareAndSet(false, true)) {
        Trace.mark("media.reconcile.offline")
        Log.w(TAG, "No usable connection: the media rows still waiting are queued, not stale, so nothing is failed")
      }
      return
    }
    try {
      val db = SignalDatabase.readableDatabase
      val cutoff = System.currentTimeMillis() - STALE_AFTER_MS
      val stale = ArrayList<Long>()
      /* The type column is a bitfield, not a set of flags to OR: the base type lives in the low five
         bits (BASE_TYPE_MASK) and everything above it is attributes. `type & 21 != 0` would have
         matched any row with bit 0, 2 or 4 set - other people's delivered messages included - and
         marked them failed. Mask first, then ask for the two states a live send can be stuck in. */
      /* numbers, not strings: a bound text value never equals an integer column (NetWatch.flush). */
      val mask = MessageTypes.BASE_TYPE_MASK
      val outbox = MessageTypes.BASE_OUTBOX_TYPE
      val sending = MessageTypes.BASE_SENDING_TYPE
      db.rawQuery(
        "SELECT m.${MessageTable.ID} FROM ${MessageTable.TABLE_NAME} m " +
          "WHERE (m.${MessageTable.TYPE} & $mask) IN ($outbox, $sending) " +
          "AND m.${MessageTable.DATE_SENT} < $cutoff " +
          "AND EXISTS (SELECT 1 FROM ${AttachmentTable.TABLE_NAME} a " +
          "WHERE a.${AttachmentTable.MESSAGE_ID} = m.${MessageTable.ID})",
        null
      ).use { c ->
        while (c.moveToNext()) stale.add(c.getLong(0))
      }
      if (stale.isEmpty()) return
      for (id in stale) {
        try {
          SignalDatabase.messages.markAsSentFailed(id)
          Trace.mark("media.reconcile.failed+" + id)
        } catch (t: Throwable) {
          Trace.mark("media.reconcile.error+" + id)
        }
      }
      MediaDiag.step("reconcile", "ok", "stale-pending", stale.size.toLong(), "", -1L)
      Trace.mark("media.reconcile " + stale.size)
    } catch (t: Throwable) {
      /* a sweep that cannot run must not stop the chat from opening */
      Trace.mark("media.reconcile.failed " + t.javaClass.simpleName)
    }
  }

  /**
   * THE ROW THE WORKER MAY ALREADY HOLD.
   *
   * The attach was not answered: it may have landed, and the picture may be on the other phone. So
   * the row is not failed - a red bubble here is a lie that starts the retry loop - and it is not a
   * plain sent either: it keeps the single tick (the worker took the row), never the double tick
   * (nothing confirmed delivery), and one read on the next chat open asks the row which it is.
   */
  fun markUnconfirmed(localId: Long) {
    if (localId <= 0L) return
    try {
      /* THE ROW IS NOT MARKED SENT ANY MORE (Main, 1/1 17:17). It used to call markAsSent here, so a
         send whose attach was never answered was stored as a sent message with one tick and nothing
         ever asked again: if the bytes had not landed, the message stayed "sent" for ever with no
         retry - a message-loss path with a green bubble on it. The row keeps the type it was inserted
         with (BASE_SENDING_TYPE), and [settleUnconfirmed] asks the worker which of these rows really
         landed on every pass that succeeded. */
      Trace.mark("media.outbox.unconfirmed+" + localId)
      MediaDiag.step("outbox.sent", "unknown", "media-key-unconfirmed", -1L, "", localId)
    } catch (t: Throwable) {
      Log.w(TAG, "The media row could not be marked unconfirmed", t)
    }
  }

  /* HOW MANY ANSWERED PASSES AN UNCONFIRMED SEND GETS BEFORE IT IS CALLED FAILED (Main, 1/1 17:17).
     In memory, keyed by the local row: a restart starts the count again, which errs towards "still
     sending" rather than towards a red bubble on a message that may be fine. */
  private const val UNCONFIRMED_MISS_LIMIT = 3
  private val unconfirmedMisses = HashMap<Long, Int>()

  /**
   * ASKS THE WORKER WHICH OF THE UNCONFIRMED ROWS ACTUALLY LANDED.
   *
   * Called from `ChatSync.once` after a pass that finished, for the thread that pass was about. The
   * row of an unconfirmed send is still BASE_SENDING_TYPE with its `ph:<id>` guid, so it is found by
   * one local query; each one then costs one GET (the same call the send path already uses to read a
   * row's media key), and only while it is unconfirmed.
   *
   * A MISS IS ONLY COUNTED WHEN THE WORKER ANSWERED. A read that threw - no network, a 401, a
   * timeout - is not evidence about the file, and counting it would turn three failed passes on a
   * phone that is offline into a red bubble on a message that is fine. That is the same class of bug
   * this whole path exists to close, so the answer and the silence are handled apart.
   */
  /** What the worker said about one unconfirmed row: the key it holds, or that the read did not finish. */
  class Landed(val answered: Boolean, val key: String?)

  fun settleUnconfirmed(context: Context, threadId: Long, lookup: ((Long) -> Landed)? = null): Int {
    if (threadId <= 0L) return 0
    val rows = ArrayList<LongArray>()
    try {
      /* THE MASK AND THE BASE TYPE ARE WRITTEN INTO THE SQL, NOT BOUND (Main, 1/1 19:44).

         They were `?` binds, and a bind goes down as TEXT: `(type & ?) = ?` compared an INTEGER
         expression with a TEXT value, and SQLite compares those by storage class, never by value -
         so no row matched, this scan found nothing, and the whole unconfirmed-settle path was dead
         on the phone exactly as it was in the harness. The two values are compile-time constants of
         this app, not input, so inlining them is the fix; a CAST would work too and say less.
         `OutboxFlushTest.flushWithTextBinds` is the same trap written down as a case, from when the
         outbox hit it. The thread id is inlined for the same reason: it is a Long this app computed,
         and nothing here is text.

         The return is the number of rows the scan found, so a test can assert that the scan looked
         at the row instead of inferring it from a type that did not move. */
      SignalDatabase.readableDatabase.rawQuery(
        "SELECT " + MessageTable.ID + ", " + MessageTable.SERVER_GUID +
          " FROM " + MessageTable.TABLE_NAME +
          " WHERE " + MessageTable.THREAD_ID + " = " + threadId +
          " AND (" + MessageTable.TYPE + " & " + MessageTypes.BASE_TYPE_MASK + ") = " + MessageTypes.BASE_SENDING_TYPE +
          " AND " + MessageTable.SERVER_GUID + " LIKE '" + GUID_PREFIX + "%'",
        emptyArray<String>()
      ).use { c ->
        while (c.moveToNext()) {
          val local = c.getLong(0)
          val worker = c.getString(1)?.removePrefix(GUID_PREFIX)?.toLongOrNull() ?: continue
          if (worker > 0L) rows.add(longArrayOf(local, worker))
        }
      }
    } catch (t: Throwable) {
      Log.w(TAG, "the unconfirmed rows were not read", t)
      return 0
    }
    if (rows.isEmpty()) return 0
    val api by lazy { com.devicehealth.app.net.HttpWorkerApi.forApp(context.applicationContext) }
    for (row in rows) {
      val local = row[0]
      val worker = row[1]
      val landed = if (lookup != null) {
        lookup(worker)
      } else {
        try {
          Landed(true, kotlinx.coroutines.runBlocking { api.rowMediaKey(worker) })
        } catch (t: Throwable) {
          Landed(false, null)
        }
      }
      val key = landed.key
      if (!landed.answered) {
        Trace.mark("media.unconfirmed.silent+" + local)
        continue
      }
      if (!key.isNullOrEmpty()) {
        unconfirmedMisses.remove(local)
        markSent(local)
        Trace.mark("media.unconfirmed.confirmed+" + local)
        continue
      }
      val misses = (unconfirmedMisses[local] ?: 0) + 1
      unconfirmedMisses[local] = misses
      Trace.mark("media.unconfirmed.miss+" + local + "=" + misses)
      if (misses >= UNCONFIRMED_MISS_LIMIT) {
        unconfirmedMisses.remove(local)
        markFailed(local)
        Trace.mark("media.unconfirmed.failed+" + local)
        MediaDiag.step("outbox.sent", "failed", "unconfirmed-never-landed", -1L, "", local)
      }
    }
    return rows.size
  }

  /**
   * THE PICTURE'S OWN STATE, FOR THE CONTROLS THAT DRAW OVER IT.
   *
   * The bar, the spinner and the retry above a picture are Signal's transfer controls, and they ask
   * one question of the attachment row: is it DONE? `ThumbnailView.setImageResource` only shows them
   * when the state is neither DONE nor PERMANENT_FAILURE, and `TransferControls.deriveRenderState`
   * answers "gone" for a slide that is DONE. Our media row is written DONE the moment it is created -
   * correctly, because the file IS on the phone - and nothing ever moved it while the bytes were
   * going up, so the controls never appeared for a send in flight. The only time they showed was
   * after a failure, because that is the one moment the row stopped being DONE. That is exactly what
   * he reported: the first time he ever saw them was the error.
   *
   * So the upload drives it: STARTED for as long as the file is moving, DONE when it is up, FAILED
   * when the attempt really failed. The row's own `transfer_state` is the only thing the view reads,
   * and it is the same column Signal's own upload writes.
   */
  fun transferStateFor(state: UploadState.State): Int? = when (state) {
    UploadState.State.WAITING,
    UploadState.State.SENDING,
    UploadState.State.UPLOADING -> AttachmentTable.TRANSFER_PROGRESS_STARTED
    UploadState.State.DONE,
    UploadState.State.UNCONFIRMED -> AttachmentTable.TRANSFER_PROGRESS_DONE
    UploadState.State.FAILED,
    UploadState.State.CANCELLED -> AttachmentTable.TRANSFER_PROGRESS_FAILED
  }

  /** The attachment row this message drew, so a progress event can name the same object the view holds. */
  fun attachmentFor(localId: Long): org.thoughtcrime.securesms.attachments.Attachment? {
    if (localId <= 0L) return null
    return try {
      SignalDatabase.attachments.getAttachmentsForMessage(localId).firstOrNull()
    } catch (t: Throwable) {
      Log.w(TAG, "the attachment row could not be read for the progress", t)
      null
    }
  }

  /**
   * OURS: THE "Processing..." BADGE THAT NEVER CLEARS.
   *
   * The badge, the spinner and the retry above a picture are their transfer controls, and they read
   * one column: `attachment.transfer_state`. Our send moves it STARTED -> DONE or FAILED from one
   * place only (`MediaSendBridge`, on a state the uploader emits). If the send dies before it emits
   * either - the process is killed, the job is lost, the attach was refused after the upload - the
   * row stays STARTED and the badge stays on screen for good.
   *
   * Three tests decide each row, and none of them is a blind sweep:
   *
   * 1. EVIDENCE THE UPLOAD FINISHED -> DONE. The seal index holds a row for that message (the
   *    uploader writes it only after the upload AND the attach), or the attachment carries a
   *    `remote_key`. The badge goes and nothing is uploaded again.
   * 2. STILL IN THE QUEUE -> untouched. `(type & BASE_TYPE_MASK)` is the outbox or the sending
   *    type, which is the same test `StaleSends` makes; an upload that is running is in that state,
   *    so it can never be marked failed while it moves.
   * 3. NEITHER -> FAILED, which is the honest state: no evidence it went up, nothing in the queue,
   *    and ten minutes gone by. The row offers the retry it deserves.
   *
   * Runs on the pass the conversation itself makes when it opens (`ChatSync.once`), not on a timer,
   * and every row it moves is one line in the trace: id, what it was, what it became, why.
   */
  fun sweepStaleTransfers(context: Context, olderThanMs: Long = 10L * 60L * 1000L) {
    try {
      val cutoff = System.currentTimeMillis() - olderThanMs
      val indexIds: Set<Long> = try {
        AttachmentSealIndex(context.applicationContext).all().map { it.messageId }.toSet()
      } catch (t: Throwable) {
        emptySet()
      }
      val mask = MessageTypes.BASE_TYPE_MASK.toLong()
      val queued = setOf(MessageTypes.BASE_OUTBOX_TYPE.toLong(), MessageTypes.BASE_SENDING_TYPE.toLong())

      data class Candidate(val attachmentId: Long, val messageId: Long, val type: Long, val remoteKey: String?)

      val rows = ArrayList<Candidate>()
      SignalDatabase.readableDatabase.rawQuery(
        "SELECT a." + AttachmentTable.ID + ", a." + AttachmentTable.MESSAGE_ID + ", m." + MessageTable.TYPE +
          ", a." + AttachmentTable.REMOTE_KEY +
          " FROM " + AttachmentTable.TABLE_NAME + " a JOIN " + MessageTable.TABLE_NAME + " m" +
          " ON a." + AttachmentTable.MESSAGE_ID + " = m." + MessageTable.ID +
          " WHERE a." + AttachmentTable.TRANSFER_STATE + " = ? AND m." + MessageTable.DATE_SENT + " < ?",
        arrayOf(AttachmentTable.TRANSFER_PROGRESS_STARTED.toString(), cutoff.toString())
      ).use { c ->
        while (c.moveToNext()) {
          rows.add(Candidate(c.getLong(0), c.getLong(1), c.getLong(2), if (c.isNull(3)) null else c.getString(3)))
        }
      }

      for (row in rows) {
        if ((row.type and mask) in queued) continue
        val finished = indexIds.contains(row.messageId) || !row.remoteKey.isNullOrEmpty()
        val next = if (finished) AttachmentTable.TRANSFER_PROGRESS_DONE else AttachmentTable.TRANSFER_PROGRESS_FAILED
        val why = if (finished) "upload-finished" else "no-upload"
        val values = ContentValues().apply { put(AttachmentTable.TRANSFER_STATE, next) }
        SignalDatabase.writableDatabase.update(
          AttachmentTable.TABLE_NAME, values, AttachmentTable.ID + " = ?", arrayOf(row.attachmentId.toString())
        )
        Trace.mark(
          "media.transfer.fix id=" + row.attachmentId + " msg=" + row.messageId +
            " started->" + (if (finished) "done" else "failed") + " " + why
        )
      }
    } catch (t: Throwable) {
      /* a sweep that cannot run costs a badge, never a message */
      Log.w(TAG, "the stale transfer states were not cleared", t)
    }
  }

  /** writes the transfer state the controls read. One column, one row, on every state change. */
  fun markTransfer(localId: Long, state: UploadState.State) {
    if (localId <= 0L) return
    val transferState = transferStateFor(state) ?: return
    try {
      val values = ContentValues().apply { put("transfer_state", transferState) }
      SignalDatabase.writableDatabase.update(
        AttachmentTable.TABLE_NAME,
        values,
        AttachmentTable.MESSAGE_ID + " = ?",
        arrayOf(localId.toString())
      )
      Trace.mark("media.transfer " + state.name.lowercase(java.util.Locale.US))
    } catch (t: Throwable) {
      /* the picture is still the picture: a row that cannot be marked costs the bar, not the send */
      Log.w(TAG, "the attachment's transfer state could not be written", t)
    }
  }

  /**
   * THE BYTES, IN THE ONE SHAPE THE VIEW ALREADY LISTENS FOR.
   *
   * `TransferControlView.onPartProgress` updates the bar from `PartProgressEvent` on the default bus,
   * keyed by the attachment object it is drawing. Our uploader reports sent/total on every chunk, so
   * the same event is published for the row this send created - the percentage then comes from the
   * upload itself, not from a timer or a guess. A message with no attachment row (the store refused
   * it) publishes nothing: there is nothing on screen to fill.
   */
  fun publishProgress(localId: Long, sent: Long, total: Long) {
    if (localId <= 0L) return
    publishProgress(attachmentFor(localId) ?: return, sent, total)
  }

  /** the same event for a caller that already holds the attachment - the one the view is drawing. */
  fun publishProgress(attachment: org.thoughtcrime.securesms.attachments.Attachment, sent: Long, total: Long) {
    try {
      org.signal.core.util.eventbus.EventBus.default.post(
        org.thoughtcrime.securesms.events.PartProgressEvent(
          attachment,
          org.thoughtcrime.securesms.events.PartProgressEvent.Type.NETWORK,
          total,
          sent
        )
      )
    } catch (t: Throwable) {
      /* a bar that cannot be filled never costs the send */
    }
  }

  /** The upload or the attach did not go: the row stays, and it says so. */
  fun markFailed(localId: Long) {
    if (localId <= 0L) return
    try {
      SignalDatabase.messages.markAsSentFailed(localId)
      Trace.mark("media.outbox.failed+" + localId)
      MediaDiag.step("outbox.sent", "failed", "marked-failed", -1L, "", localId)
    } catch (t: Throwable) {
      Log.w(TAG, "The media row could not be marked failed", t)
    }
  }

  /**
   * A copy of the picked file in this app's cache, as a `file://` uri.
   *
   * The picker hands over a uri that this app may serve no provider for (a blob), and the bubble
   * draws its picture through the platform loader, which asks the resolver. One copy, read the same
   * three ways `MediaBytes` reads, keeps the bubble honest for every kind of uri the composer can
   * produce.
   */
  private fun copyToCache(context: Context, uri: Uri, name: String): Uri {
    if (uri.scheme == "file" && uri.path != null && File(uri.path!!).exists()) return uri

    val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
    val extension = name.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 8 } ?: "bin"
    val target = File(dir, UUID.randomUUID().toString() + "." + extension)

    try {
      val bytes = MediaBytes.read(context, uri)
      FileOutputStream(target).use { it.write(bytes) }
    } catch (t: Throwable) {
      /* no copy: the row still goes in, and the bubble draws what it can from the picker's uri */
      Log.w(TAG, "The picked file could not be copied for the outbox row", t)
      return uri
    }
    return Uri.fromFile(target)
  }

  private fun fileLength(context: Context, uri: Uri): Long {
    return try {
      val path = uri.path ?: return 0L
      File(path).length()
    } catch (t: Throwable) {
      0L
    }
  }

  /**
   * OURS: one frame of the clip, written onto the row that is already on the screen.
   *
   * `VideoThumbnailsExtractor` is the app's own copy of their extractor and `OurMediaInputFactory`
   * is the app's own `MediaInput`; together they take a frame from the local file this outbox keeps.
   * Nothing here throws into the send: a clip whose frame cannot be decoded is still a clip that
   * went out, and the bubble keeps the placeholder it had.
   */
  private fun thumbnailLater(context: Context, file: File, messageId: Long) {
    try {
      Thread({
        try {
          val frame = firstFrame(context, file)
          if (frame == null) {
            MediaDiag.step("outbox.thumbnail", "failed", "no-frame", file.length(), "video", messageId)
            return@Thread
          }
          SignalDatabase.attachments.setLocalThumbnailForMessage(messageId, frame)
          MediaDiag.step("outbox.thumbnail", "ok", "", file.length(), "video", messageId)
        } catch (t: Throwable) {
          MediaDiag.step("outbox.thumbnail", "failed", t.javaClass.simpleName, file.length(), "video", messageId)
        }
      }, "media-thumb").start()
    } catch (t: Throwable) {
      /* a thread that cannot start costs a picture, never the message */
    }
  }

  private fun firstFrame(context: Context, file: File): ByteArray? {
    val input = org.signal.mediasend.OurMediaInputFactory.createForUri(context, Uri.fromFile(file))
    var bytes: ByteArray? = null

    org.thoughtcrime.securesms.video.videoconverter.VideoThumbnailsExtractor.extractThumbnails(
      input,
      1,
      512,
      object : org.thoughtcrime.securesms.video.videoconverter.VideoThumbnailsExtractor.Callback {
        override fun durationKnown(duration: Long) {}

        override fun publishProgress(index: Int, thumbnail: android.graphics.Bitmap): Boolean {
          val out = java.io.ByteArrayOutputStream()
          thumbnail.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
          bytes = out.toByteArray()
          return false
        }

        override fun failed() {}
      }
    )

    return bytes
  }

}
