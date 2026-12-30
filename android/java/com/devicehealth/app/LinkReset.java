package com.devicehealth.app;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * OURS: the one call that clears a revoked link row so the link can be made again.
 *
 * A revoked link is sticky: the bridge's identity read takes the newest row whatever its state, so an
 * account that ever revoked answered `409 identity_link_revoked` for ever, and the closed chat's
 * "LINK IT AGAIN" button was a dead button - the link call it made could not get past the row that
 * was already there.
 *
 * `POST /api/bridge/link-reset` is the app worker's answer to that, session only: it deletes the
 * caller's own non-active rows and nothing else - never an active link, never another account's
 * rows. After it the same identity read answers `identity_not_linked`, which is the answer the link
 * call can act on.
 *
 * Nothing is cached and nothing is written here: one request, one boolean, and the caller says what
 * happened if it is false.
 */
public final class LinkReset {

    private LinkReset() {}

    /** True when the worker cleared the rows. False on any refusal, any failure and no answer. */
    public static boolean reset(Context c) {
        if (c == null) return false;
        HttpURLConnection conn = null;
        try {
            String token = PinServer.token(c);
            /* without a session the route can only answer 401, and 401 is not a network failure:
               there is nothing to clear with, so it is a plain false */
            if (token.length() < 10) return false;
            URL url = new URL(Endpoints.base() + "api/bridge/link-reset");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setRequestProperty("content-type", "application/json");
            conn.setDoOutput(true);
            OutputStream os = conn.getOutputStream();
            os.write("{}".getBytes("UTF-8"));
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
            Trace.mark("link.reset " + code);
            return code >= 200 && code < 300;
        } catch (Throwable t) {
            Trace.mark("link.reset failed");
            return false;
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable t) {}
            }
        }
    }
}
