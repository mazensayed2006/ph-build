package com.devicehealth.app

import com.devicehealth.app.chat.SendFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.thoughtcrime.securesms.bridge.ChatEntry
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * THE THREAD FIRST, AND A MESSAGE THAT NEVER LEFT IS NOT A FAILED MESSAGE.
 *
 * His report (PH-066F, 31/12 11:37, app 1.4.2): with no network the chat said "cannot reach the
 * server" while the messages were on the phone, and his instruction after the Signal analysis was
 * "خش ع نمط سيجنال علطول طالما موجود" - draw the screen from the store, ask the server afterwards.
 *
 * Two rules hold that, and both are pure enough to hold here:
 *   1. a phone that has the thread opens it, and nothing about the network decides that;
 *   2. a send that never got an answer is NOT a refusal - the row stays in the outbox and waits.
 *      Only an answer that says no is a refusal.
 */
@RunWith(RobolectricTestRunner::class)
class ChatEntryOfflineFallbackTest {

    /** The thread the phone holds is opened, whatever the network or the bridge said. */
    @Test
    fun `a thread on the phone is opened without asking anything`() {
        assertTrue(ChatEntry.opensTheLocalThread(true))
    }

    /** Nothing local: the route decides, and that is the only case where a server is asked first. */
    @Test
    fun `with no thread the route decides`() {
        assertFalse(ChatEntry.opensTheLocalThread(false))
    }

    /** A transport failure is not a refusal: the row stays in the outbox for the network to send. */
    @Test
    fun `a send that never got an answer is not a failure`() {
        assertEquals(SendFailure.Outcome.Offline, SendFailure.classify(SocketTimeoutException("t"), true))
        assertEquals(SendFailure.Outcome.Offline, SendFailure.classify(UnknownHostException("dns"), true))
        assertEquals(SendFailure.Outcome.Offline, SendFailure.classify(ConnectException("refused"), true))
        assertEquals(SendFailure.Outcome.Offline, SendFailure.classify(RuntimeException("x"), false))
    }

    /** An answer that says no is a refusal, and only that marks the row failed. */
    @Test
    fun `an answer that says no is a refusal`() {
        assertEquals(SendFailure.Outcome.Refused, SendFailure.classify(RuntimeException("401"), true))
    }
}
