package com.devicehealth.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/* OURS: signing out of this phone, in one place.

   Two things made the old sign-out (NativeDashSections.signOut) leave a phone that could not sign in
   again as anybody else:

   - it cleared the page's two keys and nothing else. The session copy the watch service reads
     ('ph' / 'token'), the chat's PIN record (PinStore, 'ph' / 'ph_pin_local') and the store's account
     row (the aci, the pni, the bridge password) all stayed behind, so the next account's first open
     compared the store against the link, found a different account, and closed the chat on "store"
     with no way out of it;
   - it ignored what the worker answered to api/logout, so a call that failed left the token alive on
     the server while the phone said it was signed out.

   So: tell the server, then wipe the phone, and report the server's answer instead of swallowing it.
   The wipe happens either way - a phone that cannot be signed out because the network is down is a
   phone somebody else can open. See NativeProfile, PinStore and BridgeWipe for the three stores it
   clears. */
final class NativeSignOut {

    private NativeSignOut() {}

    /**
     * Null when the worker was told the session is over, otherwise the reason it was not - the
     * screen says it out loud. An empty string is "nothing came back at all".
     *
     * Runs on a worker thread: it makes one HTTP call.
     */
    static String now(Context c) {
        if (c == null) return null;
        final Context app = c.getApplicationContext();

        String why = null;
        String token = NativeProfile.token(app);
        if (token != null && token.length() > 0) {
            NativeProfile.Result r = NativeProfile.logout(token);
            if (r == null || r.kind == NativeProfile.OFFLINE) {
                /* nothing came back: the session may still be open on the server */
                why = "";
            } else if (r.kind == NativeProfile.FAILED) {
                why = r.message == null ? "" : r.message;
            }
            /* AUTH is the answer that needs no sentence: the server had already dropped it */
        }

        /* the monitoring service and its two alarms run on the session that is going away */
        try { app.stopService(new Intent(app, WatchService.class)); } catch (Throwable ignored) {}
        cancel(app, WatchdogReceiver.class, 9);
        cancel(app, DrainReceiver.class, DrainReceiver.REQ);

        wipeLocal(app);
        return why;
    }

    /** Everything this phone keeps about the account, gone. Safe to call twice. */
    static void wipeLocal(Context c) {
        if (c == null) return;
        final Context app = c.getApplicationContext();
        /* OURS: the identity is not the session.
           The blob holding this phone's key pair - and the 24 words inside it - used to live in 'ph',
           so this clear took it, and the next sign-in made a different key: every message and file
           sealed before the sign-out stopped opening. It has its own file now, and this moves it
           there before anything is cleared. A phone that has no identity keeps having none. */
        try { IdentityKey.keep(app); } catch (Throwable ignored) {}
        /* 'ph' holds the session copy the watch service reads, the PIN record (PinStore), the sealed
           bridge password (StoreAccount.COPY_KEY), the notification permission flag and the shade's
           one line; 'ph_web' is the page's own key copy (WebSession). Both go. */
        try { app.getSharedPreferences("ph", Context.MODE_PRIVATE).edit().clear().commit(); } catch (Throwable ignored) {}
        try { app.getSharedPreferences("ph_web", Context.MODE_PRIVATE).edit().clear().commit(); } catch (Throwable ignored) {}
        try { PinStore.clear(app); } catch (Throwable ignored) {}
        /* the store: the account row the transport authenticates with, and what the seeder compares
           against the link */
        try { org.thoughtcrime.securesms.bridge.BridgeWipe.forgetAccount(app); } catch (Throwable ignored) {}
        /* OURS, 2026-12-28: the perf numbers are this account's run, not the next one's. They are
           timings only, and they sit in files/ like trace.txt does, but a file that outlives a
           sign-out is uploaded under whichever bearer signs in next - so it goes here, with the rest
           of the account. One line, and the file is rewritten by the next run. */
        try { new java.io.File(app.getFilesDir(), "perf.txt").delete(); } catch (Throwable ignored) {}
    }

    private static void cancel(Context c, Class<?> receiver, int requestCode) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, receiver);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (android.os.Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(c, requestCode, i, flags);
            if (pi != null) am.cancel(pi);
        } catch (Throwable ignored) {}
    }
}
