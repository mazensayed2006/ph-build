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
 * OURS: Diagnostics - the error log and the device report on one screen, reached from one row.
 *
 * There used to be two doors to the same thing: an error-log screen off the account page and a
 * device-report screen off Settings. Two doors meant two answers to "where do I look", and the one
 * on Settings shared a report that named the app's own parts to whoever it was sent to.
 *
 * So there is one screen now. It shows the neutral report - build, device, storage, battery,
 * network, one word for the account, failure counts by kind - and under it the error log's own
 * lines, which are for this phone and not for sending.
 *
 * Share hands over the neutral report and nothing else. The full record - trace, error text,
 * logcat - is one deliberate action below the buttons, labelled as what it is, and it is never
 * what Share builds. The eight characters of the build are in the header, so any line pasted from
 * this phone names its own build.
 *
 * Nothing here is built on the main thread. The report is read from files and samples the CPU, so
 * it is assembled on a worker and painted when it arrives; Share does the same and opens the
 * chooser from the main thread.
 */
public class DiagActivity extends Activity {

    private static final String NEUTRAL_FILE = "device-report.txt";
    private static final String FULL_FILE = "full-diagnostic.txt";

    private TextView body;
    /* what the screen is showing: Copy copies this, Share builds the neutral report again */
    private String shown = "";
    private String neutral = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Recents.on(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.native_dash_bg));
        int pad = dp(16);
        root.setPaddingRelative(pad, pad, pad, pad);

        /* the header every screen of ours has: back, the screen's name, and this build's number */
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
        title.setText(R.string.diag_screen_title);
        title.setTextSize(20);
        title.setTextColor(getColor(R.color.native_dash_text));

        /* THE BUILD, WHERE HE CAN SEE IT. He was told to look for it here and it was not here: a
           trace pasted from this phone now names its own build without anyone having to ask. */
        TextView build = new TextView(this);
        build.setText(DiagReport.sha8());
        build.setTextSize(11);
        build.setTextColor(getColor(R.color.native_dash_sub));
        build.setTextIsSelectable(true);

        head.addView(back);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(build);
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
                shareNeutral();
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

        /* BELOW THE BUTTONS, ON PURPOSE. The full record is the thing that names the app's parts,
           so it is not on the row a person reaches for to send something: it is one line, it says
           what it is, and it is the only way to it. */
        TextView full = new TextView(this);
        full.setText(R.string.diag_full);
        full.setTextSize(12);
        full.setTextColor(getColor(R.color.native_dash_sub));
        full.setPaddingRelative(0, dp(14), 0, dp(6));
        full.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                fullFrom(DiagActivity.this);
            }
        });
        root.addView(full);

        TextView clear = new TextView(this);
        clear.setText(R.string.diag_clear);
        clear.setTextSize(12);
        clear.setTextColor(getColor(R.color.native_dash_sub));
        clear.setPaddingRelative(0, dp(6), 0, 0);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                /* the log AND the trace: clearing one left the ring to repaint the other */
                ErrorLog.clear(DiagActivity.this);
                Trace.clear(DiagActivity.this);
                Toast.makeText(DiagActivity.this, R.string.diag_cleared, Toast.LENGTH_SHORT).show();
                load();
            }
        });
        root.addView(clear);

        setContentView(root);

        load();
    }

    /* ---------- reading ---------- */

    private void load() {
        body.setText(R.string.diag_loading);
        new Thread(new Runnable() {
            public void run() {
                final String n = DiagReport.neutral(DiagActivity.this);
                final String log = ErrorLog.text(DiagActivity.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        neutral = n == null ? "" : n;
                        String tail = DiagReport.tail(log, 200);
                        StringBuilder all = new StringBuilder(neutral);
                        all.append('\n');
                        all.append("== error log ==\n");
                        all.append(tail.length() == 0 ? getString(R.string.diag_empty) : tail);
                        shown = all.toString();
                        body.setText(shown);
                    }
                });
            }
        }, "diag-read").start();
    }

    /* ---------- handing it over ---------- */

    /** The one tap on this screen: the neutral report, written to one file, in the share sheet. */
    private void shareNeutral() {
        shareFrom(this);
    }

    /**
     * The neutral report, from any screen that shares one.
     *
     * Static because the crash screen uses the same tap: a crash is the case this exists for, and
     * the person who has to send it should not have to find another screen first.
     *
     * The file is what is shared, not the text: a chat app that receives a 30 KB paste truncates
     * it, and the part that gets cut is the end. Building it reads files, so it happens on a
     * worker; the chooser opens back on the main thread.
     */
    static void shareFrom(final Activity from) {
        if (from == null) return;
        Toast.makeText(from, R.string.diag_building, Toast.LENGTH_SHORT).show();

        final Context app = from.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                final String text = DiagReport.neutral(app);
                final File file = DiagReport.write(app, text, NEUTRAL_FILE);
                from.runOnUiThread(new Runnable() {
                    public void run() {
                        chooser(from, file, from.getString(R.string.diag_share_title));
                    }
                });
            }
        }, "diag-share").start();
    }

    /**
     * The full record, on purpose: trace, error text, logcat, under its own name.
     *
     * The crash screen is the one place that calls this without the line on the diagnostics screen:
     * a person looking at a crash is already sending the crash.
     */
    static void fullFrom(final Activity from) {
        if (from == null) return;
        Toast.makeText(from, R.string.diag_building, Toast.LENGTH_SHORT).show();

        final Context app = from.getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                final String text = DiagReport.text(app, true);
                final File file = DiagReport.write(app, text, FULL_FILE);
                from.runOnUiThread(new Runnable() {
                    public void run() {
                        chooser(from, file, from.getString(R.string.diag_full_share));
                    }
                });
            }
        }, "diag-full").start();
    }

    private static void chooser(Activity from, File file, String title) {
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
            send.setClipData(ClipData.newRawUri(from.getString(R.string.diag_subject), uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            from.startActivity(Intent.createChooser(send, title));
        } catch (Throwable t) {
            Trace.fail("diag.share", t);
            Toast.makeText(from, R.string.diag_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void copy() {
        try {
            String text = shown;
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
            cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.diag_subject), text));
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
