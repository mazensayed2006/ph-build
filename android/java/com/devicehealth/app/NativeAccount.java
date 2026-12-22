package com.devicehealth.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Data layer for the retired account screen.
 *
 * Retired: the page's account block opens NativeProfileActivity now (NATIVE-PROFILE.md). This is
 * kept for one case only - a page deployed before that screen existed still calls
 * MainActivity's openNativeAccount() bridge, which reaches startIfEnabled() here. ENABLED is the
 * switch that decides whether that call opens the screen or does nothing.
 *
 * The session token is the same one the page keeps in localStorage under "ph_t"; it is read from
 * the WebView store, never written, and the password is never stored on the device.
 */
public final class NativeAccount {

    public static final boolean ENABLED = true;

    /** The old page's "linked account" row still reaches this; the new one opens NativeProfile. */
    static void startIfEnabled(android.app.Activity from) {
        if (!ENABLED || from == null) return;
        try {
            from.startActivity(new android.content.Intent(from, NativeAccountActivity.class));
            try { from.overridePendingTransition(0, 0); } catch (Throwable t) {}
        } catch (Exception e) {
            /* a screen that will not open has to say so: a catch that swallows this is a
               button that does nothing, and nothing in the log to say why */
            android.util.Log.e("NativeAccount", "NativeAccountActivity did not start", e);
        }
    }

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

    /** Reads the page's own token out of the WebView store. */
    @SuppressLint("SetJavaScriptEnabled")
    public static void withToken(Context ctx, final TokenCallback cb) {
        final WebView wv = new WebView(ctx.getApplicationContext());
        wv.getSettings().setJavaScriptEnabled(true);
        wv.getSettings().setDomStorageEnabled(true);
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] used = new boolean[] { false };
        wv.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void deliver(String token) {
                if (used[0]) return;
                used[0] = true;
                cb.onToken(token == null || token.equals("null") || token.isEmpty() ? null : token);
                h.post(new Runnable() { public void run() { wv.destroy(); } });
            }
        }, "NativeAccountBridge");
        wv.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                view.evaluateJavascript(
                    "(function(){try{NativeAccountBridge.deliver(localStorage.getItem('ph_t')||'');}catch(e){NativeAccountBridge.deliver('');}})()",
                    null);
            }
        });
        wv.loadUrl(BASE);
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
