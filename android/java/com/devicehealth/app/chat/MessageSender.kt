package com.devicehealth.app.chat

import com.devicehealth.app.net.MessageId
import com.devicehealth.app.net.SendTransport
import java.util.UUID

/** What a send attempt came to. The row is in the thread either way; only its status differs. */
sealed class SendResult {
    data class Sent(val localId: Long, val serverId: MessageId) : SendResult()
    data class Failed(val localId: Long, val reason: String) : SendResult()
}

/**
 * The send path: from the compose bar to the worker and back into the thread.
 *
 * The order is local first, network second, and the thread never waits on the network:
 *
 * 1. the row goes into the store as [SendStatus.SENDING] («في الطريق») and the bubble appears;
 * 2. the transport is called with that row's client id;
 * 3. on success the row becomes [SendStatus.SENT] («اتبعت») with the worker's id and the `ph:<id>` guid;
 * 4. on failure the row becomes [SendStatus.FAILED] («فشل») and [retry] puts it back on the wire with
 *    the same client id, so a retry the worker already saw comes back as the same message.
 *
 * Replies and reactions ride the same path: a reply is a send with `replyTo`, a reaction is
 * [react] over the same transport.
 */
class MessageSender(
    private val store: OutgoingMessageStore,
    private val transport: SendTransport,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newClientId: () -> String = { UUID.randomUUID().toString() },
) {

    /** A new message. The row exists in the thread before this call reaches the network. */
    suspend fun send(text: String, replyTo: MessageId? = null): SendResult {
        val clientId = newClientId()
        val localId = store.insertOutgoing(text, replyTo?.value, clientId, SendStatus.SENDING, clock())
        return deliver(localId, text, replyTo, clientId)
    }

    /**
     * A reply to a row that may still be unsent: the quoted message's server id is read from the store
     * at send time, so quoting a message that is itself on the way does not lose the quote.
     */
    suspend fun sendReply(text: String, toLocalId: Long): SendResult =
        send(text, store.serverIdOf(toLocalId)?.let(::MessageId))

    /**
     * The retry button. Reuses the client id the row was written with: the worker treats a repeat of a
     * client id it already stored as the same message and answers with that row.
     */
    suspend fun retry(localId: Long): SendResult {
        val row = store.failedOutgoing().firstOrNull { it.localId == localId }
            ?: return SendResult.Failed(localId, "لا توجد رسالة فاشلة بهذا المعرّف")
        store.markSending(localId, clock())
        return deliver(localId, row.text, row.replyTo?.let(::MessageId), row.clientId)
    }

    /** A reaction: an emoji sets it, null removes it. Same transport, same failure handling. */
    suspend fun react(serverId: MessageId, emoji: String?): Result<Unit> =
        transport.react(serverId, emoji)

    private suspend fun deliver(
        localId: Long,
        text: String,
        replyTo: MessageId?,
        clientId: String,
    ): SendResult = transport.send(text, replyTo, clientId).fold(
        onSuccess = { serverId ->
            store.markSent(localId, serverId, guidFor(serverId), clock())
            SendResult.Sent(localId, serverId)
        },
        onFailure = { error ->
            val reason = error.message ?: error::class.java.simpleName
            store.markFailed(localId, reason, clock())
            SendResult.Failed(localId, reason)
        },
    )

    companion object {
        /** The guid prefix the message store keeps for a row the worker has: `ph:42`. */
        const val GUID_PREFIX = "ph:"

        fun guidFor(serverId: MessageId): String = GUID_PREFIX + serverId.value

        /** The worker id behind a stored guid, or null for a row that has none yet. */
        fun workerIdOf(guid: String?): MessageId? {
            if (guid == null || !guid.startsWith(GUID_PREFIX)) return null
            return guid.substring(GUID_PREFIX.length).toLongOrNull()?.let(::MessageId)
        }
    }


  /** OURS: the dependency graph the sender builds before an upload. It carries nothing yet. */
  class UploadDependencyGraph {
    constructor()
    constructor(vararg args: Any?)
  }

  val UploadDependencyGraph: Any? = null
}
