package com.devicehealth.app.harness

import com.devicehealth.app.attach.AttachOutcome
import com.devicehealth.app.attach.AttachmentCipher
import com.devicehealth.app.attach.AttachmentSeal
import com.devicehealth.app.attach.AttachmentTransport
import com.devicehealth.app.attach.AttachmentUploader
import com.devicehealth.app.attach.AttachmentKind
import com.devicehealth.app.attach.MessageSink
import com.devicehealth.app.attach.OutgoingAttachment
import com.devicehealth.app.attach.UploadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A DELIVERED PICTURE IS NOT A FAILED ONE.
 *
 * The image is sent row-first: `/api/send` pending, then the upload, then `/api/attach`. The attach
 * can be applied by the worker and lose its answer on the way back - a timeout, a dropped
 * connection, a 5xx after the UPDATE. The client used to turn every one of those into `false`,
 * which became FAILED, a red bubble, and a retry that re-uploaded the whole file under a new media
 * key. That is the loop he filmed: "Send failed" -> "Retry" -> "Processing..." -> "Send failed" on a
 * picture the other phone already had.
 *
 * What is real here: `AttachmentUploader`'s own order, its own states, its own retry. The transport,
 * the sink and the cipher are fakes, because the failure under test is a sequence of two answers and
 * a fake produces it every time where a device produces it once in a hundred sends.
 */
@RunWith(RobolectricTestRunner::class)
class MediaAttachUnknownTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

    /** counts the bytes it was asked to store, so "uploaded twice" is a number, not an opinion */
    private class CountingTransport : AttachmentTransport {
        var uploads = 0
        override fun upload(
            seal: AttachmentSeal,
            mime: String,
            name: String,
            onProgress: (Long, Long) -> Unit,
            isCancelled: () -> Boolean,
            resumeKey: String?
        ): String {
            uploads++
            onProgress(seal.bytes.size.toLong(), seal.bytes.size.toLong())
            return "m/key" + uploads
        }

        override fun download(
            key: String,
            mime: String?,
            onProgress: (Long, Long) -> Unit,
            isCancelled: () -> Boolean
        ): AttachmentSeal = throw UnsupportedOperationException("the sending side never downloads")
    }

    /** the worker's answers, in order: one per attach call */
    private class ScriptedSink(private vararg val answers: Any) : MessageSink {
        var attachCalls = 0
        var pendingCalls = 0

        override fun sendPending(
            kind: String,
            body: String?,
            mediaType: String?,
            mediaSize: Long?,
            durationMs: Long?,
            replyTo: Long?,
            clientId: String
        ): Long {
            pendingCalls++
            return ROW_ID
        }

        override fun sendWithMedia(
            kind: String,
            mediaKey: String,
            mediaType: String?,
            mediaSize: Long?,
            durationMs: Long?,
            body: String?,
            clientId: String,
            replyTo: Long?
        ): Long = ROW_ID

        override fun attach(
            messageId: Long,
            mediaKey: String,
            mediaType: String?,
            mediaSize: Long?,
            durationMs: Long?
        ): AttachOutcome {
            val answer = answers.getOrElse(attachCalls) { AttachOutcome.ATTACHED }
            attachCalls++
            return when (answer) {
                is AttachOutcome -> answer
                is Throwable -> throw answer
                else -> AttachOutcome.ATTACHED
            }
        }
    }

    private object PlainCipher : AttachmentCipher {
        override fun seal(plain: ByteArray): AttachmentSeal =
            AttachmentSeal(ByteArray(16) { 7 }, AttachmentSeal.ALG_CONVERSATION, ByteArray(12), plain.size.toLong())

        override fun open(seal: AttachmentSeal): ByteArray? = null
    }

    private fun item(): OutgoingAttachment = OutgoingAttachment(
        kind = AttachmentKind.IMAGE,
        mime = "image/jpeg",
        name = "photo.jpg",
        size = 4L,
        body = null,
        clientId = "media:row:700",
        read = { ByteArray(4) { 1 } }
    )

    private fun uploader(transport: AttachmentTransport, sink: MessageSink): AttachmentUploader =
        AttachmentUploader(
            transport = transport,
            sink = sink,
            cipher = PlainCipher,
            index = null,
            io = Executors.newSingleThreadExecutor()
        )

    /**
     * THE FIX. The attach is not answered; the row already holds the key on the worker's side.
     * The attempt must end UNCONFIRMED - not FAILED - and nothing may be left that a tap could turn
     * into a second upload of a file the worker already has.
     */
    @Test
    fun anUnansweredAttachEndsUnconfirmedAndIsNotRetried() {
        val transport = CountingTransport()
        val sink = ScriptedSink(AttachOutcome.UNCONFIRMED)
        val states = CopyOnWriteArrayList<UploadState.State>()
        val done = CountDownLatch(1)
        val uploader = uploader(transport, sink)

        uploader.send(item()) { state ->
            states.add(state.state)
            if (state.finished) done.countDown()
        }

        assertTrue("the attempt never reached a finished state: " + states, done.await(5, TimeUnit.SECONDS))
        assertEquals("the file went up exactly once", 1, transport.uploads)
        assertEquals("one row, one attach", 1, sink.attachCalls)
        assertEquals("the last state is the unconfirmed one", UploadState.State.UNCONFIRMED, states.last())
        assertFalse("a delivered picture must never be reported failed: " + states,
            states.contains(UploadState.State.FAILED))
        assertFalse("nothing is left holding the file open for a second upload", uploader.retryRow(ROW_ID))
    }

    /**
     * THE REFUSAL PATH IS UNTOUCHED. A 400 that the worker really answered is still a failure, and a
     * retry is still offered - the change is only about answers nobody got.
     */
    @Test
    fun aRefusedAttachIsStillAFailure() {
        val transport = CountingTransport()
        val sink = ScriptedSink(AttachOutcome.REFUSED)
        val states = CopyOnWriteArrayList<UploadState.State>()
        /* FAILED is not one of the uploader's "finished" states - it is terminal for the attempt, not
           for the file - so the wait here is on the failure itself, not on finished */
        val failed = CountDownLatch(1)
        val uploader = uploader(transport, sink)

        uploader.send(item()) { state ->
            states.add(state.state)
            if (state.state == UploadState.State.FAILED) failed.countDown()
        }

        assertTrue("a refused attach must end failed: " + states, failed.await(5, TimeUnit.SECONDS))
        assertEquals(UploadState.State.FAILED, states.last())
        assertEquals(1, transport.uploads)
    }

    /**
     * THE RULE FOR THE WHOLE CHANGE: A RETRY NEVER RE-UPLOADS BYTES THE WORKER HOLDS.
     *
     * The upload lands, and the next hop throws something the sink did not classify. The job keeps
     * its key, so the retry goes back over the same row with the same key and asks only the hop that
     * did not finish.
     */
    @Test
    fun aRetryAfterTheUploadDoesNotUploadAgain() {
        val transport = CountingTransport()
        val sink = ScriptedSink(RuntimeException("the answer was lost"), AttachOutcome.ATTACHED)
        val states = CopyOnWriteArrayList<UploadState.State>()
        val failed = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val uploader = uploader(transport, sink)

        uploader.send(item()) { state ->
            states.add(state.state)
            if (state.state == UploadState.State.FAILED) failed.countDown()
            if (state.finished) finished.countDown()
        }
        // the first attempt ends failed; wait for it before the retry so the two do not interleave
        assertTrue("the first attempt should end failed: " + states, failed.await(5, TimeUnit.SECONDS))

        assertTrue("the first attempt should end failed: " + states, uploader.retryRow(ROW_ID))
        assertTrue("the retry never finished: " + states, finished.await(5, TimeUnit.SECONDS))
        assertEquals("the worker's bytes were sent once, not twice", 1, transport.uploads)
        assertEquals("the attach was asked twice", 2, sink.attachCalls)
        assertEquals("the retry ended attached", UploadState.State.DONE, states.last())
    }

    private companion object {
        const val ROW_ID = 700L
    }
}
