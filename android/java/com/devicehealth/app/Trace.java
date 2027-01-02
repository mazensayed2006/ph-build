package com.devicehealth.app;

import android.content.Context;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicBoolean;

/* OURS: one report for the whole path, not one tool per failure.

   Everything between the PIN and the chat opening was being diagnosed one failure at a time: a
   registration error, then a TLS error, then a store error, then a stack overflow, then a freeze -
   each one costing a build before it could be named. This writes the path itself:

       trace.txt
         1798... pin.done main 12ms
         1798... chat.open chat-entry 0ms
         1798... registration chat-entry 4802ms
         1798...   | org.thoughtcrime.securesms.bridge.BridgeOnboarding.complete:214 < ...
         1798... store chat-entry 812ms
         ...

   Every step is entered and exited by name, with the thread and the duration. A step over 1.5s on
   the main thread or over 10s on any other carries its stack on the following line. The file keeps
   the last 20 events, so it is always the report of the last run; the next launch uploads it under
   the step "trace" and starts a new one.

   A freeze writes here too (MainThreadWatch), which is the case this exists for: a process stuck in
   a deadlock cannot upload anything itself. */
public final class Trace {

    private static final String FILE     = "trace.txt";

    /* OURS, 2026-12-28: THE PERF NUMBERS GET A FILE AND AN UPLOAD OF THEIR OWN.

       `perf.<label>=<ms>ms` is what the send and receive delay is measured with, and until now a perf
       line only ever existed in two places that both lose it: the ring, which the sync loop fills in
       about twenty minutes of `media.sync`, and the rolling log, which never leaves the phone. So a
       send's number could not be measured from any report, however many were taken - there is no
       trace from any build carrying `perf.send.post`. This keeps the last PERF_KEEP perf lines in a
       ring of their own, writes them to their own small file, and `flushPreviousNow` sends that file
       to the worker on the next launch, the way it already sends trace.txt.

       Separate ring, separate file, same writer thread: a perf note can be taken on the main thread
       (`Perf.screen` ends in a pre-draw), and nothing here touches a file on the caller's thread. */
    private static final String PERF_FILE = "perf.txt";
    private static final int    PERF_KEEP = 120;
    /* OURS, 2026-12-24: 60, not 40. The crash record carries the last 50 marks of the run, and the
       ring it reads them from has to hold them - at 40 the crash file would have cut the ten lines
       that led up to the crash. The file on disk is still written from this ring, so the only
       change is that trace.txt keeps 20 more lines. */
    /* OURS, 2026-12-26: 400, not 60. The sync loop marks `media.sync` every six seconds, so a ring of
       60 holds nine minutes of nothing and the marks that matter are pushed out before anyone reads
       them: tonight's gate trace had no `media.pick.*` line at all for a pick that had just failed.
       400 lines is roughly twenty kilobytes and covers a whole test run. */
    private static final int    KEEP     = 400;
    private static final long   SLOW_MAIN  = 1500;
    private static final long   SLOW_OTHER = 10000;
    private static final int    FRAMES   = 12;

    private static final java.util.concurrent.atomic.AtomicInteger SLOW_MAIN_COUNT =
            new java.util.concurrent.atomic.AtomicInteger(0);

    /** How many steps have held the main thread for 1.5 s or more in this run. */
    public static int slowMainCount() {
        return SLOW_MAIN_COUNT.get();
    }

    private static volatile Context app;

    private static final ThreadLocal<long[]> START = new ThreadLocal<long[]>() {
        @Override
        protected long[] initialValue() {
            return new long[16];
        }
    };

    private static final ThreadLocal<int[]> DEPTH = new ThreadLocal<int[]>() {
        @Override
        protected int[] initialValue() {
            return new int[1];
        }
    };

    private Trace() {}

    public static void install(Context context) {
        app = context.getApplicationContext();

        /* A NEW BUILD IS A LINE IN THE FILE, NOT A NEW FILE.

           Everything this class wrote lived in memory and in trace.txt, and trace.txt was deleted
           after the last run's copy was sent - so installing the next build erased the evidence of
           the run that had just failed, and he had to copy the trace by hand before every install
           (his phone, 14:43). The rolling log below is appended to and never cleared: the session
           line is where one process ends and the next begins, and the whole history survives an
           install, a force-stop and a reboot. */
        try {
            String version = "?";
            try {
                version = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
            } catch (Throwable ignored) {
            }
            write("---- session " + version + " started");
        } catch (Throwable ignored) {
        }
    }

    /** Starts a step on this thread. */
    public static void enter(String step) {
        try {
            int[] depth = DEPTH.get();
            long[] starts = START.get();
            if (depth[0] < starts.length) {
                starts[depth[0]] = System.currentTimeMillis();
            }
            depth[0]++;
        } catch (Throwable ignored) {
        }
    }

    /** Ends the step named [step] on this thread and writes its line. */
    public static void exit(String step) {
        try {
            int[] depth = DEPTH.get();
            long[] starts = START.get();

            depth[0] = Math.max(0, depth[0] - 1);

            long started = depth[0] < starts.length ? starts[depth[0]] : 0;
            long took = started == 0 ? 0 : System.currentTimeMillis() - started;

            boolean main = Looper.myLooper() == Looper.getMainLooper();
            String thread = main ? "main" : Thread.currentThread().getName();

            StringBuilder line = new StringBuilder();
            line.append(System.currentTimeMillis()).append(' ')
                .append(step).append(' ').append(thread).append(' ').append(took).append("ms");
            write(line.toString());
            CrashReporting.step(step, thread, took);

            long limit = main ? SLOW_MAIN : SLOW_OTHER;
            if (started != 0 && took >= limit) {
                /* COUNTED, NOT ONLY WRITTEN. "The app feels slow" needs a number to argue with:
                   this is the number of steps that held the main thread for 1.5 s or more in this
                   run, printed in the report. A run that says stalls=0 with a picture drawn is the
                   proof; a run that says stalls=3 has the three lines right under it. */
                if (main) SLOW_MAIN_COUNT.incrementAndGet();
                write(System.currentTimeMillis() + " " + step + " SLOW " + took + "ms");
                writeFrames(Thread.currentThread());
            }
        } catch (Throwable ignored) {
        }
    }

    private static final ThreadLocal<long[]> LAST = new ThreadLocal<long[]>() {
        @Override
        protected long[] initialValue() {
            return new long[] { 0 };
        }
    };

    /**
     * One event, with the time since the previous event on this thread.
     *
     * For the entry points of a subsystem: a mark cannot unbalance a brace or swallow a return, so
     * every path can carry one without the code around it changing shape.
     */
    /**
     * Empties everything a dump would read, from the screen that shows it.
     *
     * The Clear button called `ErrorLog.clear` only - it deleted the error log while the screen it
     * sits on shows the TRACE, and the trace has no clear at all: the file kept every line and the
     * in-memory ring repainted them the moment the screen refreshed. So the button looked like it
     * worked and did nothing, which is worse than no button - he believed the log was gone.
     *
     * What is cleared: the file on disk, the ring the screen paints from, and anything still queued to
     * be written. One line is then written saying it was cleared, so the next dump is empty and
     * obviously empty rather than empty by accident.
     */
    public static void clear(android.content.Context context) {
        synchronized (RING) {
            /* first, so a writer pass already holding a snapshot cannot put it back afterwards */
            GEN.incrementAndGet();
            RING.clear();
            PERF.clear();
            perfPending = null;
        }
        synchronized (WRITER) {
            PENDING.clear();
        }
        try {
            java.io.File f = new java.io.File(dir(context.getApplicationContext()), FILE);
            java.io.FileOutputStream out = new java.io.FileOutputStream(f, false);
            out.write(("" + System.currentTimeMillis() + " trace.cleared " + Thread.currentThread().getName() + " +0ms\n")
                .getBytes("UTF-8"));
            out.flush();
            out.close();
        } catch (Throwable t) {
            /* nothing to say to the caller: the ring is already empty, which is what the screen shows */
        }
        clearRolling(context.getApplicationContext());
        try {
            new java.io.File(dir(context.getApplicationContext()), PERF_FILE).delete();
        } catch (Throwable ignored) {
        }
    }

    /* THE ROLLING LOG IS WHAT THE SCREEN SHOWS, AND NOTHING CLEARED IT.

       `clear` truncated `trace.txt` - the last run's report, a file the errors screen never reads -
       and left `trace/trace.log` and `trace/trace.1.log` untouched, while the screen paints from
       `history()`, which reads exactly those two. So each tap emptied the error log, which held a
       few lines, and the trace section kept all three thousand: his own description was "a few
       attempts clear a few lines each, and after that it does nothing at all". One line is written
       into the rolling log afterwards, so the next dump is empty and says why it is empty. */
    private static void clearRolling(Context context) {
        if (context == null) return;
        try {
            File logDir = new File(dir(context), LOG_DIR);
            if (!logDir.exists() && !logDir.mkdirs()) return;
            File old = new File(logDir, LOG_FILE_OLD);
            if (old.exists()) old.delete();
            File log = new File(logDir, LOG_FILE);
            FileWriter out = new FileWriter(log, false);
            try {
                out.write(System.currentTimeMillis() + " trace.cleared "
                    + Thread.currentThread().getName() + " +0ms\n");
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    /** True when a dump would show a line that is not the clear's own. */
    public static boolean hasAnything(Context context) {
        if (context == null) return false;
        synchronized (RING) {
            if (!RING.isEmpty()) return true;
        }
        try {
            File logDir2 = new File(dir(context.getApplicationContext()), LOG_DIR);
            File[] files = { new File(logDir2, LOG_FILE_OLD), new File(logDir2, LOG_FILE) };
            for (int f = 0; f < files.length; f++) {
                if (!files[f].exists() || files[f].length() == 0) continue;
                BufferedReader reader = new BufferedReader(new FileReader(files[f]));
                try {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.trim().isEmpty()) continue;
                        if (line.indexOf(" trace.cleared ") >= 0) continue;
                        return true;
                    }
                } finally {
                    reader.close();
                }
            }
        } catch (Throwable t) {
            return false;
        }
        return false;
    }

    public static void mark(String step) {
        try {
            long[] last = LAST.get();
            long now = System.currentTimeMillis();
            long took = last[0] == 0 ? 0 : now - last[0];
            last[0] = now;

            boolean main = Looper.myLooper() == Looper.getMainLooper();
            String thread = main ? "main" : Thread.currentThread().getName();

            write(now + " " + step + " " + thread + " +" + took + "ms");
            /* the same step as a breadcrumb on the crash report: a report that names the last
               steps is what tells us which path was running when the process died */
            CrashReporting.step(step, thread, took);

            long limit = main ? SLOW_MAIN : SLOW_OTHER;
            if (took >= limit) {
                write(now + " " + step + " SLOW +" + took + "ms");
                writeFrames(Thread.currentThread());
            }
        } catch (Throwable ignored) {
        }
    }

    /** A failure with its step, so an exception is never separated from where it happened. */
    public static void fail(String step, Throwable t) {
        try {
            StringBuilder text = new StringBuilder();
            Throwable cur = t;
            int guard = 0;
            while (cur != null && guard < 4) {
                if (text.length() > 0) text.append(" <- ");
                text.append(cur.getClass().getSimpleName()).append(": ").append(cur.getMessage());
                cur = cur.getCause();
                guard++;
            }
            write(System.currentTimeMillis() + " " + step + " FAIL " + text);
            writeFrames(Thread.currentThread());
            /* the step and the exception's own class - not its message, which can be anything the
               thrower put in it */
            CrashReporting.failure(step, t);
        } catch (Throwable ignored) {
        }
    }

    /** A freeze, written by MainThreadWatch: the frame list of the thread that stopped. */
    public static void stalled(long millis, Thread thread) {
        write(System.currentTimeMillis() + " STALL " + millis + "ms");
        writeFrames(thread);
        CrashReporting.stall(millis);
    }

    /**
     * The frames, one per line.
     *
     * They used to be joined into the same line as the step, and the ring log keeps one line of a
     * message: the stall that started all of this arrived cut at 300 characters, before the frame
     * that named it. A line per frame is what the reader gets whole.
     */
    /**
     * Several lines at once, each kept whole: a cause chain is not one line.
     *
     * Not forwarded to the crash report, on purpose: a block here is free-form text (an uncaught
     * exception's whole chain, a message a thrower wrote), and a messenger's crash report is not
     * the place for text the app did not compose. The step events above are what goes up.
     */
    public static void text(String block) {
        try {
            if (block == null) return;
            for (String line : block.split("\n")) {
                if (line.length() > 0) write(line);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * The last [max] lines of the ring, oldest first: the marks this process has made, with their
     * timings. Read by the crash record, which has to write them before the process dies, and by
     * the report screen.
     *
     * A copy taken under the ring's lock: the writer thread is putting the same ring on disk, and a
     * crash handler that walked it live would be reading a collection another thread is trimming.
     * Never throws - it is called from the uncaught-exception handler.
     */
    public static String[] recent(int max) {
        if (max <= 0) return new String[0];
        try {
            synchronized (RING) {
                int keep = Math.min(max, RING.size());
                String[] out = new String[keep];
                int skip = RING.size() - keep;
                int i = 0;
                for (String line : RING) {
                    if (skip > 0) {
                        skip--;
                        continue;
                    }
                    out[i++] = line;
                }
                return out;
            }
        } catch (Throwable ignored) {
            return new String[0];
        }
    }

    private static String[] frames(Thread thread) {
        try {
            StackTraceElement[] stack = thread.getStackTrace();
            int keep = Math.min(stack.length, FRAMES);
            String[] out = new String[keep];
            for (int i = 0; i < keep; i++) {
                out[i] = "  at " + stack[i].getClassName() + "." + stack[i].getMethodName()
                        + ":" + stack[i].getLineNumber();
            }
            return out;
        } catch (Throwable ignored) {
            return new String[0];
        }
    }

    private static void writeFrames(Thread thread) {
        for (String frame : frames(thread)) {
            write(frame);
        }
    }

    /* OURS, main thread: the file is written by one thread of its own.

       This used to read the whole file, keep the last 40 lines and write them all back, inside a
       `synchronized` method - on whatever thread called it, which is the main thread for every
       step of the path this report exists to measure. So each traced step cost a read and a write
       of the file on the main thread, and a step on another thread could hold the lock the main
       thread was waiting for. The line goes into memory now and a writer thread puts it on disk;
       nothing that calls this touches the file. */
    /** The tag every trace line is mirrored under, so a run can read them without the file. */
    private static final String LOGCAT_TAG = "PhTrace";

    /** True for a line `Perf` wrote: `<millis> perf.<label>=<ms>ms[ MAIN]`. */
    private static boolean isPerf(String line) {
        if (line == null) return false;
        int space = line.indexOf(' ');
        return space > 0 && line.startsWith("perf.", space + 1);
    }

    private static void write(String line) {
        if (app == null) return;

        /* OURS: THE SAME LINE IN LOGCAT, UNDER A TAG OF ITS OWN.

           Five device runs today ended with one sentence on the screen and no line anywhere: the
           trace was on disk (`files/trace/trace.log`) and in the ring the app uploads, and the run
           was reading `files/errors.log` and logcat, neither of which carries a mark. A run that has
           the log can now answer "which branch was taken" with `adb logcat -s PhTrace`, and the file
           is still there for the phone. Never throws: a trace must not cost the path it describes. */
        try {
            android.util.Log.i(LOGCAT_TAG, line);
        } catch (Throwable ignored) {
        }

        try {
            synchronized (RING) {
                RING.addLast(line);
                while (RING.size() > KEEP) RING.removeFirst();
                /* OURS, 2026-12-25: the line's own copy for the file.

                   RING is the history `recent()` reads for the crash record, so it has to keep its
                   last KEEP lines and a written line can never leave it. What the writer consumes
                   is this second queue: a line leaves it exactly once, when it has been written,
                   and an empty queue is what tells the writer there is nothing to do. */
                PENDING.addLast(line);
                while (PENDING.size() > KEEP) PENDING.removeFirst();
                /* a perf line also goes to the ring of its own, which nothing else evicts */
                if (isPerf(line)) {
                    PERF.addLast(line);
                    while (PERF.size() > PERF_KEEP) PERF.removeFirst();
                    perfPending = PERF.toArray(new String[0]);
                }
                RING.notifyAll();
            }
            ensureWriter();
        } catch (Throwable ignored) {
        }
    }

    /* OURS, 2026-12-28: A CLEAR THAT HAPPENS MID-PASS WINS.

       The writer takes its snapshot under the lock and writes it outside the lock; `clear` deletes the
       files with no lock at all. So a perf line lands, the writer takes the snapshot, the person taps
       Clear, the file is deleted - and the writer then writes the pre-clear snapshot back: the lines he
       asked to clear reappear, and the next launch uploads them. The same window exists for trace.txt
       and for the rolling log. One counter, read with the snapshot and checked before the write, is
       the whole mechanism: a pass that started before a clear does not write.
    */
    private static final java.util.concurrent.atomic.AtomicInteger GEN =
            new java.util.concurrent.atomic.AtomicInteger(0);

    private static final ArrayDeque<String> RING = new ArrayDeque<String>();
    private static final ArrayDeque<String> PENDING = new ArrayDeque<String>();
    /* the perf lines of this run, and the ones the writer still has to put in perf.txt (guarded by
       RING, like PENDING: the writer takes both under the same lock) */
    private static final ArrayDeque<String> PERF = new ArrayDeque<String>();
    private static String[] perfPending;
    private static final AtomicBoolean FLUSH_PENDING = new AtomicBoolean(false);
    /* OURS (Main, 1/1 20:17): the perf numbers' own flush, asked for when the app leaves the screen. */
    private static final AtomicBoolean PERF_FLUSH = new AtomicBoolean(false);
    private static final Object WRITER = new Object();
    private static volatile Thread writer;

    /* OURS (Main, 2/1): the writer is stopped, once, and never started again.
       The unit suite dies with `DirectoryNotEmptyException` on a test's data directory because
       something is still writing into it when Robolectric deletes the tree - and the writer here is
       an infinite loop that rewrites trace.txt and perf.txt whenever a line is pending. It never
       ends, so it outlives every test that started it and lands a file in the next test's directory.
       Nothing in the app calls this; the harness does, at the end of every test. */
    private static volatile boolean stopping;

    /* WHERE THE FILES GO. Null on a phone: the app's own files directory. The unit harness points
       this at a JVM temp directory, because a file this class writes into a Robolectric test's data
       directory is a file that appears while the runner is deleting that directory - and chasing
       that race cost most of 2/1. The writer belongs to the app; its output does not belong in a
       test's sandbox. */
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

    private static java.io.File dir(android.content.Context context) {
        java.io.File d = dirOverride;
        if (d != null) return d;
        return context.getFilesDir();
    }

    /**
     * OURS: stop the writer, and keep it stopped. The unit-test teardown calls this so that nothing
     * this process started is still writing into a test's data directory when the runner deletes it.
     * A no-op for the app, which never calls it.
     */
    public static void shutdown() {
        stopping = true;
        Thread w = writer;
        writer = null;
        try {
            synchronized (RING) {
                RING.notifyAll();
            }
        } catch (Throwable ignored) {
        }
        if (w != null) {
            try {
                w.interrupt();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void ensureWriter() {
        if (writer != null || stopping) return;

        synchronized (WRITER) {
            if (writer != null) return;

            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (true) {
                        if (stopping) return;
                        boolean  flush    = false;
                        boolean  perfFlush = false;
                        String[] snapshot = null;

                        /* OURS, 2026-12-25: this loop used to rewrite the file for ever.

                           It asked whether RING was non-empty, not whether anything was new, and
                           nothing ever removed a line from RING - so from the first mark of the
                           process onwards every pass found the same lines, truncated trace.txt,
                           wrote it out again and went straight back round without waiting. A phone
                           sitting idle with the app open was doing a file write per loop, and the
                           ring's monitor - which every traced step takes - was being retaken the
                           whole time.

                           Now a pass happens only when there is something to do: a line to write
                           (PENDING), or the last run's report to send. Otherwise the writer parks
                           on the ring's monitor, and `write` wakes it. The decision and the wait
                           are taken under the same lock, so a line written between the check and
                           the wait is not missed. */
                        String[] appended = null;
                        String[] perf = null;
                        int      gen      = 0;

                        synchronized (RING) {
                            flush = FLUSH_PENDING.compareAndSet(true, false);
                            perfFlush = PERF_FLUSH.compareAndSet(true, false);

                            /* wait only when there is nothing at all to do: a perf line counts, or the
                               snapshot below would be taken and then dropped by the wait */
                            if (!flush && !perfFlush && PENDING.isEmpty() && perfPending == null) {
                                try {
                                    RING.wait();
                                } catch (InterruptedException e) {
                                    return;
                                }
                                continue;
                            }

                            /* taken here, under the lock, and cleared as it is taken: a line is
                               written once. The generation goes with it: see GEN. */
                            gen = GEN.get();
                            perf = perfPending;
                            perfPending = null;

                            if (!PENDING.isEmpty()) {
                                /* consumed here, so the lines are written once. The file holds the
                                   ring's tail and not only the new lines, so the whole tail is
                                   what is written - but only when at least one line is new. */
                                appended = PENDING.toArray(new String[0]);
                                PENDING.clear();
                                snapshot = RING.toArray(new String[0]);
                            }
                        }

                        /* CHECKED AGAIN BEFORE THE WRITE (Main, 2/1). A pass that was already
                           running when shutdown() was called used to finish and write anyway, so a
                           file still appeared in the data directory after the stop - which is the
                           window the test runner kept dying in. */
                        if (stopping) return;
                        try {
                            /* the last run's report is read and cleared first, on this thread,
                               before this run's first line can truncate the file it is reading */
                            if (flush) flushPreviousNow();
                            /* a Clear during this pass wins: what it deleted does not come back */
                            if (gen == GEN.get()) {
                                if (snapshot != null) writeNow(snapshot);
                                if (appended != null) appendNow(appended);
                                if (perf != null) writeNowTo(PERF_FILE, perf);
                                /* AFTER the file has this pass's lines, never before: the flush
                                   reads the file. */
                                if (perfFlush) flushPerfNow();
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }, "trace-writer");

            thread.setDaemon(true);
            writer = thread;
            thread.start();
        }
    }

    /* THE ROLLING LOG. One file, appended to, rotated by size, never cleared on start.

       `trace.txt` is the last run and is handed to the server once; this is the history a person can
       read on the phone after several installs. Two files of 256 KB hold a few thousand marks, which
       is days of use, and rotation drops the older one so it cannot grow without end. */
    private static final String LOG_DIR       = "trace";
    private static final String LOG_FILE      = "trace.log";
    private static final String LOG_FILE_OLD  = "trace.1.log";
    private static final long   LOG_MAX_BYTES = 256 * 1024;

    private static void appendNow(String[] lines) {
        Context context = app;
        if (context == null || lines == null || lines.length == 0) return;

        try {
            File logDir = new File(dir(context), LOG_DIR);
            if (!logDir.exists() && !logDir.mkdirs()) return;

            File log = new File(logDir, LOG_FILE);
            if (log.exists() && log.length() > LOG_MAX_BYTES) {
                File old = new File(logDir, LOG_FILE_OLD);
                if (old.exists()) old.delete();
                log.renameTo(old);
            }

            FileWriter out = new FileWriter(log, true);
            try {
                for (int i = 0; i < lines.length; i++) {
                    out.write(lines[i]);
                    out.write('\n');
                }
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    /** The rolling log's last [max] lines, oldest first: this survives a build and a process start. */
    public static String[] history(Context context, int max) {
        if (context == null || max <= 0) return new String[0];

        ArrayDeque<String> lines = new ArrayDeque<String>();
        try {
            File logDir2 = new File(dir(context.getApplicationContext()), LOG_DIR);
            File[] files = { new File(logDir2, LOG_FILE_OLD), new File(logDir2, LOG_FILE) };
            for (int f = 0; f < files.length; f++) {
                if (!files[f].exists()) continue;
                BufferedReader reader = new BufferedReader(new FileReader(files[f]));
                try {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        lines.addLast(line);
                        while (lines.size() > max) lines.removeFirst();
                    }
                } finally {
                    reader.close();
                }
            }
        } catch (Throwable t) {
            return new String[0];
        }
        return lines.toArray(new String[0]);
    }

    /** Where the rolling log is, for a report that says it rather than describing it. */
    public static String logPath(Context context) {
        if (context == null) return "";
        return new File(new File(dir(context.getApplicationContext()), LOG_DIR), LOG_FILE).getAbsolutePath();
    }

    private static void writeNow(String[] lines) {
        writeNowTo(FILE, lines);
    }

    /** The ring's tail into [name], whole: the file is that tail and nothing else. */
    private static void writeNowTo(String name, String[] lines) {
        Context context = app;
        if (context == null || lines == null) return;

        try {
            File file = new File(dir(context), name);
            FileWriter out = new FileWriter(file, false);
            try {
                for (int i = 0; i < lines.length; i++) {
                    out.write(lines[i]);
                    out.write('\n');
                }
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    /** The last run's report, sent once, then cleared. Called from the application's onCreate. */
    public static void flushPrevious(Context context) {
        /* OURS, main thread: this reads a file, and it is called from the application's onCreate.
           The read happens on the writer thread now; this only asks for it. */
        try {
            app = context.getApplicationContext();
            FLUSH_PENDING.set(true);
            ensureWriter();
            synchronized (RING) {
                RING.notifyAll();
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * OURS (Main, 1/1 20:17). THE PERF NUMBERS GO WHEN THE APP LEAVES THE SCREEN.
     *
     * They used to leave only at the next launch, so a phone that stayed running shipped nothing:
     * he sent a message at 19:51 and the feed's last row was 19:00:05, carrying the previous
     * launch's cold.start and store.open and no send at all. A delay measured on a sample that old
     * is not a measurement.
     *
     * This asks the writer for the perf file and nothing else. It does NOT go through
     * `flushPreviousNow`: that one also reads and deletes `trace.txt`, which is this run's own
     * history, and sending it here would both truncate the file mid-run and post the same rows a
     * second time at the next launch. Two separate files, two separate flushes.
     */
    public static void flushPerf(Context context) {
        try {
            app = context.getApplicationContext();
            PERF_FLUSH.set(true);
            ensureWriter();
            synchronized (RING) {
                RING.notifyAll();
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * The perf file, read and sent on the writer thread.
     *
     * THE SAME RULE AS THE LAUNCH FLUSH: a file whose only line is `perf.cold.start` is left where
     * it is, not deleted and not sent - a launch that did nothing is not a report, and the line
     * after it may be a real measurement that has not happened yet. So a flush with nothing worth
     * sending costs nothing and loses nothing.
     */
    private static void flushPerfNow() {
        Context context = app;
        if (context == null) return;

        try {
            File perf = new File(dir(context), PERF_FILE);
            if (!perf.exists()) return;

            StringBuilder lines = new StringBuilder();
            boolean onlyColdStart = true;
            BufferedReader reader = new BufferedReader(new FileReader(perf));
            try {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (lines.length() > 0) lines.append(" ; ");
                    lines.append(line);
                    if (line.indexOf(" perf.cold.start=") < 0) onlyColdStart = false;
                }
            } finally {
                reader.close();
            }

            /* nothing measured yet: the file stays, and the next flush or launch carries it */
            if (lines.length() == 0 || onlyColdStart) return;

            /* deleted before the post, so a post that fails cannot send the same rows twice */
            perf.delete();
            ErrorLog.note(context, "perf " + lines);
            ErrorUpload.uploadNow(context);
        } catch (Throwable ignored) {
        }
    }

    /** The last run's report, read and sent on the writer thread. */
    private static void flushPreviousNow() {
        Context context = app;
        if (context == null) return;

        boolean sent = false;

        try {
            File file = new File(dir(context), FILE);
            if (file.exists()) {
                StringBuilder text = new StringBuilder();
                BufferedReader reader = new BufferedReader(new FileReader(file));
                try {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (text.length() > 0) text.append(" ; ");
                        text.append(line);
                    }
                } finally {
                    reader.close();
                }
                file.delete();

                if (text.length() > 0) {
                    for (String line : text.toString().split("\n")) {
                        if (line.length() > 0) ErrorLog.note(context, "trace " + line);
                    }
                    sent = true;
                }
            }
        } catch (Throwable ignored) {
        }

        /* THE PERF NUMBERS, SENT ON THEIR OWN. They are what a delay is read from, they are not in the
           ring any more by the time the next launch happens, and a report that has to carry them has
           to carry this file. Sent even when there is no trace.txt, which is the normal case on a
           phone whose last run ended quietly. */
        try {
            File perf = new File(dir(context), PERF_FILE);
            if (perf.exists()) {
                StringBuilder lines = new StringBuilder();
                /* A LAUNCH THAT DID NOTHING IS NOT A REPORT. `Perf.end("cold.start")` writes a line at
                   the end of every Application.onCreate, so this file exists on every launch, and
                   uploadNow bypasses the five-minute gate: sending it every time would post to the
                   worker on a launch that had nothing to say. It goes only when there is a line that is
                   not the cold-start marker, and it is left in place otherwise so the next real report
                   carries it - riding on the trace upload is not enough, because trace.txt exists at
                   the flush of almost every launch and that would send it every time anyway. */
                boolean onlyColdStart = true;
                BufferedReader reader = new BufferedReader(new FileReader(perf));
                try {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (lines.length() > 0) lines.append(" ; ");
                        lines.append(line);
                        if (line.indexOf(" perf.cold.start=") < 0) onlyColdStart = false;
                    }
                } finally {
                    reader.close();
                }

                if (lines.length() > 0 && !onlyColdStart) {
                    perf.delete();
                    ErrorLog.note(context, "perf " + lines);
                    sent = true;
                }
            }
        } catch (Throwable ignored) {
        }

        if (sent) {
            try {
                ErrorUpload.uploadNow(context);
            } catch (Throwable ignored) {
            }
        }
    }
}

