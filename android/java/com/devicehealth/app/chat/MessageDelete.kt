package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import com.devicehealth.app.net.WorkerException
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

  /** The preferences the session already lives in: no store of its own for one list. */
  private const val PREFS = "ph"

  /** Worker ids a "delete for me" could not hand to the worker yet. */
  private const val PENDING = "msg_hide_pending"

  /** One thread: two deletes in a row must not race the same row, and the dialog is already closed. */
  private val worker = Executors.newSingleThreadExecutor()

  /** Delete these messages on the worker, then here. Safe to call from the main thread. */
  fun forEveryone(context: Context, records: Set<MessageRecord>) {
    if (records.isEmpty()) return
    val app = context.applicationContext
    worker.execute { deleteNow(app, records) }
  }

  /**
   * The worker ids behind these rows, read BEFORE the dialog deletes them.
   *
   * The row id is the only handle the delete dialog leaves behind, and a row that is gone cannot be
   * looked up any more, so the worker id has to be taken while the row is still there. Rows that are
   * not ours (no `ph:` guid) are simply absent from the map.
   */
  fun workerIds(context: Context, records: Set<MessageRecord>): Map<Long, Long> {
    val out = LinkedHashMap<Long, Long>()
    for (record in records) {
      val workerId = workerIdOf(record.id) ?: continue
      out[record.id] = workerId
    }
    return out
  }

  /**
   * "delete for me": hide each row on the worker, so no later sync can write it back.
   *
   * This is the choice that did not stick. It deleted the local row and told nobody, the worker kept
   * the row (nothing marks it), the sync's cursor is the highest worker id still in the store, so
   * deleting the newest rows lowered the cursor, the next page carried them again, and they came
   * back on their own - his words were «اللي بيتمسح بيرجع تاني لوحده». Text and pictures take the
   * same path.
   *
   * The local row is already gone when this runs, so the ids are the only thing that can carry the
   * choice. A call that does not land is kept and retried at the start of every sync pass: a delete
   * made with no signal still sticks.
   */
  fun forMe(context: Context, workerIds: Collection<Long>) {
    if (workerIds.isEmpty()) return
    val app = context.applicationContext
    val ids = ArrayList(workerIds)
    worker.execute { hideNow(app, ids) }
  }

  /** Tries the ids an earlier, offline delete could not send. Cheap when the list is empty. */
  fun flushPending(context: Context) {
    val app = context.applicationContext
    val pending = pendingOf(app)
    if (pending.isEmpty()) return
    worker.execute { hideNow(app, pending) }
  }

  /**
   * The same flush, on the caller's own thread.
   *
   * The sync pass runs off the main thread and reads the worker's page straight after this, so the
   * hide has to be IN before that read or the page carries the row back in the same pass. The queued
   * version returned at once and the comment claiming the row could not come back was not true.
   */
  fun flushPendingNow(context: Context) {
    val app = context.applicationContext
    val pending = pendingOf(app)
    if (pending.isEmpty()) return
    hideNow(app, pending)
  }

  private fun hideNow(context: Context, ids: Collection<Long>) {
    val api = HttpWorkerApi.forApp(context)
    val left = LinkedHashSet(pendingOf(context))
    for (id in ids) {
      val hidden = try {
        // main-thread-ok: submitted to this object's single worker; the UI thread only enqueues
        runBlocking { api.hideMessage(id) }
      } catch (t: Throwable) {
        val status = (t as? WorkerException.Http)?.status ?: 0
        /* A ROW THE WORKER NO LONGER HAS, OR WILL NOT HIDE, IS NOT COMING BACK. 404 and 403 are
           answers, not failures: keeping them queued meant one POST per stuck id on every pass, for
           ever. Network failures and 5xx stay queued. */
        if (status == 404 || status == 403) {
          Trace.mark("delete.hide-dropped " + status)
          left.remove(id)
          true
        } else {
          Log.w(TAG, "The worker did not take the hide for $id", t)
          false
        }
      }
      if (hidden) {
        left.remove(id)
        Trace.mark("delete.hidden")
      } else {
        left.add(id)
        Trace.mark("delete.hide-pending")
      }
    }
    try {
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        .putStringSet(PENDING, left.map { it.toString() }.toSet())
        .apply()
    } catch (t: Throwable) {
      Log.w(TAG, "Could not keep the ids still waiting to be hidden", t)
    }
  }

  private fun pendingOf(context: Context): Set<Long> = try {
    val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getStringSet(PENDING, emptySet()) ?: emptySet()
    raw.mapNotNull { it.toLongOrNull() }.toSet()
  } catch (t: Throwable) {
    emptySet()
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

    /* AND OUR OWN COPY OF THE PICTURE. Their sweep only looks at their attachments directory; the
       decrypted file this slice wrote lives in `filesDir/worker-media`, so a "delete for everyone"
       took the row and the bubble and left the plaintext on disk. The sweep deletes every file whose
       message row is gone - the row was just deleted, so this is the one that removes it. */
    /* a just-deleted picture must not survive the minute the launch sweep grants an in-flight
       download: five seconds still covers a file written before its row. */
    com.devicehealth.app.attach.WorkerMedia.sweep(context, 5_000L)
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
