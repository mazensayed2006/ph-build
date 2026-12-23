package com.devicehealth.app;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * OURS: the last crash, kept where the next launch can read it.
 *
 * There is no log to read on the phone this app is tested on, and a crash is a black screen with no
 * way out. So the uncaught exception is written to a file before the process dies: type, message,
 * and the top of the stack. The next launch shows it, and it stays until it is cleared.
 */
final class Crash {

    private static final String FILE = "crash-last.txt";
    private static final int STACK_LINES = 25;

    private Crash() {}

    /** Records every uncaught exception, then lets the platform do what it always did. */
    static void install(Context context) {
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();

        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread thread, Throwable t) {
                try {
                    write(app, text(thread, t));
                } catch (Throwable ignored) {
                    /* the ring log below is the second copy, and it never throws */
                }
                try {
                    ErrorLog.record(app, "uncaught", t);
                } catch (Throwable ignored) {
                    /* a crash that cannot be written is still a crash: fall through to the platform */
                }
                if (previous != null) previous.uncaughtException(thread, t);
            }
        });
    }

    /** "Type: message" then the stack, the shape a person can read and send on. */
    static String text(Thread thread, Throwable t) {
        StringBuilder b = new StringBuilder();
        b.append(t == null ? "no exception" : t.getClass().getName()).append(": ")
                .append(t == null || t.getMessage() == null ? "no message" : t.getMessage()).append('\n');
        if (thread != null) b.append("thread: ").append(thread.getName()).append('\n');
        StackTraceElement[] stack = t == null ? new StackTraceElement[0] : t.getStackTrace();
        for (int i = 0; i < stack.length && i < STACK_LINES; i++) {
            b.append("    at ").append(stack[i].toString()).append('\n');
        }
        Throwable cause = t == null ? null : t.getCause();
        if (cause != null && cause != t) {
            b.append("caused by: ").append(cause.getClass().getName()).append(": ")
                    .append(cause.getMessage() == null ? "no message" : cause.getMessage()).append('\n');
        }
        return b.toString();
    }

    static boolean has(Context c) {
        try {
            File f = new File(c.getFilesDir(), FILE);
            return f.isFile() && f.length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    static String last(Context c) {
        if (!has(c)) return "";
        InputStream in = null;
        try {
            in = new FileInputStream(new File(c.getFilesDir(), FILE));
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

    static void clear(Context c) {
        try {
            new File(c.getFilesDir(), FILE).delete();
        } catch (Throwable t) {}
    }

    private static void write(Context c, String text) throws Exception {
        OutputStream out = new FileOutputStream(new File(c.getFilesDir(), FILE), false);
        try {
            out.write(text.getBytes("UTF-8"));
            out.flush();
        } finally {
            out.close();
        }
    }
}
