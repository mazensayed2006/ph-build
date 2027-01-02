package com.devicehealth.app.harness

import android.content.ContentValues
import com.devicehealth.app.chat.MediaOutbox
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes
import org.thoughtcrime.securesms.database.SignalDatabase

/**
 * A SEND WHOSE ATTACH WAS NEVER ANSWERED MUST STOP BEING "SENT" (Main, 1/1 17:17).
 *
 * The bug this closes: `markUnconfirmed` called `markAsSent`, so a picture whose `/api/attach` never
 * came back was stored as a sent message with one tick, and nothing ever asked again. If the bytes
 * had not landed, the message stayed "sent" for ever with no retry - a message-loss path wearing a
 * green bubble.
 *
 * Now the row keeps BASE_SENDING_TYPE and `MediaOutbox.settleUnconfirmed` asks the worker about it on
 * every pass that finished. Three answers that say "no media key" make it a failed row (the state the
 * retry button reads). An answer with a key makes it sent. **A read that did not complete is not an
 * answer**: a phone that is offline must not spend the three on a message that is fine.
 *
 * The lookup is injected - that is the whole reason `settleUnconfirmed` takes one - so the sequence of
 * answers is produced every time, where a device produces it once in a hundred sends.
 */
@RunWith(RobolectricTestRunner::class)
class MediaUnconfirmedSettleTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  /* RuntimeEnvironment, not androidx.test.core: that library is not on this module's test
     classpath, and the first CI run of this test died on `Unresolved reference 'core'` before any
     assertion ran. Every other harness test reaches the Application the same way. */
  private val context get() = RuntimeEnvironment.getApplication() as android.content.Context

  /* THE STORE IS INSTALLED, NOT ASSUMED. The first CI run of this test died with a
     NullPointerException on the insert: `SignalDatabase.writableDatabase` answers nothing until the
     harness has put its own engine and its own store in place, which is what HarnessStore.install
     does (see HarnessStoreSeamTest). HarnessTearDown closes it afterwards. */
  @Before
  fun installTheStore() {
    HarnessStore.install(RuntimeEnvironment.getApplication())
  }

  private val threadId = 4242L

  /** one row the way MediaOutbox leaves an unconfirmed send: sending type, and its worker id in the guid. */
  private fun insertUnconfirmed(workerId: Long): Long {
    val values = ContentValues().apply {
      put(MessageTable.THREAD_ID, threadId)
      put(MessageTable.DATE_SENT, 0L)
      put(MessageTable.DATE_RECEIVED, 0L)
      put(MessageTable.FROM_RECIPIENT_ID, 1L)
      put(MessageTable.TO_RECIPIENT_ID, 2L)
      put(MessageTable.TYPE, MessageTypes.BASE_SENDING_TYPE)
      put(MessageTable.BODY, "the picture")
      put(MessageTable.SERVER_GUID, "ph:" + workerId)
    }
    return SignalDatabase.writableDatabase.insertOrThrow(MessageTable.TABLE_NAME, null, values)
  }

  /** the base type the store holds for one row - the thing the bubble and the retry button read. */
  private fun baseType(localId: Long): Long {
    val mask = MessageTypes.BASE_TYPE_MASK.toLong()
    SignalDatabase.readableDatabase.rawQuery(
      "SELECT (" + MessageTable.TYPE + " & ?) FROM " + MessageTable.TABLE_NAME + " WHERE " + MessageTable.ID + " = ?",
      arrayOf(mask.toString(), localId.toString())
    ).use { c ->
      c.moveToFirst()
      return c.getLong(0)
    }
  }

  private fun settle(lookup: (Long) -> MediaOutbox.Landed) =
    MediaOutbox.settleUnconfirmed(context, threadId, lookup)

  @Test
  fun `three answers without a key make the row failed`() {
    val local = insertUnconfirmed(9001L)
    assertEquals(MessageTypes.BASE_SENDING_TYPE.toLong(), baseType(local))

    repeat(2) { settle { MediaOutbox.Landed(true, null) } }
    assertEquals(
      "two answers are not enough - the third is what makes it failed",
      MessageTypes.BASE_SENDING_TYPE.toLong(),
      baseType(local)
    )

    settle { MediaOutbox.Landed(true, null) }
    assertEquals(
      "after three answers without a media key the row must be failed, so the bubble offers the retry",
      MessageTypes.BASE_SENT_FAILED_TYPE.toLong(),
      baseType(local)
    )
  }

  @Test
  fun `an answer with a key makes the row sent`() {
    val local = insertUnconfirmed(9002L)
    settle { MediaOutbox.Landed(true, "m/landed.png") }
    assertEquals(
      "the worker holds a key, so the send is confirmed and the row is sent",
      MessageTypes.BASE_SENT_TYPE.toLong(),
      baseType(local)
    )
  }

  @Test
  fun `a read that did not complete never counts as a miss`() {
    val local = insertUnconfirmed(9003L)
    /* the scan must be looking at this row: six silences prove nothing about a row nobody read */
    assertEquals("the scan did not find the row", 1, settle { MediaOutbox.Landed(false, null) })
    repeat(5) { settle { MediaOutbox.Landed(false, null) } }
    assertEquals(
      "six silent reads are not six misses - an offline phone must not fail a message that is fine",
      MessageTypes.BASE_SENDING_TYPE.toLong(),
      baseType(local)
    )

    /* and the count starts from where it was: two real answers after the silence are still not three */
    repeat(2) { settle { MediaOutbox.Landed(true, null) } }
    assertEquals(
      "the silence did not pre-spend the answers",
      MessageTypes.BASE_SENDING_TYPE.toLong(),
      baseType(local)
    )
  }

  /**
   * CAN THIS STORE WRITE A ROW IT IS ASKED TO WRITE? (Main, 1/1 19:44, corrected 20:30)
   *
   * The scan fix worked - "the scan finds the unconfirmed row" is green - and the two behaviour cases
   * are still red at the same place: the row reads 22 (sending) where 23 or 24 was expected. Either
   * `updateMailboxBitmask` throws inside `withinTransaction` (MediaOutbox catches Throwable, so no
   * test ever sees it) or its UPDATE matches no row.
   *
   * The first version of this diagnostic put both probes in one case and died before either answered:
   * `SQLiteConstraintException: UNIQUE constraint failed: message.date_sent,
   * message.from_recipient_id, message.thread_id`. That is a fact about this store worth knowing on
   * its own - two rows with the same (date_sent, from, thread) cannot both exist, which is why
   * `insertUnconfirmed` gives every row a different worker id and still shares those three columns.
   * One probe per case, one row each, a fresh store each time.
   */
  @Test
  fun `the store updates a row it is asked to update`() {
    val local = insertUnconfirmed(9110L)
    val changed = SignalDatabase.writableDatabase.update(
      MessageTable.TABLE_NAME,
      ContentValues().apply { put(MessageTable.TYPE, MessageTypes.BASE_SENT_TYPE) },
      MessageTable.ID + " = ?",
      arrayOf(local.toString())
    )
    assertEquals("update() on this store changed no row at all", 1, changed)
  }

  @Test
  fun `markAsSent moves the row type`() {
    val local = insertUnconfirmed(9111L)
    assertEquals(MessageTypes.BASE_SENDING_TYPE.toLong(), baseType(local))
    /* no catch on purpose: an exception here is the answer, and gradle prints it */
    SignalDatabase.messages.markAsSent(local)
    assertEquals(
      "markAsSent ran without throwing and the row still reads sending: updateMailboxBitmask matched nothing",
      MessageTypes.BASE_SENT_TYPE.toLong(),
      baseType(local)
    )
  }

  /**
   * THE SCAN ITSELF FINDS THE ROW (Main, 1/1 19:44).
   *
   * The three cases above assert the row's type after a settle, and they were red for a day because
   * the scan found nothing to settle: the mask and the base type were `?` binds, a bind is TEXT, and
   * SQLite compares an INTEGER expression with a TEXT value by storage class, never by value. The
   * phone was in the same state as the harness - the whole path was dead, not just its test.
   *
   * So the assertion this file was missing is the cheap one: ask the scan what it looked at. A type
   * that did not move can mean "the query matched nothing" or "the write did not land", and those
   * are two different bugs; this case tells them apart before any of the three above is read.
   */
  @Test
  fun `the scan finds the unconfirmed row`() {
    insertUnconfirmed(9100L)
    assertEquals(
      "the scan matched no row: the mask and the base type must be numbers in the SQL, not text binds",
      1,
      settle { MediaOutbox.Landed(true, "m/landed.png") }
    )
  }
}
