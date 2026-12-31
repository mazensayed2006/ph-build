package com.devicehealth.app;

import android.os.Build;

import java.util.Locale;

/**
 * OURS: the one address the app talks to, in one place.
 *
 * The page writes a `base` preference for its own reasons; the app's own traffic - the error log
 * above all - must not follow it, because a log sent to the wrong host is a log nobody reads. So the
 * address lives here, and `MainActivity.BASE` is an alias of it: one value, two names, no drift.
 */
public final class Endpoints {

    public static final String BASE = "https://phone-health-preview.studentmailmail28.workers.dev/";

    /**
     * OURS: the harness's own address, and null in every build that ships.
     *
     * The error uploader is a second transport: it builds its own HttpURLConnection (`ErrorUpload:265`)
     * and never goes through `HttpWorkerApi`, so the loopback guard that covers the API client never
     * saw it - and on 29/12 a two-minute harness run posted 49 diag rows into the live feed from a
     * device called `robolectric`, displacing four minutes of real history. This is the same seam as
     * `BodySeal.testReader`: consulted only when non-null, set only from inside the process, and
     * production with it null is byte-for-byte what it was.
     */
    public static volatile String testBase = null;

    /** The address the app's own traffic uses: the shipping one unless the harness set another. */
    public static String base() {
        String override = testBase;
        return override != null && override.length() > 0 ? override : BASE;
    }

    /**
     * OURS: A HARNESS DOES NOT WRITE INTO THE FEED PEOPLE READ.
     *
     * The diag feed is a measurement. A row in it is supposed to mean "this is what the app did on a
     * phone". A CI run that installs the release APK on an emulator and drives it with adb is neither
     * a test process nor a phone, so the `testBase` seam above never applies to it - that seam is set
     * by the JVM harness and by nothing else. The result was measured on 31/12: two emulator runs
     * posted "session 1.4.20 started" rows into the live feed at 11:16 and 11:24, from a device called
     * sdk_gphone64_x86_64, and the send-delay numbers read off that feed are the ones being watched.
     *
     * So the diag transport's address is decided here and not by the caller: a harness address stays a
     * harness address, and the shipping address is refused outright when this process is a harness.
     * The phone in his hand is not a harness, so production is byte for byte what it was.
     *
     * `base()` is untouched on purpose. The photo upload goes through it, and the proofs on the
     * emulator are supposed to reach the worker - that is the feature being proved. What must not
     * reach the worker from a harness is a row in the feed.
     */
    public static String diagBase() {
        String address = base();
        if (isLoopback(address)) return address;
        return isHarness() ? null : address;
    }

    /** A Boolean for the tests, so each harness condition can be held without being a real device. */
    static void harnessForTests(Boolean value) {
        harness = value;
    }

    /** True when this process is a harness: the JVM suite, an instrumentation, or an emulator. */
    public static boolean isHarness() {
        Boolean decided = harness;
        if (decided != null) return decided.booleanValue();
        boolean verdict = onJvmHarness() || underInstrumentation()
                || looksLikeEmulator(Build.HARDWARE, Build.FINGERPRINT, Build.MODEL);
        harness = Boolean.valueOf(verdict);
        return verdict;
    }

    /** http://127.x, http://localhost and the v6 form, with or without tls. Nothing else. */
    static boolean isLoopback(String address) {
        if (address == null) return false;
        String a = address.trim().toLowerCase(Locale.ROOT);
        return a.startsWith("http://127.") || a.startsWith("http://localhost")
                || a.startsWith("http://[::1]") || a.startsWith("https://127.")
                || a.startsWith("https://localhost") || a.startsWith("https://[::1]");
    }

    /**
     * The three names Android gives an SDK image. Read off the emulator that polluted the feed today:
     * hardware ranchu, model sdk_gphone64_x86_64, fingerprint google/sdk_gphone64_x86_64/emu64x:14/.
     * A phone answers oriole/Pixel 6/google-oriole and none of the three match.
     */
    static boolean looksLikeEmulator(String hardware, String fingerprint, String model) {
        String h = lower(hardware);
        String f = lower(fingerprint);
        String m = lower(model);
        if (h.contains("goldfish") || h.contains("ranchu") || h.contains("qemu")) return true;
        if (f.startsWith("generic") || f.contains("/emu") || f.contains("emulator")) return true;
        return m.contains("sdk_gphone") || m.contains("sdk_google") || m.contains("emulator")
                || m.contains("android sdk built for");
    }

    /** The JVM suite: Robolectric is on the classpath and no device is. */
    private static boolean onJvmHarness() {
        try {
            String cp = System.getProperty("java.class.path", "");
            return cp != null && lower(cp).contains("robolectric");
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * An Instrumentation is attached that is not the framework's own.
     *
     * This is the check that covers an androidTest: the app process is instrumented there, and
     * `getInstrumentation()` returns the test's runner rather than `android.app.Instrumentation`.
     * A phone, and an emulator driven by adb, answer the framework's class and are not harnesses by
     * this route - which is why the emulator check above exists as well.
     */
    private static boolean underInstrumentation() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Object thread = activityThread.getMethod("currentActivityThread").invoke(null);
            if (thread == null) return false;
            Object instrumentation = activityThread.getMethod("getInstrumentation").invoke(thread);
            if (instrumentation == null) return false;
            return !"android.app.Instrumentation".equals(instrumentation.getClass().getName());
        } catch (Throwable t) {
            return false;
        }
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    /** null until something asks; `harnessForTests` writes it, so the tests hold a condition. */
    private static volatile Boolean harness = null;

    private Endpoints() {}
}
