package com.devicehealth.app.attach

import android.content.Context
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/*
 * OURS. An incoming file, fetched once and then shown from this phone.
 *
 * The bytes are sealed on the worker, so what is cached here is the plain file: download, open with
 * the cipher, write. A message is never shown from the network after the first time, and a file that
 * fails to open is deleted rather than shown as garbage (the page learned that the hard way: a
 * broken tile was ciphertext being decoded).
 *
 * Writes are atomic (a .part file, then a rename), so a killed process never leaves half a picture
 * that later looks complete.
 */
class AttachmentDownloader(
    context: Context,
    private val transport: AttachmentTransport,
    private val cipher: AttachmentCipher,
    private val index: AttachmentSealIndex? = null,
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
) {

    private val dir = File(context.filesDir, "attachments").apply { mkdirs() }
    private val live = HashMap<String, Boolean>()

    /** the local file for a media key, or null when it is not on this phone yet. */
    fun cached(key: String, mime: String?): File? {
        val f = fileFor(key, mime)
        return if (f.isFile && f.length() > 0) f else null
    }

    /** fetch (or return the local copy) and hand the file back on the main thread. */
    fun fetch(key: String, mime: String?, messageId: Long = 0L,
              listener: (File?, AttachmentException.Reason?) -> Unit) {
        cached(key, mime)?.let { listener(it, null); return }
        synchronized(live) {
            if (live.containsKey(key)) return
            live[key] = true
        }
        io.execute {
            var out: File? = null
            var why: AttachmentException.Reason? = null
            try {
                val seal = transport.download(key, mime, { _, _ -> }, { false })
                val plain = cipher.open(seal) ?: throw AttachmentException(AttachmentException.Reason.NO_KEY)
                out = write(key, mime, plain)
                val meta = MediaMeta(key, mime ?: "", plain.size.toLong(), seal.algorithm, seal.nonceB64(), seal.plainSize)
                if (!(index?.has(key) ?: true)) index?.put(messageId, meta)
                trim()
            } catch (e: AttachmentException) {
                why = e.reason
            } catch (e: Throwable) {
                why = AttachmentException.Reason.STORE
            } finally {
                synchronized(live) { live.remove(key) }
            }
            val file = out
            val reason = why
            android.os.Handler(android.os.Looper.getMainLooper()).post { listener(file, reason) }
        }
    }

    fun size(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun write(key: String, mime: String?, plain: ByteArray): File {
        val target = fileFor(key, mime)
        val part = File(target.parentFile, target.name + ".part")
        try {
            part.writeBytes(plain)
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) throw java.io.IOException("rename")
            return target
        } catch (e: java.io.IOException) {
            part.delete()
            throw AttachmentException(AttachmentException.Reason.STORE, e.message, e)
        }
    }

    /** the phone keeps at most CACHE bytes; the oldest files go first. */
    private fun trim() {
        val all = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        var total = all.sumOf { it.length() }
        for (f in all) {
            if (total <= CACHE) break
            total -= f.length()
            f.delete()
        }
    }

    private fun fileFor(key: String, mime: String?): File {
        val name = Integer.toHexString(key.hashCode()) + "-" + Math.abs(key.hashCode()) + "." + ext(mime)
        return File(dir, name)
    }

    private fun ext(mime: String?): String {
        val m = (mime ?: "").lowercase()
        return when {
            m.contains("jpeg") -> "jpg"
            m.contains("png") -> "png"
            m.contains("webp") -> "webp"
            m.contains("gif") -> "gif"
            m.contains("mp4") -> "mp4"
            m.contains("webm") -> "webm"
            m.contains("mpeg") -> "mp3"
            m.contains("ogg") -> "ogg"
            m.contains("aac") -> "m4a"
            m.startsWith("audio/") -> "m4a"
            else -> "bin"
        }
    }

    companion object {
        const val CACHE = 200L * 1024L * 1024L
    }
}
