package com.devicehealth.app.attach

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/*
 * OURS. The default AttachmentTransport: the worker's own upload and media endpoints, the same ones
 * the page uses (src/api.js). Every path, parameter and body below is read from that file.
 *
 *   POST /api/up/init   {size, type}                      -> {id, chunk, size, type}
 *   PUT  /api/up/part?id=&n=   (a 2 MB piece)             -> {ok, n, got}
 *   GET  /api/up/state?id=&n=                             -> {have:[...]}   (resume)
 *   POST /api/up/done   {id, parts, type}                 -> {key, type, size}
 *   POST /api/upload    (the whole file in one body)      -> {key, type, size}
 *   GET  /api/media/<key>                                 -> the bytes
 *
 * One body for anything up to 8 MB, pieces above it: that is the page's own measured rule (a 2.6 MB
 * file took 1.07 s in one request and 3.4 s in two pieces, src/app.js uploadBlob).
 *
 * This class is replaced by net/WorkerApi.kt when it lands; nothing else in the package changes.
 */
class WorkerAttachmentTransport(
    private val baseUrl: String,
    private val token: String,
    private val chunkSize: Int = 2 * 1024 * 1024,
    private val maxBytes: Int = 24 * 1024 * 1024
) : AttachmentTransport {

    override fun upload(
        bytes: ByteArray,
        mime: String,
        name: String,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ): String {
        if (bytes.isEmpty()) throw AttachmentException(AttachmentException.Reason.EMPTY)
        if (bytes.size > maxBytes) throw AttachmentException(AttachmentException.Reason.TOO_BIG)
        onProgress(0L, bytes.size.toLong())
        return if (bytes.size <= SINGLE_BODY) {
            single(bytes, mime, onProgress, isCancelled)
        } else {
            chunked(bytes, mime, onProgress, isCancelled)
        }
    }

    override fun download(
        key: String,
        mime: String?,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ): ByteArray {
        val url = URL(trim(baseUrl) + "/api/media/" + URLEncoder.encode(key, "UTF-8") + "?t=" + URLEncoder.encode(token, "UTF-8"))
        val c = url.openConnection() as HttpURLConnection
        c.connectTimeout = 20000
        c.readTimeout = 60000
        try {
            val code = c.responseCode
            if (code !in 200..299) throw AttachmentException(reasonFor(code), "media HTTP $code")
            val total = c.contentLengthLong
            val out = ByteArrayOutputStream(if (total > 0) total.toInt() else 8192)
            val buf = ByteArray(65536)
            var got = 0L
            c.inputStream.use { input ->
                while (true) {
                    if (isCancelled()) throw AttachmentException(AttachmentException.Reason.CANCELLED)
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    got += n
                    onProgress(got, total)
                }
            }
            if (got == 0L) throw AttachmentException(AttachmentException.Reason.EMPTY)
            return out.toByteArray()
        } catch (e: AttachmentException) {
            throw e
        } catch (e: java.io.IOException) {
            throw AttachmentException(AttachmentException.Reason.OFFLINE, e.message, e)
        } finally {
            c.disconnect()
        }
    }

    private fun single(
        bytes: ByteArray,
        mime: String,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ): String {
        if (isCancelled()) throw AttachmentException(AttachmentException.Reason.CANCELLED)
        val body = call("POST", "/api/upload", mime, bytes)
        onProgress(bytes.size.toLong(), bytes.size.toLong())
        return keyOf(body)
    }

    private fun chunked(
        bytes: ByteArray,
        mime: String,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ): String {
        val init = JSONObject(call("POST", "/api/up/init", "application/json",
            JSONObject().put("size", bytes.size).put("type", mime).toString().toByteArray()))
        if (!init.has("id")) throw AttachmentException(AttachmentException.Reason.SERVER, init.optString("error"))
        val id = init.getString("id")
        val chunk = init.optInt("chunk", chunkSize).coerceAtLeast(64 * 1024)
        val parts = maxOf(1, (bytes.size + chunk - 1) / chunk)

        // what already arrived on an earlier attempt: the upload carries on instead of restarting
        val have = HashSet<Int>()
        try {
            val state = JSONObject(call("GET", "/api/up/state?id=" + URLEncoder.encode(id, "UTF-8") + "&n=" + parts, null, null))
            val arr = state.optJSONArray("have")
            for (i in 0 until (arr?.length() ?: 0)) have.add(arr!!.getInt(i))
        } catch (e: AttachmentException) {
            if (e.reason == AttachmentException.Reason.UNAUTHORIZED) throw e
        }

        var sent = 0L
        for (i in 0 until parts) {
            if (isCancelled()) throw AttachmentException(AttachmentException.Reason.CANCELLED)
            val from = i * chunk
            val len = minOf(chunk, bytes.size - from)
            if (!have.contains(i)) {
                val piece = bytes.copyOfRange(from, from + len)
                var last: AttachmentException? = null
                var ok = false
                for (attempt in 0 until 4) {
                    try {
                        call("PUT", "/api/up/part?id=" + URLEncoder.encode(id, "UTF-8") + "&n=" + i,
                            "application/octet-stream", piece)
                        ok = true
                        break
                    } catch (e: AttachmentException) {
                        last = e
                        if (e.reason == AttachmentException.Reason.CANCELLED ||
                            e.reason == AttachmentException.Reason.UNAUTHORIZED) throw e
                        try { Thread.sleep(500L * (attempt + 1)) } catch (ignored: InterruptedException) {}
                    }
                }
                if (!ok) throw last ?: AttachmentException(AttachmentException.Reason.PART)
            }
            sent += len
            onProgress(sent, bytes.size.toLong())
        }

        val done = call("POST", "/api/up/done", "application/json",
            JSONObject().put("id", id).put("parts", parts).put("type", mime).toString().toByteArray())
        return keyOf(done)
    }

    private fun keyOf(body: String): String {
        val key = try { JSONObject(body).optString("key") } catch (e: Exception) { "" }
        if (!key.startsWith("m/")) throw AttachmentException(AttachmentException.Reason.SERVER, "no key")
        return key
    }

    private fun call(method: String, path: String, contentType: String?, body: ByteArray?): String {
        val c = URL(trim(baseUrl) + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 20000
        c.readTimeout = if (method == "PUT") 120000 else 60000
        c.setRequestProperty("Authorization", "Bearer " + token)
        if (contentType != null) c.setRequestProperty("content-type", contentType)
        try {
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            if (code !in 200..299) throw AttachmentException(reasonFor(code), "HTTP $code")
            if (text.contains("\"error\"")) throw AttachmentException(AttachmentException.Reason.SERVER, text)
            return text
        } catch (e: AttachmentException) {
            throw e
        } catch (e: java.io.IOException) {
            throw AttachmentException(AttachmentException.Reason.OFFLINE, e.message, e)
        } finally {
            c.disconnect()
        }
    }

    private fun trim(s: String) = s.trimEnd('/')

    companion object {
        const val SINGLE_BODY = 8 * 1024 * 1024
    }
}
