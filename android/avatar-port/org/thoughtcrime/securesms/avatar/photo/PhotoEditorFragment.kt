package org.thoughtcrime.securesms.avatar.photo

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.setFragmentResult
import org.signal.core.util.ThreadUtil
import org.signal.core.util.concurrent.SignalExecutors
import com.devicehealth.app.R
import org.thoughtcrime.securesms.avatar.Avatar
import org.thoughtcrime.securesms.avatar.AvatarBundler
import org.thoughtcrime.securesms.avatar.AvatarPickerStorage
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.scribbles.ImageEditorFragment

class PhotoEditorFragment : Fragment(R.layout.avatar_photo_editor_fragment), ImageEditorFragment.Controller {

  override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
    val args = PhotoEditorActivityArgs.fromBundle(requireArguments())
    val photo = AvatarBundler.extractPhoto(args.photoAvatar)
    val imageEditorFragment = ImageEditorFragment.newInstanceForAvatarEdit(photo.uri)

    childFragmentManager.commit {
      add(R.id.fragment_container, imageEditorFragment, IMAGE_EDITOR)
    }
  }

  override fun onTouchEventsNeeded(needed: Boolean) {
  }

  override fun onRequestFullScreen(fullScreen: Boolean, hideKeyboard: Boolean) {
  }

  override fun onDoneEditing() {
    val args = PhotoEditorActivityArgs.fromBundle(requireArguments())
    val app = requireContext().applicationContext
    val host = requireActivity()
    val editor = childFragmentManager.findFragmentByTag(IMAGE_EDITOR) as? ImageEditorFragment

    SignalExecutors.BOUNDED.execute {
      /* OURS: this block used to run with no error handling at all, and its last line is the only
         thing that ever answers the screen that opened this editor. Five steps can throw on this
         port - the render, the blob's size, the blob's stream, the avatar storage write, the row
         update - and any one of them ended the block before `setFragmentResult`, so the editor never
         returned a result: the person was left on the editor, backed out, and changing the profile
         picture did nothing at all, with nothing on the screen and nothing in the report
         (build 16b74d2e).

         Now every one of them is caught, the failure is a row in the report, and the result is
         always handed back - the cropped picture when it worked, the picture we were given when it
         did not, so the flow goes on instead of vanishing. */
      var cropped: Avatar.Photo? = null
      try {
        val rendered = editor?.renderToSingleUseBlob() ?: throw IllegalStateException("the editor is gone")
        diag(app, "crop.render", "ok")
        val size = AppDependencies.blobs.getFileSize(rendered) ?: 0
        val inputStream = AppDependencies.blobs.getStream(app, rendered)
        val onDiskUri = AvatarPickerStorage.save(app, inputStream)
        val photo = AvatarBundler.extractPhoto(args.photoAvatar)
        val newPhoto = photo.copy(uri = onDiskUri, size = size)

        SignalDatabase.avatarPicker.update(newPhoto)
        AppDependencies.blobs.delete(app, photo.uri)
        cropped = newPhoto
        diag(app, "crop.save", "ok:" + size)
      } catch (t: Throwable) {
        android.util.Log.w("PhotoEditorFragment", "the cropped picture could not be saved", t)
        diag(app, "crop.save", "failed:" + t.javaClass.simpleName)
      }

      val result = cropped ?: try {
        AvatarBundler.extractPhoto(args.photoAvatar)
      } catch (t: Throwable) {
        null
      }

      if (result == null) {
        diag(app, "crop.result", "failed")
        ThreadUtil.runOnMain { host.finishAfterTransition() }
        return@execute
      }
      ThreadUtil.runOnMain {
        setFragmentResult(REQUEST_KEY_EDIT, AvatarBundler.bundlePhoto(result))
      }
    }
  }

  /* one row in the worker's diag table, rid "avatar": the crop and the write, step by step */
  private fun diag(context: android.content.Context, step: String, detail: String) {
    try {
      com.devicehealth.app.chat.AvatarDiag.mark(context, step, detail)
    } catch (t: Throwable) {
      /* the report is best effort; the picture is not */
    }
  }

  override fun onCancelEditing() {
    requireActivity().finishAfterTransition()
  }

  override fun restoreState() {
  }

  override fun onMainImageLoaded() {
  }

  override fun onMainImageFailedToLoad() {
  }

  companion object {
    const val REQUEST_KEY_EDIT = "org.thoughtcrime.securesms.avatar.photo.EDIT"

    private const val IMAGE_EDITOR = "image_editor"
  }
}
