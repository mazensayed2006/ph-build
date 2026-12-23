package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/* OURS: the device-care screen, native - the same screen the app shows today, with the numbers read
   from the phone instead of made up.

   The shape is the one the app already has (the "Device care" screen): a header with the title and a
   menu, the big battery card with the percentage, the two lines on its right, the green bar and the
   "Overall status" line, then the rows - Storage, Memory, Temperature, Network, Uptime - each with its
   coloured icon, the value on the right, a bar and one small line under it. Nothing was added and
   nothing was taken away: no progress ring, no done button, no extra headline.

   What changed is where the numbers come from. The web screen fills state.health with invented values
   when the bridge has not answered (src/app.js:1215-1226); this one asks ScanMetrics, which reads the
   battery broadcast, the memory info, the data partition, the battery temperature, the network and the
   uptime. A number the phone will not give is shown as a dash, never guessed.

   RETIRED, and kept in the tree on purpose. The app has one scan, and it is the health screen's
   own (NativeHealthActivity's scan step): the page's "Device scan" button opens that screen on its
   scan step now (MainActivity's nativeScan -> NativeHealth.start(from, true)), so this second
   screen had nothing left to open it. ENABLED is false and the manifest declares it with
   android:enabled="false", which is what makes it unreachable rather than merely unused.

   To bring it back: set ENABLED true here, drop android:enabled from its <activity>, and point
   MainActivity's nativeScan back at ScanActivity.start. Nothing else in it has been changed. */
public class ScanActivity extends Activity {

    public static final boolean ENABLED = false;

    /* The last-scan value belongs to the app, not to this screen. It lives in the store the page's
       own keys are copied into (WebSession), because the page feeds that same store through the
       bridge (src/app.js's NATIVE_KEYS) and the page is what shows the value. One key, one value,
       two readers: this screen keeps no copy of its own, so the page and the screen cannot disagree
       about when the phone was last scanned. */
    static final String KEY_LAST = "ph_last_scan";

    /* what the page shows: empty until this phone has been scanned */
    static String lastScan(Context c) {
        return WebSession.read(c, KEY_LAST);
    }

    /* a scan has just been taken: stamp the one value the page reads back */
    static void stamp(Context c, long ms) {
        WebSession.write(c, KEY_LAST, String.valueOf(ms));
    }

    /* true when the screen opened. False when it did not, so the caller can keep the page's own
       scan instead of leaving a button that does nothing: a browser has no screen to open, and a
       screen that will not start must not eat the tap. */
    static boolean start(Activity from) {
        if (!ENABLED || from == null) return false;
        try {
            from.startActivity(new Intent(from, ScanActivity.class));
            try { from.overridePendingTransition(0, 0); } catch (Throwable t) {}
            return true;
        } catch (Throwable t) {
            Log.e("ScanActivity", "the scan screen did not start", t);
            return false;
        }
    }

    private int cBg, cCard, cText, cMuted, cMuted2, cTrack, cLine, cGreen, cBlue, cPurple, cOrange, cAmber;
    private boolean dark;

    private ScanMetrics m;

    private int colour(int id) {
        return getResources().getColor(id, getTheme());
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable round(int fill, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        return g;
    }

    private TextView text(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Recents.on(this);
        /* OPAQUE_WINDOW: a native screen covers the page completely - a solid window
           background, so the WebView behind it can never show through a transition */
        try {
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    getResources().getColor(R.color.bg, getTheme())));
        } catch (Throwable t) {}
        /* screenshots work inside the app */
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable t) {}
        if (!ENABLED) {
            finish();
            return;
        }
        dark = NativeTheme.dark(NativeTheme.read(this),
                (getResources().getConfiguration().uiMode
                        & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                        == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        /* their palette, not ours: every colour below is a resource the app already ships, so the
           screen follows night mode and can be changed in one place (res/values/colors.xml and the
           signal_color* aliases in res/values/material3_colors.xml). The four row accents have no
           signal_color* role of their own - green, purple and amber are the app's own accents - so
           they point at the accent resources the health screen already uses. */
        cBg = colour(R.color.signal_colorSurface);
        cCard = colour(R.color.signal_colorSurface2);
        cText = colour(R.color.signal_colorOnSurface);
        cMuted = colour(R.color.signal_colorOnSurfaceVariant);
        cMuted2 = colour(R.color.signal_colorOnSurfaceVariant1);
        cTrack = colour(R.color.signal_colorSurfaceVariant);
        cLine = colour(R.color.signal_colorOutline_38);
        cGreen = colour(R.color.native_accent);
        cBlue = colour(R.color.native_health_blue);
        cPurple = colour(R.color.native_health_purple);
        cOrange = colour(R.color.native_health_amber);
        cAmber = colour(R.color.native_health_amber);

        m = ScanMetrics.read(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);
        root.setPadding(0, dp(14), 0, dp(20));

        /* ---- header: the title and the menu ---- */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(20), dp(10), dp(20), dp(10));
        head.addView(text(getString(R.string.scan_title), 22, cText),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView menu = text("\u22ee", 20, cMuted);
        menu.setGravity(Gravity.CENTER);
        menu.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();   /* the same way out the app already has: back to the health screen */
            }
        });
        head.addView(menu, new LinearLayout.LayoutParams(dp(40), dp(40)));
        root.addView(head);

        /* ---- the big battery card ---- */
        LinearLayout big = new LinearLayout(this);
        big.setOrientation(LinearLayout.VERTICAL);
        big.setBackground(round(cCard, dp(24)));
        big.setPadding(dp(20), dp(20), dp(20), dp(18));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(16), dp(6), dp(16), 0);
        root.addView(big, blp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        String pct = m.batteryPct < 0 ? "\u2014" : (m.batteryPct + "%");
        TextView bigPct = text(pct, 44, cText);
        top.addView(bigPct, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        right.addView(text(getString(R.string.scan_in_use), 15, cText), rightLp(0));
        right.addView(text(leftLine(), 13, cMuted), rightLp(dp(4)));
        top.addView(right);
        big.addView(top);

        big.addView(bar(m.batteryPct < 0 ? 0 : m.batteryPct, cGreen), barLp(dp(18)));

        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(16);
        status.addView(text(getString(R.string.scan_overall), 15, cMuted),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        boolean good = m.good();
        status.addView(text(getString(good ? R.string.scan_status_good : R.string.scan_status_attention),
                15, good ? cGreen : cAmber));
        big.addView(status, slp);

        /* ---- the rows ---- */
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(round(cCard, dp(24)));
        list.setPadding(dp(16), dp(6), dp(16), dp(6));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.setMargins(dp(16), dp(16), dp(16), 0);
        root.addView(list, llp);

        addRow(list, R.drawable.ic_nh_storage, cBlue, getString(R.string.scan_row_storage),
                m.storagePct() < 0 ? "\u2014" : (m.storagePct() + "%"),
                m.storagePct(), getString(R.string.scan_storage_sub, gb(m.stoTotal)), true);
        addRow(list, R.drawable.ic_nh_memory, cPurple, getString(R.string.scan_row_memory),
                m.memoryPct() < 0 ? "\u2014" : getString(R.string.scan_gb_value, num(m.memUsed / 1e9)),
                m.memoryPct(),
                getString(R.string.scan_memory_sub, gb(m.memTotal), gb(m.memFree)), true);
        addRow(list, R.drawable.ic_nh_temperature, cOrange, getString(R.string.scan_row_temp),
                m.tempC < 0 ? "\u2014" : getString(R.string.scan_temp_value, num(m.tempC)),
                m.tempC < 0 ? 0 : Math.round(m.tempC * 2),     /* 50C fills the bar */
                getString(m.tempC >= 40f ? R.string.scan_temp_high : R.string.scan_temp_normal), true);
        addRow(list, R.drawable.ic_nh_network, cBlue, getString(R.string.scan_row_net),
                m.net.length() == 0 ? getString(R.string.scan_offline) : m.net,
                m.net.length() == 0 ? 0 : Math.max(8, Math.min(100, m.netMbps)),
                m.netMbps < 0 ? getString(R.string.scan_net_no_speed)
                        : getString(R.string.scan_net_speed, m.netMbps), m.net.length() > 0);
        addRow(list, R.drawable.ic_nh_uptime, cPurple, getString(R.string.scan_row_uptime),
                m.uptimeMs < 0 ? "\u2014" : uptimeText(),
                100, getString(R.string.scan_uptime_sub), true);

        setContentView(root);

        try {
            stamp(this, System.currentTimeMillis());
        } catch (Throwable t) {}
    }

    private LinearLayout.LayoutParams rightLp(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = top;
        return p;
    }

    private LinearLayout.LayoutParams barLp(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        p.topMargin = top;
        return p;
    }

    /* "In use / Left 3 h 40 m" - the phone only estimates the time left when it is discharging and it
       is willing to say; otherwise the line is a dash, never a guess */
    private String leftLine() {
        if (m.charging) return getString(R.string.scan_charging);
        if (m.batteryLeftMs > 0) return getString(R.string.scan_left, hoursMinutes(m.batteryLeftMs));
        return getString(R.string.scan_left, "\u2014");
    }

    private String uptimeText() {
        return hoursMinutes(m.uptimeMs);
    }

    private String hoursMinutes(long ms) {
        long totalMin = ms / 60000L;
        long h = totalMin / 60L;
        long min = totalMin % 60L;
        return getString(R.string.scan_hm, h, min);
    }

    /* a number the screen prints: one decimal, the same digits in both languages */
    private String num(double v) {
        return String.format(Locale.US, "%.1f", v);
    }

    private String gb(long bytes) {
        if (bytes <= 0) return "\u2014";
        double g = bytes / 1e9;
        return String.format(Locale.US, g >= 100 ? "%.0f" : "%.1f", g);
    }

    /* one row: icon, title, value, bar, small line */
    private void addRow(LinearLayout list, int iconRes, int iconColor, String title, String value,
                        int pct, String sub, boolean barColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(16), 0, dp(16));

        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(round(withAlpha(iconColor, dark ? 0x33 : 0x1F), dp(12)));
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(iconColor);
        iconBox.addView(iv, new LinearLayout.LayoutParams(dp(24), dp(24)));
        row.addView(iconBox, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.setMarginStart(dp(14));
        row.addView(col, clp);

        LinearLayout line1 = new LinearLayout(this);
        line1.setOrientation(LinearLayout.HORIZONTAL);
        line1.setGravity(Gravity.CENTER_VERTICAL);
        line1.addView(text(title, 17, cText),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        line1.addView(text(value, 17, cText));
        col.addView(line1);

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        bp.topMargin = dp(10);
        col.addView(bar(pct, barColor ? cBlue : cTrack), bp);

        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(6);
        col.addView(text(sub, 13, cMuted2), sp);

        list.addView(row);
        if (list.getChildCount() < 10) {
            View divider = new View(this);
            divider.setBackgroundColor(cLine);
            list.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f))));
        }
    }

    /* the thin bar: a track with the filled part on top */
    private View bar(int pct, int color) {
        int p = Math.max(0, Math.min(100, pct));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setBackground(round(cTrack, dp(999)));
        View fill = new View(this);
        fill.setBackground(round(color, dp(999)));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, p);
        box.addView(fill, fp);
        View rest = new View(this);
        box.addView(rest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 100 - p));
        return box;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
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
        }
}
