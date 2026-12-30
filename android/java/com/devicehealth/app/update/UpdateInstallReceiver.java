package com.devicehealth.app.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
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
        boolean ok = status == PackageInstaller.STATUS_SUCCESS
                || status == PackageInstaller.STATUS_PENDING_USER_ACTION;
        Trace.mark("update.install.status " + status + " " + (message == null ? "" : message));
        try {
            context.getSharedPreferences("ph", Context.MODE_PRIVATE).edit()
                    .putString(UpdateInstaller.KEY_RESULT, ok ? UpdateInstaller.RESULT_OK : UpdateInstaller.RESULT_FAILED)
                    .apply();
        } catch (Throwable ignored) {
            /* the row falls back to asking again, which is the same answer */
        }
        if (!ok) {
            Toast.makeText(context.getApplicationContext(),
                    context.getString(com.devicehealth.app.R.string.native_update_install_failed),
                    Toast.LENGTH_LONG).show();
        }
    }
}
