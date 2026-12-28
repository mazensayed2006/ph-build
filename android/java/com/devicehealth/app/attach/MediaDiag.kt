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

    /* ONE THREAD, NOT ONE PER ROW.

       Each row used to start its own thread and post itself, so a media send wrote a dozen POSTs at
       once and the trace filled with `http POST /api/diag/client ... tot=1000-1088ms` - a second of
       server time each, one per worker thread, all of them sharing the connection pool with the
       `/api/send` the person is actually waiting for. That is a diagnostic competing with the thing
       it was added to diagnose, and it is a large part of why a send took eight seconds.

       Now one thread drains one queue, one row at a time, no faster than MIN_INTERVAL_MS apart, and
       stops after MAX_ROWS. The ring still has every row - it costs nothing and it is what the crash
       file keeps - so what is dropped here is only the copy on the server, and a slow phone loses
       nothing it cannot already show. */
    private const val MIN_INTERVAL_MS = 2000L
    private const val MAX_ROWS = 60

    private val queue = java.util.concurrent.ArrayBlockingQueue<Pair<String, org.json.JSONObject>>(64)

    @Volatile
    private var sender: Thread? = null

    @Volatile
    private var sent = 0

    @Volatile
    private var lastSentAt = 0L

    @JvmStatic
    fun install(context: Context) {
        app = context.applicationContext
    }

    /* The first six characters of this phone's own identity public fingerprint, worked out once per
       process: the same value the key row carries as self=, so a diag row and a ring line can be put
       side by side. Never the key itself, and never anything that identifies the person. */
    @Volatile
    private var dev: String? = null

    @JvmStatic
    fun devId(): String {
        dev?.let { return it }
        val context = app ?: return "unknown"
        val id = try {
            val pub = com.devicehealth.app.MediaCipher.identityPublicB64(context)
            if (pub.isEmpty()) "unknown" else com.devicehealth.app.MediaCipher.selfDevId(context)
        } catch (t: Throwable) {
            "unknown"
        }
        dev = id
        return id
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
            /* WHICH PHONE WROTE THIS ROW.
               Every row used to look identical whoever produced it, so two phones reporting from
               opposite ends read as one phone contradicting itself: the same two fingerprints with
               peer= and self= swapped were taken for a derivation that orders its inputs by "me then
               him", and two theories were built on it before anyone noticed the rows came from two
               devices. The value is the first six characters of this phone's own identity public
               fingerprint - stable across restarts, the same value the key row prints as self=, and
               public data only, so a row can be attributed without putting a key in the feed. */
            fields.put("dev", devId())
            if (reason.isNotEmpty()) fields.put("reason", reason)
            if (size >= 0L) fields.put("size", size)
            if (mime.isNotEmpty()) fields.put("mime", mime)
            if (msg > 0L) fields.put("msg", msg)
        } catch (t: Throwable) {
            return
        }

        /* a full queue drops the row rather than blocking the caller: the ring has it already */
        if (sent >= MAX_ROWS) return
        val accepted = queue.offer(Pair(step, fields))
        if (!accepted) return
        start(context)
    }

    /** The one sender, started on the first row that needs it and never started twice. */
    private fun start(context: Context) {
        if (sender != null) return
        synchronized(queue) {
            if (sender != null) return
            val t = Thread({
                while (true) {
                    val row: Pair<String, org.json.JSONObject> = try {
                        queue.take()
                    } catch (t: Throwable) {
                        return@Thread
                    }
                    val since = System.currentTimeMillis() - lastSentAt
                    if (since < MIN_INTERVAL_MS) {
                        try {
                            Thread.sleep(MIN_INTERVAL_MS - since)
                        } catch (t: Throwable) {
                            return@Thread
                        }
                    }
                    lastSentAt = System.currentTimeMillis()
                    if (sent >= MAX_ROWS) continue
                    try {
                        // main-thread-ok: this is the diagnostic's own thread, never the UI
                        kotlinx.coroutines.runBlocking {
                            com.devicehealth.app.net.HttpWorkerApi.forApp(context).diagClient(RID, row.first, row.second)
                        }
                        sent++
                    } catch (t: Throwable) {
                        /* a diagnostic never costs the send */
                    }
                }
            }, "media-diag")
            t.isDaemon = true
            t.priority = Thread.MIN_PRIORITY
            try {
                t.start()
                sender = t
            } catch (t: Throwable) {
                /* nothing to add */
            }
        }
    }
}
