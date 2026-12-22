package com.devicehealth.app.attach

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/*
 * OURS. The list of files this phone has sealed or opened: for each media key, what it is and the
 * metadata that opens it (MediaMeta). It holds no key and no bytes.
 *
 * This is what a history snapshot reads when it needs an attachment's descriptor, and what a
 * restored phone writes before its first download. It is a small JSON file, written atomically.
 */
class AttachmentSealIndex(context: Context) {

    private val file = File(File(context.filesDir, "attachments").apply { mkdirs() }, "index.json")
    private val entries = LinkedHashMap<String, MediaMeta>()

    init { load() }

    @Synchronized
    fun put(meta: MediaMeta) {
        entries[meta.mediaKey] = meta
        save()
    }

    @Synchronized
    fun get(mediaKey: String): MediaMeta? = entries[mediaKey]

    @Synchronized
    fun all(): List<MediaMeta> = entries.values.toList()

    @Synchronized
    fun remove(mediaKey: String) {
        entries.remove(mediaKey)
        save()
    }

    /** the snapshot's rows for one conversation: (id, mime, size) plus the descriptor. */
    @Synchronized
    fun forSnapshot(): List<JSONObject> = entries.values.map { it.toJson() }

    private fun load() {
        try {
            if (!file.isFile) return
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val m = MediaMeta.from(arr.getJSONObject(i))
                if (m.mediaKey.isNotEmpty()) entries[m.mediaKey] = m
            }
        } catch (e: Exception) {
            // a half-written index is not worth a crash: the files are still on the worker
        }
    }

    private fun save() {
        val arr = JSONArray()
        for (m in entries.values) arr.put(m.toJson())
        val tmp = File(file.parentFile, "index.json.part")
        try {
            tmp.writeText(arr.toString())
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        } catch (e: Exception) {
            tmp.delete()
        }
    }
}
