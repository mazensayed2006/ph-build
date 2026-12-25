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

    private Endpoints() {}
}
