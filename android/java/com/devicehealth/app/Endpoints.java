package com.devicehealth.app;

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

    private Endpoints() {}
}
