package com.devicehealth.app.chat

import com.devicehealth.app.net.MessageId

/**
 * What the bubble shows under the text.
 *
 * `SENDING` is «في الطريق»: the row is already in the thread, the worker has not answered yet.
 * `SENT` is «اتبعت»: the worker took it and gave back an id. `FAILED` is «فشل»: the row stays in the
 * thread with a retry button, it is never silently dropped.
 */
enum class SendStatus { SENDING, SENT, FAILED }

/**
 * The row the send path needs the message store to keep. The store owns the table; this interface owns
 * only the four writes the send path makes, so the two can be built apart.
 *
 * The row that goes in first must already carry the text, the reply target, the client id and
 * [SendStatus.SENDING]: the conversation reads the thread from the store, so a row that is written
 * after the worker answers would leave the bubble missing for the whole round trip.
 */
interface OutgoingMessageStore {

    /** Writes the outgoing row before anything goes over the network. Returns the local row id. */
    fun insertOutgoing(text: String, replyTo: Long?, clientId: String, status: SendStatus, atMillis: Long): Long

    /**
     * The worker took it. [serverGuid] is `ph:<serverId>`, written in the same statement as the id and
     * the status so a reader never sees a sent row without its guid.
     */
    fun markSent(localId: Long, serverId: MessageId, serverGuid: String, atMillis: Long)

    /** The worker refused it, or the call never landed. The row stays, now [SendStatus.FAILED]. */
    fun markFailed(localId: Long, reason: String, atMillis: Long)

    /** A failed row goes back on the wire: [SendStatus.SENDING] again, then the same flow. */
    fun markSending(localId: Long, atMillis: Long)

    /** The worker id behind a local row, or null while the row has none (still on the way, or failed). */
    fun serverIdOf(localId: Long): Long?

    /** Rows a previous run left failed, oldest first: what the retry list offers after a restart. */
    fun failedOutgoing(): List<PendingMessage>
}

/** One failed row, as much of it as a retry needs. [clientId] comes back with it and is reused. */
data class PendingMessage(
    val localId: Long,
    val text: String,
    val replyTo: Long?,
    val clientId: String,
)
