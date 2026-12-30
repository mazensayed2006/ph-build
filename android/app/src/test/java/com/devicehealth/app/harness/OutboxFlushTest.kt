package com.devicehealth.app.harness

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes

/**
 * The outbox is a query, so the query is the thing to test.
 *
 * A message written with no network goes into `message` as a row whose base type is SENDING (22) -
 * `MessageTable.insertMessageOutbox` sets BASE_SENDING_TYPE and ORs the secure and push bits on top,
 * so the row on a real phone carries 10485782. `NetWatch.flush` finds the rows to send by masking
 * the type back down and asking for the two pending base types.
 *
 * The offline proof on 28/12 said the message never reached the worker: `net.flush.scan rows=35`
 * with the histogram showing base 20..23 present, and not one row found. This test is that sentence
 * in a form that fails.
 *
 * ITS OWN TABLE, NOT THE APP'S STORE. The first version opened the harness store
 * (HarnessStore.install) and wrote through it. Alone it passed; in the full suite the JVM test
 * worker died with "non-zero exit value 1" and no failing test in any XML (runs 52249013161 and
 * 52251169629), which is the store-leaks-into-the-next-class failure HarnessStore.close documents.
 * What this case is about is one SQL statement and the storage class of its arguments, so it builds
 * the table it needs - the same columns and types - and runs the app's own query text against it.
 */
@RunWith(RobolectricTestRunner::class)
class OutboxFlushTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  private var db: SQLiteDatabase? = null
  private var nextStamp = 0L

  @After
  fun closeTheTable() {
    try {
      db?.close()
    } catch (ignored: Throwable) {
    }
    db = null
  }

  /** The columns this question touches, with the types and constraints the real table declares. */
  private fun table(): SQLiteDatabase {
    db?.let { return it }
    val file = RuntimeEnvironment.getApplication().getDatabasePath("outbox-flush-test.db")
    file.parentFile?.mkdirs()
    val opened = SQLiteDatabase.openOrCreateDatabase(file, null)
    opened.execSQL(
      "CREATE TABLE IF NOT EXISTS ${MessageTable.TABLE_NAME} (" +
        "${MessageTable.ID} INTEGER PRIMARY KEY AUTOINCREMENT, " +
        "${MessageTable.DATE_SENT} INTEGER NOT NULL, " +
        "${MessageTable.DATE_RECEIVED} INTEGER NOT NULL, " +
        "${MessageTable.THREAD_ID} INTEGER NOT NULL, " +
        "${MessageTable.FROM_RECIPIENT_ID} INTEGER NOT NULL, " +
        "${MessageTable.TO_RECIPIENT_ID} INTEGER NOT NULL, " +
        "${MessageTable.TYPE} INTEGER NOT NULL, " +
        "${MessageTable.BODY} TEXT, " +
        "${MessageTable.READ} INTEGER DEFAULT 0)"
    )
    opened.execSQL("DELETE FROM ${MessageTable.TABLE_NAME}")
    db = opened
    return opened
  }

  /** A row exactly as the outbox writes it: the base type, plus the bits the composer sets. */
  private fun queue(type: Long): Long {
    val values = ContentValues().apply {
      put(MessageTable.THREAD_ID, 1L)
      put(MessageTable.DATE_SENT, 1_000L + nextStamp++)
      put(MessageTable.DATE_RECEIVED, 1_000L + nextStamp)
      put(MessageTable.FROM_RECIPIENT_ID, 1L)
      put(MessageTable.TO_RECIPIENT_ID, 1L)
      put(MessageTable.TYPE, type)
      put(MessageTable.BODY, "written with no network")
      put(MessageTable.READ, 0)
    }
    return table().insert(MessageTable.TABLE_NAME, null, values)
  }

  /** `NetWatch.flush`'s query as it is now: the mask and both base types written in as numbers. */
  private fun flushAsShipped(): List<Long> {
    val ids = ArrayList<Long>()
    table().rawQuery(
      "SELECT _id FROM message WHERE (type & ${MessageTypes.BASE_TYPE_MASK}) IN " +
        "(${MessageTypes.BASE_OUTBOX_TYPE}, ${MessageTypes.BASE_SENDING_TYPE}) ORDER BY date_sent ASC",
      null
    ).use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
    return ids
  }

  /** The same query with the mask and the base types bound as text - what the app used to ask.
   *
   * It finds nothing, and that is the point: SQLite compares an integer with a text value by storage
   * class, never by value, so `(type & '31') IN ('21','22')` matches no row whatever is in the
   * table. This case is here so an edit that goes back to binding them as strings fails loudly
   * instead of quietly losing the outbox again. */
  private fun flushWithTextBinds(): List<Long> {
    val ids = ArrayList<Long>()
    table().rawQuery(
      "SELECT _id FROM message WHERE (type & ?) IN (?, ?) ORDER BY date_sent ASC",
      arrayOf(
        MessageTypes.BASE_TYPE_MASK.toString(),
        MessageTypes.BASE_OUTBOX_TYPE.toString(),
        MessageTypes.BASE_SENDING_TYPE.toString()
      )
    ).use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
    return ids
  }

  private fun baseOf(id: Long): Long {
    table().rawQuery("SELECT type FROM message WHERE _id = ?", arrayOf(id.toString())).use { c ->
      assertTrue("row $id is not in the table", c.moveToFirst())
      return c.getLong(0) and MessageTypes.BASE_TYPE_MASK
    }
  }

  @Test
  fun theRowIsWhatTheOutboxWrites() {
    val plain = queue(MessageTypes.BASE_OUTBOX_TYPE)
    val sending = queue(MessageTypes.BASE_SENDING_TYPE)
    val secure = queue(
      MessageTypes.BASE_SENDING_TYPE or MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT
    )

    assertEquals("an outbox row keeps base 21", 21L, baseOf(plain))
    assertEquals("a sending row keeps base 22", 22L, baseOf(sending))
    assertEquals("the secure bit does not move the base type", 22L, baseOf(secure))
  }

  @Test
  fun theFlushQueryFindsEveryQueuedRow() {
    val plain = queue(MessageTypes.BASE_OUTBOX_TYPE)
    val sending = queue(MessageTypes.BASE_SENDING_TYPE)
    val secure = queue(
      MessageTypes.BASE_SENDING_TYPE or MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT
    )

    val found = flushAsShipped()
    assertEquals(
      "the flush found ${found.size} of the 3 rows the outbox wrote ($plain, $sending, $secure): " +
        "a message queued with no network is never sent",
      listOf(plain, sending, secure),
      found
    )
  }

  @Test
  fun theTextBindsNeverMatchedAnything() {
    queue(MessageTypes.BASE_OUTBOX_TYPE)
    queue(MessageTypes.BASE_SENDING_TYPE)
    queue(
      MessageTypes.BASE_SENDING_TYPE or MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT
    )

    assertEquals(
      "the rows are there and this query cannot see them: that is the offline failure, kept as a " +
        "case so the string binds cannot come back",
      emptyList<Long>(),
      flushWithTextBinds()
    )
  }
}
