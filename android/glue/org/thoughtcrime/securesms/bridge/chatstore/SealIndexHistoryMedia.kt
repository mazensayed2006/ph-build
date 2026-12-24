/*
 * OURS, not theirs. The binding from [HistoryMedia] to the attachments slice's index
 * (`com.devicehealth.app.attach.AttachmentSealIndex`, `feat/attach-pipeline` dfaca639).
 *
 * One row per attachment, written by their uploader and downloader: which message it belongs to,
 * where it is on the worker, and the descriptor that opens it. This class renames nothing and
 * invents nothing - it hands the row's four facts to `HistoryAttachment` as they are.
 *
 * `AttachmentSealIndex` keeps `size` as the stored ciphertext's size and `plainSize` separately, which
 * is the same split the snapshot makes, so neither number is guessed here.
 */

package org.thoughtcrime.securesms.bridge.chatstore

import com.devicehealth.app.attach.AttachmentSealIndex
import org.thoughtcrime.securesms.recovery.HistoryAttachment

/**
 * @param index the attachments slice's table. One instance per app; it opens its own SQLite file, so
 *   constructing it is cheap and holding one is the point.
 */
class SealIndexHistoryMedia(private val index: AttachmentSealIndex) : HistoryMedia {

  override fun forMessage(rowId: Long): List<HistoryAttachment> {
    return index.forMessage(rowId).map { row ->
      HistoryAttachment(
        id = row.meta.mediaKey,
        mime = row.mime,
        size = row.size,
        alg = row.meta.algorithm,
        iv = row.meta.nonce,
        plainSize = row.meta.plainSize
      )
    }
  }
}
