package com.devicehealth.app.harness

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * PRESENCE FOLLOWS THE SCREEN, NOT THE CLOCK - and this test is here because the first version of the
 * change would have done the opposite.
 *
 * His report (30/12): "she shows online just because I sent a message". The worker answers `online`
 * from `app_seen` within 70 seconds, and `app_seen` was stamped by the chat screen's own long poll.
 * So sending a message does not write presence - opening the chat to send it does, and the other
 * phone keeps reading online for up to seventy seconds after he has put the phone down.
 *
 * The fix is an explicit state: `POST /api/presence {open:true|false}` when the conversation screen
 * starts and stops, and `k=chat` on that screen's poll so the worker can tell it from the watch
 * service's heartbeat. THE ORDER MATTERS AND THIS IS THE TRAP: the deployed worker maps every `k`
 * that is not `svc` or `alarm` to `none`, so a poll carrying `k=chat` before the worker knows the
 * kind writes NO presence at all. Shipping the app half first would take his online away and look
 * like a fix, which is why these assertions exist rather than a sentence in a commit message.
 */
class ChatPresenceTest {

    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        var hops = 0
        while (dir != null && hops < 8) {
            for (candidate in listOf(File(dir, relative), File(dir, "android/$relative"))) {
                if (candidate.isFile) return candidate
            }
            dir = dir.parentFile
            hops++
        }
        throw AssertionError("could not find $relative walking up from ${System.getProperty("user.dir")}")
    }

    private fun api(): String = sourceFile("java/com/devicehealth/app/net/HttpWorkerApi.kt").readText()
    private fun sync(): String = sourceFile("java/com/devicehealth/app/chat/ChatSync.kt").readText()
    private fun host(): String = sourceFile("java/com/devicehealth/app/ConversationHostActivity.kt").readText()

    @Test
    fun the_chat_poll_says_which_poll_it_is() {
        val wait = api().substringAfter("override suspend fun wait(").substringBefore("ThreadPage.from")
        assertTrue(
            "the chat screen's long poll must carry k=chat, so the worker can tell it from the watch " +
                "service's k=svc heartbeat; it reads:\n$wait",
            wait.contains("k=chat")
        )
    }

    @Test
    fun presence_is_said_out_loud_both_ways() {
        val body = api().substringAfter("override suspend fun chatPresence(").substringBefore("override suspend fun typing(")
        assertTrue(
            "chatPresence must post to /api/presence with the open flag; it reads:\n$body",
            body.contains("\"/api/presence\"") && body.contains("put(\"open\"")
        )
        assertTrue(
            "and it must swallow its own failures: a worker without the route, or a dead network, " +
                "cannot be allowed to take the conversation with it",
            body.contains("catch (t: Throwable)")
        )
    }

    @Test
    fun the_screen_says_open_on_start_and_closed_on_the_way_out() {
        val text = host()
        val on = text.indexOf("ChatSync.presenceOn(")
        val loop = text.indexOf("ChatSync.loop(")
        val off = text.indexOf("ChatSync.presenceOff(")
        assertTrue("the conversation screen must say presence on", on > 0)
        assertTrue("and it must say it before the sync loop starts", loop > on)
        assertTrue("and it must say presence off after the loop", off > loop)
        assertTrue(
            "the off signal belongs in a finally, so a cancelled loop still says it; the text between " +
                "the loop and the off call reads:\n" + text.substring(loop, off),
            text.substring(loop, off).contains("finally")
        )
        assertTrue(
            "and the call itself has to survive the cancellation that carries it - ChatSync.presenceOff " +
                "wraps it in NonCancellable for exactly this reason",
            sync().contains("NonCancellable")
        )
    }

    @Test
    fun the_off_signal_survives_the_cancellation_that_carries_it() {
        val off = sync().substringAfter("suspend fun presenceOff(").substringBefore("private suspend fun presence(")
        assertTrue(
            "presenceOff is called from a finally of a block the lifecycle has just cancelled, so it " +
                "has to run NonCancellable or it never leaves the phone; it reads:\n$off",
            off.contains("NonCancellable")
        )
    }
}
