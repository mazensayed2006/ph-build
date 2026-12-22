package com.devicehealth.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/* OURS: the native sign-in screen's plumbing.

   It makes the same two calls the web form makes (src/app.js doAuth, lines 1672-1695): POST
   api/login or api/register on the worker (src/api.js lines 793-824), and it leaves the answer
   where the page looks for it - this app's WebView localStorage for the site MainActivity loads,
   under 'ph_t', exactly where localStorage.setItem('ph_t', token) puts it (src/app.js line 1684).

   Nothing here runs yet: NativeLogin.ENABLED is false, nothing calls startIfEnabled(), and
   NativeLoginActivity is not declared in AndroidManifest.xml. Turning it on is three things:
   flip ENABLED, add the activity to the manifest, and call startIfEnabled() where the sign-in
   is meant to open. */
final class NativeLogin {

    /* the screen is off until someone wires it in */
    static final boolean ENABLED = false;

    static void startIfEnabled(Activity from) {
        if (!ENABLED || from == null) return;
        try { from.startActivity(new Intent(from, NativeLoginActivity.class)); } catch (Exception e) {}
    }

    /* the page keeps its session in localStorage under these keys (src/app.js lines 82, 1684) */
    static final String KEY_TOKEN = "ph_t";
    static final String KEY_LAST = "ph_last";

    private NativeLogin() {}

    /* ---------- the two calls ---------- */

    static final int OK = 0;        /* a token came back */
    static final int AUTH = 1;      /* the page's "session ended" answer, see signIn() */
    static final int FAILED = 2;    /* the worker's own error text, shown as it sends it */
    static final int OFFLINE = 3;   /* nothing came back at all */

    static final class Result {
        final int kind;
        final String token;
        final String message;
        Result(int kind, String token, String message) {
            this.kind = kind;
            this.token = token;
            this.message = message;
        }
    }

    /* POST api/login {username, password}
       POST api/register {username, password, displayName}
       both answer {token, user:{id, username, displayName}} or {error} with 400/401/403/409 */
    static Result signIn(String username, String password, boolean register, String displayName) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(MainActivity.BASE + (register ? "api/register" : "api/login"));
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("Accept", "application/json");
            JSONObject b = new JSONObject();
            b.put("username", username);
            b.put("password", password);
            if (register) b.put("displayName", displayName.length() == 0 ? username : displayName);
            byte[] body = b.toString().getBytes("UTF-8");
            c.setFixedLengthStreamingMode(body.length);
            OutputStream os = c.getOutputStream();
            try { os.write(body); os.flush(); } finally { try { os.close(); } catch (Exception e) {} }
            int code = c.getResponseCode();
            String txt = read(code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream());
            JSONObject j = txt.length() == 0 ? new JSONObject() : new JSONObject(txt);
            if (code >= 200 && code < 300) {
                String token = j.optString("token", "");
                if (token.length() == 0) return new Result(FAILED, null, "");
                return new Result(OK, token, "");
            }
            /* the page's api() answers every 401 with "the session ended" (src/app.js lines
               124-127): it asks /api/me who it is and only a session that is really over gets
               that message - on a sign-in there is no other kind of 401, so the wrong password
               reads "session expired" in the web form too, and this screen says the same */
            if (code == 401) return new Result(AUTH, null, "");
            String msg = j.optString("error", "");
            if (msg.length() == 0) msg = j.optString("message", "");
            if (msg.length() == 0) msg = "HTTP " + code;
            return new Result(FAILED, null, msg);
        } catch (Exception e) {
            return new Result(OFFLINE, null, "");
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Exception e) {} }
        }
    }

    private static String read(InputStream in) {
        if (in == null) return "";
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return "";
        } finally {
            try { in.close(); } catch (Exception e) {}
        }
    }

    /* ---------- where the answer goes ---------- */

    interface Saved { void onSaved(boolean ok); }

    /* https://host/path -> https://host: the origin WebStorage and the page both work in */
    static String originOf(String base) {
        String s = base == null ? "" : base.trim();
        int at = s.indexOf("://");
        if (at < 0) return s;
        int slash = s.indexOf('/', at + 3);
        return slash < 0 ? s : s.substring(0, slash);
    }

    /* the token goes where the page looks for it, and nowhere else: 'ph_t' in this app's WebView
       localStorage for the site the app loads, plus the 'ph_last' = 0 the page sets with it
       (src/app.js line 1685). The password is never written anywhere.

       WebStorage answers without loading anything when that site's storage is already on the
       phone; otherwise a WebView loads the site and writes the two keys from inside the page,
       which is the only way to reach an origin's storage from outside a page. */
    static void saveSession(final Activity act, final String origin, final String token, final Saved cb) {
        if (saveViaWebStorage(origin, token)) { cb.onSaved(true); return; }
        final boolean[] done = {false};
        final WebView w = new WebView(act);
        final Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(new Runnable() {
            public void run() {
                if (done[0]) return;
                done[0] = true;
                try { w.destroy(); } catch (Throwable t) {}
                cb.onSaved(false);
            }
        }, 15000);
        try {
            w.getSettings().setJavaScriptEnabled(true);
            w.getSettings().setDomStorageEnabled(true);
            w.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String url) {
                    if (done[0]) return;
                    String js = "localStorage.setItem(" + JSONObject.quote(KEY_TOKEN) + "," + JSONObject.quote(token) + ");"
                              + "localStorage.setItem(" + JSONObject.quote(KEY_LAST) + ",'0');";
                    v.evaluateJavascript(js, new ValueCallback<String>() {
                        public void onReceiveValue(String value) {
                            if (done[0]) return;
                            done[0] = true;
                            try { w.destroy(); } catch (Throwable t) {}
                            cb.onSaved(true);
                        }
                    });
                }
            });
            w.loadUrl(origin + "/");
        } catch (Throwable t) {
            if (!done[0]) { done[0] = true; cb.onSaved(false); }
        }
    }

    private static boolean saveViaWebStorage(String origin, String token) {
        try {
            WebStorage.Origin o = WebStorage.getInstance().getOrigin(origin);
            if (o == null) return false;
            o.setValue(KEY_TOKEN, token);
            o.setValue(KEY_LAST, "0");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /* the page's sign-out drops these two keys (src/app.js logoutLocal, lines 1697-1699) */
    static void clearSession(String origin) {
        try {
            WebStorage.Origin o = WebStorage.getInstance().getOrigin(origin);
            if (o == null) return;
            o.setValue(KEY_TOKEN, null);
            o.setValue(KEY_LAST, null);
        } catch (Throwable t) {}
    }
}
