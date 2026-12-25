package com.devicehealth.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * OURS: one record for the theme, so the page and the native screens cannot disagree.
 *
 * The page has always had its own switch (`data-theme` on the document). The native screens never
 * had one: each read the system's night mode where it stood (`ScanActivity`, `NativeProfileActivity`),
 * which is right until somebody chooses a theme by hand and the two halves of the app drift.
 *
 * So the record is a preference, `ph_theme`, and it has three values:
 *
 *   ""       nothing chosen - the system decides, which is exactly how this app looked before this
 *            file existed, so a fresh install changes nothing
 *   "dark"   chosen dark
 *   "light"  chosen light
 *
 * Anything else in the preference is treated as "". A screen asks `dark(stored, systemDark)` and
 * gets the same answer the page's `data-theme` would give it.
 *
 * The rule itself is pure, so it is a JUnit test; the Android parts are three lines each.
 */
final class NativeTheme {

    static final String KEY = "ph_theme";
    static final String DARK = "dark";
    static final String LIGHT = "light";

    private NativeTheme() {}

    /** The preference's value as one of "", "dark", "light". Never throws, never guesses. */
    static String stored(String raw) {
        if (raw == null) return "";
        String v = raw.trim().toLowerCase(Locale.ROOT);
        if (DARK.equals(v)) return DARK;
        if (LIGHT.equals(v)) return LIGHT;
        return "";
    }

    /** Whether a screen draws dark: the chosen theme if there is one, the system's answer if not. */
    static boolean dark(String storedMode, boolean systemDark) {
        String m = stored(storedMode);
        if (DARK.equals(m)) return true;
        if (LIGHT.equals(m)) return false;
        return systemDark;
    }

    static String read(Context c) {
        try {
            return stored(pref(c).getString(KEY, ""));
        } catch (Throwable t) {
            return "";
        }
    }

    static void write(Context c, String mode) {
        try {
            pref(c).edit().putString(KEY, stored(mode)).apply();
        } catch (Throwable t) {
            /* a theme that could not be saved is the system's, not a crash */
        }
    }

    /**
     * At app start, and before a screen is built: hand a chosen theme to AppCompat, which is what
     * makes the app's own screens (and any screen built later) draw in it. With nothing chosen this
     * does nothing at all, so the app keeps following the phone.
     */
    static void applyStored(Context c) {
        String m = read(c);
        if (m.length() == 0) return;
        try {
            androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(DARK.equals(m)
                    ? androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
                    : androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO);
        } catch (Throwable t) {
            /* the theme is a preference, not a requirement: a failure here leaves the system's */
        }
    }

    private static SharedPreferences pref(Context c) {
        return c.getSharedPreferences("ph", Context.MODE_PRIVATE);
    }
}
