package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.webkit.ValueCallback;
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

   It reads the worker's answers the way they mean them, not the way the page folds them: a 401
   from the sign-in itself is the credentials being refused (the worker's own words), and only a
   401 from another endpoint is a session that ended. See call().

   It is wired in: the page's hidden entry (five taps on the battery card) asks MainActivity's
   bridge for this screen, the activity is declared in AndroidManifest.xml, and it is started for
   a result so the page can be told when the token is in. The page takes the token back through
   the same bridge and carries on where it was, without a reload - android/NATIVE-LOGIN.md. */
final class NativeLogin {

    /* on: the hidden five taps open this screen instead of the page's own form */
    static final boolean ENABLED = true;

    /* The page's entry: the hidden five taps. Answers whether the screen took over, so the caller
       can put the page's own form up instead of leaving him on a screen that never opens. */
    static boolean start(Activity from, int requestCode) {
        if (!ENABLED || from == null) return false;
        try {
            from.startActivityForResult(new Intent(from, NativeLoginActivity.class), requestCode);
            try { from.overridePendingTransition(0, 0); } catch (Throwable t) {}
            return true;
        } catch (Exception e) {
            /* a screen that will not open has to say so: a catch that swallows this is a
               button that does nothing, and nothing in the log to say why */
            android.util.Log.e("NativeLogin", "NativeLoginActivity did not start", e);
            return false;
        }
    }

    /* The lock screen's session ended: open the sign-in with no result to wait for. Same switch as
       the entry above, so a build with the screen off leaves the page's own form as the way in. */
    static void startIfEnabled(Activity from) {
        /* the same request code the entry uses: MainActivity.onActivityResult only answers
           REQ_LOGIN, so a sign-in opened from the lock screen used to finish with nobody listening -
           the token never reached the page and he landed on the health screen, signed out. */
        start(from, MainActivity.REQ_LOGIN);
    }

    /* the page keeps its session in localStorage under these keys (src/app.js lines 82, 1684) */
    static final String KEY_TOKEN = "ph_t";
    static final String KEY_LAST = "ph_last";

    private NativeLogin() {}

    /* ---------- the two calls ---------- */

    static final int OK = 0;        /* a token came back */
    static final int AUTH = 1;      /* a 401 from an endpoint that is not the sign-in itself */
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
        JSONObject b = new JSONObject();
        try {
            b.put("username", username);
            b.put("password", password);
            if (register) b.put("displayName", displayName.length() == 0 ? username : displayName);
        } catch (Exception e) {
            return new Result(OFFLINE, null, "");
        }
        return call(register ? "api/register" : "api/login", b, true);
    }

    /* every call to the worker goes through here.

       signInCall says which kind of call this is, because a 401 does not mean the same thing in
       both: from api/login or api/register it is the credentials being refused, and the worker
       says why in its own words ("بيانات الدخول غير صحيحة"); from any other endpoint it is a
       session that ended. The page's api() (src/app.js lines 124-127) folds both into "session
       expired", which reads as a lie next to a wrong password - this screen does not copy that,
       and the page is being fixed on its own side. */
    static Result call(String path, JSONObject body, boolean signInCall) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(MainActivity.BASE + path);
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("Accept", "application/json");
            byte[] out = body.toString().getBytes("UTF-8");
            c.setFixedLengthStreamingMode(out.length);
            OutputStream os = c.getOutputStream();
            try { os.write(out); os.flush(); } finally { try { os.close(); } catch (Exception e) {} }
            int code = c.getResponseCode();
            String txt = read(code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream());
            JSONObject j = txt.length() == 0 ? new JSONObject() : new JSONObject(txt);
            if (code >= 200 && code < 300) {
                String token = j.optString("token", "");
                /* a 2xx without a token is a sign-in that did not happen */
                if (token.length() == 0) return new Result(FAILED, null, "");
                return new Result(OK, token, "");
            }
            String msg = j.optString("error", "");
            if (msg.length() == 0) msg = j.optString("message", "");
            if (!signInCall && code == 401) return new Result(AUTH, null, "");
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

    /* https://host/path -> https://host: the origin the page loads, and the one the token belongs to */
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

       A WebView loads the site and writes the two keys from inside the page, which is the only way
       to reach an origin's storage from outside a page; the copy the native screens read is written
       first (WebSession), so a screen opened before the page has loaded still sees the session. */
    static void saveSession(final Activity act, final String origin, final String token, final Saved cb) {
        WebSession.write(act, KEY_TOKEN, token);
        WebSession.write(act, KEY_LAST, "0");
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



    /* Whether the token really is where the native screens read it. The hidden write below is the
       only step here that can fail while the session is already stored, and a sign-in that worked
       must not be reported as one that did not: the page takes the token over the bridge and
       writes its own storage either way. */
    static boolean stored(Context c, String token) {
        return token != null && token.length() > 0 && token.equals(WebSession.read(c, KEY_TOKEN));
    }

    /* the page's sign-out drops these two keys (src/app.js logoutLocal, lines 1697-1699) */
    static void clearSession(Context c) {
        WebSession.clear(c, KEY_TOKEN, KEY_LAST);
    }
}

