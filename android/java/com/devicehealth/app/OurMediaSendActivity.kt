/*
 * OURS. The join between their media-send entry point and this app's own camera and picker.
 *
 * The conversation screen asks for media through `MediaSendLauncher` (camera, gallery, editor) and
 * reads the answer back as a `MediaSendActivityResult`. Their media-send screens are not in this
 * tree, so that launcher had nothing to point at and returned an empty intent: the attach button did
 * nothing at all.
 *
 * This activity is what it points at now. It opens the app's own screens - `CameraActivity` and
 * `MediaPickerActivity`, the same two the page already uses - and turns their answers into the one
 * shape the conversation expects:
 *
 * - a `Media` per picked file, built through their own `MediaBuilder`, with the mime type, size,
 *   pixel size and video duration read from the file itself;
 * - a `MediaSendActivityResult` carrying that list, the picker's caption as the message body, the
 *   one-to-one send type this app has, and no story, view-once, mention or body range.
 *
 * Cancelling is cancelling: the conversation gets RESULT_CANCELED and sends nothing. A file that
 * cannot be read is dropped rather than sent as a broken attachment, and an empty answer cancels.
 *
 * It is not exported and has no intent filter: the only caller is `MediaSendLauncher`.
 */

package com.devicehealth.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.util.Log
import org.json.JSONArray
import org.signal.core.models.media.Media
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.conversation.MessageSendType
import org.thoughtcrime.securesms.database.model.StoryType
import org.thoughtcrime.securesms.mediasend.MediaSendActivityResult
import org.thoughtcrime.securesms.mediasend.v2.MediaBuilder
import java.io.File
import java.util.Optional

class OurMediaSendActivity : Activity() {

  companion object {
    private const val TAG = "OurMediaSend"

    const val EXTRA_MODE = "mode"
    const val EXTRA_RECIPIENT = "recipient"
    const val EXTRA_IS_REPLY = "is_reply"

    const val MODE_CAMERA = "camera"
    const val MODE_GALLERY = "gallery"

    private const val REQ_CAMERA = 41
    private const val REQ_PICK = 42

    /** The only way in: their launcher builds this, with the recipient it was given. */
    fun intent(context: Context, mode: String, recipientId: Long, isReply: Boolean): Intent {
      return Intent(context, OurMediaSendActivity::class.java)
        .putExtra(EXTRA_MODE, mode)
        .putExtra(EXTRA_RECIPIENT, recipientId)
        .putExtra(EXTRA_IS_REPLY, isReply)
    }
  }

  private var recipientId: Long = 0L

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    Recents.on(this)

    recipientId = intent.getLongExtra(EXTRA_RECIPIENT, 0L)

    /* a recreation (a rotation inside a child screen) must not open a second picker: the child is
       still there and answers this activity when it returns */
    if (savedInstanceState != null) return

    if (intent.getStringExtra(EXTRA_MODE) == MODE_CAMERA) openCamera() else openPicker()
  }

  private fun openCamera() {
    try {
      startActivityForResult(Intent(this, CameraActivity::class.java), REQ_CAMERA)
    } catch (t: Throwable) {
      Log.w(TAG, "the camera did not open; the picker takes its place", t)
      openPicker()
    }
  }

  private fun openPicker() {
    try {
      startActivityForResult(Intent(this, MediaPickerActivity::class.java), REQ_PICK)
    } catch (t: Throwable) {
      Log.w(TAG, "the picker did not open", t)
      cancelled()
    }
  }

  @Deprecated("the app's own screens answer with startActivityForResult")
  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    super.onActivityResult(requestCode, resultCode, data)

    if (resultCode != RESULT_OK || data == null) {
      cancelled()
      return
    }

    when (requestCode) {
      REQ_CAMERA -> {
        /* the camera's own gallery button: the same picker, not a second camera */
        if (data.getStringExtra("kind") == "gallery") {
          openPicker()
          return
        }

        val path = data.getStringExtra("path")
        if (path.isNullOrBlank()) {
          cancelled()
          return
        }

        val video = data.getStringExtra("kind") == "video"
        deliver(listOf(media(File(path), if (video) "video/mp4" else "image/jpeg")), "")
      }

      REQ_PICK -> deliver(picked(data), data.getStringExtra("caption").orEmpty())

      else -> cancelled()
    }
  }

  /** The picker's answer: a JSON array of the files it copied, plus the caption typed with them. */
  private fun picked(data: Intent): List<Media> {
    val out = ArrayList<Media>()
    val json = data.getStringExtra("picked") ?: return out

    try {
      val array = JSONArray(json)
      for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        val path = item.optString("path")
        if (path.isEmpty()) continue

        val file = File(path)
        if (!file.exists() || file.length() == 0L) continue

        val kind = item.optString("kind")
        val mime = item.optString("mime").ifEmpty { if (kind == "video") "video/mp4" else "image/jpeg" }
        out.add(media(file, mime))
      }
    } catch (t: Throwable) {
      Log.w(TAG, "the picker's answer could not be read", t)
    }

    return out
  }

  /**
   * One file, as their [Media] wants it. The size and the pixel size are read from the file rather
   * than guessed: a zero width is a picture their screen cannot lay out.
   */
  private fun media(file: File, mime: String): Media {
    var width = 0
    var height = 0
    var duration = 0L

    if (mime.startsWith("video")) {
      val retriever = MediaMetadataRetriever()
      try {
        retriever.setDataSource(file.absolutePath)
        width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      } catch (t: Throwable) {
        Log.w(TAG, "the video's own numbers could not be read", t)
      } finally {
        try { retriever.release() } catch (t: Throwable) { }
      }
    } else {
      try {
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.absolutePath, options)
        width = options.outWidth
        height = options.outHeight
      } catch (t: Throwable) {
        Log.w(TAG, "the picture's own numbers could not be read", t)
      }
    }

    return MediaBuilder.buildMedia(
      uri = Uri.fromFile(file),
      mimeType = mime,
      date = file.lastModified(),
      width = width,
      height = height,
      size = file.length(),
      duration = duration,
      fileName = Optional.of(file.name)
    )
  }

  /** The answer the conversation reads: one list of files, one body, one send type. */
  private fun deliver(media: List<Media>, body: String) {
    if (media.isEmpty()) {
      cancelled()
      return
    }

    try {
      val result = MediaSendActivityResult(
        recipientId = RecipientId.from(recipientId),
        nonUploadedMedia = media,
        body = body,
        messageSendType = MessageSendType.SignalMessageSendType,
        isViewOnce = false,
        mentions = emptyList(),
        bodyRanges = null,
        storyType = StoryType.NONE
      )

      setResult(RESULT_OK, Intent().putExtra(MediaSendActivityResult.EXTRA_RESULT, result))
    } catch (t: Throwable) {
      Log.w(TAG, "the answer could not be handed back", t)
      setResult(RESULT_CANCELED)
    }

    finish()
  }

  private fun cancelled() {
    setResult(RESULT_CANCELED)
    finish()
  }
}
