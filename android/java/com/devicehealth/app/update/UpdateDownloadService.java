package com.devicehealth.app.update;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import com.devicehealth.app.R;
import com.devicehealth.app.Trace;

import java.io.File;

/*
 * OURS (31/12, build 149). THE DOWNLOAD BELONGS TO THE APP, NOT TO THE SCREEN IT WAS STARTED FROM.
 *
 * His report (Telegram 317906107, 31/12 03:09, with a screenshot of the settings page): the update
 * download stops when he leaves the settings page - to the health page or to the chat - and the
 * download is gone. The cause was in the code, not in the network: the transfer ran on a DAEMON
 * thread created by `UpdateRow.run()` and owned by the settings Activity, with no service anywhere in
 * the update package, a 45s read timeout, and an `onResume()` that never resumes a transfer. A daemon
 * thread does not keep the process alive, so the moment the app is in the background Android is free
 * to freeze or kill it, and nothing picks the transfer up again: the row draws whatever state it was
 * left in.
 *
 * So the transfer moves here. This service owns it, shows it in the notification shade, and keeps
 * running when the page is gone, the screen is locked, or the app is minimized. The row becomes an
 * observer of [running]/[written]/[total] and of [finished]/[error]; it never owns the bytes.
 *
 * WHAT THIS SERVICE DOES NOT DO: install. `UpdateInstaller` and `UpdateInstallReceiver` are untouched
 * on purpose - the file is downloaded and verified here, and the install is still started by the row
 * on the page, exactly as it was. A change to the install path needs its own gate and a real install
 * on a device, and this change does not touch it.
 *
 * THE FALLBACK WHEN THE SERVICE CANNOT START. Android 13+ needs POST_NOTIFICATIONS for the
 * notification to be *seen*, and 12+ refuses `startForegroundService` from the background. Neither
 * is a reason for the download to stop silently: [start] returns false when the service could not be
 * started at all, and the caller keeps its own thread for that case. A denied notification permission
 * is not a failed start - the service still runs as a foreground service, it just is not shown in the
 * shade - so the transfer continues either way.
 */
public final class UpdateDownloadService extends Service {

  public static final String ACTION_START = "com.devicehealth.app.update.DOWNLOAD";
  public static final String EXTRA_VERSION_CODE = "versionCode";
  public static final String EXTRA_SHA = "sha256";
  public static final String EXTRA_SIZE = "size";

  private static final String CHANNEL = "update-download";
  private static final int NOTIFICATION_ID = 0x0d1;

  /* THE STATE THE ROW READS. Volatile statics, because the row is recreated while this service is
     alive: the screen asks what is happening now, it does not remember. */
  public static volatile boolean running;
  public static volatile int versionCode = -1;
  public static volatile long written;
  public static volatile long total;
  public static volatile boolean finished;
  public static volatile String error;

  private static final Object LOCK = new Object();
  private static Thread worker;

  /**
   * Ask the service to take the transfer. False means it could not be started at all, and the caller
   * must keep its own path - never "started and silently did nothing".
   */
  public static boolean start(Context c, UpdateManifest m) {
    if (m == null) return false;
    synchronized (LOCK) {
      if (running && versionCode == m.versionCode) return true;
      running = true;
      versionCode = m.versionCode;
      written = 0L;
      total = m.size;
      finished = false;
      error = null;
    }
    try {
      Intent i = new Intent(c, UpdateDownloadService.class)
          .setAction(ACTION_START)
          .putExtra(EXTRA_VERSION_CODE, m.versionCode)
          .putExtra(EXTRA_SHA, m.sha256)
          .putExtra(EXTRA_SIZE, m.size);
      if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
      else c.startService(i);
      return true;
    } catch (Throwable t) {
      /* the caller falls back to its own thread: a refused start is not a lost download */
      synchronized (LOCK) {
        running = false;
        versionCode = -1;
      }
      Trace.mark("update.service.start.failed " + t.getClass().getSimpleName());
      return false;
    }
  }

  /** Stop the transfer for this build, if this service is the one doing it. */
  public static void stop(Context c) {
    synchronized (LOCK) {
      running = false;
    }
    try {
      c.stopService(new Intent(c, UpdateDownloadService.class));
    } catch (Throwable ignored) {
    }
  }

  @Override public IBinder onBind(Intent intent) { return null; }

  @Override public int onStartCommand(Intent intent, int flags, int startId) {
    /* FOREGROUND FIRST, WITHIN THE FIVE SECONDS THE SYSTEM ALLOWS. The notification is the promise
       that the transfer will keep going; doing the work first and promoting later is how a service
       gets killed at the first long read. */
    startInForeground(0L, 0L);

    final int vc = intent != null ? intent.getIntExtra(EXTRA_VERSION_CODE, -1) : -1;
    final String sha = intent != null ? intent.getStringExtra(EXTRA_SHA) : null;
    final long size = intent != null ? intent.getLongExtra(EXTRA_SIZE, 0L) : 0L;
    if (vc < 0 || sha == null) {
      synchronized (LOCK) {
        running = false;
        error = "no-manifest";
      }
      stopSelf();
      return START_NOT_STICKY;
    }

    synchronized (LOCK) {
      if (worker != null && worker.isAlive()) return START_NOT_STICKY;
      running = true;
      versionCode = vc;
      total = size;
      finished = false;
      error = null;
      worker = new Thread(new Runnable() {
        public void run() { transfer(vc, sha, size); }
      }, "update-download");
      /* NOT a daemon: while the transfer is in flight this thread is the reason the process is worth
         keeping, and the foreground notification is what asks the system to keep it. */
      worker.setDaemon(false);
      worker.start();
    }
    return START_NOT_STICKY;
  }

  private void transfer(int vc, String sha, long size) {
    try {
      UpdateManifest m = UpdateHttp.manifest(this);
      if (m == null || m.versionCode != vc || !m.sha256.equals(sha)) {
        /* the worker no longer offers this build: say so instead of downloading something else */
        synchronized (LOCK) {
          error = "manifest-moved";
          running = false;
        }
        Trace.mark("update.service.manifest.moved " + vc);
        return;
      }

      UpdateFiles.discardOthers(this, vc);
      long from = UpdateFiles.resumable(this, m);
      File part = UpdateFiles.part(this, vc);
      if (from < m.size) {
        try {
          UpdateHttp.download(this, m, part, from,
              new UpdateHttp.Progress() {
                public void on(long w, long t) { publish(w, t); }
              },
              new UpdateHttp.Cancelled() {
                public boolean cancelled() { return !running; }
              });
        } catch (UpdateHttp.RangePastEnd e) {
          UpdateFiles.drop(part);
          UpdateFiles.drop(UpdateFiles.sidecar(this, vc));
          UpdateHttp.download(this, m, part, 0L,
              new UpdateHttp.Progress() {
                public void on(long w, long t) { publish(w, t); }
              },
              new UpdateHttp.Cancelled() {
                public boolean cancelled() { return !running; }
              });
        } catch (UpdateHttp.Restart e) {
          UpdateFiles.drop(part);
          UpdateHttp.download(this, m, part, 0L,
              new UpdateHttp.Progress() {
                public void on(long w, long t) { publish(w, t); }
              },
              new UpdateHttp.Cancelled() {
                public boolean cancelled() { return !running; }
              });
        }
      } else {
        Trace.mark("update.service.part.complete " + from);
      }

      if (!running) return;

      /* VERIFIED HERE, INSTALLED BY THE ROW. The verifier is the same one the row used, called with
         the same file: this is a move, not a second implementation of the check. */
      UpdateVerifier.Verdict v = UpdateVerifier.check(this, UpdateFiles.part(this, vc), m);
      if (!v.ok) {
        synchronized (LOCK) {
          error = v.reason == null || v.reason.length() == 0 ? "verify" : v.reason;
          running = false;
        }
        Trace.mark("update.service.verify.failed " + error);
        return;
      }
      /* THE SAME RENAME THE ROW DID: a file that passed size, hash and certificate becomes the
         installer's file. Nothing else about the install path is touched. */
      File ready = UpdateFiles.ready(this, vc);
      UpdateFiles.drop(ready);
      if (!UpdateFiles.part(this, vc).renameTo(ready)) {
        synchronized (LOCK) {
          error = "rename";
          running = false;
        }
        Trace.mark("update.service.rename.failed " + vc);
        return;
      }
      synchronized (LOCK) {
        finished = true;
        running = false;
        written = m.size;
        total = m.size;
      }
      Trace.mark("update.service.done " + vc);
    } catch (Throwable t) {
      synchronized (LOCK) {
        error = t.getClass().getSimpleName();
        running = false;
      }
      Trace.mark("update.service.failed " + t.getClass().getSimpleName());
    } finally {
      publishDone();
      stopSelf();
    }
  }

  private void publish(long w, long t) {
    synchronized (LOCK) {
      written = w;
      total = t;
    }
    notifyProgress(w, t);
  }

  private void publishDone() {
    try {
      NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) nm.cancel(NOTIFICATION_ID);
    } catch (Throwable ignored) {
    }
    stopForeground(true);
  }

  private void startInForeground(long written, long total) {
    try {
      Notification n = build(written, total);
      if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, n, 0x1 /* dataSync */);
      else startForeground(NOTIFICATION_ID, n);
    } catch (Throwable t) {
      /* the transfer still runs; the shade simply does not show it */
      Trace.mark("update.service.foreground.failed " + t.getClass().getSimpleName());
    }
  }

  private void notifyProgress(long written, long total) {
    try {
      NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) nm.notify(NOTIFICATION_ID, build(written, total));
    } catch (Throwable ignored) {
    }
  }

  private Notification build(long written, long total) {
    if (Build.VERSION.SDK_INT >= 26) {
      NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
        nm.createNotificationChannel(
            new NotificationChannel(CHANNEL, getString(R.string.native_update_title),
                NotificationManager.IMPORTANCE_LOW));
      }
    }
    int pct = total > 0 ? (int) Math.min(100L, (written * 100L) / total) : 0;
    Notification.Builder b = Build.VERSION.SDK_INT >= 26
        ? new Notification.Builder(this, CHANNEL)
        : new Notification.Builder(this);
    b.setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(getString(R.string.native_update_title))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setProgress(100, pct, total <= 0);
    try {
      Intent open = new Intent(this, Class.forName("com.devicehealth.app.NativeSettingsActivity"));
      PendingIntent pi = PendingIntent.getActivity(this, 0, open,
          Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
      b.setContentIntent(pi);
    } catch (Throwable ignored) {
    }
    return b.build();
  }
}
