package com.devicehealth.app;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * OURS: the copy of the page's own keys that a native screen can read.
 *
 * The page owns them - 'ph_t' is the session token, 'ph_notif' and 'ph_auto' are the two switches -
 * and it keeps them in the WebView's localStorage. A native screen cannot read another context's
 * localStorage, and android.webkit.WebStorage is the site's quota store, not this: it has no key to
 * read. So the page pushes every write of these three keys across the bridge (MainActivity's
 * pref(), src/app.js's one hook) and this holds the copy. Reads are synchronous, which is what a
 * switch on a settings screen needs, and the page is still the only thing that decides a value.
 */
public final class WebSession {

    private static final String PREFS = "ph_web";

    private WebSession() { }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /* public because the bridge's identity call needs the session too (net/TokenStore.kt): the same
       token, read from the same place, not a second copy that can drift */
    public static String read(Context c, String key) {
        if (c == null || key == null) return "";
        String v = prefs(c).getString(key, "");
        return v == null ? "" : v;
    }

    static boolean write(Context c, String key, String value) {
        if (c == null || key == null) return false;
        prefs(c).edit().putString(key, value == null ? "" : value).apply();
        return true;
    }

    static void clear(Context c, String... keys) {
        if (c == null) return;
        SharedPreferences.Editor e = prefs(c).edit();
        for (String k : keys) if (k != null) e.remove(k);
        e.apply();
    }
}
