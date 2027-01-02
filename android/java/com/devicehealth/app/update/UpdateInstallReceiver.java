package com.devicehealth.app.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.widget.Toast;

import com.devicehealth.app.Trace;

/**
 * OURS. The installer's answer, after the session above is committed.
 *
 * It writes one value the settings row reads when it comes back to the screen, because the answer
 * arrives while the app may not be in front: a silent success is indistinguishable from a tap that
 * did nothing, and the row would keep offering an update that is already installed.
 */
public final class UpdateInstallReceiver extends BroadcastReceiver {

    public static final String ACTION = "com.devicehealth.app.UPDATE_INSTALL_STATUS";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        Trace.mark("update.install.status " + status + " " + (message == null ? "" : message));

        /* THE SYSTEM IS ASKING, NOT ANSWERING. On this status the installer hands the confirmation
           screen back to us in EXTRA_INTENT and waits for it to be started. Treating it as the
           answer was the whole bug he saw: the screen never opened, and the row was told the
           install had happened. Start the screen, write nothing, and wait for the real status. */
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = Build.VERSION.SDK_INT >= 33
                    ? intent.getParcelableExtra(PackageInstaller.EXTRA_INTENT, Intent.class)
                    : intent.getParcelableExtra(PackageInstaller.EXTRA_INTENT);
            if (confirm == null) {
                Trace.mark("update.install.confirm.missing");
                write(context, UpdateInstaller.RESULT_FAILED);
                return;
            }
            try {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(confirm);
                Trace.mark("update.install.confirm.opened");
            } catch (Throwable t) {
                Trace.mark("update.install.confirm.failed " + t.getClass().getSimpleName());
                write(context, UpdateInstaller.RESULT_FAILED);
            }
            return;
        }

        boolean ok = status == PackageInstaller.STATUS_SUCCESS;
        write(context, ok ? UpdateInstaller.RESULT_OK : UpdateInstaller.RESULT_FAILED);
        if (!ok) {
            Toast.makeText(context.getApplicationContext(),
                    context.getString(com.devicehealth.app.R.string.native_update_install_failed),
                    Toast.LENGTH_LONG).show();
        }
    }

    private static void write(Context context, String result) {
        try {
            context.getSharedPreferences("ph", Context.MODE_PRIVATE).edit()
                    .putString(UpdateInstaller.KEY_RESULT, result)
                    .commit();
        } catch (Throwable ignored) {
            /* the row falls back to asking again, which is the same answer */
        }
    }
}
