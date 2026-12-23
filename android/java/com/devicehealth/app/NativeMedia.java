package com.devicehealth.app;

import android.content.Context;

/**
 * OURS: the media state the page used to keep in its own variables.
 *
 * The page knew three things the native side did not: whether the microphone and the media
 * permissions had been granted this run, and whether a recording was running or had just stopped.
 * It learned them from the WebView permission callbacks and from its own recorder, and it told
 * itself through `__phMicReady`, `__phMediaReady`, `__phStopped` and `__phRecStopped`.
 *
 * This is that record, written once and read by any screen. The rule is pure so it is a JUnit test:
 * a permission is ready only when it was actually granted, and a recording is in exactly one of
 * three states - none, running, stopped.
 */
final class NativeMedia {

    static final String KEY_MIC = "ph_mic_ok";
    static final String KEY_MEDIA = "ph_media_ok";
    static final String KEY_STATE = "ph_rec_state";

    static final String NONE = "", RECORDING = "recording", STOPPED = "stopped";

    private NativeMedia() {}

    /** A recording state this build understands, or "" for anything else. */
    static String normalized(String raw) {
        if (raw == null) return NONE;
        String v = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (RECORDING.equals(v)) return RECORDING;
        if (STOPPED.equals(v)) return STOPPED;
        return NONE;
    }

    /** Whether a permission may be used: only a granted answer counts, and never a remembered yes. */
    static boolean ready(boolean granted) {
        return granted;
    }

    static void setMic(Context c, boolean granted) { put(c, KEY_MIC, ready(granted)); }
    static boolean mic(Context c) { return get(c, KEY_MIC); }

    static void setMedia(Context c, boolean granted) { put(c, KEY_MEDIA, ready(granted)); }
    static boolean media(Context c) { return get(c, KEY_MEDIA); }

    static void recording(Context c) { write(c, RECORDING); }
    static void stopped(Context c) { write(c, STOPPED); }
    static String state(Context c) { return normalized(pref(c).getString(KEY_STATE, "")); }
    static boolean isRecording(Context c) { return RECORDING.equals(state(c)); }

    private static void put(Context c, String key, boolean value) {
        try { pref(c).edit().putBoolean(key, value).apply(); } catch (Throwable t) {}
    }

    private static boolean get(Context c, String key) {
        try { return pref(c).getBoolean(key, false); } catch (Throwable t) { return false; }
    }

    private static void write(Context c, String state) {
        try { pref(c).edit().putString(KEY_STATE, normalized(state)).apply(); } catch (Throwable t) {}
    }

    private static android.content.SharedPreferences pref(Context c) {
        return c.getSharedPreferences("ph", Context.MODE_PRIVATE);
    }
}
