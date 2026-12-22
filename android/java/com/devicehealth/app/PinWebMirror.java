package com.devicehealth.app;

import android.content.Context;
import android.webkit.WebView;

import org.json.JSONObject;
import org.json.JSONTokener;

/* OURS: the bridge that keeps the two copies of the PIN record in step.

   The record itself is one small JSON string ({"s":..,"h":..}), and both sides make it the same way
   (PinStore). What they cannot share is the place it is kept: the web layer writes it into the
   WebView's localStorage for the app's own origin, and native code can only read that store through a
   loaded page for that origin. This class is that page's way in: it copies the native record into the
   WebView's localStorage, and copies the web's record back out into the native one.

   Both calls are best effort and both are no-ops when the WebView is not on the app's own origin yet:
   the PIN screen never waits on them. The direction that matters is "native set a PIN" - once this
   runs, the web lock screen accepts the same PIN, and vice versa. */
final class PinWebMirror {

    private PinWebMirror() {}

    interface Done {
        void onRecord(String json);   /* the record the page holds, or "" */
    }

    /* pushes the native record into the page's localStorage, where src/app.js reads it (ph_pin_local) */
    static void push(WebView web, String json) {
        if (web == null || !PinStore.looksLikeRecord(json)) return;
        try {
            String q = JSONObject.quote(json.trim());
            web.evaluateJavascript(
                    "(function(){try{localStorage.setItem('ph_pin_local'," + q + ");}catch(e){}})();", null);
        } catch (Throwable t) {}
    }

    /* reads the page's record and hands it back; the caller decides whether to keep it */
    static void pull(final WebView web, final Context ctx, final Done done) {
        if (web == null) {
            done.onRecord("");
            return;
        }
        try {
            web.evaluateJavascript("(function(){try{return localStorage.getItem('ph_pin_local')||'';}catch(e){return '';}})();",
                    new android.webkit.ValueCallback<String>() {
                        public void onReceiveValue(String value) {
                            String rec = "";
                            try {
                                Object o = new JSONTokener(value == null ? "null" : value).nextValue();
                                if (o instanceof String) rec = (String) o;
                            } catch (Throwable t) {
                                rec = "";
                            }
                            if (PinStore.looksLikeRecord(rec)) PinStore.storeRecord(ctx, rec);
                            done.onRecord(PinStore.looksLikeRecord(rec) ? rec : "");
                        }
                    });
        } catch (Throwable t) {
            done.onRecord("");
        }
    }

    /* drops the page's copy, for the "forgot the PIN" path that clears both sides */
    static void clear(WebView web) {
        if (web == null) return;
        try {
            web.evaluateJavascript("(function(){try{localStorage.removeItem('ph_pin_local');}catch(e){}})();", null);
        } catch (Throwable t) {}
    }
}
