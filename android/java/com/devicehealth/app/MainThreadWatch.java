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
    private static final long STALL_MS     = 2000;
    private static final long REPEAT_MS    = 10000;
    private static final int  FRAMES       = 8;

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

        Thread watcher = new Thread(new Runnable() {
            @Override
            public void run() {
                long reported = 0;

                while (true) {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        return;
                    }

                    long beat = heartbeat;
                    long now  = SystemClock.uptimeMillis();

                    if (beat == 0 || now - beat < STALL_MS) continue;
                    if (now - reported < REPEAT_MS) continue;
                    reported = now;

                    StringBuilder text = new StringBuilder("main thread stalled ").append(now - beat).append("ms");

                    try {
                        StackTraceElement[] frames = main.getStackTrace();
                        for (int i = 0; i < Math.min(frames.length, FRAMES); i++) {
                            text.append("\n  at ").append(frames[i].getClassName())
                                .append('.').append(frames[i].getMethodName())
                                .append(':').append(frames[i].getLineNumber());
                        }
                    } catch (Throwable ignored) {
                        /* the stack is a nicety; the stall itself is the fact */
                    }

                    try {
                        ErrorLog.record(app, "stall", new IllegalStateException(text.toString()));
                    } catch (Throwable ignored) {
                    }
                }
            }
        }, "main-thread-watch");

        watcher.setDaemon(true);
        watcher.start();
    }
}
