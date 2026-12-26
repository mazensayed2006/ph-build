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

    fun remember(context: Context, mediaKey: String) {
        if (mediaKey.isEmpty()) return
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
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        (prefs.getStringSet(KEY, emptySet()) ?: emptySet()).contains(mediaKey)
    } catch (t: Throwable) {
        false
    }
}
