package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/* OURS: the account's calls, shared by every screen that needs them.

   Every call here is one the page already makes from its settings sheet (src/app.js lines
   10581-10626 and 1705-1709) against the worker's account routes (src/api.js lines 856-884,
   981-993, 831-854): /api/me, /api/account/display, /api/account/username, /api/password,
   /api/account/avatar, /api/upload and /api/logout. The token it sends is the one the page keeps
   in its own localStorage under 'ph_t' - nothing new is stored, and no password is written.

   It used to be the plumbing of a screen of its own (NativeProfileActivity). That screen is
   retired: every row it held is a row on the account screen (NativeOwnerDashActivity), and the
   calls stayed here because the chat, the account screen and the picture flow all read them.
   See android/NATIVE-OWNER-DASH.md and android/NATIVE-PROFILE.md. */
final class NativeProfile {

    /* the switch the page's row reads: off leaves the row out and the call a no-op */
    static final boolean ENABLED = true;

    /* THE WAY IN, kept because four call sites still name it. The screen it used to open is gone,
       so it opens the account screen - the one that holds everything the profile screen held. It
       stays in this class rather than moving to NativeDash because those callers are MainActivity's
       bridge methods (openNativeAccount, openNativeProfile, reopenLastNative): until they are
       rewritten by hand, this is what keeps every one of them a live screen instead of a dead tap. */
    static void startIfEnabled(Activity from) {
        if (!ENABLED || from == null) return;
        NativeOwnerDashActivity.open(from);
    }

    /* the page's own session keys (src/app.js lines 82, 1684, 1698-1701) */
    static final String KEY_TOKEN = "ph_t";
    static final String KEY_LAST = "ph_last";

    private NativeProfile() {}

    /* ---------- the answers ---------- */

    static final int OK = 0;
    static final int AUTH = 1;      /* the session is over: every route here needs one */
    static final int FAILED = 2;    /* the worker's own error text, shown as it sends it */
    static final int OFFLINE = 3;   /* nothing came back at all */

    static final class Result {
        final int kind;
        final String message;
        final JSONObject json;
        Result(int kind, String message, JSONObject json) {
            this.kind = kind;
            this.message = message;
            this.json = json;
        }
    }

    /* ---------- the calls ---------- */

    /* GET api/me -> {user:{id,username,displayName,isOwner}, hasPin, avatar, peer:{...}|null} */
    static Result me(String token) {
        return call("api/me", "GET", null, token, "application/json");
    }

    /* POST api/account/display {displayName, peerName} -> {ok, displayName, peerName} */
    static Result display(String token, String displayName, String peerName) {
        JSONObject b = new JSONObject();
        try {
            b.put("displayName", displayName);
            if (peerName != null && peerName.length() > 0) b.put("peerName", peerName);
        } catch (Exception e) { return new Result(OFFLINE, "", null); }
        return call("api/account/display", "POST", b, token, "application/json");
    }

    /* POST api/account/username {username, current} -> {ok, username} */
    static Result username(String token, String username, String current) {
        JSONObject b = new JSONObject();
        try {
            b.put("username", username);
            b.put("current", current);
        } catch (Exception e) { return new Result(OFFLINE, "", null); }
        return call("api/account/username", "POST", b, token, "application/json");
    }

    /* POST api/password {current, next} -> {ok} */
    static Result password(String token, String current, String next) {
        JSONObject b = new JSONObject();
        try {
            b.put("current", current);
            b.put("next", next);
        } catch (Exception e) { return new Result(OFFLINE, "", null); }
        return call("api/password", "POST", b, token, "application/json");
    }

    /* POST api/account/avatar {key} -> {ok, avatar} */
    static Result avatar(String token, String key) {
        JSONObject b = new JSONObject();
        try { b.put("key", key); } catch (Exception e) { return new Result(OFFLINE, "", null); }
        return call("api/account/avatar", "POST", b, token, "application/json");
    }

    /* POST api/logout -> {ok} */
    static Result logout(String token) {
        return call("api/logout", "POST", new JSONObject(), token, "application/json");
    }

    /* POST api/upload?name=avatar.jpg with the bytes as the body -> {key}
       the page sends the same thing (uploadPlain, src/app.js lines 9723-9732) */
    static Result upload(String token, byte[] bytes, String name) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(MainActivity.BASE + "api/upload?name=" + URLEncoder.encode(name, "UTF-8"));
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setDoOutput(true);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "image/jpeg");
            c.setFixedLengthStreamingMode(bytes.length);
            OutputStream os = c.getOutputStream();
            try { os.write(bytes); os.flush(); } finally { try { os.close(); } catch (Exception e) {} }
            return read(c);
        } catch (Exception e) {
            return new Result(OFFLINE, "", null);
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Exception e) {} }
        }
    }

    /* the same call for every route that speaks JSON, which is every route this screen and the
       dashboard use: one header set, one timeout, one reading of the answer */
    static Result call(String path, String method, JSONObject body, String token) {
        return call(path, method, body, token, "application/json");
    }

    /* package-private: the owner dashboard's own calls go through this one, so the two halves of
       the account screen cannot send two different headers or two different timeouts */
    static Result call(String path, String method, JSONObject body, String token, String contentType) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(MainActivity.BASE + path);
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Authorization", "Bearer " + (token == null ? "" : token));
            c.setRequestProperty("Accept", "application/json");
            if (body != null) {
                byte[] out = body.toString().getBytes("UTF-8");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", contentType + "; charset=utf-8");
                c.setFixedLengthStreamingMode(out.length);
                OutputStream os = c.getOutputStream();
                try { os.write(out); os.flush(); } finally { try { os.close(); } catch (Exception e) {} }
            }
            return read(c);
        } catch (Exception e) {
            return new Result(OFFLINE, "", null);
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Exception e) {} }
        }
    }

    private static Result read(HttpURLConnection c) {
        try {
            int code = c.getResponseCode();
            String txt = text(code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream());
            JSONObject j = txt.length() == 0 ? new JSONObject() : new JSONObject(txt);
            if (code >= 200 && code < 300) return new Result(OK, "", j);
            /* every route this screen calls needs a session, so a 401 here is a session that ended
               (the page's api() answers the same way, src/app.js lines 124-127) */
            if (code == 401) return new Result(AUTH, "", null);
            String msg = j.optString("error", "");
            if (msg.length() == 0) msg = j.optString("message", "");
            if (msg.length() == 0) msg = "HTTP " + code;
            return new Result(FAILED, msg, j);
        } catch (Exception e) {
            return new Result(OFFLINE, "", null);
        }
    }

    private static String text(InputStream in) {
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

    /* ---------- the picture ---------- */

    /* GET api/media/<key>?t=<token> - the page's avatarUrl(), src/app.js line 1723 */
    static Bitmap picture(String token, String key) {
        if (key == null || key.length() == 0) return null;
        HttpURLConnection c = null;
        try {
            URL u = new URL(MainActivity.BASE + "api/media/" + URLEncoder.encode(key, "UTF-8")
                    + "?t=" + URLEncoder.encode(token == null ? "" : token, "UTF-8"));
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            InputStream in = c.getInputStream();
            try { return BitmapFactory.decodeStream(in); } finally { try { in.close(); } catch (Exception e) {} }
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Exception e) {} }
        }
    }

    /* ---------- the session in the page's localStorage ---------- */

    /* https://host/path -> https://host */
    static String originOf(String base) {
        String s = base == null ? "" : base.trim();
        int at = s.indexOf("://");
        if (at < 0) return s;
        int slash = s.indexOf('/', at + 3);
        return slash < 0 ? s : s.substring(0, slash);
    }

    /* the token the page signed in with. It is in this app's WebView storage for the site the app
       loads, put there by the page itself (src/app.js line 1684). Empty means there is no session
       on this phone: the screen says so instead of asking the worker. */
    static String token(Context c) {
        return WebSession.read(c, KEY_TOKEN);
    }

    /* the page's sign-out drops these two keys (src/app.js lines 1697-1701) */
    static void clearSession(Context c) {
        WebSession.clear(c, KEY_TOKEN, KEY_LAST);
    }
}
