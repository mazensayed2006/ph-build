package com.devicehealth.app.update;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import com.devicehealth.app.Trace;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * OURS. Handing the verified file to the system installer, and the one permission that needs asking.
 *
 * Two things the app does instead of sending him to Settings himself:
 *
 *  - "install unknown apps" is asked for from inside the app, once, with the screen that grants it
 *    for this package only. It is a system screen and cannot be replaced, but it can be opened at
 *    the right place and its answer read on return.
 *  - the package is handed over through a PackageInstaller session, so the system reads the file
 *    from the session it was given rather than from a path the app controls afterwards.
 *
 * Nothing here decides whether the file is good: that was UpdateVerifier, and this class is only
 * ever called with the renamed file it approved.
 */
public final class UpdateInstaller {

    private UpdateInstaller() {}

    public static final int REQ_UNKNOWN_SOURCES = 0x0A11;

    /** The state the row reads when it comes back: "" when nothing has happened yet. */
    public static final String KEY_RESULT = "update_install_result";
    public static final String RESULT_OK = "ok";
    public static final String RESULT_FAILED = "failed";

    /** Which build was handed over, and when: the row compares this with the package on the phone
     *  after the installer answers, and it has to survive the app being replaced by that install. */
    public static final String KEY_TARGET = "update_install_target";
    public static final String KEY_AT = "update_install_at";

    /** True when this app may hand a package to the installer at all. */
    public static boolean canInstall(Context c) {
        if (Build.VERSION.SDK_INT < 26) return true;
        try {
            return c.getPackageManager().canRequestPackageInstalls();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The system screen that grants this package the right to install, opened for this package
     * only. Returns false when there is no such screen on this device, in which case the row says
     * so instead of silently doing nothing.
     */
    public static boolean askUnknownSources(Activity a) {
        if (Build.VERSION.SDK_INT < 26) return false;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivityForResult(i, REQ_UNKNOWN_SOURCES);
            return true;
        } catch (Throwable t) {
            Trace.mark("update.unknown-sources.unavailable");
            return false;
        }
    }

    /**
     * Open an install session and copy [apk] into it. The status comes back through
     * [UpdateInstallReceiver], because the installer answers after this call returns.
     */
    public static boolean install(Context c, File apk, int versionCode) {
        if (apk == null || !apk.exists()) return false;
        try {
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(c.getPackageName());
            if (Build.VERSION.SDK_INT >= 31) {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
            }
            int id = pi.createSession(params);
            try (PackageInstaller.Session session = pi.openSession(id)) {
                try (InputStream in = new FileInputStream(apk);
                     OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                    byte[] buf = new byte[64 * 1024];
                    while (true) {
                        int n = in.read(buf);
                        if (n < 0) break;
                        out.write(buf, 0, n);
                    }
                    session.fsync(out);
                }
                PendingIntent done = PendingIntent.getBroadcast(
                        c.getApplicationContext(),
                        versionCode,
                        new Intent(c, UpdateInstallReceiver.class)
                                .setAction(UpdateInstallReceiver.ACTION)
                                .putExtra("versionCode", versionCode),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                /* the build this session is for, written BEFORE the commit so the answer cannot
                   arrive first and then be wiped by this line: the row must never read the previous
                   attempt's "ok", and must always know which build it is waiting for */
                c.getSharedPreferences("ph", Context.MODE_PRIVATE).edit()
                        .remove(KEY_RESULT)
                        .putInt(KEY_TARGET, versionCode)
                        .putLong(KEY_AT, System.currentTimeMillis())
                        .commit();
                session.commit(done.getIntentSender());
                Trace.mark("update.install.commit " + versionCode);
                return true;
            }
        } catch (Throwable t) {
            Trace.mark("update.install.failed " + t.getClass().getSimpleName());
            return false;
        }
    }
}
