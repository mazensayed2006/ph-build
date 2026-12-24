package com.devicehealth.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/* Watchdog: fires every few minutes and makes sure the monitoring service is alive.
   It re-arms itself first, so a blocked start can never leave the phone without a watchdog. */
public class WatchdogReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        try {
            String tok = WebSession.sessionToken(c);
            if (tok == null || tok.length() < 10) return;
            WatchService.scheduleAlarm(c);
            if (!WatchService.running) WatchService.start(c);
        } catch (Exception e) {}
    }
}