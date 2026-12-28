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
 * OURS: the crash, on the screen, once.
 *
 * A crash used to be a black screen: the process died, and the next launch looked normal because
 * nothing had been kept. This screen is what the next launch shows instead - the exception, the top
 * of its stack, a copy button so it can be sent on, and a clear button that is the only way past it.
 * The health page is behind it, so clearing lands where the app always lands.
 */
public class CrashActivity extends Activity {

    /** One crash screen per process: without this, opening it would open it again forever. */
    private static boolean shown;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (shown) { finish(); return; }
        shown = true;

        String text = Crash.last(this);
        if (text.length() == 0) { finish(); return; }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getResources().getColor(R.color.bg, getTheme()));
        int pad = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 16, getResources().getDisplayMetrics());
        root.setPaddingRelative(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.crash_title);
        title.setTextColor(getResources().getColor(R.color.signal_colorOnSurfaceVariant, getTheme()));
        title.setTextSize(18);
        root.addView(title);

        TextView body = new TextView(this);
        body.setText(text);
        body.setTextColor(getResources().getColor(R.color.signal_colorOnSurfaceVariant, getTheme()));
        body.setTextSize(12);
        body.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);

        /* the crash goes out with the rest of the run: the full record, built from here so the
           person looking at the crash does not have to find another screen. This is the deliberate
           action the full record lives behind - the neutral Share on Diagnostics is a different
           button on a different screen, and a crash is exactly the case where the trace is the
           point. */
        Button share = new Button(this);
        share.setText(R.string.diag_share);
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                DiagActivity.fullFrom(CrashActivity.this);
            }
        });
        buttons.addView(share);

        Button copy = new Button(this);
        copy.setText(R.string.crash_copy);
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("crash", Crash.last(CrashActivity.this)));
                    Toast.makeText(CrashActivity.this, R.string.crash_copied, Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {}
            }
        });
        buttons.addView(copy);

        Button clear = new Button(this);
        clear.setText(R.string.crash_clear);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Crash.clear(CrashActivity.this);
                finish();
            }
        });
        buttons.addView(clear);

        root.addView(buttons);
        setContentView(root);
    }
}
