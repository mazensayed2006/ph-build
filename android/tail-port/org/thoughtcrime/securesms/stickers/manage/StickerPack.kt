/*
 * Ported verbatim from Signal-Android 8.40.2 (c05596c).
 *
 * DECLARED EDIT: this class has no file of its own in their tree. It is declared at the end of
 * StickerManagementViewModel.kt (lines 295-309), so the declaration is lifted into this file
 * unchanged, in the same package, with the three imports it needs. Nothing else from that file
 * came with it: the view model, its UI state, its prompt and confirmation types stay behind.
 */

package org.thoughtcrime.securesms.stickers.manage

import org.thoughtcrime.securesms.database.model.StickerPackId
import org.thoughtcrime.securesms.database.model.StickerPackKey
import org.thoughtcrime.securesms.database.model.StickerPackRecord

data class StickerPack(
  val record: StickerPackRecord,
  val isBlessed: Boolean,
  val downloadStatus: DownloadStatus
) {
  val id = StickerPackId(record.packId)
  val key = StickerPackKey(record.packKey)
  val isInstalled = record.isInstalled

  sealed class DownloadStatus {
    data object NotDownloaded : DownloadStatus()
    data object InProgress : DownloadStatus()
    data object Downloaded : DownloadStatus()
  }
}
