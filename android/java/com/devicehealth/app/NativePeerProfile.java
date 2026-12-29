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
 * Everything here goes through the worker's owner-only endpoint /api/manage/peer. No answer carries
 * a password: the endpoint can set one, and the stored copy is never read back to anyone (the route
 * says so where it builds the answer). It returns the peer's name, username and last-seen times, and
 * it accepts newUsername / newPassword / displayName.
 * The session token is read from the page's own store by NativeAccount.withToken.
 */
public final class NativePeerProfile {

    public static final boolean ENABLED = true;

    public interface PeerCallback {
        /** peer is the worker's peer object on success; error is the message to show otherwise. */
        void done(JSONObject peer, String error);
    }

    /**
     * The one way in: a row in the chat's own conversation settings. That list is Compose and holds
     * a Context, not an Activity, so the Activity is walked out of it here - the same shape the
     * account screen's row uses.
     *
     * The screen used to be opened only from the page's bridge, and the bridge went with MainActivity:
     * the row this backs was the only way back to it, and without it the whole screen - the lock, the
     * name, the password - sat in the tree with no door.
     */
    public static boolean open(android.content.Context from) {
        android.app.Activity activity = activityOf(from);
        return activity != null && startIfEnabled(activity);
    }

    private static android.app.Activity activityOf(android.content.Context from) {
        android.content.Context c = from;
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof android.app.Activity) return (android.app.Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** The chat header's picture reaches this. Same shape as the other screens' bridges. */
    public static boolean startIfEnabled(android.app.Activity from) {
        if (!ENABLED || from == null) return false;
        try {
            from.startActivity(new android.content.Intent(from, NativePeerProfileActivity.class));
            return true;
        } catch (Exception e) {
            /* a screen that will not open has to say so: a catch that swallows this is a
               button that does nothing, and nothing in the log to say why */
            android.util.Log.e("NativePeerProfile", "NativePeerProfileActivity did not start", e);
            return false;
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
