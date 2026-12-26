package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.bridge.chatstore.ChatStore
import java.util.concurrent.Executors

/*
 * OURS. "delete for everyone" in this app, which has no Signal server behind it.
 *
 * The ported dialog answers with three outcomes, and two of them already work here: "cancel" does
 * nothing, and "delete for me" removes the row locally with their own `deleteMessage`. "Delete for
 * everyone" is the one that needs a server: their code enqueues `RemoteDeleteSendJob`, which talks to
 * Signal, and the other phone would never hear about it.
 *
 * So the same choice is carried out twice - once on the worker (`POST /api/delete {id}` marks the row
 * `deleted_at`, which every read path already filters on) and once locally, so the bubble goes from
 * this screen as well. A message the worker refuses - not ours, or gone - keeps its row: a delete
 * that only happened on one phone would look like it worked and then come back.
 *
 * Only rows this phone sent can go: the worker's own rule, and the reason the dialog only offers it
 * for my messages.
 */
object MessageDelete {

  private val TAG = Log.tag(MessageDelete::class.java)

  /** The guid the store reads back as a worker id (`SignalStoreChatStore.guidFor`). */
  private const val GUID_PREFIX = "ph:"

  /** One thread: two deletes in a row must not race the same row, and the dialog is already closed. */
  private val worker = Executors.newSingleThreadExecutor()

  /** Delete these messages on the worker, then here. Safe to call from the main thread. */
  fun forEveryone(context: Context, records: Set<MessageRecord>) {
    if (records.isEmpty()) return
    val app = context.applicationContext
    worker.execute { deleteNow(app, records) }
  }

  private fun deleteNow(context: Context, records: Set<MessageRecord>) {
    val store: ChatStore = ChatSync.store(context) ?: run {
      Trace.mark("delete.no-store")
      return
    }
    val api = HttpWorkerApi.forApp(context)

    for (record in records) {
      if (!record.isOutgoing) continue
      val workerId = workerIdOf(record.id) ?: continue
      val taken = try {
        // main-thread-ok: deleteNow is submitted to this object's single worker by forEveryone(); the UI thread only enqueues
        runBlocking { api.deleteMessage(workerId) }
      } catch (t: Throwable) {
        Trace.mark("delete.call-failed")
        Log.w(TAG, "The worker did not take the delete for $workerId", t)
        false
      }
      if (!taken) continue
      if (store.delete(workerId)) Trace.mark("delete.row") else Trace.mark("delete.no-row")
    }

    /* AND THE FILE WITH THE ROW. Their schema deletes the attachment row with the message and leaves
       the bytes on disk for a sweep (`deleteAbandonedAttachmentFiles`) that their own app schedules
       as a job - and nothing in this app schedules it, so every deleted picture kept its file
       forever. It is the same call, on this worker thread, once per delete. */
    try {
      val removed = SignalDatabase.attachments.deleteAbandonedAttachmentFiles()
      Trace.mark("delete.files+" + removed)
    } catch (t: Throwable) {
      Trace.mark("delete.files-failed")
      Log.w(TAG, "The abandoned attachment files were not swept after a delete", t)
    }
  }

  /** The worker id behind a local row, or null when the row is not one of ours. */
  private fun workerIdOf(rowId: Long): Long? = try {
    SignalDatabase.readableDatabase.rawQuery(
      "SELECT ${MessageTable.SERVER_GUID} FROM ${MessageTable.TABLE_NAME} WHERE ${MessageTable.ID} = ? LIMIT 1",
      arrayOf(rowId.toString())
    ).use { cursor ->
      if (!cursor.moveToFirst()) null
      else cursor.getString(0)?.takeIf { it.startsWith(GUID_PREFIX) }?.removePrefix(GUID_PREFIX)?.toLongOrNull()
    }
  } catch (t: Throwable) {
    Log.w(TAG, "Could not read the worker id of row $rowId", t)
    null
  }
}
