package com.devicehealth.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.BidiFormatter;
import android.text.TextDirectionHeuristics;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Native presentation only. The web stopwatch continues to own the original measurements. */
final class NativePerfDialog {
    private static final int MAX_RECORDS = 400;
    private static final int MAX_SNAPSHOT_LENGTH = 256 * 1024;
    /* The palette is in res/values/colors.xml (native_perf_*): a colour written here cannot follow
       the theme and cannot be changed in one place. */
    private final int BG;
    private final int SURFACE;
    private final int TEXT;
    private final int MUTED;
    private final int ACCENT;
    private final int LINE;
    private final int MASK;
    private final int RIPPLE;
    private static WeakReference<Dialog> active = new WeakReference<>(null);

    private final Activity owner;
    private final Dialog dialog;
    private final NumberFormat number;
    private final BidiFormatter bidi;

    private NativePerfDialog(Activity owner) {
        this.owner = owner;
        // This surface stays dark even when the rest of the app follows a light system theme.
        dialog = new Dialog(owner, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.setOwnerActivity(owner);
        BG = owner.getColor(R.color.native_perf_bg);
        SURFACE = owner.getColor(R.color.native_perf_surface);
        TEXT = owner.getColor(R.color.native_perf_text);
        MUTED = owner.getColor(R.color.native_perf_muted);
        ACCENT = owner.getColor(R.color.native_perf_accent);
        LINE = owner.getColor(R.color.native_perf_line);
        MASK = owner.getColor(R.color.native_perf_mask);
        RIPPLE = owner.getColor(R.color.native_perf_ripple);
        Locale locale = owner.getResources().getConfiguration().getLocales().get(0);
        number = NumberFormat.getNumberInstance(locale);
        number.setGroupingUsed(false);
        number.setMaximumFractionDigits(1);
        bidi = BidiFormatter.getInstance(locale);
    }

    static void open(Activity owner, String snapshot) {
        if (snapshot == null || snapshot.length() > MAX_SNAPSHOT_LENGTH) return;
        owner.runOnUiThread(() -> {
            if (owner.isFinishing() || owner.isDestroyed()) return;
            Dialog previous = active.get();
            if (previous != null && previous.getOwnerActivity() == owner && previous.isShowing()) return;
            try {
                NativePerfDialog screen = new NativePerfDialog(owner);
                screen.show(parse(snapshot));
                active = new WeakReference<>(screen.dialog);
            } catch (JSONException e) {
                android.util.Log.w("NativePerf", "Invalid measurement snapshot");
            } catch (RuntimeException e) {
                android.util.Log.w("NativePerf", "Could not open measurements", e);
            }
        });
    }

    private static List<Measurement> parse(String snapshot) throws JSONException {
        JSONArray input = new JSONArray(snapshot);
        List<Measurement> data = new ArrayList<>();
        for (int i = Math.max(0, input.length() - MAX_RECORDS); i < input.length(); i++) {
            JSONObject obj = input.optJSONObject(i);
            if (obj == null) continue;
            double ms = obj.optDouble("ms", Double.NaN);
            if (!Double.isFinite(ms) || ms < 0) continue;
            String kind = obj.optString("kind");
            if (!"open".equals(kind) && !"request".equals(kind)
                    && !"chat".equals(kind) && !"colour".equals(kind)) continue;
            data.add(new Measurement(kind, limit(obj.optString("detail"), 256),
                    ms, limit(obj.optString("extra"), 128)));
        }
        return data;
    }

    private static String limit(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }

    private void show(List<Measurement> incoming) {
        LinearLayout page = new LinearLayout(dialog.getContext());
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(BG);
        page.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);

        LinearLayout header = new LinearLayout(dialog.getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(dp(20), dp(8), dp(12), dp(8));
        header.setMinimumHeight(dp(64));
        header.setBackgroundColor(SURFACE);
        TextView title = text(22, TEXT, true);
        title.setText(R.string.native_perf_title);
        heading(title);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Button close = new Button(dialog.getContext());
        close.setText(R.string.native_perf_close);
        close.setTextColor(ACCENT);
        close.setAllCaps(false);
        close.setMinHeight(dp(48));
        close.setPaddingRelative(dp(12), 0, dp(12), 0);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(MASK);
        mask.setCornerRadius(dp(10));
        close.setBackground(new RippleDrawable(ColorStateList.valueOf(RIPPLE), null, mask));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(-2, -2));
        page.addView(header, new LinearLayout.LayoutParams(-1, -2));

        List<Row> rows = new ArrayList<>();
        List<Measurement> slow = new ArrayList<>(incoming);
        slow.sort(Comparator.comparingDouble((Measurement r) -> r.ms).reversed());
        addSection(rows, R.string.native_perf_slowest, slow.subList(0, Math.min(10, slow.size())), false);
        List<Measurement> recent = new ArrayList<>(incoming);
        Collections.reverse(recent);
        addSection(rows, R.string.native_perf_all, recent, true);
        ListView list = new ListView(dialog.getContext());
        list.setDivider(null);
        list.setPaddingRelative(0, dp(6), 0, dp(12));
        list.setClipToPadding(false);
        list.setAdapter(new Rows(rows));
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        dialog.setContentView(page);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(BG));
            window.setStatusBarColor(BG);
            window.setNavigationBarColor(BG);
            window.getDecorView().setSystemUiVisibility(0);
        }
        dialog.show();
        if (window != null) window.setLayout(-1, -1);
    }

    private void addSection(List<Row> rows, int section, List<Measurement> records, boolean extra) {
        rows.add(new Row(owner.getString(section), null, true));
        if (records.isEmpty()) rows.add(new Row(owner.getString(R.string.native_perf_empty), null, false));
        for (Measurement r : records) {
            String name;
            switch (r.kind) {
                case "chat": name = owner.getString(R.string.native_perf_chat); break;
                case "colour": name = owner.getString(R.string.native_perf_colour); break;
                case "request": name = owner.getString(R.string.native_perf_request, ltr(r.detail)); break;
                default: name = owner.getString(R.string.native_perf_open, screenName(r.detail));
            }
            if (extra && !r.extra.isEmpty()) {
                name += " · " + bidi.unicodeWrap(r.extra);
            }
            String time = owner.getString(R.string.native_perf_ms, number.format(r.ms));
            rows.add(new Row(name, time, false));
        }
    }

    private String ltr(String value) {
        return bidi.unicodeWrap(value, TextDirectionHeuristics.LTR);
    }

    private String screenName(String name) {
        int res;
        switch (name) {
            case "home": res = R.string.native_perf_home; break;
            case "scan": res = R.string.native_perf_scan; break;
            case "settings": res = R.string.native_perf_settings; break;
            case "auth": res = R.string.native_perf_auth; break;
            case "chat": res = R.string.native_perf_chat_screen; break;
            case "pin": res = R.string.native_perf_pin; break;
            case "manage": res = R.string.native_perf_manage; break;
            case "profile": res = R.string.native_perf_profile; break;
            case "dash": res = R.string.native_perf_dash; break;
            case "chatcolor": res = R.string.native_perf_chat_colour; break;
            case "customcolor": res = R.string.native_perf_custom_colour; break;
            default: return ltr(name);
        }
        return owner.getString(res);
    }

    private TextView text(int size, int color, boolean bold) {
        TextView view = new TextView(dialog.getContext());
        view.setTextSize(size);
        view.setTextColor(color);
        /* the weight, not the family: the family still comes from the theme the screen is drawn in */
        if (bold) view.setTypeface(view.getTypeface(), Typeface.BOLD);
        return view;
    }

    private void heading(TextView view) {
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
    }

    private int dp(int amount) {
        return Math.round(amount * owner.getResources().getDisplayMetrics().density);
    }

    private final class Rows extends BaseAdapter {
        private final List<Row> rows;
        Rows(List<Row> rows) { this.rows = rows; }
        @Override public int getCount() { return rows.size(); }
        @Override public Row getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int position) { return getItem(position).heading ? 0 : 1; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return false; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            Row row = getItem(position);
            if (row.heading) {
                TextView view = (TextView) recycled;
                if (view == null) {
                    view = text(15, ACCENT, true);
                    view.setPaddingRelative(dp(20), dp(18), dp(20), dp(9));
                    heading(view);
                }
                view.setText(row.name);
                return view;
            }
            LinearLayout outer = (LinearLayout) recycled;
            if (outer == null) {
                outer = new LinearLayout(dialog.getContext());
                outer.setOrientation(LinearLayout.VERTICAL);
                outer.setPaddingRelative(dp(20), 0, dp(20), 0);
                LinearLayout content = new LinearLayout(dialog.getContext());
                content.setGravity(Gravity.CENTER_VERTICAL);
                content.setMinimumHeight(dp(46));
                content.setPaddingRelative(0, dp(6), 0, dp(6));
                TextView label = text(15, TEXT, false);
                TextView time = text(14, MUTED, true);
                time.setTextDirection(View.TEXT_DIRECTION_LOCALE);
                time.setGravity(Gravity.END);
                time.setMaxWidth(dp(145));
                time.setPaddingRelative(dp(12), 0, 0, 0);
                content.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
                content.addView(time, new LinearLayout.LayoutParams(-2, -2));
                outer.addView(content, new LinearLayout.LayoutParams(-1, -2));
                View divider = new View(dialog.getContext());
                divider.setBackgroundColor(LINE);
                outer.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
            }
            LinearLayout content = (LinearLayout) outer.getChildAt(0);
            TextView label = (TextView) content.getChildAt(0);
            TextView time = (TextView) content.getChildAt(1);
            label.setText(row.name);
            label.setTextColor(row.time == null ? MUTED : TEXT);
            time.setText(row.time);
            time.setVisibility(TextUtils.isEmpty(row.time) ? View.GONE : View.VISIBLE);
            return outer;
        }
    }

    private static final class Measurement {
        final String kind, detail, extra;
        final double ms;
        Measurement(String kind, String detail, double ms, String extra) {
            this.kind = kind;
            this.detail = detail;
            this.ms = ms;
            this.extra = extra;
        }
    }

    private static final class Row {
        final String name, time;
        final boolean heading;
        Row(String name, String time, boolean heading) {
            this.name = name;
            this.time = time;
            this.heading = heading;
        }
    }
}
