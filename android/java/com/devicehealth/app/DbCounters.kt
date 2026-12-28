package com.devicehealth.app

import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.AttachmentTable

/*
 * OURS. The duplicate-row counters, written where the phone can read them.
 *
 * The gate used to pull `signal.db` and open it with plain sqlite - which answered "file is not a
 * database", because the phone's database is encrypted. So the two numbers that matter for the
 * repeated tiles ("how many messages hold more than one attachment row", "how many files sit under
 * more than one message") were never measured at all, on any run.
 *
 * The app can read its own database, so it writes the counts into the trace, where the gate already
 * looks. One line per call, cheap: two aggregate queries over the attachment table, run off the main
 * thread by the caller. `db.attach` is the line the gate reads.
 */
object DbCounters {

  /** Writes `db.attach messages=<n> rows=<n> dup-messages=<n> dup-rows=<n> shared-files=<n> when=<why>`. */
  @JvmStatic
  fun mark(why: String) {
    try {
      val db = SignalDatabase.readableDatabase
      val rows = longOf(db, "SELECT COUNT(*) FROM ${AttachmentTable.TABLE_NAME}")
      val messages = longOf(
        db,
        "SELECT COUNT(DISTINCT ${AttachmentTable.MESSAGE_ID}) FROM ${AttachmentTable.TABLE_NAME}"
      )
      /* messages carrying more than one attachment row: the shape of the duplicate-tile defect */
      val dupMessages = longOf(
        db,
        "SELECT COUNT(*) FROM (SELECT ${AttachmentTable.MESSAGE_ID} FROM ${AttachmentTable.TABLE_NAME} " +
          "GROUP BY ${AttachmentTable.MESSAGE_ID} HAVING COUNT(*) > 1)"
      )
      val dupRows = longOf(
        db,
        "SELECT COALESCE(SUM(n), 0) FROM (SELECT COUNT(*) AS n FROM ${AttachmentTable.TABLE_NAME} " +
          "GROUP BY ${AttachmentTable.MESSAGE_ID} HAVING COUNT(*) > 1)"
      )
      /* one file referenced by more than one message: the write path that leaves extra rows */
      val sharedFiles = longOf(
        db,
        "SELECT COUNT(*) FROM (SELECT ${AttachmentTable.ATTACHMENT_UUID} FROM ${AttachmentTable.TABLE_NAME} " +
          "WHERE ${AttachmentTable.ATTACHMENT_UUID} IS NOT NULL " +
          "GROUP BY ${AttachmentTable.ATTACHMENT_UUID} HAVING COUNT(DISTINCT ${AttachmentTable.MESSAGE_ID}) > 1)"
      )
      Trace.mark(
        "db.attach messages=$messages rows=$rows dup-messages=$dupMessages dup-rows=$dupRows " +
          "shared-files=$sharedFiles when=$why"
      )
    } catch (t: Throwable) {
      /* a counter that cannot be read must never break the screen it was asked for */
      Trace.mark("db.attach.failed " + t.javaClass.simpleName)
    }
  }

  private fun longOf(db: org.thoughtcrime.securesms.database.SQLiteDatabase, sql: String): Long =
    try {
      db.rawQuery(sql, null).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
    } catch (t: Throwable) {
      0L
    }
}
