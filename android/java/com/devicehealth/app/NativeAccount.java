package com.devicehealth.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * The account data layer: the calls, and the token the screen's callers send with them.
 *
 * The screen it was written for - NativeAccountActivity - is gone, and so is the one that replaced
 * it, NativeProfileActivity (NATIVE-PROFILE.md): the app's account screen is now
 * NativeOwnerDashActivity (NATIVE-OWNER-DASH.md). This file stays because two live callers use it:
 * NativePeerProfile reads the page's token through withToken() and posts to BASE, and the routes
 * the retired screens used are the same ones the account screen uses.
 *
 * The session token is the same one the page keeps in localStorage under "ph_t"; it is read from
 * the WebView store, never written, and the password is never stored on the device.
 */
public final class NativeAccount {

    /** Same origin the WebView loads. */
    static final String BASE = "https://phone-health-preview.studentmailmail28.workers.dev/";

    public interface Callback {
        /** body is the parsed JSON on success; error is the message to show, or null on success. */
        void done(JSONObject body, String error);
    }

    private NativeAccount() {}

    public static void setDisplayName(Context c, String displayName, Callback cb) {
        JSONObject b = new JSONObject();
        try { b.put("displayName", displayName); } catch (Exception ignored) {}
        post(c, "/api/account/display", b, cb);
    }

    public static void setUsername(Context c, String current, String username, Callback cb) {
        JSONObject b = new JSONObject();
        try { b.put("current", current); b.put("username", username); } catch (Exception ignored) {}
        post(c, "/api/account/username", b, cb);
    }

    public static void changePassword(Context c, String current, String next, Callback cb) {
        JSONObject b = new JSONObject();
        try { b.put("current", current); b.put("next", next); } catch (Exception ignored) {}
        post(c, "/api/password", b, cb);
    }

    /**
     * The session, from where it is stored: WebSession ('ph_t').
     *
     * It used to be read out of the page's localStorage by a hidden WebView - the only way to reach
     * another context's storage - which made every caller wait for a site to load to learn whether
     * it was signed in. The session has one home now (NativeLogin.saveSession writes it, and the
     * PIN screen and net/TokenStore read the same key), so the answer is a map lookup. The callback
     * keeps its shape: callers that start their own thread are unaffected, and one that touched a
     * view from here would have been on the UI thread before and is on it now.
     */
    public static void withToken(Context ctx, final TokenCallback cb) {
        String t = WebSession.read(ctx, "ph_t");
        cb.onToken(t.length() >= 10 ? t : null);
    }

    public interface TokenCallback { void onToken(String token); }

    public interface RoleCallback {
        /** owner is true only when the worker confirmed it; known is false when we could not ask. */
        void onRole(boolean owner, boolean known);
    }

    /**
     * Who is signed in. The login response carries no role, so this asks the worker: the peer
     * endpoint answers 200 for the owner and 403 ("owner only") for everyone else.
     */
    public static void checkRole(Context c, final RoleCallback cb) {
        withToken(c, new TokenCallback() {
            @Override public void onToken(String token) {
                if (token == null) { cb.onRole(false, false); return; }
                final String t = token;
                new Thread(new Runnable() {
                    @Override public void run() {
                        boolean owner = false;
                        boolean known = false;
                        HttpURLConnection conn = null;
                        try {
                            conn = (HttpURLConnection) new URL(BASE.replaceAll("/$", "") + "/api/manage/peer").openConnection();
                            conn.setRequestMethod("GET");
                            conn.setConnectTimeout(15000);
                            conn.setReadTimeout(20000);
                            conn.setRequestProperty("Authorization", "Bearer " + t);
                            int code = conn.getResponseCode();
                            if (code == 200) { owner = true; known = true; }
                            else if (code == 403) { owner = false; known = true; }
                        } catch (Exception ignored) {
                        } finally {
                            if (conn != null) conn.disconnect();
                        }
                        final boolean fo = owner, fk = known;
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override public void run() { cb.onRole(fo, fk); }
                        });
                    }
                }).start();
            }
        });
    }


    private static void post(final Context ctx, final String path, final JSONObject body, final Callback cb) {
        withToken(ctx, new TokenCallback() {
            @Override public void onToken(String token) {
                if (token == null) { cb.done(null, null); return; }
                final String t = token;
                new Thread(new Runnable() {
                    @Override public void run() {
                        JSONObject out = null;
                        String err = null;
                        HttpURLConnection conn = null;
                        try {
                            conn = (HttpURLConnection) new URL(BASE.replaceAll("/$", "") + path).openConnection();
                            conn.setRequestMethod("POST");
                            conn.setDoOutput(true);
                            conn.setConnectTimeout(15000);
                            conn.setReadTimeout(20000);
                            conn.setRequestProperty("Content-Type", "application/json");
                            conn.setRequestProperty("Authorization", "Bearer " + t);
                            OutputStream os = conn.getOutputStream();
                            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                            os.close();
                            int code = conn.getResponseCode();
                            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
                            String text = read(is);
                            JSONObject parsed = text.isEmpty() ? new JSONObject() : new JSONObject(text);
                            if (code >= 200 && code < 300) {
                                out = parsed;
                            } else if (code == 401) {
                                err = ctx.getString(R.string.native_account_session_expired);
                            } else {
                                // the worker's own Arabic/English message, verbatim
                                err = parsed.optString("error", ctx.getString(R.string.native_account_generic_error));
                            }
                        } catch (Exception e) {
                            err = ctx.getString(R.string.native_account_generic_error);
                        } finally {
                            if (conn != null) conn.disconnect();
                        }
                        final JSONObject fo = out;
                        final String fe = err;
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override public void run() { cb.done(fo, fe); }
                        });
                    }
                }).start();
            }
        });
    }

    private static String read(InputStream is) throws Exception {
        if (is == null) return "";
        BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        return sb.toString();
    }
}
