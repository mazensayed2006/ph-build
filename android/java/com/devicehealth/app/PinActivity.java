package com.devicehealth.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/* OURS: the chat lock as a native screen - set up a PIN, verify a PIN, and open with a fingerprint.

   It does what src/app.js does on the same screen (the #scrPin section of src/index.html):
     - the PIN is 4 to 6 digits, typed on the same pad (1-9, delete, confirm), and it submits itself
       on the sixth digit;
     - a right PIN is checked with the server first (POST /api/pin/verify) and, when there is no
       answer, against the record kept on this phone (PinStore, the web's ph_pin_local: PBKDF2-HMAC-
       SHA256, 120000 iterations, 256 bits, a random 16-byte salt);
     - a wrong PIN says so and buzzes once; an ended session (401) says the session is over;
     - the fingerprint is offered first, on the way in, exactly as the web lock screen does it: the
       prompt opens by itself a moment after the screen appears, and the PIN stays as the fallback;
     - a PIN that is accepted re-makes the fingerprint key when the phone gained a new fingerprint.

   Nothing calls this activity yet and nothing is declared for it in AndroidManifest.xml: ENABLED is
   false, an accidental launch finishes at once, and the wiring (manifest entry, the gate in
   MainActivity, the bridge call from the web) is written down in android/docs/native-pin.md. */
public class PinActivity extends Activity {

    /* THE FLAG. Off: the screen exists, compiles and does nothing until it is turned on with the
       wiring in android/docs/native-pin.md. */
    public static final boolean ENABLED = false;

    public static final String EXTRA_MODE = "pin_mode";
    public static final String MODE_VERIFY = "verify";
    public static final String MODE_SETUP = "setup";
    /* the caller may pass the WebView it already has, so the two copies of the record stay in step */
    public static final String EXTRA_HAS_WEB = "pin_has_web";

    /* "is the lock on this phone?" - true whenever a record exists, on every open, with no grace
       period after a good unlock: that is what "required on every open" means here */
    public static boolean required(Context c) {
        return PinStore.has(c);
    }

    private int cBg, cCard, cText, cMuted, cTrack, cAccent, cRed;
    private boolean dark;

    private String mode = MODE_VERIFY;
    private String buf = "";
    private String firstEntry = null;   /* setup: the digits of the first step */
    private boolean busy = false;

    private TextView label, error;
    private LinearLayout dots;
    private LinearLayout padBox;
    private TextView bioBtn;
    private TextView forgotBtn;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable round(int fill, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        return g;
    }

    private GradientDrawable outline(int fill, float radius, int stroke, int strokeColor) {
        GradientDrawable g = round(fill, radius);
        g.setStroke(stroke, strokeColor);
        return g;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        /* screenshots work inside the app: nothing on this screen puts FLAG_SECURE on the window */
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable t) {}
        if (!ENABLED) {
            finish();
            return;
        }
        Intent it = getIntent();
        if (it != null && MODE_SETUP.equals(it.getStringExtra(EXTRA_MODE))) mode = MODE_SETUP;

        dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        /* the palette the web lock screen uses (src/styles.css: --bg, --card, --track, --acc, --red) */
        cBg = dark ? 0xFF000000 : 0xFFF7F7F7;
        cCard = dark ? 0xFF242424 : 0xFFFFFFFF;
        cText = dark ? 0xFFF2F2F2 : 0xFF000000;
        cMuted = dark ? 0x99FFFFFF : 0x99000000;
        cTrack = dark ? 0xFF2D2D2D : 0xFFEDEDED;
        cAccent = 0xFF3482FF;
        cRed = dark ? 0xFFFF6B5E : 0xFFE94634;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);

        /* ---- header: back, title, "locked" ---- */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(18), dp(16), dp(18), dp(10));

        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(22);
        back.setTextColor(cText);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setResult(RESULT_CANCELED);
                finish();
            }
        });
        head.addView(back);

        TextView title = new TextView(this);
        title.setText(R.string.pin_title);
        title.setTextSize(20);
        title.setTextColor(cText);
        LinearLayout.LayoutParams tp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(dp(10));
        title.setLayoutParams(tp);
        head.addView(title);

        TextView pill = new TextView(this);
        pill.setText(R.string.pin_state_locked);
        pill.setTextSize(12);
        pill.setTextColor(cMuted);
        head.addView(pill);
        root.addView(head);

        /* ---- the card ---- */
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(16), dp(4), dp(16), dp(26));
        root.addView(wrap);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(round(cCard, dp(16)));
        card.setPadding(dp(16), dp(26), dp(16), dp(26));
        wrap.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        label = new TextView(this);
        label.setText(MODE_SETUP.equals(mode) ? R.string.pin_setup : R.string.pin_enter);
        label.setTextSize(16);
        label.setTextColor(cText);
        label.setGravity(Gravity.CENTER);
        card.addView(label, lpTop(dp(20)));

        /* ---- the dots: six, 12dp, 14dp apart, left to right ---- */
        dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 17) dots.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.addView(dots, lpTop(dp(20)));
        buildDots();

        /* ---- the fingerprint, first in the reading order, as on the web ---- */
        bioBtn = new TextView(this);
        bioBtn.setText(R.string.pin_bio);
        bioBtn.setTextSize(16);
        bioBtn.setTextColor(cText);
        bioBtn.setGravity(Gravity.CENTER);
        bioBtn.setPadding(dp(16), dp(9), dp(16), dp(9));
        bioBtn.setBackground(outline(cCard, dp(999), Math.max(1, dp(0.5f)), cTrack));
        bioBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                askFinger();
            }
        });
        card.addView(bioBtn, lpTop(dp(20)));

        /* ---- the pad: 1-9, delete, 0, confirm ---- */
        padBox = new LinearLayout(this);
        padBox.setOrientation(LinearLayout.VERTICAL);
        int width = Math.min(dp(290), getResources().getDisplayMetrics().widthPixels - dp(96));
        card.addView(padBox, lpTop(dp(20), width));
        buildPad();

        error = new TextView(this);
        error.setTextSize(12.5f);
        error.setTextColor(cRed);
        error.setGravity(Gravity.CENTER);
        error.setVisibility(View.GONE);
        card.addView(error, lpTop(dp(10)));

        forgotBtn = new TextView(this);
        forgotBtn.setText(R.string.pin_forgot);
        forgotBtn.setTextSize(15);
        forgotBtn.setTextColor(cAccent);
        forgotBtn.setGravity(Gravity.CENTER);
        forgotBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
        forgotBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                askPassword();
            }
        });
        card.addView(forgotBtn, lpTop(dp(6)));
        if (MODE_SETUP.equals(mode)) forgotBtn.setVisibility(View.GONE);

        setContentView(root);

        refreshBio();
        /* the web waits 220ms after the screen appears and then opens the fingerprint by itself */
        if (MODE_VERIFY.equals(mode) && BioUnlock.canOpen(this)) {
            root.postDelayed(new Runnable() {
                public void run() {
                    askFinger();
                }
            }, 220);
        }
    }

    private LinearLayout.LayoutParams lpTop(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = top;
        return p;
    }

    private LinearLayout.LayoutParams lpTop(int top, int width) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                width, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = top;
        return p;
    }

    private void buildDots() {
        dots.removeAllViews();
        for (int i = 0; i < 6; i++) {
            View d = new View(this);
            d.setBackground(round(i < buf.length() ? cAccent : cTrack, dp(999)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(12), dp(12));
            p.setMarginStart(i == 0 ? 0 : dp(14));
            dots.addView(d, p);
        }
    }

    private void buildPad() {
        padBox.removeAllViews();
        String[][] rows = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"},
                {"del", "0", "ok"}};
        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (r > 0) rp.topMargin = dp(14);
            padBox.addView(row, rp);
            for (int c = 0; c < 3; c++) {
                final String k = rows[r][c];
                TextView btn = new TextView(this);
                btn.setText("del".equals(k) ? "\u232b" : ("ok".equals(k) ? "\u2713" : k));
                btn.setTextSize(22);
                btn.setGravity(Gravity.CENTER);
                if ("ok".equals(k)) {
                    btn.setTextColor(Color.WHITE);
                    btn.setBackground(round(cAccent, dp(999)));
                } else if ("del".equals(k)) {
                    btn.setTextColor(cMuted);
                    btn.setBackground(round(cTrack, dp(999)));
                } else {
                    btn.setTextColor(cText);
                    btn.setBackground(round(cTrack, dp(999)));
                }
                btn.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        onKey(k);
                    }
                });
                LinearLayout.LayoutParams p =
                        new LinearLayout.LayoutParams(0, dp(66), 1f);
                p.setMarginStart(c == 0 ? 0 : dp(14));
                row.addView(btn, p);
            }
        }
    }

    private void refreshBio() {
        bioBtn.setVisibility(BioUnlock.canOpen(this) ? View.VISIBLE : View.GONE);
    }

    private void onKey(String k) {
        if (busy) return;
        error.setVisibility(View.GONE);
        if ("del".equals(k)) {
            if (buf.length() > 0) buf = buf.substring(0, buf.length() - 1);
            buildDots();
            return;
        }
        if ("ok".equals(k)) {
            submit();
            return;
        }
        if (buf.length() >= 6) return;
        buf = buf + k;
        buildDots();
        if (buf.length() == 6) submit();
    }

    private void showError(int res) {
        error.setText(res);
        error.setVisibility(View.VISIBLE);
    }

    private void buzz() {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(40, 120));
        } catch (Throwable t) {}
    }

    private void submit() {
        if (buf.length() < 4) {
            showError(R.string.pin_short);
            return;
        }
        final String pin = buf;
        if (MODE_SETUP.equals(mode)) {
            if (firstEntry == null) {
                firstEntry = pin;
                buf = "";
                buildDots();
                label.setText(R.string.pin_confirm);
                return;
            }
            if (!firstEntry.equals(pin)) {
                firstEntry = null;
                buf = "";
                buildDots();
                label.setText(R.string.pin_setup);
                showError(R.string.pin_mismatch);
                buzz();
                return;
            }
            saveOnServer(pin);
            return;
        }
        verifyPin(pin);
    }

    /* the web's order: the server first, the phone's own record when the server cannot be reached */
    private void verifyPin(final String pin) {
        busy = true;
        new Thread(new Runnable() {
            public void run() {
                final int code = PinServer.verify(PinActivity.this, pin);
                runOnUiThread(new Runnable() {
                    public void run() {
                        busy = false;
                        if (code == 200) {
                            PinStore.save(PinActivity.this, pin);
                            reArmFinger();
                            done(RESULT_OK, 0);
                            return;
                        }
                        if (code == 403) {
                            buf = "";
                            buildDots();
                            showError(R.string.pin_wrong);
                            buzz();
                            return;
                        }
                        if (code == 401) {
                            /* the session is gone: there is nothing to verify against */
                            Toast.makeText(PinActivity.this, R.string.pin_session_ended,
                                    Toast.LENGTH_LONG).show();
                            setResult(RESULT_CANCELED);
                            finish();
                            return;
                        }
                        /* no answer from the server: check the PIN right here */
                        int local = PinStore.check(PinActivity.this, pin);
                        if (local == PinStore.MATCH) {
                            reArmFinger();
                            done(RESULT_OK, R.string.pin_offline_ok);
                            return;
                        }
                        if (local == PinStore.NO_MATCH) {
                            buf = "";
                            buildDots();
                            showError(R.string.pin_wrong);
                            buzz();
                            return;
                        }
                        done(RESULT_OK, R.string.pin_offline_open);
                    }
                });
            }
        }).start();
    }

    private void saveOnServer(final String pin) {
        busy = true;
        new Thread(new Runnable() {
            public void run() {
                final int set = PinServer.set(PinActivity.this, pin, "");
                int code = set;
                if (set == 200) code = PinServer.verify(PinActivity.this, pin);
                final int result = code;
                runOnUiThread(new Runnable() {
                    public void run() {
                        busy = false;
                        if (result == 200) {
                            PinStore.save(PinActivity.this, pin);
                            reArmFinger();
                            done(RESULT_OK, R.string.pin_set_done);
                            return;
                        }
                        if (result == 403) {
                            showError(R.string.pin_wrong);
                            return;
                        }
                        if (result == 401) {
                            Toast.makeText(PinActivity.this, R.string.pin_session_ended,
                                    Toast.LENGTH_LONG).show();
                            setResult(RESULT_CANCELED);
                            finish();
                            return;
                        }
                        if (result == 400) {
                            showError(R.string.pin_short);
                            return;
                        }
                        showError(R.string.pin_forgot_no_connection);
                    }
                });
            }
        }).start();
    }

    private void done(int result, int toastRes) {
        if (toastRes != 0) Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show();
        setResult(result);
        finish();
    }

    /* a correct PIN re-makes the key, so the fingerprint works again after a new one was added
       (src/app.js bioReArm) */
    private void reArmFinger() {
        try {
            if (!BioUnlock.available(this) || !BioUnlock.enabled(this)) return;
            if (!"invalidated".equals(BioUnlock.keyState())) return;
            if (BioUnlock.turnOn()) BioUnlock.setEnabled(this, true);
        } catch (Throwable t) {}
    }

    private void askFinger() {
        if (busy) return;
        if (!BioUnlock.canOpen(this)) return;
        BioUnlock.ask(this, new BioUnlock.Result() {
            public void onResult(boolean ok, String why) {
                if (ok) {
                    buf = "";
                    buildDots();
                    done(RESULT_OK, R.string.pin_opened_bio);
                    return;
                }
                if ("invalidated".equals(why)) {
                    refreshBio();
                    showError(R.string.pin_bio_new);
                    return;
                }
                if ("old".equals(why)) {
                    showError(R.string.pin_bio_old);
                    return;
                }
                if ("cancel".equals(why)) return;
                showError(R.string.pin_bio_failed);
            }
        });
    }

    /* "forgot the PIN?": the account password drops the lock, the same way the web does it with
       POST /api/pin/clear (src/app.js:1529) */
    private void askPassword() {
        if (!PinServer.hasSession(this)) {
            showError(R.string.pin_session_ended);
            return;
        }
        final EditText pw = new EditText(this);
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pw.setHint(R.string.pin_forgot_password);
        new AlertDialog.Builder(this)
                .setTitle(R.string.pin_forgot_title)
                .setView(pw)
                .setPositiveButton(R.string.pin_confirm_action, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        clearLock(String.valueOf(pw.getText()));
                    }
                })
                .setNegativeButton(R.string.pin_cancel, null)
                .show();
    }

    private void clearLock(final String password) {
        busy = true;
        new Thread(new Runnable() {
            public void run() {
                final int code = PinServer.clearWithPassword(PinActivity.this, password);
                runOnUiThread(new Runnable() {
                    public void run() {
                        busy = false;
                        if (code == 200) {
                            PinStore.clear(PinActivity.this);
                            done(RESULT_OK, R.string.pin_cleared);
                            return;
                        }
                        if (code == 403) {
                            showError(R.string.pin_forgot_wrong_password);
                            return;
                        }
                        if (code == 401) {
                            showError(R.string.pin_session_ended);
                            return;
                        }
                        showError(R.string.pin_forgot_no_connection);
                    }
                });
            }
        }).start();
    }
}
