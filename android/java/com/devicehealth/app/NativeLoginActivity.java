package com.devicehealth.app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/* OURS: the native sign-in screen - username and password, the same two calls the web form makes
   (src/app.js doAuth), the same errors it shows, and the same place left behind for the rest of
   the app: the token in the page's localStorage, 'ph_t'.

   It is NOT wired in: NativeLogin.ENABLED is false, this activity is not in AndroidManifest.xml
   and nothing navigates here. See android/NATIVE-LOGIN.md for what turning it on takes.

   The wording is the web form's own, in res/values/strings.xml (English, the page's dictionary)
   and res/values-ar/strings.xml (Arabic, the page's literals), with one deliberate difference:
   the button reads دخول / Sign in rather than the page's مزامنة / Sync, which changes meaning
   once the form has been toggled. */
public class NativeLoginActivity extends Activity {

    private EditText userField;
    private EditText passField;
    private EditText displayField;
    private View displayBox;
    private TextView note;
    private TextView err;
    private Button go;
    private Button toggle;

    private boolean register = false;
    private boolean busy = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!NativeLogin.ENABLED) { finish(); return; }

        int pad = dp(20);
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad);
        scroll.addView(col, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        /* the header the page draws above the card: back, the title, and its "آمن" pill */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(26);
        back.setPadding(dp(4), 0, dp(12), 0);
        back.setContentDescription(getString(R.string.native_login_back));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        TextView title = new TextView(this);
        title.setText(R.string.native_login_title);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        TextView pill = new TextView(this);
        pill.setText(R.string.native_login_secure);
        pill.setTextSize(12);
        head.addView(back);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(pill);
        col.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        note = new TextView(this);
        note.setText(R.string.native_login_note_login);
        note.setTextSize(14);
        note.setPadding(0, dp(20), 0, 0);
        col.addView(note);

        userField = new EditText(this);
        userField.setSingleLine(true);
        userField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        userField.setAutofillHints(View.AUTOFILL_HINT_USERNAME);

        passField = new EditText(this);
        passField.setSingleLine(true);
        passField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passField.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        passField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        passField.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) { submit(); return true; }
                return false;
            }
        });

        displayField = new EditText(this);
        displayField.setSingleLine(true);
        displayField.setInputType(InputType.TYPE_CLASS_TEXT);

        col.addView(fieldBox(R.string.native_login_username, userField), fieldParams());
        col.addView(fieldBox(R.string.native_login_password, passField), fieldParams());
        displayBox = fieldBox(R.string.native_login_display, displayField);
        displayBox.setVisibility(View.GONE);
        col.addView(displayBox, fieldParams());

        go = new Button(this);
        go.setAllCaps(false);
        go.setText(R.string.native_login_action_login);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { submit(); }
        });
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        goLp.topMargin = dp(24);
        col.addView(go, goLp);

        toggle = new Button(this);
        toggle.setAllCaps(false);
        toggle.setText(R.string.native_login_toggle_register);
        toggle.setTextColor(getColor(R.color.accent));
        toggle.setBackgroundColor(Color.TRANSPARENT);
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { switchMode(); }
        });
        col.addView(toggle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        err = new TextView(this);
        err.setTextColor(Color.parseColor("#FF3B30"));
        err.setTextSize(14);
        err.setPadding(0, dp(12), 0, 0);
        err.setVisibility(View.GONE);
        col.addView(err);

        setContentView(scroll);
    }

    private LinearLayout.LayoutParams fieldParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        return lp;
    }

    private View fieldBox(int labelRes, EditText input) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(labelRes);
        label.setTextSize(13);
        box.addView(label);
        box.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    /* the page's toggle (src/app.js lines 1659-1667): mode, field, both labels, the note, and the
       error cleared */
    private void switchMode() {
        register = !register;
        displayBox.setVisibility(register ? View.VISIBLE : View.GONE);
        go.setText(register ? R.string.native_login_action_register : R.string.native_login_action_login);
        toggle.setText(register ? R.string.native_login_toggle_login : R.string.native_login_toggle_register);
        note.setText(register ? R.string.native_login_note_register : R.string.native_login_note_login);
        err.setVisibility(View.GONE);
    }

    /* the page's doAuth (src/app.js lines 1672-1695), in the same order */
    private void submit() {
        if (busy) return;
        final String username = userField.getText().toString().trim();
        final String password = passField.getText().toString();
        final String display = displayField.getText().toString().trim();
        err.setVisibility(View.GONE);
        if (username.length() == 0 || password.length() == 0) {
            showError(getString(R.string.native_login_err_empty));
            return;
        }
        setBusy(true);
        final boolean asRegister = register;
        new Thread(new Runnable() {
            public void run() {
                final NativeLogin.Result r = NativeLogin.signIn(username, password, asRegister, display);
                runOnUiThread(new Runnable() {
                    public void run() { landed(r); }
                });
            }
        }).start();
    }

    private void landed(NativeLogin.Result r) {
        if (r.kind == NativeLogin.OK) {
            /* the page empties the password box the moment the token is in (src/app.js line 1687);
               the password itself is never written anywhere */
            passField.setText("");
            final String origin = NativeLogin.originOf(MainActivity.BASE);
            NativeLogin.saveSession(this, origin, r.token, new NativeLogin.Saved() {
                public void onSaved(boolean ok) {
                    setBusy(false);
                    if (!ok) { showError(getString(R.string.native_login_err_store)); return; }
                    setResult(RESULT_OK);
                    finish();
                }
            });
            return;
        }
        setBusy(false);
        if (r.kind == NativeLogin.AUTH) {
            /* a 401 from an endpoint that is not the sign-in: a session that ended. The sign-in
               itself never lands here - a wrong password is FAILED, in the worker's own words */
            NativeLogin.clearSession(NativeLogin.originOf(MainActivity.BASE));
            showError(getString(R.string.native_login_err_session));
            return;
        }
        if (r.kind == NativeLogin.OFFLINE) { showError(getString(R.string.native_login_err_network)); return; }
        /* a refusal with no text from the worker: say what a refusal means */
        showError(r.message != null && r.message.length() > 0 ? r.message : getString(R.string.native_login_err_credentials));
    }

    private void showError(String s) {
        err.setText(s);
        err.setVisibility(View.VISIBLE);
    }

    private void setBusy(boolean on) {
        busy = on;
        if (go != null) go.setEnabled(!on);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
