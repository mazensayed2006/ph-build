package com.devicehealth.app.attach

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.devicehealth.app.Trace
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.audio.AudioHash
import org.thoughtcrime.securesms.attachments.TombstoneAttachment
import org.thoughtcrime.securesms.attachments.UriAttachment
import org.thoughtcrime.securesms.bridge.chatstore.MessageMedia
import org.thoughtcrime.securesms.bridge.chatstore.WorkerMessage
import org.thoughtcrime.securesms.database.AttachmentTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.database.model.databaseprotos.AudioWaveFormData
import org.thoughtcrime.securesms.dependencies.AppDependencies
import okio.ByteString
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/*
 * OURS. The attachment row a message with media needs, and the file behind it.
 *
 * The Worker sends a message with `mediaKey` / `mediaType` / `mediaSize`; the bubble draws a picture
 * from their `attachment` table, and the full-screen viewer opens the attachment by id
 * (`MediaViewerRepository.getInitialItem`). So a message with media needs a second row, keyed to the
 * message row, with real data behind it - not just a key.
 *
 * The order here is download first, row second:
 *
 * 1. `GET /api/media/<key>` through [AttachmentTransport] - the bytes exactly as the Worker holds
 *    them, which are the sealed bytes the page uploaded;
 * 2. open them with the [AttachmentCipher] (the conversation key, see `MediaCipher`);
 * 3. write the plain file into this app's own attachment cache, atomically;
 * 4. insert the attachment row through their own entry point, with a `file://` uri, which their
 *    `insertAttachmentWithData` copies into their data directory and hashes. The row is
 *    `TRANSFER_PROGRESS_DONE` from the first moment, because the file is already here.
 *
 * The other order - row first, then fetch - is what their own download job does, and it needs their
 * CDN, their job queue and their pointer format. A row written before the file exists would sit in
 * the thread as an undownloadable attachment, and tapping it would do nothing.
 *
 * A file that will not open is never shown: it is logged, the row is not written, and the reason is
 * in the report (`media.row.failed` in Trace).
 */
class WorkerMedia(
    private val context: Context,
    private val transport: AttachmentTransport,
    private val cipher: () -> AttachmentCipher,
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
) : MessageMedia {

    private val TAG = Log.tag(WorkerMedia::class.java)

    private val dir = File(context.filesDir, "worker-media").apply { mkdirs() }

    /* ONE ATTEMPT PER KEY AT A TIME, AND A FAILING KEY WAITS.
     *
     * The sync pass hands every row it reads to write() every five seconds, and every download runs on
     * this object's single thread. A row that fails slowly therefore queued a fresh copy of itself on
     * every pass: at the sixty-second ceiling that is twelve tasks a minute arriving against a thread
     * that drains less than one, and the queue grows for as long as the failure lasts - which is the
     * shape behind "the pictures never arrive" even after the network comes back. The in-flight set
     * makes the pass a no-op while an attempt is running, and the backoff makes a failing key wait 5,
     * 10, 20, then 30 seconds, so a dead file costs one attempt per half minute instead of one per pass.
     */
    private val inFlight = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val failures = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val notBefore = java.util.concurrent.ConcurrentHashMap<String, Long>()

    override fun write(threadId: Long, rowId: Long, message: WorkerMessage) {
        val key = message.mediaKey?.takeIf { it.isNotEmpty() }
        if (key == null) {
            /* OURS: A TEXT HAS NO MEDIA KEY AND THAT IS NOT A FAULT.
               This row used to be written for every row the sync handed over, so eleven text messages
               arriving in one pass produced eleven `receive skipped no-key` rows and read as "the
               sender is not writing the media key" - the buttons track spent a cycle on that. The row
               is now written only for a row that IS media and has no key: an image, a video or a file
               whose attach never landed. Voice travels with its key on the row itself
               (AttachmentUploader's sendWithMedia path), so an empty key there is equally a real gap.
            */
            /* the wire names, spelled here: this file holds the bridge's WorkerMessage, not the
               network one, and the bridge model has no kind constants */
            val k = message.kind
            if (k == "image" || k == "video" || k == "file" || k == "voice") {
                MediaDiag.step("receive", "skipped", "no-key", -1L, message.mediaType ?: "", message.id)
            }
            return
        }

        /* the key is in a page the phone just read, so the worker holds it: this is where a file that
           came back stops being written off */
        com.devicehealth.app.attach.GoneMedia.alive(context, key)
        if (inFlight.putIfAbsent(key, true) != null) {
            MediaDiag.step("receive", "skipped", "in-flight", -1L, message.mediaType ?: "", message.id)
            return
        }
        val waitUntil = notBefore[key] ?: 0L
        if (System.currentTimeMillis() < waitUntil) {
            inFlight.remove(key)
            MediaDiag.step("receive", "skipped", "backoff", -1L, message.mediaType ?: "", message.id)
            return
        }

        Trace.mark("media.row")
        MediaDiag.step("receive", "ok", "row", -1L, message.mediaType ?: "", message.id)
        io.execute {
            try {
                /* ONE LINE PER HOP, WITH ITS MILLISECONDS. A voice note that "takes ages" to arrive
                   could be the download, the open, the file write or the row, and the report could not
                   tell them apart. These are plain marks with a duration rather than enter/exit, so a
                   hop that throws cannot leave a step open on this thread. */
                val downloadAt = System.currentTimeMillis()
                val seal = try {
                    transport.download(key, message.mediaType, { _, _ -> }, { false })
                } catch (e: AttachmentException) {
                    MediaDiag.step("receive.download", "failed", e.reason.name.lowercase(),
                        -1L, message.mediaType ?: "", message.id)
                    if (e.reason == AttachmentException.Reason.GONE) {
                        /* THE SECOND 404 IS THE ONE THAT WRITES THE FILE OFF. One 404 used to be final,
                           and a file the worker merely could not serve that minute - a store fault, a
                           routing 404 after a deploy - was lost for good. The first one counts a
                           strike and fails this attempt (the backoff above keeps it from being asked
                           again immediately); the next 404, on a later pass, remembers the key and
                           writes the dead row. */
                        val strikes = GoneMedia.strike(context, key)
                        if (strikes < 2) {
                            MediaDiag.step("receive.download", "info", "gone, strike " + strikes,
                                -1L, message.mediaType ?: "", message.id)
                            throw e
                        }
                        GoneMedia.remember(context, key)
                        writeGone(context, threadId, rowId, message, key)
                        return@execute
                    }
                    throw e
                }
                Trace.mark("media.receive.download " + (System.currentTimeMillis() - downloadAt) + "ms")
                MediaDiag.step("receive.download", "ok", seal.algorithm,
                    seal.bytes.size.toLong(), message.mediaType ?: "", message.id)
                /* the conversation key, the same one every file on the worker was sealed with:
                   ECDH between the two identity keys, then HKDF */
                val openAt = System.currentTimeMillis()
                val plain = MediaPipeline.open(seal) ?: cipher().open(seal)
                Trace.mark("media.receive.open " + (System.currentTimeMillis() - openAt) + "ms")
                if (plain == null) {
                    MediaDiag.step("receive.open", "failed",
                        /* OURS: this said "no-key", which is the EMPTY default of lastKeyFailure() -
                           it was printed when the pipeline had no reason to give, so it claimed the
                           key was missing when the real row was the cipher's own
                           "open failed wrong-key-or-tampered" beside it. Say that instead. */
                        MediaPipeline.lastKeyFailure().ifEmpty { "pipeline-silent: the cipher's own open row carries the reason" },
                        seal.bytes.size.toLong(), message.mediaType ?: "", message.id)
                    throw AttachmentException(AttachmentException.Reason.NO_KEY, "the file did not open")
                }
                MediaDiag.step("receive.open", "ok", seal.algorithm,
                    plain.size.toLong(), message.mediaType ?: "", message.id)

                val mime = message.mediaType ?: guessMime(key, message.kind)
                val file = writeFile(key, mime, plain)
                MediaDiag.step("receive.write", "ok", "", plain.size.toLong(), mime, message.id)
                val (width, height) = dimensions(file, plain, mime)
                MediaDiag.step("receive.dimensions", "ok", width.toString() + "x" + height,
                    plain.size.toLong(), mime, message.id)

                val attachment = UriAttachment(
                    dataUri = Uri.fromFile(file),
                    contentType = mime,
                    transferState = AttachmentTable.TRANSFER_PROGRESS_DONE,
                    size = plain.size.toLong(),
                    width = width,
                    height = height,
                    fileName = fileName(key, mime, message.kind),
                    fastPreflightId = null,
                    voiceNote = message.kind == KIND_VOICE,
                    borderless = false,
                    videoGif = false,
                    quote = false,
                    quoteTargetContentType = null,
                    /* the words, opened - not the `E4:` envelope the wire carries */
                    caption = com.devicehealth.app.chat.BodySeal.open(context, message.body)
                        ?: message.body.takeIf { !com.devicehealth.app.chat.BodySeal.isSealed(it) },
                    stickerLocator = null,
                    blurHash = null,
                    audioHash = audioHashFor(message, file, mime),
                    transformProperties = null
                )

                /* ONE ROW PER MESSAGE, HOWEVER MANY TIMES THIS RUNS. The worker re-ran five times
                   for one message in 27 seconds on his device (`receive.row ok msg:32` five times),
                   and insertAttachmentsForMessage always INSERTS - so the thread grew a row per run
                   and would draw the same video five times. The write is idempotent on the message
                   id now: whatever rows the message already has are replaced by this one. */
                try {
                    val already = SignalDatabase.attachments.getAttachmentsForMessage(rowId)
                    if (already.isNotEmpty()) {
                        SignalDatabase.attachments.deleteAttachmentsForMessage(rowId)
                        MediaDiag.step("receive.row", "info", "replaced " + already.size + " existing row(s) for the same message")
                    }
                } catch (t: Throwable) {
                    MediaDiag.step("receive.row", "failed", "replace: " + t.javaClass.simpleName +
                        (t.message?.let { ": " + it } ?: ""))
                }
                SignalDatabase.attachments.insertAttachmentsForMessage(rowId, listOf(attachment), emptyList())
                MediaDiag.step("receive.row", "ok", "", plain.size.toLong(), mime, rowId)
                /* the bubble reads its picture from this row; a row that is here and a bubble that
                   is empty is a different failure from a file that never arrived, and this is the
                   line that tells them apart */
                /* NOT A RENDER. This line used to read `receive.render ok` and it rendered nothing:
                   it is printed right after the row is written, with the literal text "row-ready".
                   A render that reports ok while the screen stays empty is exactly the reading that
                   cost us hours, so the row is named for what it is - the row is ready - and the
                   real draw is marked by the view that draws it (`media.bubble.drawn`). */
                MediaDiag.step("receive.row.ready", "ok", "the row is written; the bubble has not been asked to draw yet", plain.size.toLong(), mime, rowId)

                try {
                    AppDependencies.databaseObserver.notifyAttachmentUpdatedObservers()

                    /* OURS: the conversation, and the row, and this is the line that was missing.

                       The message row was written and announced by the store before this method ran -
                       the download, the open and the file all happen afterwards, on this thread - so
                       the bubble was built for a message with no media. The attachment landing told
                       only the attachment observers, and nothing in the conversation registers one
                       (the backup screen and the media viewer are the only two in the tree). So the
                       row was in the database with its picture and the screen kept the empty bubble
                       it had drawn (her device, message 877: `receive.row ok msg=10` and nothing on
                       the screen).

                       These two are what their own download path calls when an attachment arrives. */
                    AppDependencies.databaseObserver.notifyMessageUpdateObservers(MessageId(rowId))
                    AppDependencies.databaseObserver.notifyConversationListeners(threadId)
                    MediaDiag.step("receive.notify", "ok", "row+thread", plain.size.toLong(), mime, rowId)
                } catch (t: Throwable) {
                    Log.w(TAG, "Could not tell the conversation that row $rowId has its media", t)
                    MediaDiag.step("receive.notify", "failed", t.javaClass.simpleName,
                        plain.size.toLong(), mime, rowId)
                }

                Trace.mark("media.row.done")
                failures.remove(key)
                notBefore.remove(key)
            } catch (t: Throwable) {
                /* a picture that did not arrive must not take the message with it: the row is already
                   in the thread, and the reason is in the report */
                Log.w(TAG, "Could not attach the media of Worker message ${message.id} to row $rowId", t)
                Trace.mark("media.row.failed")
                val n = (failures[key] ?: 0) + 1
                failures[key] = n
                val waitMs = minOf(30_000L, 5_000L * (1L shl minOf(n - 1, 3)))
                notBefore[key] = System.currentTimeMillis() + waitMs
                MediaDiag.step("receive", "failed",
                    ((t as? AttachmentException)?.reason?.name?.lowercase() ?: ("throwable:" + t.javaClass.simpleName))
                        + " retry-in " + (waitMs / 1000) + "s",
                    -1L, message.mediaType ?: "", message.id)
            } finally {
                inFlight.remove(key)
            }
        }
    }

    /**
     * A dead row for a file the worker does not hold.
     *
     * Their own vocabulary: `TRANSFER_PROGRESS_PERMANENT_FAILURE` is a slide that will not be
     * downloaded again, and their transfer controls draw no retry for it
     * (`TransferControls.kt:259`). The caption is a plain sentence, so the bubble reads as a file that
     * is not there rather than as an empty box or a refresh arrow.
     */
    private fun writeGone(context: Context, threadId: Long, rowId: Long, message: WorkerMessage, key: String) {
        try {
            val mime = message.mediaType ?: guessMime(key, message.kind)
            val dead = TombstoneAttachment(
                contentType = mime,
                incrementalMac = null,
                incrementalMacChunkSize = null,
                width = 0,
                height = 0,
                caption = context.getString(com.devicehealth.app.R.string.media_unavailable),
                fileName = fileName(key, mime, message.kind),
                blurHash = null,
                voiceNote = message.kind == KIND_VOICE,
                borderless = false,
                gif = false,
                stickerLocator = null,
                quote = false,
                quoteTargetContentType = null,
                uuid = null,
                audioHash = null
            )
            val already = SignalDatabase.attachments.getAttachmentsForMessage(rowId)
            if (already.isNotEmpty()) {
                SignalDatabase.attachments.deleteAttachmentsForMessage(rowId)
            }
            SignalDatabase.attachments.insertAttachmentsForMessage(rowId, listOf(dead), emptyList())
            MediaDiag.step("receive.row.gone", "ok", "the worker does not hold this key", 0L, mime, rowId)
            AppDependencies.databaseObserver.notifyAttachmentUpdatedObservers()
            AppDependencies.databaseObserver.notifyMessageUpdateObservers(MessageId(rowId))
            AppDependencies.databaseObserver.notifyConversationListeners(threadId)
            Trace.mark("media.row.gone")
        } catch (t: Throwable) {
            MediaDiag.step("receive.row.gone", "failed", t.javaClass.simpleName,
                0L, message.mediaType ?: "", rowId)
            Log.w(TAG, "Could not write the dead row for $key", t)
        }
    }

    /**
     * The note's length, in the row the bubble reads it from.
     *
     * Their voice bubble takes both its duration and its wave form from the attachment's audio hash: the
     * footer prints `audioHash.durationSeconds` and `AudioView` asks `AudioWaveForms` for the bars. This
     * used to write `audioHash = null`, so a voice note arrived with no length and an empty line where
     * the wave form should be - nothing was wrong with the file, the row simply carried no facts about
     * it. The length is the sender's own number (`durationMs`, which the recorder measured) and, when the
     * Worker does not have it, the file's.
     *
     * The wave form bytes stay empty on purpose: an empty sender-provided wave form is what makes their
     * generator compute the bars from the file itself, and it caches the result on the row.
     */
    private fun audioHashFor(message: WorkerMessage, file: File, mime: String): AudioHash? {
        if (!mime.startsWith("audio/")) return null

        val durationMs = message.durationMs?.takeIf { it > 0 } ?: durationMsOf(file)
        if (durationMs <= 0) return null

        return AudioHash(
            AudioWaveFormData.Builder()
                .durationUs(durationMs * 1000L)
                .waveForm(ByteString.EMPTY)
                .senderProvided(false)
                .build()
        )
    }

    /** How long the clip plays, read from the file itself; 0 when the platform cannot measure it. */
    private fun durationMsOf(file: File): Long {
        return try {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } finally {
                retriever.release()
            }
        } catch (t: Throwable) {
            0L
        }
    }

    /** atomic: a `.part` file, then a rename, so a killed process never leaves half a picture. */
    private fun writeFile(key: String, mime: String, plain: ByteArray): File {
        val target = File(dir, hash(key) + "." + extension(mime))
        val part = File(dir, target.name + ".part")
        part.writeBytes(plain)
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) throw AttachmentException(AttachmentException.Reason.STORE, "rename")
        return target
    }

    /** the pixel size the bubble needs for its aspect ratio; a clip's comes from the file itself. */
    private fun dimensions(file: File, plain: ByteArray, mime: String): Pair<Int, Int> {
        return try {
            if (mime.startsWith("image/")) {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(plain, 0, plain.size, options)
                options.outWidth to options.outHeight
            } else if (mime.startsWith("video/")) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    w to h
                } finally {
                    retriever.release()
                }
            } else {
                0 to 0
            }
        } catch (t: Throwable) {
            0 to 0
        }
    }

    private fun hash(key: String): String = Integer.toHexString(key.hashCode())

    private fun extension(mime: String): String = when {
        mime.contains("jpeg") -> "jpg"
        mime.contains("png") -> "png"
        mime.contains("webp") -> "webp"
        mime.contains("gif") -> "gif"
        mime.contains("mp4") -> "mp4"
        mime.contains("webm") -> "webm"
        mime.contains("quicktime") -> "mov"
        mime.contains("mpeg") -> "mp3"
        mime.contains("ogg") -> "ogg"
        mime.contains("aac") -> "m4a"
        mime.startsWith("audio/") -> "m4a"
        mime.startsWith("image/") -> "jpg"
        mime.startsWith("video/") -> "mp4"
        else -> "bin"
    }

    private fun fileName(key: String, mime: String, kind: String): String {
        val ext = extension(mime)
        val base = when (kind) {
            KIND_IMAGE -> "photo"
            KIND_VIDEO -> "video"
            KIND_VOICE -> "voice"
            else -> "file"
        }
        return "$base-${hash(key)}.$ext"
    }

    /** the Worker names the four kinds itself (`/api/send`); a missing type falls back to the key. */
    private fun guessMime(key: String, kind: String): String {
        val ext = key.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            else -> when (kind) {
                KIND_IMAGE -> "image/jpeg"
                KIND_VIDEO -> "video/mp4"
                KIND_VOICE -> "audio/mp4"
                else -> "application/octet-stream"
            }
        }
    }

    companion object {
        const val KIND_IMAGE = "image"
        const val KIND_VIDEO = "video"
        const val KIND_VOICE = "voice"
        const val KIND_FILE = "file"
    }
}
