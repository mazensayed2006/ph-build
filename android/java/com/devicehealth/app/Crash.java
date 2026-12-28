package com.devicehealth.app;

import android.content.Context;
import android.os.Build;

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
 * way out. So the uncaught exception is written to a file before the process dies: when it happened,
 * which build, which device, the whole chain of the exception with its frames, and the last fifty
 * lines of the trace - the marks the run made on its way to the crash, which live in memory only
 * and would otherwise die with the process. The next launch shows it, and it stays until it is
 * cleared.
 */
final class Crash {

    private static final String FILE = "crash-last.txt";
    private static final int STACK_LINES = 30;
    private static final int CHAIN = 8;
    /* the marks written with the crash: the trace's ring holds 60, and this is what a person reads
       first when the frames of the crash name a library rather than the step that led there */
    private static final int MARKS = 50;

    private Crash() {}

    /** Records every uncaught exception, then lets the platform do what it always did. */
    static void install(Context context) {
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();

        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread thread, Throwable t) {
                try {
                    write(app, record(thread, t));
                } catch (Throwable ignored) {
                    /* the ring log below is the second copy, and it never throws */
                }
                try {
                    ErrorLog.record(app, "uncaught", t);
                } catch (Throwable ignored) {
                    /* a crash that cannot be written is still a crash: fall through to the platform */
                }
                try {
                    /* and the whole chain into the report file, line by line: the ring log keeps one
                       line of a message, so the frames of the cause would be cut away again */
                    Trace.text("uncaught " + text(thread, t));
                } catch (Throwable ignored) {
                    /* the file above already has it */
                }
                if (previous != null) previous.uncaughtException(thread, t);
            }
        });
    }

    /**
     * The crash record: when, which build, which device, the whole chain of the exception, and the
     * marks the run made before it.
     *
     * The marks are the reason this is written here rather than left to the next launch. A crash is
     * the last thing a run does, so the fifty lines before it are the only account of how it got
     * there - and until this wrote them down they existed in Trace's ring and nowhere else.
     */
    static String record(Thread thread, Throwable t) {
        StringBuilder b = new StringBuilder(4096);
        b.append("time: ").append(DiagReport.stamp(System.currentTimeMillis())).append('\n');
        b.append("app: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE)
                .append(") sha ").append(BuildConfig.GIT_SHA)
                .append(" tree ").append(BuildConfig.TREE_SHA).append('\n');
        b.append("device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" android ").append(Build.VERSION.RELEASE)
                .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n\n");
        b.append(text(thread, t));

        String[] marks = Trace.recent(MARKS);
        b.append("\n-- last ").append(marks.length).append(" trace lines --\n");
        for (int i = 0; i < marks.length; i++) {
            b.append(marks[i]).append('\n');
        }
        return b.toString();
    }

    /**
     * The whole exception, not its outside.
     *
     * This used to write the outer throwable's stack and one line for the cause - no frames of the
     * cause, no cause of the cause. The screen that started this showed
     *
     *     RuntimeException: java.lang.reflect.InvocationTargetException
     *       at RuntimeInit$MethodAndArgsCaller.run
     *       at ZygoteInit.main
     *     caused by: InvocationTargetException: no message
     *
     * which names nothing at all: the exception that actually killed the app was further down and
     * its frames were never written. Every level is written now, with its own frames and its
     * suppressed exceptions, until the chain ends.
     */
    static String text(Thread thread, Throwable t) {
        StringBuilder b = new StringBuilder();
        if (thread != null) b.append("thread: ").append(thread.getName()).append('\n');

        Throwable current = t;
        int depth = 0;
        while (current != null && depth < CHAIN) {
            b.append(depth == 0 ? "" : "caused by: ")
                    .append(current.getClass().getName()).append(": ").append(message(current)).append('\n');
            StackTraceElement[] stack = current.getStackTrace();
            for (int i = 0; i < stack.length && i < STACK_LINES; i++) {
                b.append("    at ").append(stack[i].toString()).append('\n');
            }
            if (stack.length > STACK_LINES) {
                b.append("    ... ").append(stack.length - STACK_LINES).append(" more\n");
            }
            for (Throwable suppressed : current.getSuppressed()) {
                b.append("  suppressed: ").append(suppressed.getClass().getName()).append(": ")
                        .append(message(suppressed)).append('\n');
            }

            Throwable next = current.getCause();
            if (next == current) break;
            current = next;
            depth++;
        }
        if (current != null) {
            b.append("caused by: ... deeper than ").append(CHAIN).append(" levels, stopped\n");
        }
        return b.toString();
    }

    private static String message(Throwable t) {
        String m = t.getMessage();
        return m == null ? "no message" : m;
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
            /* the screen and the copy button both read this, and a frame that names the ported
               messenger names the whole app: the crash is shown in this app's own package */
            return DiagReport.hide(out.toString("UTF-8"));
        } catch (Throwable t) {
            return "";
        } finally {
            if (in != null) try { in.close(); } catch (Throwable t) {}
        }
    }

    /**
     * TEST ONLY. Writes a record through the same path an uncaught exception uses, so the next launch
     * can be used to answer one question: does the crash screen still appear? Nothing on the phone can
     * write this file without a real crash, and a real crash is not something to arrange on purpose.
     *
     * Delete this method and its one caller in ErrorsActivity once the screen has been seen once.
     */
    static void writeTestRecord(Context c) {
        try {
            throw new IllegalStateException("test record: asked to show the crash screen");
        } catch (IllegalStateException e) {
            try {
                write(c.getApplicationContext(), text(Thread.currentThread(), e));
            } catch (Throwable ignored) {
                /* nothing to do: the caller says so on the screen either way */
            }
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
