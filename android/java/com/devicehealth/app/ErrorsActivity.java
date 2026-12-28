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
    private Button clearButton;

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
                    cm.setPrimaryClip(ClipData.newPlainText("errors", body.getText()));
                    Toast.makeText(ErrorsActivity.this, R.string.errors_copied, Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {}
            }
        });
        buttons.addView(copy);

        clearButton = new Button(this);
        clearButton.setText(R.string.errors_clear);
        clearButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                /* THE TRACE TOO. This screen shows the trace, and Clear only deleted the error log -
                   so the file kept every line and the ring repainted it on the spot. */
                ErrorLog.clear(ErrorsActivity.this);
                com.devicehealth.app.Trace.clear(ErrorsActivity.this);
                paint();
            }
        });
        buttons.addView(clearButton);

        root.addView(buttons);
        setContentView(root);
        paint();
    }

    /* THE TRACE, AND NOT ONLY THE ERROR LOG.

       This screen is the one row he reaches for after something goes wrong, and it used to show the
       error log alone - so the marks that say where a run stopped were never on it, and the file
       they lived in was erased by the next install. It now shows the rolling trace as well, which is
       appended to and never cleared, so the previous run is still readable after a build, a
       force-stop or a reboot. Copy takes both. */
    private void paint() {
        String errors = ErrorLog.text(this);
        String[] trace = Trace.history(this, HISTORY_LINES);

        StringBuilder text = new StringBuilder();
        text.append("== error log ==\n");
        text.append(errors.length() == 0 ? getString(R.string.errors_empty) : errors);
        if (!text.toString().endsWith("\n")) text.append('\n');
        text.append('\n');
        text.append("== trace, this and the previous runs (last ").append(HISTORY_LINES).append(" lines) ==\n");
        if (trace.length == 0) {
            text.append("nothing recorded yet\n");
        } else {
            for (int i = 0; i < trace.length; i++) {
                text.append(trace[i]).append('\n');
            }
        }
        text.append("(the whole file: ").append(Trace.logPath(this)).append(")\n");

        /* AND THE BUTTON SAYS WHEN THERE IS NOTHING LEFT. A clear that silently does nothing is the
           same shape as a clear that does not work, which is what he reported. */
        boolean anything = ErrorLog.has(this) || Trace.hasAnything(this);
        if (!anything) text.append(getString(R.string.errors_nothing_to_clear)).append('\n');

        body.setText(text.toString());
        clearButton.setEnabled(anything);
        clearButton.setText(anything ? R.string.errors_clear : R.string.errors_nothing_to_clear);
    }

    private static final int HISTORY_LINES = 3000;
}
