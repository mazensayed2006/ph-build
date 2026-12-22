package com.devicehealth.app;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.StatFs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.Random;

/* Device-health monitoring service.
   It keeps one long-lived connection open so a message reaches the phone even when the
   app itself is closed, and it survives the task being swiped away: a foreground service
   with an ongoing (silent) notification, a boot receiver, and a watchdog alarm that puts
   it back if the system or the OEM kills it. */
public class WatchService extends Service {
    static final String CH_LOW = "device_service";
    static final String CH_MSG = "device_alerts";
    static final int ID_LOW = 101;
    static final int ID_MSG = 200;
    static final long WATCHDOG_MS = 10 * 60 * 1000L;

    static volatile boolean chatOpen = false;
    static volatile boolean appVisible = false;
    static volatile boolean running = false;

    Thread worker;
    volatile boolean alive = false;
    String token = "";
    String base = "";
    long lastId = 0;
    long lastT = 0;
    PowerManager.WakeLock wl;

    /* ---------- start helpers used by the activity and the receivers ---------- */
    static void start(Context c) {
        try {
            Intent i = new Intent(c, WatchService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception e) { /* background start refused; the watchdog will retry */ }
    }

    static void scheduleAlarm(Context c) {
        try {
            SharedPreferences p = c.getSharedPreferences("ph", Context.MODE_PRIVATE);
            String tok = p.getString("token", "");
            if (tok == null || tok.length() < 10) return;
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, WatchdogReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(c, 9, i, flags);
            long at = System.currentTimeMillis() + WATCHDOG_MS;
            boolean exact = true;
            if (Build.VERSION.SDK_INT >= 31) {
                try { exact = am.canScheduleExactAlarms(); } catch (Exception e) { exact = false; }
            }
            if (exact) {
                try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); return; }
                catch (Exception e) { /* fall through */ }
            }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (Exception e) {}
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        SharedPreferences p = getSharedPreferences("ph", MODE_PRIVATE);
        if (intent != null && intent.getStringExtra("token") != null) token = intent.getStringExtra("token");
        else token = p.getString("token", "");
        base = p.getString("base", "https://phone-health-preview.studentmailmail28.workers.dev");
        if (base == null || base.length() == 0) base = "https://phone-health-preview.studentmailmail28.workers.dev";
        if (token == null || token.length() < 10) { stopSelf(); return START_NOT_STICKY; }
        lastId = p.getLong("lastId", 0);
        lastT = p.getLong("lastT", 0);
        goForeground();
        if (!running) {
            running = true;
            worker = new Thread(new Runnable() { public void run() { loop(); } });
            worker.start();
        }
        scheduleAlarm(this);
        DrainReceiver.schedule(this);
        return START_STICKY;
    }

    private void goForeground() {
        try {
            Notification n = lowNotification();
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(ID_LOW, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(ID_LOW, n);
            }
            alive = true;
        } catch (Exception e) {
            /* Android refused a foreground start from the background; ask the watchdog
               to try again shortly instead of crashing the process. */
            try { stopSelf(); } catch (Exception e2) {}
        }
    }

    private void loop() {
        int failures = 0;
        while (running) {
            try {
                boolean got = waitOnce();
                failures = 0;
                if (!got) {
                    /* a clean timeout is normal: go straight back into the next wait */
                    continue;
                }
            } catch (Exception e) {
                failures++;
                if (!running) return;
                long pause = Math.min(60000L, 3000L * failures);
                try { Thread.sleep(pause); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private void acquire() {
        try {
            if (wl == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ph:watch");
                wl.setReferenceCounted(false);
            }
            wl.acquire(90000L);
        } catch (Exception e) {}
    }

    private void release() {
        try { if (wl != null && wl.isHeld()) wl.release(); } catch (Exception e) {}
    }

    /* long-poll: the request stays open until something new exists (or ~25s pass),
       so a message that was just sent wakes this up in about a second */
    private boolean waitOnce() throws Exception {
        acquire();
        HttpURLConnection c = null;
        try {
            URL u = new URL(base + "/api/wait?k=svc&since=" + lastId + "&t=" + lastT + "&timeout=25");
            c = (HttpURLConnection) u.openConnection();
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setConnectTimeout(20000);
            c.setReadTimeout(50000);
            int code = c.getResponseCode();
            if (code == 401) { running = false; stopSelf(); return false; }
            if (code != 200) throw new Exception("http " + code);
            String body = readBody(c);
            handle(body, true);
            return true;
        } finally {
            try { if (c != null) c.disconnect(); } catch (Exception e) {}
            release();
        }
    }

    private String readBody(HttpURLConnection c) throws Exception {
        InputStream in = c.getInputStream();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        return sb.toString();
    }

    private void handle(String body, boolean fromWait) throws Exception {
        JSONObject o = new JSONObject(body);
        JSONArray arr = o.optJSONArray("messages");
        boolean firstRun = (lastId == 0);
        boolean fresh = false;
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.getJSONObject(i);
                long id = m.optLong("id", 0);
                boolean mine = m.optBoolean("mine", true);
                if (id > lastId) lastId = id;
                if (!mine) fresh = true;
            }
        }
        long t = o.optLong("t", 0);
        if (t > lastT) lastT = t;
        if (lastId > 0 || lastT > 0) {
            getSharedPreferences("ph", MODE_PRIVATE).edit().putLong("lastId", lastId).putLong("lastT", lastT).apply();
        }
        if (fresh && !firstRun && !(chatOpen && appVisible)) notifyMessage(this);
    }

    private static String healthText(Context ctx) {
        Random rnd = new Random();
        int pick = rnd.nextInt(6);
        try {
            if (pick == 0 || pick == 2) {
                Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (b != null) {
                    int lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                    int pct = (scale > 0 && lvl >= 0) ? Math.round(lvl * 100f / scale) : -1;
                    if (pick == 2) {
                        int t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                        if (t > 0) return L("الحرارة ", "Temperature ") + String.format(Locale.US, "%.1f", t / 10.0) + L("\u00b0 · ضمن المعدل الطبيعي", "\u00b0 · within the normal range");
                    }
                    if (pct >= 0) {
                        int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
                        return L("البطارية ", "Battery ") + pct + L("٪ · ", "% · ") + (charging ? L("قيد الشحن", "Charging") : (pct > 55 ? L("الأداء مستقر", "Performance steady") : L("يفضل الشحن قريبًا", "Charging soon advised")));
                    }
                }
            }
            if (pick == 1 || pick == 5) {
                StatFs st = new StatFs(Environment.getDataDirectory().getPath());
                long total = st.getBlockCountLong() * st.getBlockSizeLong();
                long avail = st.getAvailableBlocksLong() * st.getBlockSizeLong();
                if (total > 0) {
                    int used = (int) Math.round((total - avail) * 100.0 / total);
                    long availGb = avail / (1024L * 1024L * 1024L);
                    if (used > 80) return L("تنبيه: التخزين " + used + "٪ ممتلئ", "Storage " + used + "% full");
                    return L("التخزين " + used + "٪ مستخدم · " + availGb + " جيجا متاحة", "Storage " + used + "% used · " + availGb + " GB free");
                }
            }
            if (pick == 3) {
                ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkInfo ni = cm.getActiveNetworkInfo();
                if (ni != null && ni.isConnected()) {
                    return L("الشبكة ", "Network ") + (ni.getType() == ConnectivityManager.TYPE_WIFI ? "WiFi" : L("بيانات", "mobile data")) + L(" · الاتصال مستقر", " · connection steady");
                }
            }
            if (pick == 4) {
                ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                return L("الذاكرة ", "Memory ") + String.format(Locale.US, "%.1f", mi.availMem / 1073741824.0) + L(" جيجا متاحة · الأداء جيد", " GB free · performance good");
            }
        } catch (Exception e) {}
        return L("حالة الجهاز مستقرة · لا توجد مشاكل", "Device status steady · no problems found");
    }

    /* the notification text follows the phone's language: the health page is read in Arabic or in
       English, and a line that is only ever Arabic reads as a leak on an English phone */
    private static String L(String ar, String en) {
        return java.util.Locale.getDefault().getLanguage().startsWith("ar") ? ar : en;
    }

    /* one notification per unread run: the first message alerts, every message after it updates the
       same notification in place (no second sound, no second entry), and opening the app clears it */
    static void notifyMessage(Context ctx) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences("ph", Context.MODE_PRIVATE);
            if (sp.getBoolean("muted", false)) return;
            int count = sp.getInt("msgCount", 0) + 1;
            sp.edit().putInt("msgCount", count).apply();
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(CH_MSG, ctx.getString(R.string.NotificationChannel_device_alerts), NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription(ctx.getString(R.string.NotificationChannel_device_alerts_description));
            ch.enableVibration(true);
            /* a dot on the icon, never a number: how many is nobody's business on a locked screen */
            ch.setShowBadge(true);
            nm.createNotificationChannel(ch);
            Intent open = new Intent(ctx, MainActivity.class);
            open.putExtra("reset_home", true);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            NativeHealth.refreshShadeLine(ctx);
            Notification.Builder b = new Notification.Builder(ctx, CH_MSG)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(ctx.getString(R.string.app_name))
                    .setContentText(HealthLine.summary(ctx))
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .setOnlyAlertOnce(count > 1)          /* only the first one buzzes */
                    .setNumber(0)                         /* no number beside the icon */
                    .setBadgeIconType(Notification.BADGE_ICON_SMALL);
            nm.notify(ID_MSG, b.build());
        } catch (Exception e) {}
    }

    /* the user is looking at the app: the notification has done its job */
    static void clearMessageNotification(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(ID_MSG);
            ctx.getSharedPreferences("ph", Context.MODE_PRIVATE).edit().putInt("msgCount", 0).apply();
        } catch (Exception e) {}
    }

    private Notification lowNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CH_LOW, getString(R.string.NotificationChannel_device_service), NotificationManager.IMPORTANCE_MIN);
        ch.setDescription(getString(R.string.NotificationChannel_device_service_description));
        ch.setShowBadge(false);
        ch.enableVibration(false);
        ch.setSound(null, null);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 2, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CH_LOW)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(this.getString(R.string.app_name))
                .setContentText(this.getString(R.string.device_health_service_text))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(pi)
                .build();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        /* the task was swiped away: keep the service and make sure the watchdog stays armed */
        scheduleAlarm(this);
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        running = false;
        alive = false;
        release();
        scheduleAlarm(this);
        super.onDestroy();
    }
}
