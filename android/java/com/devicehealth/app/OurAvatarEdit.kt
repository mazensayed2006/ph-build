package com.devicehealth.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.signal.core.models.media.Media
import org.signal.core.util.PartAuthorityUris
import org.signal.core.util.getParcelableExtraCompat
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.avatar.Avatar
import org.thoughtcrime.securesms.avatar.AvatarPickerStorage
import org.thoughtcrime.securesms.avatar.photo.PhotoEditorActivity
import org.thoughtcrime.securesms.mediasend.AvatarSelectionActivity
import com.devicehealth.app.attach.MediaBytes
import java.io.File
import java.io.FileOutputStream

/**
 * OURS: the profile picture, on THEIR path.
 *
 * Their edit-photo button does not open a media editor. In their tree it is
 * `AvatarPickerActions.LaunchPhotoSelection` -> `AvatarSelectionActivity.getIntentForGallery(context)`
 * (their gallery), and the picked `Media` comes back in `AvatarSelectionActivity.EXTRA_MEDIA`. The
 * picker's view model then writes it into their avatar storage and persists it as an `Avatar.Photo`
 * row, and the edit action launches `PhotoEditorActivity` with that photo - their circular crop
 * editor, the one in his video - which writes the cropped file back into the same storage and returns
 * the updated `Avatar.Photo`.
 *
 * All of that was already ported here (AvatarSelectionActivity, MediaGalleryFragment,
 * AvatarPickerRepository, AvatarPickerStorage, PhotoEditorActivity, PhotoEditorFragment) and nothing
 * in the app called any of it: the profile path cut the picture to a square itself and never opened an
 * editor. This is that chain, as their button runs it, with one entry point per step so the Java side
 * only has to hand over the activity and take the result.
 *
 * ONE DIFFERENCE, forced by this port: the app declares no content provider for the app authority
 * (`content://<app id>/...`), so the storage uris their code builds cannot be opened here. The picked
 * picture is therefore handed to their editor as a file uri in the cache (their editor loads it with
 * Glide, which reads a file happily), and the edited picture is read back from their storage by
 * filename rather than by uri. The row, the file and their crop are exactly theirs.
 */
object OurAvatarEdit {

  /** Step 1: their gallery, the one their edit-photo button opens. */
  @JvmStatic
  fun pick(activity: Activity, requestCode: Int) {
    activity.startActivityForResult(AvatarSelectionActivity.getIntentForGallery(activity), requestCode)
  }

  /**
   * Step 2: the `Media` their gallery returned, into an `Avatar.Photo` row of theirs, and then their
   * editor. The row has to exist before the editor opens: their editor updates it with the cropped
   * file when he is done, and a photo that was never persisted has nothing to update.
   */
  @JvmStatic
  fun openEditorForSelection(activity: Activity, data: Intent?, requestCode: Int,
                             token: String?, after: Runnable?): Boolean {
    val media = data?.getParcelableExtraCompat(AvatarSelectionActivity.EXTRA_MEDIA, Media::class.java)
    if (media == null) {
      diag(activity, "selection", "no-media")
      return false
    }

    CoroutineScope(Dispatchers.IO).launch {
      /* OURS: the read that used to stop the whole flow.

         Their gallery hands the picture back as a `Media` whose uri is one of THEIR uris - a blob
         (`content://<app id>.blob/...`), which this app serves no provider for. The resolver throws
         for it, `persist` answered null, and this coroutine ended there: no editor, no preview, no
         upload, and not one word on the screen. That is "changing the picture does nothing" (his
         report, 251238421-adjacent, twice).

         MediaBytes is the reader that knows all three shapes - the file, the blob on disk, and the
         provider's own - so the picture is read here whatever their gallery named it with. */
      val bytes = try {
        MediaBytes.read(activity, media.uri)
      } catch (t: Throwable) {
        android.util.Log.w("OurAvatarEdit", "the picked picture could not be read", t)
        null
      }

      if (bytes == null || bytes.isEmpty()) {
        diag(activity, "picked", "failed")
        withContext(Dispatchers.Main) { NativePicture.fallbackAsk(activity, null, token, after) }
        return@launch
      }
      diag(activity, "picked", "ok:" + bytes.size)

      val photo = persist(activity, bytes)
      withContext(Dispatchers.Main) {
        if (photo == null) {
          diag(activity, "persist", "failed")
          /* their storage refused the row: the picture still goes on to the preview and the
             upload, instead of the flow ending in silence */
          NativePicture.fallbackAsk(activity, bytes, token, after)
          return@withContext
        }
        diag(activity, "persist", "ok")
        try {
          activity.startActivityForResult(PhotoEditorActivity.Contract().createIntent(activity, photo), requestCode)
          diag(activity, "editor", "opened")
        } catch (t: Throwable) {
          android.util.Log.w("OurAvatarEdit", "their photo editor did not open", t)
          diag(activity, "editor", "failed:" + t.javaClass.simpleName)
          NativePicture.fallbackAsk(activity, bytes, token, after)
        }
      }
    }
    return true
  }

  /** the picked picture as a row of theirs, with the bytes in this app's cache so their editor can read it */
  private fun persist(context: Context, bytes: ByteArray): Avatar.Photo? {
    return try {
      val file = File(context.cacheDir, "avatar-pick-" + System.currentTimeMillis() + ".jpg")
      FileOutputStream(file).use { output -> output.write(bytes) }
      val picked = Avatar.Photo(Uri.fromFile(file), file.length(), Avatar.DatabaseId.NotSet)
      /* their own two writes, the ones AvatarPickerRepository.persistAvatarForSelf makes: the row,
         then the usage mark */
      val avatars = SignalDatabase.avatarPicker
      val saved = avatars.saveAvatarForSelf(picked)
      avatars.markUsage(saved)
      saved as? Avatar.Photo
    } catch (t: Throwable) {
      android.util.Log.w("OurAvatarEdit", "the picked picture could not be prepared for their editor", t)
      null
    }
  }

  /* one row in the worker's diag table, rid "avatar": this half of the picture path, step by step */
  private fun diag(context: Context, step: String, detail: String) {
    try {
      com.devicehealth.app.chat.AvatarDiag.mark(context, step, detail)
    } catch (t: Throwable) {
      /* the report is best effort; the picture is not */
    }
  }

  /**
   * Step 3: the edited photo their editor returned, as the bytes that go up. Their editor wrote the
   * cropped file into their avatar-picker storage, so this only reads that file.
   */
  @JvmStatic
  fun editedBytes(context: Context, data: Intent?): ByteArray? {
    if (data == null) return null
    val photo = PhotoEditorActivity.Contract().parseResult(Activity.RESULT_OK, data) ?: return null
    /* their editor answers with their own storage uri. The file is read by name when it is there,
       and by MediaBytes when it is not - the same three shapes every other picked picture comes
       back as on this port. */
    try {
      val name = PartAuthorityUris.getFilename(photo.uri)
      val bytes = AvatarPickerStorage.read(context, name).use { it.readBytes() }
      if (bytes.isNotEmpty()) {
        diag(context, "edited", "storage:" + bytes.size)
        return bytes
      }
    } catch (t: Throwable) {
      android.util.Log.w("OurAvatarEdit", "the edited picture is not in their storage by name", t)
    }
    return try {
      val bytes = MediaBytes.read(context, photo.uri)
      diag(context, "edited", "media:" + bytes.size)
      bytes
    } catch (t: Throwable) {
      android.util.Log.w("OurAvatarEdit", "the edited picture could not be read", t)
      diag(context, "edited", "unreadable:" + t.javaClass.simpleName)
      null
    }
  }
}
