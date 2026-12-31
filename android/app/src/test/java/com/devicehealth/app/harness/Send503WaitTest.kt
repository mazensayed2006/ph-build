package com.devicehealth.app.harness

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.devicehealth.app.chat.SendFailure
import com.devicehealth.app.chat.SendWait
import com.devicehealth.app.chat.TextSendBridge
import com.devicehealth.app.net.HttpWorkerApi
import com.devicehealth.app.net.MessageKind
import com.devicehealth.app.net.SendRequest
import com.devicehealth.app.net.TokenStore
import com.devicehealth.app.net.WorkerException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.MessageTypes
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * OURS. A 503 THAT CARRIES `retry-after` IS A WAIT, NOT A MESSAGE THAT DID NOT GO.
 *
 * The worker uses 503 for "not now, in N" - the governor, the day's allowance, a fault - and puts the
 * number in a header. The transport reads that header and carries it on `WorkerException.Http`. The
 * send path then classified the answer as a refusal, because a 503 is not a socket exception and the
 * phone was online: the row was rewritten to base 24 (`markAsSentFailed`) and the flush, which asks
 * for bases 21 and 22, could never select it again. He saw that row as "unreachable" and had to retry
 * a message the worker had already agreed to take.
 *
 * Three things are asserted here, against the real answer rather than a stub:
 *
 *   1. a 503 with `retry-after: 7`, read off a loopback answer through the app's own transport, is
 *      classified as a wait and carries the 7;
 *   2. the row it leaves behind is one the flush's own query still selects - and a row at base 24 is
 *      not, which is the defect stated as a fact about the query;
 *   3. the wait is held, nothing is posted while it is in force, and once it ends the same call goes
 *      out again.
 *
 * THE RULE THIS FILE EXISTS TO KEEP, learned twice in one afternoon: A TEST MUST DRIVE THE LINE THE
 * APP DRIVES, NOT A COPY OF IT. The first version of this case stubbed the answer and proved nothing
 * about the header; the second drove the real answer and then skipped the caller that holds the wait,
 * so it asserted a hold that the path it exercised never performs. Both looked like tests. Neither
 * was. `SendFailure.note` is one call that classifies and holds, the app's catch makes that call, and
 * this file makes the same one.
 *
 * WHAT THIS DOES NOT PROVE, said here rather than found later: the end of the chain - the flush
 * picking the row up on a phone with no screen in front of it and the bubble turning sent - is the
 * device pass, because the store cannot be opened in this harness (see OutboxFlushTest's header and
 * runs 52249013161 / 52251169629). What is proven here is every link up to the POST.
 */
@RunWith(RobolectricTestRunner::class)
class Send503WaitTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  private class Tokens(private val base: String) : TokenStore {
    override fun token(): String = "harness-token"
    override fun baseUrl(): String = base
    override fun save(token: String, baseUrl: String?) = Unit
    override fun clear() = Unit
  }

  /** A worker on loopback that answers from a script: one (status, extra headers, body) per request. */
  private class Worker(private val answers: List<Triple<Int, String, String>>) {
    val requests = AtomicInteger()
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val base: String = "http://127.0.0.1:" + server.localPort
    private val serving = thread(isDaemon = true) {
      try {
        while (!server.isClosed) {
          val socket = server.accept()
          try {
            socket.use {
              it.soTimeout = 3_000
              val input = it.getInputStream()
              val reader = input.bufferedReader()
              var length = 0
              while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.lowercase().startsWith("content-length:")) {
                  length = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
              }
              /* the request body is consumed too, so the answer is not racing a broken pipe */
              var read = 0
              val buffer = CharArray(1024)
              while (read < length) {
                val n = reader.read(buffer, 0, minOf(buffer.size, length - read))
                if (n <= 0) break
                read += n
              }
              val n = requests.getAndIncrement()
              val answer = answers[minOf(n, answers.size - 1)]
              val body = answer.third.toByteArray()
              /* THE SERVER CLOSES, SO IT SAYS SO. Without this header OkHttp keeps the socket in
                 its pool while this loop closes it, and the next attempt is written into a dead
                 connection: the write has begun, so the retry rule correctly refuses to resend, the
                 request never reaches this counter, and the case reads as "the row did not go out"
                 when what happened is a pooled socket that nobody could have used. A real server
                 that closes announces it; so does this one. */
              val head = "HTTP/1.1 " + answer.first + " X\r\n" +
                "content-type: application/json\r\n" +
                "connection: close\r\n" +
                answer.second +
                "content-length: " + body.size + "\r\n\r\n"
              it.getOutputStream().write(head.toByteArray())
              it.getOutputStream().write(body)
              it.getOutputStream().flush()
            }
          } catch (ignored: Throwable) {
          }
        }
      } catch (ignored: Throwable) {
      }
    }

    fun close() {
      server.close()
      serving.interrupt()
    }
  }

  private val busy = "{\"error\":\"the governor is busy\",\"code\":\"busy\"}"

  private fun catchSend(api: HttpWorkerApi): Throwable {
    try {
      runBlocking { api.send(SendRequest(kind = MessageKind.TEXT, body = "harness-503")) }
    } catch (t: Throwable) {
      return t
    }
    throw AssertionError("the send succeeded against a 503")
  }

  @Before
  fun loopbackAndNoHold() {
    LoopbackOnly.install(RuntimeEnvironment.getApplication())
    SendWait.clear()
  }

  @After
  fun clearHold() {
    SendWait.clear()
    try {
      db?.close()
    } catch (ignored: Throwable) {
    }
    db = null
  }

  @Test
  fun a503WithRetryAfterIsAWaitNotARefusal() {
    val worker = Worker(listOf(Triple(503, "retry-after: 7\r\n", busy)))
    try {
      val caught = catchSend(HttpWorkerApi(worker.base, Tokens(worker.base)))
      assertTrue(
        "a 503 was answered, so the send had to fail, and it failed as " + caught,
        caught is WorkerException.Http
      )
      assertEquals("the retry-after header did not reach the classification", 7L, SendFailure.waitSeconds(caught))
      assertEquals(
        "a 503 that carries retry-after is a wait, not a refusal",
        SendFailure.Outcome.Waiting,
        SendFailure.classify(caught, online = true)
      )
    } finally {
      worker.close()
    }
  }

  @Test
  fun aWaitingRowIsStillTheFlushsRowAndAFailedRowIsNot() {
    val waiting = queue(MessageTypes.BASE_SENDING_TYPE or MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT)
    assertEquals("the row the outbox writes is not one the flush selects", listOf(waiting), flushSelects())
    queue(MessageTypes.BASE_SENT_FAILED_TYPE or MessageTypes.SECURE_MESSAGE_BIT or MessageTypes.PUSH_MESSAGE_BIT)
    assertEquals(
      "a failed row is in the flush's answer, so the two cases are not distinguishable",
      listOf(waiting),
      flushSelects()
    )
  }

  @Test
  fun theHoldEndsAndTheRowGoesOut() {
    val worker = Worker(
      listOf(
        Triple(503, "retry-after: 1\r\n", busy),
        Triple(200, "", "{\"message\":{\"id\":9,\"kind\":\"text\",\"mine\":true,\"createdAt\":1}}")
      )
    )
    try {
      val api = HttpWorkerApi(worker.base, Tokens(worker.base))
      val first = catchSend(api)
      /* THE SAME CALL THE APP'S CATCH MAKES, with the answer the wire really gave */
      assertEquals(SendFailure.Outcome.Waiting, SendFailure.note(first, online = true))

      assertTrue("the wait the worker asked for was not held", SendWait.held())
      assertEquals("the hold is not the worker's own number", 1L, SendWait.lastAskedSeconds())

      val app = RuntimeEnvironment.getApplication()
      assertEquals(
        "the flush posted a row the worker had asked it to hold",
        "waiting",
        TextSendBridge.resend(app, 1L)
      )
      assertEquals("a request went out while the hold was in force", 1, worker.requests.get())

      SendWait.clear()
      val afterWindow = try {
        TextSendBridge.resend(app, 1L)
      } catch (t: Throwable) {
        "threw:" + t.javaClass.simpleName
      }
      assertNotEquals("the row is still held after the window ended", "waiting", afterWindow)

      val second = try {
        runBlocking { api.send(SendRequest(kind = MessageKind.TEXT, body = "harness-503")) }
        null
      } catch (t: Throwable) {
        t
      }
      assertEquals("the row did not go out again once the window ended", 2, worker.requests.get())
      assertNull("the second attempt was answered 200 but the send failed: " + second, second)
    } finally {
      worker.close()
      SendWait.clear()
    }
  }

  /* ---------- the store, built here: one query, the same text the flush runs ---------- */

  private var db: SQLiteDatabase? = null
  private var nextStamp = 0L

  private fun table(): SQLiteDatabase {
    db?.let { return it }
    val file = RuntimeEnvironment.getApplication().getDatabasePath("send-503-wait-test.db")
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

  private fun queue(type: Long): Long {
    val values = ContentValues().apply {
      put(MessageTable.THREAD_ID, 1L)
      put(MessageTable.DATE_SENT, 1_000L + nextStamp++)
      put(MessageTable.DATE_RECEIVED, 1_000L + nextStamp)
      put(MessageTable.FROM_RECIPIENT_ID, 1L)
      put(MessageTable.TO_RECIPIENT_ID, 1L)
      put(MessageTable.TYPE, type)
      put(MessageTable.BODY, "the words")
      put(MessageTable.READ, 0)
    }
    return table().insert(MessageTable.TABLE_NAME, null, values)
  }

  /** `NetWatch.flush`'s query as it is written: the mask and both base types as numbers. */
  private fun flushSelects(): List<Long> {
    val ids = ArrayList<Long>()
    table().rawQuery(
      "SELECT _id FROM message WHERE (type & ${MessageTypes.BASE_TYPE_MASK}) IN " +
        "(${MessageTypes.BASE_OUTBOX_TYPE}, ${MessageTypes.BASE_SENDING_TYPE}) ORDER BY date_sent ASC",
      null
    ).use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
    return ids
  }
}
