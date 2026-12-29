/*
 * OURS, not theirs. The worker client, wearing the store's two interfaces.
 *
 * `net/WorkerApi.fetchSince`, `removedSince` and `updatesSince` already answer in the shapes the sync
 * asks for, but
 * the message type is the net package's - the one the HTTP layer decodes - and the store has its own.
 * They carry the same fields (the store's was written from the same JSON), so this is a rename, not
 * a translation: nothing is dropped and nothing is invented.
 *
 * Keeping them apart is deliberate: the net type may grow (reactions, polls, reply previews) without
 * the store's row shape changing under it, and the store never has to know what a socket looks like.
 */

package org.thoughtcrime.securesms.bridge.chatstore

import com.devicehealth.app.net.WorkerApi
import com.devicehealth.app.net.WorkerMessage as NetWorkerMessage

class StoreSource(private val api: WorkerApi) : WorkerChatSource, WorkerRemovals, WorkerUpdates {

  override suspend fun fetchSince(id: Long): List<WorkerMessage> {
    return api.fetchSince(id).map(::toStore)
  }

  override suspend fun removedSince(): List<Long> = api.removedSince()

  override suspend fun updatesSince(changesSince: Long): UpdateBatch {
    val page = api.updatesSince(changesSince)
    return UpdateBatch(rows = page.updates.map(::toStore), changesAt = page.serverTime)
  }

  private fun toStore(m: NetWorkerMessage): WorkerMessage = WorkerMessage(
    id = m.id,
    mine = m.mine,
    kind = m.kind,
    body = m.body,
    createdAt = m.createdAt,
    replyTo = m.replyTo,
    deletedAt = m.deletedAt,
    deliveredAt = m.deliveredAt,
    readAt = m.readAt,
    editedAt = m.editedAt,
    mediaKey = m.mediaKey,
    mediaType = m.mediaType,
    mediaSize = m.mediaSize,
    durationMs = m.durationMs,
    fwd = m.fwd,
    trimStart = m.trimStart,
    trimEnd = m.trimEnd,
    muted = m.muted,
    poll = m.poll,
    clientId = m.clientId
  )
}
