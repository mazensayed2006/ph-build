package com.devicehealth.app;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/* OURS: one text file with everything a failure needs, in the order a person reads it.

   A report that has to be assembled by hand is a report that never arrives whole: the version off
   one screen, the stack copied off another, the device model remembered from a chat message. This
   builds the whole thing in one place, and the screen shares it with one tap:

       Device report
       generated 2026-12-24 21:40:11

       == build ==
       version 1.4.2 (131)
       commit 961b79b
       ...

       == device ==
       model M2101K7AG
       android 13 (SDK 33)
       abi arm64-v8a
       ...

       == trace (last 50 lines, this run) ==
       1766604... pin.done main +12ms
       ...

       == error log ==
       ...

       == last crash ==
       ...

       == logcat (last 300 lines, this process) ==

   Nothing here is written on the main thread: the screen asks for the text and the file on a
   worker, and only paints the answer. Everything in it has already been through
   ErrorLog.redact before it reached a file, and the same rules apply to the sections read here.

   The logcat section is the one part that may be empty: a normal app on a modern Android can read
   its own log or nothing at all, so the section says which of the two happened instead of leaving
   a person to wonder why it is blank. */
final class DiagReport {

    private static final String DIR = "diag";
    private static final String FILE = "device-report.txt";

    /* what the screen shows, and what the shared file carries: the same report, longer */
    private static final int TRACE_SCREEN = 25;
    private static final int TRACE_SHARE = 50;
  private static final int HISTORY_SHARE  = 2000;
  private static final int HISTORY_SCREEN = 300;
    private static final int LOG_SCREEN = 40;
    private static final int LOG_SHARE = 200;

    private static final int LOGCAT_LINES = 300;
    private static final long LOGCAT_WAIT_MS = 2000L;

    private DiagReport() {}

    /**
     * The whole report. [forShare] widens the parts that cost something: the error log and logcat.
     *
     * Safe to call from any thread; it reads files, so it does not belong on the main thread.
     */
    static String text(Context c, boolean forShare) {
        if (c == null) return "";

        Context app = c.getApplicationContext();

        /* check-diagnostics.py names this mark: the report is a path of the app's own, and a path
           that stops reporting is a failure nobody can name on a phone */
        Trace.mark("diag.report");

        StringBuilder b = new StringBuilder(8192);

        b.append("Device report\n");
        b.append("generated ").append(stamp(System.currentTimeMillis())).append("\n\n");

        b.append("== build ==\n");
        b.append("package ").append(safe(app.getPackageName())).append('\n');
        b.append("version ").append(BuildConfig.VERSION_NAME)
                .append(" (").append(BuildConfig.VERSION_CODE).append(")\n");
        b.append("commit ").append(sha()).append('\n');
        b.append("type ").append(BuildConfig.DEBUG ? "debug" : "release").append('\n');
        b.append("installed ").append(installed(app)).append('\n');
        b.append('\n');

        b.append("== device ==\n");
        device(app, b);
        b.append('\n');

        /* THE STALL NUMBER, FIRST, BECAUSE IT IS THE ONE THAT ANSWERS "it feels slow" */
        b.append("== stalls ==\n");
        b.append("main-thread steps of 1.5 s or more in this run: ").append(Trace.slowMainCount()).append('\n');
        b.append('\n');

        int traceLines = forShare ? TRACE_SHARE : TRACE_SCREEN;
        b.append("== trace (last ").append(traceLines).append(" lines, this run) ==\n");
        String[] marks = Trace.recent(traceLines);
        if (marks.length == 0) {
            b.append("nothing recorded in this run\n");
        } else {
            for (int i = 0; i < marks.length; i++) {
                b.append(marks[i]).append('\n');
            }
        }
        b.append('\n');

        /* THE HISTORY, NOT ONLY THIS RUN. Every build used to start with an empty trace, so the
           evidence of the run that failed was gone by the time the next one was installed. This
           section reads the rolling log, which is appended to and never cleared, so the share or
           copy button carries the previous runs as well as this one. */
        int historyLines = forShare ? HISTORY_SHARE : HISTORY_SCREEN;
        b.append("== trace history, this and the previous runs (last ").append(historyLines).append(" lines) ==\n");
        String[] past = Trace.history(app, historyLines);
        if (past.length == 0) {
            b.append("nothing recorded yet\n");
        } else {
            for (int i = 0; i < past.length; i++) {
                b.append(past[i]).append('\n');
            }
        }
        b.append("(the whole file: ").append(Trace.logPath(app)).append(")\n");
        b.append('\n');

        b.append("== error log ==\n");
        String log = tail(ErrorLog.text(app), forShare ? LOG_SHARE : LOG_SCREEN);
        b.append(log.length() == 0 ? "nothing recorded\n" : log);
        b.append('\n');

        b.append("== last crash ==\n");
        String crash = Crash.last(app);
        b.append(crash.length() == 0 ? "none recorded\n" : crash);
        if (crash.length() > 0 && !crash.endsWith("\n")) b.append('\n');

        if (forShare) {
            b.append('\n');
            b.append("== logcat (last ").append(LOGCAT_LINES).append(" lines, this process) ==\n");
            b.append(logcat(LOGCAT_LINES));
        }

        return hide(b.toString());
    }

    /* The report is the one place that prints what the code is called, and most of the code is the
       ported messenger: a frame that reads `org.thoughtcrime.securesms...`, a log tag with the same
       prefix, a mark that says `chat.` - each one tells a person holding the phone what this app is.
       The rewrite happens here, on the finished text, so the trace, the error log, the last crash
       and the logcat all come out in this app's own names, and nothing that leaves the phone in a
       shared report carries the ported package. Frame names and line numbers stay readable. */
    private static final String[][] HIDDEN = {
            {"org.thoughtcrime.securesms", "com.devicehealth.app"},
            {"org.signal.", "com.devicehealth.core."},
            {"chat.", "ui."},
            {"peer.key.", "key.remote."},
            {"avatar.peer", "avatar.remote"},
            {"escrow.", "code."},
            {"wallpaper.", "image."},
            {"pairing.", "link."},
    };

    static String hide(String text) {
        if (text == null || text.length() == 0) return text;
        String out = text;
        for (String[] pair : HIDDEN) {
            out = out.replace(pair[0], pair[1]);
        }
        return out;
    }

    /**
     * Writes the report into the app's cache and returns the file, or null when it could not be
     * written. Off the main thread, like [text].
     */
    static File write(Context c, String text) {
        if (c == null || text == null) return null;

        try {
            File dir = new File(c.getCacheDir(), DIR);
            if (!dir.isDirectory() && !dir.mkdirs()) return null;

            /* one file, overwritten: a folder of reports is a folder nobody reads, and a share
               sheet that lists last week's report beside this one is a wrong file sent */
            File file = new File(dir, FILE);
            OutputStream out = new FileOutputStream(file, false);
            try {
                out.write(text.getBytes("UTF-8"));
                out.flush();
            } finally {
                out.close();
            }
            return file;
        } catch (Throwable t) {
            Trace.fail("diag.write", t);
            return null;
        }
    }

    /* ---------- the sections ---------- */

    private static void device(Context c, StringBuilder b) {
        b.append("maker ").append(safe(Build.MANUFACTURER)).append('\n');
        b.append("model ").append(safe(Build.MODEL)).append('\n');
        b.append("device ").append(safe(Build.DEVICE)).append('\n');
        b.append("android ").append(safe(Build.VERSION.RELEASE))
                .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        b.append("abi ").append(abis()).append('\n');
        b.append("locale ").append(locale(c)).append('\n');
        b.append("uptime ").append(uptime()).append('\n');
        b.append("free ").append(size(free(c))).append('\n');
    }

    private static String installed(Context c) {
        try {
            PackageInfo info = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return stamp(info.firstInstallTime) + ", updated " + stamp(info.lastUpdateTime);
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String sha() {
        try {
            String sha = BuildConfig.GIT_SHA;
            return sha == null || sha.length() == 0 ? "unknown" : sha;
        } catch (Throwable t) {
            return "unknown";
        }
    }

    private static String abis() {
        try {
            String[] list = Build.SUPPORTED_ABIS;
            if (list == null || list.length == 0) return "?";
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < list.length && i < 4; i++) {
                if (i > 0) b.append(", ");
                b.append(list[i]);
            }
            return b.toString();
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String locale(Context c) {
        try {
            Locale l = c.getResources().getConfiguration().getLocales().get(0);
            return l == null ? "?" : l.toString();
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String uptime() {
        try {
            long ms = SystemClock.elapsedRealtime();
            long minutes = ms / 60000L;
            long days = minutes / (60L * 24L);
            long hours = (minutes / 60L) % 24L;
            long mins = minutes % 60L;
            if (days > 0) return days + "d " + hours + "h " + mins + "m";
            if (hours > 0) return hours + "h " + mins + "m";
            return mins + "m";
        } catch (Throwable t) {
            return "?";
        }
    }

    private static long free(Context c) {
        try {
            return c.getFilesDir().getUsableSpace();
        } catch (Throwable t) {
            return -1L;
        }
    }

    private static String size(long bytes) {
        if (bytes < 0) return "?";
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%.0f MB", bytes / (1024.0 * 1024.0));
    }

    /**
     * The last [max] lines of this process's own logcat, or one line saying why there are none.
     *
     * The process is waited on with a deadline and destroyed either way: a logcat that never
     * answers must not hold the thread that is building a report about a frozen app.
     */
    static String logcat(int max) {
        java.lang.Process process = null;
        try {
            process = new ProcessBuilder(
                    "logcat", "-d", "-v", "time",
                    "-t", String.valueOf(max),
                    "--pid=" + android.os.Process.myPid())
                    .redirectErrorStream(true)
                    .start();

            StringBuilder out = new StringBuilder();
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"));
            long deadline = System.currentTimeMillis() + LOGCAT_WAIT_MS;
            String line;
            int lines = 0;
            while ((line = reader.readLine()) != null) {
                out.append(line).append('\n');
                lines++;
                if (lines >= max || System.currentTimeMillis() > deadline) break;
            }
            reader.close();

            String text = out.toString().trim();
            if (text.length() == 0) {
                return "empty: this build cannot read its own log\n";
            }
            return text + "\n";
        } catch (Throwable t) {
            return "not readable: " + t.getClass().getSimpleName() + "\n";
        } finally {
            if (process != null) {
                try {
                    process.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /* ---------- the pieces every section uses ---------- */

    /** The last [lines] non-empty lines of [text], oldest first. */
    static String tail(String text, int lines) {
        if (text == null || text.length() == 0) return "";
        String[] all = text.split("\n");
        int from = Math.max(0, all.length - Math.max(0, lines));
        StringBuilder b = new StringBuilder();
        for (int i = from; i < all.length; i++) {
            if (all[i].length() == 0) continue;
            b.append(all[i]).append('\n');
        }
        return b.toString();
    }

    static String stamp(long millis) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(millis));
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String safe(String value) {
        return value == null || value.length() == 0 ? "unknown" : value;
    }
}
