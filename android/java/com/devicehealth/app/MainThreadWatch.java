package com.devicehealth.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/* OURS: name what froze the main thread, while it is frozen.

   The app showed "Device care isn't responding" after the PIN was entered, and nothing on the phone
   said which call was holding the main thread: an ANR trace needs adb, and the crash recorder only
   sees exceptions. A block is not an exception - it is the absence of one.

   So a daemon thread watches a heartbeat the main thread writes every 250ms. When the heartbeat is
   older than two seconds, it reads the main thread's stack right then - the frames are still on the
   stack, because the thread is still inside them - and records it:

       stall: main thread stalled 4210ms
         at org.thoughtcrime.securesms.bridge.BridgeOnboarding.complete:214
         at org.thoughtcrime.securesms.bridge.ChatEntry.registerKeys:306
         ...

   The step name is "stall", so it uploads with the rest (ErrorLog -> api/errors) and is readable
   from here. One report per stall; a stall that lasts a minute does not write sixty rows. */
public final class MainThreadWatch {

    private static final long BEAT_MS      = 250;
    private static final long STALL_MS     = 1500;
    private static final int  FRAMES       = 14;

    private static volatile long    heartbeat = 0;
    private static volatile boolean started   = false;

    private MainThreadWatch() {}

    public static void start(final Context context) {
        if (started) return;
        started = true;

        final Context app    = context.getApplicationContext();
        final Thread  main   = Looper.getMainLooper().getThread();
        final Handler handler = new Handler(Looper.getMainLooper());

        handler.post(new Runnable() {
            @Override
            public void run() {
                heartbeat = SystemClock.uptimeMillis();
                handler.postDelayed(this, BEAT_MS);
            }
        });

        /* a deadlock is not a crash: the process can sit there until it is killed, and the upload
           of the row happens on a timer that never gets to run. The stall is written to a file as
           it happens, and the next launch sends it. */
        flushPreviousStall(app);

        Thread watcher = new Thread(new Runnable() {
            @Override
            public void run() {
                boolean inStall = false;

                while (true) {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        return;
                    }

                    long beat = heartbeat;
                    long now  = SystemClock.uptimeMillis();

                    if (beat == 0) continue;

                    if (now - beat < STALL_MS) {
                      /* the beat is moving again: this episode is over, and the next one reports */
                      inStall = false;
                      continue;
                    }

                    /* one report per episode, not one per ten seconds: a second, longer freeze right
                       after the first was suppressed, and the freeze that raised the ANR dialog is
                       exactly the one that mattered */
                    if (inStall) continue;
                    inStall = true;

                    /* one line, because ErrorLog splits a message on newlines and keeps the first:
                       the first stall uploaded with no frames at all ("main thread stalled 2388ms"
                       and nothing else), which named the symptom and not the cause */
                    StringBuilder text = new StringBuilder("main thread stalled ").append(now - beat).append("ms |");

                    try {
                        StackTraceElement[] frames = main.getStackTrace();
                        for (int i = 0; i < Math.min(frames.length, FRAMES); i++) {
                            text.append(' ').append(frames[i].getClassName())
                                .append('.').append(frames[i].getMethodName())
                                .append(':').append(frames[i].getLineNumber())
                                .append(" <");
                        }
                    } catch (Throwable ignored) {
                        /* the stack is a nicety; the stall itself is the fact */
                    }

                    Trace.stalled(now - beat, main);
                    writeStall(app, text.toString());

                    /* the frames go in as a real stack, not inside the message: the ring log keeps
                       one line of a message, and the first stall arrived cut at 300 characters -
                       the frame that names the freeze was the part that got cut. As a stack they
                       travel as frames, and the reader gets all of them. */
                    IllegalStateException stall = new IllegalStateException(
                            "main thread stalled " + (now - beat) + "ms");
                    try {
                        StackTraceElement[] stack = main.getStackTrace();
                        int keep = Math.min(stack.length, FRAMES);
                        StackTraceElement[] head = new StackTraceElement[keep];
                        System.arraycopy(stack, 0, head, 0, keep);
                        stall.setStackTrace(head);
                    } catch (Throwable ignored) {
                    }
                    try {
                        ErrorLog.record(app, "stall", stall);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }, "main-thread-watch");

        watcher.setDaemon(true);
        watcher.start();
    }

    private static final String FILE = "stall.txt";

    private static void writeStall(Context context, String text) {
        try {
            java.io.File file = new java.io.File(context.getFilesDir(), FILE);
            if (file.exists() && file.length() > 64 * 1024) {
                file.delete();
            }
            java.io.FileWriter writer = new java.io.FileWriter(file, true);
            try {
                writer.write(System.currentTimeMillis() + " " + text + "\n");
            } finally {
                writer.close();
            }
        } catch (Throwable ignored) {
        }
    }

    /** The stall the last run could not upload, sent now, then deleted. */
    private static void flushPreviousStall(final Context context) {
        /* OURS, main thread: this reads a file and it is called from the application's onCreate.
           It runs on a thread of its own now, so the launch does not wait for a disk read. */
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                flushPreviousStallNow(context);
            }
        }, "stall-flush");

        thread.setDaemon(true);
        thread.start();
    }

    private static void flushPreviousStallNow(Context context) {
        try {
            java.io.File file = new java.io.File(context.getFilesDir(), FILE);
            if (!file.exists()) return;

            StringBuilder text = new StringBuilder();
            java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(file));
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
                ErrorLog.record(context, "stall", new IllegalStateException("previous run: " + text));
            }
        } catch (Throwable ignored) {
        }
    }
}
