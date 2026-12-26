package com.devicehealth.app.attach

import android.content.Context

/*
 * OURS. One row per step of every media path, where the report can read it.
 *
 * The report has a trace ring and an error log, and both are on the phone. What it does not have is a
 * record of a send that failed on the *server* side of the app: the worker refused `/api/send`, the
 * media key came back empty, the file downloaded and would not open. Each of those is one row here -
 * rid `media`, the step's own name, and the answer - so a failure is named from the worker's table
 * instead of guessed at from a toast (Telegram 251238421).
 *
 * Rules this keeps:
 *
 * - no bytes, no keys, no passwords. A step carries a result (`ok` / `failed` / `skipped`), a reason
 *   word, a size, a mime type and a message or row id. Nothing that could be a secret, and nothing
 *   that could be a file.
 * - never on the thread that has work to do: every row is written on a thread of its own, and a
 *   diagnostic that cannot be written never costs the send.
 * - best effort: a phone with no session yet, or with the network down, writes nothing and the media
 *   path does not notice.
 *
 * The context is installed once, by [MediaPipeline], because the transport and the uploader have no
 * context of their own and threading one through every seam would be a change to the paths rather
 * than a record of them.
 */
object MediaDiag {

    /** The one rid every row of the media paths is filed under. */
    const val RID = "media"

    @Volatile
    private var app: Context? = null

    @JvmStatic
    fun install(context: Context) {
        app = context.applicationContext
    }

    @JvmStatic
    @JvmOverloads
    fun step(
        step: String,
        result: String,
        reason: String = "",
        size: Long = -1L,
        mime: String = "",
        msg: Long = -1L
    ) {
        /* the ring first: it costs nothing and it is what the crash file keeps */
        try {
            /* THE REASON RIDES IN THE RING TOO. The row itself goes to the worker, which means the one
               place that cannot read it is the phone in front of you: the gate and his own trace
               showed `media.row.failed` with no word about why. The mark carries the reason, cut to
               something a trace line can hold. */
            val why = if (result == "ok" || reason.isEmpty()) "" else " " + reason.replace('\n', ' ').take(90)
            com.devicehealth.app.Trace.mark("media." + step + (if (result == "ok") "" else "." + result) + why)
        } catch (t: Throwable) {
            /* the ring is a convenience, not the record */
        }

        val context = app ?: return

        val fields = org.json.JSONObject()
        try {
            fields.put("result", result)
            if (reason.isNotEmpty()) fields.put("reason", reason)
            if (size >= 0L) fields.put("size", size)
            if (mime.isNotEmpty()) fields.put("mime", mime)
            if (msg > 0L) fields.put("msg", msg)
        } catch (t: Throwable) {
            return
        }

        try {
            Thread({
                try {
                    // main-thread-ok: inside the thread started just above, never the UI
                    kotlinx.coroutines.runBlocking {
                        com.devicehealth.app.net.HttpWorkerApi.forApp(context).diagClient(RID, step, fields)
                    }
                } catch (t: Throwable) {
                    /* a diagnostic never costs the send */
                }
            }, "media-diag").start()
        } catch (t: Throwable) {
            /* nothing to add */
        }
    }
}
