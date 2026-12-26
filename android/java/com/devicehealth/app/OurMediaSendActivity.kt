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
 * A clip takes one more screen before it leaves, however it arrived. Their camera records video (a
 * hold on the shutter, or on a volume key), and the page sent every clip - recorded or picked -
 * through their trim screen before uploading it (`__phCamVideo` -> `openVideoEditor`, and
 * `__phPickMedia` -> `phPickedDrainVideos` -> `__phCamVideo` for a clip from the library), because
 * the order matters to the person using it: choose, cut, send, never "it went up the moment the
 * screen opened". A clip now takes that same road here, and the range and the mute it comes back
 * with ride to the upload as their own `TransformProperties`, which their compression job reads to
 * cut the file once. If the trim screen cannot open, the clip goes out as it was recorded rather
 * than nowhere.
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

    /** the item the caller already had (a thumbnail from the strip, a share): edited, not re-picked */
    const val EXTRA_MEDIA = "media"

    const val MODE_CAMERA = "camera"
    const val MODE_GALLERY = "gallery"

    private const val REQ_CAMERA = 41
    private const val REQ_PICK = 42
    private const val REQ_TRIM = 43
    private const val REQ_CAMERA_PERM = 44
    private const val REQ_EDIT = 45

    /* What survives a recreation: the batch a picture is waiting in, and the picture the editor has
       right now. Without them the answer comes back to an activity that no longer remembers asking,
       and a picture he confirmed in the editor is dropped as if he had backed out. */
    private const val STATE_MEDIA = "batch_media"
    private const val STATE_CAPTION = "batch_caption"
    private const val STATE_CLIPS = "batch_clips"
    private const val STATE_PHOTOS = "batch_photos"
    private const val STATE_EDITING = "batch_editing"
    private const val STATE_PENDING = "pending_photo"

    /**
     * A pick part-way through its clips. It lives on the process rather than on the activity because
     * a rotation inside the trim screen would otherwise lose the pictures that came with the clip.
     */
    private var batch: Batch? = null

    /** The only way in: their launcher builds this, with the recipient it was given. */
    fun intent(context: Context, mode: String, recipientId: Long, isReply: Boolean): Intent {
      return Intent(context, OurMediaSendActivity::class.java)
        .putExtra(EXTRA_MODE, mode)
        .putExtra(EXTRA_RECIPIENT, recipientId)
        .putExtra(EXTRA_IS_REPLY, isReply)
    }
  }

  private var recipientId: Long = 0L

  /** the picture the editor has right now, so an answer that outlived its batch still has a file */
  private var pendingPhoto: Pair<String, String>? = null

  /** the phone's language, so a toast on an English phone is not Arabic */
  private fun L(arabic: String, english: String): String =
    if (java.util.Locale.getDefault().language.startsWith("ar")) arabic else english

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    /* a switched-off area closes before it builds anything (android/FEATURE-FLAGS.md) */
    if (FeatureFlags.guard(this, FeatureFlags.MEDIA_PICKER)) {
      return
    }
    Recents.on(this)

    recipientId = intent.getLongExtra(EXTRA_RECIPIENT, 0L)

    /* a recreation (a rotation inside a child screen, or the phone reclaiming this screen while the
       editor holds the picture) must not open a second picker: the child is still there and answers
       this activity when it returns - so what it will answer into is put back before the wait */
    if (savedInstanceState != null) {
      restoreBatch(savedInstanceState)
      return
    }

    /* Their flow, from the attach strip: the thumbnail he tapped goes straight into the editor, and
       only the gallery button opens the gallery. This screen used to open the picker for both. */
    val chosen = intent.getStringArrayListExtra(EXTRA_MEDIA)
    if (!chosen.isNullOrEmpty()) {
      startChosen(chosen)
    } else if (intent.getStringExtra(EXTRA_MODE) == MODE_CAMERA) {
      askCameraThenOpen()
    } else {
      openPicker()
    }
  }

  /**
   * A pick the caller already made, taken through the same steps as one made here: a picture opens in
   * their editor, a clip in their trim screen, and the whole pick leaves as one message.
   *
   * The items are uris, and a content uri has to become a file before their editor can read it - the
   * copy is made here, off the main thread, because it is a whole photo.
   */
  private fun startChosen(uris: List<String>) {
    Thread({
      val waiting = Batch(ArrayList(), "", ArrayDeque())
      for (raw in uris) {
        try {
          val uri = Uri.parse(raw)
          val mime = contentResolver.getType(uri) ?: if (raw.contains(".mp4") || raw.contains(".3gp")) OurVideoClip.MIME else "image/jpeg"
          val path = localPathOf(uri) ?: continue
          if (mime.startsWith("video")) waiting.clips.addLast(path) else waiting.photos.addLast(path to mime)
        } catch (t: Throwable) {
          Log.w(TAG, "a chosen item could not be taken", t)
        }
      }

      runOnUiThread {
        if (waiting.photos.isEmpty() && waiting.clips.isEmpty()) {
          cancelled()
          return@runOnUiThread
        }
        batch = waiting
        if (waiting.photos.isNotEmpty()) editNextPhoto() else trimNextClip()
      }
    }, "media-chosen").start()
  }

  /** A file path for an item that arrived as a uri: a file uri is one already, a content uri is copied. */
  private fun localPathOf(uri: Uri): String? {
    if (uri.scheme == "file") return uri.path
    return try {
      val out = File(cacheDir, "picked-" + System.currentTimeMillis() + "-" + (1000..9999).random() + ".bin")
      contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
      if (out.length() > 0) out.absolutePath else null
    } catch (t: Throwable) {
      Log.w(TAG, "the chosen item could not be copied", t)
      null
    }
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
      val waiting = batch
      if (waiting != null) {
        asRecorded(path)?.let { waiting.media.add(it) }
        trimNextClip()
      } else {
        val clip = asRecorded(path)
        if (clip == null) {
          Trace.mark("media.trim.unreadable")
          Toast.makeText(this, L("المقطع ما اتقريش، جرّب تاني", "The clip could not be read, try again"), Toast.LENGTH_LONG).show()
          cancelled()
        } else {
          deliver(listOf(clip), "")
        }
      }
    }
  }

  @Deprecated("the app's own screens answer with startActivityForResult")
  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    super.onActivityResult(requestCode, resultCode, data)

    /* The trim screen's answer. A clip dropped in it drops out of the pick it came with and the rest
       of the pick still leaves, which is what the page did with a clip he backed out of
       (__phVideoCancel). Like the editor's answer below, it no longer depends on the batch still being
       in memory: a recreation between opening the screen and this answer used to leave it null, and
       the clip he had just cut went nowhere. */
    if (requestCode == REQ_TRIM) {
      Trace.mark(if (resultCode == RESULT_OK) "media.trim.ok" else "media.trim.back")

      val waiting = batch ?: Batch(ArrayList(), "", ArrayDeque()).also { batch = it }
      if (resultCode == RESULT_OK && data != null) {
        val path = data.getStringExtra("path")
        if (!path.isNullOrBlank()) {
          data.getStringExtra("caption")?.takeIf { it.isNotEmpty() }?.let { waiting.caption = it }
          val clip = clipMedia(path, data)
          if (clip == null) {
            Trace.mark("media.trim.unreadable")
            Toast.makeText(this, L("المقطع ما اتقريش، جرّب تاني", "The clip could not be read, try again"), Toast.LENGTH_LONG).show()
          } else {
            waiting.media.add(clip)
          }
        }
      }
      trimNextClip()
      return
    }

    /* The editor's answer. BACK IS NOT SEND.

       His report (15:55): he tapped a picture, it opened in the editor, he pressed the return arrow
       instead of the send arrow, and the picture was sent. This branch used to add the *picked* file
       when the editor answered with anything other than OK - which is exactly a back press - and then
       carry on to the send. The intent was to survive a recreation that lost the batch, but the
       result was that leaving the editor sent what he had just declined to send.

       So: only RESULT_OK with a file adds anything. A back press drops that picture from the batch,
       and when nothing else is queued the whole send is cancelled - the conversation gets
       RESULT_CANCELED, so there is no message row, no attachment row and nothing to resurrect. A
       recreation between the editor opening and this answer no longer matters, because a cancelled
       answer is now the same as no answer: nothing is sent. */
    if (requestCode == REQ_EDIT) {
      Trace.mark(if (resultCode == RESULT_OK) "media.edit.ok" else "media.edit.back")

      val waiting = batch ?: Batch(ArrayList(), "", ArrayDeque()).also { batch = it }
      val photo = waiting.editing ?: pendingPhoto

      if (resultCode == RESULT_OK && data != null) {
        data.getStringExtra("caption")?.takeIf { it.isNotEmpty() }?.let { waiting.caption = it }
        /* the editor answers with the whole batch; the single path is only the fallback */
        val editedList = data.getStringArrayListExtra(MediaEditActivity.EXTRA_PATHS)
        if (editedList != null && editedList.isNotEmpty()) {
          for (each in editedList) {
            val f = File(each)
            if (f.exists() && f.length() > 0L) {
              waiting.media.add(media(f, "image/jpeg", null))
            } else {
              Trace.mark("media.edit.ok-no-file")
            }
          }
          Trace.mark("media.edit.took n=" + editedList.size)
        } else {
          val edited = data.getStringExtra("path")
          val source = if (!edited.isNullOrBlank()) File(edited) else photo?.let { File(it.first) }
          if (source != null) {
            waiting.media.add(media(source, photo?.second ?: "image/jpeg", null))
          } else {
            Trace.mark("media.edit.ok-no-file")
          }
        }
      } else {
        /* he backed out of this picture: it leaves the batch, and it is not queued again */
        Trace.mark("media.edit.dropped")
      }

      waiting.editing = null
      pendingPhoto = null
      editNextPhoto()
      return
    }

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
          /* a picture he just took goes through the editor too: the same screen, the same step */
          val waiting = Batch(ArrayList(), "", ArrayDeque())
          waiting.photos.addLast(path to "image/jpeg")
          batch = waiting
          editNextPhoto()
        }
      }

      REQ_TRIM -> {
        val path = data.getStringExtra("path")
        if (path.isNullOrBlank()) {
          cancelled()
          return
        }

        val clip = clipMedia(path, data)
        if (clip == null) {
          cancelled()
        } else {
          deliver(listOf(clip), data.getStringExtra("caption").orEmpty())
        }
      }

      REQ_PICK -> startPicked(data)

      else -> cancelled()
    }
  }

  /**
   * The picker's answer: a JSON array of the files it copied, plus the caption typed with them.
   *
   * A clip among them takes the same trim screen a recorded one does - the page sent every picked
   * clip through it too (`__phPickMedia` -> `phPickedDrainVideos` -> `__phCamVideo`) - so the
   * pictures and the caption wait in a batch while each clip has its turn, and the whole pick still
   * leaves as one message.
   */
  private fun startPicked(data: Intent) {
    val waiting = Batch(ArrayList(), data.getStringExtra("caption").orEmpty(), ArrayDeque())
    val json = data.getStringExtra("picked")

    if (json != null) {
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

          if (mime.startsWith("video")) waiting.clips.addLast(path) else waiting.photos.addLast(path to mime)
        }
      } catch (t: Throwable) {
        Log.w(TAG, "the picker's answer could not be read", t)
      }
    }

    if (waiting.photos.isEmpty() && waiting.clips.isEmpty()) {
      deliver(waiting.media, waiting.caption)
      return
    }

    batch = waiting
    com.devicehealth.app.Trace.mark("media.batch photos=" + waiting.photos.size + " clips=" + waiting.clips.size)
    if (waiting.photos.isNotEmpty()) editNextPhoto() else trimNextClip()
  }

  /**
   * The next picture of a pick, or the clips once they are all through the editor.
   *
   * Their flow is pick -> editor -> send: the picture opens in the editor before it leaves, so a crop
   * or a caption is decided on the picture itself rather than in the chat. Backing out of the editor
   * does not lose the pick - the file goes as it was picked, which is what the trim screen does for a
   * clip that cannot open.
   */
  /**
   * OURS: ONE EDITOR FOR THE WHOLE PICK, NOT ONE PER PICTURE.
   *
   * He put it exactly: «هو بيفتحلي كذا تاب محرر... مع ان المحرر في خيار ان يفتح كذا صورة ف المرة».
   * Three pictures meant three editor screens, each confirmed on its own, and the rail that their
   * screen already has - the one that counts "2 of 3" - never appeared. The picker was never the
   * problem; this loop was: it took one photo out of the queue and opened a session for it.
   *
   * Now the whole queue goes to the editor at once and the screen shows the batch. The name stays
   * because the callers are the pick's own flow and they mean "the editing step".
   */
  private fun editNextPhoto() {
    val waiting = batch ?: return

    if (waiting.photos.isEmpty()) {
      waiting.editing = null
      trimNextClip()
      return
    }

    val all = ArrayList(waiting.photos)
    waiting.photos.clear()
    waiting.editing = all.firstOrNull()
    pendingPhoto = all.firstOrNull()
    Trace.mark("media.edit.batch n=" + all.size)
    openEditorFor(all.map { it.first })
  }

  private fun openEditorFor(paths: List<String>) {
    try {
      startActivityForResult(
        Intent(this, MediaEditActivity::class.java)
          .putStringArrayListExtra(MediaEditActivity.EXTRA_PATHS, ArrayList(paths))
          .putExtra(MediaEditActivity.EXTRA_PATH, paths.first()),
        REQ_EDIT
      )
    } catch (t: Throwable) {
      Log.w(TAG, "the editor did not open; the pictures go as they were picked", t)
      val waiting = batch
      if (waiting != null) {
        for (each in paths) {
          val f = File(each)
          if (f.exists() && f.length() > 0L) waiting.media.add(media(f, "image/jpeg", null))
        }
        waiting.editing = null
        pendingPhoto = null
        trimNextClip()
      } else {
        cancelled()
      }
    }
  }

  private fun openEditor(path: String) {
    try {
      startActivityForResult(
        Intent(this, MediaEditActivity::class.java).putExtra(MediaEditActivity.EXTRA_PATH, path),
        REQ_EDIT
      )
    } catch (t: Throwable) {
      Log.w(TAG, "the editor did not open; the picture goes as it was picked", t)
      val waiting = batch
      val photo = waiting?.editing
      if (waiting != null && photo != null) {
        waiting.media.add(media(File(photo.first), photo.second, null))
        editNextPhoto()
      } else {
        cancelled()
      }
    }
  }

  /** The next clip of a pick, or the pick itself once they are all through their screens. */
  private fun trimNextClip() {
    val waiting = batch ?: return

    val next = waiting.clips.removeFirstOrNull()
    if (next == null) {
      batch = null
      deliver(waiting.media, waiting.caption)
      return
    }

    openTrim(next)
  }

  /**
   * A clip that came back from their trim screen, as the [Media] their flow reads: the range and the
   * mute ride along as their own `TransformProperties`, which their compressor turns into one cut at
   * upload. Null when the file cannot be read.
   */
  private fun clipMedia(path: String, data: Intent): Media? {
    val file = File(path)
    if (!file.exists() || file.length() == 0L) return null

    val shape = shapeOf(file, OurVideoClip.MIME)
    val plan = OurVideoClip.plan(
      durationMs = shape.duration,
      startMs = data.getLongExtra("trimStart", 0L),
      endMs = data.getLongExtra("trimEnd", 0L),
      muted = data.getBooleanExtra("muted", false),
      high = data.getStringExtra("quality") == "high"
    )

    return media(file, OurVideoClip.MIME, plan?.let { OurVideoClip.properties(it) }, shape)
  }

  /** A clip with nothing chosen about it: it goes as it was recorded, with no properties at all. */
  private fun asRecorded(path: String): Media? {
    val file = File(path)
    if (!file.exists() || file.length() == 0L) return null
    return media(file, OurVideoClip.MIME, null)
  }

  /** A pick's pictures and caption, and the clips that still owe a turn at the trim screen. */
  private class Batch(val media: MutableList<Media>, var caption: String, val clips: ArrayDeque<String>) {
    /** pictures still owing a turn in the editor, oldest first, each with the type it was picked as */
    val photos = ArrayDeque<Pair<String, String>>()

    /** the picture the editor has right now, kept so backing out still sends the file as picked */
    var editing: Pair<String, String>? = null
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
    /* OURS: the other half of "multi-select does not work" - the picker returned N and the send path
       is about to carry M. When N and M disagree, the loss is here, in the per-picture editor turn,
       and not in the picker. */
    com.devicehealth.app.Trace.mark("media.deliver n=" + media.size)
    batch = null

    if (media.isEmpty()) {
      /* a pick that came back empty is a cancel; a picture he confirmed in the editor is not, and it
         must not vanish without a word */
      if (pendingPhoto != null) {
        Trace.mark("media.send.nothing")
        Toast.makeText(this, L("الصورة ما وصلتش للشات، جرّب تاني", "The picture did not reach the chat, try again"), Toast.LENGTH_LONG).show()
      }
      cancelled()
      return
    }

    try {
      /* from(0) throws, and a throw here used to leave a confirmed picture dropped in silence: an
         answer with no recipient in it goes back with UNKNOWN, and the conversation says so out loud */
      val result = MediaSendActivityResult(
        recipientId = if (recipientId == 0L) RecipientId.UNKNOWN else RecipientId.from(recipientId),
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
      Trace.mark("media.send.answer-failed")
      Toast.makeText(this, L("الصورة ما اتبعتتش، جرّب تاني", "The picture was not sent, try again"), Toast.LENGTH_LONG).show()
      setResult(RESULT_CANCELED)
    }

    finish()
  }

  private fun cancelled() {
    batch = null
    pendingPhoto = null
    setResult(RESULT_CANCELED)
    finish()
  }

  /**
   * What the batch holds, so a recreation does not lose a picture that is mid-flight. Their [Media]
   * is Parcelable and the queues are paths, so the whole state fits in a Bundle; a pair is written as
   * "path\nmime" because the mime the file was picked as decides how it goes back out.
   */
  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)

    pendingPhoto?.let { outState.putString(STATE_PENDING, it.first + "\n" + it.second) }

    val waiting = batch ?: return
    outState.putParcelableArrayList(STATE_MEDIA, ArrayList(waiting.media))
    outState.putString(STATE_CAPTION, waiting.caption)
    outState.putStringArrayList(STATE_CLIPS, ArrayList(waiting.clips))
    outState.putStringArrayList(STATE_PHOTOS, ArrayList(waiting.photos.map { it.first + "\n" + it.second }))
    waiting.editing?.let { outState.putString(STATE_EDITING, it.first + "\n" + it.second) }
  }

  @Suppress("DEPRECATION")
  private fun restoreBatch(state: Bundle) {
    pendingPhoto = pairFrom(state.getString(STATE_PENDING))

    val media = state.getParcelableArrayList<Media>(STATE_MEDIA) ?: return
    val waiting = Batch(ArrayList(media), state.getString(STATE_CAPTION).orEmpty(), ArrayDeque())
    state.getStringArrayList(STATE_CLIPS)?.let { waiting.clips.addAll(it) }
    state.getStringArrayList(STATE_PHOTOS)?.forEach { saved -> pairFrom(saved)?.let { waiting.photos.addLast(it) } }
    waiting.editing = pairFrom(state.getString(STATE_EDITING))
    batch = waiting
  }

  private fun pairFrom(saved: String?): Pair<String, String>? {
    if (saved.isNullOrEmpty()) return null
    val split = saved.indexOf('\n')
    if (split <= 0) return Pair(saved, "image/jpeg")
    return Pair(saved.substring(0, split), saved.substring(split + 1).ifEmpty { "image/jpeg" })
  }
}
