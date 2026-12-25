package com.devicehealth.app.voice

/*
 * OURS. A recorded voice note, as the send path wants it.
 *
 * The recording is theirs (`MicrophoneRecorderView` runs the gesture, `AudioRecorder` writes the
 * draft) and the row it becomes is the worker's: `POST /api/send` with `kind: "voice"`, the media
 * key, the size and `durationMs` (`src/api.js`, and `android/ATTACH-PIPELINE.md` for the order an
 * audio clip has to take). Two of those numbers exist only on the phone - the file's size and how
 * long it plays - and the draft carries just the uri and the byte count, so the length is read here
 * from the file that was just written.
 *
 * Nothing in this class sends anything. [attachment] is the exact [OutgoingAttachment] the media
 * send path uploads; the call point is `ConversationFragment.sendVoiceNote`, which builds one of
 * these for every note it sends.
 */

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.devicehealth.app.attach.AttachmentKind
import com.devicehealth.app.attach.MediaBytes
import com.devicehealth.app.attach.MediaDiag
import com.devicehealth.app.attach.OutgoingAttachment

class VoiceNoteOutgoing private constructor(
  val uri: Uri,
  val size: Long,
  val durationMs: Long,
  private val replyTo: Long?
) {

  companion object {
    private const val TAG = "VoiceNoteOutgoing"

    /** What the recorder writes and what the worker files under `kind: "voice"`. */
    const val MIME = "audio/aac"

    fun of(context: Context, uri: Uri, size: Long, replyTo: Long? = null): VoiceNoteOutgoing {
      return VoiceNoteOutgoing(uri, size, durationMs(context, uri), replyTo)
    }

    /**
     * How long the note plays, read from the file itself.
     *
     * A file the platform cannot measure answers 0 rather than a guess: the player measures the clip
     * when it plays it, and a made-up length in the row would be worse than none.
     */
    fun durationMs(context: Context, uri: Uri): Long {
      val retriever = MediaMetadataRetriever()
      return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      } catch (t: Throwable) {
        Log.w(TAG, "the note's length could not be read", t)
        MediaDiag.step("voice.duration", "failed", t.javaClass.simpleName, -1L, MIME)
        0L
      } finally {
        try {
          retriever.release()
        } catch (t: Throwable) {
        }
      }
    }
  }

  /**
   * The bytes, read when the upload starts and again on a retry, never held between the two.
   *
   * Through [MediaBytes], not the resolver: the recorder's draft is a blob uri and this app declares
   * no BlobProvider, so `contentResolver.openInputStream` threw `No content provider` for it - which
   * is the whole of the voice note that answered "the file was not sent, try again" without making
   * a single request. `MediaUtil.getMediaSize` reads the same draft through `PartAuthority` to
   * measure it, which is why the size was right and only the send was not.
   */
  private fun read(context: Context): ByteArray {
    return MediaBytes.read(context, uri)
  }

  /** The file as the media send path takes it: kind `voice`, its own length and size. */
  fun attachment(context: Context): OutgoingAttachment {
    val app = context.applicationContext
    MediaDiag.install(app)
    /* the note as the send path receives it: recorded, measured, about to be read */
    MediaDiag.step("voice.draft", "ok", "dur=" + durationMs, size, MIME)
    return OutgoingAttachment(
      kind = AttachmentKind.VOICE,
      mime = MIME,
      name = uri.lastPathSegment ?: "voice.aac",
      size = size,
      durationMs = durationMs,
      replyTo = replyTo,
      read = { read(app) }
    )
  }
}
