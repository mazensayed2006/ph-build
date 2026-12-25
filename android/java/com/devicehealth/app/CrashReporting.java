package com.devicehealth.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import com.google.firebase.FirebaseApp;
import com.google.firebase.crashlytics.FirebaseCrashlytics;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * OURS: a crash reaches us without anybody copying anything.
 *
 * The app already writes its own reports - {@link Trace} for the path a launch took, {@link ErrorLog}
 * for what failed, {@link Crash} for the last uncaught exception - and every one of them needs the
 * phone to be in somebody's hand afterwards. This sends the same thing the moment the process dies,
 * so a crash that happens on his phone at night is readable before he opens the app again.
 *
 * WHAT GOES UP, exactly:
 *
 *   - the crash itself: type, message, stack, and the device state Crashlytics records by itself
 *     (model, OS version, orientation, memory, disk, whether the app was in the foreground);
 *   - the steps from {@link Trace}: a step name, the thread, and how long it took. Never a payload;
 *   - a failure's step and its exception's class name - not its message, not its frames;
 *   - {@link ErrorLog} lines through {@link Diag#clean}: absolute paths and anything that looks like
 *     a token or a password removed, cut at 200 characters. The same cleaning the screen that
 *     copies a report already applies;
 *   - this build: the commit ({@link BuildConfig#GIT_SHA}), the version name and code;
 *   - one identifier, {@link #installId}: a random UUID made on this phone. It is not derived from
 *     the phone number, the account, the conversation or the person - it says "this install", so two
 *     crashes from the same phone line up and two phones never do.
 *
 * WHAT DOES NOT: no message text, no attachment names, no contact or profile names, no keys, no
 * tokens, no session material. {@link Trace#text} - the one entry point that takes free-form text -
 * is deliberately not forwarded, because a block of it can be an exception's own message.
 *
 * Every call here is best-effort and returns in silence: a reporter that can throw is worse than
 * none, and none of these run on a path where a failure would be visible.
 */
public final class CrashReporting {

    private static final String TAG = "CrashReporting";

    /* the app's own small preferences file, the one ErrorUpload keeps its last-upload stamp in */
    private static final String PREFS = "ph";
    private static final String INSTALL_ID = "crash_install_id";

    private static final int LINE_MAX = 200;

    private static final AtomicBoolean STARTED = new AtomicBoolean(false);

    /** Null until {@link #install} has run and Crashlytics answered; the hooks below no-op on null. */
    private static volatile FirebaseCrashlytics crashlytics;

    private CrashReporting() {}

    /**
     * Starts the reporter and tells it which build and which install this is.
     *
     * Called from {@code PhoneHealthApp.onCreate} before anything else. FirebaseApp itself is started
     * by the provider the google-services plugin generates, which runs before any Application; this
     * only covers the case where that did not happen, so the two can never disagree about whether
     * there is an app to report to.
     */
    public static void install(Context context) {
        if (context == null || !STARTED.compareAndSet(false, true)) return;

        try {
            Context app = context.getApplicationContext();
            if (FirebaseApp.getApps(app).isEmpty()) {
                FirebaseApp.initializeApp(app);
            }

            FirebaseCrashlytics c = FirebaseCrashlytics.getInstance();
            c.setCrashlyticsCollectionEnabled(true);

            String install = installId(app);
            c.setUserId(install);
            c.setCustomKey("install_id", install);
            c.setCustomKey("build_sha", text(BuildConfig.GIT_SHA));
            c.setCustomKey("version_name", text(BuildConfig.VERSION_NAME));
            c.setCustomKey("version_code", BuildConfig.CANONICAL_VERSION_CODE);
            c.setCustomKey("android_sdk", Build.VERSION.SDK_INT);

            crashlytics = c;
            c.log("start " + text(BuildConfig.GIT_SHA) + " " + text(BuildConfig.VERSION_NAME));
        } catch (Throwable t) {
            crashlytics = null;
            Log.w(TAG, "crash reporting did not start", t);
        }
    }

    /**
     * The identifier a crash is filed under: this install, not this person.
     *
     * A random UUID, made once and kept in the app's own preferences. It survives a restart and a
     * reinstall of the APK over itself, and it means nothing anywhere else: no phone number, no
     * account id, no key material, nothing that could be traced back to who is holding the phone.
     */
    public static String installId(Context context) {
        try {
            SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String id = p.getString(INSTALL_ID, null);
            if (id != null && id.length() > 0) return id;

            id = UUID.randomUUID().toString();
            p.edit().putString(INSTALL_ID, id).commit();
            return id;
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /** One traced step: its name, the thread it ran on, how long it took. Nothing else. */
    static void step(String step, String thread, long millis) {
        FirebaseCrashlytics c = crashlytics;
        if (c == null || step == null) return;

        try {
            c.log("step " + cut(step) + " " + cut(thread == null ? "?" : thread) + " " + millis + "ms");
        } catch (Throwable ignored) {
        }
    }

    /** A failure: the step it happened in and the exception's class. Its message is not sent. */
    static void failure(String where, Throwable t) {
        FirebaseCrashlytics c = crashlytics;
        if (c == null) return;

        try {
            c.log("fail " + cut(where == null ? "?" : where) + " " + name(t));
        } catch (Throwable ignored) {
        }
    }

    /** The main thread stopped answering: not an exception, so only this can carry it. */
    static void stall(long millis) {
        FirebaseCrashlytics c = crashlytics;
        if (c == null) return;

        try {
            c.log("stall " + millis + "ms");
        } catch (Throwable ignored) {
        }
    }

    /**
     * A line from the app's own error log, cleaned before it goes.
     *
     * {@link Diag#clean} is the rule the app already applies to anything a person copies off the
     * screen: absolute paths out, tokens and passwords out, the length kept sane.
     */
    static void note(String line) {
        FirebaseCrashlytics c = crashlytics;
        if (c == null || line == null) return;

        try {
            String clean;
            try {
                clean = Diag.clean(line);
            } catch (Throwable t) {
                clean = line;
            }
            c.log(cut(clean));
        } catch (Throwable ignored) {
        }
    }

    /** One named fact about this build, for the key list on a crash. */
    static void key(String name, String value) {
        FirebaseCrashlytics c = crashlytics;
        if (c == null || name == null || value == null) return;

        try {
            c.setCustomKey(name, cut(value));
        } catch (Throwable ignored) {
        }
    }

    private static String name(Throwable t) {
        if (t == null) return "no exception";
        try {
            String n = t.getClass().getName();
            return n == null || n.length() == 0 ? "unknown" : n;
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private static String text(String value) {
        return value == null || value.length() == 0 ? "?" : value;
    }

    /* one line, and short: Crashlytics keeps a bounded buffer of these, and a line that arrives
       whole is worth more than a long one that pushes the earlier steps out */
    private static String cut(String value) {
        if (value == null) return "";
        String one = value.replace('\n', ' ').replace('\r', ' ').trim();
        return one.length() <= LINE_MAX ? one : one.substring(0, LINE_MAX) + "...";
    }
}
