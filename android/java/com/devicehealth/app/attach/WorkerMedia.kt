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
import org.thoughtcrime.securesms.database.MessageTable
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
                val mime = message.mediaType ?: guessMime(key, message.kind)
                /* OURS: A FILE THIS PHONE ALREADY HAS IS NOT ASKED FOR AGAIN.

                   The download is a plain `HttpURLConnection` on `/api/media/<key>?t=<token>` with no
                   cache anywhere in the app, so every retry paid the worker for the whole file again:
                   his report has one key fetched three times at 16-20 s each. The plain file the last
                   attempt wrote is still here, so a retry builds the row from it and never opens a
                   socket. The line says `cached`, so a fast arrival and a cache hit are not the same
                   reading in the report. */
                val cachedFile = plainFile(key, mime)
                var cachedPlain = cachedFile?.let { f ->
                    try { if (f.length() > 0L) f.readBytes() else null } catch (t: Throwable) { null }
                }
                /* THE NAME IS A 32-BIT HASH, SO THE FILE IS NOT PROOF OF ANYTHING. Two media keys that
                   share a hash and an extension land on the same name, and the cached branch serves
                   the file without opening it - so a picture could be drawn for the wrong message,
                   silently. The message says how big its file is; a cached file of another size is
                   not this message's file, and it is dropped so the download runs. */
                if (cachedPlain != null) {
                    /* the size to compare is the PLAINTEXT one: `mediaSize` on the wire is the sealed
                       file's size, and comparing a plain file against it would drop a good cache hit
                       on every pass. The seal index records plainSize for exactly this key. */
                    val expected = try {
                        AttachmentSealIndex(context).get(key)?.plainSize ?: -1L
                    } catch (t: Throwable) {
                        -1L
                    }
                    if (expected > 0L && cachedPlain.size.toLong() != expected) {
                        MediaDiag.step("receive.download", "info",
                            "cached-size " + cachedPlain.size + "B != " + expected + "B, dropped",
                            cachedPlain.size.toLong(), mime, message.id)
                        try { cachedFile?.delete() } catch (t: Throwable) { /* it is rewritten below */ }
                        cachedPlain = null
                    }
                }
                if (cachedFile != null && cachedPlain != null) {
                    Trace.mark("media.receive.cached " + cachedPlain.size + "B")
                    MediaDiag.step("receive.download", "skipped", "cached",
                        cachedPlain.size.toLong(), mime, message.id)
                    writeRow(context, threadId, rowId, message, key, mime, cachedFile, cachedPlain)
                    return@execute
                }

                /* OURS: THE BYTES ARE KEPT UNTIL THEY OPEN, AND A RETRY OPENS THEM AGAIN.

                   `seal` used to be a local: the download ran, the open failed because the key was not
                   here yet, the frame unwound and the bytes went with it. Five seconds later the retry
                   started again at `transport.download` and paid for the same file a second time, and
                   a third - his report on 28/12 has one key fetched three times at 16-20 s each, and
                   every one of those seconds was the phone asking the worker for bytes it already
                   had. The file is written beside the plain ones now, and a retry opens the copy on
                   disk instead. It is dropped the moment the row is written (or the file is written
                   off as gone), so nothing accumulates. */
                val onDisk = readSealed(key)
                val seal = if (onDisk != null) onDisk else try {
                    transport.download(key, message.mediaType, { _, _ -> }, { false }).also { writeSealed(key, it) }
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
                        dropSealed(key)
                        writeGone(context, threadId, rowId, message, key)
                        return@execute
                    }
                    throw e
                }
                Trace.mark("media.receive.download " + (System.currentTimeMillis() - downloadAt) + "ms"
                    + (if (onDisk != null) " file" else ""))
                if (onDisk != null) {
                    MediaDiag.step("receive.download", "ok", "from-file",
                        seal.bytes.size.toLong(), message.mediaType ?: "", message.id)
                } else {
                    MediaDiag.step("receive.download", "ok", seal.algorithm,
                        seal.bytes.size.toLong(), message.mediaType ?: "", message.id)
                }
                /* the conversation key, the same one every file on the worker was sealed with:
                   ECDH between the two identity keys, then HKDF */
                val openAt = System.currentTimeMillis()
                var plain = MediaPipeline.open(seal, message.clientId)
                Trace.mark("media.receive.open " + (System.currentTimeMillis() - openAt) + "ms")
                if (plain == null) {
                    /* OURS: A SLOW DERIVE IS NOT A SLOW DECRYPT, AND THIS SPAN SAID THEY WERE THE SAME.

                       `media.receive.open` used to wrap `MediaPipeline.open(seal) ?: cipher().open(seal)`:
                       the second half derives the conversation key, and that derivation is an ECDH plus
                       a `GET /api/keys` to the worker. So his 11.7 s and 17 s "decrypts" were a worker
                       round trip inside a span labelled open, next to a 100 ms median that is the same
                       code with the key already in hand. The open is measured alone now and the derive
                       has its own line, so a slow key stops reading as a slow picture. */
                    val deriveAt = System.currentTimeMillis()
                    plain = cipher().open(seal, message.clientId)
                    Trace.mark("media.key.derive " + (System.currentTimeMillis() - deriveAt) + "ms")
                }
                if (plain == null) {
                    MediaDiag.step("receive.open", "failed",
                        /* OURS: this said "no-key", which is the EMPTY default of lastKeyFailure() -
                           it was printed when the pipeline had no reason to give, so it claimed the
                           key was missing when the real row was the cipher's own
                           "open failed wrong-key-or-tampered" beside it. Say that instead. */
                        MediaPipeline.lastKeyFailure().ifEmpty { "pipeline-silent: the cipher's own open row carries the reason" },
                        seal.bytes.size.toLong(), message.mediaType ?: "", message.id)
                    /* AND THE COPY ON DISK GOES WITH IT. Keeping the sealed bytes is what saves a
                       re-download when the key is merely late; keeping bytes that do not open is what
                       makes a bad download permanent. The next attempt downloads again. */
                    dropSealed(key)
                    throw AttachmentException(AttachmentException.Reason.NO_KEY, "the file did not open")
                }
                MediaDiag.step("receive.open", "ok", seal.algorithm,
                    plain.size.toLong(), message.mediaType ?: "", message.id)

                val file = writeFile(key, mime, plain)
                MediaDiag.step("receive.write", "ok", "", plain.size.toLong(), mime, message.id)
                writeRow(context, threadId, rowId, message, key, mime, file, plain)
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

    /**
     * The attachment row, its file and the notify that makes the bubble draw it.
     *
     * One body for both ways in: bytes that just opened, and bytes that were already on disk
     * (`plainFile`). Two copies of this would drift, and the copy that drifts is the one that
     * forgets to tell the conversation.
     */
    private fun writeRow(
        context: Context,
        threadId: Long,
        rowId: Long,
        message: WorkerMessage,
        key: String,
        mime: String,
        file: File,
        plain: ByteArray
    ) {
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
            caption = com.devicehealth.app.chat.BodySeal.open(context, message.body, message.clientId)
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
        rememberFile(context, key, message.id)
        dropSealed(key)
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
        /* ONE COMPLETION, BOTH PATHS. A cached delivery used to skip these three: the failure count
           and the backoff from an earlier attempt stayed, so the next failure started at the old
           count and waited up to 30 s for a file that had already arrived - and the report had no
           `media.row.done` for a message that was on screen. */
        Trace.mark("media.row.done")
        failures.remove(key)
        notBefore.remove(key)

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
    }

    /** The plain file for this key, if a previous attempt already wrote it. */
    private fun plainFile(key: String, mime: String): File? {
        return try {
            val f = File(dir, hash(key) + "." + extension(mime))
            if (f.isFile && f.length() > 0L) f else null
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * The sealed bytes of a file that has not opened yet, kept beside the plain ones.
     *
     * Keyed by the media key, which is what a retry is handed, and read back through
     * `AttachmentSeal.fromEnvelope` - the envelope carries its own algorithm and nonce, so the object
     * a retry opens is the one the download produced, not a reconstruction with a guess in it.
     */
    private fun sealedFile(key: String): File = File(dir, hash(key) + ".sealed")

    /**
     * Could these bytes be one of our sealed files? Header, a tag this build knows, and enough bytes
     * for the tag's own header plus the GCM tag. Everything else is a truncated transfer or a stray
     * file, and neither is worth keeping.
     */
    private fun looksSealed(bytes: ByteArray): Boolean {
        if (bytes.size < 3) return false
        if ((bytes[0].toInt() and 0xff) != AttachmentSeal.HEADER) return false
        return when (bytes[1].toInt() and 0xff) {
            AttachmentSeal.TAG_PASSPHRASE, AttachmentSeal.TAG_CONVERSATION ->
                bytes.size > 2 + AttachmentSeal.IV + AttachmentSeal.TAG
            AttachmentSeal.TAG_CONVERSATION_WRAPPED ->
                bytes.size > AttachmentSeal.WRAPPED_HEADER + AttachmentSeal.TAG
            else -> false
        }
    }

    private fun readSealed(key: String): AttachmentSeal? {
        return try {
            val f = sealedFile(key)
            if (!f.isFile || f.length() <= 0L) {
                null
            } else {
                val bytes = f.readBytes()
                /* A FILE THAT CANNOT BE A SEALED FILE IS NOT KEPT. `fromEnvelope` never refuses: bytes
                   it does not recognise come back as a "not ours" seal with no algorithm, which the
                   cipher then rejects - and a kept file that cannot open is a retry that never
                   downloads again. The envelope says its own shape, so ask it here and throw away
                   anything that cannot be one. */
                if (!looksSealed(bytes)) {
                    MediaDiag.step("receive.sealed", "failed", "unreadable-envelope " + bytes.size + "B", -1L, "", -1L)
                    f.delete()
                    null
                } else {
                    AttachmentSeal.fromEnvelope(bytes)
                }
            }
        } catch (t: Throwable) {
            MediaDiag.step("receive.sealed", "failed", "read:" + t.javaClass.simpleName, -1L, "", -1L)
            null
        }
    }

    /** atomic, like the plain file: a killed process leaves a `.part`, never a half a file. */
    private fun writeSealed(key: String, seal: AttachmentSeal) {
        try {
            val target = sealedFile(key)
            val part = File(target.path + ".part")
            part.writeBytes(seal.bytes)
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) part.delete()
        } catch (t: Throwable) {
            MediaDiag.step("receive.sealed", "failed", "write:" + t.javaClass.simpleName, -1L, "", -1L)
        }
    }

    private fun dropSealed(key: String) {
        try {
            sealedFile(key).delete()
        } catch (t: Throwable) {
            /* a file left behind costs disk, never a picture */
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

    private fun hash(key: String): String = hashOf(key)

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
        /** `hash(key) -> worker message id`, so a file on disk can be asked who owns it. */
        private const val INDEX = "index.txt"

        /** A file younger than this is not swept: it may be a download in flight or a write that has
         *  not reached its row yet. */
        private const val GRACE_MS = 600_000L

        /** A `.part` is written by a rename that either lands or does not; one this old was killed. */
        private const val PART_GRACE_MS = 180_000L

        /** The same hash the file names are built from, reachable from the sweep as well. */
        fun hashOf(key: String): String = Integer.toHexString(key.hashCode())

        private fun manifestOf(dir: File) = File(dir, INDEX)

        private fun readManifest(file: File): MutableMap<String, Long> {
            val out = HashMap<String, Long>()
            try {
                if (!file.isFile) return out
                file.forEachLine { line ->
                    val parts = line.trim().split(' ')
                    if (parts.size == 2) parts[1].toLongOrNull()?.let { out[parts[0]] = it }
                }
            } catch (t: Throwable) {
                /* a manifest that cannot be read costs a sweep, never a picture */
            }
            return out
        }

        private fun writeManifest(file: File, entries: Map<String, Long>) {
            try {
                val part = File(file.path + ".part")
                java.io.PrintWriter(java.io.BufferedWriter(java.io.FileWriter(part, false))).use { w ->
                    for ((hash, id) in entries) w.println(hash + " " + id)
                }
                if (file.exists()) file.delete()
                if (!part.renameTo(file)) part.delete()
            } catch (t: Throwable) {
                /* the sweep still runs from what it can read */
            }
        }

        /** Records which message a downloaded file belongs to, so a sweep can ask whether it is still wanted. */
        @JvmStatic
        fun rememberFile(context: Context, key: String, workerId: Long) {
            try {
                val dir = File(context.applicationContext.filesDir, "worker-media").apply { mkdirs() }
                val file = manifestOf(dir)
                val entries = readManifest(file)
                entries[hashOf(key)] = workerId
                writeManifest(file, entries)
            } catch (t: Throwable) {
                /* the file is still swept by age; the row is what matters */
            }
        }

        /**
         * True while their `message` table still holds the row an attachment belongs to. Both id
         * forms are asked, because an outgoing attachment is indexed by worker id and a restored
         * phone's rows are local: a question that answers "gone" wrongly deletes a live picture,
         * while one that answers "alive" wrongly leaves a file for the next launch.
         */
        private fun rowExists(context: Context, id: Long): Boolean {
            return try {
                SignalDatabase.readableDatabase.rawQuery(
                    "SELECT 1 FROM " + MessageTable.TABLE_NAME + " WHERE " + MessageTable.SERVER_GUID +
                        " = ? OR " + MessageTable.ID + " = ? LIMIT 1",
                    arrayOf("ph:" + id, id.toString())
                ).use { it.moveToFirst() }
            } catch (t: Throwable) {
                /* an unreadable answer keeps the file: a leak is bad, a deleted picture is worse */
                true
            }
        }

        /**
         * The keys this phone still owes a file: one entry per row of the seal index, by the same
         * hash the file names are built from. This is what makes the sweep answer "is anybody still
         * holding this picture?" for an outgoing message as well as a received one.
         */
        private fun indexed(context: Context): Map<String, Long> {
            val out = HashMap<String, Long>()
            try {
                for (row in AttachmentSealIndex(context).all()) {
                    out[hashOf(row.meta.mediaKey)] = row.messageId
                }
            } catch (t: Throwable) {
                /* no index answer means no index protection; the manifest and the rows still speak */
            }
            return out
        }

        /**
         * OURS. THE PLAINTEXT DOES NOT OUTLIVE THE MESSAGE.
         *
         * A received picture is written twice: their `attachments` directory holds the copy the
         * bubble draws, and `filesDir/worker-media` holds the one this slice downloaded and opened.
         * Their `deleteAbandonedAttachmentFiles` only looks at their own directory, so deleting a
         * message for everyone removed the row and their copy and left ours in the clear on disk -
         * "the picture is gone" was true on the screen and false on the phone.
         *
         * The sweep deletes every file in `worker-media` whose message row is gone, and leaves alone
         * anything a live row owns or anything younger than a minute (a download in flight, or a
         * write that has not reached its row yet). It runs at launch, after a delete for everyone,
         * and on the sync pass that removes a row.
         */
        /** Every absolute path an attachment row still draws from, so a picture on the screen is never swept. */
        private fun livePaths(context: Context): Set<String> {
            val out = HashSet<String>()
            try {
                SignalDatabase.readableDatabase.rawQuery(
                    "SELECT data_file, thumbnail_file FROM attachment WHERE data_file LIKE ? OR thumbnail_file LIKE ?",
                    arrayOf("%/worker-media/%", "%/worker-media/%")
                ).use { c ->
                    while (c.moveToNext()) {
                        if (!c.isNull(0)) c.getString(0)?.let { out.add(it) }
                        if (!c.isNull(1)) c.getString(1)?.let { out.add(it) }
                    }
                }
            } catch (t: Throwable) {
                /* an unreadable answer keeps every file: a leak is bad, a deleted picture is worse */
            }
            return out
        }

        /**
         * OURS. THE PLAINTEXT DOES NOT OUTLIVE THE MESSAGE.
         *
         * A received picture is written twice: their `attachments` directory holds the copy the
         * bubble draws, and `filesDir/worker-media` holds the one this slice downloaded, sealed and
         * opened. Their `deleteAbandonedAttachmentFiles` only looks at their own directory, so
         * deleting a message for everyone removed the row and their copy and left our plaintext on
         * disk - "the picture is gone" was true on the screen and false on the phone.
         *
         * The sweep deletes every file in `worker-media` that no live row owns, and leaves alone
         * anything an attachment row still points at, anything whose message row survives, and
         * anything younger than a minute (a download in flight, a write not yet at its row). A seal
         * is kept with the plain file it belongs to: a kept file without its seal is a re-download.
         *
         * Runs at launch, after a delete for everyone, and on the sync pass that removes a row.
         */
        @JvmStatic
        @JvmOverloads
        fun sweep(context: Context, graceMs: Long = GRACE_MS) {
            val app = context.applicationContext
            val dir = File(app.filesDir, "worker-media")
            val files = dir.listFiles() ?: return
            val manifest = manifestOf(dir)
            val entries = readManifest(manifest)
            val now = System.currentTimeMillis()
            val inUse = livePaths(app)
            val indexedKeys = indexed(app)
            val live = HashMap<String, Long>()
            val kept = HashSet<String>()
            var removed = 0

            /* a killed process leaves `<hash>.jpg.part` or `<hash>.sealed.part` and nothing else ever
               looks at them; they are not reachable by name from any row, so age is the only test */
            for (f in files) {
                if (f.name.endsWith(".part")) {
                    if (now - f.lastModified() >= PART_GRACE_MS && f.delete()) removed++
                    continue
                }
                if (f.name == INDEX || f.name.endsWith(".sealed")) continue
                val base = f.name.substringBeforeLast('.')
                val owner = entries[base] ?: indexedKeys[base]
                val held = owner != null && rowExists(app, owner)
                if (held) live[base] = owner!!
                if (held || inUse.contains(f.absolutePath) || now - f.lastModified() < graceMs) {
                    kept.add(base)
                    continue
                }
                if (f.delete()) removed++
            }

            for (f in files) {
                if (!f.name.endsWith(".sealed")) continue
                val base = f.name.substringBeforeLast('.')
                if (kept.contains(base)) continue
                if (indexedKeys.containsKey(base) && rowExists(app, indexedKeys[base]!!)) continue
                if (now - f.lastModified() < graceMs) continue
                if (f.delete()) removed++
            }

            if (live.size != entries.size) writeManifest(manifest, live)
            val line = "media.sweep removed=" + removed + " kept=" + kept.size + " live=" + live.size + " drawn=" + inUse.size
            Trace.mark(line)
            MediaDiag.step("sweep", "ok", line)
        }

        const val KIND_IMAGE = "image"
        const val KIND_VIDEO = "video"
        const val KIND_VOICE = "voice"
        const val KIND_FILE = "file"
    }
}
