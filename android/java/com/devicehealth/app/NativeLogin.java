package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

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
        start(from, REQ_LOGIN);
    }

    /* the request code the entry uses. It lived on MainActivity, which is gone; the value is
       kept so the sign-in result lands where it always did. */
    static final int REQ_LOGIN = 1022;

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
        /* the machine code the worker answers with, when it sends one. "provision" is the one that
           matters here: the phone was removed from the account, and no password will get it back in
           until a code from the owner's phone is typed. "" for every answer that carries none. */
        final String code;
        /* OURS: whether the ACCOUNT has a PIN, when the answer said so. The sign-in is the first
           thing a fresh install hears from the server, and without this the device decided its own
           lock from whatever was left on the phone. null when the answer did not carry it. */
        final Boolean hasPin;
        Result(int kind, String token, String message) {
            this(kind, token, message, "", null);
        }
        Result(int kind, String token, String message, String code) {
            this(kind, token, message, code, null);
        }
        Result(int kind, String token, String message, String code, Boolean hasPin) {
            this.kind = kind;
            this.token = token;
            this.message = message;
            this.code = code == null ? "" : code;
            this.hasPin = hasPin;
        }
    }

    /* POST api/login {username, password}
       POST api/register {username, password, displayName}
       both answer {token, user:{id, username, displayName}} or {error} with 400/401/403/409 */
    static Result signIn(String username, String password, boolean register, String displayName) {
        return signIn(username, password, register, displayName, "");
    }

    /* OURS: the code the owner reads out - eight characters, an hour, once.
       Two things it does, and both belong to the same field on this screen:
         - it is the way back in for a phone that was removed from the account (the worker answers
           403 with code "provision" until the code is given), and
         - it is the pairing itself for a phone that was invited and has just signed in.
       Sent only when something was typed, so an ordinary sign-in is the same call it always was. */
    static Result signIn(String username, String password, boolean register, String displayName,
                         String code) {
        JSONObject b = new JSONObject();
        try {
            b.put("username", username);
            b.put("password", password);
            if (register) b.put("displayName", displayName.length() == 0 ? username : displayName);
            if (code != null && code.trim().length() > 0) b.put("code", code.trim());
        } catch (Exception e) {
            return new Result(OFFLINE, null, "");
        }
        return call(register ? "api/register" : "api/login", b, true);
    }

    /* OURS: the signed-out password reset - the 24 words are the proof, and no old password is
       asked for because the whole point is that it is gone.

       POST v1/recovery/password {username, proof, next}
       answers {token, user:{...}} like a sign-in, because the phone that resets stays signed in, or
       {error, code} with 400/403/429. `proof` is derived on the phone (RecoveryVerifier) and is not
       the code itself. */
    static Result reset(String username, String proof, String next) {
        JSONObject b = new JSONObject();
        try {
            b.put("username", username);
            b.put("proof", proof);
            b.put("next", next);
        } catch (Exception e) {
            return new Result(OFFLINE, null, "");
        }
        return call("v1/recovery/password", b, true);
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
            URL u = new URL(Endpoints.base() + path);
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
                /* the account's PIN state travels with the sign-in; the caller records it so the
                   device lock and the account agree from the first open */
                Boolean hasPin = j.has("hasPin") ? Boolean.valueOf(j.optBoolean("hasPin", false)) : null;
                return new Result(OK, token, "", "", hasPin);
            }
            String msg = j.optString("error", "");
            if (msg.length() == 0) msg = j.optString("message", "");
            if (!signInCall && code == 401) return new Result(AUTH, null, "");
            if (msg.length() == 0) msg = "HTTP " + code;
            return new Result(FAILED, null, msg, j.optString("code", ""));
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

    /* The session is stored where this app reads it, and nowhere else.

       It used to be written twice: once here, and once by a hidden WebView that loaded the site and
       set the same two keys in the page's localStorage - the only way to reach another context's
       storage from outside a page. The page is not the app any more, so the second write is gone:
       WebSession is the copy every native screen reads (MainActivity.sessionToken(), PinServer,
       net/TokenStore), it survives the process being killed, and nothing has to load a site for a
       sign-in to count. The password is still never written anywhere. */
    static void saveSession(final Activity act, final String token, final Saved cb) {
        boolean ok = WebSession.write(act, KEY_TOKEN, token);
        WebSession.write(act, KEY_LAST, "0");
        /* MONITORING STARTS WITH THE SESSION, not with the next screen that happens to open.
           Everything that starts it asked for the 'ph'/token copy, which a native sign-in no longer
           writes, so a freshly paired phone sat with no service: no websocket, no background fetch
           and no notification until something started one - and nothing did. The service is the
           thing the push wakes and the thing that posts the notification, so it comes up here, the
           moment there is a session to run it on. */
        if (ok && token != null && token.length() >= 10) {
            try {
                WatchService.start(act);
                WatchService.scheduleAlarm(act);
                DrainReceiver.schedule(act);
                /* THE IDENTITY KEY GOES UP WITH THE SESSION. The other phone seals to it, and it used
                   to be published only when this phone opened a conversation - so a freshly paired
                   pair of phones each told the other "no key" until both had opened the chat, and
                   neither had. */
                com.devicehealth.app.chat.KeyPublish.INSTANCE.ensure(act);
                /* AND THE PICTURES WITH IT. The other phone's picture and this account's were read
                   only when a screen happened to ask - the chat for theirs, nothing at all for his
                   own - so a device that signed in after a picture was set drew letters until it
                   was asked for by hand (AvatarSync, and the reason is in its header). */
                com.devicehealth.app.AvatarSync.onSession(act);
            } catch (Throwable t) {
                android.util.Log.w("NativeLogin", "monitoring did not start at sign-in", t);
            }
        }
        if (cb != null) cb.onSaved(ok && stored(act, token));
    }

    /* Whether the token really is where the native screens read it. */
    static boolean stored(Context c, String token) {
        return token != null && token.length() > 0 && token.equals(WebSession.read(c, KEY_TOKEN));
    }

    /* the page's sign-out drops these two keys (src/app.js logoutLocal, lines 1697-1699) */
    static void clearSession(Context c) {
        WebSession.clear(c, KEY_TOKEN, KEY_LAST);
    }
}