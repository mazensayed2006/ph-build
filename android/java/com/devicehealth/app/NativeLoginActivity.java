package com.devicehealth.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.devicehealth.app.passkey.PasskeyCallback;
import com.devicehealth.app.passkey.PasskeyFailure;
import com.devicehealth.app.passkey.PasskeyOutcome;
import com.devicehealth.app.passkey.PasskeyText;
import com.devicehealth.app.passkey.Passkeys;

/* OURS: the native sign-in screen - username and password, the same two calls the web form makes
   (src/app.js doAuth), and the same place left behind for the rest of the app: the token in the
   page's localStorage, 'ph_t'.

   It is wired in: the page's hidden five taps ask MainActivity's bridge for it, the activity is
   declared in AndroidManifest.xml, and it is started for a result so the page can take the token
   and carry on without a reload. See android/NATIVE-LOGIN.md.

   The look is the app's own, not the page's: the green it uses everywhere (#03CF78), rounded
   fields, a clear focus ring, one primary button with a spinner while the call is out, and the
   light/dark pair the app already switches between. The words are still the page's, from
   res/values/strings.xml and res/values-ar/strings.xml - except the button, which says
   دخول / Sign in rather than the page's مزامنة / Sync.

   Nothing here changes how the app behaves around it: no window flags (screenshots keep working),
   no lock of its own (the sign-in sits behind the same flow the page has), and back closes the
   screen. */
public class NativeLoginActivity extends Activity {

    /* set when this phone has no identity of its own after a sign-in: the screen offers the way to
       get the real one instead of letting the first key use make a new pair */
    private volatile boolean needsLink;
    /* OURS: set by the confirm screen only. Nothing else mints a key on this phone. */
    private boolean mintNewKey = false;
    /* the dialog is asked once per attempt: "not now" used to drop the sign-in on the floor, so the
       form came back and the same question was put again on the next try, for ever */
    private boolean askedMint = false;
    /* signed in, and the account's key is somewhere this phone cannot reach without the 24 words */
    private volatile boolean needsCode;
    private EditText userField;
    private EditText passField;
    private EditText displayField;
    private EditText codeField;
    private View displayBox;
    /* the eight characters the owner reads out: the way back in for a removed phone, and the pairing
       for an invited one. Hidden until it is asked for, so an ordinary sign-in is two fields. */
    private View codeBox;
    private TextView codeLink;
    /* the way to the reset screen, under the password field: a person who has forgotten it has
       nothing else to press here */
    private TextView forgotLink;
    private TextView note;
    private TextView formError;
    private TextView passToggle;
    private View userRow;
    private View passRow;
    private Button go;
    private ProgressBar spinner;
    private Button passkeyButton;
    private boolean passkeySupported;

    private boolean register = false;
    private boolean busy = false;
    private boolean shown = false;
    private int accent;
    private int textColor;
    private int subColor;
    private int fieldColor;
    private int borderColor;
    private int errorColor;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Recents.on(this);
        /* OPAQUE_WINDOW: a native screen covers the page completely - a solid window
           background, so the WebView behind it can never show through a transition */
        try {
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    getResources().getColor(R.color.bg, getTheme())));
        } catch (Throwable t) {}
        if (!NativeLogin.ENABLED) { finish(); return; }

        /* the keyboard pushes the form up instead of covering the field being typed in */
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int bg = night ? 0xFF070B12 : 0xFFF5F7F8;
        int card = night ? 0xFF111820 : 0xFFFFFFFF;
        textColor = night ? 0xFFF1F5F7 : 0xFF0F1519;
        subColor = night ? 0xFF8FA1AC : 0xFF6B7A85;
        fieldColor = night ? 0xFF1A232C : 0xFFF2F5F6;
        borderColor = night ? 0xFF26323C : 0xFFE2E8EB;
        errorColor = night ? 0xFFFF6B6B : 0xFFE5484D;
        accent = getColor(R.color.native_accent);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPaddingRelative(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        /* the header: back, the title, the page's "آمن" pill */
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
        title.setText(R.string.native_login_title);
        title.setTextSize(20);
        title.setTextColor(textColor);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        TextView pill = new TextView(this);
        pill.setText(R.string.native_login_secure);
        pill.setTextSize(11);
        pill.setTextColor(accent);
        pill.setPaddingRelative(dp(10), dp(4), dp(10), dp(4));
        pill.setBackground(round(0x00000000, dp(20), dp(1), accent));
        head.addView(back);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(pill);
        page.addView(head);

        /* the card: note, the two fields, the button, the toggle, the errors */
        LinearLayout cardBox = new LinearLayout(this);
        cardBox.setOrientation(LinearLayout.VERTICAL);
        cardBox.setPaddingRelative(dp(22), dp(22), dp(22), dp(18));
        cardBox.setBackground(round(card, dp(22), dp(1), night ? 0xFF1D2731 : 0xFFE8EDF0));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(22);
        page.addView(cardBox, cardLp);

        note = new TextView(this);
        note.setText(R.string.native_login_note_login);
        note.setTextSize(14);
        note.setTextColor(subColor);
        note.setLineSpacing(dp(3), 1f);
        cardBox.addView(note);

        userField = input(false);
        userField.setAutofillHints(View.AUTOFILL_HINT_USERNAME);
        LinearLayout userBox = fieldBox(R.string.native_login_username, userField, null);
        userRow = userBox.getChildAt(1);
        cardBox.addView(userBox, gap(18));

        passField = input(true);
        passField.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        passField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        passField.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) { submit(); return true; }
                return false;
            }
        });
        passToggle = new TextView(this);
        passToggle.setText(R.string.native_login_show);
        passToggle.setTextSize(13);
        passToggle.setTextColor(accent);
        passToggle.setPaddingRelative(dp(10), dp(8), 0, dp(8));
        passToggle.setContentDescription(getString(R.string.native_login_show));
        passToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleShown(); }
        });
        LinearLayout passBox = fieldBox(R.string.native_login_password, passField, passToggle);
        passRow = passBox.getChildAt(1);
        cardBox.addView(passBox, gap(16));

        /* OURS: "Forgot password". The password is a sign-in credential and nothing else, so a
           reset needs the 24-word code and never the old password - and a person who cannot sign in
           has no way to reach a screen that lives behind the sign-in. This is that way. */
        forgotLink = new TextView(this);
        forgotLink.setText(R.string.native_forgot_link);
        forgotLink.setTextSize(13);
        forgotLink.setTextColor(accent);
        forgotLink.setPaddingRelative(0, dp(8), 0, dp(4));
        forgotLink.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openForgot(); }
        });
        cardBox.addView(forgotLink, gap(2));

        /* THE CODE, on the sign-in screen, which is where a phone that was removed lands. It was
           asked for and nowhere to be typed: "remove the device" ends this phone's session, the
           worker answers 403 with code "provision" to the next sign-in, and the screen said so
           while offering no field - so the code the owner was reading out had no receiver at all
           (his report, 252009222). The field is hidden until the worker asks for it, or until the
           person says they have one. */
        codeField = input(false);
        codeField.setHint(R.string.native_login_code_hint);
        codeBox = fieldBox(R.string.native_login_code, codeField, null);
        codeBox.setVisibility(View.GONE);
        cardBox.addView(codeBox, gap(16));

        displayField = input(false);
        displayBox = fieldBox(R.string.native_login_display, displayField, null);
        displayBox.setVisibility(View.GONE);
        cardBox.addView(displayBox, gap(16));

        /* the button, with the spinner that replaces its words while the call is out */
        FrameLayout goBox = new FrameLayout(this);
        go = new Button(this);
        go.setAllCaps(false);
        go.setText(R.string.native_login_action_login);
        go.setTextSize(16);
        go.setTypeface(Typeface.DEFAULT_BOLD);
        go.setTextColor(0xFF06231A);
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
        cardBox.addView(goBox, gap(22));

        Button toggle = new Button(this);
        toggle.setAllCaps(false);
        toggle.setText(R.string.native_login_toggle_register);
        toggle.setTextSize(14);
        toggle.setTextColor(accent);
        toggle.setBackgroundColor(Color.TRANSPARENT);
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { switchMode(); }
        });
        cardBox.addView(toggle, gap(4));

        /* OURS: the passkey door, beside the password one. It is built only where a ceremony can
           run at all - below Android 9 there is no provider on the device, and a button that can
           only fail is worse than no button. */
        passkeySupported = Passkeys.isSupported(this);
        passkeyButton = new Button(this);
        passkeyButton.setAllCaps(false);
        passkeyButton.setText(R.string.passkey_sign_in);
        passkeyButton.setTextSize(15);
        passkeyButton.setTextColor(accent);
        passkeyButton.setBackground(round(Color.TRANSPARENT, dp(14), dp(1), borderColor));
        /* the Material Symbols "passkey" mark (res/drawable/passkey_rounded.xml), on the side the
           words start on - right in Arabic, left in English - at 20dp, in the button's own colour,
           8dp from the text. The bounds are set here so the size is 20dp whatever the vector's own
           width says, and the tint is the same value as setTextColor above, so the mark and the
           words can never disagree. The button's height is untouched (48dp). */
        try {
            android.graphics.drawable.Drawable mark =
                    getResources().getDrawable(R.drawable.passkey_rounded, getTheme());
            mark.setBounds(0, 0, dp(20), dp(20));
            mark.setTintList(android.content.res.ColorStateList.valueOf(accent));
            passkeyButton.setCompoundDrawablesRelative(mark, null, null, null);
            passkeyButton.setCompoundDrawablePadding(dp(8));
        } catch (Throwable t) {
            /* a build without the drawable still has the button: the words are the door */
            android.util.Log.w("NativeLogin", "the passkey mark did not load", t);
        }
        passkeyButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { passkeySignIn(); }
        });
        passkeyButton.setVisibility(passkeySupported ? View.VISIBLE : View.GONE);
        cardBox.addView(passkeyButton, gap(8));

        /* "I have a code": the same field, for the person who already holds the eight characters and
           would otherwise have to wait to be told they need them */
        codeLink = new TextView(this);
        codeLink.setText(R.string.native_login_have_code);
        codeLink.setTextSize(13);
        codeLink.setTextColor(accent);
        codeLink.setPaddingRelative(0, dp(6), 0, dp(6));
        codeLink.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showCodeField(); }
        });
        cardBox.addView(codeLink, gap(6));

        formError = new TextView(this);
        formError.setTextSize(13);
        formError.setTextColor(errorColor);
        formError.setVisibility(View.GONE);
        cardBox.addView(formError, gap(10));

        setContentView(scroll);
    }

    /* ---------- the pieces ---------- */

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

    /* a label over a rounded field; the ring goes green while the field has the caret */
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
        passField.setInputType(shown
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
        passField.setSelection(passField.getText().length());
        passToggle.setText(shown ? R.string.native_login_hide : R.string.native_login_show);
        passToggle.setContentDescription(getString(shown ? R.string.native_login_hide : R.string.native_login_show));
    }

    /* ---------- the page's toggle, the page's submit ---------- */

    private void switchMode() {
        register = !register;
        displayBox.setVisibility(register ? View.VISIBLE : View.GONE);
        go.setText(register ? R.string.native_login_action_register : R.string.native_login_action_login);
        note.setText(register ? R.string.native_login_note_register : R.string.native_login_note_login);
        passkeyButton.setVisibility(!register && passkeySupported ? View.VISIBLE : View.GONE);
        if (register) codeBox.setVisibility(View.GONE);
        if (codeLink != null) codeLink.setVisibility(register ? View.GONE : View.VISIBLE);
        if (forgotLink != null) forgotLink.setVisibility(register ? View.GONE : View.VISIBLE);
        markField(userRow, false);
        markField(passRow, false);
        formError.setVisibility(View.GONE);
    }

    private void submit() {
        if (busy) return;
        final String username = userField.getText().toString().trim();
        final String password = passField.getText().toString();
        final String display = displayField.getText().toString().trim();
        final String code = codeField.getText().toString().trim();
        markField(userRow, false);
        markField(passRow, false);
        formError.setVisibility(View.GONE);
        /* the page's one sentence for an empty form, and the empty field's ring turns red so the
           field itself carries the mark */
        if (username.length() == 0 || password.length() == 0) {
            if (username.length() == 0) markField(userRow, true);
            if (password.length() == 0) markField(passRow, true);
            showFormError(getString(R.string.native_login_err_empty));
            return;
        }
        /* a code that is there but not eight characters is a typo, and the worker would answer
           "that code is not right" after a password hash - say it here instead */
        if (code.length() > 0 && normalCode(code).length() != 8) {
            showFormError(getString(R.string.native_inv_code_short));
            return;
        }
        /* OURS: a phone with no identity of its own gets a new key only after a screen says what it
           costs - older messages on this phone stop opening, and the other phone asks to accept the
           new key. Before this the choice was a code he had no second device to make, or a key made
           silently on the first use. */
        if (!mintNewKey && !askedMint && !com.devicehealth.app.IdentityKey.has(this)) {
            askedMint = true;
            askToMintKey();
            return;
        }
        setBusy(true);
        final boolean asRegister = register;
        new Thread(new Runnable() {
            public void run() {
                final NativeLogin.Result r = NativeLogin.signIn(username, password, asRegister, display, code);
                /* OURS: the conversation key comes from the password, and this is the one moment the
                   password exists on this phone. Derived here, off the UI thread (PBKDF2 at 210k
                   rounds is slow on purpose), and kept in the wrapped blob so a restart, a second
                   account, or a phone signing in later with the same password all read the same
                   key. A failure is not a failed sign-in: the agreed key still opens what is there. */
                if (r.kind == NativeLogin.OK) {
                    try {
                        /* OURS: the key is carried by the recovery code, so signing in only makes sure
                           the envelope is up to date. No password is derived into any key here, and
                           nothing is made: a phone with no identity of its own hears how to get the
                           real one instead of being handed a new one. */
                        String carried = mintNewKey
                                ? com.devicehealth.app.chat.KeyCarrier.INSTANCE.settleWithNewKey(NativeLoginActivity.this)
                                : com.devicehealth.app.chat.KeyCarrier.INSTANCE.settle(NativeLoginActivity.this);
                        needsLink = "no-identity".equals(carried);
                        needsCode = "needs-code".equals(carried);
                    } catch (Throwable t) {
                        com.devicehealth.app.Trace.mark("escrow.login-failed");
                    }
                }
                runOnUiThread(new Runnable() {
                    public void run() { landed(r); }
                });
            }
        }).start();
    }

    /** OURS: the one screen that turns "this phone has no key" into a phone that has one. */
    private void askToMintKey() {
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.native_mint_title)
                .setMessage(R.string.native_mint_body)
                /* OURS: "not now" signs in without a key. It used to close the dialog and return
                   from submit(), so the sign-in never happened, the form came back unchanged and the
                   same question was asked again on the next attempt - a phone that could not get
                   past the door at all. */
                .setNegativeButton(R.string.native_mint_cancel, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        submit();
                    }
                })
                .setPositiveButton(R.string.native_mint_go, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        mintNewKey = true;
                        submit();
                    }
                })
                .show();
    }

    private void landed(NativeLogin.Result r) {
        if (r.kind == NativeLogin.OK) {
            /* the page empties the password box the moment the token is in (src/app.js line 1687);
               the password itself is never written anywhere */
            /* OURS: the server said whether this account has a PIN; the device lock follows it */
            if (r.hasPin != null) PinStore.setAccountHasPin(this, r.hasPin.booleanValue());
            passField.setText("");
            NativeLogin.saveSession(this, r.token, new NativeLogin.Saved() {
                public void onSaved(boolean ok) {
                    setBusy(false);
                    /* stored is signed in: the page's own copy of the key is written by the page
                       when it takes the token over the bridge, so a hidden write that failed is
                       not a sign-in that failed */
                    if (!ok && !NativeLogin.stored(NativeLoginActivity.this, r.token)) {
                        showFormError(getString(R.string.native_login_err_store));
                        return;
                    }
                    if (needsLink) {
                        /* OURS: the sentence points at the field, so the field is what opens. It used
                           to say "type the code from the other phone on this screen" and then finish
                           the screen, which left the person on the health page holding a code with
                           nowhere to put it - the same dead end the worker's `provision` answer had,
                           and that branch already does the right thing. The session is stored, so the
                           screen stays where it is and the code is typed into it. */
                        showCodeField();
                        showFormError(getString(R.string.native_login_needs_link));
                        return;
                    }
                    if (needsCode) {
                        /* OURS: signed in, and this account already has a key somewhere else. The app
                           opens; the way to bring that key here is the 24 words, on the account screen,
                           so that is where this points - and it says so once, not on every open. */
                        android.widget.Toast.makeText(NativeLoginActivity.this,
                                R.string.native_login_key_elsewhere, android.widget.Toast.LENGTH_LONG).show();
                        setResult(RESULT_OK);
                        finish();
                        return;
                    }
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
            NativeLogin.clearSession(this);
            showFormError(getString(R.string.native_login_err_session));
            return;
        }
        if (r.kind == NativeLogin.OFFLINE) { showFormError(getString(R.string.native_login_err_network)); return; }
        /* the password was right and the door is shut: this phone was removed from the account, and
           the worker wants the eight characters from the owner's phone. Open the field and say so -
           the same sentence the worker sent, because it is the true one. */
        if ("provision".equals(r.code)) {
            showCodeField();
            showFormError(r.message != null && r.message.length() > 0
                    ? r.message : getString(R.string.native_login_code_needed));
            return;
        }
        showFormError(r.message != null && r.message.length() > 0 ? r.message : getString(R.string.native_login_err_credentials));
    }

    /* ---------- the way back in when the password is gone ---------- */

    /* the reset screen finishes with RESULT_OK once it has stored the session, so this screen has
       nothing to read: it closes the same way a successful sign-in does, and whoever opened it
       carries on signed in */
    private static final int REQ_RESET = 1023;

    private void openForgot() {
        if (busy) return;
        try {
            startActivityForResult(new Intent(this, NativeForgotActivity.class), REQ_RESET);
        } catch (Throwable t) {
            android.util.Log.e("NativeLogin", "NativeForgotActivity did not start", t);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQ_RESET && result == RESULT_OK) {
            setResult(RESULT_OK);
            finish();
        }
    }

    /* ---------- the passkey door ---------- */

    /* The same landing the password sign-in has: the token goes where the page looks for it, and the
       screen finishes with RESULT_OK. A dismissed sheet is not an error and says nothing. */
    private void passkeySignIn() {
        if (busy) return;
        formError.setVisibility(View.GONE);
        setBusy(true);
        Passkeys.signIn(this, new PasskeyCallback() {
            @Override public void onResult(final PasskeyOutcome outcome) {
                if (outcome.getOk() && outcome.getSession() != null) {
                    passField.setText("");
                    NativeLogin.saveSession(NativeLoginActivity.this, outcome.getSession(), new NativeLogin.Saved() {
                        public void onSaved(boolean ok) {
                            setBusy(false);
                            if (!ok && !NativeLogin.stored(NativeLoginActivity.this, outcome.getSession())) {
                                showFormError(getString(R.string.native_login_err_store));
                                return;
                            }
                            setResult(RESULT_OK);
                            finish();
                        }
                    });
                    return;
                }
                setBusy(false);
                if (outcome.getFailure() == PasskeyFailure.CANCELED) return;
                /* a provider's refusal is read in full: the inline line here is one sentence, and
                   the failure that mattered did not fit in it */
                PasskeyText.show(NativeLoginActivity.this, outcome.getFailure(), outcome.getDetail());
            }
        });
    }

    /* the field, the caret in it, and the way back to the button */
    private void showCodeField() {
        if (codeBox == null) return;
        codeBox.setVisibility(View.VISIBLE);
        if (codeLink != null) codeLink.setVisibility(View.GONE);
        if (codeField != null) {
            codeField.requestFocus();
            try {
                android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager)
                        getSystemService(INPUT_METHOD_SERVICE);
                if (im != null) im.showSoftInput(codeField, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            } catch (Throwable t) {}
        }
    }

    /* the alphabet the codes are made of, the same one the account screen's field keeps: capitals
       and digits, and everything else dropped, so a code read aloud with dashes still goes */
    private static String normalCode(String raw) {
        if (raw == null) return "";
        StringBuilder out = new StringBuilder(8);
        for (int i = 0; i < raw.length() && out.length() < 8; i++) {
            char ch = Character.toUpperCase(raw.charAt(i));
            if ((ch >= 'A' && ch <= 'Z') || (ch >= '2' && ch <= '9')) out.append(ch);
        }
        return out.toString();
    }

    private void markField(View row, boolean bad) {
        if (row == null) return;
        row.setBackground(round(fieldColor, dp(14), dp(1), bad ? errorColor : borderColor));
    }

    private void showFormError(String s) {
        formError.setText(s);
        formError.setVisibility(View.VISIBLE);
    }

    private void setBusy(boolean on) {
        busy = on;
        if (go == null) return;
        go.setEnabled(!on);
        if (passkeyButton != null) passkeyButton.setEnabled(!on);
        go.setTextColor(on ? 0x00000000 : 0xFF06231A);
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


