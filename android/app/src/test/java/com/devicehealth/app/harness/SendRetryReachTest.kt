package com.devicehealth.app.harness

import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import com.devicehealth.app.net.MessageKind
import com.devicehealth.app.net.SendRequest
import com.devicehealth.app.net.TokenStore
import com.devicehealth.app.net.WorkerException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * OURS. A SEND IS ATTEMPTED A SECOND TIME ONLY WHEN IT NEVER LEFT THE PHONE.
 *
 * The transport retried every `IOException` once, and then retried only the fast ones: a stopwatch
 * standing in for a fact it cannot see. How long an attempt took says nothing about whether the
 * worker received it. A POST that reached the server and lost its answer was sent again, and the
 * worker dedupes only what carries the same clientId.
 *
 * The fact that decides it is whether the attempt acquired a connection, because a request cannot be
 * written without one. Two servers, both on 127.0.0.1, tell the two cases apart without a phone:
 *
 *   1. a server that takes the connection, reads the request and closes without answering - bytes
 *      were written, so the send fails and is not repeated. The old code repeated it (400 ms is
 *      under its two-second threshold), which is why this test fails on it: the count is 2, not 1;
 *   2. a port nothing listens on - the connection is refused before a byte exists, so the attempt is
 *      repeated once, and the trace says so.
 *
 * Neither case leaves the machine; `LoopbackOnly.install` is here for the same reason it is in every
 * other harness test that can reach the transport.
 */
@RunWith(RobolectricTestRunner::class)
class SendRetryReachTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

    private class Tokens(private val base: String) : TokenStore {
        override fun token(): String = "harness-token"
        override fun baseUrl(): String = base
        override fun save(token: String, baseUrl: String?) = Unit
        override fun clear() = Unit
    }

    @Before
    fun loopback() {
        LoopbackOnly.install(RuntimeEnvironment.getApplication())
    }

    @Test
    fun aRequestThatReachedTheServerIsNotSentAgain() {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val accepted = AtomicInteger()
        val serving = thread(isDaemon = true) {
            try {
                while (!server.isClosed) {
                    val socket = server.accept()
                    accepted.incrementAndGet()
                    try {
                        socket.use {
                            it.soTimeout = 400
                            val input = it.getInputStream()
                            val buffer = ByteArray(4096)
                            /* read the request and answer nothing: the bytes were written */
                            while (input.read(buffer) > 0) Unit
                        }
                    } catch (ignored: Throwable) {
                    }
                }
            } catch (ignored: Throwable) {
            }
        }
        val base = "http://127.0.0.1:" + server.localPort
        try {
            val api = HttpWorkerApi(base, Tokens(base))
            try {
                runBlocking { api.send(SendRequest(kind = MessageKind.TEXT, body = "harness-retry")) }
                fail("the server never answered, so the send had to fail")
            } catch (expected: WorkerException.Network) {
                /* the send fails either way; what is asserted is how many times it was sent */
            }
            Thread.sleep(400)
            assertEquals(
                "a request that reached the server was sent a second time",
                1,
                accepted.get()
            )
        } finally {
            server.close()
            serving.interrupt()
        }
    }

    @Test
    fun aRequestThatNeverReachedTheServerIsSentAgain() {
        val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val base = "http://127.0.0.1:" + port
        val api = HttpWorkerApi(base, Tokens(base))
        try {
            runBlocking { api.send(SendRequest(kind = MessageKind.TEXT, body = "harness-retry")) }
            fail("nothing was listening, so the send had to fail")
        } catch (expected: WorkerException.Network) {
        }
        val marks = Trace.recent(600).filter {
            it.contains("http.retry") && it.contains("127.0.0.1:" + port)
        }
        assertTrue(
            "a refused connection was not retried: " + marks.joinToString(" | "),
            marks.any { it.contains("attempt=2") && it.contains("conn=false") }
        )
    }
}
