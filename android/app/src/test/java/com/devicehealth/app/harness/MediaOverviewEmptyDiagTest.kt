package com.devicehealth.app.harness

import android.content.ContentValues
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.thoughtcrime.securesms.database.AttachmentTable
import org.thoughtcrime.securesms.database.MediaTable
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.ThreadTable

/**
 * WHY THE MEDIA SCREEN IS EMPTY ON A CONVERSATION THAT HAS MEDIA.
 *
 * Not a fix: a measurement. It writes the rows the app writes (a thread, a message, one attachment
 * of each kind) into the real store, then asks the real MediaTable the same questions the screen
 * asks, and prints every count. Whatever the answer is, it is the database's answer and not a guess
 * about the code.
 */
/*
 * OURS (Main, 30/12 22:47). NOT DELETED, NOT SILENTLY SKIPPED: EXCLUDED, WITH THE REASON WRITTEN DOWN.
 *
 * Gate 52834739584 ran this class and died before the first assertion:
 *   java.lang.UnsatisfiedLinkError: 'long net.zetetic.database.sqlcipher.SQLiteConnection
 *   .nativeOpen(java.lang.String, int, java.lang.String, boolean, boolean)'
 * The JVM harness has no sqlcipher native library, so nothing in it can open the store - this is the
 * harness's limit, not the query's answer. Deleting the class would have hidden the question for
 * good; excluding it keeps the question visible in the gate's own counter
 * (`EXCLUDED: ... MediaOverviewEmptyDiagTest (reason)`), and the real numbers come from the phone:
 * `MediaOverviewStoreDiag` writes one row per condition of the media query when the page opens.
 *
 * When the harness can open the store, remove the @Ignore and this file runs as written.
 */
@Ignore("the JVM harness has no sqlcipher native (SQLiteConnection.nativeOpen), so the store cannot be opened; the media counts come from the phone instead (MediaOverviewStoreDiag)")
@RunWith(RobolectricTestRunner::class)
class MediaOverviewEmptyDiagTest {

  @get:Rule
  val tearDown = HarnessTearDown()

  private fun putMessage(threadId: Long, from: Long, to: Long, body: String): Long {
    val v = ContentValues().apply {
      put(MessageTable.DATE_SENT, 1_700_000_000_000L)
      put(MessageTable.DATE_RECEIVED, 1_700_000_000_000L)
      put(MessageTable.DATE_SERVER, 1_700_000_000_000L)
      put(MessageTable.THREAD_ID, threadId)
      put(MessageTable.FROM_RECIPIENT_ID, from)
      put(MessageTable.TO_RECIPIENT_ID, to)
      put(MessageTable.TYPE, MessageTypes.BASE_INBOX_TYPE or MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT)
      put(MessageTable.BODY, body)
      put(MessageTable.READ, 1)
      put(MessageTable.SERVER_GUID, "diag-" + System.nanoTime())
    }
    return SignalDatabase.writableDatabase.insert(MessageTable.TABLE_NAME, null, v)
  }

  private fun putAttachment(messageId: Long, contentType: String, size: Long, dataFile: String?): Long {
    val v = ContentValues().apply {
      put(AttachmentTable.MESSAGE_ID, messageId)
      put(AttachmentTable.CONTENT_TYPE, contentType)
      put(AttachmentTable.TRANSFER_STATE, AttachmentTable.TRANSFER_PROGRESS_DONE)
      put("size", size)
      put(AttachmentTable.DATA_SIZE, size)
      put(AttachmentTable.QUOTE, 0)
      if (dataFile != null) put(AttachmentTable.DATA_FILE, dataFile)
    }
    return SignalDatabase.writableDatabase.insert(AttachmentTable.TABLE_NAME, null, v)
  }

  @Test
  fun whatTheScreenSees() {
    HarnessStore.install(RuntimeEnvironment.getApplication())
    val app = RuntimeEnvironment.getApplication()

    val self = SignalDatabase.recipients.getOrInsertFromE164("+201005613464")
    val peer = SignalDatabase.recipients.getOrInsertFromE164("+201000000002")
    val threadId = SignalDatabase.threads.getOrCreateThreadIdFor(peer, false)

    val threadRecipient = SignalDatabase.readableDatabase.rawQuery(
      "SELECT ${ThreadTable.RECIPIENT_ID} FROM ${ThreadTable.TABLE_NAME} WHERE ${ThreadTable.ID} = ?",
      arrayOf(threadId.toString())
    ).use { if (it.moveToFirst()) it.getLong(0) else -1L }

    val pictureMsg = putMessage(threadId, peer.serialize().toLong(), self.serialize().toLong(), "a picture")
    val audioMsg = putMessage(threadId, peer.serialize().toLong(), self.serialize().toLong(), "a voice note")
    val linkMsg = putMessage(threadId, peer.serialize().toLong(), self.serialize().toLong(), "https://example.com/a-page")

    val dir = app.filesDir.absolutePath
    val imageFile = java.io.File(dir, "diag-image.jpg").apply { writeBytes(ByteArray(16)) }
    val audioFile = java.io.File(dir, "diag-audio.m4a").apply { writeBytes(ByteArray(16)) }
    putAttachment(pictureMsg, "image/jpeg", 16, imageFile.absolutePath)
    putAttachment(audioMsg, "audio/mp4", 16, audioFile.absolutePath)
    /* the link message carries no attachment at all: it is a URL in the body, which is how this app
       sends a link */

    val counts = StringBuilder()
    fun count(sql: String): String = SignalDatabase.readableDatabase.rawQuery(sql, null).use {
      if (it.moveToFirst()) it.getInt(0).toString() else "?"
    }
    counts.append("thread=").append(threadId)
      .append(" thread.recipient_id=").append(threadRecipient)
      .append(" self=").append(self.serialize()).append(" peer=").append(peer.serialize()).append('\n')
    counts.append("messages in thread: ").append(count("SELECT COUNT(*) FROM ${MessageTable.TABLE_NAME} WHERE ${MessageTable.THREAD_ID} = $threadId")).append('\n')
    counts.append("attachments: ").append(count("SELECT COUNT(*) FROM ${AttachmentTable.TABLE_NAME}")).append('\n')
    counts.append("attachments joined to a message: ").append(count("SELECT COUNT(*) FROM ${AttachmentTable.TABLE_NAME} a JOIN ${MessageTable.TABLE_NAME} m ON a.${AttachmentTable.MESSAGE_ID} = m.${MessageTable.ID}")).append('\n')
    counts.append("rows passing the screen's own common conditions: ").append(count(
      "SELECT COUNT(*) FROM ${AttachmentTable.TABLE_NAME} a " +
        "LEFT JOIN ${MessageTable.TABLE_NAME} m ON a.${AttachmentTable.MESSAGE_ID} = m.${MessageTable.ID} " +
        "LEFT JOIN ${ThreadTable.TABLE_NAME} t ON t.${ThreadTable.ID} = m.${MessageTable.THREAD_ID} " +
        "WHERE m.${MessageTable.SCHEDULED_DATE} < 0 AND m.${MessageTable.VIEW_ONCE} = 0 AND m.${MessageTable.STORY_TYPE} = 0 " +
        "AND m.${MessageTable.LATEST_REVISION_ID} IS NULL AND a.${AttachmentTable.QUOTE} = 0 AND a.${AttachmentTable.STICKER_PACK_ID} IS NULL " +
        "AND m.${MessageTable.FROM_RECIPIENT_ID} > 0 AND t.${ThreadTable.RECIPIENT_ID} > 0")).append('\n')

    val media = SignalDatabase.media
    counts.append("tab counts, the screen's own calls: ")
      .append("gallery=").append(media.getGalleryMediaCountForThread(threadId))
      .append(" documents=").append(media.getDocumentMediaCountForThread(threadId))
      .append(" audio=").append(media.getAudioMediaCountForThread(threadId))
      .append(" links=").append(media.getLinkMediaCountForThread(threadId))
      .append(" all=").append(media.getAllMediaCountForThread(threadId)).append('\n')
    counts.append("getViewableGalleryMediaForThread=").append(
      media.getViewableGalleryMediaForThread(threadId, MediaTable.Sorting.Newest, 50, 0).size).append('\n')
    counts.append("attachment rows as written: ")
    SignalDatabase.readableDatabase.rawQuery(
      "SELECT a.${AttachmentTable.ID}, a.${AttachmentTable.CONTENT_TYPE}, a.${AttachmentTable.DATA_FILE}, a.${AttachmentTable.TRANSFER_STATE}, a.${AttachmentTable.DATA_SIZE} FROM ${AttachmentTable.TABLE_NAME} a",
      null
    ).use { c ->
      while (c.moveToNext()) {
        counts.append("[id=").append(c.getLong(0)).append(" ct=").append(c.getString(1))
          .append(" file=").append(c.getString(2)).append(" state=").append(c.getInt(3))
          .append(" size=").append(c.getLong(4)).append("] ")
      }
    }
    counts.append('\n')

    println("=== MEDIA DIAG ===\n" + counts)
    /* ASSERTIONS, NOT ONLY A PRINT (Main, 30/12 21:59): a test that cannot fail adds a number and no
       meaning. What is asserted is what the write path promises: a message with a picture, one with a
       voice note and one with a link were written into the store, and the screen's own queries must
       see them. When one of these is zero the failure message carries every count and every row. */
    val gallery = media.getGalleryMediaCountForThread(threadId)
    val audio = media.getAudioMediaCountForThread(threadId)
    val all = media.getAllMediaCountForThread(threadId)
    val report = "MEDIA DIAG\n" + counts
    org.junit.Assert.assertEquals("the picture written into the thread is not in the Media tab\n" + report, 1, gallery)
    org.junit.Assert.assertEquals("the voice note written into the thread is not in the Audio tab\n" + report, 1, audio)
    org.junit.Assert.assertTrue("the All tab is not the union of what the thread holds (all=$all)\n" + report, all >= 2)
  }
}
