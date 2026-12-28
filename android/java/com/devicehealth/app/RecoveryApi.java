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
public final class RecoveryApi {

    private RecoveryApi() {}

    /** The box waiting for this account, "" when there is none or the call did not work. */
    static String box(Context c) {
        String json = get(c, "api/rec");
        if (json.length() == 0) return "";
        return Recovery.field(json, "box");
    }

    /**
     * OURS: the box that carries the other phone's identity, sealed to this phone's key.
     *
     * The code box answers "what are the words"; this one answers "what is the key", which is the
     * thing a phone that already has an identity of its own has to adopt before anything sealed on the
     * other side opens here. Sealed the same way (ECDH to the published key), so nothing is typed.
     */
    public static String idBox(Context c) {
        String json = get(c, "api/rec");
        if (json.length() == 0) return "";
        return Recovery.field(json, "idBox");
    }

    /** Leaves the identity box beside the code box. False when it did not reach the server. */
    static boolean postIdBox(Context c, String idBox) {
        if (idBox == null || idBox.length() == 0) return false;
        try {
            JSONObject body = new JSONObject();
            body.put("idBox", idBox);
            body.put("at", System.currentTimeMillis());
            int code = send(c, "api/rec", "POST", body.toString());
            return code >= 200 && code < 300;
        } catch (Throwable t) {
            return false;
        }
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

    /**
     * OURS: the value the 24 words prove, left on the worker so a forgotten password can be replaced.
     *
     * One-way by construction (RecoveryVerifier: the words are stretched, then HKDF'd under a label of
     * their own), so the worker's copy opens no envelope and decrypts nothing. It goes with the
     * session, so the row is the account's own and nothing in the body can name another one, and
     * re-sending it on every sync is harmless. False when it did not reach the server.
     */
    static boolean postVerify(Context c, String proof) {
        if (proof == null || proof.length() < 20) return false;
        try {
            JSONObject body = new JSONObject();
            body.put("proof", proof);
            int code = send(c, "v1/recovery/verify", "PUT", body.toString());
            return code >= 200 && code < 300;
        } catch (Throwable t) {
            return false;
        }
    }

    /** The status of the box call: 200 with no box is "there is none", not a failure. */
    static int boxStatus(Context c) {
        HttpURLConnection conn = null;
        try {
            if (PinServer.token(c).length() < 10) return 401;
            conn = (HttpURLConnection) new URL(PinServer.base(c) + "api/rec").openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Authorization", "Bearer " + PinServer.token(c));
            return conn.getResponseCode();
        } catch (Throwable t) {
            return -1;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable t) {}
        }
    }

    /**
     * OURS: does this account already have a published key? 1 yes, 0 no, -1 the question could not
     * be answered.
     *
     * A phone with no identity of its own has to know this before it makes one. Minting on an
     * account that already has a key replaces the pair the other phone seals to, and nobody is told;
     * not minting at all leaves the phone unable to seal anything. `peerPublic` cannot answer the
     * question because it folds "there is none" and "the call did not work" into the same empty
     * string, so the status and the body are read here and kept apart.
     */
    public static int publishedKeyState(Context c) {
        HttpURLConnection conn = null;
        try {
            if (PinServer.token(c).length() < 10) return -1;
            conn = (HttpURLConnection) new URL(PinServer.base(c) + "api/keys").openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Authorization", "Bearer " + PinServer.token(c));
            if (conn.getResponseCode() != 200) return -1;
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            String json = bos.toString("UTF-8");
            if (json.length() == 0) return -1;
            String pub = Recovery.field(json, "pub");
            return pub == null || pub.length() == 0 ? 0 : 1;
        } catch (Throwable t) {
            return -1;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable t) {}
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
