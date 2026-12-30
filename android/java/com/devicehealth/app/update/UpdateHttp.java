package com.devicehealth.app.update;

import android.content.Context;

import com.devicehealth.app.Trace;
import com.devicehealth.app.net.HttpWorkerApi;
import com.devicehealth.app.net.PrefsTokenStore;

import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * OURS. The two calls the updater makes: what the newest build is, and that build's bytes.
 *
 * It does not go through the media downloader. That one assembles the whole file in memory, is
 * called with retry off because the row's own pass retries it, and treats whatever came back as the
 * complete file - a 206 handed to it would be accepted as a whole picture. None of that is true for
 * a package: the bytes go to disk as they arrive, a resume is a range request, and a 200 to that
 * range means the range was ignored and the file starts again at zero.
 *
 * THE ROUTES ARE THE WORKER'S, NOT MINE: `GET /api/update` for the manifest (five fields, session
 * only, 404 `no_build` when nothing is published, 503 when the store cannot answer) and
 * `GET /api/update/apk` for the bytes (session checked first, streamed range 206, 416 when the start
 * is past the end, 200 with the whole file when no Range was sent).
 *
 * What it does share with the rest of the app is where the session and the address come from:
 * the same `ph` preferences and the same page token every other call reads.
 */
public final class UpdateHttp {

    private UpdateHttp() {}

    public interface Progress {
        void on(long written, long total);
    }

    public interface Cancelled {
        boolean cancelled();
    }

    /** The worker answered 416: the byte we asked from is past the end of the file it holds. */
    public static final class RangePastEnd extends Exception {
        public RangePastEnd(String why) { super(why); }
    }

    /** The answer cannot be appended to what is on disk; the caller starts again from zero. */
    public static final class Restart extends Exception {
        public Restart(String why) { super(why); }
    }

    /** He tapped cancel. */
    public static final class Stopped extends Exception {
        public Stopped() { super("cancelled"); }
    }

    public static final class Done {
        /** The status the bytes came with: 200 or 206. */
        public final int code;
        /** Bytes on disk after this call. */
        public final long bytes;
        public final long total;

        Done(int code, long bytes, long total) {
            this.code = code;
            this.bytes = bytes;
            this.total = total;
        }
    }

    private static OkHttpClient client() {
        return new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(45, TimeUnit.SECONDS)
                /* one attempt per call: a resume is the retry, and it keeps what it already has */
                .retryOnConnectionFailure(false)
                .build();
    }

    private static String token(Context c) {
        return new PrefsTokenStore(c, PrefsTokenStore.PREFS).token();
    }

    private static String base(Context c) {
        return HttpWorkerApi.Companion.appBaseUrl(c);
    }

    /**
     * `GET /api/update/manifest`. Null when the worker has published nothing yet.
     *
     * @throws Exception when the worker cannot be reached or refuses; the row shows the failed
     *                   state and says only "network or server", which is what he asked for.
     */
    public static UpdateManifest manifest(Context c) throws Exception {
        String t = token(c);
        if (t == null || t.length() == 0) throw new IllegalStateException("no session");
        Request r = new Request.Builder()
                .url(base(c) + "/api/update")
                .header("Authorization", "Bearer " + t)
                .header("Cache-Control", "no-store")
                .get()
                .build();
        try (Response res = client().newCall(r).execute()) {
            if (res.code() == 404) {
                /* A 404 HAS TWO MEANINGS AND THE ROW MUST NOT CONFUSE THEM. `no_build` means nothing
                   is published, which is the one state a person believes when he reads "up to date".
                   Any other 404 means this deployment does not have the route at all - the standby
                   origin answers 404 for /api/update today - and a phone on the fallback would sit
                   on "up to date" for ever. So the body decides, not the status. */
                ResponseBody missing = res.body();
                String body = missing == null ? "" : missing.string();
                if (isNoBuild(body)) {
                    Trace.mark("update.manifest.none");
                    return null;
                }
                Trace.mark("update.manifest.no-route");
                throw new IllegalStateException("manifest 404 without no_build");
            }
            if (res.code() != 200) {
                /* 503 included: the store or the database could not answer, so this is "later" and
                   the row shows the failed state rather than telling him he is up to date */
                Trace.mark("update.manifest.http " + res.code());
                throw new IllegalStateException("manifest " + res.code());
            }
            ResponseBody body = res.body();
            if (body == null) throw new IllegalStateException("empty manifest");
            UpdateManifest m = UpdateManifest.from(new JSONObject(body.string()));
            Trace.mark("update.manifest " + (m == null ? "none" : m.versionCode + " " + m.size));
            return m;
        }
    }

    /**
     * Fetch the build's bytes into [part], starting at [from] when that is more than zero.
     *
     * The rules this method exists to keep:
     *
     * 1. The bytes go to a `.part` file. Nothing here can produce the file the installer is handed:
     *    that one is a rename done by the caller after the hash and the certificate match.
     * 2. A resume is a range request. A 206 whose `Content-Range` starts where we asked is appended.
     * 3. A 200 to a range request means the range was ignored: the answer is the whole file, so the
     *    partial is truncated and the body is written from zero. Appending it would corrupt the
     *    package in a way only the hash would catch, at the end, after the whole download.
     * 4. A 416 means the byte we asked from does not exist in the file the worker holds - the file
     *    changed or shrank - so the partial is useless and the caller starts clean.
     */
    public static Done download(Context c, UpdateManifest m, File part, long from,
                                Progress progress, Cancelled cancelled) throws Exception {
        long start = Math.max(0L, from);
        String t = token(c);
        if (t == null || t.length() == 0) throw new IllegalStateException("no session");

        Request.Builder b = new Request.Builder()
                .url(apkUrl(c, m))
                .header("Authorization", "Bearer " + t)
                .header("Cache-Control", "no-store")
                .get();
        if (start > 0) b.header("Range", "bytes=" + start + "-");

        try (Response res = client().newCall(b.build()).execute()) {
            int code = res.code();
            Trace.mark("update.get " + code + " from=" + start);
            if (code != 200 && code != 206 && code != 416) throw new IllegalStateException("update " + code);

            ResponseBody body = res.body();
            if (body == null) throw new IllegalStateException("empty body");

            long[] how = plan(code, start, res.header("Content-Range"));
            if (how[0] == PAST_END) throw new RangePastEnd("416 at " + start);
            if (how[0] == RESTART) {
                if (start > 0) Trace.mark("update.range.ignored from=" + start);
                throw new Restart("code " + code + " from " + start);
            }
            start = how[1];
            long total = how[2] > 0 ? how[2] : body.contentLength();

            long written = start;
            try (RandomAccessFile out = new RandomAccessFile(part, "rw")) {
                out.setLength(start);
                out.seek(start);
                InputStream in = body.byteStream();
                byte[] buf = new byte[64 * 1024];
                long lastRecord = System.currentTimeMillis();
                while (true) {
                    if (cancelled != null && cancelled.cancelled()) throw new Stopped();
                    int n = in.read(buf);
                    if (n < 0) break;
                    out.write(buf, 0, n);
                    written += n;
                    if (progress != null) progress.on(written, total);
                    long now = System.currentTimeMillis();
                    if (now - lastRecord > 2000L) {
                        /* the record follows the file, so a process killed mid-download resumes from
                           a number the file actually holds */
                        out.getFD().sync();
                        UpdateFiles.write(UpdateFiles.sidecar(c, m.versionCode), m.versionCode, m.sha256, written);
                        lastRecord = now;
                    }
                }
                out.getFD().sync();
            }
            UpdateFiles.write(UpdateFiles.sidecar(c, m.versionCode), m.versionCode, m.sha256, written);
            return new Done(code, written, total);
        }
    }

    /** Append what arrived, start the file again, or stop: the answer to a range request. */
    public static final int OK = 0;
    public static final int RESTART = 1;
    public static final int PAST_END = 2;

    /**
     * What to do with the answer to a range request. Pure, so the rule is the same everywhere and a
     * test can hold it without a server:
     *
     *   416                          -> PAST_END  (the byte asked for does not exist)
     *   206 from where we asked      -> OK, append from there
     *   206 from anywhere else       -> RESTART   (not the slice we asked for)
     *   200 with from == 0           -> OK, write from zero (this IS the whole file, asked for)
     *   200 with from > 0            -> RESTART   (the range was ignored; start the file again)
     *
     * THE FIRST CASE IS THE ONE THAT MATTERS MOST. A first download sends no Range header, so the
     * answer is a 200 and from is 0; reading that as "the range was ignored" made every first
     * download restart, twice, and then fail - QA caught it in the updater at 22a1f3e3.
     *
     * @return {verdict, start, total}; total is -1 when the answer did not say.
     */
    public static long[] plan(int code, long from, String contentRange) {
        if (code == 416) return new long[]{PAST_END, from, -1L};
        if (code == 206) {
            long[] span = parseContentRange(contentRange);
            if (span == null || span[0] != from) return new long[]{RESTART, 0L, -1L};
            return new long[]{OK, from, span[2]};
        }
        if (code == 200) return new long[]{from > 0 ? RESTART : OK, 0L, -1L};
        return new long[]{RESTART, 0L, -1L};
    }

    /** True only for the worker's own "nothing is published" answer. */
    public static boolean isNoBuild(String body) {
        if (body == null) return false;
        try {
            return "no_build".equals(new JSONObject(body).optString("code", ""));
        } catch (Throwable t) {
            return false;
        }
    }

    /** The build's own address, from the manifest; a path is resolved against the worker's base. */
    static String apkUrl(Context c, UpdateManifest m) {
        if (m.url.startsWith("http://") || m.url.startsWith("https://")) return m.url;
        return base(c) + (m.url.startsWith("/") ? m.url : "/" + m.url);
    }

    /** `bytes 100-199/200` -> {100, 199, 200}; `bytes 100-199/*` -> {100, 199, -1}. */
    static long[] parseContentRange(String header) {
        if (header == null) return null;
        String h = header.trim().toLowerCase(Locale.US);
        if (!h.startsWith("bytes")) return null;
        int sp = h.indexOf(' ');
        if (sp < 0) return null;
        String rest = h.substring(sp + 1).trim();
        int slash = rest.indexOf('/');
        if (slash < 0) return null;
        String span = rest.substring(0, slash);
        String size = rest.substring(slash + 1);
        int dash = span.indexOf('-');
        if (dash < 0) return null;
        try {
            long a = Long.parseLong(span.substring(0, dash).trim());
            long b = Long.parseLong(span.substring(dash + 1).trim());
            long t = "*".equals(size.trim()) ? -1L : Long.parseLong(size.trim());
            return new long[]{a, b, t};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
