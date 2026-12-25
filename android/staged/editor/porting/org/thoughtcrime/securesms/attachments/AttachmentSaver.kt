package org.thoughtcrime.securesms.attachments

/*
 * OURS, not theirs.
 *
 * Their AttachmentSaver is 234 lines that run their attachment database, their progress-card dialog
 * and their permissions flow, and it exists because in their app a save is a job in a queue with a
 * card. Our editor's save is one file, and the picture leaves the editor to the chat either way.
 * This does the same job their file does - put the rendered picture in the device gallery - with the
 * MediaStore API and nothing else. Header is here so nobody mistakes it for their file.
 */

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.fragment.app.Fragment
import io.reactivex.rxjava3.core.Completable
import org.thoughtcrime.securesms.util.SaveAttachmentUtil
import java.io.File

class AttachmentSaver(private val fragment: Fragment) {

  fun saveAttachmentsRx(attachments: Collection<SaveAttachmentUtil.SaveAttachment>): Completable {
    return Completable.fromAction {
      val context = fragment.requireContext()
      for (a in attachments) {
        val name = a.fileName ?: ("image_" + System.currentTimeMillis() + ".jpg")
        val values = ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, name)
          put(MediaStore.MediaColumns.MIME_TYPE, a.contentType)
          if (Build.VERSION.SDK_INT >= 29) {
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
          }
        }
        val collection = if (Build.VERSION.SDK_INT >= 29) {
          MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
          MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val target: Uri = context.contentResolver.insert(collection, values) ?: continue
        context.contentResolver.openOutputStream(target)?.use { out ->
          context.contentResolver.openInputStream(a.uri)?.use { input -> input.copyTo(out) }
        }
      }
    }
  }
}
