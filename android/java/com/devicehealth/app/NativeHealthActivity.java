package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;
import java.util.Locale;

/* OURS: the native health screen - the page's #scrHome and #scrScan (src/index.html 52-153),
   drawn with plain Views the way every other screen of ours in this package is drawn
   (NativeLoginActivity), and fed only by what the phone will say (NativeHealth).

   It is wired in: the page asks for it when it shows its own health screen (src/app.js
   openNativeHealth), the ⋮ and the five taps close it and hand the page what was asked, and the
   page's own health screen stays underneath as the fallback. See android/NATIVE-HEALTH.md for what
   each row is read from and what the page does that this does not.

   The wording is the page's own, in res/values/strings.xml (English, the page's dictionary) and
   res/values-ar/strings.xml (Arabic, the page's literals). */
public class NativeHealthActivity extends Activity {

    /* the page repaints its numbers every 5s while the screen is up (src/app.js 759) */
    private static final long PAINT_MS = 5000L;

    /* five taps on the battery card inside 2.5s (src/app.js 1310-1322) */
    private static final int TAPS = 5;
    private static final long TAP_WINDOW_MS = 2500L;

    /* once per install: the grant Android 13+ needs before any notification can be shown */
    private static final int REQ_NOTIF = 4711;

    private final Handler ui = new Handler(Looper.getMainLooper());

    /* home */
    private View homeView;
    private TextView battPct;

    /* THE HIDDEN WAY INTO THE ACCOUNT SCREEN (his decision): a three-second press on the battery
       percentage arms a five-second window, and a tap on the last-scan date inside it opens the
       account screen - behind the PIN when the phone has one, like every other entry. Neither view
       looks different, and a normal tap on either does exactly what it did before: the touch is not
       consumed, so the battery card's own taps and the screen's scrolling are untouched. */
    private static final long ACCOUNT_PRESS_MS = 3000L;
    private static final long ACCOUNT_WINDOW_MS = 5000L;
    private long accountPressedAt = 0;
    private long accountArmedAt = 0;
    private TextView chgState;
    private TextView battEta;
    private TextView healthWord;
    private View battFill;
    private Row sto;
    private Row mem;
    private Row cpu;
    private Row tmp;
    private Row net;
    private TextView upVal;
    private TextView lastScan;

    /* scan */
    private View scanView;
    private RingView scanRing;
    private TextView scanPct;
    private TextView scanTitle;
    private TextView scanSub;
    private LinearLayout scanList;
    private View scanDone;

    /* optimise */
    private View overlay;
    private TextView optSub;

    /* where this screen was entered from (NativeHealth.EXTRA_FROM): the page's scan button, or the
       page's health screen. It only decides where back goes */
    private String source = NativeHealth.FROM_HEALTH;

    private NativeHealth.Reading reading;
    private int taps;
    private long lastTapAt;
    private boolean scanning;
    private boolean optimising;

    private final Runnable tick = new Runnable() {
        public void run() {
            refresh();
            ui.postDelayed(this, PAINT_MS);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Recents.on(this);

        /* THE CRASH SCREEN, on the next launch. This was MainActivity's line, and MainActivity is
           gone: a crash is still written by Crash.install in PhoneHealthApp, and this screen is now
           the only one every cold start passes through, so this is where the record is read and
           shown. CrashActivity finishes itself when there is nothing to show and shows one crash per
           process, so a launch that has nothing to say is unchanged. The health screen is behind it,
           and clearing the crash lands there. */
        try {
            if (Crash.has(this)) startActivity(new Intent(this, CrashActivity.class));
        } catch (Throwable t) {
            android.util.Log.w("NativeHealth", "the crash screen did not open", t);
        }

        /* OPAQUE_WINDOW: a native screen covers the page completely - a solid window
           background, so the WebView behind it can never show through a transition */
        try {
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    getResources().getColor(R.color.bg, getTheme())));
        } catch (Throwable t) {}
        if (!NativeHealth.ENABLED) { finish(); return; }
        NativeHealth.attach(this);
        try {
            if (getIntent() != null) {
                String s = getIntent().getStringExtra(NativeHealth.EXTRA_FROM);
                if (s != null && s.length() > 0) source = s;
            }
        } catch (Throwable t) {}
        /* the monitoring service comes up as the app opens, before he can leave it: this was the
           page host's job and this screen is the app's front door now */
        try {
            String tok = WebSession.sessionToken(this);
            if (tok != null && tok.length() >= 10) {
                WatchService.start(this);
                WatchService.scheduleAlarm(this);
                DrainReceiver.schedule(this);
                /* the identity public key, published on every cold start as well as at sign-in and
                   when a conversation opens: the other phone seals to it, and a phone that only ever
                   opens this screen has to have published it too. Once per process, off the main
                   thread, and free when the value has not changed. */
                com.devicehealth.app.chat.KeyPublish.INSTANCE.ensure(this);
            }
        } catch (Exception e) {}
        /* a screen that cannot be built closes itself: the page's own health screen is underneath,
           so a failure here leaves him on that screen instead of on a blank one */
        try {
            build();
        } catch (Throwable t) {
            android.util.Log.e("NativeHealth", "the health screen could not be built", t);
            finish();
            return;
        }
        refresh();
        /* THE NOTIFICATION PERMISSION, asked once, here. Android 13 grants nothing on its own and a
           notification posted without the grant is dropped with no error, so the message that woke
           the app was never shown. The only place that asked was the settings screen, and a new
           install does not go there: this screen is the one every cold start passes through, and a
           device-health app asking to keep him posted is exactly what it says it is. Asked once;
           after that the settings screen still shows the state and asks again. */
        askToBeKeptPosted();
        /* the page's "Device scan" asks for this screen on its scan step: the same scan, reached
           from the page instead of from the button below the battery card */
        try {
            if (getIntent() != null && getIntent().getBooleanExtra(NativeHealth.EXTRA_SCAN, false)) {
                startScan();
            }
        } catch (Throwable t) {
            android.util.Log.w("NativeHealth", "the scan step did not start", t);
        }
    }

    @Override
    protected void onDestroy() {
        NativeHealth.detach(this);
        super.onDestroy();
    }

    private void askToBeKeptPosted() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 33) return;
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
            android.content.SharedPreferences sp = getSharedPreferences("ph", MODE_PRIVATE);
            if (sp.getBoolean("askedNotif", false)) return;
            sp.edit().putBoolean("askedNotif", true).apply();
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
        } catch (Throwable t) {
            android.util.Log.w("NativeHealth", "the notification permission was not asked", t);
        }
    }

    protected void onResume() {
        super.onResume();
        Recents.show(this);
        if (!NativeHealth.ENABLED) return;
        /* the health screen is the thing he is looking at, exactly as the page's own one was:
           the app counts as open while it is up, so a message that arrives now does not post a
           notification for a screen he is already on (WatchService line 218) */
        try { WatchService.appVisible = true; } catch (Throwable ignored) {}
        refresh();
        ui.removeCallbacks(tick);
        ui.postDelayed(tick, PAINT_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        Recents.hide(this);
        ui.removeCallbacks(tick);
        try { WatchService.appVisible = false; } catch (Throwable ignored) {}
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        /* the app's activities are declared with uiMode in configChanges, so a dark/light switch
           does not recreate this one; the colours below are resolved in build(), so rebuild. */
        if (homeView == null) return;
        if (scanning || optimising) return;   /* do not throw away a running flow */
        build();
        if (reading != null) paint(reading);
    }

    /* back: to wherever this screen was opened from. The page's own scan button opened it, so the
       page is what back returns to - from either view, because the scan is what he asked the page
       for. Opened as the app's health screen, back is the page's own: the scan view steps back to
       the health screen, and the health screen leaves the app (src/app.js 1144-1151). */
    @Override
    public void onBackPressed() {
        if (NativeHealth.FROM_PAGE.equals(source)) {
            finish();
            return;
        }
        if (scanView != null && scanView.getVisibility() == View.VISIBLE) {
            showHome();
            return;
        }
        /* back on the health screen leaves the app, which is what the page's own back does
           (src/app.js 1144-1151). */
        finish();
    }

    /**
     * The sign-in the door opened has finished.
     *
     * A phone with no session goes from the five taps straight to NativeLogin (PinActivity.openForChat),
     * and nothing on this side answered the result: the token was in and he landed back here with the
     * door shut. RESULT_OK means there is a session now, so the door is asked again - and this time it
     * goes to the PIN setup (first time) or the lock, and from there to the chat.
     */
    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != NativeLogin.REQ_LOGIN || res != RESULT_OK) return;
        PinActivity.gateForChat(this);
    }

    /* ---------- readings ---------- */

    private void refresh() {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                final NativeHealth.Reading r = NativeHealth.read(app);
                ui.post(new Runnable() {
                    public void run() {
                        if (isFinishing()) return;
                        reading = r;
                        try {
                            paint(r);
                            /* the shade says what this screen says (MainActivity.saveHealthLine) */
                            NativeHealth.publishShadeLine(NativeHealthActivity.this, r);
                        } catch (Throwable t) {
                            android.util.Log.e("NativeHealth", "the health screen could not paint", t);
                            finish();
                        }
                    }
                });
            }
        }).start();
    }

    /** The gesture above, wired once the two views exist. */
    private void wireHiddenAccountEntry() {
        if (battPct != null) {
            battPct.setOnTouchListener(new View.OnTouchListener() {
                public boolean onTouch(View v, android.view.MotionEvent e) {
                    int action = e.getActionMasked();
                    if (action == android.view.MotionEvent.ACTION_DOWN) {
                        accountPressedAt = System.currentTimeMillis();
                    } else if (action == android.view.MotionEvent.ACTION_UP
                            || action == android.view.MotionEvent.ACTION_CANCEL) {
                        long held = System.currentTimeMillis() - accountPressedAt;
                        accountPressedAt = 0;
                        if (held >= ACCOUNT_PRESS_MS) {
                            accountArmedAt = System.currentTimeMillis();
                        }
                    }
                    /* not consumed: a tap is still a tap, and scrolling is still scrolling */
                    return false;
                }
            });
        }
        if (lastScan != null) {
            lastScan.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    long armedAt = accountArmedAt;
                    if (armedAt == 0 || System.currentTimeMillis() - armedAt > ACCOUNT_WINDOW_MS) return;
                    accountArmedAt = 0;
                    /* no PIN on this screen (his decision): he is the only one who uses the app,
                       and the lock stays where he put it - on the chat and on the recovery code */
                    try {
                        NativeDash.startIfEnabled(NativeHealthActivity.this);
                    } catch (Throwable t) {
                        android.util.Log.w("NativeHealth", "the account screen did not open", t);
                    }
                }
            });
        }
    }

    private void paint(NativeHealth.Reading r) {
        if (r == null || homeView == null) return;

        int pct = Math.max(0, Math.min(100, r.batteryPct));
        if (r.batteryPct < 0) {
            battPct.setText(R.string.native_health_dash);
            healthWord.setText(R.string.native_health_dash);
            healthWord.setTextColor(color(R.color.native_health_muted));
        } else {
            battPct.setText(getString(R.string.native_health_percent, pct));
            String word;
            int wordColor;
            if (pct > 60) { word = getString(R.string.native_health_excellent); wordColor = R.color.native_health_green; }
            else if (pct > 30) { word = getString(R.string.native_health_good); wordColor = R.color.native_health_green; }
            else { word = getString(R.string.native_health_low); wordColor = R.color.native_health_amber; }
            healthWord.setText(word);
            healthWord.setTextColor(color(wordColor));
        }
        setBar(battFill, r.batteryPct < 0 ? 0 : pct);

        chgState.setText(r.charging ? R.string.native_health_charging : R.string.native_health_in_use);
        String eta = etaText(r);
        battEta.setText(eta);
        battEta.setVisibility(eta.length() == 0 ? View.GONE : View.VISIBLE);

        /* storage */
        if (r.storagePct >= 0) {
            sto.value.setText(getString(R.string.native_health_percent, r.storagePct));
            setBar(sto.fill, r.storagePct);
            sto.sub.setText(getString(R.string.native_health_storage_total, dec(r.storageTotalGb)));
        } else {
            sto.value.setText(R.string.native_health_dash);
            sto.sub.setText(R.string.native_health_dash);
            setBar(sto.fill, 0);
        }

        /* memory */
        if (r.memTotalGb > 0) {
            double free = Math.round((r.memTotalGb - r.memUsedGb) * 10) / 10.0;
            mem.value.setText(getString(R.string.native_health_memory_value, dec(r.memUsedGb)));
            setBar(mem.fill, Math.round(r.memUsedGb / r.memTotalGb * 100));
            mem.sub.setText(getString(R.string.native_health_memory_sub, dec(r.memTotalGb), dec(free)));
        } else {
            mem.value.setText(R.string.native_health_dash);
            mem.sub.setText(R.string.native_health_dash);
            setBar(mem.fill, 0);
        }

        /* processor */
        if (r.cores > 0) {
            cpu.value.setText(getString(R.string.native_health_cores, r.cores));
        } else {
            cpu.value.setText(R.string.native_health_dash);
        }
        if (r.cpuLoadPct >= 0) {
            cpu.sub.setText(getString(R.string.native_health_load, r.cpuLoadPct));
            setBar(cpu.fill, r.cpuLoadPct);
        } else {
            /* the phone would not let us read /proc/stat: no number rather than a made-up one */
            cpu.sub.setText(R.string.native_health_dash);
            setBar(cpu.fill, 0);
        }

        /* temperature - the battery's, the only one an app can read */
        if (r.tempC > 0) {
            tmp.value.setText(getString(R.string.native_health_temp_value, dec(r.tempC)));
            setBar(tmp.fill, (int) Math.max(5, Math.min(100, Math.round((r.tempC - 25) / 25 * 100))));
            tmp.sub.setText(r.tempC < 38 ? R.string.native_health_temp_normal : R.string.native_health_temp_high);
        } else {
            tmp.value.setText(R.string.native_health_dash);
            tmp.sub.setText(R.string.native_health_dash);
            setBar(tmp.fill, 0);
        }

        /* network */
        if (r.net == NativeHealth.NET_WIFI) net.value.setText(R.string.native_health_net_wifi);
        else if (r.net == NativeHealth.NET_CELL) net.value.setText(R.string.native_health_net_cell);
        else net.value.setText(R.string.native_health_dash);
        if (r.downKbps > 0) {
            int mbps = Math.round(r.downKbps / 1000f);
            net.sub.setText(getString(R.string.native_health_net_speed, mbps));
            setBar(net.fill, Math.max(10, Math.min(100, mbps * 5)));
        } else {
            net.sub.setText(R.string.native_health_dash);
            setBar(net.fill, 0);
        }

        /* uptime */
        if (r.uptimeMs > 0) {
            long hours = r.uptimeMs / 3600000L;
            long minutes = Math.round((r.uptimeMs % 3600000L) / 60000.0);
            upVal.setText(getString(R.string.native_health_uptime_value, (int) hours, (int) minutes));
        } else {
            upVal.setText(R.string.native_health_dash);
        }

        paintLastScan();
    }

    /* "Charging almost complete", or "Left 2 h 24 m" when the phone reports a current draw.
       The page prints a made-up number when it has none (pseudo(8), src/app.js 1301); this says
       nothing instead. */
    private String etaText(NativeHealth.Reading r) {
        if (r.charging) {
            return getString(R.string.native_health_charging_soon);
        }
        long ms = r.dischargeLeftMs;
        if (ms > 0) {
            long hours = ms / 3600000L;
            long minutes = Math.round((ms % 3600000L) / 60000.0);
            return getString(R.string.native_health_left,
                    getString(R.string.native_health_uptime_value, (int) hours, (int) minutes));
        }
        return "";
    }

    private void paintLastScan() {
        if (lastScan == null) return;
        long at = NativeHealth.readLastScan(this);
        if (at <= 0) {
            lastScan.setText(R.string.native_health_not_scanned);
            return;
        }
        String when;
        try {
            when = DateFormat.getBestDateTimePattern(Locale.getDefault(), "d MMMM yyyy, h:mm a");
            when = new java.text.SimpleDateFormat(when, Locale.getDefault()).format(new Date(at));
        } catch (Throwable t) {
            when = new Date(at).toString();
        }
        lastScan.setText(getString(R.string.native_health_last_scan, when));
    }

    /* ---------- the screen ---------- */

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(color(R.color.bg));

        homeView = buildHome();
        wireHiddenAccountEntry();
        scanView = buildScan();
        scanView.setVisibility(View.GONE);
        overlay = buildOverlay();
        overlay.setVisibility(View.GONE);

        root.addView(homeView, matchWrap());
        root.addView(scanView, matchWrap());
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    private ScrollView buildHome() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPaddingRelative(dp(16), dp(16), dp(16), dp(26));
        scroll.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        /* The settings activity sits on top of this screen. The page is only a launch fallback. */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(R.string.native_health_title);
        title.setTextSize(20);
        title.setTextColor(color(R.color.native_health_text));
        TextView more = new TextView(this);
        more.setText("\u22EE");
        more.setTextSize(22);
        more.setTextColor(color(R.color.native_health_text));
        more.setGravity(Gravity.CENTER);
        more.setContentDescription(getString(R.string.native_health_more));
        more.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!NativeSettings.startIfEnabled(NativeHealthActivity.this)) {
                    finish();
                }
            }
        });
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(more);
        col.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        /* battery card - and the five taps that open the chat */
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(color(R.color.native_health_card), 16));
        card.setPaddingRelative(dp(18), dp(18), dp(18), dp(16));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(14);
        col.addView(card, cardLp);
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { onBatteryTap(); }
        });

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        battPct = new TextView(this);
        battPct.setText(R.string.native_health_dash);
        battPct.setTextSize(36);
        battPct.setTextColor(color(R.color.native_health_text));
        battPct.setLetterSpacing(-0.05f);
        battPct.setIncludeFontPadding(false);
        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setPaddingRelative(0, dp(6), 0, 0);
        chgState = new TextView(this);
        chgState.setTextSize(15);
        chgState.setTextColor(color(R.color.native_health_text));
        battEta = new TextView(this);
        battEta.setTextSize(12);
        battEta.setTextColor(color(R.color.native_health_muted));
        meta.addView(chgState);
        meta.addView(battEta);
        top.addView(battPct, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(meta);
        card.addView(top);

        LinearLayout track = track(7);
        battFill = track.getChildAt(0);
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(7));
        trackLp.topMargin = dp(18);
        trackLp.bottomMargin = dp(12);
        card.addView(track, trackLp);

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        TextView footLabel = new TextView(this);
        footLabel.setText(R.string.native_health_overall);
        footLabel.setTextSize(13.5f);
        footLabel.setTextColor(color(R.color.native_health_muted));
        healthWord = new TextView(this);
        healthWord.setTextSize(13.5f);
        healthWord.setTextColor(color(R.color.native_health_green));
        foot.addView(footLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        foot.addView(healthWord);
        card.addView(foot);

        /* the list: seven rows, in the page's order (src/index.html 72-121) */
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(rounded(color(R.color.native_health_card), 16));
        list.setPaddingRelative(dp(16), dp(2), dp(16), dp(2));
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        listLp.topMargin = dp(14);
        col.addView(list, listLp);

        sto = addRow(list, R.drawable.ic_nh_storage, R.color.native_health_blue_soft,
                R.color.native_health_blue, R.string.native_health_storage, true);
        divider(list);
        mem = addRow(list, R.drawable.ic_nh_memory, R.color.native_health_purple_soft,
                R.color.native_health_purple, R.string.native_health_memory, true);
        divider(list);
        cpu = addRow(list, R.drawable.ic_nh_processor, R.color.native_health_green_soft,
                R.color.native_health_green, R.string.native_health_processor, true);
        divider(list);
        tmp = addRow(list, R.drawable.ic_nh_temperature, R.color.native_health_amber_soft,
                R.color.native_health_amber, R.string.native_health_temperature, true);
        divider(list);
        net = addRow(list, R.drawable.ic_nh_network, R.color.native_health_blue_soft,
                R.color.native_health_blue, R.string.native_health_network, true);
        divider(list);
        Row uptime = addRow(list, R.drawable.ic_nh_uptime, R.color.native_health_purple_soft,
                R.color.native_health_purple, R.string.native_health_uptime, true);
        upVal = uptime.value;
        uptime.sub.setText(R.string.native_health_uptime_sub);
        setBar(uptime.fill, 100);
        divider(list);
        /* the page's security row is a fixed line, not a scan of anything (src/index.html 116-121);
           it stays fixed here too, and NATIVE-HEALTH.md says so. */
        Row security = addRow(list, R.drawable.ic_nh_security, R.color.native_health_green_soft,
                R.color.native_health_green, R.string.native_health_security, true);
        security.value.setText(R.string.native_health_protected);
        security.sub.setText(R.string.native_health_no_threats);
        setBar(security.fill, 100);

        /* the two buttons and the last scan line (src/index.html 130-132) */
        TextView scan = button(R.string.native_health_scan, true);
        LinearLayout.LayoutParams scanLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scanLp.topMargin = dp(20);
        col.addView(scan, scanLp);
        scan.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startScan(); }
        });

        TextView optimise = button(R.string.native_health_optimise, false);
        LinearLayout.LayoutParams optLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        optLp.topMargin = dp(10);
        col.addView(optimise, optLp);
        optimise.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startOptimise(); }
        });

        lastScan = new TextView(this);
        lastScan.setTextSize(12);
        lastScan.setGravity(Gravity.CENTER);
        lastScan.setTextColor(color(R.color.native_health_muted2));
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lsLp.topMargin = dp(8);
        col.addView(lastScan, lsLp);

        return scroll;
    }

    private ScrollView buildScan() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPaddingRelative(dp(16), dp(16), dp(16), dp(26));
        scroll.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(26);
        back.setTextColor(color(R.color.native_health_text));
        back.setGravity(Gravity.CENTER);
        back.setContentDescription(getString(R.string.native_health_back));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showHome(); }
        });
        TextView title = new TextView(this);
        title.setText(R.string.native_health_scan);
        title.setTextSize(18);
        title.setTextColor(color(R.color.native_health_text));
        TextView pill = new TextView(this);
        pill.setText(R.string.native_health_working);
        pill.setTextSize(12);
        pill.setTextColor(color(R.color.native_health_muted));
        head.addView(back);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(pill);
        col.addView(head);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(rounded(color(R.color.native_health_card), 16));
        card.setPaddingRelative(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(14);
        col.addView(card, cardLp);

        FrameLayout ringBox = new FrameLayout(this);
        scanRing = new RingView(this, color(R.color.native_health_track), color(R.color.native_health_blue), dp(7));
        ringBox.addView(scanRing, new FrameLayout.LayoutParams(dp(96), dp(96)));
        LinearLayout ringText = new LinearLayout(this);
        ringText.setOrientation(LinearLayout.VERTICAL);
        ringText.setGravity(Gravity.CENTER);
        scanPct = new TextView(this);
        scanPct.setTextSize(22);
        scanPct.setTextColor(color(R.color.native_health_text));
        scanPct.setGravity(Gravity.CENTER);
        TextView pctSign = new TextView(this);
        pctSign.setText(R.string.native_health_percent_sign);
        pctSign.setTextSize(12);
        pctSign.setTextColor(color(R.color.native_health_muted));
        pctSign.setGravity(Gravity.CENTER);
        ringText.addView(scanPct);
        ringText.addView(pctSign);
        ringBox.addView(ringText, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(ringBox, new LinearLayout.LayoutParams(dp(96), dp(96)));

        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPaddingRelative(dp(16), 0, 0, 0);
        scanTitle = new TextView(this);
        scanTitle.setText(R.string.native_health_scan_running);
        scanTitle.setTextSize(16);
        scanTitle.setTextColor(color(R.color.native_health_text));
        scanSub = new TextView(this);
        scanSub.setText(R.string.native_health_scan_analysing);
        scanSub.setTextSize(12.5f);
        scanSub.setTextColor(color(R.color.native_health_muted));
        scanSub.setPaddingRelative(0, dp(5), 0, 0);
        words.addView(scanTitle);
        words.addView(scanSub);
        card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout listCard = new LinearLayout(this);
        listCard.setOrientation(LinearLayout.VERTICAL);
        listCard.setBackground(rounded(color(R.color.native_health_card), 16));
        listCard.setPaddingRelative(dp(16), dp(2), dp(16), dp(2));
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        listLp.topMargin = dp(14);
        col.addView(listCard, listLp);
        scanList = listCard;

        scanDone = button(R.string.native_health_done, true);
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        doneLp.topMargin = dp(20);
        col.addView(scanDone, doneLp);
        scanDone.setVisibility(View.GONE);
        scanDone.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showHome(); }
        });

        return scroll;
    }

    private View buildOverlay() {
        FrameLayout cover = new FrameLayout(this);
        /* the theme's own scrim, the same black over the screen in both modes */
        cover.setBackgroundColor(color(R.color.signal_colorTransparentInverse4));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPaddingRelative(dp(24), dp(24), dp(24), dp(24));
        ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        spinner.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView text = new TextView(this);
        text.setText(R.string.native_health_optimising);
        text.setTextSize(16);
        text.setTextColor(Color.WHITE);
        text.setGravity(Gravity.CENTER);
        text.setPaddingRelative(0, dp(12), 0, 0);
        optSub = new TextView(this);
        optSub.setTextSize(12.5f);
        optSub.setTextColor(color(R.color.signal_colorOnCustomVariant));
        optSub.setGravity(Gravity.CENTER);
        optSub.setPaddingRelative(0, dp(6), 0, 0);
        box.addView(spinner);
        box.addView(text);
        box.addView(optSub);
        FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.gravity = Gravity.CENTER;
        cover.addView(box, boxLp);
        return cover;
    }

    /* ---------- rows ---------- */

    private static final class Row {
        TextView value;
        TextView sub;
        View fill;
    }

    private Row addRow(LinearLayout parent, int iconRes, int tileColorRes, int tintColorRes,
                       int labelRes, boolean withBar) {
        Row row = new Row();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPaddingRelative(0, dp(14), 0, dp(14));

        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(rounded(color(tileColorRes), 9));
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(color(tintColorRes));
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(19), dp(19));
        iconLp.gravity = Gravity.CENTER;
        tile.addView(icon, iconLp);
        LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(dp(32), dp(32));
        tileLp.setMarginEnd(dp(14));
        root.addView(tile, tileLp);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(this);
        label.setText(labelRes);
        label.setTextSize(15);
        label.setTextColor(color(R.color.native_health_text));
        row.value = new TextView(this);
        row.value.setText(R.string.native_health_dash);
        row.value.setTextSize(15);
        row.value.setGravity(Gravity.END);
        row.value.setTextColor(color(R.color.native_health_muted));
        line.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        line.addView(row.value);
        body.addView(line);

        if (withBar) {
            LinearLayout track = track(5);
            row.fill = track.getChildAt(0);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(5));
            barLp.topMargin = dp(9);
            body.addView(track, barLp);
        }

        row.sub = new TextView(this);
        row.sub.setText(R.string.native_health_dash);
        row.sub.setTextSize(12);
        row.sub.setTextColor(color(R.color.native_health_muted2));
        row.sub.setPaddingRelative(0, dp(3), 0, 0);
        body.addView(row.sub);

        root.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(root, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void divider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(color(R.color.native_health_line));
        parent.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
    }

    /* a bar: a rounded track holding one child whose weight is the percentage */
    private LinearLayout track(int heightDp) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setWeightSum(100f);
        GradientDrawable bg = rounded(color(R.color.native_health_track), 99);
        t.setBackground(bg);
        View fill = new View(this);
        fill.setBackground(rounded(color(R.color.native_health_blue), 99));
        t.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f));
        t.setMinimumHeight(dp(heightDp));
        return t;
    }

    private void setBar(View fill, long pct) {
        if (fill == null) return;
        int p = (int) Math.max(0, Math.min(100, pct));
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) fill.getLayoutParams();
        if (lp.weight == p) return;
        lp.weight = p;
        fill.setLayoutParams(lp);
    }

    private TextView button(int labelRes, boolean primary) {
        TextView b = new TextView(this);
        b.setText(labelRes);
        b.setTextSize(16);
        b.setGravity(Gravity.CENTER);
        b.setPaddingRelative(dp(14), dp(14), dp(14), dp(14));
        if (primary) {
            b.setBackground(rounded(color(R.color.native_health_blue), 99));
            b.setTextColor(color(R.color.native_health_on_accent));
        } else {
            b.setBackground(rounded(color(R.color.native_health_card), 99));
            b.setTextColor(color(R.color.native_health_text));
        }
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /* ---------- scan ---------- */

    /* the page's seven checks (src/app.js 1552-1560), each from this screen's own reading */
    private void startScan() {
        if (scanning) return;
        scanning = true;
        homeView.setVisibility(View.GONE);
        scanView.setVisibility(View.VISIBLE);
        scanRing.setPct(0);
        scanPct.setText(getString(R.string.native_health_number, 0));
        scanTitle.setText(R.string.native_health_scan_running);
        scanSub.setText(R.string.native_health_scan_analysing);
        scanDone.setVisibility(View.GONE);
        scanList.removeAllViews();

        final int[] names = {
                R.string.native_health_check_battery,
                R.string.native_health_memory,
                R.string.native_health_storage,
                R.string.native_health_temperature,
                R.string.native_health_network,
                R.string.native_health_check_apps,
                R.string.native_health_check_system_files
        };
        final Row[] rows = new Row[names.length];
        for (int i = 0; i < names.length; i++) {
            Row r = new Row();
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPaddingRelative(0, dp(14), 0, dp(14));
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(this);
            name.setText(names[i]);
            name.setTextSize(15);
            name.setTextColor(color(R.color.native_health_text));
            r.sub = new TextView(this);
            r.sub.setText(R.string.native_health_scan_checking);
            r.sub.setTextSize(12);
            r.sub.setTextColor(color(R.color.native_health_muted));
            r.sub.setPaddingRelative(0, dp(2), 0, 0);
            words.addView(name);
            words.addView(r.sub);
            r.value = new TextView(this);
            r.value.setText("\u22EF");
            r.value.setTextSize(13);
            r.value.setTextColor(color(R.color.native_health_muted2));
            line.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(r.value);
            scanList.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i < names.length - 1) divider(scanList);
            rows[i] = r;
        }

        stepScan(rows, 0);
    }

    private void stepScan(final Row[] rows, final int index) {
        if (index >= rows.length) {
            scanning = false;
            scanTitle.setText(R.string.native_health_scan_healthy);
            scanSub.setText(R.string.native_health_scan_no_problems);
            scanDone.setVisibility(View.VISIBLE);
            /* the same key the page writes, so both screens read one value for one scan */
            NativeHealth.writeLastScan(this, System.currentTimeMillis());
            paintLastScan();
            return;
        }
        ui.postDelayed(new Runnable() {
            public void run() {
                if (isFinishing() || !scanning) return;
                Row row = rows[index];
                int[] result = check(index);
                row.sub.setText(R.string.native_health_scan_complete);
                row.value.setText(result[0]);
                row.value.setTextColor(color(result[1]));
                int pct = Math.round((index + 1) * 100f / rows.length);
                scanPct.setText(getString(R.string.native_health_number, pct));
                scanRing.setPct(pct);
                stepScan(rows, index + 1);
            }
        }, 260 + (long) (Math.random() * 260));
    }

    /* {the page's own word for the result, the colour it is shown in} */
    private int[] check(int index) {
        NativeHealth.Reading r = reading;
        boolean ok;
        int okRes;
        int badRes;
        switch (index) {
            case 0:
                ok = r == null || r.batteryPct < 0 || r.batteryPct > 20;
                okRes = R.string.native_health_ok;
                badRes = R.string.native_health_needs_charge;
                break;
            case 1:
                ok = r == null || r.memTotalGb <= 0 || r.memUsedGb / r.memTotalGb < 0.9;
                okRes = R.string.native_health_ok;
                badRes = R.string.native_health_high_pressure;
                break;
            case 2:
                ok = r == null || r.storagePct < 0 || r.storagePct < 90;
                okRes = R.string.native_health_ok;
                badRes = R.string.native_health_almost_full;
                break;
            case 3:
                ok = r == null || r.tempC <= 0 || r.tempC < 40;
                okRes = R.string.native_health_normal;
                badRes = R.string.native_health_high;
                break;
            case 4:
                /* the page hardcodes "connected" (src/app.js 1556); this reads the network */
                ok = r != null && r.net != NativeHealth.NET_NONE;
                okRes = R.string.native_health_connected;
                badRes = R.string.native_health_no_connection;
                break;
            case 5:
                /* no app can inspect the others; the page shows a fixed word, and so does this */
                return new int[]{R.string.native_health_no_errors, R.color.native_health_green};
            default:
                return new int[]{R.string.native_health_complete, R.color.native_health_green};
        }
        return new int[]{ok ? okRes : badRes,
                ok ? R.color.native_health_green : R.color.native_health_amber};
    }

    /* ---------- optimise ---------- */

    /* the page's four steps and its overlay (src/app.js 1602-1612), but the last one is real:
       it clears this app's own cache and says how much went, instead of a fixed "1.2 GB". */
    private void startOptimise() {
        if (optimising) return;
        optimising = true;
        final int[] steps = {
                R.string.native_health_opt_close_apps,
                R.string.native_health_opt_clear_cache,
                R.string.native_health_opt_battery,
                R.string.native_health_opt_memory
        };
        optSub.setText(steps[0]);
        overlay.setVisibility(View.VISIBLE);
        stepOptimise(steps, 0);
    }

    private void stepOptimise(final int[] steps, final int index) {
        if (index >= steps.length) {
            final Context app = getApplicationContext();
            new Thread(new Runnable() {
                public void run() {
                    final long freed = NativeHealth.clearOwnCache(app);
                    ui.post(new Runnable() {
                        public void run() { finishOptimise(freed); }
                    });
                }
            }).start();
            return;
        }
        ui.postDelayed(new Runnable() {
            public void run() {
                if (isFinishing() || !optimising) return;
                optSub.setText(steps[index]);
                stepOptimise(steps, index + 1);
            }
        }, 620L);
    }

    private void finishOptimise(long freed) {
        optimising = false;
        overlay.setVisibility(View.GONE);
        String text;
        if (freed > 0) {
            double gb = freed / 1073741824.0;
            String amount = gb >= 0.05
                    ? getString(R.string.native_health_memory_value, dec(gb))
                    : getString(R.string.native_health_size_mb, (int) Math.max(1, Math.round(freed / 1048576.0)));
            text = getString(R.string.native_health_opt_done, amount);
        } else {
            text = getString(R.string.native_health_opt_none);
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    /* ---------- the five taps ---------- */

    /* Five taps inside 2.5s on the battery card open the chat, and nothing else on this screen
       opens anything (src/app.js 1310-1322). The gate in front of the chat - /api/me, the PIN, the
       unlock handoff - is the page's (openHidden, src/app.js 1910), so this screen hands the taps
       back to MainActivity instead of opening the chat itself: one gate, one place. */
    private void onBatteryTap() {
        long now = System.currentTimeMillis();
        if (now - lastTapAt > TAP_WINDOW_MS) taps = 0;
        lastTapAt = now;
        taps++;
        if (taps < TAPS) return;
        taps = 0;
        openHidden();
    }

    private void openHidden() {
        if (!NativeHealth.HIDDEN_ENTRY) return;
        /* The door is taken here, always. The five taps are the only way in, there is no host
           activity behind this screen to answer a result, and nothing ever received RESULT_HIDDEN -
           so the branch that closed the screen with it was a fifth tap that did nothing at all. */
        PinActivity.gateForChat(this);
    }

    /* ---------- small stuff ---------- */

    private void showHome() {
        scanning = false;
        optimising = false;
        overlay.setVisibility(View.GONE);
        scanView.setVisibility(View.GONE);
        homeView.setVisibility(View.VISIBLE);
        refresh();
    }

    private int color(int res) {
        return getColor(res);
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private String dec(double v) {
        return String.format(Locale.getDefault(), "%.1f", v);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private ViewGroup.LayoutParams matchWrap() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /* the page's conic-gradient ring (src/styles.css 131-141): a track circle and the percentage
       drawn over it, with the number sitting in the middle */
    private static final class RingView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private final int trackColor;
        private final int arcColor;
        private final float stroke;
        private int pct;

        RingView(Context context, int trackColor, int arcColor, float stroke) {
            super(context);
            this.trackColor = trackColor;
            this.arcColor = arcColor;
            this.stroke = stroke;
        }

        void setPct(int value) {
            pct = Math.max(0, Math.min(100, value));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float r = Math.min(w, h) / 2f - stroke / 2f;
            if (r <= 0) return;
            oval.set(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setColor(trackColor);
            canvas.drawCircle(w / 2f, h / 2f, r, paint);
            if (pct > 0) {
                paint.setColor(arcColor);
                canvas.drawArc(oval, -90f, pct * 3.6f, false, paint);
            }
        }
    }
}