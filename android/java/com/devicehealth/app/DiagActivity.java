package com.devicehealth.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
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

import androidx.core.content.FileProvider;

import java.io.File;

/**
 * OURS: the report screen, and the one tap that hands it over.
 *
 * The app is tested on a phone that has no log to read: the only record of a failure was what he
 * could copy off the screen by hand, one screen at a time. This screen puts the same report in one
 * place - the build, the device, the trace of this run, the error log and the last crash - and the
 * button that shares it writes all of it to one file and opens the system share sheet with it.
 *
 * It sits behind one row on the settings screen, and it reads as one more row there: the app
 * presents as a device-care app, so nothing here is labelled as diagnostics on the way in.
 *
 * Nothing on this screen is built on the main thread. The report is read from files and from the
 * trace's ring, so it is assembled on a worker and painted when it arrives; the share button does
 * the same and then opens the chooser from the main thread.
 */
public class DiagActivity extends Activity {

    private TextView body;
    private String report = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Recents.on(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.native_dash_bg));
        int pad = dp(16);
        root.setPaddingRelative(pad, pad, pad, pad);

        /* the header every screen of ours has: back, then the screen's name */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(28);
        back.setTextColor(getColor(R.color.native_dash_text));
        back.setPaddingRelative(0, 0, dp(12), 0);
        back.setContentDescription(getString(R.string.diag_back));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });

        TextView title = new TextView(this);
        title.setText(R.string.diag_title);
        title.setTextSize(20);
        title.setTextColor(getColor(R.color.native_dash_text));

        head.addView(back);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(head);

        body = new TextView(this);
        body.setTextColor(getColor(R.color.native_dash_text));
        body.setTextSize(11);
        body.setTextIsSelectable(true);
        body.setText(R.string.diag_loading);
        body.setPaddingRelative(0, dp(12), 0, dp(12));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView note = new TextView(this);
        note.setText(R.string.diag_note);
        note.setTextSize(11);
        note.setTextColor(getColor(R.color.native_dash_sub));
        note.setPaddingRelative(0, 0, 0, dp(10));
        root.addView(note);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);

        Button share = new Button(this);
        share.setText(R.string.diag_share);
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                share();
            }
        });
        buttons.addView(share);

        Button copy = new Button(this);
        copy.setText(R.string.diag_copy);
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                copy();
            }
        });
        buttons.addView(copy);

        Button reload = new Button(this);
        reload.setText(R.string.diag_reload);
        reload.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                load();
            }
        });
        buttons.addView(reload);

        root.addView(buttons);
        setContentView(root);

        load();
    }

    /* ---------- reading ---------- */

    private void load() {
        body.setText(R.string.diag_loading);
        new Thread(new Runnable() {
            public void run() {
                final String text = DiagReport.text(DiagActivity.this, false);
                runOnUiThread(new Runnable() {
                    public void run() {
                        report = text == null ? "" : text;
                        body.setText(report.length() == 0 ? getString(R.string.diag_empty) : report);
                    }
                });
            }
        }, "diag-read").start();
    }

    /* ---------- handing it over ---------- */

    private void share() {
        shareFrom(this);
    }

    /**
     * The one tap, from any screen: build the wide report, write it to one file, open the share
     * sheet with that file.
     *
     * Static because the crash screen uses the same tap: a crash is the case this exists for, and
     * the person who has to send it should not have to find another screen first.
     *
     * The file is what is shared, not the text: a chat app that receives a 30 KB paste truncates
     * it, and the part that gets cut is the end, which is where the crash is. Building it reads
     * files and logcat, so it happens on a worker; the chooser opens back on the main thread.
     */
    static void shareFrom(final Activity from) {
        if (from == null) return;
        Toast.makeText(from, R.string.diag_building, Toast.LENGTH_SHORT).show();

        final Context app = from.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                final String text = DiagReport.text(app, true);
                final File file = DiagReport.write(app, text);
                from.runOnUiThread(new Runnable() {
                    public void run() {
                        chooser(from, file);
                    }
                });
            }
        }, "diag-share").start();
    }

    private static void chooser(Activity from, File file) {
        if (file == null) {
            Toast.makeText(from, R.string.diag_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(from, from.getPackageName() + ".diag", file);

            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, from.getString(R.string.diag_subject));
            send.putExtra(Intent.EXTRA_STREAM, uri);
            /* the grant travels with the intent, and the clip data is what carries it to a target
               that reads the stream through the chooser rather than the intent */
            send.setClipData(ClipData.newRawUri(from.getString(R.string.diag_title), uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            from.startActivity(Intent.createChooser(send, from.getString(R.string.diag_share_title)));
        } catch (Throwable t) {
            Trace.fail("diag.share", t);
            Toast.makeText(from, R.string.diag_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void copy() {
        try {
            String text = report;
            if (text == null || text.length() == 0) {
                /* the report is read off the disk, so it is never read here on the main thread: the
                   screen has nothing to copy until the worker that reads it has answered */
                toast(R.string.diag_loading);
                return;
            }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) {
                toast(R.string.diag_failed);
                return;
            }
            cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.diag_title), text));
            toast(R.string.diag_copied);
        } catch (Throwable t) {
            toast(R.string.diag_failed);
        }
    }

    private void toast(int res) {
        Toast.makeText(this, getString(res), Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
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
