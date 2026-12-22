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
 * The owner's view of the other account: name, username and password.
 *
 * Everything here goes through the worker's owner-only endpoint /api/manage/peer, which returns the
 * peer's decrypted password to the owner and accepts newUsername / newPassword / displayName.
 * The session token is read from the page's own store by NativeAccount.withToken.
 */
public final class NativePeerProfile {

    public static final boolean ENABLED = true;

    public interface PeerCallback {
        /** peer is the worker's peer object on success; error is the message to show otherwise. */
        void done(JSONObject peer, String error);
    }

    /** The chat header's picture reaches this. Same shape as the other screens' bridges. */
    static void startIfEnabled(android.app.Activity from) {
        if (!ENABLED || from == null) return;
        try {
            from.startActivity(new android.content.Intent(from, NativePeerProfileActivity.class));
        } catch (Exception e) {
            /* a screen that will not open has to say so: a catch that swallows this is a
               button that does nothing, and nothing in the log to say why */
            android.util.Log.e("NativePeerProfile", "NativePeerProfileActivity did not start", e);
        }
    }

    private NativePeerProfile() {}

    /** GET /api/manage/peer — displayName, username and password. */
    public static void load(final Context ctx, final PeerCallback cb) {
        call(ctx, "GET", null, cb);
    }

    public static void setNickname(Context ctx, String name, PeerCallback cb) {
        call(ctx, "POST", field("displayName", name), cb);
    }

    public static void setUsername(Context ctx, String username, PeerCallback cb) {
        call(ctx, "POST", field("newUsername", username), cb);
    }

    public static void setPassword(Context ctx, String password, PeerCallback cb) {
        call(ctx, "POST", field("newPassword", password), cb);
    }


    /** Runs a snippet in the page's own context and hands back its value. */
    public static void evalJs(final Context ctx, final String js, final ValueCallback cb) {
        final android.webkit.WebView wv = new android.webkit.WebView(ctx.getApplicationContext());
        wv.getSettings().setJavaScriptEnabled(true);
        wv.getSettings().setDomStorageEnabled(true);
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] used = new boolean[] { false };
        wv.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void deliver(String value) {
                if (used[0]) return;
                used[0] = true;
                cb.onValue(value);
                h.post(new Runnable() { public void run() { wv.destroy(); } });
            }
        }, "NativePeerBridge");
        wv.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public void onPageFinished(android.webkit.WebView view, String url) {
                view.evaluateJavascript(
                    "(function(){try{NativePeerBridge.deliver(String(" + js + "));}catch(e){NativePeerBridge.deliver('');}})()",
                    null);
            }
        });
        wv.loadUrl(NativeAccount.BASE);
    }

    public interface ValueCallback { void onValue(String value); }

    private static JSONObject field(String k, String v) {
        JSONObject o = new JSONObject();
        try { o.put(k, v); } catch (Exception ignored) {}
        return o;
    }

    private static void call(final Context ctx, final String method, final JSONObject body, final PeerCallback cb) {
        NativeAccount.withToken(ctx, new NativeAccount.TokenCallback() {
            @Override public void onToken(String token) {
                if (token == null) { cb.done(null, null); return; }
                final String t = token;
                new Thread(new Runnable() {
                    @Override public void run() {
                        JSONObject peer = null;
                        String err = null;
                        HttpURLConnection conn = null;
                        try {
                            conn = (HttpURLConnection) new URL(NativeAccount.BASE.replaceAll("/$", "") + "/api/manage/peer").openConnection();
                            conn.setRequestMethod(method);
                            conn.setConnectTimeout(15000);
                            conn.setReadTimeout(20000);
                            conn.setRequestProperty("Authorization", "Bearer " + t);
                            if (body != null) {
                                conn.setDoOutput(true);
                                conn.setRequestProperty("Content-Type", "application/json");
                                OutputStream os = conn.getOutputStream();
                                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                                os.close();
                            }
                            int code = conn.getResponseCode();
                            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
                            String text = read(is);
                            JSONObject parsed = text.isEmpty() ? new JSONObject() : new JSONObject(text);
                            if (code >= 200 && code < 300) {
                                peer = parsed.optJSONObject("peer");
                            } else if (code == 401) {
                                err = ctx.getString(R.string.native_peer_session_expired);
                            } else if (code == 404) {
                                err = ctx.getString(R.string.native_peer_none);
                            } else {
                                err = parsed.optString("error", ctx.getString(R.string.native_peer_generic_error));
                            }
                        } catch (Exception e) {
                            err = ctx.getString(R.string.native_peer_generic_error);
                        } finally {
                            if (conn != null) conn.disconnect();
                        }
                        final JSONObject fp = peer;
                        final String fe = err;
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override public void run() { cb.done(fp, fe); }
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
