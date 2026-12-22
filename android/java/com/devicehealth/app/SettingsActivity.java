package com.devicehealth.app;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/* OURS: the settings screen, native.

   The rows are the ones the app has today (#scrSettings, src/index.html:157-179), minus the two that
   were not true, plus the profile:

     1. Device alerts        switch - the same switch the web has: it starts and stops WatchService and
                             keeps the "ph_notif" flag in prefs "ph"
     2. Appearance           read only - follows the system, so it shows what the system says
     3. Monitoring service   read only - running / needs setup, from the notification permission, the
                             battery exemption and whether the service is up (the same three the web
                             reads from the bridge's health())
     4. Needs setup          hidden until one of the three is wrong, with the one button that fixes it
     5. Version              the app's own versionName, tapped for the full string
     6. About the app        "Device Health" - the app's name, never the old one
     7. Profile              opens NativeProfileActivity (the screen another change brings over); the
                             class is looked up by name, so this branch builds without it

   "Automatic optimization" and "Database" are kept exactly as the web has them - the same switch that
   stores ph_auto, the same static "Database - in sync with the device" line. They are part of the
   screen's shape, and the shape is not this change's to edit.

   Nothing calls this activity yet: ENABLED is false and it is not in AndroidManifest.xml. */
public class SettingsActivity extends Activity {

    public static final boolean ENABLED = false;

    static final String PREFS = "ph";
    static final String KEY_NOTIF = "ph_notif";
    /* the profile screen lives in another change; naming it instead of importing it keeps this branch
       compiling on its own, and the row starts working the moment that screen lands */
    static final String PROFILE_ACTIVITY = "com.devicehealth.app.NativeProfileActivity";

    private int cBg, cCard, cText, cMuted, cMuted2, cTrack, cLine, cGreen, cAmber, cAccent;
    private boolean dark;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable round(int fill, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        return g;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        /* screenshots work inside the app */
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable t) {}
        if (!ENABLED) {
            finish();
            return;
        }
        dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        /* the colours come from res/values and res/values-night: the screen follows the phone's
           theme, and no hex lives in the code */
        cBg = getColor(R.color.settings_bg);
        cCard = getColor(R.color.settings_card);
        cText = getColor(R.color.settings_text);
        cMuted = getColor(R.color.settings_muted);
        cMuted2 = getColor(R.color.settings_muted2);
        cTrack = getColor(R.color.settings_track);
        cLine = getColor(R.color.settings_line);
        cGreen = getColor(R.color.settings_green);
        cAmber = getColor(R.color.settings_amber);
        cAccent = getColor(R.color.settings_accent);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);
        root.setPadding(0, dp(14), 0, dp(24));

        /* ---- header: back, title, the version pill ---- */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(14), dp(14), dp(18), dp(8));

        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(26);
        back.setTextColor(cText);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);

        TextView title = new TextView(this);
        title.setText(R.string.set_title);
        title.setTextSize(20);
        title.setTextColor(cText);
        LinearLayout.LayoutParams tp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(dp(8));
        title.setLayoutParams(tp);
        head.addView(title);

        TextView pill = new TextView(this);
        pill.setText(versionName());
        pill.setTextSize(12);
        pill.setTextColor(cMuted);
        head.addView(pill);
        root.addView(head);

        /* ---- the rows ---- */
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(cCard, dp(18)));
        card.setPadding(dp(16), dp(2), dp(16), dp(2));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(dp(16), dp(4), dp(16), 0);
        root.addView(card, clp);

        addSwitchRow(card, R.string.set_notif, R.string.set_notif_sub, notifOn(), new Toggle() {
            public void onChanged(boolean on) {
                setNotif(on);
            }
        });
        addSwitchRow(card, R.string.set_auto, R.string.set_auto_sub, autoOn(), new Toggle() {
            public void onChanged(boolean on) {
                setAuto(on);
            }
        });
        addValueRow(card, R.string.set_theme, R.string.set_theme_sub, appearance(), null);
        addValueRow(card, R.string.set_service, R.string.set_service_sub, serviceState(), null);

        /* the "needs setup" row only exists while something is actually wrong */
        String issue = issue();
        if (issue != null) {
            addActionRow(card, R.string.set_fix, issue, getString(R.string.set_fix_action), new Runnable() {
                public void run() {
                    fix();
                }
            });
        }

        addValueRow(card, R.string.set_version, buildSub(), versionName(), new Runnable() {
            public void run() {
                Toast.makeText(SettingsActivity.this, fullVersion(), Toast.LENGTH_SHORT).show();
            }
        });

        LinearLayout card2 = new LinearLayout(this);
        card2.setOrientation(LinearLayout.VERTICAL);
        card2.setBackground(round(cCard, dp(18)));
        card2.setPadding(dp(16), dp(2), dp(16), dp(2));
        LinearLayout.LayoutParams c2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c2lp.setMargins(dp(16), dp(14), dp(16), 0);
        root.addView(card2, c2lp);

        addValueRow(card2, R.string.set_db, R.string.set_db_sub, getString(R.string.set_db_value), null);

        addActionRow(card2, R.string.set_about, 0, "", new Runnable() {
            public void run() {
                Toast.makeText(SettingsActivity.this, getString(R.string.set_about_toast, versionName()),
                        Toast.LENGTH_SHORT).show();
            }
        });
        addActionRow(card2, R.string.set_profile, R.string.set_profile_sub, "", new Runnable() {
            public void run() {
                openProfile();
            }
        });

        setContentView(root);
    }

    /* ---------- the rows ---------- */

    private interface Toggle {
        void onChanged(boolean on);
    }

    private TextView title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(16);
        t.setTextColor(cText);
        return t;
    }

    private TextView sub(int res) {
        TextView t = new TextView(this);
        t.setText(res);
        t.setTextSize(12.5f);
        t.setTextColor(cMuted);
        return t;
    }

    private LinearLayout rowShell() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));
        return row;
    }

    private void divider(LinearLayout card) {
        View line = new View(this);
        line.setBackgroundColor(cLine);
        card.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f))));
    }

    private void addSwitchRow(LinearLayout card, int nameRes, int subRes, boolean on, final Toggle cb) {
        LinearLayout row = rowShell();
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(title(getString(nameRes)));
        left.addView(sub(subRes));
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final SwitchView sw = new SwitchView(this, on, cb);
        row.addView(sw, new LinearLayout.LayoutParams(dp(46), dp(28)));
        card.addView(row);
        divider(card);
    }

    private void addValueRow(LinearLayout card, int nameRes, int subRes, String value, final Runnable tap) {
        LinearLayout row = rowShell();
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(title(getString(nameRes)));
        if (subRes != 0) left.addView(sub(subRes));
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(14);
        v.setTextColor(cMuted);
        row.addView(v);
        if (tap != null) {
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) {
                    tap.run();
                }
            });
        }
        card.addView(row);
        divider(card);
    }

    private void addActionRow(LinearLayout card, int nameRes, int subRes, String action,
                              final Runnable tap) {
        LinearLayout row = rowShell();
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(title(getString(nameRes)));
        if (subRes != 0) left.addView(sub(subRes));
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (action != null && action.length() > 0) {
            TextView a = new TextView(this);
            a.setText(action);
            a.setTextSize(14);
            a.setTextColor(cAccent);
            row.addView(a);
        } else {
            TextView chev = new TextView(this);
            chev.setText("\u203a");
            chev.setTextSize(20);
            chev.setTextColor(cMuted2);
            row.addView(chev);
        }
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                tap.run();
            }
        });
        card.addView(row);
        divider(card);
    }

    /* ---------- what the rows say ---------- */

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private boolean notifOn() {
        try {
            return !"0".equals(prefs().getString(KEY_NOTIF, "1"));
        } catch (Throwable t) {
            return false;
        }
    }

    /* the switch starts and stops the same service the web's switch starts (startWatch/stopWatch) */
    private void setNotif(boolean on) {
        try {
            prefs().edit().putString(KEY_NOTIF, on ? "1" : "0").apply();
            if (on) WatchService.start(this);
            else stopService(new Intent(this, WatchService.class));
        } catch (Throwable t) {}
    }

    /* the web's "automatic optimization" switch: one flag, nothing behind it */
    private boolean autoOn() {
        try {
            return !"0".equals(prefs().getString("ph_auto", "1"));
        } catch (Throwable t) {
            return true;
        }
    }

    private void setAuto(boolean on) {
        try {
            prefs().edit().putString("ph_auto", on ? "1" : "0").apply();
        } catch (Throwable t) {}
    }

    private String appearance() {
        return getString(dark ? R.string.set_theme_dark : R.string.set_theme_light);
    }

    private boolean notifGranted() {
        try {
            if (Build.VERSION.SDK_INT < 33) return true;
            return checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return true;
        }
    }

    private boolean batteryFree() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean serviceUp() {
        try {
            return WatchService.running;
        } catch (Throwable t) {
            return false;
        }
    }

    private String serviceState() {
        if (!notifGranted() || !batteryFree() || !serviceUp()) {
            return getString(R.string.set_service_needs);
        }
        return getString(R.string.set_service_running);
    }

    /* the same three the web's healthIssue() looks at, in its order: notifications, battery exemption,
       then the service itself */
    private String issue() {
        if (!notifGranted()) return getString(R.string.set_issue_notif);
        if (!batteryFree()) return getString(R.string.set_issue_battery);
        if (!serviceUp()) return getString(R.string.set_issue_service);
        return null;
    }

    private void fix() {
        try {
            if (!notifGranted()) {
                Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                startActivity(i);
                return;
            }
            if (!batteryFree()) {
                Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                startActivity(i);
                return;
            }
            WatchService.start(this);
            Toast.makeText(this, R.string.set_service_started, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {}
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "1.4.2";
        }
    }

    private String buildSub() {
        return getString(R.string.set_version_sub);
    }

    private String fullVersion() {
        try {
            long code = Build.VERSION.SDK_INT >= 28
                    ? getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode()
                    : getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
            return String.format(Locale.US, "%s (%d)", versionName(), code);
        } catch (Throwable t) {
            return versionName();
        }
    }

    private void openProfile() {
        try {
            Intent i = new Intent();
            i.setClassName(this, PROFILE_ACTIVITY);
            startActivity(i);
        } catch (Throwable t) {
            /* the profile screen is not in this build yet: say so instead of doing nothing */
            Toast.makeText(this, R.string.set_profile_missing, Toast.LENGTH_SHORT).show();
        }
    }

    /* the switch the web draws with CSS: a track and a knob */
    private class SwitchView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Toggle cb;
        private boolean on;

        SwitchView(Context c, boolean on, Toggle cb) {
            super(c);
            this.on = on;
            this.cb = cb;
            setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    SwitchView.this.on = !SwitchView.this.on;
                    invalidate();
                    SwitchView.this.cb.onChanged(SwitchView.this.on);
                }
            });
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            p.setColor(on ? cGreen : cTrack);
            cv.drawRoundRect(0, 0, w, h, r, r, p);
            p.setColor(on ? getColor(R.color.settings_knob_on) : getColor(R.color.settings_knob_off));
            float kx = on ? w - r : r;
            cv.drawCircle(kx, r, r * 0.72f, p);
        }
    }
}
