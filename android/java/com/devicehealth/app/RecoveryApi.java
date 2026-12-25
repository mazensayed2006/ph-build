package com.devicehealth.app;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * OURS: the three calls the recovery code needs, and nothing else.
 *
 * GET  /api/rec   the box the other phone left for this account
 * GET  /api/keys  the other phone's public key, to seal the code to
 * POST /api/rec   leave this phone's box for the other one
 *
 * Every failure is a quiet "" or false: the screen keeps working and says what it can, and no call
 * here writes anything on the phone. The session token and base come from PinServer, which is where
 * the rest of the native screens read them.
 */
final class RecoveryApi {

    private RecoveryApi() {}

    /** The box waiting for this account, "" when there is none or the call did not work. */
    static String box(Context c) {
        String json = get(c, "api/rec");
        if (json.length() == 0) return "";
        return Recovery.field(json, "box");
    }

    /** The other phone's public key, base64 raw, "" when there is none or the call did not work. */
    static String peerPublic(Context c) {
        String json = get(c, "api/keys");
        if (json.length() == 0) return "";
        return Recovery.field(json, "pub");
    }

    /** Leaves this phone's box for the other one. False when it did not reach the server. */
    static boolean postBox(Context c, String box) {
        if (box == null || box.length() == 0) return false;
        try {
            JSONObject body = new JSONObject();
            body.put("box", box);
            body.put("at", System.currentTimeMillis());
            int code = send(c, "api/rec", "POST", body.toString());
            return code >= 200 && code < 300;
        } catch (Throwable t) {
            return false;
        }
    }

    /* ---------- the two calls underneath ---------- */

    private static String get(Context c, String path) {
        try {
            String out = read(c, path, "GET", null);
            return out == null ? "" : out;
        } catch (Throwable t) {
            return "";
        }
    }

    private static int send(Context c, String path, String method, String json) {
        HttpURLConnection conn = null;
        try {
            if (PinServer.token(c).length() < 10) return -1;
            conn = (HttpURLConnection) new URL(PinServer.base(c) + path).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Authorization", "Bearer " + PinServer.token(c));
            if (json != null) {
                conn.setRequestProperty("content-type", "application/json");
                conn.setDoOutput(true);
                OutputStream os = conn.getOutputStream();
                os.write(json.getBytes("UTF-8"));
                os.close();
            }
            return conn.getResponseCode();
        } catch (Throwable t) {
            return -1;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable t) {}
        }
    }

    private static String read(Context c, String path, String method, String json) {
        HttpURLConnection conn = null;
        try {
            if (PinServer.token(c).length() < 10) return "";
            conn = (HttpURLConnection) new URL(PinServer.base(c) + path).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Authorization", "Bearer " + PinServer.token(c));
            if (json != null) {
                conn.setRequestProperty("content-type", "application/json");
                conn.setDoOutput(true);
                OutputStream os = conn.getOutputStream();
                os.write(json.getBytes("UTF-8"));
                os.close();
            }
            if (conn.getResponseCode() != 200) return "";
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return bos.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable t) {}
        }
    }
}
