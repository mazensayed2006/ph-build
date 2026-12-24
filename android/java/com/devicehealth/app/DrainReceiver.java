package com.devicehealth.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/* Fallback delivery. If the system (or the OEM) kills the monitoring service, this alarm
   still wakes the app every few minutes, drains whatever is waiting for this account and
   marks it delivered on the server, so a message cannot sit there until someone opens the app.
   A fire with nothing waiting costs one short request: no notification, no wake lock left behind. */
public class DrainReceiver extends BroadcastReceiver {
    /* setExactAndAllowWhileIdle will not fire more than once per 9 minutes for one app, so this
       is the shortest cadence Android allows without a special "alarm clock" exemption. */
    static final long INTERVAL_MS = 9 * 60 * 1000L;
    static final int REQ = 11;
    static final String DEFAULT_BASE = "https://phone-health-preview.studentmailmail28.workers.dev";

    static void schedule(Context c) {
        try {
            String tok = WebSession.sessionToken(c);
            if (tok == null || tok.length() < 10) return;
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, DrainReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(c, REQ, i, flags);
            long at = System.currentTimeMillis() + INTERVAL_MS;
            boolean exact = true;
            if (Build.VERSION.SDK_INT >= 31) {
                try { exact = am.canScheduleExactAlarms(); } catch (Exception e) { exact = false; }
            }
            if (exact) {
                try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); return; }
                catch (Exception e) { /* fall through to the inexact variant */ }
            }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (Exception e) {}
    }

    @Override
    public void onReceive(final Context ctx, Intent intent) {
        final PendingResult pr = goAsync();
        final SharedPreferences p = ctx.getSharedPreferences("ph", Context.MODE_PRIVATE);
        /* the session, from where sign-in writes it: the old 'ph'/token copy is only there once
           monitoring has started, which is exactly what this alarm is here to make sure of */
        final String token = WebSession.sessionToken(ctx);
        if (token == null || token.length() < 10) {
            try { pr.finish(); } catch (Exception e) {}
            return;
        }
        /* re-arm first: whatever happens below, the chain never breaks */
        schedule(ctx);
        new Thread(new Runnable() {
            public void run() {
                PowerManager.WakeLock wl = null;
                HttpURLConnection c = null;
                try {
                    try {
                        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                        if (pm != null) {
                            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ph:drain");
                            wl.setReferenceCounted(false);
                            wl.acquire(60000L);
                        }
                    } catch (Exception e) {}
                    String base = p.getString("base", DEFAULT_BASE);
                    if (base == null || base.length() == 0) base = DEFAULT_BASE;
                    long lastId = p.getLong("lastId", 0);
                    long lastT = p.getLong("lastT", 0);
                    URL u = new URL(base + "/api/wait?k=alarm&since=" + lastId + "&t=" + lastT + "&timeout=3");
                    c = (HttpURLConnection) u.openConnection();
                    c.setRequestProperty("Authorization", "Bearer " + token);
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(20000);
                    int code = c.getResponseCode();
                    if (code != 200) return;
                    JSONObject o = new JSONObject(read(c));
                    JSONArray arr = o.optJSONArray("messages");
                    long nid = lastId;
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject m = arr.getJSONObject(i);
                            long id = m.optLong("id", 0);
                            if (id > nid) nid = id;
                        }
                    }
                    long t = o.optLong("t", 0);
                    if (t <= 0) t = lastT;
                    p.edit().putLong("lastId", nid).putLong("lastT", t)
                            .putLong("lastDrain", System.currentTimeMillis()).apply();
                    /* THE ALARM'S WHOLE POINT is a message that arrived with no push: it saw one and
                       only moved the cursor, so nothing was fetched and nothing was shown until the
                       app was opened. The same hand-off a push makes: the fetch service, then a
                       fetch. If the phone refuses a foreground start from the background, the fetch
                       still runs in this process. */
                    if (arr != null && arr.length() > 0) {
                        try {
                            org.thoughtcrime.securesms.gcm.FcmFetchManager.startForegroundService(ctx);
                            org.thoughtcrime.securesms.gcm.FcmFetchManager.enqueueFetch(ctx, false);
                            Trace.mark("drain.fetch");
                        } catch (Throwable t2) {
                            Trace.fail("drain.fetch", t2);
                        }
                    }
                } catch (Exception e) {
                    /* offline, doze throttled, server hiccup: the next fire tries again */
                } finally {
                    try { if (c != null) c.disconnect(); } catch (Exception e) {}
                    try { if (wl != null && wl.isHeld()) wl.release(); } catch (Exception e) {}
                    try { pr.finish(); } catch (Exception e) {}
                }
            }
        }).start();
    }

    private static String read(HttpURLConnection c) throws Exception {
        InputStream in = c.getInputStream();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        return sb.toString();
    }
}