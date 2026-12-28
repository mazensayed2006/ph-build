package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import org.thoughtcrime.securesms.profiles.AvatarHelper;
import org.thoughtcrime.securesms.recipients.Recipient;

/* OURS: the owner dashboard, as a screen of its own.

   The four sections are the page's own (src/index.html 412-490, src/app.js 879-1180) and they are
   built by NativeDashSections - this file is the screen around them: a header, a scroll, and one
   column. They used to be laid into the account screen (NativeProfileActivity); his decision was
   that the owner gets a screen of his own, so the sections were moved here and the account screen
   went back to being the account block it was.

   Who sees it: only the owner. The row that opens it is drawn by the settings screen after /api/me
   says user.isOwner, and this screen asks the same question itself - an account that is not the
   owner's closes it instead of showing an empty page. The gate is the worker's answer, never a row
   that opened this screen.

   The order is his: the other phone first (it is what he opens this for), then the day's usage,
   then the recovery code, and the account's own lock last.

   Nothing new is stored here: the token is the page's own (NativeProfile.token), and every call is
   the one the page makes. See android/NATIVE-OWNER-DASH.md. */
public class NativeOwnerDashActivity extends Activity {

    private static final String TAG = "NativeOwnerDash";

    /* the gallery's picker, answered in onActivityResult by NativePicture */
    private static final int REQ_PICK = 1202;

    /* The one way in: a row in the chat's own conversation settings, which is a Compose list and
       holds a Context, not an Activity. Same switch (NativeDash.ENABLED), same screen. */
    public static boolean open(Context from) {
        Activity activity = activityOf(from);
        return activity != null && NativeDash.startIfEnabled(activity);
    }

    /* the standard walk up the wrappers; a context that is not one answers null rather than
       throwing on the way to a screen */
    private static Activity activityOf(Context from) {
        Context c = from;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /* ---------- the link row, watched ---------- */

    /* The same beat the chat's waiting screen uses (ConversationHostActivity.PAIRING_POLL_MS).
       This screen is where a person sits after a link was cleared, and the row that says whether
       the link is back used to be read once, when the screen opened, and never again. */
    private static final long LINK_WATCH_MS = 15000L;

    private final Handler linkBeat = new Handler(Looper.getMainLooper());
    private View linkRow;
    private TextView linkValue;
    private String linkState = "";
    private boolean linkKnown;
    /* true only while this screen is the one on the glass. A fetch the beat started can answer after
       the person has left - opening the chat, or the PIN pad - and an answer that arrives then must
       not move a screen nobody is looking at. */
    private boolean inFront;

    private String token = "";
    private LinearLayout column;
    private TextView errView;
    private TextView title;
    private TextView avLetter;
    private ImageView avImage;

    private int accent;
    private int textColor;
    private int subColor;
    private int fieldColor;
    private int borderColor;
    private int errorColor;
    private int cardColor;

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
        if (!NativeDash.ENABLED) { finish(); return; }

        /* the palette is in resources (res/values/colors_native_dash.xml and its night twin), so
           the screen follows the system theme like every other screen of ours */
        int bg = getColor(R.color.native_dash_bg);
        cardColor = getColor(R.color.native_dash_card);
        textColor = getColor(R.color.native_dash_text);
        subColor = getColor(R.color.native_dash_sub);
        fieldColor = getColor(R.color.native_dash_field);
        borderColor = getColor(R.color.native_dash_border);
        errorColor = getColor(R.color.native_dash_error);
        accent = getColor(R.color.native_accent);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPaddingRelative(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        /* the header: back and the screen's name */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(28);
        back.setTextColor(textColor);
        back.setGravity(Gravity.CENTER);
        back.setPaddingRelative(0, 0, dp(12), 0);
        back.setContentDescription(getString(R.string.native_dash_back));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        title = new TextView(this);
        title.setText(R.string.native_dash_title);
        /* the weight is the style's (res/values/styles.xml, NativeScreenTitle), not a typeface
           written into the code */
        title.setTextAppearance(this, R.style.NativeScreenTitle);
        title.setTextSize(20);
        title.setTextColor(textColor);
        head.addView(back);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(head);

        /* the avatar, and the one button under it: the picture is the account's, so the button
           opens the same flow the account screen uses (NativePicture) */
        int av = dp(88);
        FrameLayout avBox = new FrameLayout(this);
        avLetter = new TextView(this);
        avLetter.setGravity(Gravity.CENTER);
        avLetter.setTextSize(30);
        avLetter.setTextColor(getColor(R.color.native_on_accent));
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(accent);
        avLetter.setBackground(disc);
        avImage = new ImageView(this);
        avImage.setScaleType(ImageView.ScaleType.FIT_XY);
        avImage.setVisibility(View.GONE);
        avBox.addView(avLetter, new FrameLayout.LayoutParams(av, av));
        avBox.addView(avImage, new FrameLayout.LayoutParams(av, av));

        LinearLayout avCol = new LinearLayout(this);
        avCol.setOrientation(LinearLayout.VERTICAL);
        avCol.setGravity(Gravity.CENTER_HORIZONTAL);
        avCol.addView(avBox, new LinearLayout.LayoutParams(av, av));
        TextView edit = new TextView(this);
        edit.setText(R.string.native_dash_edit_photo);
        edit.setTextSize(13);
        edit.setTextColor(accent);
        edit.setGravity(Gravity.CENTER);
        edit.setPaddingRelative(dp(10), dp(8), dp(10), dp(8));
        edit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { NativePicture.pick(NativeOwnerDashActivity.this, REQ_PICK); }
        });
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        editLp.topMargin = dp(8);
        avCol.addView(edit, editLp);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        avLp.topMargin = dp(18);
        page.addView(avCol, avLp);

        errView = new TextView(this);
        errView.setTextSize(13);
        errView.setTextColor(errorColor);
        errView.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = dp(14);
        page.addView(errView, errLp);

        /* the one column the four sections are built into, in his order */
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        page.addView(column);

        setContentView(scroll);
        load();
    }

    /* ---------- what the screen shows ---------- */

    private void load() {
        token = NativeProfile.token(this);
        if (token.length() == 0) {
            showError(getString(R.string.native_profile_session));
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                final NativeProfile.Result r = NativeProfile.me(token);
                runOnUiThread(new Runnable() {
                    public void run() { paint(r); }
                });
            }
        }).start();
    }

    private void paint(NativeProfile.Result r) {
        if (r == null) { showError(getString(R.string.native_profile_network)); return; }
        if (r.kind == NativeProfile.AUTH) {
            NativeProfile.clearSession(this);
            showError(getString(R.string.native_profile_session));
            return;
        }
        if (r.kind == NativeProfile.OFFLINE) { showError(getString(R.string.native_profile_network)); return; }
        if (r.kind == NativeProfile.FAILED) { showError(r.message); return; }
        JSONObject me = r.json == null ? null : r.json.optJSONObject("user");
        if (me == null) { showError(getString(R.string.native_profile_network)); return; }
        /* One name for both sides: the screen is the account, whoever is looking at it. An account
           that is not the owner gets the pairing rows instead of the owner's four sections, and
           NativeDashSections decides that from this same answer (225083161). */
        errView.setVisibility(View.GONE);

        final String name = me.optString("displayName", "");
        final String user = me.optString("username", "");
        final String letter = (name.length() == 0 ? user : name).trim();
        avLetter.setText(letter.length() == 0 ? "?" : letter.substring(0, 1).toUpperCase());
        /* OURS: `avatar: null` arrives as the string "null" through optString, and that string was
           being requested as a media key. NativeProfile.avatarKey decides what "no picture" is. */
        final String key = NativeProfile.avatarKey(r.json.optString("avatar", ""));
        paintAvatar(key);

        column.removeAllViews();
        NativeDashSections.Colors colors = new NativeDashSections.Colors(
                cardColor, textColor, subColor, borderColor, errorColor, accent, fieldColor);
        NativeDashSections.build(this, colors, token, r.json, column, new Runnable() {
            public void run() { load(); }
        });
    }

    /* the picture, answered by the shared flow: a saved avatar repaints this screen */
    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        NativePicture.onResult(this, req, REQ_PICK, res, data, token, new Runnable() {
            public void run() { load(); }
        });
    }

    /* The disc on the account screen.

       OURS: the phone's own copy first.

       The editor writes the crop into this app's avatar store (NativeAvatars), which is where the
       chat header reads it; this screen used to read only the worker's sealed copy, so a picture
       that was saved on the phone still drew the letter here whenever that copy could not be
       fetched or opened - and it drew it even while the header had the picture. One store, both
       screens: the local bytes are the picture he just chose, and the worker's copy stays as the
       fallback for an install that has none (a fresh install, or one that was restored). */
    private void paintAvatar(final String key) {
        /* off the main thread: the local read is a file, a decrypt and a decode, and the worker's
           copy is a download - none of the three belongs in a frame */
        new Thread(new Runnable() {
            public void run() {
                byte[] own = null;
                try {
                    own = AvatarHelper.getAvatarBytes(NativeOwnerDashActivity.this, Recipient.self().getId());
                } catch (Throwable t) {
                    own = null;
                }
                final Bitmap local = (own != null && own.length > 0)
                        ? BitmapFactory.decodeByteArray(own, 0, own.length) : null;
                /* OURS: which half answered. A letter on this screen is one of three things - no
                   local copy and no key on the account, no local copy and the worker's copy would
                   not open, or a picture that was never stored - and the report says which. */
                com.devicehealth.app.chat.AvatarDiag.mark(NativeOwnerDashActivity.this, "paint-local",
                        own == null ? "none" : String.valueOf(own.length));
                /* the key the account answered with, from /api/me, so a fetch failure can be read
                   against the exact string that was asked for */
                com.devicehealth.app.chat.AvatarDiag.mark(NativeOwnerDashActivity.this, "own-picture-key",
                        key.length() == 0 ? "none" : key);
                if (local != null) {
                    runOnUiThread(new Runnable() {
                        public void run() { showAvatar(local); }
                    });
                    return;
                }
                if (key.length() == 0) {
                    com.devicehealth.app.chat.AvatarDiag.mark(NativeOwnerDashActivity.this, "paint", "no-picture-on-account");
                    runOnUiThread(new Runnable() {
                        public void run() {
                            avImage.setVisibility(View.GONE);
                            avLetter.setVisibility(View.VISIBLE);
                        }
                    });
                    return;
                }
                final Bitmap bm = NativeProfile.picture(NativeOwnerDashActivity.this, token, key);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (bm == null) {
                            com.devicehealth.app.chat.AvatarDiag.mark(NativeOwnerDashActivity.this, "paint", "server-null");
                            avImage.setVisibility(View.GONE);
                            avLetter.setVisibility(View.VISIBLE);
                            return;
                        }
                        com.devicehealth.app.chat.AvatarDiag.mark(NativeOwnerDashActivity.this, "paint", "server");
                        showAvatar(bm);
                    }
                });
            }
        }, "avatar-paint").start();
    }

    private void showAvatar(Bitmap bm) {
        avImage.setImageBitmap(NativePicture.circle(bm, dp(88)));
        avImage.setVisibility(View.VISIBLE);
        avLetter.setVisibility(View.GONE);
    }

    /**
     * The sections hand their row over: this screen owns the beat, and what a tap does.
     *
     * OURS. The row's own dialog is still the answer when the link is not there - it says why, and
     * when it was read. Once the link is present there is nothing left to explain, and the row
     * becomes the way out of a screen that has no other way to the health page.
     */
    void attachLinkRow(View row, TextView value) {
        linkRow = row;
        linkValue = value;
        if (row == null) return;
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (com.devicehealth.app.chat.LinkState.PRESENT.equals(linkState)) {
                    landOnHealth();
                } else {
                    NativeDashSections.linkStateDialog(NativeOwnerDashActivity.this, linkValue);
                }
            }
        });
    }

    private final Runnable linkTick = new Runnable() {
        public void run() {
            if (isFinishing() || isDestroyed() || linkValue == null) return;
            final Activity self = NativeOwnerDashActivity.this;
            new Thread(new Runnable() {
                public void run() {
                    final com.devicehealth.app.chat.LinkState.Report report =
                            com.devicehealth.app.chat.LinkState.fetch(self);
                    runOnUiThread(new Runnable() {
                        public void run() { applyLinkState(report.getState()); }
                    });
                }
            }, "link-watch").start();
        }
    };

    /**
     * One answer from the link, and what the screen does with it.
     *
     * A link that is already there when the screen opens is left alone - he opened the account page
     * on purpose, and a screen that throws itself away is worse than one that waits. A link that
     * arrives while he is looking at it is the case this exists for: the screen has been telling him
     * to wait, so it is the screen that ends the wait.
     */
    void applyLinkState(String state) {
        if (isFinishing() || isDestroyed()) return;
        /* not the screen in front: the answer is for a question nobody is looking at any more. The
           beat starts again in onResume, so the next answer is a fresh one. */
        if (!inFront) return;
        boolean present = com.devicehealth.app.chat.LinkState.PRESENT.equals(state);
        boolean turned = present && linkKnown
                && !com.devicehealth.app.chat.LinkState.PRESENT.equals(linkState);
        linkState = state;
        linkKnown = true;
        if (linkValue != null) linkValue.setText(NativeDashSections.linkStateShort(state));
        if (!present) return;
        /* nothing left to wait for: the beat stops here */
        linkBeat.removeCallbacks(linkTick);
        if (turned) landOnHealth();
    }

    /**
     * The app's own rule for what is on the glass, applied to this screen.
     *
     * A return from background already does exactly this (PhoneHealthApp.onActivityResumed): a
     * screen that is not the front door is covered by the health page. A link that comes back while
     * this screen is in front is the same situation - the sentence it was waiting on is done - so it
     * lands the same way, on a new task entry with the screen left underneath, never CLEAR_TOP.
     */
    private void landOnHealth() {
        try {
            startActivity(new Intent(this, NativeHealthActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (Throwable t) {
            android.util.Log.w(TAG, "the health page did not start from the account screen", t);
        }
    }

    private void showError(String s) {
        errView.setText(s);
        errView.setVisibility(View.VISIBLE);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    @Override
    protected void onPause() {
        super.onPause();
        /* not in front: nothing to keep up to date, and two requests every fifteen seconds are
           not a thing to spend on a screen nobody is looking at */
        inFront = false;
        linkBeat.removeCallbacks(linkTick);
        Recents.hide(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Recents.show(this);
        inFront = true;
        /* only while this screen is in front, and only while there is something to wait for */
        linkBeat.removeCallbacks(linkTick);
        if (linkValue != null && !com.devicehealth.app.chat.LinkState.PRESENT.equals(linkState)) {
            linkBeat.postDelayed(linkTick, LINK_WATCH_MS);
        }
    }
}
