package com.devicehealth.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;


import java.util.Locale;

/* OURS: the native settings screen - the page's own settings screen (src/index.html lines
   157-179) with its handlers (src/app.js lines 1614-1657, 709-743, 10756-10768).

   It is the screen the app uses: the page's settings button calls MainActivity's
   openNativeSettings() bridge, and the page paints its own settings screen only when that bridge
   is not there (a browser). See android/NATIVE-SETTINGS.md.

   Nothing about how the app behaves changes here. The switches write the same two keys the page
   writes, the monitoring row asks the same questions the page asks through the bridge, and the
   two fix buttons open the same system screens the page opens. The look is the app's own. */
public class NativeSettingsActivity extends Activity {

    private static final int REQ_NOTIF = 1301;

    private String origin = "";
    private Switch alertsSwitch;
    private Switch autoSwitch;
    private TextView themeValue;
    private TextView languageValue;
    private TextView serviceValue;
    private TextView pinValue;
    private LinearLayout fixBox;
    private TextView fixTitle;
    private TextView fixWhy;
    private TextView fixBtn;

    private int accent;
    private int textColor;
    private int subColor;
    private int cardColor;
    private int borderColor;
    private int errorColor;

    @Override
    protected void onCreate(Bundle b) {
        com.devicehealth.app.Perf.screen(this, "nav.settings");
        super.onCreate(b);
        /* a switched-off area closes before it builds anything (android/FEATURE-FLAGS.md) */
        if (FeatureFlags.guard(this, FeatureFlags.SETTINGS)) {
          return;
        }
        Recents.on(this);
        /* OPAQUE_WINDOW: a native screen covers the page completely - a solid window
           background, so the WebView behind it can never show through a transition */
        try {
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    getResources().getColor(R.color.bg, getTheme())));
        } catch (Throwable t) {}
        if (!NativeSettings.ENABLED) { finish(); return; }

        origin = NativeSettings.originOf(Endpoints.BASE);

        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int bg = night ? 0xFF070B12 : 0xFFF5F7F8;
        cardColor = night ? 0xFF111820 : 0xFFFFFFFF;
        textColor = night ? 0xFFF1F5F7 : 0xFF0F1519;
        subColor = night ? 0xFF8FA1AC : 0xFF6B7A85;
        borderColor = night ? 0xFF26323C : 0xFFE2E8EB;
        errorColor = night ? 0xFFFF6B6B : 0xFFE5484D;
        accent = getColor(R.color.native_accent);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPaddingRelative(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        /* the header: back, the title, and the page's version pill */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(28);
        back.setTextColor(textColor);
        back.setGravity(Gravity.CENTER);
        back.setPaddingRelative(0, 0, dp(12), 0);
        back.setContentDescription(getString(R.string.native_settings_back));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        TextView title = new TextView(this);
        title.setText(R.string.native_settings_title);
        title.setTextSize(20);
        title.setTextColor(textColor);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        TextView pill = new TextView(this);
        pill.setText(BuildConfig.VERSION_NAME);
        pill.setTextSize(11);
        pill.setTextColor(accent);
        pill.setPaddingRelative(dp(10), dp(4), dp(10), dp(4));
        pill.setBackground(round(0x00000000, dp(20), dp(1), accent));
        head.addView(back);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(pill);
        page.addView(head);

        /* card one: the two switches, the appearance and the monitoring service */
        LinearLayout card = card();
        page.addView(card, gap(22));

        alertsSwitch = new Switch(this);
        card.addView(switchRow(getString(R.string.native_settings_alerts), getString(R.string.native_settings_alerts_sub), alertsSwitch), rowGap(0));
        alertsSwitch.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setAlerts(alertsSwitch.isChecked()); }
        });

        autoSwitch = new Switch(this);
        card.addView(switchRow(getString(R.string.native_settings_auto), getString(R.string.native_settings_auto_sub), autoSwitch), rowGap(0));
        autoSwitch.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setAuto(autoSwitch.isChecked()); }
        });

        themeValue = new TextView(this);
        card.addView(valueRow(getString(R.string.native_settings_appearance), getString(R.string.native_settings_appearance_sub), themeValue), rowGap(0));

        /* the phone's language, named in that language. The app follows the device and has no
           switch of its own, the same way the appearance row follows the system theme. */
        languageValue = new TextView(this);
        card.addView(valueRow(getString(R.string.native_settings_language), getString(R.string.native_settings_language_sub), languageValue), rowGap(0));

        serviceValue = new TextView(this);
        /* The row is a tap target, not a label. What it opens is what the setup card below it
           opens - the notification settings when notifications are the problem, the battery
           exemption when the battery is - and when nothing is wrong it opens this app's own
           notification settings, so the row is never a dead tap. */
        LinearLayout serviceRow = valueRow(getString(R.string.native_settings_service),
                getString(R.string.native_settings_service_sub), serviceValue);
        serviceRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (NativeSettings.issue(NativeSettings.health(NativeSettingsActivity.this))
                        == NativeSettings.ISSUE_NONE) {
                    openNotificationSettings();
                    return;
                }
                fix();
            }
        });
        card.addView(serviceRow, rowGap(0));

        /* the app's own lock: the same PIN the hidden entry asks for, set or changed from here.
           One record, one writer: PinStore, on this phone. */
        pinValue = new TextView(this);
        LinearLayout pinRow = valueRow(getString(R.string.native_settings_pin),
                getString(R.string.native_settings_pin_sub), pinValue);
        pinRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                /* the PIN is the account's: without a session there is nothing to set it against,
                   which is the sentence the alerts row uses for the same case */
                if (!PinServer.hasSession(NativeSettingsActivity.this)) {
                    toast(R.string.native_settings_session);
                    return;
                }
                NativeSettings.startPin(NativeSettingsActivity.this);
            }
        });
        card.addView(pinRow, rowGap(0));

        /* No account row here (his decision, 12:17): the account screen opens from the chat's own
           settings, and this screen has no row for it. */
        /* the row that only appears when the monitoring service needs something */
        fixBox = new LinearLayout(this);
        fixBox.setOrientation(LinearLayout.VERTICAL);
        fixBox.setPaddingRelative(dp(18), dp(14), dp(18), dp(14));
        fixBox.setBackground(round(night ? 0xFF1A232C : 0xFFF7F9FA, dp(14), dp(1), borderColor));
        fixBox.setVisibility(View.GONE);
        fixTitle = new TextView(this);
        fixTitle.setText(R.string.native_settings_needs_setup);
        fixTitle.setTextSize(15);
        fixTitle.setTextColor(textColor);
        fixWhy = new TextView(this);
        fixWhy.setTextSize(12);
        fixWhy.setTextColor(subColor);
        fixWhy.setPaddingRelative(0, dp(4), 0, 0);
        fixBtn = new TextView(this);
        fixBtn.setTextSize(13);
        fixBtn.setTextColor(accent);
        fixBtn.setPaddingRelative(0, dp(10), 0, 0);
        fixBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { fix(); }
        });
        fixBox.addView(fixTitle);
        fixBox.addView(fixWhy);
        fixBox.addView(fixBtn);
        card.addView(fixBox, rowGap(8));

        /* card two: the version and the database, as the page shows them */
        LinearLayout card2 = card();
        page.addView(card2, gap(14));

        final TextView verValue = new TextView(this);
        /* the build's own numbers, read from BuildConfig: a version written into this file is the
           one thing on the screen that can silently disagree with the APK it sits in */
        final String full = BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")";
        /* the page shows the disguised name with the real build number, and the full name on a tap
           (src/app.js lines 10756-10768) */
        verValue.setText(full);
        LinearLayout verRow = valueRow(getString(R.string.native_settings_version),
                getString(R.string.native_settings_build) + " " + BuildConfig.VERSION_CODE, verValue);
        verRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { Toast.makeText(NativeSettingsActivity.this, full, Toast.LENGTH_SHORT).show(); }
        });
        card2.addView(verRow, rowGap(0));

        /* The report row: one more row on this screen, which is all it is meant to look like. What
           it opens is the whole record of a run - build, device, trace, errors, the last crash -
           with one button that writes it to a file and hands it to the share sheet, so a failure
           stops being something a person copies off the screen by hand. */
        TextView reportValue = new TextView(this);
        reportValue.setText(R.string.native_settings_report_value);
        LinearLayout reportRow = valueRow(getString(R.string.native_settings_report),
                getString(R.string.native_settings_report_sub), reportValue);
        reportRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(NativeSettingsActivity.this, DiagActivity.class));
                    overridePendingTransition(0, 0);
                } catch (Throwable t) {
                    /* a row that opens nothing has to say so in the log, or it is a dead tap */
                    android.util.Log.e("NativeSettings", "the report screen did not start", t);
                    Toast.makeText(NativeSettingsActivity.this, R.string.diag_failed, Toast.LENGTH_SHORT).show();
                }
            }
        });
        card2.addView(reportRow, rowGap(0));

        TextView dbValue = new TextView(this);
        dbValue.setText(R.string.native_settings_db_val);
        card2.addView(valueRow(getString(R.string.native_settings_db), getString(R.string.native_settings_db_sub), dbValue), rowGap(0));

        TextView about = new TextView(this);
        about.setText(R.string.native_settings_about);
        about.setTextSize(15);
        about.setTextColor(accent);
        about.setGravity(Gravity.CENTER);
        about.setPaddingRelative(dp(18), dp(16), dp(18), dp(16));
        about.setBackground(round(cardColor, dp(14), dp(1), borderColor));
        about.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { Toast.makeText(NativeSettingsActivity.this, getString(R.string.native_settings_about_toast, BuildConfig.VERSION_NAME), Toast.LENGTH_SHORT).show(); }
        });
        page.addView(about, gap(14));

        setContentView(scroll);

        alertsSwitch.setChecked(NativeSettings.alertsOn(this));
        autoSwitch.setChecked(NativeSettings.autoOn(this));
        themeValue.setText(night ? R.string.native_settings_dark : R.string.native_settings_light);
        languageValue.setText(deviceLanguage());
        paintService();
        paintPin();
    }

    /* ---------- the pieces ---------- */

    private GradientDrawable round(int fill, int radius, int stroke, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radius);
        d.setColor(fill);
        if (stroke > 0) d.setStroke(stroke, strokeColor);
        return d;
    }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        return lp;
    }

    private LinearLayout.LayoutParams rowGap(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        return lp;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPaddingRelative(dp(18), dp(6), dp(18), dp(6));
        c.setBackground(round(cardColor, dp(18), dp(1), borderColor));
        return c;
    }

    private LinearLayout switchRow(CharSequence titleText, CharSequence subText, View control) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(0, dp(12), 0, dp(12));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(titleText);
        t.setTextSize(15);
        t.setTextColor(textColor);
        TextView s = new TextView(this);
        s.setText(subText);
        s.setTextSize(12);
        s.setTextColor(subColor);
        texts.addView(t);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(control);
        return row;
    }

    private LinearLayout valueRow(CharSequence titleText, CharSequence subText, TextView value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(0, dp(12), 0, dp(12));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(titleText);
        t.setTextSize(15);
        t.setTextColor(textColor);
        TextView s = new TextView(this);
        s.setText(subText);
        s.setTextSize(12);
        s.setTextColor(subColor);
        texts.addView(t);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        value.setTextSize(13);
        value.setTextColor(subColor);
        row.addView(value);
        return row;
    }

    /* ---------- the switches ---------- */

    /* the page's notifSwitch (src/app.js lines 1624-1638): on asks for the notification
       permission and starts the watch, off stops it, and the key remembers which */
    private void setAlerts(boolean on) {
        if (on) {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
            }
            String token = NativeSettings.read(this, NativeSettings.KEY_TOKEN);
            if (token.length() == 0) {
                alertsSwitch.setChecked(false);
                toast(R.string.native_settings_session);
                return;
            }
            if (!NativeSettings.write(this, NativeSettings.KEY_NOTIF, "1")) {
                alertsSwitch.setChecked(false);
                toast(R.string.native_settings_store_failed);
                return;
            }
            NativeSettings.startWatch(this, token, Endpoints.BASE);
            toast(R.string.native_settings_alerts_on);
            paintServiceSoon();
            return;
        }
        NativeSettings.write(this, NativeSettings.KEY_NOTIF, "0");
        NativeSettings.stopWatch(this);
        toast(R.string.native_settings_alerts_off);
        paintServiceSoon();
    }

    private void setAuto(boolean on) {
        if (!NativeSettings.write(this, NativeSettings.KEY_AUTO, on ? "1" : "0")) {
            autoSwitch.setChecked(!on);
            toast(R.string.native_settings_store_failed);
        }
    }

    /* ---------- the lock row ---------- */

    /* The phone's own record first, then the account: a PIN set from the page before this phone
       mirrored it is still a PIN, so the server's answer replaces the row's value when it comes.
       No answer (NULL) leaves the phone's own record standing, which is the safe way round. */
    private void paintPin() {
        if (pinValue == null) return;
        pinValue.setText(PinStore.has(this)
                ? R.string.native_settings_pin_set : R.string.native_settings_pin_unset);
        if (!PinServer.hasSession(this)) return;
        new Thread(new Runnable() {
            public void run() {
                final Boolean has = PinServer.hasPinOnAccount(NativeSettingsActivity.this);
                if (has == null) return;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (pinValue == null) return;
                        pinValue.setText(has.booleanValue()
                                ? R.string.native_settings_pin_set : R.string.native_settings_pin_unset);
                    }
                });
            }
        }).start();
    }

    /* ---------- the monitoring row ---------- */

    private void paintService() {
        NativeSettings.Health h = NativeSettings.health(this);
        int issue = NativeSettings.issue(h);
        serviceValue.setText(issue == NativeSettings.ISSUE_NONE
                ? R.string.native_settings_running : R.string.native_settings_needs_setup);
        if (issue == NativeSettings.ISSUE_NONE) {
            fixBox.setVisibility(View.GONE);
            return;
        }
        fixBox.setVisibility(View.VISIBLE);
        if (issue == NativeSettings.ISSUE_NOTIF) {
            fixWhy.setText(R.string.native_settings_notif_off_msg);
            fixBtn.setText(R.string.native_settings_notif_off_act);
        } else if (issue == NativeSettings.ISSUE_BATTERY) {
            fixWhy.setText(R.string.native_settings_battery_msg);
            fixBtn.setText(R.string.native_settings_battery_act);
        } else {
            /* the page picks its sentence from how long ago the drain alarm last ran */
            fixWhy.setText(h.alarm >= 0 && h.alarm <= 20
                    ? R.string.native_settings_service_fast : R.string.native_settings_service_slow);
            fixBtn.setText(R.string.native_settings_start_it);
        }
    }

    /* the page repaints two seconds after a fix is asked for (src/app.js line 739) */
    private void paintServiceSoon() {
        new android.os.Handler(getMainLooper()).postDelayed(new Runnable() {
            public void run() { paintService(); }
        }, 2000);
    }

    private void fix() {
        int issue = NativeSettings.issue(NativeSettings.health(this));
        if (issue == NativeSettings.ISSUE_SERVICE) {
            String token = NativeSettings.read(this, NativeSettings.KEY_TOKEN);
            if (token.length() == 0) { toast(R.string.native_settings_session); return; }
            NativeSettings.startWatch(this, token, Endpoints.BASE);
            paintServiceSoon();
            return;
        }
        if (issue == NativeSettings.ISSUE_NOTIF) {
            openNotificationSettings();
            return;
        }
        if (issue == NativeSettings.ISSUE_BATTERY) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            } catch (Exception e) {}
            try {
                Intent i2 = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                i2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i2);
            } catch (Exception e) {}
        }
    }

    /* This app's notification settings in the system: the screen the setup card's button opens,
       and the one the service row opens when nothing is wrong. If the system will not resolve it,
       the app's own page in the system settings is the same place one step out, so the tap still
       lands somewhere. */
    private void openNotificationSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Exception e) {}
        try {
            Intent i2 = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i2.setData(Uri.parse("package:" + getPackageName()));
            i2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i2);
        } catch (Exception e) {}
    }

    private void toast(int res) {
        Toast.makeText(this, getString(res), Toast.LENGTH_SHORT).show();
    }

    /* the language the phone is set to, named in its own language: Arabic on an Arabic phone,
       English on an English one, whatever language the app is painting in */
    private String deviceLanguage() {
        Locale l = getResources().getConfiguration().getLocales().get(0);
        if (l == null) return "";
        String name = l.getDisplayLanguage(l);
        return name == null || name.length() == 0 ? l.getLanguage() : name;
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

        @Override
        protected void onPause() {
            super.onPause();
            Recents.hide(this);
        }

        @Override
        protected void onResume() {
            super.onResume();
            Recents.show(this);
            /* back from the PIN screen: the row says what the phone now holds */
            paintPin();
        }
}
