package com.devicehealth.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/* OURS: the three PIN calls the web lock screen makes, on the native side.

   src/app.js talks to the same server: POST /api/pin/verify {pin} answers 403 for a wrong PIN, 401
   when the session is gone, and 200 {ok:true,hasPin:...} for a right one; POST /api/pin/set
   {pin,old_pin} is the set-up path (400 for a bad shape, 403 when the current PIN is wrong); POST
   /api/pin/clear {password} drops the lock with the account password. Every call carries the session
   token as "Authorization: Bearer <token>", which is what the web's api() helper sends and what the
   native side already keeps in the "ph" preferences (MainActivity, startWatch). */
final class PinServer {

    static final int NETWORK = 0;   /* no answer at all: the caller falls back to the phone's copy */

    private PinServer() {}

    static String base(Context c) {
        try {
            SharedPreferences p = c.getSharedPreferences("ph", Context.MODE_PRIVATE);
            String b = p.getString("base", MainActivity.BASE);
            if (b == null || b.length() == 0) b = MainActivity.BASE;
            if (!b.endsWith("/")) b = b + "/";
            return b;
        } catch (Throwable t) {
            return MainActivity.BASE;
        }
    }

    static String token(Context c) {
        try {
            /* The page's own copy first. It is written on every sign-in (WebSession, the page's pref
               hook: 'ph_t'), and it is the same one the dashboard reads. The watch service's copy in
               "ph" is the fallback, and it only exists once monitoring has been started - which is
               why a PIN checked before that went to the server with no token at all and came back
               401, read as "session ended" while the session was perfectly alive. */
            String t = WebSession.read(c, "ph_t");
            if (t != null && t.length() >= 10) return t;
            String watched = c.getSharedPreferences("ph", Context.MODE_PRIVATE).getString("token", "");
            return watched == null ? "" : watched;
        } catch (Throwable t) {
            return "";
        }
    }

    static boolean hasSession(Context c) {
        return token(c).length() >= 10;
    }

    /* 200 right, 403 wrong, 401 session ended, 0 no answer */
    static int verify(Context c, String pin) {
        return post(c, "api/pin/verify", body("pin", pin, null));
    }

    /* 200 set, 400 the shape was refused, 403 the current PIN is wrong, 401 session ended, 0 no answer */
    static int set(Context c, String pin, String oldPin) {
        return post(c, "api/pin/set", body("pin", pin, oldPin));
    }

    /* 200 the lock is gone, 403 wrong account password, 401 session ended, 0 no answer */
    static int clearWithPassword(Context c, String password) {
        try {
            JSONObject o = new JSONObject();
            o.put("password", password == null ? "" : password);
            return post(c, "api/pin/clear", o.toString());
        } catch (Throwable t) {
            return NETWORK;
        }
    }

    /* Whether this account has a lock, which is the only thing that decides it: the phone's own
       record survives a sign-out and a new account on the same phone, and that is how a brand-new
       account was asked for a PIN it never set. TRUE/FALSE from GET /api/me, null when the server
       could not answer (the phone's record then stands). */
    static Boolean hasPinOnAccount(Context c) {
        JSONObject me = me(c);
        if (me == null) return null;
        return me.optBoolean("hasPin", false) ? Boolean.TRUE : Boolean.FALSE;
    }

    /* the account this session belongs to, or "" when the server cannot say */
    static String accountId(Context c) {
        JSONObject me = me(c);
        if (me == null) return "";
        JSONObject u = me.optJSONObject("user");
        return u == null ? "" : u.optString("id", "");
    }

    /* GET /api/me, parsed: {user:{id,username,...}, peer, hasPin}. null when there is no session or
       no answer, which every caller reads as "the phone's own record decides". */
    static JSONObject me(Context c) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(base(c) + "api/me");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            String tok = token(c);
            /* no token is no session, not an ended one: null leaves the phone's own record standing */
            if (tok.length() < 10) return null;
            conn.setRequestProperty("Authorization", "Bearer " + tok);
            if (conn.getResponseCode() != 200) return null;
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return new JSONObject(bos.toString("UTF-8"));
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable t) {}
        }
    }

    private static String body(String pinKey, String pin, String oldPin) {
        try {
            JSONObject o = new JSONObject();
            o.put(pinKey, PinStore.normPin(pin));
            if (oldPin != null) o.put("old_pin", PinStore.normPin(oldPin));
            return o.toString();
        } catch (Throwable t) {
            return "{}";
        }
    }

    private static int post(Context c, String path, String json) {
        HttpURLConnection conn = null;
        try {
            /* an unauthenticated call can only answer 401, and 401 is what this app reads as "your
               session ended" - so it is not made. The caller treats NETWORK as "ask the phone",
               which is the record that actually belongs to this lock. */
            if (token(c).length() < 10) return NETWORK;
            URL url = new URL(base(c) + path);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Authorization", "Bearer " + token(c));
            conn.setRequestProperty("content-type", "application/json");
            conn.setDoOutput(true);
            OutputStream os = conn.getOutputStream();
            os.write(json.getBytes("UTF-8"));
            os.close();
            int code = conn.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            if (in != null) {
                ByteArrayOutputStream sink = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) sink.write(buf, 0, n);
                in.close();
            }
            return code;
        } catch (Throwable t) {
            return NETWORK;
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (Throwable t) {}
            }
        }
    }
}
