package com.devicehealth.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.FileReader;

/* OURS: the numbers the scan screen judges.

   The web's scan (src/app.js:1544-1552) reads them out of state.health, and when the bridge has not
   answered, that object is filled with invented values - battery 74 + random*18, storage 58 +
   random*20, temperature 33.2 + random*2.4. This class reads the phone instead: the battery's own
   broadcast, the activity manager's memory info, the data partition's free space, the battery
   temperature, the network the phone is on, the core count and the uptime. Nothing here is made up,
   and nothing here writes a preference: the scan stores one key, ph_last_scan, and nothing else. */
final class ScanMetrics {

    int batteryPct = -1;        /* -1: the phone did not answer */
    boolean charging = false;
    float tempC = -1f;
    long memUsed = 0;
    long memTotal = 0;
    long stoFree = 0;
    long stoTotal = 0;
    int cores = 1;
    long uptimeMs = 0;
    String net = "";            /* WIFI / CELLULAR / ETHERNET / "" when offline */

    static ScanMetrics read(Context c) {
        ScanMetrics m = new ScanMetrics();

        /* ---- battery: level, charging, temperature ---- */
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
                if (t > 0) m.tempC = t / 10f;   /* tenths of a degree */
            }
        } catch (Throwable t) {}

        /* ---- memory: what the system says is in use, not an estimate ---- */
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                m.memTotal = mi.totalMem;
                m.memUsed = mi.totalMem - mi.availMem;
            }
        } catch (Throwable t) {}

        /* ---- storage: the data partition ---- */
        try {
            StatFs fs = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            long block = Build.VERSION.SDK_INT >= 18 ? fs.getBlockSizeLong() : fs.getBlockSize();
            long total = Build.VERSION.SDK_INT >= 18 ? fs.getBlockCountLong() : fs.getBlockCount();
            long free = Build.VERSION.SDK_INT >= 18 ? fs.getAvailableBlocksLong() : fs.getAvailableBlocks();
            m.stoTotal = total * block;
            m.stoFree = free * block;
        } catch (Throwable t) {}

        try {
            m.cores = Runtime.getRuntime().availableProcessors();
        } catch (Throwable t) {}
        try {
            m.uptimeMs = SystemClock.elapsedRealtime();
        } catch (Throwable t) {}

        /* ---- the network the phone is actually on ---- */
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

        return m;
    }

    int storagePct() {
        if (stoTotal <= 0) return -1;
        return (int) Math.round((stoTotal - stoFree) * 100.0 / stoTotal);
    }

    long memPct() {
        if (memTotal <= 0) return -1;
        return Math.round(memUsed * 100.0 / memTotal);
    }

    /* ---- the five verdicts, the same thresholds the web uses, answered from the reading ---- */
    static final int OK = 0;
    static final int WARN = 1;
    static final int UNKNOWN = 2;

    int batteryVerdict() {
        if (batteryPct < 0) return UNKNOWN;
        return batteryPct > 20 || charging ? OK : WARN;
    }

    int memoryVerdict() {
        long p = memPct();
        if (p < 0) return UNKNOWN;
        return p < 90 ? OK : WARN;
    }

    int storageVerdict() {
        int p = storagePct();
        if (p < 0) return UNKNOWN;
        return p < 90 ? OK : WARN;
    }

    int tempVerdict() {
        if (tempC < 0) return UNKNOWN;
        return tempC < 40f ? OK : WARN;
    }

    int netVerdict() {
        return net.length() > 0 ? OK : WARN;
    }

    int worst() {
        int[] v = {batteryVerdict(), memoryVerdict(), storageVerdict(), tempVerdict(), netVerdict()};
        int out = OK;
        for (int i = 0; i < v.length; i++) {
            if (v[i] == WARN) return WARN;
            if (v[i] == UNKNOWN) out = UNKNOWN;
        }
        return out;
    }

    /* a quiet reading of the CPU load, for the row's detail line: two samples of /proc/stat */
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
