package com.devicehealth.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.thoughtcrime.securesms.bridge.ChatEntry
import org.thoughtcrime.securesms.bridge.Route

/**
 * A NETWORK HE NEVER GOT IS NOT A REASON TO REFUSE THE CONVERSATION HE ALREADY HAS.
 *
 * His report (31/12, 11:37, PH-066F, app 1.4.2): with no network the chat said "Cannot reach the
 * server" while the messages were on the phone. Everything the entry point decides comes from one
 * call to the bridge; with no answer at all that call ends in [Route.Unreachable], and the tap landed
 * on a page about the network.
 *
 * The rule these tests hold is the narrow one: ONLY the route that means "no answer at all" falls
 * back to the local thread. Every route that is an ANSWER - a 401, a 403, a revoked link, a session
 * that ended, an account that needs its password - keeps its own screen, because opening a
 * conversation for one of those would hide a session that ended behind a chat that cannot send.
 */
@RunWith(RobolectricTestRunner::class)
class ChatEntryOfflineFallbackTest {

    /** No answer at all, and the phone holds the thread: open it, with the strip that says why. */
    @Test
    fun `a transport failure opens the thread the phone already holds`() {
        assertTrue(ChatEntry.opensTheLocalThread(Route.Unreachable, true))
    }

    /** Nothing local to open: the page that says so is the honest screen, not an empty chat. */
    @Test
    fun `with no local thread the page that names the network is the answer`() {
        assertFalse(ChatEntry.opensTheLocalThread(Route.Unreachable, false))
    }

    /** An answer is never turned into a conversation, however much is on the phone. */
    @Test
    fun `every answer keeps its own screen`() {
        assertFalse(ChatEntry.opensTheLocalThread(Route.Refused(401, "unauthorized"), true))
        assertFalse(ChatEntry.opensTheLocalThread(Route.Refused(403, "forbidden"), true))
        assertFalse(ChatEntry.opensTheLocalThread(Route.Refused(500, "server"), true))
        assertFalse(ChatEntry.opensTheLocalThread(Route.SessionEnded, true))
        assertFalse(ChatEntry.opensTheLocalThread(Route.PasswordRequired, true))
        assertFalse(ChatEntry.opensTheLocalThread(Route.Revoked, true))
        assertFalse(ChatEntry.opensTheLocalThread(Route.NotReady("pairing"), true))
        assertFalse(ChatEntry.opensTheLocalThread(Route.Waiting("peer_not_linked"), true))
        assertFalse(ChatEntry.opensTheLocalThread(Route.Conversation("peer", 7L), true))
    }
}
