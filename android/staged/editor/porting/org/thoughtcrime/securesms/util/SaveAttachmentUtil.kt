package org.thoughtcrime.securesms.util

/*
 * OURS, not theirs - a two-piece slice of their file, not their file.
 *
 * Their SaveAttachmentUtil is 358 lines and reaches their attachment authority, their storage
 * helpers and their dependency root. The only thing their editor touches is the record it builds at
 * ImageEditorFragment.java:629, so that record is here with the same shape and the same field order.
 * The saving itself lives in our AttachmentSaver.
 */

import android.net.Uri

object SaveAttachmentUtil {

  data class SaveAttachment(
    @JvmField val uri: Uri,
    @JvmField val contentType: String,
    @JvmField val dateSent: Long,
    @JvmField val fileName: String?
  )
}
