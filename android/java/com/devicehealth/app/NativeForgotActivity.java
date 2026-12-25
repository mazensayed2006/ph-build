package com.devicehealth.app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.thoughtcrime.securesms.recovery.RecoveryVerifier;

/* OURS: the signed-out "forgot password" screen.
 *
 * The password is only a sign-in credential now: the key that opens anything travels in the 24-word
 * code, so a reset must never need the old password and must never touch the key. What it needs is
 * proof that this is the account's owner, and the only thing a phone with no session has is the
 * code. So the screen takes the words, takes a new password, and sends one call:
 *
 *   POST v1/recovery/password {username, proof, next}
 *
 * `proof` is derived from the words on this phone (RecoveryVerifier) - the words themselves never
 * leave it, and the value that does is not the key that opens the envelope.
 *
 * There is no email step and no second way in. Losing both the password and the code loses the
 * account, and the screen says that in one line rather than offering a door that does not exist.
 *
 * The look is the sign-in screen's, because it is the same moment: same green, same rounded fields,
 * same one primary button with a spinner. Strings are the app's own, from res/values/strings.xml.
 * Nothing here writes the password anywhere, and the code box is emptied as soon as the call lands.
 */
public class NativeForgotActivity extends Activity {

    private EditText userField;
    private EditText codeField;
    private EditText passField;
    private EditText confirmField;
    private View userRow;
    private View codeRow;
    private View passRow;
    private View confirmRow;
    private TextView note;
    private TextView formError;
    private TextView passToggle;
    private Button go;
    private ProgressBar spinner;

    private boolean busy = false;
    /* the form is gone and the confirmation is showing: what back means from here */
    private boolean done = false;
    private boolean shown = false;
    private int textColor;
    private int subColor;
    private int fieldColor;
    private int borderColor;
    private int errorColor;
    private int accent;
    private int onAccent;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Recents.on(this);
        try {
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    getResources().getColor(R.color.bg, getTheme())));
        } catch (Throwable t) {}
        if (!NativeLogin.ENABLED) { finish(); return; }

        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        /* the account screen's own palette (res/values/colors_native_dash.xml and its night twin),
           so this screen follows the system theme like every other one of ours */
        int bg = getColor(R.color.native_dash_bg);
        int card = getColor(R.color.native_dash_card);
        int cardLine = getColor(R.color.native_dash_card_line);
        textColor = getColor(R.color.native_dash_text);
        subColor = getColor(R.color.native_dash_sub);
        fieldColor = getColor(R.color.native_dash_field);
        borderColor = getColor(R.color.native_dash_border);
        errorColor = getColor(R.color.native_dash_error);
        onAccent = getColor(R.color.native_on_accent);
        accent = getColor(R.color.native_accent);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPaddingRelative(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(28);
        back.setTextColor(textColor);
        back.setGravity(Gravity.CENTER);
        back.setPaddingRelative(0, 0, dp(12), 0);
        back.setContentDescription(getString(R.string.native_login_back));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        TextView title = new TextView(this);
        title.setText(R.string.native_forgot_title);
        title.setTextSize(20);
        title.setTextColor(textColor);
        head.addView(back);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(head);

        LinearLayout cardBox = new LinearLayout(this);
        cardBox.setOrientation(LinearLayout.VERTICAL);
        cardBox.setPaddingRelative(dp(22), dp(22), dp(22), dp(18));
        cardBox.setBackground(round(card, dp(22), dp(1), cardLine));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(22);
        page.addView(cardBox, cardLp);

        note = new TextView(this);
        note.setText(R.string.native_forgot_note);
        note.setTextSize(14);
        note.setTextColor(subColor);
        note.setLineSpacing(dp(3), 1f);
        cardBox.addView(note);

        userField = input(false);
        userField.setAutofillHints(View.AUTOFILL_HINT_USERNAME);
        LinearLayout userBox = fieldBox(R.string.native_login_username, userField, null);
        userRow = userBox.getChildAt(1);
        cardBox.addView(userBox, gap(18));

        codeField = words();
        LinearLayout codeBox = fieldBox(R.string.native_forgot_code, codeField, null);
        codeRow = codeBox.getChildAt(1);
        cardBox.addView(codeBox, gap(16));

        passField = input(true);
        /* no autofill hint on purpose: View has no "new password" constant (it has PASSWORD, which
           would offer the old one), and a field the platform fills with a saved credential is not
           what a new password is typed into */
        passToggle = new TextView(this);
        passToggle.setText(R.string.native_login_show);
        passToggle.setTextSize(13);
        passToggle.setTextColor(accent);
        passToggle.setPaddingRelative(dp(10), dp(8), 0, dp(8));
        passToggle.setContentDescription(getString(R.string.native_login_show));
        passToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleShown(); }
        });
        LinearLayout passBox = fieldBox(R.string.native_profile_new_password, passField, passToggle);
        passRow = passBox.getChildAt(1);
        cardBox.addView(passBox, gap(16));

        confirmField = input(true);
        LinearLayout confirmBox = fieldBox(R.string.native_profile_confirm_password, confirmField, null);
        confirmRow = confirmBox.getChildAt(1);
        cardBox.addView(confirmBox, gap(16));

        /* the one line that has to be on this screen: there is no other way in */
        TextView noFallback = new TextView(this);
        noFallback.setText(R.string.native_forgot_no_fallback);
        noFallback.setTextSize(12);
        noFallback.setTextColor(subColor);
        noFallback.setLineSpacing(dp(2), 1f);
        cardBox.addView(noFallback, gap(14));

        FrameLayout goBox = new FrameLayout(this);
        go = new Button(this);
        go.setAllCaps(false);
        go.setText(R.string.native_forgot_action);
        go.setTextSize(16);
        go.setTextColor(onAccent);
        go.setBackground(round(accent, dp(14), 0, 0));
        go.setPaddingRelative(0, 0, 0, 0);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { submit(); }
        });
        spinner = new ProgressBar(this);
        spinner.setIndeterminate(true);
        FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER);
        spinner.setVisibility(View.GONE);
        goBox.addView(go, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        goBox.addView(spinner, spLp);
        cardBox.addView(goBox, gap(20));

        formError = new TextView(this);
        formError.setTextSize(13);
        formError.setTextColor(errorColor);
        formError.setVisibility(View.GONE);
        cardBox.addView(formError, gap(10));

        setContentView(scroll);
    }

    /* ---------- the pieces, the same as the sign-in screen ---------- */

    private GradientDrawable round(int fill, int radius, int stroke, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radius);
        d.setColor(fill);
        if (stroke > 0) d.setStroke(stroke, strokeColor);
        return d;
    }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        return lp;
    }

    private EditText input(boolean password) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTextColor(textColor);
        e.setBackgroundColor(Color.TRANSPARENT);
        e.setPaddingRelative(0, dp(14), 0, dp(14));
        e.setInputType(password
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        return e;
    }

    /* the 24 words: written on paper in four lines of six, so the box is four lines tall and takes
       line breaks, spaces and any case - PaperCode.normalize is what reads it */
    private EditText words() {
        EditText e = new EditText(this);
        e.setSingleLine(false);
        e.setMinLines(3);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setTextSize(15);
        e.setTextColor(textColor);
        e.setBackgroundColor(Color.TRANSPARENT);
        e.setPaddingRelative(0, dp(12), 0, dp(12));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setHint(R.string.native_forgot_code_hint);
        return e;
    }

    private LinearLayout fieldBox(int labelRes, final EditText field, View end) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(labelRes);
        label.setTextSize(12);
        label.setTextColor(subColor);
        box.addView(label, gap(0));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(14), 0, dp(14), 0);
        row.setBackground(round(fieldColor, dp(14), dp(1), borderColor));
        row.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (end != null) row.addView(end);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(8);
        box.addView(row, rowLp);

        final View ring = row;
        field.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean has) {
                ring.setBackground(round(fieldColor, dp(14), dp(1), has ? accent : borderColor));
            }
        });
        return box;
    }

    private void toggleShown() {
        shown = !shown;
        int type = shown
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passField.setInputType(type);
        confirmField.setInputType(type);
        passField.setSelection(passField.getText().length());
        confirmField.setSelection(confirmField.getText().length());
        passToggle.setText(shown ? R.string.native_login_hide : R.string.native_login_show);
        passToggle.setContentDescription(getString(shown ? R.string.native_login_hide : R.string.native_login_show));
    }

    /* ---------- the one call ---------- */

    private void submit() {
        if (busy) return;
        final String username = userField.getText().toString().trim();
        final String code = codeField.getText().toString().trim();
        final String next = passField.getText().toString();
        final String confirm = confirmField.getText().toString();

        mark(userRow, false);
        mark(codeRow, false);
        mark(passRow, false);
        mark(confirmRow, false);
        formError.setVisibility(View.GONE);

        if (username.length() == 0) {
            mark(userRow, true);
            show(getString(R.string.native_login_err_empty));
            return;
        }
        if (code.length() == 0) {
            mark(codeRow, true);
            show(getString(R.string.native_forgot_err_code_empty));
            return;
        }
        if (next.length() < 8) {
            mark(passRow, true);
            show(getString(R.string.native_profile_password_short));
            return;
        }
        if (!next.equals(confirm)) {
            mark(confirmRow, true);
            show(getString(R.string.native_profile_password_mismatch));
            return;
        }

        setBusy(true);
        new Thread(new Runnable() {
            public void run() {
                /* the words become the proof here, off the UI thread: 600,000 rounds of PBKDF2 is
                   deliberately slow, and it is the same stretch the envelope uses */
                String proof;
                try {
                    proof = RecoveryVerifier.INSTANCE.of(code);
                } catch (Throwable t) {
                    final String why = getString(R.string.native_forgot_err_code);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            setBusy(false);
                            mark(codeRow, true);
                            show(why);
                        }
                    });
                    return;
                }
                final NativeLogin.Result r = NativeLogin.reset(username, proof, next);
                runOnUiThread(new Runnable() {
                    public void run() { landed(r); }
                });
            }
        }).start();
    }

    private void landed(NativeLogin.Result r) {
        if (r.kind == NativeLogin.OK) {
            /* OURS: the server said whether this account has a PIN; the device lock follows it */
            if (r.hasPin != null) PinStore.setAccountHasPin(this, r.hasPin.booleanValue());
            passField.setText("");
            confirmField.setText("");
            codeField.setText("");
            NativeLogin.saveSession(this, r.token, new NativeLogin.Saved() {
                public void onSaved(boolean ok) {
                    setBusy(false);
                    if (!ok && !NativeLogin.stored(NativeForgotActivity.this, r.token)) {
                        show(getString(R.string.native_login_err_store));
                        return;
                    }
                    /* the session is stored, so this screen has done its job - but it says one more
                       thing before it closes: the password is not the data. A person who resets and
                       then opens an empty app would think the reset ate it. */
                    showDone();
                }
            });
            return;
        }
        setBusy(false);
        if (r.kind == NativeLogin.OFFLINE) {
            show(getString(R.string.native_login_err_network));
            return;
        }
        /* the worker's machine code picks the sentence; anything else is shown as it came, because
           it is the true one and this screen has nothing better to say */
        if ("code_mismatch".equals(r.code)) { show(getString(R.string.native_forgot_err_mismatch)); return; }
        if ("too_many".equals(r.code)) { show(getString(R.string.native_forgot_err_too_many)); return; }
        if ("password_short".equals(r.code)) { show(getString(R.string.native_profile_password_short)); return; }
        show(r.message != null && r.message.length() > 0 ? r.message : getString(R.string.native_forgot_err_mismatch));
    }

    /* the session is already stored: leaving this screen any way at all - the button or the system
       back - has to report the same thing, or the sign-in behind it would sit there looking signed
       out while a session exists */
    private void leaveSignedIn() {
        setResult(RESULT_OK);
        finish();
    }

    @Override
    public void onBackPressed() {
        if (done) { leaveSignedIn(); return; }
        super.onBackPressed();
    }

    /* The success side: one sentence, and the way on. Nothing here is a dialog, because a dialog is
       dismissed without being read and this is the line that stops "the reset deleted everything". */
    private void showDone() {
        int bg = getColor(R.color.native_dash_bg);
        int card = getColor(R.color.native_dash_card);
        int cardLine = getColor(R.color.native_dash_card_line);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPaddingRelative(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout cardBox = new LinearLayout(this);
        cardBox.setOrientation(LinearLayout.VERTICAL);
        cardBox.setPaddingRelative(dp(22), dp(22), dp(22), dp(18));
        cardBox.setBackground(round(card, dp(22), dp(1), cardLine));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(22);
        page.addView(cardBox, cardLp);

        TextView doneTitle = new TextView(this);
        doneTitle.setText(R.string.native_profile_password_changed);
        doneTitle.setTextSize(18);
        doneTitle.setTextColor(textColor);
        cardBox.addView(doneTitle);

        TextView restore = new TextView(this);
        restore.setText(R.string.native_forgot_done_restore);
        restore.setTextSize(14);
        restore.setTextColor(subColor);
        restore.setLineSpacing(dp(3), 1f);
        cardBox.addView(restore, gap(10));

        Button next = new Button(this);
        next.setAllCaps(false);
        next.setText(R.string.native_forgot_done_continue);
        next.setTextSize(16);
        next.setTextColor(onAccent);
        next.setBackground(round(accent, dp(14), 0, 0));
        next.setPaddingRelative(0, 0, 0, 0);
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { leaveSignedIn(); }
        });
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        nextLp.topMargin = dp(22);
        cardBox.addView(next, nextLp);

        done = true;
        setContentView(scroll);
    }

    private void mark(View row, boolean bad) {
        if (row == null) return;
        row.setBackground(round(fieldColor, dp(14), dp(1), bad ? errorColor : borderColor));
    }

    private void show(String s) {
        formError.setText(s);
        formError.setVisibility(View.VISIBLE);
    }

    private void setBusy(boolean on) {
        busy = on;
        if (go == null) return;
        go.setEnabled(!on);
        go.setTextColor(on ? Color.TRANSPARENT : onAccent);
        spinner.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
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
