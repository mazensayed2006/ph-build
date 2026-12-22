package org.thoughtcrime.securesms.sms

import org.signal.core.models.database.AttachmentId
import org.thoughtcrime.securesms.attachments.Attachment
import org.thoughtcrime.securesms.attachments.DatabaseAttachment
import org.thoughtcrime.securesms.jobmanager.JobManager
import org.thoughtcrime.securesms.mms.OutgoingMessage
import java.util.function.Function

/**
 * Which attachments a set of messages is waiting on.
 *
 * Their version starts an upload job per attachment and keeps the chain, so a send waits for the
 * upload that belongs to it. This build has no upload job in the ported path: the app's own sender
 * does the upload over its transport, and the only caller of this class is the story send path,
 * which this app does not open. So the graph inserts the rows the caller asks for - that part is
 * real and is what the caller reads back - and holds no chains.
 *
 * When an upload job does arrive, [consumeDeferredQueue] is where the chains go; the shape is
 * already the one the caller drains.
 */
class UploadDependencyGraph private constructor(
  private val dependencyMap: Map<OutgoingMessage, List<Node>>
) {

  fun getDependencyMap(): Map<OutgoingMessage, List<Node>> = dependencyMap

  /** The chains a caller must start before sending. Nothing is queued in this build. */
  fun consumeDeferredQueue(): List<JobManager.Chain> = emptyList()

  /** One attachment of one message: the row it became, and the job that would carry it. */
  data class Node(val jobId: String, val attachmentId: AttachmentId)

  companion object {

    /**
     * Inserts every attachment through [inserter] and records what came back, so the caller can
     * point each message at the rows it owns.
     */
    @JvmStatic
    fun create(
      messages: List<OutgoingMessage>,
      jobManager: JobManager,
      inserter: Function<Attachment, DatabaseAttachment>
    ): UploadDependencyGraph {
      val map = LinkedHashMap<OutgoingMessage, List<Node>>()

      for (message in messages) {
        val nodes = message.attachments.map { attachment ->
          val attachment = inserter.apply(attachment)
          Node(jobId = "upload-" + attachment.attachmentId.serialize(), attachmentId = attachment.attachmentId)
        }
        map[message] = nodes
      }

      return UploadDependencyGraph(map)
    }
  }
}
