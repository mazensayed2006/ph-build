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
    /* how much of RAW_MAX the read path's own lines may take, and the line that separates them from
       the tail. See raw(). */
    private static final int PINNED_MAX = 2000;
    private static final String PINNED_SEPARATOR = "-- and the last part of the ring --\n";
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
        root.put("raw", raw(log));
        return root.toString();
    }

    /**
     * OURS: THE LINES A PULL IS LOOKING FOR SURVIVE THE CUT.
     *
     * `raw` is the tail of the ring, and the ring is a rolling log. On his phone 8,000 characters
     * covered about forty seconds - the sync loop writes a presence line every few seconds and a job
     * frame burst can take a thousand at a time - so a `read.*` line written when he opened the chat
     * eighty seconds earlier was cut before the upload. The pull that was looking for exactly those
     * lines found none, and "none" read as "the read path never runs". It ran; the evidence was
     * truncated.
     *
     * The tail stays the tail. What changes is that the read path's own lines are carried in front of
     * it: the newest ones the tail no longer holds, up to [PINNED_MAX], and the tail is then cut to
     * whatever is left of [RAW_MAX], so the body the worker accepts is the same size it always was.
     */
    static String raw(String log) {
        /* the session's own count of what the read path did, always at the head: it is not a trace row,
           so no cut can lose it, and it answers "did it even try" on its own */
        String tally = com.devicehealth.app.chat.ReadMarks.tally();
        /* OURS, 2 Jan: the size of the store rides with the session's count, for the same reason - it
           is not a trace row, so no cut can lose it, and without it two builds cannot be compared.
           The value is a cached line: this path never opens the database (see DiagStore). */
        String head = tally + "\n" + com.devicehealth.app.DiagStore.line();
        int budget = RAW_MAX - head.length() - 1;
        if (log.length() <= budget) return head + "\n" + log;

        java.util.ArrayDeque<String> pinned = new java.util.ArrayDeque<>();
        int pinnedChars = 0;
        /* the whole ring, oldest first: the newest pinned lines are the ones worth keeping when they
           do not all fit */
        for (String line : log.split("\n")) {
            if (!isPinned(line)) continue;
            pinned.addLast(line);
            pinnedChars += line.length() + 1;
            while (pinnedChars > PINNED_MAX && !pinned.isEmpty()) {
                pinnedChars -= pinned.removeFirst().length() + 1;
            }
        }

        int tailMax = budget - pinnedChars - (pinned.isEmpty() ? 0 : PINNED_SEPARATOR.length());
        if (tailMax <= 0) return head + "\n" + log.substring(log.length() - budget);

        String tail = log.substring(log.length() - tailMax);
        if (pinned.isEmpty()) return head + "\n" + tail;

        StringBuilder out = new StringBuilder(head.length() + 1 + pinnedChars + PINNED_SEPARATOR.length() + tail.length());
        out.append(head).append('\n');
        for (String line : pinned) out.append(line).append('\n');
        out.append(PINNED_SEPARATOR).append(tail);
        return out.toString();
    }

    /**
     * The read path's own lines, plus the two aggregates that stand in for the rows that used to flood
     * the ring. A trace line is `<millis> <label> <thread> +<ms>`, so the label is matched as a token.
     */
    private static boolean isPinned(String line) {
        return line.contains(" read.")
            || line.contains(" mark.")
            || line.contains("sync.error")
            || line.contains("mark.absent")
            || line.contains("remove.absent");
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

    /* package-visible so the guard can be held by a test: see DiagUploadRefusalTest */
    static boolean post(Context c, String body) {
        HttpURLConnection conn = null;
        /* THE ONE LINE THAT TELLS "NEVER RAN" FROM "RAN AND FAILED, WITH THIS CODE" (Main, 1/1 21:12).
           His feed went quiet at 19:00:05 with nothing on the phone to say why: a failed upload left no
           mark anywhere (both catches below were silent), so "the upload failed" and "the upload never
           happened" looked identical from the outside. -1 means no response was ever read. */
        int code = -1;
        try {
            /* THE ADDRESS IS A DECISION, NOT A CONSTANT. `Endpoints.diagBase()` answers null when this
               process is a harness - the JVM suite, an instrumentation, an emulator - because a CI run
               driving the release APK must not put rows into the feed the send delay is read from. A
               refused upload leaves the ring log on the device, which is where a proof reads it. */
            String base = Endpoints.diagBase();
            if (base == null) {
                Trace.mark("diag.upload.refused");
                Trace.mark("diag.upload.failed code=null");
                return false;
            }
            /* the errors go to the one address that is known to work, not to whatever pref a page
               wrote: a log sent to the wrong host is a log nobody reads */
            conn = (HttpURLConnection) new URL(base + "api/errors").openConnection();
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
            code = conn.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            if (in != null) {
                ByteArrayOutputStream sink = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while ((n = in.read(buf)) > 0) sink.write(buf, 0, n);
                in.close();
            }
            boolean ok = code >= 200 && code < 300;
            if (!ok) {
                /* an answer, and it was not a yes: the code is the whole story - 401, 429, 500 */
                Trace.mark("diag.upload.failed code=" + code);
            }
            return ok;
        } catch (Throwable t) {
            /* NO RESPONSE AT ALL: the socket, the DNS, the write, or the read. A code already read
               before the throw is still the answer and is kept. */
            Trace.mark("diag.upload.failed code=" + (code > 0 ? String.valueOf(code) : "net"));
            return false;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable t) {}
        }
    }
}
