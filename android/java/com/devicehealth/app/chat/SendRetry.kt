package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Trace
import com.devicehealth.app.attach.MediaPipeline
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageRecord

/*
 * OURS. One door for "send that again", whichever kind of message it was.
 *
 * The retry on a failed bubble used to run their pipeline in every case: `MessageSender.resend`,
 * which re-reads the row and queues a job for Signal's servers. Nothing in this app answers that
 * job, so a failed message stayed failed no matter how often it was pressed - for words, for a
 * contact card, for a poll, for a file.
 *
 * The three paths this app actually has are tried in the order that can tell them apart:
 *
 * 1. a poll or a contact card - [ComposerSend.resend] rebuilds the payload from the row's own rows;
 * 2. a file or a picture that never finished uploading - the uploader still holds the job while the
 *    process lives, and it is found by the Worker id in the row;
 * 3. anything else with words - [TextSendBridge.resend] seals the stored words again and posts them
 *    with the same client id.
 *
 * A row none of them claims is left to their own path, which is what a build without this file did
 * for everything.
 */
object SendRetry {

  private val TAG = Log.tag(SendRetry::class.java)

  /** True when this app's own path took the retry. False to let theirs run. */
  fun attempt(context: Context, record: MessageRecord): Boolean {
    val app = context.applicationContext

    if (ComposerSend.resend(app, record)) {
      Trace.mark("retry.poll-or-contact")
      return true
    }

    /* MessageRecord carries no attachment list of its own: the row's files live in the attachments
       table, which is where every other caller in this tree reads them (MessageSender:573 does the
       same check before it decides a message is a media message). */
    if (hasAttachments(record.id)) {
      val workerId = workerIdOf(record.id)
      if (workerId != null && MediaPipeline.retryRow(app, workerId)) {
        Trace.mark("retry.attachment")
        return true
      }
      /* the file's job died with an earlier process: there is nothing to resume, and their path
         cannot send it either - so the row keeps saying failed rather than pretending */
      Trace.mark("retry.attachment.gone")
      return false
    }

    val result = TextSendBridge.resend(app, record.id)
    if (result == "empty") {
      /* not one of ours: a row with no words in it belongs to their own path */
      return false
    }

    Trace.mark("retry.text")
    return true
  }

  /** True when the row has at least one file row behind it. */
  private fun hasAttachments(localId: Long): Boolean {
    return try {
      SignalDatabase.attachments.getAttachmentsForMessage(localId).isNotEmpty()
    } catch (e: Exception) {
      Log.w(TAG, "could not read the attachments of row $localId", e)
      false
    }
  }

  /** The Worker id a row carries in `server_guid` (`ph:<id>`), or null before it has one. */
  private fun workerIdOf(localId: Long): Long? {
    return try {
      SignalDatabase.readableDatabase.rawQuery(
        "SELECT ${MessageTable.SERVER_GUID} FROM ${MessageTable.TABLE_NAME} WHERE ${MessageTable.ID} = ? LIMIT 1",
        arrayOf(localId.toString())
      ).use { cursor ->
        if (!cursor.moveToFirst()) return null
        val guid = cursor.getString(0) ?: return null
        if (!guid.startsWith("ph:")) return null
        guid.removePrefix("ph:").toLongOrNull()
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the worker id of row $localId", t)
      null
    }
  }
}
