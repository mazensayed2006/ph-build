package com.devicehealth.app.harness

import com.devicehealth.app.chat.SendFailure
import com.devicehealth.app.chat.SendWait
import com.devicehealth.app.net.HttpWorkerApi
import com.devicehealth.app.net.MemoryTokenStore
import com.devicehealth.app.net.MessageKind
import com.devicehealth.app.net.SendRequest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/**
 * THE WORKER'S OWN "IN N" REACHES THE SEND PATH, AND A WAIT IS NOT A FAILURE.
 *
 * The defect: a 503 carrying `retry-after` was answered with `markAsSentFailed`, so a message the
 * worker had already agreed to take later showed up as one that did not go - a red bubble he has to
 * work around, and a retry that was his to make instead of the app's. Two things had to be true for
 * that, and both are asserted here against a real HTTP answer rather than a hand-built exception:
 *
 * 1. the transport carries the header out of the response (it used to be dropped at `Answer`);
 * 2. the send path classifies a "not now" answer as a wait, and a wait as anything but a refusal.
 *
 * Everything here talks to 127.0.0.1 on a port the test opens. Nothing reaches a real worker: this
 * tree bakes no standby address (`HttpWorkerApi.STANDBY_BASE` is empty), so a refusal has nowhere to
 * fail over to.
 */
@RunWith(RobolectricTestRunner::class)
class RetryAfterWireTest {

  private var server: com.sun.net.httpserver.HttpServer? = null

  @After
  fun stopServer() {
    server?.stop(0)
    server = null
    SendWait.clear()
  }

  /** A worker that answers `/api/send` with [status], [retryAfter] and [json]. */
  private fun answer(status: Int, retryAfter: String?, json: String): String {
    val s = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    s.createContext("/api/send") { exchange ->
      val bytes = json.toByteArray(Charsets.UTF_8)
      exchange.responseHeaders.add("content-type", "application/json; charset=utf-8")
      if (retryAfter != null) exchange.responseHeaders.add("retry-after", retryAfter)
      exchange.sendResponseHeaders(status, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
    s.start()
    server = s
    return "http://127.0.0.1:" + s.address.port
  }

  /** The throwable the send path would see for this answer, or null when the answer was taken. */
  private fun failureFrom(base: String): Throwable? {
    val api = HttpWorkerApi(base, MemoryTokenStore("test-token", base))
    return try {
      runBlocking { api.send(SendRequest(kind = MessageKind.TEXT, body = "x")) }
      null
    } catch (t: Throwable) {
      t
    }
  }

  @Test
  fun `a 503 carrying retry-after reaches the send path as a wait, not a refusal`() {
    val t = failureFrom(answer(503, "30", "{\"error\":\"busy\"}"))
    assertNotNull("a 503 was taken as a success", t)
    assertEquals("the number the worker sent must reach the caller", 30L, SendFailure.waitSeconds(t!!))
    assertEquals(SendFailure.Outcome.Waiting, SendFailure.classify(t, online = true))
  }

  @Test
  fun `a 503 with no retry-after is still a refusal`() {
    val t = failureFrom(answer(503, null, "{\"error\":\"down\"}"))
    assertNotNull("a 503 was taken as a success", t)
    assertNull("there was no header, so there is no number", SendFailure.waitSeconds(t!!))
    assertEquals(SendFailure.Outcome.Refused, SendFailure.classify(t, online = true))
  }

  @Test
  fun `a 429 carrying retry-after is a wait`() {
    val t = failureFrom(answer(429, "12", "{\"error\":\"allowance\"}"))
    assertEquals(12L, SendFailure.waitSeconds(t!!))
    assertEquals(SendFailure.Outcome.Waiting, SendFailure.classify(t, online = true))
  }

  @Test
  fun `a 400 carrying retry-after stays a refusal`() {
    val t = failureFrom(answer(400, "30", "{\"error\":\"no\"}"))
    assertNull("a bad request is not a wait, whatever the header says", SendFailure.waitSeconds(t!!))
    assertEquals(SendFailure.Outcome.Refused, SendFailure.classify(t, online = true))
  }

  @Test
  fun `a lost connection is offline, not a wait`() {
    assertEquals(SendFailure.Outcome.Offline, SendFailure.classify(SocketTimeoutException("timeout"), online = true))
    assertEquals(SendFailure.Outcome.Offline, SendFailure.classify(RuntimeException("x"), online = false))
  }

  @Test
  fun `the hold lasts exactly what the worker asked`() {
    SendWait.clear()
    SendWait.hold(30, now = 1_000_000L)
    assertTrue("held at the moment it was set", SendWait.held(1_000_000L))
    assertEquals(30_000L, SendWait.msLeft(1_000_000L))
    assertTrue("still held a second before the end", SendWait.held(1_029_999L))
    assertFalse("over at the instant the worker named", SendWait.held(1_030_000L))
    assertEquals(0L, SendWait.msLeft(1_030_000L))
  }

  @Test
  fun `a shorter wait does not cut a longer one short`() {
    SendWait.clear()
    SendWait.hold(60, now = 5_000_000L)
    SendWait.hold(5, now = 5_000_000L)
    assertEquals("the longer wait stands", 60_000L, SendWait.msLeft(5_000_000L))
  }
}
