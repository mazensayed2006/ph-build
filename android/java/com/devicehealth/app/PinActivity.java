package com.devicehealth.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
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
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/* OURS: the chat lock as a native screen - set up a PIN, verify a PIN, open with a fingerprint.

   It does what src/app.js does on the same screen (the #scrPin section of src/index.html), and it is
   allowed to look better than it:
     - the PIN is 4 to 6 digits, typed on the same pad (1-9, delete, confirm), and it submits itself
       on the sixth digit;
     - a right PIN is checked with the server first (POST /api/pin/verify) and, when there is no
       answer, against the record kept on this phone (PinStore, the web's ph_pin_local: PBKDF2-HMAC-
       SHA256, 120000 iterations, 256 bits, a random 16-byte salt);
     - a wrong PIN says so and buzzes once; an ended session (401) opens the sign-in screen instead
       of closing the app on a toast;
     - the fingerprint is offered first and prominently: one big button above the pad, and the prompt
       opens by itself a moment after the screen appears, exactly as the web lock screen does it. The
       PIN is the fallback underneath it;
     - a PIN that is accepted re-makes the fingerprint key when the phone gained a new fingerprint.

   The look is the app's own: the green accent, the light/dark background, the rounded shapes, and a
   pad that is comfortable to hit. Nothing is copied from the WebView's stylesheet.

   It is the app's door. MainActivity.onResume calls gate() once and gate() decides the rest: is a
   PIN set on this phone, did the app really leave the front (rather than stepping from one of our
   screens back into it), is the screen already up. The page's own lock screen is still there and is
   what asks when this one is off or has nothing to ask against; the page is told when this screen
   has opened (window.__phPinPassed), so one open asks once, not twice. */
public class PinActivity extends Activity {

    /* THE FLAG. On: the screen is the app's door. Off: everything below is inert and the page's own
       lock screen is the only lock, exactly as before this was wired in. */
    public static final boolean ENABLED = true;

    private static final String TAG = "PinActivity";

    public static final String EXTRA_MODE = "pin_mode";
    public static final String MODE_VERIFY = "verify";
    public static final String MODE_SETUP = "setup";

    /* "is the lock on this phone?" - true whenever a record exists, on every open, with no grace
       period after a good unlock: that is what "required on every open" means here */
    public static boolean required(Context c) {
        return PinStore.has(c);
    }

    /* ---------- the door ---------- */

    /* Locked until this screen opens on a good PIN. A fresh process is locked; the moment the whole
       app leaves the foreground it is locked again (PhoneHealthApp counts the started activities and
       calls appWentAway), which is what makes it "every open" and not "every launch". */
    private static boolean armed = true;
    /* the screen is already on its way: a second gate call must not open a second one */
    private static boolean asking = false;
    /* true when the five taps opened this lock: the way out is the native chat, not the page.
       Set only by gateForChat(); every other caller leaves it false. */
    private boolean doorForChat;

    /* the whole app left the foreground: the next open asks again */
    static void appWentAway() {
        armed = true;
    }

    /* The app no longer asks for the PIN on the way in (his decision, 12:36): the lock belongs to
       the chat, and gateForChat is what opens it. This is kept because it is the whole decision
       tree - armed, already asking, no record on this phone - and a future entry point that wants
       the lock on the way in should ask it here rather than write a second one. The page's own
       bridge (MainActivity's askPinNow) is the only caller left, and nothing loads that page. */
    static void gate(Activity a) {
        if (!ENABLED || a == null) return;
        if (asking || !armed) return;
        if (PinStore.has(a)) {
            open(a);
        }
    }

    /* The hidden door asks for the same PIN and ends somewhere else: the native conversation, not the
       page's chat. Everything about how the PIN is checked is shared - this only says where it goes. */
    static final String EXTRA_FOR_CHAT = "for_chat";

    /* set when this screen must not close on its own: the chat screen is starting behind it */
    private boolean deferred = false;

    /* set when this screen opened the next screen of the same door and is finishing itself: the flag
       that keeps a second door from opening belongs to that screen from then on */
    private boolean handedOver = false;

    static void gateForChat(Activity a) {
        if (!ENABLED || a == null) return;
        if (asking) return;
        openForChat(a);
    }

    /**
     * The door behind the hidden entry, decided by what this phone actually has.
     *
     * It used to open the lock screen unconditionally, so a phone with no PIN and no account was
     * asked for digits that were never set - and every attempt went to the server with no token and
     * came back "session ended". Three states, three screens:
     *
     * - a PIN on this phone: the lock, as before;
     * - an account but no PIN: the setup screen, because the chat needs a PIN to open at all;
     * - no account: the sign-in, because there is nothing to lock yet.
     */
    private static void openForChat(Activity a) {
        if (!ENABLED || a == null) return;
        if (asking) return;

        /* OURS: a lock with no account behind it can never be opened, so it is not shown. A record
           left on the phone (an account signed out, or one whose session is gone) used to hold the
           door and refuse every PIN, because there was no session to verify against and the phone's
           own copy was the only answer. No session is no lock: the way in is the sign-in. */
        if (!PinServer.hasSession(a)) {
            NativeLogin.startIfEnabled(a);
            return;
        }

        /* OURS: THE LOCK IS BACK IN FRONT OF THE CHAT (his report, 28/12 14:28: "however much I
           remove and set a PIN, the chat opens immediately"). ce825a5b took the decision out of this
           method and went straight to openChatDoor, and that was more than he asked for: the
           instruction was that the App lock leaves the health settings, not that the chat stops
           asking. The health settings row stays out; the door asks again.

           The states are the ones this door always had, in this order:
             - a visit that is already open: `armed` is false from a good unlock earlier in this
               foreground visit, so nothing is asked (done() disarms, appWentAway() arms again);
             - the account or the phone says there is no PIN: nothing to ask, straight to the chat;
             - a PIN exists but this phone has no record of it: the setup, which ends at the chat;
             - a PIN on this phone: the lock, and only a good PIN opens the chat.

           There is no away-time configured anywhere in this app, so `armed` is re-armed by the
           whole app leaving the foreground (PhoneHealthApp.onActivityStopped calls appWentAway())
           and by a fresh process, which is the strictest reading and the one that needs no clock. */
        if (!armed) {
            openChatDoor(a);
            return;
        }

        /* the one question: does this phone ask for a PIN at all? The account answers it when the
           server has said (a cleared PIN asks for nothing), the phone's own record when it has not */
        if (!PinStore.asksForPin(a, PinStore.accountHasPin(a))) {
            openChatDoor(a);
            return;
        }
        if (!PinStore.has(a)) {
            /* the door's own first-time step: a PIN made here ends at the chat, not at the app
               closing itself */
            startSetupForChat(a);
            return;
        }

        asking = true;
        armed = false;
        try {
            Intent i = new Intent(a, PinActivity.class);
            i.putExtra(EXTRA_FOR_CHAT, true);
            a.startActivity(i);
            try { a.overridePendingTransition(0, 0); } catch (Throwable t) {}
        } catch (Throwable t) {
            asking = false;
            armed = true;
            android.util.Log.e(TAG, "the lock screen did not open", t);
        }
    }

    /* The chat, opened by the door itself when there is nothing to unlock: the same place done()
       ends at, minus the lock. If the conversation is already in this task nothing is started and
       the health screen that made the door closes. */
    private static void openChatDoor(final Activity a) {
        if (!NativeDoor.ENABLED) return;
        if (ConversationHostActivity.isAlive()) {
            try { NativeHealth.closeIfOpen(); } catch (Throwable t) {}
            return;
        }
        /* OURS: the door says it heard him.
         *
         * Opening the conversation asks the server for the link and then opens the store, and on a
         * cold start that is minutes, not seconds (register #10 measured ~98 s, the gate measured
         * four and a half). A health screen with nothing happening on it is the same picture as a
         * hang - the gate read it as "the door did not open" and tapped the card again. This sheet
         * is the only thing that tells slow from broken, and it goes the moment a screen is up. */
        final AlertDialog opening = openingSheet(a);
        try {
            org.thoughtcrime.securesms.bridge.ChatEntry.open(a, new kotlin.jvm.functions.Function1<Boolean, kotlin.Unit>() {
                public kotlin.Unit invoke(Boolean started) { closeSheet(a, opening); return kotlin.Unit.INSTANCE; }
            });
        } catch (Throwable t) {
            closeSheet(a, opening);
            android.util.Log.e(TAG, "the chat did not open from the door", t);
        }
    }

    /* The sheet while the chat opens. Not cancellable: the work behind it is already running, and a
       tap that closed it would leave the screen looking exactly like the failure it is not. */
    private static AlertDialog openingSheet(Activity a) {
        if (a == null || a.isFinishing()) return null;
        try {
            AlertDialog d = new AlertDialog.Builder(a)
                    .setMessage(R.string.native_door_opening)
                    .setCancelable(false)
                    .create();
            d.show();
            return d;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void closeSheet(final Activity a, final AlertDialog d) {
        if (d == null || a == null) return;
        a.runOnUiThread(new Runnable() {
            public void run() {
                try { d.dismiss(); } catch (Throwable t) {}
            }
        });
    }

    /* The settings screen's own row: the same screen, in its setup mode. The page has set and
       changed the PIN from its own sheet until now (src/app.js pinSetupForm); this is the same
       thing, drawn by the app. */
    static void startSetup(Activity a) {
        startSetup(a, false);
    }

    /* The door's first-time step: the PIN is being made so that the chat can open, so the screen that
       follows it is the chat. Without the extra this was the whole of the bug he hit first - the PIN
       was set, the app closed itself, and the next open started from the health screen again. */
    static void startSetupForChat(Activity a) {
        startSetup(a, true);
    }

    static void startSetup(Activity a, boolean forChat) {
        if (!ENABLED || a == null) return;
        try {
            Intent i = new Intent(a, PinActivity.class);
            i.putExtra(EXTRA_MODE, MODE_SETUP);
            if (forChat) i.putExtra(EXTRA_FOR_CHAT, true);
            a.startActivity(i);
            try { a.overridePendingTransition(0, 0); } catch (Throwable t) {}
        } catch (Throwable t) {
            android.util.Log.e(TAG, "the PIN screen did not open", t);
        }
    }

    private static void open(Activity a) {
        if (!ENABLED || a == null) return;
        if (asking || !armed) return;
        if (!PinStore.has(a)) return;
        asking = true;
        armed = false;
        try {
            a.startActivity(new Intent(a, PinActivity.class));
            try { a.overridePendingTransition(0, 0); } catch (Throwable t) {}
        } catch (Throwable t) {
            /* a screen that will not open must not leave the app open */
            asking = false;
            armed = true;
            android.util.Log.e(TAG, "the lock screen did not open", t);
        }
    }

    private int cBg, cCard, cText, cMuted, cTrack, cAccent, cOnAccent, cRed;
    private boolean dark;

    private String mode = MODE_VERIFY;
    private String buf = "";
    private String firstEntry = null;   /* setup: the digits of the first step */
    private boolean busy = false;
    private boolean wrong = false;      /* the dots go red for a moment after a wrong PIN */
    /* setup mode on an account that already has a PIN: the current one is asked for first, the way
       the page's form asks for it (src/app.js pinSetupForm), and sent as old_pin */
    private String oldPin = null;
    private boolean needOld = false;

    private TextView label, error, busyLabel;
    private LinearLayout dots;
    private LinearLayout padBox;
    private FrameLayout bioBtn;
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
        /* opened by gate() or by hand: either way it is on its way now */
        asking = true;
        /* only gateForChat() sets this extra; a plain lock never gets it */
        try {
            doorForChat = getIntent() != null
                    && getIntent().getBooleanExtra(EXTRA_FOR_CHAT, false);
        } catch (Throwable t) { doorForChat = false; }
        /* screenshots work inside the app: nothing on this screen puts FLAG_SECURE on the window */
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable t) {}
        if (!ENABLED) {
            finish();
            return;
        }
        Intent it = getIntent();
        if (it != null && MODE_SETUP.equals(it.getStringExtra(EXTRA_MODE))) mode = MODE_SETUP;
        /* Nothing to ask against: no record on this phone and no session to ask the server with.
           A verify screen here asks for a PIN that was never set - the one he saw with no PIN and
           no account - so it does not open at all. */
        if (MODE_VERIFY.equals(mode) && !PinStore.has(this) && !PinServer.hasSession(this)) {
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        if (MODE_VERIFY.equals(mode)) reconcileWithServer();

        dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        /* their theme, read from the app's own resources: light and night both resolve */
        cBg = getResources().getColor(R.color.signal_colorSurface, getTheme());
        cCard = getResources().getColor(R.color.signal_colorSurface2, getTheme());
        cText = getResources().getColor(R.color.signal_colorOnSurface, getTheme());
        cMuted = getResources().getColor(R.color.signal_colorOnSurfaceVariant, getTheme());
        cTrack = getResources().getColor(R.color.signal_colorSurfaceVariant, getTheme());
        cAccent = getResources().getColor(R.color.signal_colorPrimary, getTheme());
        cOnAccent = getResources().getColor(R.color.signal_colorSurface, getTheme());
        cRed = getResources().getColor(R.color.signal_colorError, getTheme());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);

        /* ---- header: back, title, "locked" ---- */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(dp(14), dp(14), dp(18), dp(8));

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.symbol_arrow_start_24);
        back.setColorFilter(cText);
        back.setContentDescription(getString(R.string.native_pin_back));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (MODE_SETUP.equals(mode)) { finish(); return; }
                leaveApp();
            }
        });
        head.addView(back);

        TextView title = new TextView(this);
        title.setText(R.string.pin_title);
        title.setTextSize(20);
        title.setTextColor(cText);
        LinearLayout.LayoutParams tp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(dp(8));
        title.setLayoutParams(tp);
        head.addView(title);

        TextView pill = new TextView(this);
        pill.setText(R.string.pin_state_locked);
        /* "Locked" is the door's state; the setup screen is not a locked door */
        if (MODE_SETUP.equals(mode)) pill.setVisibility(View.GONE);
        pill.setTextSize(12);
        pill.setTextColor(cMuted);
        head.addView(pill);
        root.addView(head);

        /* ---- the card ---- */
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPaddingRelative(dp(16), dp(4), dp(16), dp(24));
        root.addView(wrap);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(round(cCard, dp(22)));
        card.setPaddingRelative(dp(18), dp(24), dp(18), dp(24));
        wrap.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        /* ---- the fingerprint first, and big ---- */
        bioBtn = new FrameLayout(this);
        bioBtn.setBackground(round(withAlpha(cAccent, dark ? 0x2E : 0x1F), dp(999)));
        FingerprintGlyph glyph = new FingerprintGlyph(this, cAccent);
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(dp(44), dp(44));
        glp.gravity = Gravity.CENTER;
        bioBtn.addView(glyph, glp);
        bioBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                askFinger();
            }
        });
        card.addView(bioBtn, new LinearLayout.LayoutParams(dp(88), dp(88)));

        label = new TextView(this);
        label.setText(MODE_SETUP.equals(mode) ? R.string.pin_setup : R.string.pin_enter);
        label.setTextSize(16);
        label.setTextColor(cMuted);
        label.setGravity(Gravity.CENTER);
        card.addView(label, lpTop(dp(18)));

        /* ---- the dots: six, 14dp, 16dp apart, left to right ---- */
        dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 17) dots.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.addView(dots, lpTop(dp(16)));
        buildDots();

        /* ---- the pad: 1-9, delete, 0, confirm ---- */
        padBox = new LinearLayout(this);
        padBox.setOrientation(LinearLayout.VERTICAL);
        int width = Math.min(dp(300), getResources().getDisplayMetrics().widthPixels - dp(96));
        card.addView(padBox, lpTop(dp(22), width));
        buildPad();

        busyLabel = new TextView(this);
        busyLabel.setText(R.string.pin_network_busy);
        busyLabel.setTextSize(13);
        busyLabel.setTextColor(cMuted);
        busyLabel.setGravity(Gravity.CENTER);
        busyLabel.setVisibility(View.GONE);
        card.addView(busyLabel, lpTop(dp(10)));

        error = new TextView(this);
        error.setTextSize(13);
        error.setTextColor(cRed);
        error.setGravity(Gravity.CENTER);
        error.setVisibility(View.GONE);
        card.addView(error, lpTop(dp(12)));

        forgotBtn = new TextView(this);
        forgotBtn.setText(R.string.pin_forgot);
        forgotBtn.setTextSize(16);
        forgotBtn.setTextColor(cAccent);
        forgotBtn.setGravity(Gravity.CENTER);
        forgotBtn.setPaddingRelative(dp(12), dp(12), dp(12), dp(12));
        forgotBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                askPassword();
            }
        });
        card.addView(forgotBtn, lpTop(dp(8)));
        if (MODE_SETUP.equals(mode)) forgotBtn.setVisibility(View.GONE);

        setContentView(root);

        refreshBio();
        /* the fingerprint is offered first: the web waits 220ms after the screen appears, and so
           does this one, so the prompt never lands before the screen is drawn */
        if (MODE_VERIFY.equals(mode) && BioUnlock.canOpen(this) && !PinStore.stale(this)) {
            root.postDelayed(new Runnable() {
                public void run() {
                    askFinger();
                }
            }, 220);
        }

        /* setup: a PIN that already exists is changed, not replaced - the server wants the current
           one (src/app.js pinSetupForm sends old_pin), so this screen asks for it first. The phone
           knows when it holds the record; when it does not, the account is asked once, off the UI
           thread, because the server's answer is the one that decides. */
        if (MODE_SETUP.equals(mode)) {
            needOld = PinStore.has(this);
            if (needOld) label.setText(R.string.pin_current);
            else checkAccountPin();
        }
    }

    /* Back from the lock screen is leaving the app, not passing it: the app goes away and the next
       open asks again. The page's own back button only goes home, because there the chat is still
       behind its lock; here the lock is the door, so the door stays shut. */
    @Override
    public void onBackPressed() {
        /* setup was opened from the settings screen, not as the door: back goes there, not out */
        if (MODE_SETUP.equals(mode)) {
            finish();
            return;
        }
        leaveApp();
    }

    /**
     * The sign-in this screen sent him to has finished.
     *
     * A session that ended while he was at the door opened NativeLogin with REQ_LOGIN, and nothing on
     * this side answered it: the token was in, this screen closed itself, and he landed on the health
     * screen with the door shut again - the loop he filmed. RESULT_OK means there is a session now,
     * so the door decides again, and this time it has something to decide with: no PIN means the
     * setup (which now ends at the chat), a PIN means the lock.
     */
    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != NativeLogin.REQ_LOGIN || res != RESULT_OK) return;
        /* this screen is the one on its way out, so the flag that keeps a second screen from opening
           is cleared before the door asks again */
        asking = false;
        handedOver = true;
        if (doorForChat) {
            openForChat(this);
        } else {
            armed = true;
            open(this);
        }
        finish();
    }

    private void leaveApp() {
        setResult(RESULT_CANCELED);
        try {
            finishAffinity();
        } catch (Throwable t) {
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        /* A screen that handed the door on to the next one must not clear the flag that keeps a
           second door from opening: the sign-in result opens the setup (or the lock) from inside this
           screen, that screen's onCreate sets asking, and this onDestroy runs after it - so clearing
           it here let a stray gateForChat open a second lock on top. */
        if (!handedOver) asking = false;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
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

    /* the fingerprint, drawn here instead of pulled from a stylesheet: four arcs, no branding */
    private static class FingerprintGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        FingerprintGlyph(Context c, int color) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
            p.setStrokeWidth(c.getResources().getDisplayMetrics().density * 2.6f);
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float u = Math.min(w, h) / 2f;
            RectF r1 = new RectF(cx - u * 0.90f, cy - u * 0.90f, cx + u * 0.90f, cy + u * 0.90f);
            RectF r2 = new RectF(cx - u * 0.58f, cy - u * 0.58f, cx + u * 0.58f, cy + u * 0.58f);
            RectF r3 = new RectF(cx - u * 0.26f, cy - u * 0.26f, cx + u * 0.26f, cy + u * 0.26f);
            /* three nested arcs opening downwards, the shape a fingerprint is drawn with */
            cv.drawArc(r1, 165, 210, false, p);
            cv.drawArc(r2, 165, 210, false, p);
            cv.drawArc(r3, 165, 210, false, p);
            cv.drawLine(cx, cy + u * 0.10f, cx, cy + u * 0.74f, p);
        }
    }

    private void buildDots() {
        dots.removeAllViews();
        for (int i = 0; i < 6; i++) {
            View d = new View(this);
            int on = wrong ? cRed : cAccent;
            d.setBackground(round(i < buf.length() ? on : cTrack, dp(999)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(14), dp(14));
            p.setMarginStart(i == 0 ? 0 : dp(16));
            dots.addView(d, p);
        }
    }

    private void buildPad() {
        padBox.removeAllViews();
        /* The digits read 1 2 3 from the left in every language: a keypad is a number line, not a
           sentence. Without this the row mirrors with the screen and Arabic shows 3 2 1, which is
           not a different way of writing the same keypad - it is the wrong key under the thumb.
           Only the pad is pinned; the title, the dots and "forgot the PIN" follow the language. */
        padBox.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        String[][] rows = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"del", "0", "ok"}};
        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (r > 0) rp.topMargin = dp(18);
            padBox.addView(row, rp);
            for (int c = 0; c < 3; c++) {
                final String k = rows[r][c];
                /* Every key is built the same way: one frame of one size, its face centred inside it.
                   The check used to be a TextView carrying a compound drawable, and a drawable plus an
                   empty text line measured differently from a digit: it came out wider than its cell
                   and its circle sat up and to the right of the row. One shape for all nine digits,
                   the backspace and the check, so no key can drift again. */
                FrameLayout key = new FrameLayout(this);
                key.setBackground(round("ok".equals(k) ? cAccent : cTrack, dp(999)));

                if ("ok".equals(k) || "del".equals(k)) {
                    ImageView glyph = new ImageView(this);
                    glyph.setImageResource("ok".equals(k) ? R.drawable.symbol_check_24 : R.drawable.ic_backspace_24);
                    glyph.setColorFilter("ok".equals(k) ? cOnAccent : cMuted);
                    FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(
                            dp(26), "ok".equals(k) ? dp(26) : dp(20));
                    gp.gravity = Gravity.CENTER;
                    key.addView(glyph, gp);
                } else {
                    TextView digit = new TextView(this);
                    digit.setText(k);
                    digit.setTextSize(26);
                    digit.setTextColor(cText);
                    digit.setGravity(Gravity.CENTER);
                    key.addView(digit, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                }

                key.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        onKey(k);
                    }
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(66), 1f);
                p.setMarginStart(c == 0 ? 0 : dp(18));
                row.addView(key, p);
            }
        }
    }

    private void refreshBio() {
        /* setup is not an unlock: the fingerprint would answer "the door is open" for a screen
           that is only choosing a PIN, so it is not offered there */
        bioBtn.setVisibility(BioUnlock.canOpen(this) && MODE_VERIFY.equals(mode) ? View.VISIBLE : View.GONE);
        /* without a sensor there is nothing to offer first: the PIN is the whole screen */
        if (!BioUnlock.canOpen(this) && label != null) label.setPaddingRelative(0, dp(4), 0, 0);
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

    /* the pad is locked and a quiet line says what is happening while the network call and the
       120000-iteration derivation run off the UI thread */
    private void setBusy(boolean on) {
        busy = on;
        busyLabel.setVisibility(on ? View.VISIBLE : View.GONE);
        padBox.setAlpha(on ? 0.45f : 1f);
    }

    private void showError(int res) {
        error.setText(res);
        error.setVisibility(View.VISIBLE);
    }

    private void buzz() {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(30, 90));
        } catch (Throwable t) {}
    }

    /* the dots flash red, then go back to the empty state */
    private void wrongPin() {
        buf = "";
        wrong = true;
        buildDots();
        buzz();
        showError(R.string.pin_wrong);
        dots.postDelayed(new Runnable() {
            public void run() {
                wrong = false;
                buildDots();
            }
        }, 450);
    }

    private void submit() {
        if (buf.length() < 4) {
            showError(R.string.pin_short);
            return;
        }
        final String pin = buf;
        if (MODE_SETUP.equals(mode)) {
            if (needOld && oldPin == null) {
                verifyOldPin(pin);
                return;
            }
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
            saveOnServer(pin, oldPin == null ? "" : oldPin);
            return;
        }
        verifyPin(pin);
    }

    /* The current PIN, before a new one: the same server call the door makes, and the phone's own
       record answers when the server cannot be reached. Nothing is written here. A server that
       refuses it stops at this step; one that says nothing lets the set call below decide, since
       that is the call the server finally judges. */
    private void verifyOldPin(final String pin) {
        setBusy(true);
        new Thread(new Runnable() {
            public void run() {
                final int code = PinServer.verifyFast(PinActivity.this, pin);
                final int local = (code == 200 || code == 403 || code == 401)
                        ? PinStore.NONE : PinStore.check(PinActivity.this, pin);
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false);
                        if (code == 403 || local == PinStore.NO_MATCH) {
                            wrongPin();
                            return;
                        }
                        if (code == 401) {
                            sessionGone();
                            return;
                        }
                        oldPin = pin;
                        buf = "";
                        buildDots();
                        label.setText(R.string.pin_setup);
                    }
                });
            }
        }).start();
    }

    /* THE PHONE ANSWERS FIRST, AND THE NETWORK NEVER HOLDS THE DOOR.

       The PIN unlocks the store on this device: the record is here (PBKDF2, 120k), the check is here,
       and it takes about a second. The server's copy used to be checked first, so with the link out the
       pad sat disabled while a socket gave up. His words: he does not want to retry, he wants to get
       into what is already on the phone.

       The decision table, because the answers mean different things and folding them together is how a
       typo turned into "your PIN was changed elsewhere":

         local match, record current   -> open now, ask the server after (a 403 there = genuinely stale)
         no local match                -> the server decides: 200 in, 403 wrong PIN (record untouched)
         no record at all              -> the server decides; with no answer it does NOT open
         record stale                  -> the server decides; with no answer it opens READ-ONLY
         server 401                    -> a session that ended, not a disagreement: open on the record
         server 200 {hasPin:false}     -> the account's lock was reset elsewhere: the record goes with it */
    private void verifyPin(final String pin) {
        setBusy(true);
        new Thread(new Runnable() {
            public void run() {
                final boolean stale = PinStore.stale(PinActivity.this);
                /* ALWAYS COMPARED, stale or not: the comparison is what tells a typo from a change
                   made elsewhere. The stale flag decides what a MATCH is worth, not whether to look. */
                final int local = PinStore.check(PinActivity.this, pin);
                if (local == PinStore.MATCH && !stale) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            setBusy(false);
                            reArmFinger();
                            done(RESULT_OK, 0);
                        }
                    });
                    askServerAfterOpening(pin);
                    return;
                }
                final int code = PinServer.verifyFast(PinActivity.this, pin);
                if (code == 200) {
                    /* the server accepted the digits: the record is this account's, so it is written
                       down (and un-staled) here, on this thread */
                    PinStore.clearStale(PinActivity.this);
                    PinStore.setReadOnly(PinActivity.this, false);
                    PinStore.markVerified(PinActivity.this);
                    if (PinStore.accountKnownNoPin(PinActivity.this)) {
                        Trace.mark("pin.account-no-pin");
                        PinStore.clear(PinActivity.this);
                    } else {
                        String owner = PinStore.owner(PinActivity.this);
                        PinStore.save(PinActivity.this, pin, owner);
                    }
                }
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false);
                        if (code == 200) {
                            reArmFinger();
                            done(RESULT_OK, 0);
                            /* /api/me is NOT on this path any more: a correct PIN must never wait
                               for a second round trip. It runs behind the open door. */
                            bindToAccountLater(pin);
                            return;
                        }
                        if (code == 403) {
                            /* 403 IS "THESE DIGITS ARE NOT THIS ACCOUNT'S PIN", which is two shapes:
                               the record matches them (the PIN really was changed elsewhere) or it
                               does not (a typo). Only the first marks the record stale. */
                            if (local == PinStore.MATCH) {
                                PinStore.markStale(PinActivity.this);
                                showError(R.string.pin_changed_elsewhere);
                            } else {
                                wrongPin();
                            }
                            return;
                        }
                        /* NO ANSWER, OR A SESSION THAT ENDED. Neither is a disagreement: a 401 is an
                           expired session, so the door opens on the phone's record and it is sending
                           that fails, not the unlock. */
                        if (code == 401) Trace.mark("pin.verify.session-gone");
                        if (local == PinStore.MATCH) {
                            reArmFinger();
                            if (stale) {
                                /* his rule: into what is downloaded, read-only, until the server has
                                   seen the new PIN */
                                PinStore.setReadOnly(PinActivity.this, true);
                                done(RESULT_OK, R.string.pin_readonly_offline);
                            } else {
                                done(RESULT_OK, R.string.pin_offline_ok);
                            }
                            return;
                        }
                        if (local == PinStore.NO_MATCH) {
                            wrongPin();
                            return;
                        }
                        /* NO RECORD AND NO ANSWER: it does not open. Four digits that match nothing
                           were opening the chat whenever the server could not be reached. */
                        showError(stale ? R.string.pin_stale_offline : R.string.pin_connect_once);
                    }
                });
            }
        }).start();
    }

    /* The account binding, behind the door: one /api/me round trip that a correct PIN must not wait
       for. It only records which account the local record belongs to. */
    private void bindToAccountLater(final String pin) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    bindToAccount(pin, PinStore.owner(PinActivity.this));
                } catch (Throwable t) {}
            }
        }).start();
    }

    /* The server's opinion, asked AFTER the door has opened, and acted on only when it disagrees.
       Anything else - no answer, a session that ended - changes nothing here. */
    private void askServerAfterOpening(final String pin) {
        new Thread(new Runnable() {
            public void run() {
                final int code = PinServer.verifyFast(PinActivity.this, pin);
                if (code == 200) {
                    PinStore.clearStale(PinActivity.this);
                    return;
                }
                if (code != 403) return;
                /* the PIN was changed on another device: this record is not the account's any more */
                PinStore.markStale(PinActivity.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        try {
                            Toast.makeText(PinActivity.this, R.string.pin_changed_elsewhere,
                                    Toast.LENGTH_LONG).show();
                        } catch (Throwable t) {}
                        if (isFinishing()) return;
                        /* ask again over the screen he is on, and this time the server decides */
                        try {
                            asking = true;
                            armed = false;
                            Intent i = new Intent(PinActivity.this, PinActivity.class);
                            i.putExtra(EXTRA_MODE, MODE_VERIFY);
                            startActivity(i);
                        } catch (Throwable t) {}
                    }
                });
            }
        }).start();
    }

    /* Off the UI thread, after a PIN was accepted. Two outcomes and nothing else:
         - the server checked these digits against this account's PIN, so the phone's record is
           this account's, and it is written down as such;
         - the account has no PIN while this phone's record was made for it (a clear or a reset on
           the server), so the PIN he just typed is the same lock and one set call puts it back.
           Without this the server said "no PIN" at the next sign-in, the record was dropped, and
           he was asked to make a PIN again - the loop he filmed.
       A record from before the field existed is left alone: it is not claimed for an account it
       cannot be proved to belong to. */
    private void bindToAccount(String pin, String owner) {
        try {
            org.json.JSONObject me = PinServer.me(this);
            if (me == null) return;
            String uid = "";
            org.json.JSONObject u = me.optJSONObject("user");
            if (u != null) uid = u.optString("id", "");
            if (uid.length() == 0) return;
            if (me.optBoolean("hasPin", true)) {
                PinStore.bindOwner(this, uid);
            } else if (owner.length() > 0 && owner.equals(uid)) {
                PinServer.set(this, pin, "");
            }
        } catch (Throwable t) {}
    }

    /* The server decides whether this account has a lock. A new account on a phone that was locked
       before must not be asked for a PIN it never set: when the server says there is no PIN, both
       copies go and this screen closes itself. A server that cannot answer leaves the phone's
       record standing, which is the safe way round. */
    private void reconcileWithServer() {
        if (!PinServer.hasSession(this)) return;
        new Thread(new Runnable() {
            public void run() {
                final Boolean has = PinServer.hasPinOnAccount(PinActivity.this);
                if (has == null || has.booleanValue()) return;
                /* OURS: the account has no PIN, so this phone has no lock either. The record used to
                   survive when it had been made for this same account, on the argument that the next
                   unlock would put the PIN back - and that is what made a cleared PIN keep asking
                   for digits nobody could verify. The account is the truth: the record goes, the
                   door opens, and nothing puts it back. */
                runOnUiThread(new Runnable() {
                    public void run() {
                        try { PinStore.clear(PinActivity.this); } catch (Throwable t) {}
                        done(RESULT_OK, R.string.pin_no_lock_on_account);
                    }
                });
            }
        }).start();
    }

    /* The account's PIN is the server's, and a phone that never mirrored the record does not know
       about it: one question, off the UI thread, and only a TRUE answer changes the first step.
       NULL (no answer) leaves the screen as it is, and the set call below is what decides. */
    private void checkAccountPin() {
        if (!PinServer.hasSession(this)) return;
        setBusy(true);
        new Thread(new Runnable() {
            public void run() {
                final Boolean has = PinServer.hasPinOnAccount(PinActivity.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false);
                        if (has != null && has.booleanValue()) {
                            needOld = true;
                            firstEntry = null;
                            buf = "";
                            buildDots();
                            label.setText(R.string.pin_current);
                        }
                    }
                });
            }
        }).start();
    }

    private void saveOnServer(final String pin, final String oldPinSent) {
        setBusy(true);
        new Thread(new Runnable() {
            public void run() {
                final int set = PinServer.set(PinActivity.this, pin, oldPinSent);
                int code = set;
                if (set == 200) code = PinServer.verify(PinActivity.this, pin);
                if (code == 200) PinStore.save(PinActivity.this, pin, PinServer.accountId(PinActivity.this));
                final int result = code;
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false);
                        if (result == 200) {
                            reArmFinger();
                            done(RESULT_OK, R.string.pin_set_done);
                            return;
                        }
                        if (result == 403) {
                            /* the current PIN was refused: back to that step, not to the new one */
                            if (oldPinSent.length() > 0) {
                                oldPin = null;
                                firstEntry = null;
                                buf = "";
                                buildDots();
                                label.setText(R.string.pin_current);
                            }
                            wrongPin();
                            return;
                        }
                        if (result == 401) {
                            sessionGone();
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
        Trace.enter("pin.done");
        if (toastRes != 0) Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show();
        if (result == RESULT_OK) {
            /* the app is open for this visit: the door asks again only once the whole app has left
               the front, which is what PhoneHealthApp counts */
            armed = false;

            /* the hidden door: this lock was opened by the five taps, and what it opens is the native
               conversation. The page's own door is untouched - it asks with gate(), not here. */
            if (doorForChat && NativeDoor.ENABLED && ConversationHostActivity.isAlive()) {
                /* THE CHAT IS ALREADY IN THIS TASK: nothing is opened. Starting a second conversation
                   here is what threw his draft, his place in the thread and a half-finished edit
                   away - the new screen began from nothing while the real one sat underneath,
                   abandoned. The health screen that made the door closes instead, and the task comes
                   back to where he was: the chat, or the editor he had open above it. */
                try { NativeHealth.closeIfOpen(); } catch (Throwable t) {}
            } else if (doorForChat && NativeDoor.ENABLED) {
                /* the chat opens off this thread, so finishing here first put the health page back
                   in front and the chat behind it: the lock now stays until ChatEntry says a screen
                   was started (or that the page took it), and only then closes */
                deferred = true;
                try {
                    org.thoughtcrime.securesms.bridge.ChatEntry.open(this, new kotlin.jvm.functions.Function1<Boolean, kotlin.Unit>() {
                        public kotlin.Unit invoke(Boolean started) {
                            if (started != null && started) closeAfterChat();
                            return kotlin.Unit.INSTANCE;
                        }
                    });
                } catch (Throwable t) {
                    deferred = false;
                    android.util.Log.w(TAG, "the conversation did not start after the PIN", t);
                }
            } else {
                /* The app opened on the health screen and the lock was drawn over it, so finishing
                   this screen alone put the health screen back in front - the chat opened behind it
                   and he never saw it. The lock is the door: the health screen closes here, and the
                   page's own way on decides where he lands (the conversation, or the screen he was
                   on). A health screen he opens himself from now on is his own trip. */
                try { NativeHealth.closeIfOpen(); } catch (Throwable t) {}
            }
        }
        if (!deferred) {
            setResult(result);
            finish();
        }
        Trace.exit("pin.done");
    }

    /* the chat was started: the lock closes behind it, never in front of it */
    private void closeAfterChat() {
        runOnUiThread(new Runnable() {
            public void run() {
                setResult(RESULT_OK);
                finish();
            }
        });
    }

    /* The session is over: the sign-in screen, not a toast and a dead end. The page does the same
       (src/app.js submitPin: 401 -> show('auth')). The native sign-in opens when it is on; when it
       is not, the page behind this screen shows its own sign-in, which is the fallback the web lock
       has always been. */
    private void sessionGone() {
        Toast.makeText(this, R.string.pin_session_ended, Toast.LENGTH_SHORT).show();
        NativeLogin.startIfEnabled(this);
        setResult(RESULT_CANCELED);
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
        if (busy || MODE_SETUP.equals(mode)) return;
        /* THE FINGERPRINT FOLLOWS THE SAME RULE AS THE PIN. It unlocks the same record, so if the
           server has disowned that record the fingerprint must not open the door either - otherwise
           "stale" would mean nothing at all. */
        if (PinStore.stale(this)) {
            showError(R.string.pin_changed_elsewhere);
            return;
        }
        try {
            if (!BioUnlock.canOpen(this)) return;
        } catch (Throwable t) {
            refreshBio();
            return;
        }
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
            sessionGone();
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
        setBusy(true);
        new Thread(new Runnable() {
            public void run() {
                final int code = PinServer.clearWithPassword(PinActivity.this, password);
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false);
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
