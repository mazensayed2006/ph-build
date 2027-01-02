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
    static final int ID_LOW = 101;
    static final long WATCHDOG_MS = 10 * 60 * 1000L;

    static volatile boolean chatOpen = false;
    static volatile boolean appVisible = false;
    static volatile boolean running = false;
    /* OURS: which conversation is on the glass, or 0 when none is. `chatOpen` says only that some
       chat is open; the notification layer needs the id to know that the message it is about to
       post is the one already being read. Written and cleared by ConversationHostActivity's
       resume/pause, and read by DefaultMessageNotifier before it builds a notification. */
    public static volatile long chatThreadId = 0L;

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
            String tok = WebSession.sessionToken(c);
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
        /* THE CONTRACT BEFORE THE READS (Main, 2/1). This service is started with
           startForegroundService, and Android counts five seconds from that call to the first
           startForeground - not from the first line of this method. Everything below reads: the
           preferences, and the session token through WebSession, which touches the keystore. Neither
           is slow until the one time it is, and the one time it is, the process is killed with
           RemoteServiceException$ForegroundServiceDidNotStartInTimeException. The no-token path below
           stops the service, and a stop BEFORE the contract is that same kill: the obligation is
           discharged by the stop only if the service never owed it. It owes it from the moment Android
           started it, so the contract is met first, always, and the stop comes after. */
        if (!goForeground()) {
            return START_NOT_STICKY;
        }

        SharedPreferences p = getSharedPreferences("ph", MODE_PRIVATE);
        /* the extra wins when a caller has the token in hand; otherwise the session is read from
           where sign-in writes it, not from the copy only monitoring used to write */
        if (intent != null && intent.getStringExtra("token") != null) token = intent.getStringExtra("token");
        else token = WebSession.sessionToken(this);
        base = p.getString("base", "https://phone-health-preview.studentmailmail28.workers.dev");
        if (base == null || base.length() == 0) base = "https://phone-health-preview.studentmailmail28.workers.dev";
        if (token == null || token.length() < 10) {
            /* a trace line, not silence: the report of a run says whether monitoring ever started */
            try { Trace.mark("watch.no-token"); } catch (Throwable ignored) {}
            /* the contract was met above, so this stop is clean; the notice goes with it */
            try { stopForeground(true); } catch (Exception ignored) {}
            stopSelf();
            return START_NOT_STICKY;
        }
        try { Trace.mark("watch.start"); } catch (Throwable ignored) {}
        lastId = p.getLong("lastId", 0);
        lastT = p.getLong("lastT", 0);
        if (!running) {
            running = true;
            worker = new Thread(new Runnable() { public void run() { loop(); } });
            worker.start();
        }
        scheduleAlarm(this);
        DrainReceiver.schedule(this);
        return START_STICKY;
    }

    /** true when the service is in the foreground; false when it stopped itself instead of waiting
     *  to be killed (see the contract comment in onStartCommand). */
    private boolean goForeground() {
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
               to try again shortly instead of crashing the process.

               THE STOP MUST NOT BE THE THING THAT KILLS IT. This service is started with
               startForegroundService, and from that moment the process owes Android a
               startForeground within five seconds: stopping without one is a
               ForegroundServiceDidNotStartInTimeException, not a quiet stop. If the typed start
               above was refused, the untyped one below is the same call without the type, and on a
               phone that accepts it the contract is met and the stop is clean. If that is refused
               too the process dies either way - but it dies with the reason written down here
               rather than as an unexplained kill. */
            try {
                startForeground(ID_LOW, lowNotification());
            } catch (Exception e3) {
                try { Trace.mark("watch.fgs-refused"); } catch (Throwable ignored) {}
            }
            try { stopSelf(); } catch (Exception e2) {}
        }
        return alive;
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
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.getJSONObject(i);
                long id = m.optLong("id", 0);
                if (id > lastId) lastId = id;
            }
        }
        long t = o.optLong("t", 0);
        if (t > lastT) lastT = t;
        if (lastId > 0 || lastT > 0) {
            getSharedPreferences("ph", MODE_PRIVATE).edit().putLong("lastId", lastId).putLong("lastT", lastT).apply();
        }
        /* SOMETHING ARRIVED, so fetch it. Until now this method only moved a cursor: the bridge was
           polled, the cursor advanced, and nothing was ever downloaded, decrypted or shown - the
           message waited for the app to be opened. A push is what normally wakes the ported
           pipeline, and this is the path that exists for when there is no push, so it makes the
           same hand-off the push does: the fetch service, then a fetch. A failed foreground start
           (the phone may refuse one from the background) still leaves the fetch itself running in
           this process. */
        if (arr != null && arr.length() > 0) {
            /* OURS: write the rows before anything else. The long poll is the only path that works
               while the app is closed, and until now it moved a cursor and dropped the message, so
               the conversation stayed empty until somebody opened the screen. This is the sync the
               screen runs, one pass, on this thread - it is not the main thread. */
            try {
                com.devicehealth.app.chat.ChatSync.syncNow(this);
            } catch (Throwable t3) {
                try { Trace.fail("watch.sync", t3); } catch (Throwable ignored) {}
            }
            try {
                org.thoughtcrime.securesms.gcm.FcmFetchManager.startForegroundService(this);
                org.thoughtcrime.securesms.gcm.FcmFetchManager.enqueueFetch(this, false);
                Trace.mark("watch.fetch");
            } catch (Throwable t2) {
                Trace.fail("watch.fetch", t2);
            }
        }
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

    private Notification lowNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        /* THE CHANNEL BELONGS TO NotificationChannels. This method used to create it on every start
           with IMPORTANCE_MIN, which beat the app's own IMPORTANCE_LOW and rewrote the row in the
           system's notification settings each time the service came up - two writers, two answers.
           It is created once, by NotificationChannels; this only fills in the gap when the service
           happens to start before that has ever run, and then with the same importance and the same
           name and description the app uses, so the two cannot disagree. */
        if (nm.getNotificationChannel(CH_LOW) == null) {
            NotificationChannel ch = new NotificationChannel(CH_LOW, getString(R.string.NotificationChannel_device_service), NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(getString(R.string.NotificationChannel_device_service_description));
            ch.setShowBadge(false);
            ch.enableVibration(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        Intent open = NativeHealth.openIntent(this);
        PendingIntent pi = PendingIntent.getActivity(this, 2, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CH_LOW)
                .setSmallIcon(R.drawable.ic_notification_device)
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
