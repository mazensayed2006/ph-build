package com.devicehealth.app.attach

import android.content.Context

/**
 * OURS. The media keys the worker has said it does not hold.
 *
 * A 404 from `GET /api/media/<key>` is an answer, not a hiccup: the object is not in the bucket, not
 * in KV and not in R2, and asking again tomorrow returns the same 404. The row used to be retried on
 * every sync pass for ever - `SignalStoreChatStore.retryMedia` asks again for any row with no
 * attachment - which is the refresh mark that kept coming back on a picture that was never going to
 * arrive, and one wasted request every five seconds per missing file.
 *
 * A key is remembered here once and never asked for again. The list is small (the number of files
 * the worker has lost) and it is the only state that has to survive a restart for the retry to stop.
 */
object GoneMedia {

    /** The preferences the session already lives in: no store of its own for one list. */
    private const val PREFS = "ph"
    private const val KEY = "media_gone"

    /** Set once the list written by the first build that had it has been re-armed. */
    private const val VERSION = "media_gone_v2"

    @Volatile
    private var checked = false

    /**
     * ONE-TIME RE-ARM.
     *
     * The first build that kept this list took the worker's 404 at face value, and for every object
     * that predates the store migration a 404 was really "B2 will not answer until the day's download
     * allowance resets". Message 937 was served at 14:40 and written off at 20:28 for that reason.
     * The route now answers 503 for a store that cannot answer, so the list cannot grow that way
     * again - but the keys it already holds are re-armed once, here, so a file that was only
     * unreachable is asked for again instead of being lost.
     */
    private fun ensureCurrent(context: Context) {
        if (checked) return
        checked = true
        try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getBoolean(VERSION, false)) return
            /* the rows first, the flag after: a cleanup that could not run is tried again on the next
               start instead of being marked done */
            dropDeadRows(context)
            prefs.edit().remove(KEY).putBoolean(VERSION, true).apply()
        } catch (t: Throwable) {
        }
    }

    /**
     * THE ROWS THE FIRST BUILD WROTE OFF, WHICH NOTHING WOULD EVER ASK FOR AGAIN.
     *
     * Dropping the key list is not enough. A row whose attachment is a permanent failure is skipped
     * by `retryMedia` (the row has an attachment, so it is not retried) and a row below the cursor is
     * never in a page again - so those bubbles would keep saying "This file is not available." even
     * after the bytes came back. The dead rows are deleted here, and the next pass asks for the file
     * again and writes the picture in its place.
     *
     * Only the rows this app wrote are touched: the caption is its own sentence, and nothing else in
     * the app writes it.
     */
    private fun dropDeadRows(context: Context) {
        try {
            val label = context.getString(com.devicehealth.app.R.string.media_unavailable)
            val ids = ArrayList<Long>()
            org.thoughtcrime.securesms.database.SignalDatabase.readableDatabase.rawQuery(
                "SELECT " + org.thoughtcrime.securesms.database.AttachmentTable.ID
                    + " FROM " + org.thoughtcrime.securesms.database.AttachmentTable.TABLE_NAME
                    + " WHERE " + org.thoughtcrime.securesms.database.AttachmentTable.CAPTION + " = ?"
                    + " AND " + org.thoughtcrime.securesms.database.AttachmentTable.TRANSFER_STATE + " = ?",
                arrayOf(label, "4")
            ).use { c ->
                while (c.moveToNext()) ids.add(c.getLong(0))
            }
            for (id in ids) {
                try {
                    org.thoughtcrime.securesms.database.SignalDatabase.attachments.deleteAttachment(
                        org.signal.core.models.database.AttachmentId(id)
                    )
                } catch (t: Throwable) {
                }
            }
            com.devicehealth.app.Trace.mark("media.gone.rearmed " + ids.size)
            com.devicehealth.app.attach.MediaDiag.step("wp.gone.rearmed", "ok", "", ids.size.toLong())
        } catch (t: Throwable) {
            com.devicehealth.app.Trace.mark("media.gone.rearm-failed " + t.javaClass.simpleName)
        }
    }

    /**
     * ONE 404 IS NOT A DEATH SENTENCE.
     *
     * The first build that kept this list took a single 404 as final: the key went in here and the row
     * became a permanent failure, so a file the worker could not serve in that one minute - a store
     * fault, a routing 404 right after a deploy that rewrote the /api routes, a bucket that was briefly
     * unreachable - was lost for good. A key is now written off on the SECOND 404, on a later pass.
     */
    private const val STRIKES = "media_gone_strikes"

    /** How many 404s this key has had, this one included. */
    fun strike(context: Context, mediaKey: String): Int {
        if (mediaKey.isEmpty()) return 0
        ensureCurrent(context)
        return try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val name = STRIKES + ":" + mediaKey
            val n = prefs.getInt(name, 0) + 1
            prefs.edit().putInt(name, n).apply()
            n
        } catch (t: Throwable) {
            1
        }
    }

    /**
     * The key is in a thread page again, so the worker holds it: forget both the strikes and the
     * write-off. Without this, a file that came back stays written off for the life of the install.
     */
    fun alive(context: Context, mediaKey: String) {
        if (mediaKey.isEmpty()) return
        try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val have = prefs.getStringSet(KEY, emptySet()) ?: emptySet()
            if (!have.contains(mediaKey) && prefs.getInt(STRIKES + ":" + mediaKey, 0) == 0) return
            prefs.edit().remove(STRIKES + ":" + mediaKey).putStringSet(KEY, (have - mediaKey).toSet()).apply()
            com.devicehealth.app.Trace.mark("media.gone.cleared")
            MediaDiag.step("media.gone.cleared", "ok", "", 0L, "", -1L)
        } catch (t: Throwable) {
            /* a list that cannot be kept costs one retry, never a crash */
        }
    }

    fun remember(context: Context, mediaKey: String) {
        if (mediaKey.isEmpty()) return
        ensureCurrent(context)
        try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val have = prefs.getStringSet(KEY, emptySet()) ?: emptySet()
            if (have.contains(mediaKey)) return
            prefs.edit().putStringSet(KEY, (have + mediaKey).toSet()).apply()
        } catch (t: Throwable) {
            /* a list that cannot be kept costs one retry, never a crash */
        }
    }

    fun isGone(context: Context, mediaKey: String): Boolean = try {
        ensureCurrent(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        (prefs.getStringSet(KEY, emptySet()) ?: emptySet()).contains(mediaKey)
    } catch (t: Throwable) {
        false
    }
}
