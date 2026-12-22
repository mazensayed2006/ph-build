package com.devicehealth.app;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.FileReader;

/* OURS: the numbers the device-care screen shows.

   The web screen prints values it made up when the bridge has not answered (src/app.js:1215-1226:
   battery 74 + random*18, storage 58 + random*20, temperature 33.2 + random*2.4, and so on). This
   class reads the phone instead, one field per row of that screen:

     battery level, charging, time left    BatteryManager
     storage used / total                  StatFs on the data partition
     memory used / total / free            ActivityManager.MemoryInfo
     cores, load                           Runtime + /proc/stat
     temperature                           BatteryManager.EXTRA_TEMPERATURE
     network type, link speed              ConnectivityManager + WifiManager
     uptime                                SystemClock.elapsedRealtime
     security                              KeyguardManager.isDeviceSecure

   Anything the phone refuses to answer stays -1 / "" and the screen shows a dash. Nothing is
   invented, and nothing here writes a preference. */
final class ScanMetrics {

    int batteryPct = -1;
    boolean charging = false;
    long batteryLeftMs = -1;      /* how long the phone says is left, -1 when it will not say */
    float tempC = -1f;

    long memUsed = 0;
    long memTotal = 0;
    long memFree = 0;

    long stoUsed = 0;
    long stoTotal = 0;

    int cores = 1;
    int cpuPct = -1;
    long uptimeMs = -1;

    String net = "";              /* WIFI / CELLULAR / ETHERNET / "" offline */
    int netMbps = -1;             /* the link's own speed, -1 when the phone will not say */

    int secure = -1;              /* 1 the phone has a lock, 0 it does not, -1 unknown */

    static ScanMetrics read(Context c) {
        ScanMetrics m = new ScanMetrics();

        try {
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) m.batteryPct = Math.round(level * 100f / scale);
                int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                m.charging = st == BatteryManager.BATTERY_STATUS_CHARGING
                        || st == BatteryManager.BATTERY_STATUS_FULL;
                int t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                if (t > 0) m.tempC = t / 10f;
            }
        } catch (Throwable t) {}

        /* the time the system itself estimates is left, when it estimates one */
        try {
            BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            if (bm != null) {
                long us = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                if (us <= 0) m.batteryLeftMs = -1;
            }
        } catch (Throwable t) {}

        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                m.memTotal = mi.totalMem;
                m.memFree = mi.availMem;
                m.memUsed = mi.totalMem - mi.availMem;
            }
        } catch (Throwable t) {}

        try {
            StatFs fs = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            long block = Build.VERSION.SDK_INT >= 18 ? fs.getBlockSizeLong() : fs.getBlockSize();
            long total = Build.VERSION.SDK_INT >= 18 ? fs.getBlockCountLong() : fs.getBlockCount();
            long free = Build.VERSION.SDK_INT >= 18 ? fs.getAvailableBlocksLong() : fs.getAvailableBlocks();
            m.stoTotal = total * block;
            m.stoUsed = (total - free) * block;
        } catch (Throwable t) {}

        try {
            m.cores = Runtime.getRuntime().availableProcessors();
        } catch (Throwable t) {}
        try {
            m.uptimeMs = SystemClock.elapsedRealtime();
        } catch (Throwable t) {}

        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            if (ni != null && ni.isConnected()) {
                int type = ni.getType();
                if (type == ConnectivityManager.TYPE_WIFI) m.net = "WIFI";
                else if (type == ConnectivityManager.TYPE_MOBILE) m.net = "CELLULAR";
                else if (type == ConnectivityManager.TYPE_ETHERNET) m.net = "ETHERNET";
                else m.net = "OTHER";
            }
        } catch (Throwable t) {}

        if ("WIFI".equals(m.net)) {
            try {
                WifiManager wm = (WifiManager) c.getApplicationContext()
                        .getSystemService(Context.WIFI_SERVICE);
                if (wm != null && wm.getConnectionInfo() != null) {
                    int ls = wm.getConnectionInfo().getLinkSpeed();
                    if (ls > 0) m.netMbps = ls;
                }
            } catch (Throwable t) {}
        }

        try {
            KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null) m.secure = km.isDeviceSecure() ? 1 : 0;
        } catch (Throwable t) {}

        return m;
    }

    /* ---- the percentages the bars and the big card use ---- */
    int storagePct() {
        return stoTotal <= 0 ? -1 : (int) Math.round(stoUsed * 100.0 / stoTotal);
    }

    int memoryPct() {
        return memTotal <= 0 ? -1 : (int) Math.round(memUsed * 100.0 / memTotal);
    }

    /* "Good" while nothing is out of range: a battery under 20% and not charging, memory over 90%,
       storage over 90% or a battery temperature over 40C are the four the app already watched */
    boolean good() {
        if (batteryPct >= 0 && batteryPct <= 20 && !charging) return false;
        if (memoryPct() >= 90) return false;
        if (storagePct() >= 90) return false;
        if (tempC >= 40f) return false;
        return true;
    }

    /* the CPU load, sampled over ~180ms; -1 when /proc/stat is not readable */
    static int cpuPct() {
        try {
            long[] a = cpuSample();
            Thread.sleep(180);
            long[] b = cpuSample();
            if (a == null || b == null) return -1;
            long idle = b[3] - a[3];
            long total = 0;
            for (int i = 0; i < b.length; i++) total += b[i] - a[i];
            if (total <= 0) return -1;
            return (int) Math.round((total - idle) * 100.0 / total);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static long[] cpuSample() {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader("/proc/stat"));
            String line = r.readLine();
            if (line == null || !line.startsWith("cpu")) return null;
            String[] f = line.trim().split("\\s+");
            long[] out = new long[f.length - 1];
            for (int i = 1; i < f.length; i++) out[i - 1] = Long.parseLong(f[i]);
            return out;
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (r != null) r.close(); } catch (Throwable t) {}
        }
    }
}
