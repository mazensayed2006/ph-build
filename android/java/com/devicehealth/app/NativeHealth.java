package com.devicehealth.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Locale;

/* OURS: the readings behind the native health screen (NativeHealthActivity).

   Every number here is read from the phone, from the same places the page's bridge already reads
   (MainActivity's deviceInfo(): BatteryManager, ActivityManager.MemoryInfo, StatFs,
   ConnectivityManager, SystemClock.elapsedRealtime), plus the two the bridge never had a real
   source for and the page filled with made-up numbers:

     - the processor load (the page invents it with pseudo(4), src/app.js line 1220): read from
       /proc/stat over two samples;
     - the discharge time left (the page invents it with pseudo(8), line 1301): estimated from
       BatteryManager's charge counter and current draw, and left out when the phone will not say.

   Nothing is invented. When the phone refuses a value the field stays -1 and the screen leaves
   that line out instead of printing a number that means nothing.

   It is NOT wired in: NativeHealth.ENABLED is false, the activity is not in AndroidManifest.xml
   and nothing navigates to it. See android/NATIVE-HEALTH.md. */
final class NativeHealth {

    /* the screen is off until someone wires it in */
    static final boolean ENABLED = false;

    /* The five taps on the battery card open the chat in the page (src/app.js line 1310,
       openHidden). The native chat host is a separate piece of work; until it exists this hook is
       the place the taps would go, and it is off. */
    static final boolean HIDDEN_ENTRY = false;

    static void startIfEnabled(Activity from) {
        if (!ENABLED || from == null) return;
        try {
            from.startActivity(new Intent(from, NativeHealthActivity.class));
        } catch (Exception e) {
            /* a screen that will not open has to say so: a catch that swallows this is a
               button that does nothing, and nothing in the log to say why */
            android.util.Log.e("NativeHealth", "NativeHealthActivity did not start", e);
        }
    }

    /* the prefs the shade's one line is read from (HealthLine.summary) */
    private static final String PREFS = "ph";
    private static final String KEY_BATT = "hl_batt";
    private static final String KEY_TEMP = "hl_temp";
    private static final String KEY_STATUS = "hl_status";

    static final int NET_NONE = 0;
    static final int NET_WIFI = 1;
    static final int NET_CELL = 2;

    private NativeHealth() {}

    static final class Reading {
        int batteryPct = -1;            /* 0..100, -1 when the phone will not say */
        boolean charging;
        double tempC = -1;              /* battery temperature, the only one an app can read */
        long dischargeLeftMs = -1;      /* while on battery, when the phone reports current */

        int storagePct = -1;
        long storageTotalGb = -1;

        double memTotalGb = -1;
        double memUsedGb = -1;

        int cores = -1;
        int cpuLoadPct = -1;            /* -1 when /proc/stat cannot be read */

        int net = NET_NONE;
        int downKbps = -1;              /* the phone's own estimate, -1 when unknown */

        long uptimeMs = -1;
    }

    /* One pass over every source. It sleeps 200ms in the middle for the CPU sample, so call it
       off the main thread (NativeHealthActivity does). */
    static Reading read(Context context) {
        Reading r = new Reading();
        Context c = context.getApplicationContext();

        readBattery(c, r);
        readStorage(r);
        readMemory(c, r);
        r.cores = Runtime.getRuntime().availableProcessors();
        r.cpuLoadPct = cpuLoadPct();
        readNetwork(c, r);
        r.uptimeMs = SystemClock.elapsedRealtime();
        return r;
    }

    /* ---------- battery ---------- */

    private static void readBattery(Context c, Reading r) {
        try {
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) r.batteryPct = Math.round(level * 100f / scale);
                int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                r.charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL;
                int t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                if (t > 0) r.tempC = Math.round(t / 10.0 * 10) / 10.0;
            }
        } catch (Throwable ignored) {
        }

        BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
        if (bm == null) return;
        try {
            if (!r.charging) {
                /* charge counter in µAh over current draw in µA: hours left. Both are -1
                   (Integer.MIN_VALUE) or 0 on phones that do not publish them. */
                int counter = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                int current = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (counter > 0 && current != 0 && current != Integer.MIN_VALUE) {
                    double hours = counter / (double) Math.abs(current);
                    if (hours > 0 && hours < 24 * 7) r.dischargeLeftMs = Math.round(hours * 3600000d);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /* ---------- storage ---------- */

    private static void readStorage(Reading r) {
        try {
            StatFs st = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            long total = st.getBlockCountLong() * st.getBlockSizeLong();
            long avail = st.getAvailableBlocksLong() * st.getBlockSizeLong();
            if (total > 0) {
                r.storagePct = Math.round((total - avail) * 100f / total);
                r.storageTotalGb = Math.round(total / 1073741824.0);
            }
        } catch (Throwable ignored) {
        }
    }

    /* ---------- memory ---------- */

    private static void readMemory(Context c, Reading r) {
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return;
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            double total = Math.round(mi.totalMem / 1073741824.0 * 10) / 10.0;
            double avail = Math.round(mi.availMem / 1073741824.0 * 10) / 10.0;
            if (total > 0) {
                r.memTotalGb = total;
                r.memUsedGb = Math.round((total - avail) * 10) / 10.0;
            }
        } catch (Throwable ignored) {
        }
    }

    /* ---------- processor load ---------- */

    /* /proc/stat's first line is the whole machine: user nice system idle iowait irq softirq steal.
       Two samples 200ms apart give the busy share of the difference. Some builds hide the file
       (and SELinux refuses it on a few), which is why this can return -1. */
    private static int cpuLoadPct() {
        long[] a = cpuTimes();
        if (a == null) return -1;
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        }
        long[] b = cpuTimes();
        if (b == null) return -1;
        long dTotal = b[0] - a[0];
        long dIdle = b[1] - a[1];
        if (dTotal <= 0) return -1;
        int pct = Math.round((dTotal - dIdle) * 100f / dTotal);
        return Math.max(0, Math.min(100, pct));
    }

    /* {total jiffies, idle+iowait jiffies}, or null */
    private static long[] cpuTimes() {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(new FileInputStream("/proc/stat")));
            String line = reader.readLine();
            if (line == null || !line.startsWith("cpu ")) return null;
            String[] fields = line.trim().split("\\s+");
            long total = 0;
            long idle = 0;
            for (int i = 1; i < fields.length; i++) {
                long v = Long.parseLong(fields[i]);
                total += v;
                if (i == 4 || i == 5) idle += v;
            }
            return new long[]{total, idle};
        } catch (Throwable t) {
            return null;
        } finally {
            if (reader != null) try { reader.close(); } catch (Throwable ignored) {}
        }
    }

    /* ---------- network ---------- */

    private static void readNetwork(Context c, Reading r) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            Network n = cm.getActiveNetwork();
            NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            if (nc == null) return;
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) r.net = NET_WIFI;
            else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) r.net = NET_CELL;
            else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) r.net = NET_WIFI;
            else return;
            int kbps = nc.getLinkDownstreamBandwidthKbps();
            if (kbps > 0) r.downKbps = kbps;
        } catch (Throwable ignored) {
        }
    }

    /* ---------- the shade's one line ---------- */

    /* The page writes this on every paint so the notification cannot say something the screen
       does not (saveHealthLine, MainActivity line 1116). Same keys, same three values, same
       wording rules: the numbers cross over, the words stay in resources (HealthLine.summary). */
    static void publishShadeLine(Context context, Reading r) {
        if (r == null || r.batteryPct < 0) return;
        try {
            String status = r.batteryPct > 60 ? "excellent" : r.batteryPct > 30 ? "good" : "low";
            SharedPreferences.Editor e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
            e.putInt(KEY_BATT, Math.max(0, Math.min(100, r.batteryPct)));
            if (r.tempC > 0) e.putString(KEY_TEMP, String.format(Locale.US, "%.1f", r.tempC));
            e.putString(KEY_STATUS, status);
            e.apply();
        } catch (Throwable ignored) {
        }
    }

    /* The cheap half of the same write, for the one place that is awake with the screen closed:
       WatchService builds the message notification with HealthLine.summary(), and calls this just
       before it, so the line is re-read from the phone instead of being whatever the screen last
       saw. Battery and temperature only - one sticky ACTION_BATTERY_CHANGED read, no /proc, no
       sleep, no I/O - and it swallows everything: a throw here would be a repeating crash in a
       foreground service. */
    static void refreshShadeLine(Context context) {
        try {
            Context c = context.getApplicationContext();
            Reading r = new Reading();
            readBattery(c, r);
            publishShadeLine(c, r);
        } catch (Throwable ignored) {
        }
    }

    /* ---------- optimise ---------- */

    /* The page's "Device optimised · 1.2 GB of cache freed" is a fixed string with a made-up
       number (src/app.js line 1610). This clears what the app is actually allowed to clear - its
       own cache - and returns the bytes it freed, so the screen can say the real amount, or say
       that nothing changed when there was nothing to clear. */
    static long clearOwnCache(Context context) {
        long freed = 0;
        try {
            freed = deleteInside(context.getCacheDir());
            File[] outside = context.getExternalCacheDirs();
            if (outside != null) for (File dir : outside) freed += deleteInside(dir);
        } catch (Throwable ignored) {
        }
        return freed;
    }

    private static long deleteInside(File dir) {
        if (dir == null || !dir.isDirectory()) return 0;
        long freed = 0;
        File[] kids = dir.listFiles();
        if (kids == null) return 0;
        for (File f : kids) {
            if (f.isDirectory()) {
                freed += deleteInside(f);
                f.delete();
            } else {
                long size = f.length();
                if (f.delete()) freed += size;
            }
        }
        return freed;
    }
}
