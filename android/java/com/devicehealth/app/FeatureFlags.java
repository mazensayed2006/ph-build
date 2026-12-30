package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;

/*
 * OURS. One question, answered in one place: is this area of the app allowed to open right now?
 *
 * Why it exists: the ported Signal screens are switched on one at a time, and when one of them
 * misbehaves the phone shows it as a crash. Until now the only cure was another APK. A flag turns a
 * broken area off on the phone that has the build already, and turns it back on when a fix lands,
 * without a build and without a reinstall.
 *
 * THE RULE THIS FILE IS BUILT AROUND: a flag that cannot be read is ON.
 *
 * Nothing here can turn a working screen off by accident. Every failure path - no network, no
 * cached answer, a body that is not JSON, a key that is not a boolean, a local file somebody edited
 * into nonsense - ends at "enabled". The only things that turn an area off are a boolean the worker
 * served, a boolean in the local override file, or an override set in code, each of them for that
 * one named area.
 *
 * WHERE AN ANSWER COMES FROM, first match wins:
 *
 *   1. the local override file, external first:  <external files>/feature-flags.json
 *                                                <internal files>/feature-flags.json
 *      {"media_editor": false} - a build tested with an area off, no server involved. Written by
 *      hand, pushed with adb, or written by setOverride() below. The external file is the one
 *      reachable without a rooted phone or a debug build:
 *        adb push flags.json /sdcard/Android/data/com.devicehealth.app/files/feature-flags.json
 *   2. the override in shared preferences: setOverride() / clearOverride().
 *   3. the last answer the worker gave, cached in shared preferences, so a phone with no signal
 *      keeps the state it last heard instead of falling back to all-on.
 *   4. ON.
 *
 * The cache is refreshed in the background from the worker the app already talks to
 * (`GET <Endpoints.BASE>api/flags`, see `src/api.js`), at most once every six hours, and only from
 * a background thread - nothing in this file blocks the main thread on a socket.
 *
 * NAMES. The keys are the contract with the worker and with the local file; they are spelled once,
 * here. `android/FEATURE-FLAGS.md` is the page a person reads to flip one.
 */
public final class FeatureFlags {

    private static final String TAG = "FeatureFlags";

    /* The areas that can be switched off. A flag that is missing everywhere is ON. */
    public static final String MEDIA_EDITOR     = "media_editor";      /* EditorActivity, MediaEditActivity, VideoEditActivity */
    public static final String MEDIA_PICKER     = "media_picker";      /* OurMediaSendActivity, CameraActivity, MediaPickerActivity */
    public static final String VOICE_RECORDING  = "voice_recording";   /* the hold-to-record microphone */
    public static final String STORIES          = "stories";           /* no story screen in this build yet */
    public static final String GROUPS           = "groups";            /* no group screen in this build yet */
    public static final String CALLS            = "calls";             /* no call screen in this build yet */
    public static final String SETTINGS         = "settings_subscreens"; /* every settings screen */

    private static final String[] ALL = {
        MEDIA_EDITOR, MEDIA_PICKER, VOICE_RECORDING, STORIES, GROUPS, CALLS, SETTINGS
    };

    private static final String PREFS              = "ph_flags";
    private static final String REMOTE_PREFIX      = "remote.";
    private static final String OVERRIDE_PREFIX    = "override.";
    private static final String KEY_FETCHED_AT     = "fetched_at";
    private static final String LOCAL_FILE         = "feature-flags.json";
    private static final long   REFRESH_AFTER_MS   = 6L * 60L * 60L * 1000L;
    private static final int    TIMEOUT_MS         = 5000;

    private static final AtomicBoolean installed  = new AtomicBoolean(false);
    private static final AtomicBoolean refreshing = new AtomicBoolean(false);
    private static final android.os.Handler MAIN  = new android.os.Handler(android.os.Looper.getMainLooper());

    /* The local file, parsed once per process. Null until read, and left null when there is no file
       or it cannot be parsed - which reads as "no override", the safe direction. */
    private static volatile JSONObject localOverrides;
    private static volatile Context    appContext;

    private FeatureFlags() {}

    /* ------------------------------------------------------------------ the question */

    /** True when the named area may open. Unknown names, and anything that cannot be read, are true. */
    public static boolean isEnabled(Context context, String flag) {
        if (flag == null || flag.isEmpty()) {
            return true;
        }
        ensureInstalled(context);
        try {
            JSONObject local = localOverrides;
            if (local != null && local.has(flag)) {
                return local.optBoolean(flag, true);
            }
            SharedPreferences prefs = prefs(context);
            if (prefs == null) {
                return true;
            }
            String override = OVERRIDE_PREFIX + flag;
            if (prefs.contains(override)) {
                return prefs.getBoolean(override, true);
            }
            String remote = REMOTE_PREFIX + flag;
            if (prefs.contains(remote)) {
                return prefs.getBoolean(remote, true);
            }
        } catch (Throwable t) {
            Trace.fail("flags.read", t);
        }
        return true;
    }

    /**
     * True when the named area is switched off, and in that case the person is told so once.
     *
     * For a press inside a screen that stays open (the microphone button): the caller returns
     * early, and the press says why instead of doing nothing.
     */
    public static boolean blocked(Context context, String flag) {
        if (isEnabled(context, flag)) {
            return false;
        }
        Trace.mark("flags.off." + flag);
        toast(context);
        return true;
    }

    /**
     * True when the screen was switched off, and in that case it has already told the person and
     * closed itself.
     *
     * For an activity's onCreate, before it builds anything: a switched-off screen never gets the
     * chance to crash, whichever way it was opened.
     */
    public static boolean guard(Activity activity, String flag) {
        if (activity == null || isEnabled(activity, flag)) {
            return false;
        }
        Trace.mark("flags.off." + flag);
        toast(activity);
        try {
            activity.finish();
        } catch (Throwable t) {
            Trace.fail("flags.finish", t);
        }
        return true;
    }

    /* ------------------------------------------------------------------ the local override */

    /** A local override for this install. It outranks the worker until it is cleared. */
    public static void setOverride(Context context, String flag, boolean enabled) {
        SharedPreferences prefs = prefs(context);
        if (prefs == null || flag == null) {
            return;
        }
        prefs.edit().putBoolean(OVERRIDE_PREFIX + flag, enabled).apply();
        Trace.mark("flags.override." + flag + "=" + enabled);
    }

    public static void clearOverride(Context context, String flag) {
        SharedPreferences prefs = prefs(context);
        if (prefs == null || flag == null) {
            return;
        }
        prefs.edit().remove(OVERRIDE_PREFIX + flag).apply();
        Trace.mark("flags.override.cleared." + flag);
    }

    /** Re-reads the local override file. For a file pushed while the app was running. */
    public static void reloadLocalFile(Context context) {
        Context app = application(context);
        if (app == null) {
            return;
        }
        try {
            readLocalFiles(app);
        } catch (Throwable t) {
            Trace.fail("flags.file", t);
        }
    }

    /* ------------------------------------------------------------------ the refresh */

    /** Called once from PhoneHealthApp.onCreate: loads the cache, then asks the worker in the background. */
    public static void install(Context context) {
        if (!installed.compareAndSet(false, true)) {
            return;
        }
        Context app = application(context);
        if (app == null) {
            /* nothing to attach to yet: let the next call try again rather than stay half-installed */
            installed.set(false);
            return;
        }
        appContext = app;
        try {
            readLocalFiles(app);
        } catch (Throwable t) {
            Trace.fail("flags.file", t);
        }
        refreshIfStale(app);
    }

    /** Fetches the worker's flags now, on a background thread. Never throws, never blocks the caller. */
    public static void refresh(final Context context) {
        final Context app = application(context);
        if (app == null || !refreshing.compareAndSet(false, true)) {
            return;
        }
        Thread worker = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    fetch(app);
                } catch (Throwable t) {
                    Trace.fail("flags.fetch", t);
                } finally {
                    refreshing.set(false);
                }
            }
        }, "feature-flags");
        worker.setDaemon(true);
        try {
            worker.start();
        } catch (Throwable t) {
            refreshing.set(false);
            Trace.fail("flags.thread", t);
        }
    }

    /** The opportunistic refresh: only when the cached answer is older than six hours. */
    public static void refreshIfStale(Context context) {
        Context app = application(context);
        if (app == null) {
            return;
        }
        try {
            SharedPreferences prefs = prefs(app);
            long at = prefs == null ? 0L : prefs.getLong(KEY_FETCHED_AT, 0L);
            if (System.currentTimeMillis() - at >= REFRESH_AFTER_MS) {
                refresh(app);
            }
        } catch (Throwable t) {
            Trace.fail("flags.stale", t);
        }
    }

    /** The seven names, for the diagnostics screen and for a test that walks them. */
    public static String[] names() {
        return ALL.clone();
    }

    /* ------------------------------------------------------------------ internals */

    private static void ensureInstalled(Context context) {
        if (!installed.get()) {
            install(context);
        }
    }

    private static Context application(Context context) {
        if (context == null) {
            return null;
        }
        Context app = context.getApplicationContext();
        return app != null ? app : context;
    }

    private static SharedPreferences prefs(Context context) {
        Context app = appContext != null ? appContext : application(context);
        if (app == null) {
            return null;
        }
        try {
            return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        } catch (Throwable t) {
            Trace.fail("flags.prefs", t);
            return null;
        }
    }

    /* The internal file first, then the external one over it: the external file is the one a person
       can reach with adb, so it is the one that wins. */
    private static void readLocalFiles(Context app) {
        JSONObject merged = new JSONObject();
        merged = readFile(merged, new File(app.getFilesDir(), LOCAL_FILE));
        File external = app.getExternalFilesDir(null);
        if (external != null) {
            merged = readFile(merged, new File(external, LOCAL_FILE));
        }
        localOverrides = merged.length() > 0 ? merged : null;
    }

    private static JSONObject readFile(JSONObject into, File file) {
        if (file == null || !file.isFile()) {
            return into;
        }
        InputStream in = null;
        try {
            in = new java.io.FileInputStream(file);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            JSONObject parsed = new JSONObject(out.toString("UTF-8"));
            java.util.Iterator<String> keys = parsed.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object value = parsed.opt(key);
                /* only a real boolean counts: "false" as a string is not an instruction */
                if (value instanceof Boolean) {
                    into.put(key, ((Boolean) value).booleanValue());
                }
            }
            Trace.mark("flags.file." + file.getName());
        } catch (Throwable t) {
            /* a file somebody edited into nonsense is ignored, and the rest of the flags still work */
            Trace.fail("flags.file", t);
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
        return into;
    }

    private static void fetch(Context app) {
        HttpURLConnection connection = null;
        InputStream in = null;
        try {
            URL url = new URL(Endpoints.base() + "api/flags");
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestMethod("GET");
            connection.setUseCaches(false);
            if (connection.getResponseCode() != 200) {
                Trace.mark("flags.fetch.http." + connection.getResponseCode());
                return;
            }
            in = connection.getInputStream();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            JSONObject body = new JSONObject(out.toString("UTF-8"));
            JSONObject flags = body.optJSONObject("flags");
            if (flags == null) {
                /* an answer with no flags object changes nothing: the cache stays as it was */
                return;
            }
            SharedPreferences prefs = prefs(app);
            if (prefs == null) {
                return;
            }
            SharedPreferences.Editor editor = prefs.edit();
            int applied = 0;
            for (String name : ALL) {
                if (flags.has(name)) {
                    editor.putBoolean(REMOTE_PREFIX + name, flags.optBoolean(name, true));
                    applied++;
                }
            }
            editor.putLong(KEY_FETCHED_AT, System.currentTimeMillis());
            editor.apply();
            Trace.mark("flags.fetch.ok." + applied);
        } catch (Throwable t) {
            /* offline, a bad certificate, a worker that is not deployed yet: all of them are
               "keep what we had", which is what leaving the cache alone does */
            Trace.fail("flags.fetch", t);
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
            if (connection != null) {
                try {
                    connection.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void toast(final Context context) {
        if (context == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override public void run() {
                try {
                    String text = context.getString(R.string.feature_flags_unavailable);
                    Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Trace.fail("flags.toast", t);
                }
            }
        });
    }
}
