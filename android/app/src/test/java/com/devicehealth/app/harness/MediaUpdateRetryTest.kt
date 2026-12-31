package com.devicehealth.app.harness

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.thoughtcrime.securesms.bridge.chatstore.ChatStore
import org.thoughtcrime.securesms.bridge.chatstore.LocalMessage
import org.thoughtcrime.securesms.bridge.chatstore.MessageSync
import org.thoughtcrime.securesms.bridge.chatstore.UpdateBatch
import org.thoughtcrime.securesms.bridge.chatstore.WorkerChatSource
import org.thoughtcrime.securesms.bridge.chatstore.WorkerMessage
import org.thoughtcrime.securesms.bridge.chatstore.WorkerUpdates
import org.thoughtcrime.securesms.bridge.chatstore.WriteResult

/**
 * The row-before-key race, reproduced without a phone, a worker or a database.
 *
 * A picture is sent row-first: `/api/send` creates the row, the sender uploads, and `/api/attach`
 * writes `media_key` afterwards. A phone that reads the thread in that gap gets the row with no key,
 * skips it, and never sees it again in a page - the row with the key comes back only in the
 * `updates` array of the same answer. Before this, `applyMarks` read that array for the delivery and
 * read marks and dropped the key, so the picture never arrived and nothing retried it.
 *
 * What is real here is `MessageSync`: its own pass, its own order, its own call into the store. The
 * store and the source are fakes, which is the point - the race is a sequence of two calls, and a
 * fake can produce it every time, where a device produces it once in a hundred sends.
 */
@RunWith(RobolectricTestRunner::class)
class MediaUpdateRetryTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

    /** A store that already holds the row: the page delivered it before its key existed. */
    private class Store(private val known: Set<Long>) : ChatStore {
        val mediaAsked = ArrayList<Long>()
        val marksApplied = ArrayList<Long>()

        override fun messages(threadId: Long): List<LocalMessage> = emptyList()

        override fun write(threadId: Long, message: WorkerMessage): WriteResult =
            WriteResult.Duplicate(message.id, "ph:${message.id}")

        override fun lastWorkerId(): Long = known.maxOrNull() ?: 0L

        /* the fetched-through mark: this fake holds every row it knows, so the two are the same */
        override fun lastFetchedId(): Long = known.maxOrNull() ?: 0L

        override fun noteFetched(id: Long) = Unit

        override fun delete(workerId: Long): Boolean = false

        override fun applyStatus(workerId: Long, deliveredAt: Long?, readAt: Long?): Boolean {
            marksApplied.add(workerId)
            return true
        }

        override fun applyMedia(threadId: Long, message: WorkerMessage): Boolean {
            if (message.id !in known || message.mediaKey.isNullOrEmpty()) return false
            mediaAsked.add(message.id)
            return true
        }
    }

    private class Source(private val updates: List<WorkerMessage>) : WorkerChatSource, WorkerUpdates {
        override suspend fun fetchSince(id: Long): List<WorkerMessage> = emptyList()
        override suspend fun updatesSince(changesSince: Long): UpdateBatch =
            UpdateBatch(rows = updates, changesAt = 99L)
    }

    private fun picture(id: Long, key: String?): WorkerMessage = WorkerMessage(
        id = id,
        mine = false,
        kind = "image",
        body = null,
        createdAt = 1_000L + id,
        mediaKey = key,
        mediaType = "image/jpeg",
        mediaSize = 4_096L
    )

    @Test
    fun aPictureWhoseKeyArrivesAfterThePageStillGetsItsFile() = runBlocking {
        val store = Store(known = setOf(11L))
        val sync = MessageSync(Source(listOf(picture(11L, "m/abc123"))), store)

        sync.sync(threadId = 7L)

        assertEquals("the row the page carried without a key is handed to the media slice", listOf(11L), store.mediaAsked)
    }

    @Test
    fun aTextRowInTheSameArrayIsNotHandedToTheMediaSlice() = runBlocking {
        val store = Store(known = setOf(12L))
        val text = WorkerMessage(id = 12L, mine = true, kind = "text", body = "hello", createdAt = 1_012L)
        val sync = MessageSync(Source(listOf(text)), store)

        sync.sync(threadId = 7L)

        assertTrue("a row with no key is not media", store.mediaAsked.isEmpty())
        assertEquals("and the mark is still applied", listOf(12L), store.marksApplied)
    }

    @Test
    fun aKeyForARowThisPhoneDoesNotHoldIsIgnored() = runBlocking {
        val store = Store(known = setOf(11L))
        val sync = MessageSync(Source(listOf(picture(13L, "m/zzz999"))), store)

        sync.sync(threadId = 7L)

        assertTrue("a row that was never written here is not attached to anything", store.mediaAsked.isEmpty())
    }
}
