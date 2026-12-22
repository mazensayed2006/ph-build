package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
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

   Nothing calls this activity yet: ENABLED is false and it is not in AndroidManifest.xml. */
public class ScanActivity extends Activity {

    public static final boolean ENABLED = false;

    /* the one preference this screen writes, the same key the web stamps for "last scan" */
    static final String PREFS = "ph";
    static final String KEY_LAST = "ph_last_scan";

    private int cBg, cCard, cText, cMuted, cMuted2, cTrack, cLine, cGreen, cBlue, cPurple, cOrange, cAmber;
    private boolean dark;

    private ScanMetrics m;
    private Typeface italic;

    private int dp(int v) {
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
        t.setTypeface(italic);
        return t;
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
        cBg = dark ? 0xFF141414 : 0xFFF7F7F7;
        cCard = dark ? 0xFF232323 : 0xFFFFFFFF;
        cText = dark ? 0xFFF2F2F2 : 0xFF14161A;
        cMuted = dark ? 0xB3FFFFFF : 0x9914161A;
        cMuted2 = dark ? 0x80FFFFFF : 0x6614161A;
        cTrack = dark ? 0xFF3A3A3A : 0xFFEDEDED;
        cLine = dark ? 0xFF2E2E2E : 0xFFEFEFEF;
        cGreen = 0xFF03CF78;
        cBlue = 0xFF3B82F6;
        cPurple = 0xFF8B5CF6;
        cOrange = 0xFFF59E0B;
        cAmber = dark ? 0xFFFFB454 : 0xFFE9A23B;
        italic = Typeface.create("sans-serif-light", Typeface.ITALIC);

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

        addRow(list, Icon.STORAGE, cBlue, getString(R.string.scan_row_storage),
                m.storagePct() < 0 ? "\u2014" : (m.storagePct() + "%"),
                m.storagePct(), getString(R.string.scan_storage_sub, gb(m.stoTotal)), true);
        addRow(list, Icon.MEMORY, cPurple, getString(R.string.scan_row_memory),
                m.memoryPct() < 0 ? "\u2014" : String.format(Locale.US, "%.1f GB", m.memUsed / 1e9),
                m.memoryPct(),
                getString(R.string.scan_memory_sub, gb(m.memTotal), gb(m.memFree)), true);
        addRow(list, Icon.THERMOMETER, cOrange, getString(R.string.scan_row_temp),
                m.tempC < 0 ? "\u2014" : String.format(Locale.US, "%.1f\u00b0C", m.tempC),
                m.tempC < 0 ? 0 : Math.round(m.tempC * 2),     /* 50C fills the bar */
                getString(m.tempC >= 40f ? R.string.scan_temp_high : R.string.scan_temp_normal), true);
        addRow(list, Icon.NETWORK, cBlue, getString(R.string.scan_row_net),
                m.net.length() == 0 ? getString(R.string.scan_offline) : m.net,
                m.net.length() == 0 ? 0 : Math.max(8, Math.min(100, m.netMbps)),
                m.netMbps < 0 ? getString(R.string.scan_net_no_speed)
                        : getString(R.string.scan_net_speed, m.netMbps), m.net.length() > 0);
        addRow(list, Icon.CLOCK, cPurple, getString(R.string.scan_row_uptime),
                m.uptimeMs < 0 ? "\u2014" : uptimeText(),
                100, getString(R.string.scan_uptime_sub), true);

        setContentView(root);

        try {
            getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_LAST, String.valueOf(System.currentTimeMillis())).apply();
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

    private String gb(long bytes) {
        if (bytes <= 0) return "\u2014";
        double g = bytes / 1e9;
        return String.format(Locale.US, g >= 100 ? "%.0f" : "%.1f", g);
    }

    /* one row: icon, title, value, bar, small line */
    private void addRow(LinearLayout list, int icon, int iconColor, String title, String value,
                        int pct, String sub, boolean barColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(16), 0, dp(16));

        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(round(withAlpha(iconColor, dark ? 0x33 : 0x1F), dp(12)));
        IconView iv = new IconView(this, icon, iconColor);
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

    /* the five icons, drawn here: no drawable and no icon library comes with them */
    private static final class Icon {
        static final int STORAGE = 0, MEMORY = 1, THERMOMETER = 2, NETWORK = 3, CLOCK = 4;
    }

    private static class IconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind;
        private final Path path = new Path();

        IconView(Context c, int kind, int color) {
            super(c);
            this.kind = kind;
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeWidth(c.getResources().getDisplayMetrics().density * 1.8f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float l = w * 0.16f, r = w * 0.84f, t = h * 0.16f, b = h * 0.84f;
            switch (kind) {
                case Icon.STORAGE: {
                    /* a drive: a wide rounded box with two lines */
                    RectF box = new RectF(l, t + h * 0.10f, r, b - h * 0.10f);
                    cv.drawRoundRect(box, h * 0.10f, h * 0.10f, p);
                    cv.drawLine(l + w * 0.08f, h * 0.62f, r - w * 0.08f, h * 0.62f, p);
                    cv.drawCircle(r - w * 0.14f, h * 0.73f, h * 0.03f, p);
                    break;
                }
                case Icon.MEMORY: {
                    /* a chip: a square with pins */
                    RectF box = new RectF(l + w * 0.06f, t + h * 0.06f, r - w * 0.06f, b - h * 0.06f);
                    cv.drawRoundRect(box, h * 0.06f, h * 0.06f, p);
                    for (int i = 0; i < 3; i++) {
                        float y = t + h * 0.20f + i * h * 0.16f;
                        cv.drawLine(l, y, l + w * 0.10f, y, p);
                        cv.drawLine(r - w * 0.10f, y, r, y, p);
                    }
                    break;
                }
                case Icon.THERMOMETER: {
                    float cx = w / 2f;
                    cv.drawLine(cx, t, cx, b - h * 0.20f, p);
                    cv.drawCircle(cx, b - h * 0.14f, h * 0.12f, p);
                    cv.drawLine(cx + w * 0.14f, t + h * 0.10f, cx + w * 0.26f, t + h * 0.10f, p);
                    cv.drawLine(cx + w * 0.14f, t + h * 0.26f, cx + w * 0.26f, t + h * 0.26f, p);
                    break;
                }
                case Icon.NETWORK: {
                    /* three rising bars */
                    float base = b;
                    for (int i = 0; i < 3; i++) {
                        float x = l + i * w * 0.24f;
                        float top = base - h * (0.22f + i * 0.20f);
                        cv.drawLine(x, base, x, top, p);
                    }
                    break;
                }
                default: {
                    /* a clock */
                    float cx = w / 2f, cy = h / 2f, rad = Math.min(w, h) * 0.36f;
                    cv.drawCircle(cx, cy, rad, p);
                    cv.drawLine(cx, cy, cx, cy - rad * 0.6f, p);
                    cv.drawLine(cx, cy, cx + rad * 0.5f, cy, p);
                    break;
                }
            }
        }
    }
}
