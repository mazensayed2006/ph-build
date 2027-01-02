package com.devicehealth.app;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OURS: the app's own error log, on the phone, readable from a screen.
 *
 * There is no log to read where this app is tested. Every failure that a person could notice is
 * written here instead: when, where, what, and the top of the stack. The file is a ring - the last
 * [KEEP] lines - so it cannot grow without bound, and it is cleared from the screen that reads it.
 *
 * Nothing secret goes in: a token or a password that reached a message is replaced before the line
 * is written, because this file can be copied and sent.
 */
public final class ErrorLog {

    private static final String FILE = "errors.log";

    /* WHERE THE FILE GOES (Main, 2/1). Null on a phone: the app's own files directory. The unit
       harness points this outside a Robolectric test's sandbox, because a file written into that
       directory while the runner is deleting it is the failure this whole day was spent on. */
    private static volatile java.io.File dirOverride;

    public static void setFileDir(java.io.File dir) {
        dirOverride = dir;
        if (dir != null) {
            try {
                if (!dir.exists()) dir.mkdirs();
            } catch (Throwable ignored) {
            }
        }
    }

    private static java.io.File dir(android.content.Context c) {
        java.io.File d = dirOverride;
        if (d != null) return d;
        return c.getFilesDir();
    }
    private static final int KEEP = 200;
    private static final int STACK = 5;

    private static final Pattern[] SECRETS = new Pattern[]{
            Pattern.compile("(?i)(token|password|passwd|secret|bearer|authorization)([\\s:=]+)([^\\s,;\"'}]+)"),
            Pattern.compile("(?i)(eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{5,})")
    };

    private ErrorLog() {}

    /** One line per failure: when, where, what, and the first [STACK] frames. Never throws. */
    public static synchronized void record(Context c, String where, Throwable t) {
        if (c == null) return;
        StringBuilder b = new StringBuilder();
        b.append("[").append(System.currentTimeMillis()).append("] ")
                .append(new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date()))
                .append("  ").append(where == null ? "?" : where)
                .append("  ").append(t == null ? "no exception" : t.getClass().getName() + ": " + t.getMessage());
        if (t != null) {
            StackTraceElement[] stack = t.getStackTrace();
            for (int i = 0; i < stack.length && i < STACK; i++) {
                b.append("\n      at ").append(stack[i].toString());
            }
            if (t.getCause() != null && t.getCause() != t) {
                b.append("\n      caused by ").append(t.getCause().getClass().getName())
                        .append(": ").append(t.getCause().getMessage());
            }
        }
        append(c, redact(b.toString()));
        /* the same failure on the crash report: where, and the exception's class. Not the message
           and not the frames - the report carries its own stack */
        CrashReporting.failure(where, t);
        /* and it goes up now, not on the next launch: a failure that only leaves the phone when the
           app is started again is a failure nobody reads - the screen has already been shown and
           dismissed by then. uploadSoon() is rate limited on its own. */
        try { ErrorUpload.uploadSoon(c); } catch (Throwable ignored) {}
    }

    /** A line with no exception - a step worth knowing about. */
    public static synchronized void note(Context c, String line) {
        if (c == null) return;
        append(c, redact("[" + System.currentTimeMillis() + "] "
                + new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date()) + "  " + line));
        /* a line with no exception, on the crash report too: it goes through the same cleaner this
           log's own copy screen uses (paths and secrets out, cut at 200 characters) */
        CrashReporting.note(line);
    }

    /** The whole log, oldest first. "" when nothing has been written. */
    static synchronized String text(Context c) {
        InputStream in = null;
        try {
            File f = new File(dir(c), FILE);
            if (!f.isFile()) return "";
            in = new FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        } finally {
            if (in != null) try { in.close(); } catch (Throwable t) {}
        }
    }

    static synchronized void clear(Context c) {
        try {
            new File(dir(c), FILE).delete();
        } catch (Throwable t) {}
    }

    static boolean has(Context c) {
        try {
            File f = new File(dir(c), FILE);
            return f.isFile() && f.length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** A token or a password in a message is not written down. Visible so the rule is testable. */
    public static String redact(String line) {
        if (line == null) return "";
        String out = line;
        for (Pattern p : SECRETS) {
            Matcher m = p.matcher(out);
            out = m.replaceAll("$1$2[hidden]");
        }
        return out;
    }

    private static void append(Context c, String entry) {
        try {
            File f = new File(dir(c), FILE);
            List<String> lines = new ArrayList<>();
            String existing = text(c);
            if (existing.length() > 0) {
                for (String l : existing.split("\n")) lines.add(l);
            }
            for (String l : entry.split("\n")) lines.add(l);
            while (lines.size() > KEEP) lines.remove(0);

            OutputStream out = new FileOutputStream(f, false);
            try {
                out.write(join(lines).getBytes("UTF-8"));
                out.flush();
            } finally {
                out.close();
            }
        } catch (Throwable t) {
            /* an error log that throws is worse than none: it stays quiet */
        }
    }

    private static String join(List<String> lines) {
        StringBuilder b = new StringBuilder();
        for (String l : lines) b.append(l).append('\n');
        return b.toString();
    }
}

