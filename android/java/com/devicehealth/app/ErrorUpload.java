package com.devicehealth.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * OURS: the error log goes to the server by itself.
 *
 * Nobody should have to copy a log and send it. On every launch the ring log is posted to
 * `api/errors`, at most once every five minutes; a failure to send leaves the file where it is and
 * the next launch tries again. What was sent is deleted, so nothing is sent twice and the file
 * cannot grow.
 *
 * The body is fixed, because the other side is being written against it:
 *
 *   { "device": "Pixel 7", "appVersion": "1.4.2", "ts": 1766000000000,
 *     "entries": [ { "ts": 1766000000000, "type": "java.lang.IllegalStateException",
 *                    "message": "…", "topFrames": ["at …", "at …"] } ] }
 *
 * Every string has already been through [ErrorLog.redact] before it was written, so a token or a
 * password never leaves the phone inside one of these entries.
 */
final class ErrorUpload {

    private static final String LAST = "ph_errors_last_upload";
    private static final int RAW_MAX = 8000;
    private static final long EVERY = 5 * 60 * 1000L;

    private ErrorUpload() {}

    /** Posts the log in the background, at most once every five minutes. Never throws. */
    static void uploadSoon(final Context c) {
        upload(c, false);
    }

    /**
     * The same post, without the five-minute gate.
     *
     * Used by the last run's report, which is written once per launch: the gate exists so a failing
     * app cannot hammer the server, and it was also dropping the one report that explains the
     * freeze, because the freeze itself had just used up the window.
     */
    static void uploadNow(final Context c) {
        upload(c, true);
    }

    private static void upload(final Context c, final boolean force) {
        if (c == null) return;
        final Context app = c.getApplicationContext();
        Thread worker = new Thread(new Runnable() {
            public void run() {
                try {
                    if (!force && !due(app)) return;
                    String body = body(app);
                    if (body == null) return;
                    if (post(app, body)) {
                        ErrorLog.clear(app);
                        mark(app);
                    }
                } catch (Throwable t) {
                    /* the log stays in the file; the next launch tries again */
                }
            }
        }, "error-upload");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * The user pressed the report button: send what we have to our own endpoint, now.
     *
     * Their build mailed the stack trace to Signal's support address, which for this app is a leak
     * to a third party. This sends the ring log, the last run's trace and a build line to
     * /api/errors - the one address the app already reports to.
     */
    static void reportFeedback(final Context c) {
        if (c == null) return;
        try {
            Trace.mark("feedback.send");
            ErrorLog.note(c, "feedback by the user | build " + BuildConfig.VERSION_NAME
                    + " " + BuildConfig.VERSION_CODE
                    + " | device " + android.os.Build.MODEL);
            Trace.flushPrevious(c);
        } catch (Throwable t) {
            ErrorLog.record(c, "feedback.send", t);
        }
        uploadNow(c);
    }

    /** The exact body that is posted, or null when there is nothing to send. */
    static String body(Context c) throws Exception {
        String log = ErrorLog.text(c);
        if (log.length() == 0) return null;

        JSONArray entries = new JSONArray();
        for (Entry e : parse(log)) {
            JSONObject o = new JSONObject();
            o.put("ts", e.ts);
            o.put("type", e.type);
            o.put("message", e.message);
            o.put("topFrames", e.frames);
            entries.put(o);
        }
        if (entries.length() == 0) return null;

        JSONObject root = new JSONObject();
        root.put("device", Build.MODEL == null ? "unknown" : Build.MODEL);
        root.put("appVersion", BuildConfig.VERSION_NAME);
        root.put("ts", System.currentTimeMillis());
        root.put("entries", entries);
        /* the ring text itself, cut to the last part of it: the parsed entries are a reading of the
           log, and a reading that loses something (the frames, here) cannot be debugged from the
           reading. The raw text is the evidence, and it is already redacted. */
        root.put("raw", log.length() > RAW_MAX ? log.substring(log.length() - RAW_MAX) : log);
        return root.toString();
    }

    /** The ring text, back into entries. A line with no leading spaces starts one. */
    static List<Entry> parse(String log) {
        List<Entry> out = new ArrayList<>();
        Entry current = null;
        for (String line : log.split("\n")) {
            if (line.length() == 0) continue;
            if (line.startsWith(" ") && current != null) {
                String frame = line.trim();
                if (frame.startsWith("at ")) current.frames.add(frame);
                else if (current.message.length() == 0) current.message = frame;
                continue;
            }
            /* "MM-dd HH:mm:ss  where  Type: message" - the shape ErrorLog.record writes */
            String[] parts = line.split("\\s{2,}", 4);
            current = new Entry();
            current.message = "";
            current.ts = epoch(line);
            /* the line now starts with the epoch in brackets, so the readable date is part one and
               the place is part two; without the bracket it is the older shape, date then place */
            int headAt = line.startsWith("[") ? 2 : 1;
            if (parts.length > headAt) {
                String head = parts[headAt];
                int colon = head.indexOf(": ");
                if (colon > 0) {
                    current.type = head.substring(0, colon).trim();
                    current.message = head.substring(colon + 2).trim();
                } else {
                    current.type = head.trim();
                }
            } else {
                current.type = line.trim();
            }
            out.add(current);
        }
        return out;
    }

    static final class Entry {
        long ts;
        String type = "?";
        String message = "";
        List<String> frames = new ArrayList<>();
    }

    /** The epoch millis ErrorLog writes first, or 0 when the line does not carry one. */
    private static long epoch(String line) {
        if (line == null || !line.startsWith("[")) return 0L;
        int end = line.indexOf(']');
        if (end < 2) return 0L;
        try {
            return Long.parseLong(line.substring(1, end).trim());
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static boolean due(Context c) {
        SharedPreferences p = c.getSharedPreferences("ph", Context.MODE_PRIVATE);
        long last = p.getLong(LAST, 0L);
        return System.currentTimeMillis() - last >= EVERY;
    }

    private static void mark(Context c) {
        c.getSharedPreferences("ph", Context.MODE_PRIVATE).edit()
                .putLong(LAST, System.currentTimeMillis()).apply();
    }

    private static boolean post(Context c, String body) {
        HttpURLConnection conn = null;
        try {
            /* the errors go to the one address that is known to work, not to whatever pref a page
               wrote: a log sent to the wrong host is a log nobody reads */
            conn = (HttpURLConnection) new URL(Endpoints.BASE + "api/errors").openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("content-type", "application/json");
            String token = PinServer.token(c);
            if (token != null && token.length() >= 10) {
                conn.setRequestProperty("Authorization", "Bearer " + token);
            }
            conn.setDoOutput(true);
            OutputStream os = conn.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.close();
            int code = conn.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            if (in != null) {
                ByteArrayOutputStream sink = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while ((n = in.read(buf)) > 0) sink.write(buf, 0, n);
                in.close();
            }
            return code >= 200 && code < 300;
        } catch (Throwable t) {
            return false;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable t) {}
        }
    }
}
