package com.devicehealth.app.net

/**
 * A message id as the worker knows it: the row id `/api/send` returned.
 *
 * The guid this app stores beside an outgoing row is `ph:<id>` — see
 * [com.devicehealth.app.chat.MessageSender.guidFor]. Writing that guid is what keeps the echo in
 * `/api/thread` from coming back as a second, incoming row.
 */
@JvmInline
value class MessageId(val value: Long) {
    override fun toString(): String = value.toString()
}

/**
 * The seam between the send path and the worker client.
 *
 * `WorkerApi` implements this. Nothing in this package knows about HTTP, headers or JSON: it hands
 * over the message and takes back the id or the reason it was refused. Keeping the two apart is what
 * lets the send path be read — and tested — without a server.
 */
interface SendTransport {

    /**
     * `POST /api/send` with `kind: "text"`.
     *
     * @param text      the message body. The worker cuts it at 12000 characters and refuses an empty one.
     * @param replyTo   server id of the message being quoted, or null. The worker stores it as `reply_to`.
     * @param clientId  stable for the life of the local row, 80 characters or less. The worker answers a
     *                  repeat of the same `client_id` with the row it already stored (`duplicate: true`),
     *                  so a retry after a lost response cannot send the message twice. Reusing the id is
     *                  the whole point of it: a fresh id on every attempt turns one message into two.
     * @return the stored message's id, or the worker's refusal in [Result.failure].
     */
    suspend fun send(text: String, replyTo: MessageId?, clientId: String): Result<MessageId>

    /**
     * `POST /api/msg/react` with `id` and `emoji`: an emoji sets the reaction, an empty string removes it.
     *
     * A reaction rides the same transport as a message on purpose — one path, one place where a failure
     * is turned into a retry, one place that knows what a worker refusal looks like.
     */
    suspend fun react(serverId: MessageId, emoji: String?): Result<Unit>
}
