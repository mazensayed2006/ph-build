/*
 * OURS, not theirs. The app wiring the recovery package left open (RECOVERY-DESIGN.md, open item 3):
 * `HistorySync.append` called where the store writes a message, and `maybeFlush` called from a job.
 *
 * The package is not changed here. This object holds the one [HistorySync] the process has - the
 * package's writer keeps the snapshot in memory between flushes, so a second instance would flush a
 * second, near-empty snapshot - and it seeds that instance from the store the first time it records,
 * because a snapshot that starts empty on every launch would replace the account's history with
 * whatever arrived since.
 *
 * Nothing is wired until an account has material and a server: [install] is called by the recovery
 * flow once it has both, and until then the store's sink is [HistorySink.None]. A build with no
 * recovery enrolled keeps working exactly as it did.
 *
 * Deletions travel the same way: [forget] is called where the store removes a row, and the package
 * remembers the id as a tombstone, so a restore cannot bring the message back.
 */

package org.thoughtcrime.securesms.bridge.chatstore

import android.content.Context
import com.devicehealth.app.attach.AttachmentSealIndex
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.recovery.HistoryRecord
import org.thoughtcrime.securesms.recovery.HistorySync
import org.thoughtcrime.securesms.recovery.RecoveryMaterial
import org.thoughtcrime.securesms.recovery.RecoveryServer
import java.security.SecureRandom

object RecoveryHistoryWiring : HistorySink {

  private val TAG = Log.tag(RecoveryHistoryWiring::class)

  /** One writer, one snapshot: the store thread appends while the job thread flushes. */
  private val lock = Any()

  @Volatile
  private var current: Installed? = null

  /** True once an account has material and a server, i.e. once [record] does anything. */
  val isInstalled: Boolean
    get() = current != null

  /**
   * Wires the snapshot for this account. Called by the recovery flow after enrolment or restore.
   *
   * @param store the same store the conversation writes through, used once to seed the snapshot with
   *   the messages already on the phone.
   * @param peerOfThread the conversation's peer as the snapshot keys it - the peer's e164, which is
   *   the only stable name this app has for the other side. Null means "not a conversation", and
   *   that thread is not recorded.
   * @param media the attachments of a message, asked when the message is recorded. [HistoryMedia.None]
   *   until the attachments slice implements it, which is why a snapshot today carries text only.
   */
  fun install(
    server: RecoveryServer,
    material: RecoveryMaterial,
    store: ChatStore,
    peerOfThread: (Long) -> String?,
    media: HistoryMedia = HistoryMedia.None
  ) {
    synchronized(lock) {
      current = Installed(HistorySync(server), material, store, peerOfThread, media)
    }

    HistoryFlushJob.enqueue()
    Log.i(TAG, "History snapshot wired for ${material.aci}")
  }

  override fun record(threadId: Long, rowId: Long, message: WorkerMessage) {
    val installed = current ?: return

    synchronized(lock) {
      try {
        installed.record(threadId, rowId, message)
      } catch (t: Throwable) {
        /* the row is already committed; a snapshot that missed it is healed by the next process's
           seed, so this is logged rather than thrown back into the write path */
        Log.w(TAG, "Could not append Worker message ${message.id} to the history snapshot", t)
      }
    }
  }

  /**
   * The app's one call, for `RecoveryInstaller` to make after enrolment or after a restore. It builds
   * the store, the peer lookup and the media binding, wires the snapshot, and answers the store so the
   * caller can hand the same instance to [MessageSync].
   *
   * The account's own row is resolved the way the conversation resolves it - `ChatSelf`, number first
   * then ACI, creating it from the ACI the first time. It used to be looked up by the number alone and
   * thrown on when there was no row, and nothing writes that row: it is created on first use. Enrolment
   * therefore died one step after the worker had accepted the envelope -
   * `carrier upload-failed enroll IllegalStateException: No recipient row for the account number`
   * (25 Dec) - on a phone whose account was written and whose row simply had never been needed yet.
   * Two rows for one person is the other side of the same coin, so there is one resolution here and it
   * is the one the live sync uses: the same id is the `from` of the rows this phone writes.
   */
  fun installFor(context: Context, server: RecoveryServer, material: RecoveryMaterial): ChatStore {
    val self = com.devicehealth.app.chat.ChatSelf.recipientId()
      ?: throw IllegalStateException(
        "No recipient row for this account: neither its number nor its ACI resolved"
      )

    /* the media binding, so a message that carries a picture, a clip, a voice note or a file gets its
       attachment row and the file behind it as soon as the sync writes it. Both halves are the
       attachments slice's: the transport is the worker client, the cipher is whatever key is
       installed (NoCipher until the conversation key is derived, which fails a file rather than
       writing one that cannot be opened). */
    val media = com.devicehealth.app.attach.MediaPipeline.incoming(
      context.applicationContext,
      com.devicehealth.app.attach.ApiAttachmentTransport(
        com.devicehealth.app.net.HttpWorkerApi.forApp(context.applicationContext)
      )
    )

    val store = SignalStoreChatStore(self, this, media)

    install(
      server = server,
      material = material,
      store = store,
      peerOfThread = store::peerE164,
      media = SealIndexHistoryMedia(AttachmentSealIndex(context.applicationContext))
    )

    return store
  }

  override fun forget(workerId: Long) {
    val installed = current ?: return

    synchronized(lock) {
      try {
        installed.forget(workerId)
      } catch (t: Throwable) {
        Log.w(TAG, "Could not drop Worker message $workerId from the history snapshot", t)
      }
    }
  }

  /** The job's call: seal and upload if the interval has passed. */
  fun maybeFlush() {
    val installed = current ?: return

    synchronized(lock) {
      try {
        installed.maybeFlush()
      } catch (t: Throwable) {
        Log.w(TAG, "Could not flush the history snapshot", t)
      }
    }
  }

  private class Installed(
    private val sync: HistorySync,
    private val material: RecoveryMaterial,
    private val store: ChatStore,
    private val peerOfThread: (Long) -> String?,
    private val media: HistoryMedia,
    private val random: SecureRandom = SecureRandom()
  ) {

    private val TAG = Log.tag(Installed::class)

    /** Threads already replayed into the snapshot by this process. */
    private val seeded = HashSet<Long>()

    fun record(threadId: Long, rowId: Long, message: WorkerMessage) {
      seedIfNeeded(threadId, skipRowId = rowId)
      append(threadId, rowId = rowId, id = message.id.toString(), timestamp = message.createdAt, outgoing = message.mine, body = message.body)
    }

    fun maybeFlush() {
      sync.maybeFlush(material)
    }

    /** A deleted message leaves the snapshot and is remembered as deleted, so a restore cannot bring it back. */
    fun forget(workerId: Long) {
      sync.remove(workerId.toString())
    }

    /**
     * The first write of this process puts the thread's existing messages into the snapshot, oldest
     * first, so the first flush is a full snapshot rather than only what arrived since launch.
     */
    private fun seedIfNeeded(threadId: Long, skipRowId: Long) {
      if (!seeded.add(threadId)) {
        return
      }

      if (peerOfThread(threadId) == null) {
        return
      }

      var count = 0
      for (local in store.messages(threadId)) {
        if (local.rowId == skipRowId) {
          continue
        }

        append(
          threadId = threadId,
          rowId = local.rowId,
          id = local.workerId?.toString() ?: "row:${local.rowId}",
          timestamp = local.sentAt,
          outgoing = local.mine,
          body = local.body
        )
        count++
      }

      Log.i(TAG, "Seeded the history snapshot with $count message(s) already in thread $threadId")
    }

    private fun append(threadId: Long, rowId: Long, id: String, timestamp: Long, outgoing: Boolean, body: String?) {
      val peer = peerOfThread(threadId) ?: return

      val record = HistoryRecord.create(
        material = material,
        id = id,
        peer = peer,
        timestamp = timestamp,
        outgoing = outgoing,
        body = (body ?: "").toByteArray(Charsets.UTF_8),
        attachments = media.forMessage(rowId),
        random = random
      )

      sync.append(material, record)
    }
  }
}
