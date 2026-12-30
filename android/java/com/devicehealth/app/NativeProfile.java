package com.devicehealth.app;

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

    /* POST api/sessions/revoke-others -> {ok, token, signedOut}

       Ends every session of this account except this one, and answers a NEW token for this one:
       the worker raises the account's revoke line, which every token issued before it fails on its
       next request - including the token that asked. The caller puts the new one where it keeps
       the old, and nothing else on the phone changes. */
    static Result revokeOthers(String token) {
        return call("api/sessions/revoke-others", "POST", new JSONObject(), token, "application/json");
    }

    /* POST api/logout -> {ok} */
    static Result logout(String token) {
        return call("api/logout", "POST", new JSONObject(), token, "application/json");
    }

    /* POST api/upload?name=<name> with the bytes as the body -> {key}
       the page sends the same thing (uploadPlain, src/app.js lines 9723-9732). The type is the
       caller's: the picture flow sends sealed bytes as application/octet-stream (AvatarSeal). */
    /* THE FREEZE SWITCH: on freezes what the other phone is told about this account - its last seen,
       at the moment it is turned on, and its read marks, which stop being sent at all. Off restores
       both. One-sided on purpose: it changes what is written about this account, never what this
       account is shown about the other one. */
    static Result setFreeze(String token, boolean on) {
        JSONObject body = new JSONObject();
        try { body.put("on", on); } catch (Exception e) {}
        return call("api/freeze", "POST", body, token);
    }

    static Result upload(String token, byte[] bytes, String name, String type) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(Endpoints.base() + "api/upload?name=" + URLEncoder.encode(name, "UTF-8"));
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setDoOutput(true);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", type);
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
            URL u = new URL(Endpoints.base() + path);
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

    /* GET api/media/<key>?t=<token> - the page's avatarUrl(), src/app.js line 1723.
       The bytes come back sealed and are opened with the key this phone kept (AvatarSeal): a
       picture whose key is not here answers null, which is the letter the screens already draw. */
    static Bitmap picture(Context ctx, String token, String key) {
        byte[] plain = pictureBytes(ctx, token, key);
        return plain == null ? null : BitmapFactory.decodeByteArray(plain, 0, plain.length);
    }

    /* OURS: the same fetch and the same open, as the bytes the avatar store takes.
       The peer's picture is written to the recipient row the header draws, and that store is a file
       (AvatarHelper), not a decoded bitmap - so the plain JPEG comes back from here and the screen
       that wants a Bitmap decodes it itself. Everything else, including the diag rows, is unchanged:
       one path, one set of reasons. */
    /**
     * OURS: `/api/me` answers `avatar: null` for an account with no picture, and org.json's
     * `optString(name, "")` turns a JSON null into the four-character string "null". The phone then
     * asked for `/api/media/null`, the worker answered 400, and the report called it a failed fetch
     * (his device, 25 Dec, `key:null` in the server's own row). An account with no picture has no
     * key - this is the one place that decides it.
     */
    static String avatarKey(String raw) {
        if (raw == null) return "";
        String k = raw.trim();
        if (k.length() == 0 || "null".equalsIgnoreCase(k)) return "";
        return k;
    }

    static byte[] pictureBytes(Context ctx, String token, String key) {
        if (key == null || key.length() == 0) return null;
        /* OURS: the exact key this fetch is about to request, and where it came from - the one line
           that tells a stale key apart from a read bug when a picture will not appear */
        diagText(ctx, "fetch-key", key);
        HttpURLConnection c = null;
        try {
            URL u = new URL(Endpoints.base() + "api/media/" + URLEncoder.encode(key, "UTF-8")
                    + "?t=" + URLEncoder.encode(token == null ? "" : token, "UTF-8"));
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            InputStream in = c.getInputStream();
            byte[] body;
            try {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                body = bos.toByteArray();
            } finally { try { in.close(); } catch (Exception e) {} }
            byte[] plain = AvatarSeal.open(ctx, key, body);
            if (plain == null || plain.length == 0) {
                /* OURS: the picture came down and did not open. Two different faults, and the report
                   has to tell them apart: a body that is sealed and has no key on this install
                   (`no-key`, which is what a picture uploaded from ANOTHER phone always is - the key
                   never leaves the phone that made it), and a body that would not open (`open-null`). */
                diag(ctx, AvatarSeal.isPeerSealed(body)
                        ? ("conv-null:" + com.devicehealth.app.attach.MediaPipeline.lastKeyFailure())
                        : (AvatarSeal.isLocalSealed(body)
                            ? (AvatarSeal.keyFor(ctx, key).length() == 0 ? "no-key" : "open-null")
                            : "empty"), body == null ? 0 : body.length);
                return null;
            }
            diag(ctx, "opened", plain.length);
            return plain;
        } catch (Throwable t) {
            diag(ctx, "fetch-failed", 0);
            return null;
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Exception e) {} }
        }
    }

    /* the same row, for a step whose answer is a word or a key rather than a byte count */
    private static void diagText(Context c, String step, String detail) {
        try {
            com.devicehealth.app.chat.AvatarDiag.mark(c, step, detail == null ? "" : detail);
        } catch (Throwable t) {
            /* best effort */
        }
    }

    /* one row in the worker's diag table, rid "avatar": what the display side did with the picture */
    private static void diag(Context c, String step, int bytes) {
        try {
            com.devicehealth.app.chat.AvatarDiag.mark(c, "picture-" + step, String.valueOf(bytes));
        } catch (Throwable t) {
            /* best effort */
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
