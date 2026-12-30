package com.devicehealth.app.harness

import android.net.Uri
import com.devicehealth.app.attach.AttachmentKind
import com.devicehealth.app.chat.MessageSender
import com.devicehealth.app.chat.OutgoingMessageStore
import com.devicehealth.app.chat.PendingMessage
import com.devicehealth.app.chat.SendResult
import com.devicehealth.app.chat.SendStatus
import com.devicehealth.app.net.MessageId
import com.devicehealth.app.net.SendTransport
import com.devicehealth.app.voice.VoiceNoteOutgoing
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * The three flows the app is actually used for, built far enough to prove they are still wired:
 * a message on its way out, a recorded voice note becoming an attachment, and a picked file keeping
 * the kind the worker expects.
 *
 * These are not UI tests. They are the seams that have broken silently before: the send path writes
 * the row first and only then calls the worker (a row written afterwards leaves the bubble missing
 * for the whole round trip), a retry has to reuse the client id or the worker stores the message
 * twice, and a picked audio clip has to arrive as `voice` because `/api/attach` refuses that kind
 * after the fact.
 *
 * Everything external is a fake: no worker, no HTTP, no account, no device.
 */
@RunWith(RobolectricTestRunner::class)
class CoreFlowsTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

    // ---------------------------------------------------------------------------------------------
    // the send path
    // ---------------------------------------------------------------------------------------------

    @Test
    fun theRowIsWrittenBeforeTheWorkerIsCalled() {
        val store = FakeStore()
        var seenByTransport: List<String> = emptyList()
        val transport = FakeTransport {
            seenByTransport = store.events.toList()
            Result.success(MessageId(42))
        }
        val sender = MessageSender(store, transport, { 1_000L }, { "client-1" })

        val result = runBlocking { sender.send("hello") }

        assertTrue("the send reported success: $result", result is SendResult.Sent)
        assertEquals("the row goes in before the network is touched",
            listOf("insert:SENDING:client-1"), seenByTransport)
        assertEquals("the row ends up sent with the worker's id and its guid",
            "sent:42:ph:42", store.events.last())
        assertEquals(42L, store.serverIdOf(1L))
        assertEquals("the worker saw the row's own client id", "client-1", transport.calls.single().clientId)
    }

    @Test
    fun aRefusedSendKeepsTheRowAndTheRetryReusesTheClientId() {
        val store = FakeStore()
        var offline = true
        val transport = FakeTransport {
            if (offline) Result.failure(RuntimeException("offline")) else Result.success(MessageId(7))
        }
        val sender = MessageSender(store, transport, { 1_000L }, { "client-2" })

        val first = runBlocking { sender.send("are you there") }
        assertTrue("a refused send is a Failed, never a dropped row: $first", first is SendResult.Failed)
        assertEquals(SendStatus.FAILED, store.statusOf(1L))
        assertTrue("the reason is kept for the retry list", (first as SendResult.Failed).reason.contains("offline"))

        offline = false
        val second = runBlocking { sender.retry(1L) }
        assertTrue("the retry went through: $second", second is SendResult.Sent)
        assertEquals("the retry reuses the client id, or the worker stores the message twice",
            listOf("client-2", "client-2"), transport.calls.map { it.clientId })
        assertTrue("the row went back to SENDING before the retry", store.events.contains("sending"))
    }

    @Test
    fun aReplyQuotesTheServerIdTheStoreHas() {
        val store = FakeStore()
        store.insertOutgoing("first", null, "client-a", SendStatus.SENDING, 0L)
        store.markSent(1L, MessageId(9), MessageSender.guidFor(MessageId(9)), 0L)

        val transport = FakeTransport { Result.success(MessageId(10)) }
        val sender = MessageSender(store, transport, { 0L }, { "client-b" })

        runBlocking { sender.sendReply("second", 1L) }

        assertEquals("the quote carries the quoted row's server id",
            MessageId(9), transport.calls.single().replyTo)
    }

    @Test
    fun theGuidIsTheWorkerIdBehindThePrefix() {
        assertEquals("ph:42", MessageSender.guidFor(MessageId(42)))
        assertEquals(MessageId(42), MessageSender.workerIdOf("ph:42"))
        assertNull("a row with no guid has no worker id", MessageSender.workerIdOf(null))
        assertNull("a guid from somewhere else is not ours", MessageSender.workerIdOf("sg:42"))
    }

    // ---------------------------------------------------------------------------------------------
    // the voice note
    // ---------------------------------------------------------------------------------------------

    @Test
    fun aRecordedNoteBecomesAVoiceAttachment() {
        val app = RuntimeEnvironment.getApplication()
        val file = File.createTempFile("note", ".aac")
        val bytes = ByteArray(2048) { (it % 127).toByte() }
        file.writeBytes(bytes)

        val note = VoiceNoteOutgoing.of(app, Uri.fromFile(file), file.length(), null)
        val attachment = note.attachment(app)

        assertEquals("the worker files it under kind 'voice'", AttachmentKind.VOICE, attachment.kind)
        assertEquals("audio/aac", attachment.mime)
        assertEquals(file.length(), attachment.size)
        assertFalse("a voice note is uploaded before its row, not attached after it",
            AttachmentKind.VOICE.attachesAfterSend)
        assertArrayEquals("the bytes are read when the upload starts", bytes, attachment.read())
        file.delete()
    }

    // ---------------------------------------------------------------------------------------------
    // the picker handoff
    // ---------------------------------------------------------------------------------------------

    @Test
    fun aPickedFileKeepsItsKind() {
        assertEquals(AttachmentKind.IMAGE, AttachmentKind.of("image/jpeg", null))
        assertEquals(AttachmentKind.VIDEO, AttachmentKind.of("video/mp4", null))
        assertEquals("an audio clip is 'voice', the one kind /api/attach refuses after the fact",
            AttachmentKind.VOICE, AttachmentKind.of("audio/mp4", null))
        assertEquals("a picker that sends no mime falls back to the extension",
            AttachmentKind.VIDEO, AttachmentKind.of(null, "clip.MOV"))
        assertEquals(AttachmentKind.IMAGE, AttachmentKind.of("", "photo.HEIC"))
        assertEquals(AttachmentKind.FILE, AttachmentKind.of("application/pdf", "cv.pdf"))
        assertEquals("nothing to go on is a file, never a guess", AttachmentKind.FILE, AttachmentKind.of(null, null))
    }

    // ---------------------------------------------------------------------------------------------
    // fakes
    // ---------------------------------------------------------------------------------------------

    private class FakeTransport(private val answer: (String) -> Result<MessageId>) : SendTransport {
        data class Call(val text: String, val replyTo: MessageId?, val clientId: String)

        val calls = mutableListOf<Call>()

        override suspend fun send(text: String, replyTo: MessageId?, clientId: String): Result<MessageId> {
            calls += Call(text, replyTo, clientId)
            return answer(clientId)
        }

        override suspend fun react(serverId: MessageId, emoji: String?): Result<Unit> = Result.success(Unit)
    }

    private class FakeStore : OutgoingMessageStore {
        val events = mutableListOf<String>()
        private val rows = LinkedHashMap<Long, PendingMessage>()
        private val statuses = HashMap<Long, SendStatus>()
        private val serverIds = HashMap<Long, Long>()
        private var next = 1L

        fun statusOf(localId: Long): SendStatus? = statuses[localId]

        override fun insertOutgoing(text: String, replyTo: Long?, clientId: String,
                                    status: SendStatus, atMillis: Long): Long {
            val id = next++
            rows[id] = PendingMessage(id, text, replyTo, clientId)
            statuses[id] = status
            events += "insert:$status:$clientId"
            return id
        }

        override fun markSent(localId: Long, serverId: MessageId, serverGuid: String, atMillis: Long) {
            statuses[localId] = SendStatus.SENT
            serverIds[localId] = serverId.value
            events += "sent:${serverId.value}:$serverGuid"
        }

        override fun markFailed(localId: Long, reason: String, atMillis: Long) {
            statuses[localId] = SendStatus.FAILED
            events += "failed:$reason"
        }

        override fun markSending(localId: Long, atMillis: Long) {
            statuses[localId] = SendStatus.SENDING
            events += "sending"
        }

        override fun serverIdOf(localId: Long): Long? = serverIds[localId]

        override fun failedOutgoing(): List<PendingMessage> =
            rows.values.filter { statuses[it.localId] == SendStatus.FAILED }
    }
}
