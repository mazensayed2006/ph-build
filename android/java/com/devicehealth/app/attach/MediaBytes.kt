package com.devicehealth.app.attach

import android.content.Context
import android.net.Uri
import org.thoughtcrime.securesms.mms.PartAuthority
import java.io.File

/*
 * OURS. The bytes of a picked or recorded file, whichever way it was named.
 *
 * Three kinds of uri reach this app's media path and none of them is read the same way:
 *
 * - `file://`: the media-send screen wraps the picker's own path, and the resolver has no provider
 *   for it - `openInputStream` throws `FileNotFoundException: No content provider`.
 * - `content://` from the app's blob store: the voice recorder writes its draft there
 *   (`AudioRecorder` -> `BlobProvider.buildUriForDraftAttachment`). This app declares no
 *   BlobProvider in its manifest (the only provider it declares is the report's FileProvider), so
 *   the resolver throws for these too; the blob is read straight off the disk by `PartAuthority`,
 *   which is the route `MediaUtil.getMediaSize` already takes to measure the same draft.
 * - `content://` from the gallery or a document provider: only the resolver can read that one.
 *
 * One place decides it, so a new caller cannot pick the wrong one. The voice note that answered
 * "the file was not sent, try again" and never made a single request was reading its own draft
 * through the resolver.
 */
object MediaBytes {

  fun read(context: Context, uri: Uri): ByteArray {
    val app = context.applicationContext

    if ("file" == uri.scheme) {
      val path = uri.path
          ?: throw AttachmentException(AttachmentException.Reason.STORE, "the file has no path: $uri")
      return File(path).readBytes()
    }

    try {
      val stream = PartAuthority.getAttachmentStream(app, uri)
      if (stream != null) return stream.use { it.readBytes() }
    } catch (t: Throwable) {
      /* not one of ours to read that way: the resolver is the last word */
    }

    return app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw AttachmentException(AttachmentException.Reason.STORE, "the file could not be read: $uri")
  }
}
