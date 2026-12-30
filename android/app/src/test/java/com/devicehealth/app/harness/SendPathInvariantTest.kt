package com.devicehealth.app.harness

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import com.devicehealth.app.chat.BodySeal
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes
import java.io.File

/**
 * OURS. THE ROW THAT HAS NO SEALED BODY IS NEVER SENDABLE.
 *
 * The send path writes the row first and seals after it (`TextSendBridge.kt:165-190`), because the
 * body is bound to the row's own client id and that id does not exist until the row does. The price
 * of that ordering is a state that could not exist before: a row in the outbox whose seal came back
 * `NoKey`, so the words are in the thread and there is nothing to put on the wire. Three things have
 * to be true of it, and this is the file that says so:
 *
 *   1. a seal that cannot happen produces no body at all - not an empty one, not the words;
 *   2. the branch that hits it asks for a warm, so the next pass has a key to seal with;
 *   3. such a row is not in the set the flush selects - a row marked failed is not an outbox row.
 *
 * THE GAP, SAID HERE RATHER THAN LEFT TO BE FOUND: the step from "selected by the flush" to
 * "posted" runs through `SignalDatabase` (`insertMessageOutbox`, `markAsSentFailed`, `markAsSent`),
 * and this harness cannot hold that store - see `OutboxFlushTest`'s header and runs 52249013161 /
 * 52251169629, where opening it killed the test worker. So the POST count cannot be asserted from a
 * unit test, and it belongs to the device pass: a message typed while the key is cold appears at
 * once, the composer does not wait, and the row leaves the outbox inside the warm window.
 *
 * The cipher is installed through `BodySeal.testCipher` because the identity blob is wrapped with an
 * AndroidKeyStore key and this harness has no phone keystore (probe run 52554893318: `ek.save=false
 * ek.state=0 identity.pub.len=0`). The transport itself does work here - the same run drove the
 * app's own `HttpWorkerApi` against a server on 127.0.0.1 and it answered `GET /api/keys`.
 */
@RunWith(RobolectricTestRunner::class)
class SendPathInvariantTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

    private val app: Context get() = RuntimeEnvironment.getApplication()
    private var db: SQLiteDatabase? = null
    private var stamp = 0L

    @After
    fun clearHooks() {
        BodySeal.testCipher = null
        BodySeal.testReader = null
        try {
            db?.close()
        } catch (ignored: Throwable) {
        }
        db = null
    }

    /**
     * Before anything else: the app must resolve its worker to loopback, or this class does not run.
     *
     * One test here calls the real seal path with the hook unset, and that path warms the key, which
     * fetches the peer key through `HttpWorkerApi.forApp` - whose address is
     * `PrefsTokenStore.baseUrl() ?: FALLBACK_BASE_URL`, the production origin. That is how 47 rows
     * were written into his error feed from a device called `robolectric` on 29/12 between 18:59 and
     * 19:07. This line is what makes that impossible rather than unlikely.
     */
    @Before
    fun onlyLoopback() {
        LoopbackOnly.install(app)
    }

    // ---------------------------------------------------------------------------------------------
    // 1. no body, ever, from a seal that could not happen
    // ---------------------------------------------------------------------------------------------

    @Test
    fun aSealWithNoKeyProducesNoBody() {
        BodySeal.testCipher = { _, _ -> BodySeal.Sealed.NoKey }

        assertTrue(
            "the seal reports NoKey rather than a body",
            BodySeal.sealChecked(app, "the words he typed", "row:7") is BodySeal.Sealed.NoKey
        )
        assertNull(
            "and the value that goes on the wire is null, not the words and not an empty string",
            BodySeal.seal(app, "the words he typed", "row:7")
        )
    }

    @Test
    fun aSealWithAChangedKeyProducesNoBody() {
        BodySeal.testCipher = { _, _ -> BodySeal.Sealed.KeyChanged }

        assertTrue(
            "a key nobody accepted is its own answer, not a body",
            BodySeal.sealChecked(app, "the words he typed", "row:7") is BodySeal.Sealed.KeyChanged
        )
        assertNull(BodySeal.seal(app, "the words he typed", "row:7"))
    }

    /** What the seal was handed is the row: the body is bound to the message, not to the pair. */
    @Test
    fun aSealIsHandedTheRowsClientId() {
        val handed = ArrayList<String?>()
        BodySeal.testCipher = { _, clientId ->
            handed.add(clientId)
            BodySeal.Sealed.Ok("sealed")
        }

        BodySeal.seal(app, "the words he typed", "row:7")
        assertEquals("the seal saw the row's client id", listOf<String?>("row:7"), handed)
    }

    /** With nobody setting the hook, the file takes the path it always took. */
    @Test
    fun theHookIsNotConsultedWhenNobodySetsIt() {
        BodySeal.testCipher = null

        /* No identity in this harness, so the real seal answers NoKey - the point is that it answers
           at all: a null hook must not throw, must not skip the branch, and must not produce a body. */
        val answer = BodySeal.sealChecked(app, "the words he typed", "row:7")
        assertTrue(
            "with the hook unset the real path runs and answers NoKey here, where there is no identity",
            answer is BodySeal.Sealed.NoKey
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 2. the NoKey branch asks for the warm
    // ---------------------------------------------------------------------------------------------

    /**
     * A source assertion, and it is one on purpose.
     *
     * `warm()` has no seam: what it does is start a background fetch and ask the retry pass, and
     * there is no observable value a test can read without the store. Rather than pretend, this
     * reads the file and requires that the branch which returns `NoKey` from a missing cipher calls
     * `warm(app)` before it returns - the thing that turns "waiting" back into "sent" without him
     * closing and reopening the chat. If someone deletes that call, this fails.
     */
    @Test
    fun theNoKeyBranchAsksForTheWarm() {
        val source = bodySealSource().readText()
        val noKeyBranch = source.substringAfter("val c = cipher(app, allowFetch = false) ?: run {")
            .substringBefore("return Sealed.NoKey")
        assertTrue(
            "the missing-cipher branch calls warm(app) before it answers NoKey; the branch reads:\n" +
                noKeyBranch,
            noKeyBranch.contains("warm(app)")
        )
    }

    private fun bodySealSource(): File = sourceFile("java/com/devicehealth/app/chat/BodySeal.kt")

    /**
     * Gradle runs this test with its working directory at `android/app`, and the sources are one
     * level up at `android/java` - so a fixed list of guesses is the wrong shape. Walk up from the
     * working directory and take the first place the file actually is; the run that named this
     * (`SendPathInvariantTest.kt:152`) tried three guesses and none of them was `../java/...`.
     */
    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val tried = ArrayList<String>()
        var hops = 0
        while (dir != null && hops < 8) {
            for (candidate in listOf(File(dir, relative), File(dir, "android/$relative"))) {
                tried.add(candidate.path)
                if (candidate.isFile) return candidate
            }
            dir = dir.parentFile
            hops++
        }
        throw AssertionError("$relative was not found; tried $tried")
    }

    // ---------------------------------------------------------------------------------------------
    // 3. a row with no sealed body is not in the set the flush selects
    // ---------------------------------------------------------------------------------------------

    /**
     * The flush's own selection, run against a table built to the real schema.
     *
     * The query text is `NetWatch.kt:265-272` word for word, with the same mask and the same two base
     * types. The row that went to `NoKey` is marked failed (`BASE_SENT_FAILED_TYPE`, 24) by
     * `TextSendBridge.send` before it returns, and this is the assertion that such a row is not
     * picked up: the flush looks for 21 and 22, so a failed row is invisible to it.
     */
    @Test
    fun aRowWithNoSealedBodyIsNotSelectedByTheFlush() {
        val table = table()
        val waiting = queue(table, MessageTypes.BASE_SENDING_TYPE)
        val failed = queue(table, MessageTypes.BASE_SENT_FAILED_TYPE)

        val selected = select(table)
        assertEquals("only the row that can be sealed is selected", listOf(waiting), selected)
        assertTrue("the failed row is not in the selection", !selected.contains(failed))

        /* AND THE PRODUCTION QUERY IS THE ONE THIS TEST COPIED. Without this the test would pin a
           sentence to itself: the query above is a copy, so widening NetWatch.flush to include the
           failed base type would leave this green while the app sent rows that have nothing to put
           on the wire. Read from the file, the same way the warm assertion is. */
        val flush = sourceFile("java/com/devicehealth/app/net/NetWatch.kt").readText()
        val where = flush.substringAfter("FROM \$table m WHERE").substringBefore("ORDER BY")
        assertTrue(
            "the flush selects the outbox and sending bases and nothing else; it reads:\n$where",
            where.contains("(m.\$type & \$mask) IN (\$outbox, \$sending)")
        )
        assertTrue(
            "and the failed base type is not in that list",
            !where.contains("FAILED")
        )
    }

    private fun table(): SQLiteDatabase {
        db?.let { return it }
        val file = app.getDatabasePath("send-path-invariant-test.db")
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

    private fun queue(table: SQLiteDatabase, type: Long): Long {
        val values = ContentValues().apply {
            put(MessageTable.THREAD_ID, 1L)
            put(MessageTable.DATE_SENT, 1_000L + stamp++)
            put(MessageTable.DATE_RECEIVED, 1_000L + stamp)
            put(MessageTable.FROM_RECIPIENT_ID, 1L)
            put(MessageTable.TO_RECIPIENT_ID, 1L)
            put(MessageTable.TYPE, type)
            put(MessageTable.BODY, "the words he typed")
        }
        return table.insertOrThrow(MessageTable.TABLE_NAME, null, values)
    }

    /** `NetWatch.flush`'s selection, character for character. */
    private fun select(table: SQLiteDatabase): List<Long> {
        val mask = MessageTypes.BASE_TYPE_MASK
        val outbox = MessageTypes.BASE_OUTBOX_TYPE
        val sending = MessageTypes.BASE_SENDING_TYPE
        val name = MessageTable.TABLE_NAME
        val id = MessageTable.ID
        val type = MessageTable.TYPE
        val dateSent = MessageTable.DATE_SENT
        val ids = ArrayList<Long>()
        table.rawQuery(
            "SELECT m.$id, (m.$type & $mask) AS base, " +
                "m.$dateSent AS sent " +
                "FROM $name m WHERE (m.$type & $mask) IN ($outbox, $sending) ORDER BY m.$dateSent ASC",
            null
        ).use { c ->
            while (c.moveToNext()) ids.add(c.getLong(0))
        }
        return ids
    }
}
