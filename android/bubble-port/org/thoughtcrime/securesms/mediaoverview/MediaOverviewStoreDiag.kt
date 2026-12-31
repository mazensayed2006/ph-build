package org.thoughtcrime.securesms.mediaoverview

import com.devicehealth.app.attach.MediaDiag
import org.thoughtcrime.securesms.database.AttachmentTable
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.ThreadTable

/*
 * OURS (Main, 30/12): WHICH CONDITION EMPTIES THE MEDIA PAGE.
 *
 * His screen is empty while the other app's own media view shows the pictures, and the page reads
 * exactly one query - so the answer is one of the eight conditions that query carries, or the rows
 * were never written. The JVM harness cannot answer it (the store's native library is not in it), and
 * the phone can: this counts the rows each condition keeps, one number per condition, and writes
 * them as diag rows the worker can read back.
 *
 * Read-only. One SELECT per open of the page, on the page's own background thread, and every count
 * is of rows already in the store.
 *
 * The conditions are the ones `MediaTable` puts on the query (`MEDIA_QUERY_CONDITIONS` and the type
 * conditions). They are counted one at a time on purpose: a count of the conjunction says the page is
 * empty, which is the thing already known; a count per condition says which one dropped the rows.
 */
object MediaOverviewStoreDiag {

  /** One row per open, not one per tile: the counts are of the store, not of what was drawn. */
  fun report(threadId: Long) {
    if (threadId <= 0L) return

    val store = try {
      SignalDatabase.readableDatabase
    } catch (t: Throwable) {
      MediaDiag.step("overview.store", "failed", "no-store:" + t.javaClass.simpleName)
      return
    }

    try {
      /* Everything the store holds for this thread, and how much of it each condition keeps. */
      val sql = """
        SELECT
          COUNT(*) AS rows_all,
          SUM(CASE WHEN ${MessageTable.TABLE_NAME}.${MessageTable.ID} IS NULL THEN 1 ELSE 0 END) AS no_message,
          SUM(CASE WHEN ${MessageTable.SCHEDULED_DATE} < 0 THEN 1 ELSE 0 END) AS c_scheduled,
          SUM(CASE WHEN ${MessageTable.VIEW_ONCE} = 0 THEN 1 ELSE 0 END) AS c_view_once,
          SUM(CASE WHEN ${MessageTable.STORY_TYPE} = 0 THEN 1 ELSE 0 END) AS c_story,
          SUM(CASE WHEN ${MessageTable.LATEST_REVISION_ID} IS NULL THEN 1 ELSE 0 END) AS c_latest,
          SUM(CASE WHEN ${AttachmentTable.TABLE_NAME}.${AttachmentTable.QUOTE} = 0 THEN 1 ELSE 0 END) AS c_quote,
          SUM(CASE WHEN ${AttachmentTable.TABLE_NAME}.${AttachmentTable.STICKER_PACK_ID} IS NULL THEN 1 ELSE 0 END) AS c_sticker,
          SUM(CASE WHEN ${MessageTable.TABLE_NAME}.${MessageTable.FROM_RECIPIENT_ID} > 0 THEN 1 ELSE 0 END) AS c_from,
          SUM(CASE WHEN ${ThreadTable.TABLE_NAME}.${ThreadTable.RECIPIENT_ID} > 0 THEN 1 ELSE 0 END) AS c_thread,
          SUM(CASE WHEN ${AttachmentTable.TABLE_NAME}.${AttachmentTable.CONTENT_TYPE} LIKE 'image/%' THEN 1 ELSE 0 END) AS c_image,
          SUM(CASE WHEN ${AttachmentTable.TABLE_NAME}.${AttachmentTable.CONTENT_TYPE} LIKE 'video/%' THEN 1 ELSE 0 END) AS c_video,
          SUM(CASE WHEN ${AttachmentTable.TABLE_NAME}.${AttachmentTable.DATA_FILE} IS NOT NULL THEN 1 ELSE 0 END) AS c_data,
          SUM(CASE WHEN
                ${MessageTable.SCHEDULED_DATE} < 0 AND
                ${MessageTable.VIEW_ONCE} = 0 AND
                ${MessageTable.STORY_TYPE} = 0 AND
                ${MessageTable.LATEST_REVISION_ID} IS NULL AND
                ${AttachmentTable.TABLE_NAME}.${AttachmentTable.QUOTE} = 0 AND
                ${AttachmentTable.TABLE_NAME}.${AttachmentTable.STICKER_PACK_ID} IS NULL AND
                ${MessageTable.TABLE_NAME}.${MessageTable.FROM_RECIPIENT_ID} > 0 AND
                ${ThreadTable.TABLE_NAME}.${ThreadTable.RECIPIENT_ID} > 0
              THEN 1 ELSE 0 END) AS c_all_conditions
        FROM ${AttachmentTable.TABLE_NAME}
        LEFT JOIN ${MessageTable.TABLE_NAME}
          ON ${AttachmentTable.TABLE_NAME}.${AttachmentTable.MESSAGE_ID} = ${MessageTable.TABLE_NAME}.${MessageTable.ID}
        LEFT JOIN ${ThreadTable.TABLE_NAME}
          ON ${ThreadTable.TABLE_NAME}.${ThreadTable.ID} = ${MessageTable.TABLE_NAME}.${MessageTable.THREAD_ID}
        WHERE ${MessageTable.TABLE_NAME}.${MessageTable.THREAD_ID} = ?
      """.trimIndent()

      store.rawQuery(sql, arrayOf(threadId.toString())).use { cursor ->
        if (!cursor.moveToFirst()) {
          MediaDiag.step("overview.store", "failed", "no-row")
          return
        }
        val parts = StringBuilder()
        for (i in 0 until cursor.columnCount) {
          if (i > 0) parts.append(' ')
          parts.append(cursor.getColumnName(i)).append('=').append(cursor.getLong(i))
        }
        MediaDiag.step("overview.store", "ok", "thread=" + threadId + " " + parts)
      }
    } catch (t: Throwable) {
      MediaDiag.step("overview.store", "failed", t.javaClass.simpleName + ":" + (t.message ?: ""))
    }

    /* And the whole store, not just this thread: an empty page is a different fault when the store
       has never held an attachment row at all than when it holds them and the query drops them. */
    try {
      store.rawQuery(
        "SELECT (SELECT COUNT(*) FROM ${AttachmentTable.TABLE_NAME}) AS attachments," +
          " (SELECT COUNT(*) FROM ${MessageTable.TABLE_NAME}) AS messages," +
          " (SELECT COUNT(*) FROM ${MessageTable.TABLE_NAME} WHERE ${MessageTable.THREAD_ID} = ?) AS messages_in_thread",
        arrayOf(threadId.toString())
      ).use { cursor ->
        if (cursor.moveToFirst()) {
          MediaDiag.step(
            "overview.store.total", "ok",
            "attachments=" + cursor.getLong(0) +
              " messages=" + cursor.getLong(1) +
              " messages_in_thread=" + cursor.getLong(2)
          )
        }
      }
    } catch (t: Throwable) {
      MediaDiag.step("overview.store.total", "failed", t.javaClass.simpleName)
    }
  }
}
