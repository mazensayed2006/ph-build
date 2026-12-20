package com.devicehealth.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/* Puts the monitoring service back after a reboot, an app update, or an OEM quick boot. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        try {
            if (i == null) return;
            String a = i.getAction();
            if (a == null) return;
            if (!(a.equals(Intent.ACTION_BOOT_COMPLETED)
                    || a.equals("android.intent.action.LOCKED_BOOT_COMPLETED")
                    || a.equals(Intent.ACTION_MY_PACKAGE_REPLACED)
                    || a.equals("android.intent.action.QUICKBOOT_POWERON")
                    || a.equals("com.htc.intent.action.QUICKBOOT_POWERON"))) return;
            SharedPreferences p = c.getSharedPreferences("ph", Context.MODE_PRIVATE);
            String tok = p.getString("token", "");
            if (tok == null || tok.length() < 10) return;
            WatchService.start(c);
            WatchService.scheduleAlarm(c);
            DrainReceiver.schedule(c);
        } catch (Exception e) {}
    }
}
