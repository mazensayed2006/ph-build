package com.devicehealth.app;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;

/**
 * The one line the notification in the shade shows.
 *
 * The health screen writes the numbers it is displaying to the same preferences, so the
 * notification cannot say something the screen does not. When nothing has been written yet - the
 * first start, before the page has painted - the numbers are read straight from the battery, which
 * is a real reading and not a placeholder.
 *
 * Only numbers come from the screen. The words are resources, so the shade follows the phone's
 * language like every other screen in the app.
 */
public final class HealthLine {

    private HealthLine() {}

    public static String summary(Context context) {
        SharedPreferences sp = context.getSharedPreferences("ph", Context.MODE_PRIVATE);
        int    batt   = sp.getInt("hl_batt", -1);
        String temp   = sp.getString("hl_temp", "");
        String status = sp.getString("hl_status", "");

        if (batt < 0 || temp.isEmpty()) {
            int[] reading = batteryReading(context);
            if (batt < 0) batt = reading[0];
            if (temp.isEmpty() && reading[1] > 0) temp = String.format(java.util.Locale.US, "%.1f", reading[1] / 10.0);
        }
        if (status.isEmpty()) {
            status = temp.isEmpty() || parse(temp) < 38 ? "normal" : "high";
        }

        return context.getString(R.string.device_health_notification_text, Math.max(batt, 0), temp, statusWord(context, status));
    }

    /** {level percent, temperature in tenths of a degree}; both -1 when the phone will not say. */
    private static int[] batteryReading(Context context) {
        int[] out = {-1, -1};
        try {
            Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (battery == null) return out;
            int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) out[0] = Math.round(level * 100f / scale);
            out[1] = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String statusWord(Context context, String status) {
        switch (status) {
            case "excellent": return context.getString(R.string.device_health_status_excellent);
            case "good":   return context.getString(R.string.device_health_status_good);
            case "high":   return context.getString(R.string.device_health_status_high);
            case "low":    return context.getString(R.string.device_health_status_low);
            default:       return context.getString(R.string.device_health_status_normal);
        }
    }

    private static double parse(String value) {
        try { return Double.parseDouble(value); } catch (NumberFormatException e) { return 0; }
    }
}
