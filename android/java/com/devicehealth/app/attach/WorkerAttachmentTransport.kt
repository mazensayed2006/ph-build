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
 *   POST /api/up/init   {size, type, alg, iv, plainSize}   -> {id, chunk, size, type}
 *   PUT  /api/up/part?id=&n=   (a 2 MB piece)              -> {ok, n, got}
 *   GET  /api/up/state?id=&n=                              -> {have:[...]}   (resume)
 *   POST /api/up/done   {id, parts, type, alg, iv, plainSize} -> {key, type, size}
 *   POST /api/upload    (the whole file in one body)       -> {key, type, size}
 *   GET  /api/media/<key>                                  -> ciphertext + the metadata headers
 *
 * The body is always ciphertext. The three fields that open it (algorithm, IV, plaintext size) ride
 * in the JSON for the piecewise path and in x-media-* headers for the single-body path, and come
 * back in x-media-* headers on the way down. If the worker does not return them (a file stored
 * before they existed), the envelope inside the file supplies them: see AttachmentSeal.fromEnvelope.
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
    private val maxBytes: Int = 200 * 1024 * 1024
) : AttachmentTransport {

    override fun upload(
        seal: AttachmentSeal,
        mime: String,
        name: String,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean,
        /* this transport pieces the file itself and does not go through /api/up, so there is nothing
           to resume against; the parameter is here so both transports answer the same interface */
        resumeKey: String?
    ): String {
        com.devicehealth.app.Trace.mark("media.upload")
        val bytes = seal.bytes
        if (bytes.isEmpty()) throw AttachmentException(AttachmentException.Reason.EMPTY)
        if (bytes.size > maxBytes) throw AttachmentException(AttachmentException.Reason.TOO_BIG)
        onProgress(0L, bytes.size.toLong())
        return if (bytes.size <= SINGLE_BODY) {
            single(seal, mime, onProgress)
        } else {
            chunked(seal, mime, onProgress, isCancelled)
        }
    }

    override fun download(
        key: String,
        mime: String?,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ): AttachmentSeal {
        com.devicehealth.app.Trace.mark("media.download")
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
            /* A BODY THAT ENDS EARLY IS NOT A FILE. The worker says how long the body is and the read
               can still stop short - a read timeout mid-stream, a proxy that closes - and the bytes
               that did arrive are a real beginning: they carry the `E` and the `3` of the envelope,
               so they read as a sealed file, are kept, and fail GCM on every attempt after. The
               length was read and never compared, so a truncated transfer was indistinguishable from
               a whole one. Compare it: a short body is a failed download and the next attempt asks
               again. */
            if (total > 0L && got != total) {
                throw AttachmentException(AttachmentException.Reason.PART, "short body " + got + "/" + total)
            }
            val bytes = out.toByteArray()
            val alg = c.getHeaderField("x-media-alg") ?: ""
            val iv = c.getHeaderField("x-media-iv") ?: ""
            val plain = c.getHeaderField("x-media-plain-size")?.toLongOrNull() ?: -1L
            val inFile = AttachmentSeal.fromEnvelope(bytes)
            return if (alg.isNotEmpty()) {
                AttachmentSeal(bytes, alg, AttachmentSeal.nonceOf(iv),
                    if (plain >= 0) plain else inFile.plainSize)
            } else {
                inFile
            }
        } catch (e: AttachmentException) {
            throw e
        } catch (e: java.io.IOException) {
            throw AttachmentException(AttachmentException.Reason.OFFLINE, e.message, e)
        } finally {
            c.disconnect()
        }
    }

    private fun single(
        seal: AttachmentSeal,
        mime: String,
        onProgress: (Long, Long) -> Unit
    ): String {
        val body = call("POST", "/api/upload", mime, seal.bytes, metaHeaders(seal))
        onProgress(seal.bytes.size.toLong(), seal.bytes.size.toLong())
        return keyOf(body)
    }

    private fun chunked(
        seal: AttachmentSeal,
        mime: String,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ): String {
        val bytes = seal.bytes
        val initBody = JSONObject()
            .put("size", bytes.size)
            .put("type", mime)
            .put("alg", seal.algorithm)
            .put("iv", seal.nonceB64())
            .put("plainSize", seal.plainSize)
        val init = JSONObject(call("POST", "/api/up/init", "application/json", initBody.toString().toByteArray(), emptyMap()))
        if (!init.has("id")) throw AttachmentException(AttachmentException.Reason.SERVER, init.optString("error"))
        val id = init.getString("id")
        val chunk = init.optInt("chunk", chunkSize).coerceAtLeast(64 * 1024)
        val parts = maxOf(1, (bytes.size + chunk - 1) / chunk)

        // what already arrived on an earlier attempt: the upload carries on instead of restarting
        val have = HashSet<Int>()
        try {
            val state = JSONObject(call("GET", "/api/up/state?id=" + URLEncoder.encode(id, "UTF-8") + "&n=" + parts, null, null, emptyMap()))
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
                            "application/octet-stream", piece, emptyMap())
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

        val doneBody = JSONObject()
            .put("id", id)
            .put("parts", parts)
            .put("type", mime)
            .put("alg", seal.algorithm)
            .put("iv", seal.nonceB64())
            .put("plainSize", seal.plainSize)
        val done = call("POST", "/api/up/done", "application/json", doneBody.toString().toByteArray(), emptyMap())
        return keyOf(done)
    }

    private fun metaHeaders(seal: AttachmentSeal): Map<String, String> = mapOf(
        "x-media-alg" to seal.algorithm,
        "x-media-iv" to seal.nonceB64(),
        "x-media-plain-size" to seal.plainSize.toString()
    )

    private fun keyOf(body: String): String {
        val key = try { JSONObject(body).optString("key") } catch (e: Exception) { "" }
        if (!key.startsWith("m/")) throw AttachmentException(AttachmentException.Reason.SERVER, "no key")
        return key
    }

    private fun call(method: String, path: String, contentType: String?, body: ByteArray?,
                     headers: Map<String, String>): String {
        val c = URL(trim(baseUrl) + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 20000
        c.readTimeout = if (method == "PUT") 120000 else 60000
        c.setRequestProperty("Authorization", "Bearer " + token)
        if (contentType != null) c.setRequestProperty("content-type", contentType)
        for ((k, v) in headers) c.setRequestProperty(k, v)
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
