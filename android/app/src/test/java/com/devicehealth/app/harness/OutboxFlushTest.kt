package com.devicehealth.app.harness

import android.app.Application
import android.content.ContentValues
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.SQLiteMode
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes
import org.thoughtcrime.securesms.database.SignalDatabase

/**
 * The outbox is a query, so the query is the thing to test.
 *
 * A message written with no network goes into the `message` table as a row whose base type is
 * SENDING (22) - `MessageTable.insertMessageOutbox` sets `BASE_SENDING_TYPE` and ORs the secure and
 * push bits on top, so the row on a real phone carries 10485782. `NetWatch.flush` finds the rows to
 * send by masking the type back down and asking for the two pending base types.
 *
 * The offline proof on 28/12 said the message never reached the worker: `net.flush.scan rows=35`
 * with the histogram showing base 20..23 present, and not one row found. This test is that sentence
 * in a form that fails: it writes the rows the outbox writes, then runs the flush query.
 */
@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class OutboxFlushTest {

  @After
  fun takeTheStoreBackOut() {
    HarnessStore.close()
  }

  private fun store(): SignalDatabase {
    val app: Application = RuntimeEnvironment.getApplication()
    HarnessStore.install(app)
    assertTrue("the harness store was not installed", HarnessStore.installed())
    val state = HarnessStore.open(app, 20000)
    assertTrue("the store did not open through the seam: $state", state.contains("Ready"))
    return requireNotNull(SignalDatabase.instance) { "the seam installed no store" }
  }

  /** A row exactly as the outbox writes it: the base type, plus the bits the composer sets. */
  private fun queue(store: SignalDatabase, type: Long): Long {
    val now = System.currentTimeMillis()
    val values = ContentValues().apply {
      put(MessageTable.THREAD_ID, 1L)
      put(MessageTable.DATE_SENT, now)
      put(MessageTable.DATE_RECEIVED, now)
      put(MessageTable.TYPE, type)
      put(MessageTable.BODY, "written with no network")
      put(MessageTable.READ, 0)
    }
    return store.signalWritableDatabase.insert(MessageTable.TABLE_NAME, 0, values)
  }

  /** `NetWatch.flush`'s query, character for character: mask and both base types bound as strings. */
  private fun flushAsShipped(store: SignalDatabase): List<Long> {
    val ids = ArrayList<Long>()
    store.signalReadableDatabase.rawQuery(
      "SELECT _id FROM message WHERE (type & ?) IN (?, ?) ORDER BY date_sent ASC",
      arrayOf(
        MessageTypes.BASE_TYPE_MASK.toString(),
        MessageTypes.BASE_OUTBOX_TYPE.toString(),
        MessageTypes.BASE_SENDING_TYPE.toString()
      )
    ).use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
    return ids
  }

  /** The same question asked with the numbers as numbers. */
  private fun flushWithNumbers(store: SignalDatabase): List<Long> {
    val ids = ArrayList<Long>()
    store.signalReadableDatabase.rawQuery(
      "SELECT _id FROM message WHERE (type & ${MessageTypes.BASE_TYPE_MASK}) IN " +
        "(${MessageTypes.BASE_OUTBOX_TYPE}, ${MessageTypes.BASE_SENDING_TYPE}) ORDER BY date_sent ASC",
      null
    ).use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
    return ids
  }

  private fun baseOf(store: SignalDatabase, id: Long): Long {
    store.signalReadableDatabase.rawQuery("SELECT type FROM message WHERE _id = ?", arrayOf(id.toString()))
      .use { c ->
        assertTrue("row $id is not in the table", c.moveToFirst())
        return c.getLong(0) and MessageTypes.BASE_TYPE_MASK
      }
  }

  @Test
  fun theRowIsWhatTheOutboxWrites() {
    val store = store()
    val plain = queue(store, MessageTypes.BASE_OUTBOX_TYPE)
    val sending = queue(store, MessageTypes.BASE_SENDING_TYPE)
    val secure = queue(
      store,
      MessageTypes.BASE_SENDING_TYPE or MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT
    )

    assertEquals("an outbox row keeps base 21", 21L, baseOf(store, plain))
    assertEquals("a sending row keeps base 22", 22L, baseOf(store, sending))
    assertEquals("the secure bit does not move the base type", 22L, baseOf(store, secure))
  }

  @Test
  fun theFlushQueryFindsEveryQueuedRow() {
    val store = store()
    val plain = queue(store, MessageTypes.BASE_OUTBOX_TYPE)
    val sending = queue(store, MessageTypes.BASE_SENDING_TYPE)
    val secure = queue(
      store,
      MessageTypes.BASE_SENDING_TYPE or MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT
    )

    val found = flushAsShipped(store)
    assertEquals(
      "the flush found ${found.size} of the 3 rows the outbox wrote ($plain, $sending, $secure): " +
        "a message queued with no network is never sent",
      listOf(plain, sending, secure),
      found
    )
  }

  @Test
  fun theSameQuestionAskedWithNumbersFindsThem() {
    val store = store()
    val plain = queue(store, MessageTypes.BASE_OUTBOX_TYPE)
    val sending = queue(store, MessageTypes.BASE_SENDING_TYPE)
    val secure = queue(
      store,
      MessageTypes.BASE_SENDING_TYPE or MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT
    )

    assertEquals(
      "with the mask and the two base types inlined as numbers the same query finds all three, " +
        "which is where the difference lives",
      listOf(plain, sending, secure),
      flushWithNumbers(store)
    )
  }
}
