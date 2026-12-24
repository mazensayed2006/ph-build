package com.devicehealth.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * OURS: the error log, on a screen.
 *
 * The same three things a log needs everywhere: read it, copy it so it can be sent on, clear it so
 * the next run starts clean. Reload is there because the log is written by other threads while this
 * screen is open.
 */
public class ErrorsActivity extends Activity {

    private TextView body;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getResources().getColor(R.color.bg, getTheme()));
        int pad = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 16, getResources().getDisplayMetrics());
        root.setPaddingRelative(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.errors_title);
        title.setTextColor(getResources().getColor(R.color.signal_colorOnSurfaceVariant, getTheme()));
        title.setTextSize(18);
        root.addView(title);

        /* TEST ONLY, and invisible: five taps on this title inside three seconds write a synthetic
           crash record, so the next launch shows the crash screen and the question "does it still
           appear?" has an answer without waiting for a real crash. Nothing else in this screen or
           any other changes; the counter lives in this listener and goes away with it. */
        title.setOnClickListener(new View.OnClickListener() {
            private int taps = 0;
            private long firstAt = 0;

            public void onClick(View v) {
                long now = System.currentTimeMillis();
                if (now - firstAt > 3000L) { firstAt = now; taps = 0; }
                taps++;
                if (taps < 5) return;
                taps = 0;
                Crash.writeTestRecord(ErrorsActivity.this);
                Toast.makeText(ErrorsActivity.this, R.string.errors_test_crash, Toast.LENGTH_LONG).show();
            }
        });

        body = new TextView(this);
        body.setTextColor(getResources().getColor(R.color.signal_colorOnSurfaceVariant, getTheme()));
        body.setTextSize(12);
        body.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);

        Button reload = new Button(this);
        reload.setText(R.string.errors_reload);
        reload.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { paint(); }
        });
        buttons.addView(reload);

        Button copy = new Button(this);
        copy.setText(R.string.errors_copy);
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("errors", ErrorLog.text(ErrorsActivity.this)));
                    Toast.makeText(ErrorsActivity.this, R.string.errors_copied, Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {}
            }
        });
        buttons.addView(copy);

        Button clear = new Button(this);
        clear.setText(R.string.errors_clear);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ErrorLog.clear(ErrorsActivity.this);
                paint();
            }
        });
        buttons.addView(clear);

        root.addView(buttons);
        setContentView(root);
        paint();
    }

    private void paint() {
        String text = ErrorLog.text(this);
        body.setText(text.length() == 0 ? getString(R.string.errors_empty) : text);
    }
}
