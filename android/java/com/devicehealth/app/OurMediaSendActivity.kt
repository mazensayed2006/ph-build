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
 * A recorded clip takes one more screen before it leaves. Their camera records video (a hold on the
 * shutter, or on a volume key), and the page sent every clip it recorded through their trim screen
 * before uploading it - `__phCamVideo` -> `openVideoEditor` -> `VideoEditActivity` - because the
 * order matters to the person using it: record, cut, send, never "it went up the moment the screen
 * opened". The clip now takes that same road here, and the range and the mute it comes back with
 * ride to the upload as their own `TransformProperties`, which their compression job reads to cut
 * the file once. If the trim screen cannot open, the clip goes out as it was recorded rather than
 * nowhere.
 *
 * The camera is asked for before it is opened, the way the page's own camera entry did it
 * (MainActivity.startCam): a phone that never granted CAMERA used to open a screen with nothing
 * behind it.
 *
 * Cancelling is cancelling: the conversation gets RESULT_CANCELED and sends nothing. A file that
 * cannot be read is dropped rather than sent as a broken attachment, and an empty answer cancels.
 *
 * It is not exported and has no intent filter: the only caller is `MediaSendLauncher`.
 */

package com.devicehealth.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import org.json.JSONArray
import org.signal.core.models.media.Media
import org.signal.core.models.media.TransformProperties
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
    private const val REQ_TRIM = 43
    private const val REQ_CAMERA_PERM = 44

    /** The only way in: their launcher builds this, with the recipient it was given. */
    fun intent(context: Context, mode: String, recipientId: Long, isReply: Boolean): Intent {
      return Intent(context, OurMediaSendActivity::class.java)
        .putExtra(EXTRA_MODE, mode)
        .putExtra(EXTRA_RECIPIENT, recipientId)
        .putExtra(EXTRA_IS_REPLY, isReply)
    }
  }

  private var recipientId: Long = 0L

  /** the phone's language, so a toast on an English phone is not Arabic */
  private fun L(arabic: String, english: String): String =
    if (java.util.Locale.getDefault().language.startsWith("ar")) arabic else english

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    Recents.on(this)

    recipientId = intent.getLongExtra(EXTRA_RECIPIENT, 0L)

    /* a recreation (a rotation inside a child screen) must not open a second picker: the child is
       still there and answers this activity when it returns */
    if (savedInstanceState != null) return

    if (intent.getStringExtra(EXTRA_MODE) == MODE_CAMERA) askCameraThenOpen() else openPicker()
  }

  /* ---------- the camera, and the permission it needs ---------- */

  /**
   * The camera before the camera: their own screen binds CameraX on open and has nothing to say
   * when the grant is missing, so the ask is here - the same place the page's camera entry made it
   * (MainActivity.startCam, which asks and then opens).
   */
  private fun askCameraThenOpen() {
    val granted = try {
      checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
      true
    }

    if (granted) {
      openCamera()
      return
    }

    try {
      requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA_PERM)
    } catch (t: Throwable) {
      /* no dialog could be raised: opening it anyway is what happened before this ask existed */
      openCamera()
    }
  }

  override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults)

    if (requestCode != REQ_CAMERA_PERM) return

    if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
      openCamera()
    } else {
      /* refused: said out loud, then back to the conversation, which is what the page's own
         camera button did when its ask came back refused (__phCamFail) */
      Toast.makeText(this, L("تعذّر فتح الكاميرا", "Could not open the camera"), Toast.LENGTH_SHORT).show()
      cancelled()
    }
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

  /* ---------- the clip's screen ---------- */

  /**
   * Their trim screen, the one the page opened for every recorded clip. It hands back the path, the
   * range, the mute and the quality it was left on; the range becomes the trim their compressor
   * performs, so the file is cut once, at upload, and not twice.
   */
  private fun openTrim(path: String) {
    try {
      startActivityForResult(Intent(this, VideoEditActivity::class.java).putExtra("path", path), REQ_TRIM)
    } catch (t: Throwable) {
      Log.w(TAG, "the clip's trim screen did not open; the clip goes out as it was recorded", t)
      deliverClip(path, 0L, 0L, false, false, "")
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

        if (data.getStringExtra("kind") == "video") {
          openTrim(path)
        } else {
          deliver(listOf(media(File(path), "image/jpeg", null)), "")
        }
      }

      REQ_TRIM -> {
        val path = data.getStringExtra("path")
        if (path.isNullOrBlank()) {
          cancelled()
          return
        }

        deliverClip(
          path = path,
          startMs = data.getLongExtra("trimStart", 0L),
          endMs = data.getLongExtra("trimEnd", 0L),
          muted = data.getBooleanExtra("muted", false),
          high = data.getStringExtra("quality") == "high",
          caption = data.getStringExtra("caption").orEmpty()
        )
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
        val mime = item.optString("mime").ifEmpty { if (kind == "video") OurVideoClip.MIME else "image/jpeg" }
        out.add(media(file, mime, null))
      }
    } catch (t: Throwable) {
      Log.w(TAG, "the picker's answer could not be read", t)
    }

    return out
  }

  /**
   * A clip that has been through their trim screen: the file as recorded, and what was chosen about
   * it. Nothing chosen means no properties at all, so their compressor takes the clip as it is.
   */
  private fun deliverClip(path: String, startMs: Long, endMs: Long, muted: Boolean, high: Boolean, caption: String) {
    val file = File(path)
    if (!file.exists() || file.length() == 0L) {
      cancelled()
      return
    }

    val shape = shapeOf(file, OurVideoClip.MIME)
    val plan = OurVideoClip.plan(shape.duration, startMs, endMs, muted, high)
    val transform = plan?.let { OurVideoClip.properties(it) }

    deliver(listOf(media(file, OurVideoClip.MIME, transform, shape)), caption)
  }

  /** A file's own numbers: the pixel size for a picture, and the length as well for a clip. */
  private class Shape(val width: Int, val height: Int, val duration: Long)

  private fun shapeOf(file: File, mime: String): Shape {
    if (mime.startsWith("video")) {
      val retriever = MediaMetadataRetriever()
      try {
        retriever.setDataSource(file.absolutePath)
        val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val d = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        return Shape(w, h, d)
      } catch (t: Throwable) {
        Log.w(TAG, "the video's own numbers could not be read", t)
        return Shape(0, 0, 0L)
      } finally {
        try { retriever.release() } catch (t: Throwable) { }
      }
    }

    try {
      val options = BitmapFactory.Options()
      options.inJustDecodeBounds = true
      BitmapFactory.decodeFile(file.absolutePath, options)
      return Shape(options.outWidth, options.outHeight, 0L)
    } catch (t: Throwable) {
      Log.w(TAG, "the picture's own numbers could not be read", t)
      return Shape(0, 0, 0L)
    }
  }

  /**
   * One file, as their [Media] wants it. The size and the pixel size are read from the file rather
   * than guessed: a zero width is a picture their screen cannot lay out.
   */
  private fun media(file: File, mime: String, transform: TransformProperties?, shape: Shape = shapeOf(file, mime)): Media {
    return MediaBuilder.buildMedia(
      uri = Uri.fromFile(file),
      mimeType = mime,
      date = file.lastModified(),
      width = shape.width,
      height = shape.height,
      size = file.length(),
      duration = shape.duration,
      transformProperties = Optional.ofNullable(transform),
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
