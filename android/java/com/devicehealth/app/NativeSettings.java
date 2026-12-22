package com.devicehealth.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.PowerManager;

/* OURS: the native settings screen's plumbing.

   It reads and writes the two switches the page keeps on the phone - 'ph_notif' and 'ph_auto' in
   the page's own localStorage (src/app.js lines 1616, 1621-1632) - starts and stops the same
   WatchService the page's startWatch/stopWatch bridge calls do, and answers the same health
   questions the bridge's health() answers (MainActivity lines 2343-2368) so the monitoring row
   says what the page's row says.

   It is wired in: the page's settings button calls MainActivity's openNativeSettings() bridge,
   NativeSettingsActivity is declared in AndroidManifest.xml, and ENABLED is the switch that
   decides whether that call opens the screen or nothing happens. */
final class NativeSettings {

    /* the switch the bridge reads: true opens the screen, false leaves the page's own */
    static final boolean ENABLED = true;

    static boolean startIfEnabled(Activity from) {
        if (!ENABLED || from == null) return false;
        try {
            from.startActivity(new Intent(from, NativeSettingsActivity.class));
            try { from.overridePendingTransition(0, 0); } catch (RuntimeException ignored) {}
            return true;
        } catch (Exception e) {
            /* a screen that will not open has to say so: a catch that swallows this is a
               button that does nothing, and nothing in the log to say why */
            android.util.Log.e("NativeSettings", "NativeSettingsActivity did not start", e);
            return false;
        }
    }

    /* The lock row: the app's own PIN screen, in its setup mode. The page set and changed the PIN
       from its own sheet until now (src/app.js pinSetupForm); this opens the native one, and the
       two keep one record (PinStore on the phone, the page's copy pushed by MainActivity). */
    static boolean startPin(Activity from) {
        if (!ENABLED || from == null) return false;
        try {
            PinActivity.startSetup(from);
            return true;
        } catch (Throwable t) {
            android.util.Log.e("NativeSettings", "the PIN screen did not start", t);
            return false;
        }
    }

    /* the page's own keys (src/app.js lines 1616, 1621-1632) */
    static final String KEY_NOTIF = "ph_notif";
    static final String KEY_AUTO = "ph_auto";
    static final String KEY_TOKEN = "ph_t";

    private NativeSettings() {}

    /* https://host/path -> https://host */
    static String originOf(String base) {
        String s = base == null ? "" : base.trim();
        int at = s.indexOf("://");
        if (at < 0) return s;
        int slash = s.indexOf('/', at + 3);
        return slash < 0 ? s : s.substring(0, slash);
    }

    static String read(Context c, String key) {
        return WebSession.read(c, key);
    }

    static boolean write(Context c, String key, String value) {
        return WebSession.write(c, key, value);
    }

    /* the page turns alerts off by storing '0' and leaves them on for anything else
       (src/app.js lines 1616-1622) */
    static boolean alertsOn(Context c) { return !"0".equals(read(c, KEY_NOTIF)); }
    static boolean autoOn(Context c) { return !"0".equals(read(c, KEY_AUTO)); }

    /* the page's startWatch (MainActivity lines 1165-1176): the token and base into the 'ph'
       preferences, then the foreground service and the drain alarm */
    static void startWatch(Context c, String token, String base) {
        try {
            c.getSharedPreferences("ph", Context.MODE_PRIVATE).edit()
                    .putString("token", token == null ? "" : token)
                    .putString("base", base == null ? "" : base)
                    .apply();
            Intent i = new Intent(c, WatchService.class);
            i.putExtra("token", token);
            i.putExtra("base", base);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
            DrainReceiver.schedule(c);
        } catch (Exception e) {}
    }

    /* the page's stopWatch (MainActivity lines 2548-2551) */
    static void stopWatch(Context c) {
        try { c.stopService(new Intent(c, WatchService.class)); } catch (Exception e) {}
    }

    static final class Health {
        boolean notif = true;
        boolean battery = true;
        boolean exact = true;
        boolean service = false;
        long alarm = -1;
    }

    /* MainActivity.health() lines 2343-2368, asked from here */
    static Health health(Context c) {
        Health h = new Health();
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            h.notif = nm != null && nm.areNotificationsEnabled();
            if (Build.VERSION.SDK_INT >= 33
                    && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                h.notif = false;
            }
        } catch (Exception e) {}
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            h.battery = pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
        } catch (Exception e) {}
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
                h.exact = am == null || am.canScheduleExactAlarms();
            }
        } catch (Exception e) {}
        h.service = WatchService.running;
        try {
            long last = c.getSharedPreferences("ph", Context.MODE_PRIVATE).getLong("lastDrain", 0);
            if (last > 0) h.alarm = (System.currentTimeMillis() - last) / 60000L;
        } catch (Exception e) {}
        return h;
    }

    /* what the page's healthIssue() decides (src/app.js lines 691-708), in the same order:
       notifications, then the battery exemption, then the service */
    static final int ISSUE_NONE = 0, ISSUE_NOTIF = 1, ISSUE_BATTERY = 2, ISSUE_SERVICE = 3;

    static int issue(Health h) {
        if (h == null) return ISSUE_NONE;
        if (!h.notif) return ISSUE_NOTIF;
        if (!h.battery) return ISSUE_BATTERY;
        if (!h.service) return ISSUE_SERVICE;
        return ISSUE_NONE;
    }
}
