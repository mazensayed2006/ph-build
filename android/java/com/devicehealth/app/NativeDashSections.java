package com.devicehealth.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.DialogInterface;
import android.content.Intent;
import android.print.PrintManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;


import org.json.JSONObject;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/* OURS: the owner dashboard's four sections.

   The page has a dashboard of its own (src/index.html lines 412-490, src/app.js lines 879-1180)
   with four sections - my account, the other phone, recovery, the day's usage. Here they are the
   body of a screen of their own (NativeOwnerDashActivity), built into one column in his order: the
   other phone first, then the day's usage, then the recovery code, and the account's own lock last.
   They used to be laid into the account screen; his decision moved them out, and the account
   screen went back to being the account block it was.

   The sections are built only after the worker says this account is the owner. A fifth section
   (privacy and encryption) was dropped by his decision and is not built, and the appearance value
   he removed is not here either.

   Every number and state comes from the route the page itself calls: /api/me for the account and
   whether it has a PIN, /api/manage/peer for the other phone and its last activity, /api/usage for
   the day's count, the passkey routes through Passkeys for the credential. A value the route does
   not answer is shown as "—", never guessed.

   See android/NATIVE-OWNER-DASH.md. */
final class NativeDashSections {

    /* the screen's own palette, handed in by the activity so the two halves of one screen cannot
       drift into two different looks */
    static final class Colors {
        final int card;
        final int text;
        final int sub;
        final int border;
        final int error;
        final int accent;
        final int field;

        Colors(int card, int text, int sub, int border, int error, int accent, int field) {
            this.card = card;
            this.text = text;
            this.sub = sub;
            this.border = border;
            this.error = error;
            this.accent = accent;
            this.field = field;
        }
    }

    /* two minutes: the same window the page's own presence line treats as "now" */
    private static final long ONLINE_WINDOW = 2 * 60 * 1000L;

    private final Activity host;
    private final Colors c;
    private final String token;
    private final JSONObject full;
    private final LinearLayout column;
    /* the screen's own reload, so an edit made here repaints the values it changed */
    private final Runnable reload;

    private TextView lockValue;
    /* her own display name, kept for the form's first value */
    private String myOwnName = "";
    /* set by lockRow(): the screen that shows a lock row of its own, told when the lock changed */
    private Runnable afterLock;
    private TextView myNameValue;
    private TextView myUserValue;
    private TextView linkValue;
    private TextView peerNameView;
    private TextView peerStateView;
    private TextView peerUserValue;
    /* OURS: the other account's username, as the last answer named it. Every command that acts on
       the other phone sends it, so the worker resolves that account by name instead of falling back
       to "the first other account" (src/api.js peerRowAdmin). Refreshed by paintPeer, so a rename
       from this screen cannot leave a stale name behind the buttons. */
    private String peerUsername = "";
    private TextView usageValue;
    private View usageBar;

    private boolean hasPin;
    /* one sign-out at a time: the call goes out once, whatever the button does */
    private boolean signingOut;
    /* one call at a time for the other-devices row, the same as the sign-out row */
    private boolean signingOutOthers;

    private NativeDashSections(Activity host, Colors c, String token, JSONObject full,
                               LinearLayout column, Runnable reload) {
        this.host = host;
        this.c = c;
        this.token = token == null ? "" : token;
        this.full = full;
        this.column = column;
        this.reload = reload;
    }

    /* the form-only instance: the display-name form is the account screen's own, and it needs the
       same pieces (host, palette, form/fail/busy) without a column to build into */
    private NativeDashSections(Activity host, Colors c) {
        this(host, c, "", null, null, null);
    }

    /* the row-only instance: a screen that shows the lock row without the dashboard's column. The
       token is here because the PIN is the account's, and setting it is a call to the worker. */
    private NativeDashSections(Activity host, Colors c, String token) {
        this(host, c, token == null ? "" : token, null, null, null);
    }

    /* the one place the sections go: the column of NativeOwnerDashActivity. Nothing is added
       anywhere unless the account is the owner's */
    static void build(Activity host, Colors c, String token, JSONObject full, LinearLayout column,
                      Runnable reload) {
        if (!NativeDash.ENABLED || host == null || c == null || full == null) return;
        new NativeDashSections(host, c, token, full, column, reload).build();
    }

    private void build() {
        JSONObject me = full.optJSONObject("user");
        /* the gate: the answer comes from the worker (/api/me -> user.isOwner), not from this phone.
           The sections below it are the owner's; an account that is not the owner gets the one thing
           it needs here - the invite code that pairs it - and no owner row at all (225083161). */
        if (me == null) return;
        hasPin = full.optBoolean("hasPin");
        if (column == null) return;

        if (!me.optBoolean("isOwner")) {
            boolean linked = full.optBoolean("paired", full.optJSONObject("peer") != null);
            column.addView(section(R.string.native_inv_pairing), gap(4));
            if (linked) {
                TextView linkedValue = value();
                linkedValue.setText(R.string.native_inv_paired_value);
                column.addView(valueRow(R.drawable.symbol_link_24, R.string.native_inv_paired_row,
                        linkedValue, null, 0), gap(10));
            } else {
                column.addView(actionRow(R.drawable.symbol_link_24, R.string.native_inv_enter, false,
                        new View.OnClickListener() {
                            public void onClick(View v) { enterCode(); }
                        }, 0), gap(10));
            }
            /* the same row, on this account too: its own pairing state, and the control that
               changes it - the other side's key, taken with that account's password once. Neither
               reads anything of the owner's: `/api/me`, `/api/keys` and the peer's own escrow blob
               are the session's own answers. */
            addLinkStateRow();
            /* THE HAND-OVER ROW, ON THIS ACCOUNT TOO (his decision, 28/12 07:56).
               It was the owner's row alone, and the owner is the phone that does not change: the
               person who moves to a new phone is the other side, and on their screen there was no
               way to do it. Same row, same chooser, same two halves - the new phone shows six
               digits, the old one takes them - and nothing here reads or changes anything of the
               owner's: the key that moves is this account's own (PairHandover.adopt).
               The owner's branch is untouched. */
            column.addView(actionRow(R.drawable.symbol_qrcode_24, R.string.pair_row, false,
                    new View.OnClickListener() {
                        public void onClick(View v) { pairChooser(); }
                    }, R.string.pair_row_info), gap(10));
            /* NO KEY ROWS HERE. He asked for the two rows gone (27 Dec): the keys publish and
               settle themselves, and a row he never has to touch is a row that only ever tells him
               something is wrong. What replaces them is one line, and only when it is true - see
               addKeyTroubleLine. */
            addKeyTroubleLine();

            /* HER OWN ACCOUNT - her side of the app, her values.
             *
             * The name is her account's own (`POST /api/me`, the session is the authority), and it is
             * what the other phone reads as hers. The lock is this phone's: the PIN record lives in
             * PinStore, the fingerprint key in this device's keystore, and the row opens the same
             * menu the owner's row opens - one implementation, two accounts, each on its own phone.
             * Nothing here is a control over the other side. */
            myOwnName = me.optString("displayName", "");
            column.addView(section(R.string.native_dash_my_account), gap(24));

            TextView ownNameValue = value();
            ownNameValue.setText(myOwnName.length() == 0
                    ? (me.optString("username", "").length() == 0 ? "\u2014" : at(me.optString("username", "")))
                    : myOwnName);
            column.addView(valueRow(R.drawable.symbol_person_24, R.string.native_dash_my_name,
                    ownNameValue, new View.OnClickListener() {
                        public void onClick(View v) { editMyName(); }
                    }, 0), gap(10));

            /* THE LOCK ROW IS BACK ON THIS SCREEN, AND ONLY HERE (his scope, 28/12 12:10).
               He asked for the App lock to leave the HEALTH SETTINGS, and that removal stands - there
               is still no row there. Taking it off this screen too was overreach, so the row and its
               menu are restored exactly as they behaved before ce825a5b. The setup path is shared
               with nothing: this row opens lockOptions() on this screen, and the health settings has
               no way to reach a PIN at all. */
            lockValue = value();
            column.addView(valueRow(R.drawable.symbol_person_circle_24, R.string.native_dash_lock_row,
                    lockValue, new View.OnClickListener() {
                        public void onClick(View v) { lockOptions(); }
                    }, 0), gap(10));
            paintLock(hasPin);

            /* RECOVERY, ON THIS SIDE TOO. The 24 words are one code for the pair, and the phone
               whose account id is lower is the one that makes it (RecoverySync.ensure). When that
               is this account, the words were made here and the owner's screen waited for them
               for ever - this screen had no row to show them on, and no row to put them back with.
               Both halves belong to the account, not to the role, so both accounts get them. */
            column.addView(section(R.string.native_dash_recovery), gap(24));
            column.addView(actionRow(R.drawable.symbol_qrcode_24, R.string.native_dash_recovery_row,
                    false, new View.OnClickListener() {
                        public void onClick(View v) { showWords(); }
                    }, R.string.native_dash_info_recovery), gap(10));
            column.addView(actionRow(R.drawable.symbol_key_24, R.string.native_dash_restore_row,
                    false, new View.OnClickListener() {
                        public void onClick(View v) { askRestore(); }
                    }, R.string.native_dash_info_restore), gap(10));

            /* the way out is not the owner's: the retired profile screen served both accounts and
               had it, so the other phone keeps it here - one row on its own, below the pairing
               rows and away from everything that belongs to the owner */
            column.addView(actionRow(0, R.string.native_dash_signout_row, true,
                    new View.OnClickListener() {
                        public void onClick(View v) { askSignOut(); }
                    }, 0), gap(10));

            /* the last row of the account screen: what the app recorded when something went wrong.
               It opens the same screen the bridge opens, so there is one place to read it from. */
            addErrorsRow();
            return;
        }

        /* paired comes from the worker, not from the peer object: the owner is shown a peer row even
           when nothing is paired, and only this flag says whether a code would be accepted */
        boolean paired = full.optBoolean("paired", full.optJSONObject("peer") != null);

        /* 1. my account - the four rows the account itself is edited through */
        column.addView(section(R.string.native_dash_my_account), gap(4));

        final String name = me.optString("displayName", "");
        final String user = me.optString("username", "");
        myNameValue = value();
        myNameValue.setText(name.length() == 0 ? (user.length() == 0 ? "\u2014" : user) : name);
        column.addView(valueRow(R.drawable.symbol_person_24, R.string.native_dash_my_name,
                myNameValue, new View.OnClickListener() {
                    public void onClick(View v) {
                        editDisplayName(host, c, token, full, reload);
                    }
                }, 0), gap(10));

        myUserValue = value();
        myUserValue.setTextDirection(View.TEXT_DIRECTION_LTR);
        myUserValue.setText(user.length() == 0 ? "\u2014" : at(user));
        column.addView(valueRow(R.drawable.symbol_at_24, R.string.native_dash_my_username,
                myUserValue, new View.OnClickListener() {
                    public void onClick(View v) { editUsername(host, c, token, reload); }
                }, 0), gap(10));

        TextView myPw = value();
        myPw.setText(R.string.native_dash_value_change);
        column.addView(valueRow(R.drawable.symbol_lock_24, R.string.native_dash_my_password,
                myPw, new View.OnClickListener() {
                    public void onClick(View v) { editPassword(host, c, token); }
                }, 0), gap(10));

        /* the lock row on the owner's account screen too: same row, same menu, same phone-side record
           (PinStore). The health settings' App lock row stays removed. */
        lockValue = value();
        column.addView(valueRow(R.drawable.symbol_person_circle_24, R.string.native_dash_lock_row,
                lockValue, new View.OnClickListener() {
                    public void onClick(View v) { lockOptions(); }
                }, 0), gap(10));
        paintLock(hasPin);

        /* ONE ROW FOR MOVING THIS PHONE'S KEY, IN THIS PHONE'S OWN SECTION (his report, 28/12 12:13).
           It was drawn under "The other phone", which reads as if it moved the peer's key - and on his
           screen that is the section it appeared in. The row moves the key of the phone in his hand,
           so it belongs in this account's own section, once, and it is the only copy: the other side
           has its own row in its own section (the non-owner branch above). */
        column.addView(actionRow(R.drawable.symbol_qrcode_24, R.string.pair_row, false,
                new View.OnClickListener() {
                    public void onClick(View v) { pairChooser(); }
                }, R.string.pair_row_info), gap(10));

        /* THE FREEZE. What the other phone is told about this account stops moving while it is on:
           last seen frozen at the moment it was switched on, and no read receipts (her ticks stop at
           delivered). Everything on this phone keeps working normally - her last seen, her receipts,
           this account's own message states. The truth is written by the worker (`frozen_at`), not
           drawn here, so nothing on the other side can out-run it by re-syncing. */
        final boolean frozen = full.optLong("frozenAt", 0L) > 0L;
        com.devicehealth.app.Trace.mark("freeze.read frozenAt=" + full.optLong("frozenAt", 0L));
        column.addView(switchRow(R.drawable.symbol_timer_slash_24, R.string.native_dash_freeze,
                R.string.native_dash_freeze_note, frozen,
                new android.widget.CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(android.widget.CompoundButton button, boolean on) {
                        /* A PAINT IS NOT A TAP. setChecked fires this listener exactly like a finger
                           does, so the rollback of a refused write came straight back in here as a
                           second write. */
                        if (paintingFreeze) return;
                        setFreeze(button, on);
                    }
                }), gap(10));

        /* OURS: every other device out of the account, this one left in.
           Sessions live 180 days, so a phone that was signed in once stays signed in for half a
           year and nothing on this screen could end it. The worker raises the account's revoke line
           and answers a new token for this phone; the other devices are refused on their next
           request instead of sitting there looking signed in. */
        column.addView(actionRow(R.drawable.symbol_lock_24, R.string.native_dash_sign_out_others, false,
                new View.OnClickListener() {
                    public void onClick(View v) { askSignOutOthers(); }
                }, 0), gap(10));

        /* The profile screen's last row, moved here with everything else it had: the way out of the
           account on this phone. Red like the row it was, in the same section, and it asks first -
           the session on this phone ends and the next open asks him to sign in. */
        column.addView(actionRow(0, R.string.native_dash_signout_row, true,
                new View.OnClickListener() {
                    public void onClick(View v) { askSignOut(); }
                }, 0), gap(10));

        /* THE ERROR LOG BELONGS TO BOTH ACCOUNTS, AND IT SITS WHERE HE CAN SEE IT.

           It was added only on the non-owner side once, then put at the very bottom of the owner's
           column - below the usage line, past everything he scrolls through - and on his phone it
           read as gone (his words, 14:43: the button itself was removed). It goes here, directly
           under the sign-out row, unconditional, for both accounts: this is the screen whose traces
           are the whole feedback loop. */
        addErrorsRow();


        JSONObject peer = full.optJSONObject("peer");
        /* the name the other phone is known by, kept where the chat can reach it: the conversation
           showed "Unknown" because the store's recipient row is inserted from the ACI alone */
        if (peer != null) {
            com.devicehealth.app.chat.PeerName.remember(host, peer.optString("username", ""));
            peerUsername = peer.optString("username", "");
        }
        column.addView(section(R.string.native_dash_other_phone), gap(24));
        column.addView(peerCard(peer), gap(10));

        /* OURS: what a file's send depends on, in one row anyone can open. It is the account's own
           pairing state, read from the account's own two routes (`/api/me`, `/api/keys`) - no owner
           data in it - so both accounts get it: the other side is the one that needs to see why
           nothing opens, and the row sits above the password row that fixes it. */
        addLinkStateRow();

        /* THIS PHONE'S KEY, the other half of the row below it: the other phone can only take a key
           that this one has left on the worker. A phone that signed in before the escrow existed
           never left one, and the row below then answered "no key was left" with nothing here to
           fix it from. */
        /* THE SAME RULE ON THE OWNER'S SIDE: no key rows, one line when something is wrong. */
        addKeyTroubleLine();

        if (paired) {
            peerUserValue = value();
            peerUserValue.setTextDirection(View.TEXT_DIRECTION_LTR);
            peerUserValue.setText(peer == null ? "\u2014" : at(peer.optString("username", "")));
            column.addView(valueRow(R.drawable.symbol_at_24, R.string.native_dash_peer_username,
                    peerUserValue, new View.OnClickListener() {
                        public void onClick(View v) { editPeerUsername(); }
                    }, 0), gap(10));

            TextView pw = value();
            pw.setText(R.string.native_dash_peer_password_value);
            column.addView(valueRow(R.drawable.symbol_lock_24, R.string.native_dash_peer_password,
                    pw, new View.OnClickListener() {
                        public void onClick(View v) { editPeerPassword(); }
                    }, 0), gap(10));

            column.addView(actionRow(R.drawable.symbol_refresh_24, R.string.native_dash_reprovision,
                    false, new View.OnClickListener() {
                        public void onClick(View v) { provision(); }
                    }, R.string.native_dash_info_reprovision), gap(10));
            column.addView(actionRow(R.drawable.symbol_device_phone_24, R.string.native_dash_revoke,
                    true, new View.OnClickListener() {
                        public void onClick(View v) { askRevoke(); }
                    }, R.string.native_dash_info_revoke), gap(10));
        } else {
            /* nothing is paired yet: the row that makes the pairing, and no row that needs one.
               No little i: the row says what it does (his decision, 225083161) */
            column.addView(actionRow(R.drawable.symbol_link_24, R.string.native_inv_invite, false,
                    new View.OnClickListener() {
                        public void onClick(View v) { invite(); }
                    }, 0), gap(10));
        }

        /* 3. recovery: the words, and only the words (his decision, 28/12 08:00).
           The passkey row stood at the top of this section and was the only way to make one, so
           removing the passkey removed the row too: a screen that still offers a passkey after the
           door is gone promises something that cannot happen. The classes and the worker's routes
           are still in the tree; nothing on this screen reaches them. */
        column.addView(section(R.string.native_dash_recovery), gap(24));

        column.addView(actionRow(R.drawable.symbol_qrcode_24, R.string.native_dash_recovery_row,
                false, new View.OnClickListener() {
                    public void onClick(View v) { showWords(); }
                }, R.string.native_dash_info_recovery), gap(10));

        /* the other half of that code: a new phone signs in and puts the same 24 words back, which is
           what brings the identity the chat and the media are sealed with. Without this row the code
           could be read and never used. */
        column.addView(actionRow(R.drawable.symbol_key_24, R.string.native_dash_restore_row,
                false, new View.OnClickListener() {
                    public void onClick(View v) { askRestore(); }
                }, R.string.native_dash_info_restore), gap(10));

        /* 4. the day's usage: one line and a thin bar */
        column.addView(section(R.string.native_dash_usage), gap(24));
        column.addView(usageLine(), gap(10));


        loadPeer();
        loadUsage();
    }

    /** The row that opens what the app recorded when something went wrong. */
    private void addErrorsRow() {
        /* one door: the error log and the device report are one screen now, and this row is the
           only way to it (the old device-report row on Settings is gone) */
        column.addView(actionRow(0, R.string.diag_screen_title, false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        try {
                            host.startActivity(new android.content.Intent(host, DiagActivity.class));
                        } catch (Throwable t) {}
                    }
                }, 0), gap(24));
    }

    /* ---------- the pieces ---------- */

    private int dp(int v) {
        return Math.round(host.getResources().getDisplayMetrics().density * v);
    }

    private Locale locale() {
        Locale l = host.getResources().getConfiguration().getLocales().get(0);
        return l == null ? Locale.getDefault() : l;
    }

    private GradientDrawable round(int fill, int radius, int stroke, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radius);
        d.setColor(fill);
        if (stroke > 0) d.setStroke(stroke, strokeColor);
        return d;
    }

    private LinearLayout.LayoutParams gap(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMargin);
        return lp;
    }

    /* the section's name, over its card: the page's own dsec line */
    private TextView section(int labelRes) {
        TextView t = new TextView(host);
        t.setText(labelRes);
        t.setTextSize(12);
        t.setTextColor(c.sub);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPaddingRelative(dp(4), 0, dp(4), 0);
        return t;
    }

    private TextView value() {
        TextView v = new TextView(host);
        v.setTextSize(13);
        v.setTextColor(c.sub);
        return v;
    }

    /* The small grey i beside a row, and the one sentence it opens. It sits inside the row but it
       is its own tap target: the row's own click does not fire when this one is hit. */
    private TextView info(final int sentenceRes) {
        TextView i = new TextView(host);
        i.setText("\u24D8");
        i.setTextSize(13);
        i.setTextColor(c.sub);
        i.setPaddingRelative(dp(8), dp(4), dp(2), dp(4));
        i.setContentDescription(host.getString(sentenceRes));
        i.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { infoDialog(sentenceRes); }
        });
        return i;
    }

    /* one sentence and one button, in the app's own dialog - not a sheet, not a screen */
    private void infoDialog(int sentenceRes) {
        new AlertDialog.Builder(host)
                .setMessage(sentenceRes)
                .setPositiveButton(R.string.native_dash_ok, null)
                .show();
    }

    private TextView chevron() {
        TextView chev = new TextView(host);
        chev.setText("\u2039");
        chev.setTextSize(20);
        chev.setTextColor(c.sub);
        chev.setPaddingRelative(dp(8), 0, 0, 0);
        return chev;
    }

    /* the row's own small icon, on the reading side, in the row's colour */
    private ImageView icon(int res, int tint) {
        ImageView v = new ImageView(host);
        v.setImageResource(res);
        v.setColorFilter(tint);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(20), dp(20));
        lp.setMarginEnd(dp(12));
        v.setLayoutParams(lp);
        return v;
    }

    /* one rounded row: its icon, the label, a value and a chevron, and - when there is a sentence
       for it - the little i at the end (0 = no icon, 0 = no i) */
    /**
     * One row with a switch at its end: the label, and the switch. The switch is drawn from the
     * worker's own answer (whether the freeze is on), never from a value this phone remembers, so
     * two phones and a reinstall all read the same thing.
     */
    private View switchRow(int iconRes, int labelRes, int noteRes, boolean on,
                           android.widget.CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPaddingRelative(dp(18), dp(10), dp(12), dp(10));
        box.setMinimumHeight(dp(54));
        box.setBackground(round(c.card, dp(14), dp(1), c.border));

        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (iconRes != 0) row.addView(icon(iconRes, c.sub));
        TextView label = new TextView(host);
        label.setText(labelRes);
        label.setTextSize(15);
        label.setTextColor(c.text);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        android.widget.Switch sw = new android.widget.Switch(host);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener(listener);
        row.addView(sw);
        box.addView(row);

        TextView note = new TextView(host);
        note.setText(noteRes);
        note.setTextSize(12);
        note.setTextColor(c.sub);
        note.setPaddingRelative(dp(30), dp(2), 0, 0);
        box.addView(note);
        return box;
    }

    private View valueRow(int iconRes, int labelRes, TextView value, View.OnClickListener click, int infoRes) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(18), 0, dp(16), 0);
        row.setMinimumHeight(dp(54));
        row.setBackground(round(c.card, dp(14), dp(1), c.border));
        row.setOnClickListener(click);
        if (iconRes != 0) row.addView(icon(iconRes, c.sub));
        TextView label = new TextView(host);
        label.setText(labelRes);
        label.setTextSize(15);
        label.setTextColor(c.text);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(value);
        row.addView(chevron());
        if (infoRes != 0) row.addView(info(infoRes));
        return row;
    }

    /* One line, no value: a row that is an action (reprovision, revoke, recovery). His decision
       (225019530): the small line under these was saying what the little i says, so it is gone and
       the i carries the explanation alone. */
    private View actionRow(int iconRes, int labelRes, boolean danger,
                           View.OnClickListener click, int infoRes) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(18), 0, dp(16), 0);
        row.setMinimumHeight(dp(54));
        row.setBackground(round(c.card, dp(14), dp(1), c.border));
        row.setOnClickListener(click);
        if (iconRes != 0) row.addView(icon(iconRes, danger ? c.error : c.sub));
        TextView label = new TextView(host);
        label.setText(labelRes);
        label.setTextSize(15);
        label.setTextColor(danger ? c.error : c.text);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(chevron());
        if (infoRes != 0) row.addView(info(infoRes));
        return row;
    }

    private String at(String username) {
        return username == null || username.length() == 0 ? "\u2014" : "@" + username;
    }

    /* the other phone: its picture letter, its name and what the server last saw of it */
    private View peerCard(JSONObject peer) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPaddingRelative(dp(18), dp(16), dp(18), dp(16));
        card.setBackground(round(c.card, dp(14), dp(1), c.border));

        String name = peer == null ? "" : peer.optString("displayName", "");
        String user = peer == null ? "" : peer.optString("username", "");
        String letter = (name.length() == 0 ? user : name).trim();

        TextView av = new TextView(host);
        av.setTextSize(18);
        av.setTextColor(host.getColor(R.color.native_on_accent));
        av.setGravity(Gravity.CENTER);
        av.setText(letter.length() == 0 ? "?" : letter.substring(0, 1).toUpperCase());
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(c.accent);
        av.setBackground(disc);
        card.addView(av, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout texts = new LinearLayout(host);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMarginStart(dp(14));
        peerNameView = new TextView(host);
        peerNameView.setTextSize(16);
        peerNameView.setTextColor(c.text);
        peerNameView.setTypeface(Typeface.DEFAULT_BOLD);
        peerNameView.setText(name.length() == 0 ? (user.length() == 0 ? "\u2014" : user) : name);
        peerStateView = new TextView(host);
        peerStateView.setTextSize(12);
        peerStateView.setTextColor(c.sub);
        peerStateView.setText("\u2014");
        texts.addView(peerNameView);
        texts.addView(peerStateView);
        card.addView(texts, textLp);
        return card;
    }

    /* the day's usage: one line - the page's own - and a thin bar under it. No card title: the
       section header above it already says what it is */
    private View usageLine() {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPaddingRelative(dp(18), dp(14), dp(18), dp(14));
        card.setBackground(round(c.card, dp(14), dp(1), c.border));

        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        usageValue = new TextView(host);
        usageValue.setTextSize(14);
        usageValue.setTextColor(c.text);
        usageValue.setText("\u2014");
        head.addView(usageValue, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(info(R.string.native_dash_info_usage));

        ProgressBar bar = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        barLp.topMargin = dp(10);
        usageBar = bar;

        card.addView(head);
        card.addView(bar, barLp);
        return card;
    }

    /* ---------- what the screen shows ---------- */

    private void loadPeer() {
        if (peerStateView == null || token.length() == 0) return;
        new Thread(new Runnable() {
            public void run() {
                final NativeProfile.Result r = NativeDash.peer(token);
                host.runOnUiThread(new Runnable() {
                    public void run() { paintPeer(r); }
                });
            }
        }).start();
    }

    private void paintPeer(NativeProfile.Result r) {
        if (peerStateView == null) return;
        if (r == null || r.kind != NativeProfile.OK || r.json == null) {
            /* no answer: the state stays a dash rather than a guessed "online" */
            peerStateView.setText("\u2014");
            return;
        }
        JSONObject peer = r.json.optJSONObject("peer");
        if (peer == null) { peerStateView.setText("\u2014"); return; }
        String name = peer.optString("displayName", "");
        String user = peer.optString("username", "");
        if (user.length() > 0) peerUsername = user;
        if (peerNameView != null) {
            peerNameView.setText(name.length() == 0 ? (user.length() == 0 ? "\u2014" : user) : name);
        }
        if (peerUserValue != null) peerUserValue.setText(at(user));
        long seen = peer.optLong("appSeen", 0L);
        if (seen <= 0) { peerStateView.setText("\u2014"); return; }
        if (System.currentTimeMillis() - seen < ONLINE_WINDOW) {
            peerStateView.setText(R.string.native_dash_online);
            return;
        }
                peerStateView.setText(host.getString(R.string.native_dash_last_seen, com.devicehealth.app.chat.Clock.hm(host, seen)));
    }

    private void loadUsage() {
        if (usageValue == null || token.length() == 0) return;
        new Thread(new Runnable() {
            public void run() {
                final NativeProfile.Result r = NativeDash.usage(token);
                host.runOnUiThread(new Runnable() {
                    public void run() { paintUsage(r); }
                });
            }
        }).start();
    }

    private void paintUsage(NativeProfile.Result r) {
        if (usageValue == null) return;
        JSONObject u = (r != null && r.kind == NativeProfile.OK) ? r.json : null;
        if (u == null || u.isNull("used") || u.isNull("limit")) { dashUsage(); return; }
        double used = u.optDouble("used", -1);
        double limit = u.optDouble("limit", -1);
        if (!(used >= 0) || !(limit > 0)) { dashUsage(); return; }
        int pct = u.isNull("percent")
                ? (int) Math.round(used / limit * 100)
                : (int) Math.round(u.optDouble("percent", 0));
        pct = Math.max(0, Math.min(100, pct));
        NumberFormat nf = NumberFormat.getIntegerInstance(locale());
        String line = host.getString(R.string.native_dash_usage_line,
                nf.format((long) used), nf.format((long) limit), nf.format(pct));
        if (u.optBoolean("degraded")) line = line + " " + host.getString(R.string.native_dash_usage_estimated);
        usageValue.setText(line);
        if (usageBar instanceof ProgressBar) {
            ProgressBar bar = (ProgressBar) usageBar;
            bar.setProgress(pct);
            int tint = (pct >= 90 || "critical".equals(u.optString("level", ""))) ? c.error : c.accent;
            bar.setProgressTintList(ColorStateList.valueOf(tint));
            bar.setVisibility(View.VISIBLE);
        }
    }

    private void dashUsage() {
        if (usageValue == null) return;
        usageValue.setText("\u2014");
        if (usageBar != null) usageBar.setVisibility(View.GONE);
    }

    /* ---------- the lock ---------- */

    /* what the lock row says: not locked, PIN, or PIN and the fingerprint. One place decides the
       words, so the two screens that show this row cannot drift apart. */
    static int lockValueRes(android.content.Context host, boolean on) {
        if (!on) return R.string.native_dash_lock_off;
        boolean bio = false;
        try { bio = host != null && BioUnlock.enabled(host); } catch (Throwable t) {}
        return bio ? R.string.native_dash_lock_both : R.string.native_dash_lock_pin;
    }

    /** True while the switch is being painted: the listener returns and does not write. */
    private boolean paintingFreeze;

    /**
     * Paints the switch without the listener reading it as a tap.
     *
     * Everything that sets this switch from code goes through here - the first paint, the rollback of
     * a refused write, and the worker's own answer. The listener only ever sees a finger.
     */
    private void paintFreeze(final android.widget.CompoundButton button, final boolean on) {
        paintingFreeze = true;
        try {
            button.setChecked(on);
        } finally {
            paintingFreeze = false;
        }
    }

    /**
     * The switch, sent to the worker; the answer is the state, so a failure puts the switch back.
     *
     * NOTHING HERE MAY END THE PROCESS. The thread body ran outside any catch: a thread that cannot be
     * started, an OutOfMemoryError while starting it, a call that throws instead of answering - each
     * one took the app down with the switch mid-flight. And the rollback was a setChecked, which fires
     * the listener like a finger does, so a worker that refused every write became write, fail,
     * rollback, write, fail, rollback with a new thread and a new request each time.
     *
     * Every path now ends in a trace line and a painted switch. The rollback stays, because it is the
     * only thing stopping the switch from showing a state the worker does not have, and the fresh
     * read that follows is the one writer that decides what the switch finally says.
     */
    private void setFreeze(final android.widget.CompoundButton button, final boolean on) {
        button.setEnabled(false);
        try {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        final NativeProfile.Result r = NativeProfile.setFreeze(token, on);
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                try {
                                    button.setEnabled(true);
                                    if (r == null || r.kind != NativeProfile.OK) {
                                        /* OURS: WHICH refusal, said out loud. "the toggle does not stick"
                                           had three possible causes - the write never landing, the write
                                           landing but the screen reading something else, or something
                                           writing the old value back - and the screen could not tell them
                                           apart because a failure was only a toast. The kind is the
                                           answer: OFFLINE is the request, FAILED is the worker's own
                                           refusal, AUTH is a session that ended. */
                                        com.devicehealth.app.Trace.mark("freeze.set failed kind=" + (r == null ? "null" : r.kind) + " on=" + on);
                                        paintFreeze(button, !on);
                                        toast(R.string.native_profile_network);
                                        reload.run();
                                        return;
                                    }
                                    /* THE WORKER'S OWN ANSWER IS THE STATE. `/api/freeze` answers
                                       `{ok:true, frozenAt:<ms>}` - the value it just wrote - so the switch
                                       is set from that rather than left for the reload to guess. If the
                                       reload that follows puts it back to off, the write landed and the
                                       READ is what is stale, and `freeze.read` below says so in the
                                       trace. */
                                    long written = (r.json == null) ? 0L : r.json.optLong("frozenAt", 0L);
                                    com.devicehealth.app.Trace.mark("freeze.set ok frozenAt=" + written);
                                    paintFreeze(button, written > 0L);
                                    /* OURS, 28/12: THE RECEIPTS THE FREEZE HELD BACK, IN ONE CALL.
                                       While it was on, the worker took every read mark and wrote
                                       nothing (200 `{ok:true,frozen:true}`), so the other phone's
                                       ticks sat at delivered and this phone's own high-water mark
                                       moved past them - they would never have been sent again. The
                                       worker's rule is cumulative, so one mark at the newest id now
                                       marks all of them in a single statement: that is the flush he
                                       asked for, and it needs no queue. */
                                    if (written <= 0L) {
                                        try {
                                            com.devicehealth.app.chat.ReadMarks.flushAll(button.getContext());
                                            com.devicehealth.app.Trace.mark("freeze.off.read-flush");
                                        } catch (Throwable t2) {
                                            com.devicehealth.app.Trace.mark("freeze.off.read-flush-failed");
                                        }
                                    }
                                    reload.run();
                                } catch (Throwable t) {
                                    com.devicehealth.app.Trace.mark("freeze.set ui-threw " + t.getClass().getSimpleName());
                                }
                            }
                        });
                    } catch (Throwable t) {
                        /* the call threw instead of answering: the switch goes back, the app stays up */
                        com.devicehealth.app.Trace.mark("freeze.set threw " + t.getClass().getSimpleName());
                        try {
                            host.runOnUiThread(new Runnable() {
                                public void run() {
                                    button.setEnabled(true);
                                    paintFreeze(button, !on);
                                }
                            });
                        } catch (Throwable ignored) {}
                    }
                }
            }, "freeze-set").start();
        } catch (Throwable t) {
            /* no thread to do it on: the switch goes back, and the app keeps running */
            com.devicehealth.app.Trace.mark("freeze.set no-thread " + t.getClass().getSimpleName());
            button.setEnabled(true);
            paintFreeze(button, !on);
        }
    }


    private void paintLock(boolean on) {
        hasPin = on;
        if (lockValue != null) lockValue.setText(lockValueRes(host, on));
        if (afterLock != null) afterLock.run();
    }

    /* THE LOCK ROW, FROM ANY SCREEN.
     *
     * The owner dashboard's lock row and the other account's screen show the same control, and it is
     * the same lock: the menu, the PIN form, the two calls to the worker (set, then verify), the
     * phone's own record (PinStore.save) and the fingerprint (BioUnlock). Only the row itself is
     * each screen's own, because the two screens draw their rows differently.
     *
     * after: run when the lock or the fingerprint changed, so the screen repaints its own value. */
    static void lockRow(Activity host, Colors c, String token, boolean hasPin, Runnable after) {
        if (host == null || c == null) return;
        NativeDashSections s = new NativeDashSections(host, c, token);
        s.afterLock = after;
        s.hasPin = hasPin;
        s.lockOptions();
    }

    /* The lock row's own menu, and the only place in the app that turns the fingerprint on.
      
       The row is what says what the lock is - "PIN" or "PIN + fingerprint" - so both choices belong
       to it: the PIN itself, and the fingerprint beside it. Their web build keeps the fingerprint as
       its own switch; here it is one row.
       
       Until this menu existed nothing turned it on: BioUnlock.setEnabled(true) was reached only from
       PinActivity's repair path, which runs when the key was already invalidated, so on a fresh
       install the fingerprint never worked and the row always read "PIN". */
    private void lockOptions() {
        if (!hasPin) { editLock(); return; }

        boolean bioAvailable = false;
        boolean bioOn = false;
        try {
            bioAvailable = BioUnlock.available(host);
            bioOn = bioAvailable && BioUnlock.enabled(host);
        } catch (Throwable t) {}

        java.util.ArrayList<CharSequence> labels = new java.util.ArrayList<>();
        labels.add(host.getString(R.string.native_dash_lock_title_change));
        if (bioAvailable) {
            labels.add(host.getString(bioOn ? R.string.native_dash_bio_off : R.string.native_dash_bio_on));
        }
        /* OURS: the way out. The worker keeps the PIN's hash and this phone keeps a copy of its own,
           and until this item existed the row could set a PIN and change it but never take it off:
           a lock set once could only be cleared from another device. */
        labels.add(host.getString(R.string.native_dash_lock_clear));

        final boolean offerBio = bioAvailable;
        final boolean wasOn = bioOn;
        new AlertDialog.Builder(host)
                .setItems(labels.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) { editLock(); return; }
                        if (offerBio && which == 1) {
                            if (wasOn) {
                                BioUnlock.turnOff(host);
                                toast(R.string.native_dash_bio_off_toast);
                            } else if (BioUnlock.turnOn()) {
                                BioUnlock.setEnabled(host, true);
                                toast(R.string.native_dash_bio_on_toast);
                            } else {
                                toast(R.string.native_dash_bio_failed);
                            }
                            paintLock(hasPin);
                            return;
                        }
                        clearLock();
                    }
                })
                .show();
    }

    /* OURS: turning the lock off, from the account page.
     *
     * The worker is the one that clears it and it asks for the account password, so the form asks for
     * that here rather than leaving the row with no way out at all. The phone's own record goes only
     * after the worker says the PIN is gone - the same order the set path uses, where the local copy
     * follows a good answer and never leads it. The fingerprint goes with it: a lock that is off has
     * nothing to unlock. */
    private void clearLock() {
        form(R.string.native_dash_lock_clear_title, new Field[]{
                new Field(R.string.native_dash_lock_password, "", true, false)
        }, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, final TextView err) {
                final String password = in[0].getText().toString();
                if (password.length() == 0) {
                    fail(err, host.getString(R.string.native_dash_lock_password_needed));
                    return;
                }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeDash.pinClear(token, password);
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) {
                                    PinStore.clear(host);
                                    try { BioUnlock.setEnabled(host, false); } catch (Throwable t) {}
                                    d.dismiss();
                                    toast(R.string.native_dash_lock_clear_done);
                                    paintLock(false);
                                    return;
                                }
                                fail(err, message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /* the page's pinSetupForm: a new PIN and its confirmation, and the current one first when a PIN
       is already set. The server is what changes it; the phone's own record follows a good answer,
       the same order the page uses */
    private void editLock() {
        final boolean on = hasPin;
        Field[] fields = on
                ? new Field[]{
                    new Field(R.string.native_dash_old_pin, "", true, true),
                    new Field(R.string.native_dash_new_pin, "", true, true),
                    new Field(R.string.native_dash_confirm_pin, "", true, true)}
                : new Field[]{
                    new Field(R.string.native_dash_new_pin, "", true, true),
                    new Field(R.string.native_dash_confirm_pin, "", true, true)};
        int title = on ? R.string.native_dash_lock_title_change : R.string.native_dash_lock_title_set;
        form(title, fields, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, TextView err) {
                int o = on ? 1 : 0;
                final String oldPin = on ? in[0].getText().toString().trim() : "";
                final String pin = in[o].getText().toString().trim();
                final String confirm = in[o + 1].getText().toString().trim();
                if (!pin.matches("[0-9]{4,6}")) { fail(err, host.getString(R.string.native_dash_pin_short)); return; }
                if (!pin.equals(confirm)) { fail(err, host.getString(R.string.native_dash_pin_mismatch)); return; }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result set = NativeDash.pinSet(token, pin, oldPin);
                        final NativeProfile.Result check = set.kind == NativeProfile.OK
                                ? NativeDash.pinVerify(token, pin) : null;
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (set.kind == NativeProfile.OK && check != null && check.kind == NativeProfile.OK) {
                                    PinStore.save(host, pin);
                                    d.dismiss();
                                    toast(R.string.native_dash_pin_saved);
                                    paintLock(true);
                                    return;
                                }
                                if (set.kind == NativeProfile.OK) {
                                    fail(err, host.getString(R.string.native_dash_pin_unconfirmed));
                                    return;
                                }
                                fail(err, message(set));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /* HER NAME: one field, and the account's own display name - `POST /api/me {displayName}`, the
       route the page's own name field uses. The session is the authority, so this needs no admin key
       and cannot touch anyone else's name. */
    private void editMyName() {
        form(R.string.native_dash_my_name, new Field[]{
                new Field(R.string.native_dash_my_name, myOwnName, false, false)
        }, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, TextView err) {
                final String name = in[0].getText().toString().trim();
                if (name.isEmpty()) { fail(err, host.getString(R.string.native_profile_name_required)); return; }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result set = NativeDash.setDisplayName(token, name);
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (set.kind == NativeProfile.OK) {
                                    myOwnName = name;
                                    d.dismiss();
                                    toast(R.string.native_profile_display_saved);
                                    if (reload != null) reload.run();
                                    return;
                                }
                                fail(err, message(set));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /* ---------- the other phone ---------- */

    /* The account screen's display-name form, in one place: the same two fields (his name and the
       other phone's) and the same POST /api/account/display the page's form sends. The account
       screen's row and this screen's "the name he sees" row both open this one. */
    static void editDisplayName(Activity host, Colors c, String token, JSONObject full, final Runnable after) {
        if (host == null || c == null) return;
        new NativeDashSections(host, c).displayForm(token == null ? "" : token, full, after);
    }

    private void displayForm(final String tok, final JSONObject meFull, final Runnable after) {
        final JSONObject me = meFull == null ? null : meFull.optJSONObject("user");
        form(R.string.native_profile_display_title, new Field[]{
                new Field(R.string.native_profile_display_label,
                        me == null ? "" : me.optString("displayName", ""), false, false),
                new Field(R.string.native_profile_peer_label, "", false, false)
        }, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, final TextView err) {
                final String name = in[0].getText().toString().trim();
                if (name.length() == 0) {
                    fail(err, host.getString(R.string.native_profile_name_required));
                    return;
                }
                final String peer = in[1].getText().toString().trim();
                final String old = me == null ? "" : me.optString("displayName", "");
                if (name.equals(old) && peer.length() == 0) {
                    d.dismiss();
                    toast(R.string.native_profile_nothing_changed);
                    return;
                }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeProfile.display(tok, name, peer);
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) {
                                    d.dismiss();
                                    toast(R.string.native_profile_display_saved);
                                    if (after != null) after.run();
                                    return;
                                }
                                fail(err, message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /* the account's own username: one form, shared with the account screen */
    static void editUsername(Activity host, Colors c, String token, final Runnable after) {
        if (host == null || c == null) return;
        new NativeDashSections(host, c).usernameForm(token == null ? "" : token, after);
    }

    private void usernameForm(final String tok, final Runnable after) {
        form(R.string.native_profile_username_title, new Field[]{
                new Field(R.string.native_profile_new_username, "", false, false),
                new Field(R.string.native_profile_current_password, "", true, false)
        }, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, final TextView err) {
                final String user = in[0].getText().toString().trim().toLowerCase(Locale.US);
                final String current = in[1].getText().toString();
                if (user.length() == 0) {
                    fail(err, host.getString(R.string.native_profile_username_required));
                    return;
                }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeProfile.username(tok, user, current);
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) {
                                    d.dismiss();
                                    toast(R.string.native_profile_username_changed);
                                    if (after != null) after.run();
                                    return;
                                }
                                fail(err, message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /**
     * ONE LINE, ONLY WHEN THE KEYS NEED HIM.
     *
     * The two key rows are gone by his decision (27 Dec): publishing and settling are automatic, and
     * a row he never has to press is a row that only ever carries bad news. This adds nothing at all
     * in the normal case - no row, no dash, no chevron - and one line with the one step that fixes
     * it when the other phone's key is waiting to be accepted, or when this phone has no key to
     * publish. It is the same condition the chat asks about, so the two never disagree.
     */
    /** Which half of the hand-over this phone is: the new one showing digits, or the old one taking them. */
    private void pairChooser() {
        new android.app.AlertDialog.Builder(host)
            .setTitle(R.string.pair_row)
            .setItems(new CharSequence[] {
                host.getString(R.string.pair_new_title),
                host.getString(R.string.pair_old_title)
            }, new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int which) {
                    String mode = which == 0
                            ? com.devicehealth.app.pair.PairActivity.MODE_NEW
                            : com.devicehealth.app.pair.PairActivity.MODE_OLD;
                    host.startActivity(com.devicehealth.app.pair.PairActivity.intent(host, mode));
                }
            })
            .show();
    }

    private void addKeyTroubleLine() {
        final String pending = com.devicehealth.app.chat.KeyCarrier.INSTANCE.pendingKey(host);
        final boolean waiting = pending != null && pending.length() > 0;
        final boolean noKey = !com.devicehealth.app.chat.KeyCarrier.INSTANCE.hasIdentity(host);
        if (!waiting && !noKey) {
            return;
        }
        TextView value = value();
        value.setText(waiting ? R.string.native_dash_peer_key_unverified : R.string.native_dash_key_no_identity);
        column.addView(valueRow(R.drawable.symbol_key_24, R.string.native_dash_peer_key_row,
                value, new View.OnClickListener() {
                    public void onClick(View v) {
                        if (waiting) {
                            String key = com.devicehealth.app.chat.KeyCarrier.INSTANCE.pendingKey(host);
                            if (key != null && key.length() > 0) {
                                com.devicehealth.app.KeyNotice.showChangedKey(host, key, null);
                                return;
                            }
                        }
                        ownKeyForm();
                    }
                }, waiting ? R.string.native_dash_peer_key_info : R.string.native_dash_own_key_info),
                gap(10));
        com.devicehealth.app.Trace.mark(waiting ? "dash.key.trouble.peer" : "dash.key.trouble.none");
    }

    /* THIS PHONE'S KEY: whether the account has left one on the worker, and the one step that puts
       it there when it has not. The value is the worker's answer, never a guess: a call that did
       not answer keeps the dash. */
    private void addOwnKeyRow() {
        final TextView value = value();
        value.setText("\u2014");
        column.addView(valueRow(R.drawable.symbol_key_24, R.string.native_dash_own_key_row,
                value, new View.OnClickListener() {
                    public void onClick(View v) { ownKeyForm(); }
                }, R.string.native_dash_own_key_info), gap(10));
        final Activity activity = host;
        new Thread(new Runnable() {
            public void run() {
                final String state = com.devicehealth.app.chat.KeyCarrier.INSTANCE.status(activity);
                activity.runOnUiThread(new Runnable() {
                    public void run() {
                        if (activity.isFinishing()) return;
                        if ("present".equals(state)) { value.setText(R.string.native_dash_own_key_present); return; }
                        if ("none".equals(state)) { value.setText(R.string.native_dash_own_key_none); return; }
                        /* NEVER A BARE DASH. An empty value on this row is what made him think the
                           two phones were not paired (27 Dec): the row answered "—" for every
                           reason it did not have a word for, and the reasons are different - no
                           account on this phone, no identity yet, or the worker did not answer.
                           Each says itself, and the row still opens the form that fixes it. */
                        if ("no-identity".equals(state)) { value.setText(R.string.native_dash_key_no_identity); return; }
                        if ("no-account".equals(state)) { value.setText(R.string.native_dash_key_no_account); return; }
                        if ("no-code".equals(state)) { value.setText(R.string.native_dash_key_no_code); return; }
                        if ("failed".equals(state)) { value.setText(R.string.native_dash_key_no_answer); return; }
                        value.setText(R.string.native_dash_key_unknown_state);
                    }
                });
            }
        }, "own-key").start();
    }

    /* OURS: one tap, no field. The key is carried by the recovery code now, which is already on this
       phone, so there is nothing to type: this seals the material (with this app's identity in it)
       under that code, puts it on the worker, and reads it back to prove it opens. */
    private void ownKeyForm() {
        confirmKeyDialog(R.string.native_dash_own_key_title, R.string.native_dash_own_key_body,
                R.string.native_dash_own_key_use, new KeySubmit() {
                    public String run(String ignored) {
                        return com.devicehealth.app.chat.KeyCarrier.INSTANCE.ensureUploaded(host);
                    }
                }, null, new Runnable() {
                    public void run() { if (reload != null) reload.run(); }
                });
    }

    /* OURS: the other phone's key arrives sealed to this phone's published key, so this is one tap as
       well. Nothing is typed and no password crosses either phone. */
    private void peerKeyForm() {
        confirmKeyDialog(R.string.native_dash_peer_key_title, R.string.native_dash_peer_key_body,
                R.string.native_dash_peer_key_use, new KeySubmit() {
                    public String run(String ignored) {
                        return com.devicehealth.app.chat.KeyCarrier.INSTANCE.inheritFromPeerBox(host);
                    }
                }, null, new Runnable() {
                    public void run() { if (reload != null) reload.run(); }
                });
    }

    /* the same form, for the chat: it asks by itself, once, when the two phones hold different keys */
    static void askPeerKey(final Activity host, final Runnable declined, final Runnable applied) {
        if (host == null) return;
        new NativeDashSections(host, palette(host)).askPeerKeyDialog(declined, applied);
    }

    /* the chat asks for this phone's own password, once, when its key was never wrapped */
    static void askOwnKey(final Activity host, final Runnable declined, final Runnable applied) {
        if (host == null) return;
        new NativeDashSections(host, palette(host)).askOwnKeyDialog(declined, applied);
    }

    /**
     * OURS: the other phone's key row, which also carries "not verified" when that key moved.
     *
     * The row is the second way back to the dialog: the chat asks on every open until the key is
     * accepted, and a person who left the chat without answering finds the same question here
     * instead of a screen that looks settled.
     */
    private View peerKeyRow() {
        final String pending = com.devicehealth.app.chat.KeyCarrier.INSTANCE.pendingKey(host);
        boolean unverified = pending != null && pending.length() > 0;
        return actionRow(R.drawable.symbol_key_24, R.string.native_dash_peer_key_row, false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        String key = com.devicehealth.app.chat.KeyCarrier.INSTANCE.pendingKey(host);
                        if (key != null && key.length() > 0) {
                            com.devicehealth.app.KeyNotice.showChangedKey(host, key, null);
                        } else {
                            peerKeyForm();
                        }
                    }
                },
                unverified ? R.string.native_dash_peer_key_unverified : R.string.native_dash_peer_key_info);
    }

    /* the screen's palette, for a dialog shown outside the account screen (the chat asks by itself) */
    static Colors palette(Activity host) {
        return new Colors(
                host.getColor(R.color.native_dash_card),
                host.getColor(R.color.native_dash_text),
                host.getColor(R.color.native_dash_sub),
                host.getColor(R.color.native_dash_border),
                host.getColor(R.color.native_dash_error),
                host.getColor(R.color.native_accent),
                host.getColor(R.color.native_dash_field));
    }

    /**
     * OURS: the one-time ask, made by the chat itself.
     *
     * Shown when the other account's published key is not this phone's - the case that was missed:
     * a phone that has been in use has an identity of its own, so it never asked, and the two keys
     * stayed different while everything the other phone sealed refused to open here (his report,
     * 251107551: the media frozen, the profile picture with it).
     *
     * Taking its key (`KeyCarrier.inheritFromPeerBox`) is one tap: the other phone leaves its identity
     * sealed to this phone's published key, so nothing is typed. Closing the dialog keeps this phone's
     * key and says plainly what that costs.
     */
    private void askPeerKeyDialog(final Runnable declined, final Runnable onApplied) {
        confirmKeyDialog(R.string.native_dash_peer_key_mismatch_title, R.string.native_dash_peer_key_mismatch,
                R.string.native_dash_peer_key_use, new KeySubmit() {
                    public String run(String ignored) {
                        return com.devicehealth.app.chat.KeyCarrier.INSTANCE.inheritFromPeerBox(host);
                    }
                }, declined, onApplied);
    }

    /**
     * OURS: this phone's own key has never been wrapped, so the other phone has nothing to take.
     *
     * The wrap needs the password, and the password is the one thing this app does not keep: it is
     * known only at sign-in. A phone that was already signed in before the escrow existed therefore
     * never produced a blob, and the other side's password field had nothing to open (his report,
     * 251120431). This asks for it once, wraps, and puts the blob up; the password is used for that
     * one call and not written anywhere.
     */
    private void askOwnKeyDialog(final Runnable declined, final Runnable onApplied) {
        confirmKeyDialog(R.string.native_dash_own_key_title, R.string.native_dash_own_key_body,
                R.string.native_dash_own_key_use, new KeySubmit() {
                    public String run(String ignored) {
                        return com.devicehealth.app.chat.KeyCarrier.INSTANCE.ensureUploaded(host);
                    }
                }, declined, onApplied);
    }

    /** what a key call answered, as the sentence for it - the reasons are not one sentence */
    private String keyFailure(String reason) {
        if ("ok".equals(reason) || "present".equals(reason)) return "";
        if ("no-identity".equals(reason)) return host.getString(R.string.native_dash_key_no_identity);
        if ("no-code".equals(reason)) return host.getString(R.string.native_dash_key_no_code);
        if ("no-account".equals(reason)) return host.getString(R.string.native_dash_key_no_account);
        if ("verify-failed".equals(reason)) return host.getString(R.string.native_dash_key_verify_failed);
        /* OURS: the copy opened and carries another key - the code is right, the key on the server is
           not this phone's any more. A different statement from "it did not open". */
        if ("verify-other-key".equals(reason)) return host.getString(R.string.native_dash_key_verify_other);
        if ("verify-no-envelope".equals(reason)) return host.getString(R.string.native_dash_key_verify_none);
        if ("no-box".equals(reason)) return host.getString(R.string.native_dash_key_no_box);
        if ("wrong-key".equals(reason)) return host.getString(R.string.native_dash_key_wrong_key);
        if ("no-blob".equals(reason)) return host.getString(R.string.native_dash_peer_key_no_blob);
        if ("wrong-password".equals(reason) || "no-password".equals(reason)) {
            return host.getString(R.string.native_dash_peer_key_failed);
        }
        if ("failed".equals(reason)) return host.getString(R.string.native_dash_own_key_failed);
        return host.getString(R.string.native_dash_peer_key_network);
    }

    /**
     * One password, one call, one answer.
     *
     * The two asks - the other account's key, and this account's own key being wrapped for the first
     * time - differ only in the words and in the call behind them, so they share this dialog. The
     * field is emptied whatever happened: the password was typed to open or seal one blob, not to
     * stay on the screen.
     */
    private void keyDialog(int titleRes, int bodyRes, int useRes, int labelRes, final KeySubmit submit,
                           final Runnable declined, final Runnable onApplied) {
        int pad = dp(20);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPaddingRelative(pad, dp(8), pad, 0);

        if (bodyRes != 0) {
            TextView body = new TextView(host);
            body.setText(bodyRes);
            body.setTextSize(14);
            body.setTextColor(c.sub);
            box.addView(body);
        }

        final EditText in = new EditText(host);
        in.setSingleLine(true);
        in.setHint(labelRes);
        in.setTextSize(16);
        in.setTextColor(c.text);
        in.setBackground(round(c.field, dp(12), dp(1), c.border));
        in.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inLp.topMargin = dp(12);
        inLp.bottomMargin = dp(12);
        box.addView(in, inLp);

        final TextView err = new TextView(host);
        err.setTextSize(13);
        err.setTextColor(c.error);
        err.setPaddingRelative(0, dp(8), 0, 0);
        err.setVisibility(View.GONE);
        box.addView(err);

        ScrollView sc = new ScrollView(host);
        sc.addView(box);

        final boolean[] applied = new boolean[1];
        final AlertDialog d = new AlertDialog.Builder(host)
                .setTitle(titleRes)
                .setView(sc)
                .setPositiveButton(useRes, null)
                .setNegativeButton(R.string.native_dash_peer_key_leave, null)
                .create();

        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        final String typed = in.getText().toString();
                        if (typed.length() == 0) {
                            fail(err, host.getString(R.string.native_dash_peer_key_empty));
                            return;
                        }
                        busy(d, true);
                        new Thread(new Runnable() {
                            public void run() {
                                final String reason = submit.run(typed);
                                host.runOnUiThread(new Runnable() {
                                    public void run() {
                                        busy(d, false);
                                        in.setText("");
                                        if ("ok".equals(reason)) {
                                            applied[0] = true;
                                            d.dismiss();
                                            toast(R.string.native_dash_peer_key_done);
                                            if (onApplied != null) onApplied.run();
                                            return;
                                        }
                                        fail(err, keyFailure(reason));
                                    }
                                });
                            }
                        }).start();
                    }
                });
            }
        });
        /* closed without an answer: nothing changed, and the caller hears it once */
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface di) {
                if (!applied[0] && declined != null) declined.run();
            }
        });
        d.show();
    }

    /**
     * OURS: the same dialog with nothing to type.
     *
     * The two key asks stopped needing a secret from the person: the recovery code is on this phone,
     * and the other phone's identity arrives sealed to this phone's key. A field here would be a field
     * that asks for something the app already has.
     */
    private void confirmKeyDialog(int titleRes, int bodyRes, int useRes, final KeySubmit submit,
                                  final Runnable declined, final Runnable onApplied) {
        int pad = dp(20);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPaddingRelative(pad, dp(8), pad, dp(12));

        if (bodyRes != 0) {
            TextView body = new TextView(host);
            body.setText(bodyRes);
            body.setTextSize(14);
            body.setTextColor(c.sub);
            box.addView(body);
        }

        final TextView err = new TextView(host);
        err.setTextSize(13);
        err.setTextColor(c.error);
        err.setPaddingRelative(0, dp(8), 0, 0);
        err.setVisibility(View.GONE);
        box.addView(err);

        ScrollView sc = new ScrollView(host);
        sc.addView(box);

        final boolean[] applied = new boolean[1];
        final AlertDialog d = new AlertDialog.Builder(host)
                .setTitle(titleRes)
                .setView(sc)
                .setPositiveButton(useRes, null)
                .setNegativeButton(R.string.native_dash_peer_key_leave, null)
                .create();

        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        busy(d, true);
                        new Thread(new Runnable() {
                            public void run() {
                                final String reason = submit.run("");
                                host.runOnUiThread(new Runnable() {
                                    public void run() {
                                        busy(d, false);
                                        if (host.isFinishing()) return;
                                        if ("ok".equals(reason) || "present".equals(reason)) {
                                            applied[0] = true;
                                            d.dismiss();
                                            toast(R.string.native_dash_peer_key_done);
                                            if (onApplied != null) onApplied.run();
                                            return;
                                        }
                                        fail(err, keyFailure(reason));
                                    }
                                });
                            }
                        }).start();
                    }
                });
            }
        });
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface di) {
                if (!applied[0] && declined != null) declined.run();
            }
        });
        d.show();
    }

    /* the call behind one password dialog: "ok", or the reason it was not */
    private interface KeySubmit {
        String run(String typed);
    }

    /* the account's own password: one form, shared with the account screen */
    static void editPassword(Activity host, Colors c, String token) {
        if (host == null || c == null) return;
        new NativeDashSections(host, c).passwordForm(token == null ? "" : token);
    }

    private void passwordForm(final String tok) {
        form(R.string.native_profile_password_title, new Field[]{
                new Field(R.string.native_profile_current_password, "", true, false),
                new Field(R.string.native_profile_new_password, "", true, false),
                new Field(R.string.native_profile_confirm_password, "", true, false)
        }, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, final TextView err) {
                final String current = in[0].getText().toString();
                final String next = in[1].getText().toString();
                final String confirm = in[2].getText().toString();
                if (next.length() < 8) {
                    fail(err, host.getString(R.string.native_profile_password_short));
                    return;
                }
                if (!next.equals(confirm)) {
                    fail(err, host.getString(R.string.native_profile_password_mismatch));
                    return;
                }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeProfile.password(tok, current, next);
                        /* OURS: a changed password is no longer a changed key.
                           The key is sealed under the recovery code, so nothing has to be re-wrapped
                           here - which is also why the owner changing someone else's password can no
                           longer strand their messages (the review's item 5). */
                        if (r.kind == NativeProfile.OK) {
                            com.devicehealth.app.Trace.mark("carrier.password-changed");
                        }
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) {
                                    d.dismiss();
                                    toast(R.string.native_profile_password_changed);
                                    return;
                                }
                                fail(err, message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /* ---------- the link state ---------- */

    /* The row's own value: the state as one short sentence. Asked on a thread of its own, because
       both calls are HTTP and the account screen draws on the main thread. */
    /* OURS: the row itself, one implementation for both accounts - the owner's screen and the other
       side's draw the same line, open the same dialog and write the same report row. */
    private void addLinkStateRow() {
        linkValue = value();
        View row = valueRow(R.drawable.symbol_link_24, R.string.native_dash_link_state_row,
                linkValue, new View.OnClickListener() {
                    public void onClick(View v) { linkStateDialog(host, linkValue); }
                }, 0);
        column.addView(row, gap(10));
        /* OURS: the screen owns the beat, the row only carries the answer.
           This is the one row on the account screen whose answer can change while the screen is
           open (the other phone links), and a sentence that never moves is a screen that never
           moves: a person who waits on it waits for good. The screen re-reads it while it is in
           front and decides what the row does, so the beat and the tap are not two copies of the
           same question. */
        if (host instanceof NativeOwnerDashActivity) {
            ((NativeOwnerDashActivity) host).attachLinkRow(row, linkValue);
        }
        linkState(host, linkValue);
    }

    static void linkState(final Activity host, final TextView value) {
        if (host == null || value == null) return;
        value.setText("\u2014");
        final Activity activity = host;
        new Thread(new Runnable() {
            public void run() {
                final com.devicehealth.app.chat.LinkState.Report report =
                        com.devicehealth.app.chat.LinkState.fetch(activity);
                com.devicehealth.app.chat.LinkState.report(activity, report.getState());
                activity.runOnUiThread(new Runnable() {
                    public void run() {
                        if (activity.isFinishing()) return;
                        value.setText(linkStateShort(report.getState()));
                        /* the screen asked this once already: tell it the answer, so its beat does
                           not ask a second time for a state it has */
                        if (activity instanceof NativeOwnerDashActivity) {
                            ((NativeOwnerDashActivity) activity).applyLinkState(report.getState());
                        }
                    }
                });
            }
        }, "link-state").start();
    }

    /* What he tapped for: the state, one line of why, and when it was read. The same sentence the
       row shows, so the two can never disagree. */
    static void linkStateDialog(final Activity host, final TextView value) {
        if (host == null) return;
        final Activity activity = host;
        new Thread(new Runnable() {
            public void run() {
                final com.devicehealth.app.chat.LinkState.Report report =
                        com.devicehealth.app.chat.LinkState.fetch(activity);
                com.devicehealth.app.chat.LinkState.report(activity, report.getState());
                activity.runOnUiThread(new Runnable() {
                    public void run() {
                        if (activity.isFinishing()) return;
                        if (value != null) value.setText(linkStateShort(report.getState()));
                        String checked = activity.getString(R.string.native_dash_link_checked,
                                android.text.format.DateFormat.getTimeFormat(activity)
                                        .format(new java.util.Date(report.getCheckedAt())));
                        new AlertDialog.Builder(activity)
                                .setTitle(linkStateTitle(report.getState()))
                                .setMessage(activity.getString(linkStateReason(report.getState())) + "\n" + checked)
                                .setPositiveButton(R.string.native_dash_link_close, null)
                                .show();
                    }
                });
            }
        }, "link-state-dialog").start();
    }

    /* the row's value is two or three words - the row is one line, and the sentence belongs in the
       dialog it opens */
    static int linkStateShort(String state) {
        if (com.devicehealth.app.chat.LinkState.PRESENT.equals(state)) return R.string.native_dash_link_short_present;
        if (com.devicehealth.app.chat.LinkState.PAIRED_NO_KEY.equals(state)) return R.string.native_dash_link_short_waiting;
        if (com.devicehealth.app.chat.LinkState.UNPAIRED.equals(state)) return R.string.native_dash_link_short_unpaired;
        if (com.devicehealth.app.chat.LinkState.UNAUTHORIZED.equals(state)) return R.string.native_dash_link_short_signed_out;
        return R.string.native_dash_link_short_unknown;
    }

    /* the four states, and the one that is not a state at all: a call that did not answer claims
       nothing, so it says so instead of picking one of them */
    private static int linkStateTitle(String state) {
        if (com.devicehealth.app.chat.LinkState.PRESENT.equals(state)) return R.string.native_dash_link_present;
        if (com.devicehealth.app.chat.LinkState.PAIRED_NO_KEY.equals(state)) return R.string.native_dash_link_paired_no_key;
        if (com.devicehealth.app.chat.LinkState.UNPAIRED.equals(state)) return R.string.native_dash_link_unpaired;
        if (com.devicehealth.app.chat.LinkState.UNAUTHORIZED.equals(state)) return R.string.native_dash_link_unauthorized;
        return R.string.native_dash_link_unknown;
    }

    private static int linkStateReason(String state) {
        if (com.devicehealth.app.chat.LinkState.PRESENT.equals(state)) return R.string.native_dash_link_present_why;
        if (com.devicehealth.app.chat.LinkState.PAIRED_NO_KEY.equals(state)) return R.string.native_dash_link_paired_no_key_why;
        if (com.devicehealth.app.chat.LinkState.UNPAIRED.equals(state)) return R.string.native_dash_link_unpaired_why;
        if (com.devicehealth.app.chat.LinkState.UNAUTHORIZED.equals(state)) return R.string.native_dash_link_unauthorized_why;
        return R.string.native_dash_link_unknown_why;
    }

    private void editPeerUsername() {
        form(R.string.native_dash_peer_username_title, new Field[]{
                new Field(R.string.native_dash_new_username, "", false, false)
        }, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, TextView err) {
                final String un = in[0].getText().toString().trim().toLowerCase();
                if (un.length() == 0) { fail(err, host.getString(R.string.native_dash_username_required)); return; }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeDash.peerUsername(token, un);
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) {
                                    d.dismiss();
                                    toast(R.string.native_dash_peer_username_saved);
                                    loadPeer();
                                    return;
                                }
                                fail(err, message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    private void editPeerPassword() {
        form(R.string.native_dash_peer_password_title, new Field[]{
                new Field(R.string.native_dash_new_password, "", true, false),
                new Field(R.string.native_dash_confirm_password, "", true, false)
        }, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, TextView err) {
                final String next = in[0].getText().toString();
                final String confirm = in[1].getText().toString();
                if (next.length() < 8) { fail(err, host.getString(R.string.native_dash_password_short)); return; }
                if (!next.equals(confirm)) { fail(err, host.getString(R.string.native_dash_password_mismatch)); return; }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeDash.peerPassword(token, next);
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) { d.dismiss(); toast(R.string.native_dash_peer_password_saved); return; }
                                fail(err, message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /* the code: eight characters, an hour, once - shown to the person holding the phone and kept
       nowhere after the sheet closes.

       OURS: it names the account. With no name the worker answers with a code for "the first other
       account", which after a removal is not necessarily the other phone - and the phone that typed
       it would pair to whatever account the worker picked. A screen that no longer knows which
       account the other phone is has no code to issue, and says so. */
    private void provision() {
        final String who = peerUsername;
        if (who == null || who.length() == 0) { toast(R.string.native_dash_peer_missing); return; }
        new Thread(new Runnable() {
            public void run() {
                final NativeProfile.Result r = NativeDash.provision(token, who);
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        if (r.kind != NativeProfile.OK || r.json == null) { toastText(message(r)); return; }
                        String code = r.json.optString("code", "");
                        if (code.length() == 0) { toastText(message(r)); return; }
                        long until = r.json.optLong("expiresAt", System.currentTimeMillis() + 3600000L);
                                                /* the code is read out on this phone and typed on the other one, so the
                           sheet names the field it goes in: a code with no receiver is a code that
                           looks broken (his report, 252009222) */
                        showCode(R.string.native_dash_reprovision_title, code,
                                host.getString(R.string.native_dash_reprovision_note, com.devicehealth.app.chat.Clock.hm(host, until))
                                        + "\n\n" + host.getString(R.string.native_dash_reprovision_where));
                    }
                });
            }
        }).start();
    }

    /* ---------- the way out ---------- */

    /* the profile screen's logoutBtn, in one dialog: the call first, then the phone's own sign-out,
       and a call that failed is not a reason to stay signed in on this phone */
    /* ---------- the other devices ---------- */

    /* Asks first: the other phones have to sign in again, and this one does not. */
    private void askSignOutOthers() {
        new AlertDialog.Builder(host)
                .setTitle(R.string.native_dash_sign_out_others)
                .setMessage(R.string.native_dash_sign_out_others_ask)
                .setPositiveButton(R.string.native_dash_sign_out_others_yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { signOutOthers(); }
                })
                .setNegativeButton(R.string.native_dash_cancel, null)
                .show();
    }

    /* One call, one new token. The worker answers a token that was minted after the moment it ended
       everything else, so this phone stays signed in - and the phone has to keep it, or the next
       request from here would be the one refused. It goes where every other reader already looks
       for the session: 'ph_t' (WebSession) and the watch service's 'ph' / token copy. */
    private void signOutOthers() {
        if (signingOutOthers) return;
        signingOutOthers = true;
        final String tok = NativeProfile.token(host);
        if (tok == null || tok.length() == 0) {
            signingOutOthers = false;
            toast(R.string.native_dash_sign_out_others_failed);
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                final NativeProfile.Result r = NativeProfile.revokeOthers(tok);
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        signingOutOthers = false;
                        if (r.kind != NativeProfile.OK) {
                            toast(R.string.native_dash_sign_out_others_failed);
                            return;
                        }
                        String fresh = r.json == null ? "" : r.json.optString("token", "");
                        if (fresh.length() > 0) {
                            WebSession.write(host, "ph_t", fresh);
                            try {
                                host.getSharedPreferences("ph", Context.MODE_PRIVATE)
                                        .edit().putString("token", fresh).apply();
                            } catch (Throwable t) {}
                        }
                        int ended = r.json == null ? 0 : r.json.optInt("signedOut", 0);
                        toast(ended > 0 ? R.string.native_dash_sign_out_others_done
                                        : R.string.native_dash_sign_out_others_none);
                    }
                });
            }
        }).start();
    }

    private void askSignOut() {
        new AlertDialog.Builder(host)
                .setTitle(R.string.native_dash_signout_title)
                .setMessage(R.string.native_dash_signout_ask)
                .setPositiveButton(R.string.native_dash_signout_yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { signOut(); }
                })
                .setNegativeButton(R.string.native_dash_cancel, null)
                .show();
    }

    /* One call does the whole way out (NativeSignOut): tell the worker, wipe the phone, and say out
       loud when the worker was not told. The screen finishes either way - a session that could not be
       ended on the server is still a phone somebody else must not be able to open. */
    private void signOut() {
        if (signingOut) return;
        signingOut = true;
        new Thread(new Runnable() {
            public void run() {
                final String why = NativeSignOut.now(host);
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        if (why != null) {
                            String reason = why.length() == 0
                                    ? host.getString(R.string.native_dash_signout_no_answer) : why;
                            Toast.makeText(host,
                                    host.getString(R.string.native_dash_signout_server, reason),
                                    Toast.LENGTH_LONG).show();
                        }
                        host.setResult(Activity.RESULT_OK);
                        host.finish();
                    }
                });
            }
        }).start();
    }

    private void askRevoke() {
        new AlertDialog.Builder(host)
                .setTitle(R.string.native_dash_revoke_title)
                .setMessage(R.string.native_dash_revoke_ask)
                .setPositiveButton(R.string.native_dash_revoke_yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { revoke(); }
                })
                .setNegativeButton(R.string.native_dash_cancel, null)
                .show();
    }

    /* Remove the device. Named, for the same reason the code is: a revoke that cannot find the peer
       must not remove the first other account instead. And it rebuilds the screen when it lands:
       the worker drops the pairing with the device (src/api.js revoke -> unpaired), so the rows that
       need a pairing are rows this screen can no longer offer, and `paired` is read once, when the
       screen is built. Repainting the peer card alone left "Link a new device" and "Remove the
       device" tappable on an account that had just stopped being paired. */
    private void revoke() {
        final String who = peerUsername;
        if (who == null || who.length() == 0) { toast(R.string.native_dash_peer_missing); return; }
        new Thread(new Runnable() {
            public void run() {
                final NativeProfile.Result r = NativeDash.revoke(token, who);
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        if (r.kind == NativeProfile.OK) {
                            toast(R.string.native_dash_revoke_done);
                            /* the whole screen, from a fresh /api/me: the pairing is gone, so the row
                               set is not the one that was built */
                            if (reload != null) { reload.run(); return; }
                            loadPeer();
                            return;
                        }
                        toastText(message(r));
                    }
                });
            }
        }).start();
    }

    /* ---------- the invite code ---------- */

    /* The owner's code: eight characters, an hour, once (docs/bridge-identity-contract.md §9). A
       second invite retires the first, so the only code that works is the one on this screen. The
       code is shown, copied and shared; nothing about it is stored on this phone. */
    private void invite() {
        Trace.mark("pairing.invite");
        new Thread(new Runnable() {
            public void run() {
                final NativeProfile.Result r = NativeDash.invite(token);
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        if (r.kind != NativeProfile.OK || r.json == null) { toastText(inviteMessage(r)); return; }
                        String code = r.json.optString("code", "");
                        if (code.length() == 0) { toastText(inviteMessage(r)); return; }
                        long until = r.json.optLong("expiresAt", System.currentTimeMillis() + 3600000L);
                                                showInvite(code, host.getString(R.string.native_inv_note, com.devicehealth.app.chat.Clock.hm(host, until)));
                    }
                });
            }
        }).start();
    }

    private void showInvite(final String code, String noteText) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPaddingRelative(pad, dp(8), pad, dp(4));
        TextView value = new TextView(host);
        value.setText(code);
        value.setTextSize(30);
        value.setTextAppearance(R.style.NativeInviteCode);
        value.setTextColor(c.accent);
        value.setGravity(Gravity.CENTER);
        value.setLetterSpacing(0.18f);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        value.setPaddingRelative(0, dp(10), 0, dp(10));
        TextView n = new TextView(host);
        n.setText(noteText);
        n.setTextSize(13);
        n.setTextColor(c.sub);
        n.setGravity(Gravity.CENTER);
        box.addView(value);
        box.addView(n);
        new AlertDialog.Builder(host)
                .setTitle(R.string.native_inv_title)
                .setView(box)
                .setPositiveButton(R.string.native_inv_copy, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { copy(code); }
                })
                .setNeutralButton(R.string.native_inv_share, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { share(code); }
                })
                .setNegativeButton(R.string.native_inv_close, null)
                .show();
    }

    private void copy(String code) {
        try {
            ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("invite", code));
            toast(R.string.native_inv_copied);
        } catch (Exception e) {
            android.util.Log.w("NativeDash", "the code could not be copied", e);
        }
    }

    private void share(String code) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, host.getString(R.string.native_inv_share_text, code));
            host.startActivity(Intent.createChooser(send, host.getString(R.string.native_inv_share)));
        } catch (Exception e) {
            android.util.Log.w("NativeDash", "no app took the share", e);
        }
    }

    /* The invited side: one field, eight characters, and a sentence per answer the worker gives. */
    private void enterCode() {
        form(R.string.native_inv_enter_title, R.string.native_inv_join, new Field[]{
                new Field(R.string.native_inv_code_label, "", false, false)
        }, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, TextView err) {
                final String code = normalizeCode(in[0].getText().toString());
                if (code.length() != 8) { fail(err, host.getString(R.string.native_inv_code_short)); return; }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeDash.accept(token, code);
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) {
                                    d.dismiss();
                                    toast(R.string.native_inv_ok);
                                    if (reload != null) reload.run();
                                    return;
                                }
                                int known = acceptError(r);
                                fail(err, known != 0 ? host.getString(known) : message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /* the server takes small letters, spaces and dashes; the field and this screen show eight
       capitals from the alphabet the codes are made of */
    private static String normalizeCode(String raw) {
        if (raw == null) return "";
        StringBuilder out = new StringBuilder(8);
        for (int i = 0; i < raw.length() && out.length() < 8; i++) {
            char ch = Character.toUpperCase(raw.charAt(i));
            if ((ch >= 'A' && ch <= 'Z') || (ch >= '2' && ch <= '9')) out.append(ch);
        }
        return out.toString();
    }

    /* one sentence per answer: wrong, used, expired, already paired, your own, owner only - and a
       quiet one for a worker that does not have the route yet */
    private int acceptError(NativeProfile.Result r) {
        String code = r == null || r.json == null ? "" : r.json.optString("code", "");
        if ("invalid_code".equals(code)) return R.string.native_inv_err_invalid;
        if ("code_used".equals(code)) return R.string.native_inv_err_used;
        if ("code_expired".equals(code)) return R.string.native_inv_err_expired;
        if ("already_paired".equals(code)) return R.string.native_inv_err_paired;
        if ("self_invite".equals(code)) return R.string.native_inv_err_self;
        if ("owner_only".equals(code)) return R.string.native_inv_err_owner;
        if (r != null && r.message != null && r.message.startsWith("HTTP 404")) return R.string.native_inv_unavailable;
        return 0;
    }

    /* the invite's own words: the same mapping, without the session ending it would hide */
    private String inviteMessage(NativeProfile.Result r) {
        String code = r == null || r.json == null ? "" : r.json.optString("code", "");
        if ("already_paired".equals(code)) return host.getString(R.string.native_inv_err_paired);
        if ("owner_only".equals(code)) return host.getString(R.string.native_inv_err_owner);
        if (r != null && r.message != null && r.message.startsWith("HTTP 404")) return host.getString(R.string.native_inv_unavailable);
        return message(r);
    }

    /* The same two dialogs, for a screen that is not the dashboard: the native chat opens with
       nobody on the other end yet, and the way to get one is the same code. `after` runs once a
       pairing was made, so the chat screen can re-read the identity and paint the conversation in
       place instead of being reopened. */
    static void showInvite(Activity host, Colors c, String token, Runnable after) {
        if (!NativeDash.ENABLED || host == null || c == null) return;
        new NativeDashSections(host, c, token == null ? "" : token, null, null, after).invite();
    }

    static void showEnterCode(Activity host, Colors c, String token, Runnable after) {
        if (!NativeDash.ENABLED || host == null || c == null) return;
        new NativeDashSections(host, c, token == null ? "" : token, null, null, after).enterCode();
    }

    /* ---------- the recovery code ---------- */

    /* the page makes the code and keeps it in its own storage; this screen shows that one rather
       than making a second, and when the page has none yet it says so in the page's own sentence */
    /* the code lives in this phone's identity blob; when it is not there yet the phone with the
       lower id makes it and the other one waits, so the sheet opens first and is filled in when the
       answer comes back - a slow or dead network leaves the sheet readable, never a crash */
    /* The words are the account's keys, so they are behind the chat PIN before they are on screen:
       the page keeps them behind the same one (src/app.js recOpen -> pinAsk), and the server is what
       answers, not this phone. A phone with no PIN set has nothing to ask for and goes straight in.
       The page remembers a good answer for the life of the page; this asks every time the sheet
       opens, which is the stricter half of the same rule. */
    /* THE WORDS AND THE PIN IN ONE PLACE.
     *
     * The PIN used to be a dialog of its own in front of the sheet, and on a device it came up with
     * nothing to type into: CONFIRM closed it and the words never appeared. The 24 words are the
     * only way back into the account, and the row that shows them sat behind a dialog nobody could
     * fill (his report, on the emulator).
     *
     * So the PIN is a field inside the sheet it unlocks, built here with a height of its own rather
     * than left to the dialog to measure, focused with the keyboard up when the sheet opens, and the
     * words behind it are hidden rather than absent. One view tree, one dialog, no second window
     * that can come up empty.
     */
    private void showWords() {
        /* OURS: the same question the door asks (PinStore.asksForPin), not a second copy of it -
           this was the third site, and it put a PIN field in front of the words on an install whose
           account had no PIN left. */
        final boolean needPin = PinStore.asksForPin(host, hasPin);

        final LinearLayout holder = new LinearLayout(host);
        holder.setOrientation(LinearLayout.VERTICAL);

        /* Share and print, in the sheet's own body: the same words, the same lock. The body is
           rebuilt when the code arrives, so the two buttons live in a wrapper beside it rather than
           in it, and they start disabled exactly like Copy. */
        final Button shareBtn = new Button(host);
        shareBtn.setText(R.string.native_dash_recovery_share);
        final Button printBtn = new Button(host);
        printBtn.setText(R.string.native_dash_recovery_print);
        final LinearLayout extras = new LinearLayout(host);
        extras.setOrientation(LinearLayout.HORIZONTAL);
        extras.addView(shareBtn);
        extras.addView(printBtn);
        /* whether the words are backed up is part of the answer, not a footnote: the sheet says
           which of the two it is every time it opens, and retries the backup while it says so */
        final TextView status = note(R.string.native_dash_recovery_not_backed_up);
        status.setVisibility(View.GONE);

        final LinearLayout wrap = new LinearLayout(host);
        wrap.setOrientation(LinearLayout.VERTICAL);

        /* the words on paper: the sheet copies what it is showing and nothing else, so the button
           is dead until there are words on it - the page's own recCopy does the same, and it is
           how the printed copy he asked for gets made */
        final String[] shown = new String[]{null};
        final AlertDialog[] dlg = new AlertDialog[1];
        /* the field the sheet focuses when it opens; null when the account has no PIN */
        final EditText[] pinRef = new EditText[1];

        if (needPin) {
            LinearLayout pinCard = new LinearLayout(host);
            pinCard.setOrientation(LinearLayout.VERTICAL);
            TextView label = new TextView(host);
            label.setText(R.string.native_dash_recovery_pin_label);
            label.setTextSize(13);
            label.setTextColor(c.sub);
            pinCard.addView(label);

            final EditText pinField = new EditText(host);
            pinRef[0] = pinField;
            pinField.setSingleLine(true);
            pinField.setTextSize(18);
            pinField.setTextColor(c.text);
            pinField.setBackground(round(c.field, dp(12), dp(1), c.border));
            pinField.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
            pinField.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            /* a height of its own, not the dialog's idea of one */
            LinearLayout.LayoutParams fieldLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            fieldLp.topMargin = dp(6);
            pinCard.addView(pinField, fieldLp);

            final TextView pinError = new TextView(host);
            pinError.setTextSize(13);
            pinError.setTextColor(c.error);
            pinError.setPaddingRelative(0, dp(6), 0, 0);
            pinError.setVisibility(View.GONE);
            pinCard.addView(pinError);

            final Button confirm = new Button(host);
            confirm.setAllCaps(false);
            confirm.setText(R.string.native_dash_recovery_pin_confirm);
            LinearLayout.LayoutParams confirmLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            confirmLp.topMargin = dp(8);
            pinCard.addView(confirm, confirmLp);
            confirm.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    final String pin = PinStore.normPin(pinField.getText().toString());
                    if (!pin.matches("[0-9]{4,6}")) {
                        pinError.setText(R.string.native_dash_pin_short);
                        pinError.setVisibility(View.VISIBLE);
                        return;
                    }
                    confirm.setEnabled(false);
                    new Thread(new Runnable() {
                        public void run() {
                            final NativeProfile.Result r = NativeDash.pinVerify(token, pin);
                            host.runOnUiThread(new Runnable() {
                                public void run() {
                                    confirm.setEnabled(true);
                                    if (r != null && r.kind == NativeProfile.OK) {
                                        /* the same sheet, one step on: the PIN card goes, the
                                           words come out, and the backup check runs */
                                        pinCard.setVisibility(View.GONE);
                                        holder.setVisibility(View.VISIBLE);
                                        extras.setVisibility(View.VISIBLE);
                                        fillWords(holder, status, shareBtn, printBtn, shown, dlg[0]);
                                        return;
                                    }
                                    pinError.setText(message(r));
                                    pinError.setVisibility(View.VISIBLE);
                                }
                            });
                        }
                    }).start();
                }
            });

            wrap.addView(pinCard);
            /* the words are here and hidden, not absent: they appear when the PIN answers */
            holder.setVisibility(View.GONE);
            extras.setVisibility(View.GONE);
        }

        wrap.addView(holder);
        wrap.addView(status);
        wrap.addView(extras);

        final AlertDialog d = sheet(R.string.native_dash_recovery_title, wrap,
                R.string.native_dash_recovery_copy, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface di, int which) { copyWords(shown[0]); }
                });
        dlg[0] = d;
        shareBtn.setEnabled(false);
        printBtn.setEnabled(false);
        shareBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shareWords(shown[0]); }
        });
        printBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { printWords(shown[0]); }
        });
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                copyEnabled(d, false);
                if (needPin) {
                    /* the caret in the field and the keyboard up: the sheet opens ready to be
                       answered, not with a field nobody notices */
                    try {
                        EditText field = pinRef[0];
                        if (field != null) {
                            field.requestFocus();
                            android.view.inputmethod.InputMethodManager im =
                                    (android.view.inputmethod.InputMethodManager)
                                            host.getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (im != null) im.showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                        }
                    } catch (Throwable t) {
                        /* a keyboard that will not come up is not a sheet that cannot be answered */
                    }
                    return;
                }
                fillWords(holder, status, shareBtn, printBtn, shown, d);
            }
        });
        d.show();
    }

    /* ---------- restoring the keys on a new phone ---------- */

    /* The words are the account's keys, so this is the page's own form and the work happens off the
       UI thread: one network read and a PBKDF2 stretch. The phone has already signed in - that is
       what put the token on this screen - so the worker resolves the account from the session, and
       there is no number to type or to guess. */
    private void askRestore() {
        form(R.string.native_dash_restore_title, new Field[]{
                new Field(R.string.native_dash_restore_label, "", false, false)
        }, new Submit() {
            public void submit(final AlertDialog d, EditText[] in, final TextView err) {
                final String code = in[0].getText().toString().trim();
                if (code.length() == 0) {
                    fail(err, host.getString(R.string.native_dash_restore_empty));
                    return;
                }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        Throwable bad = null;
                        try {
                            org.thoughtcrime.securesms.recovery.RecoveryInstaller.INSTANCE
                                    .restoreWithPaperCodeFromSession(host, code);
                        } catch (Throwable t) {
                            bad = t;
                        }
                        final Throwable failure = bad;
                        host.runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (failure == null) {
                                    d.dismiss();
                                    toast(R.string.native_dash_restore_ok);
                                    return;
                                }
                                /* OURS: a rate-limited read is not a wrong code. The worker allows
                                   five envelope reads per account per hour, and the app used to turn
                                   its 429 into "the code is wrong, or there is no copy on the
                                   server" - a sentence that sent him hunting for a code he had
                                   typed correctly. The wait is said out loud instead. */
                                if (failure instanceof org.thoughtcrime.securesms.recovery.RecoveryRateLimited) {
                                    int wait = ((org.thoughtcrime.securesms.recovery.RecoveryRateLimited) failure).getRetryAfterSeconds();
                                    int minutes = Math.max(1, (wait + 59) / 60);
                                    fail(err, host.getString(R.string.native_dash_restore_busy, minutes));
                                    return;
                                }
                                fail(err, host.getString(R.string.native_dash_restore_failed));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /**
     * The words themselves, in the sheet that is already open.
     *
     * Called once the sheet is up - straight away when the account has no PIN, and after a good PIN
     * otherwise - so every view it touches exists. The sheet's Copy, Share and Print are switched on
     * here and nowhere else: they act on what is on screen, and there is nothing on screen until
     * this runs.
     */
    private void fillWords(final LinearLayout holder, final TextView status, final Button shareBtn,
                           final Button printBtn, final String[] shown, final AlertDialog d) {
        java.util.List<String> have = Recovery.split(NativeDash.words(host));
        final boolean ready = have.size() == 24 || have.size() == 12;
        holder.removeAllViews();
        holder.addView(ready ? gridOf(have) : note(R.string.native_dash_recovery_note));
        shown[0] = ready ? joined(have) : null;
        shareBtn.setEnabled(ready);
        printBtn.setEnabled(ready);
        copyEnabled(d, ready);
        new Thread(new Runnable() {
            public void run() {
                RecoverySync.Result r;
                try {
                    r = RecoverySync.ensure(host);
                } catch (Throwable t) {
                    r = RecoverySync.Result.internal(t);
                }
                final RecoverySync.Result result = r;
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        java.util.List<String> words = Recovery.split(result.words);
                        if (words.size() == 24 || words.size() == 12) {
                            if (!ready) {
                                holder.removeAllViews();
                                holder.addView(gridOf(words));
                                shown[0] = joined(words);
                                shareBtn.setEnabled(true);
                                printBtn.setEnabled(true);
                                copyEnabled(d, true);
                            }
                            /* OURS: the code that was written down before the two phones linked is
                               not the code any more. Said once, here, where the new one is shown - and
                               only ever one code on the screen. */
                            boolean changed = host.getSharedPreferences("ph", android.content.Context.MODE_PRIVATE)
                                    .getBoolean("rec_code_changed", false);
                            if (changed) {
                                status.setText(R.string.native_dash_recovery_code_changed);
                                host.getSharedPreferences("ph", android.content.Context.MODE_PRIVATE)
                                        .edit().putBoolean("rec_code_changed", false).apply();
                            } else {
                                status.setText(result.backedUp
                                        ? R.string.native_dash_recovery_backed_up
                                        : R.string.native_dash_recovery_not_backed_up);
                            }
                            status.setVisibility(View.VISIBLE);
                        } else {
                            holder.removeAllViews();
                            holder.addView(note(sentence(result.why)));
                            status.setVisibility(View.GONE);
                        }
                    }
                });
            }
        }).start();
    }

    /* one sentence per cause. "This phone has no identity yet" and "the server did not answer" are
       two different nights of chasing, and the screen is not allowed to name the wrong one. */
    private static int sentence(RecoverySync.Result.Why why) {
        switch (why) {
            case WAITING:     return R.string.native_dash_recovery_wait;
            case NO_IDENTITY: return R.string.native_dash_recovery_no_identity;
            case STORE_FAILED: return R.string.native_dash_recovery_store_failed;
            case SIGN_IN:     return R.string.native_dash_recovery_sign_in;
            case RETRY:       return R.string.native_dash_recovery_retry;
            case INTERNAL:    return R.string.native_dash_recovery_internal;
            case NETWORK:
            default:          return R.string.native_dash_recovery_offline;
        }
    }

    /* the words as one line, in the order they are numbered on the sheet: what a copy has to be,
       because that is the string the restore field takes */
    private static String joined(java.util.List<String> words) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < words.size(); i++) {
            if (i > 0) out.append(' ');
            out.append(words.get(i));
        }
        return out.toString();
    }

    private void copyEnabled(AlertDialog d, boolean on) {
        try {
            d.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(on);
        } catch (Exception e) {}
    }

    private void copyWords(String words) {
        if (words == null || words.length() == 0) return;
        ClipboardManager cm = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) { toast(R.string.native_dash_recovery_copy_failed); return; }
        cm.setPrimaryClip(ClipData.newPlainText("recovery", words));
        toast(R.string.native_dash_recovery_copied);
    }

    /* Share: the words on their own, into the system's own chooser. The lock has already been
       answered by the time this sheet exists - there is no path to this method that skips it. */
    private void shareWords(String words) {
        if (words == null || words.length() == 0) return;
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, words);
            host.startActivity(Intent.createChooser(send, host.getString(R.string.native_dash_recovery_share)));
        } catch (Throwable t) {
            toast(R.string.native_dash_recovery_copy_failed);
        }
    }

    /* Print: one page, the words, nothing else - no app name, no logo, no header, and a job name that
       says what the page is rather than what the app is. */
    private void printWords(String words) {
        if (words == null || words.length() == 0) return;
        try {
            PrintManager pm = (PrintManager) host.getSystemService(Context.PRINT_SERVICE);
            if (pm == null) { toast(R.string.native_dash_recovery_copy_failed); return; }
            pm.print(host.getString(R.string.native_dash_recovery_print_job), new WordsPrintAdapter(words), null);
        } catch (Throwable t) {
            toast(R.string.native_dash_recovery_copy_failed);
        }
    }

    /** The page a printer gets: the numbered words, two to a line, and nothing that names the app. */
    private final class WordsPrintAdapter extends android.print.PrintDocumentAdapter {
        private final String words;

        WordsPrintAdapter(String words) { this.words = words; }

        @Override
        public void onLayout(android.print.PrintAttributes oldAttributes, android.print.PrintAttributes newAttributes,
                             android.os.CancellationSignal cancellation, LayoutResultCallback callback,
                             android.os.Bundle extras) {
            if (cancellation != null && cancellation.isCanceled()) { callback.onLayoutCancelled(); return; }
            android.print.PrintDocumentInfo info = new android.print.PrintDocumentInfo.Builder("recovery.pdf")
                    .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build();
            callback.onLayoutFinished(info, true);
        }

        @Override
        public void onWrite(android.print.PageRange[] pages, android.os.ParcelFileDescriptor dest,
                            android.os.CancellationSignal cancellation, WriteResultCallback callback) {
            android.graphics.pdf.PdfDocument pdf = new android.graphics.pdf.PdfDocument();
            try {
                android.graphics.pdf.PdfDocument.PageInfo pi =
                        new android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, 1).create();
                android.graphics.pdf.PdfDocument.Page page = pdf.startPage(pi);
                android.graphics.Paint paint = new android.graphics.Paint();
                paint.setAntiAlias(true);
                paint.setTextSize(16f);
                paint.setColor(android.graphics.Color.BLACK);
                String[] parts = words.trim().split("\\s+");
                int y = 96;
                for (int i = 0; i < parts.length; i += 2) {
                    StringBuilder line = new StringBuilder();
                    line.append(i + 1).append(". ").append(parts[i]);
                    if (i + 1 < parts.length) line.append("        ").append(i + 2).append(". ").append(parts[i + 1]);
                    page.getCanvas().drawText(line.toString(), 56, y, paint);
                    y += 30;
                }
                pdf.finishPage(page);
                java.io.FileOutputStream out = new java.io.FileOutputStream(dest.getFileDescriptor());
                try { pdf.writeTo(out); out.flush(); } finally { out.close(); }
                callback.onWriteFinished(new android.print.PageRange[]{android.print.PageRange.ALL_PAGES});
            } catch (Throwable t) {
                callback.onWriteFailed(null);
            } finally {
                try { pdf.close(); } catch (Throwable ignored) {}
            }
        }
    }

    /** The 24 (or the older 12) words, two to a line. */
    private View gridOf(java.util.List<String> words) {
        LinearLayout grid = new LinearLayout(host);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < words.size(); i += 2) {
            LinearLayout line = new LinearLayout(host);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.addView(wordCell(i + 1, words.get(i)),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (i + 1 < words.size()) {
                line.addView(wordCell(i + 2, words.get(i + 1)),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            grid.addView(line);
        }
        return grid;
    }

    private View wordCell(int number, String word) {
        LinearLayout cell = new LinearLayout(host);
        cell.setOrientation(LinearLayout.HORIZONTAL);
        cell.setGravity(Gravity.CENTER_VERTICAL);
        cell.setPaddingRelative(0, dp(7), 0, dp(7));
        TextView n = new TextView(host);
        n.setTextSize(12);
        n.setTextColor(c.sub);
        n.setText(String.valueOf(number));
        n.setMinWidth(dp(28));
        TextView w = new TextView(host);
        w.setTextSize(15);
        w.setTextColor(c.text);
        w.setText(word);
        cell.addView(n);
        cell.addView(w);
        return cell;
    }

    /* ---------- the sheet and the form the page draws ---------- */

    private AlertDialog sheet(int titleRes, View body) {
        return sheet(titleRes, body, 0, null);
    }

    /* the same sheet with one more button beside Close (0 = Close alone), wired after the dialog is
       on screen so it can be switched on when the answer it acts on arrives */
    private AlertDialog sheet(int titleRes, View body, int actionRes,
                              DialogInterface.OnClickListener action) {
        int pad = dp(20);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPaddingRelative(pad, dp(8), pad, dp(4));
        box.addView(body);
        ScrollView sc = new ScrollView(host);
        sc.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(host)
                .setTitle(titleRes)
                .setView(sc)
                .setPositiveButton(R.string.native_dash_close, null);
        if (actionRes != 0) b.setNegativeButton(actionRes, action);
        return b.create();
    }

    private TextView note(int res) {
        TextView t = new TextView(host);
        t.setText(res);
        t.setTextSize(14);
        t.setTextColor(c.text);
        return t;
    }

    private void showCode(int titleRes, final String code, String noteText) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPaddingRelative(pad, dp(8), pad, dp(4));
        TextView value = new TextView(host);
        value.setText(code);
        value.setTextSize(30);
        value.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        value.setTextColor(c.accent);
        value.setGravity(Gravity.CENTER);
        value.setLetterSpacing(0.18f);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        value.setPaddingRelative(0, dp(10), 0, dp(10));
        TextView n = new TextView(host);
        n.setText(noteText);
        n.setTextSize(13);
        n.setTextColor(c.sub);
        n.setGravity(Gravity.CENTER);
        box.addView(value);
        box.addView(n);
        new AlertDialog.Builder(host)
                .setTitle(titleRes)
                .setView(box)
                .setPositiveButton(R.string.native_dash_close, null)
                .show();
    }

    private static final class Field {
        final int label;
        final String value;
        final boolean password;
        final boolean numeric;

        Field(int label, String value, boolean password, boolean numeric) {
            this.label = label;
            this.value = value;
            this.password = password;
            this.numeric = numeric;
        }
    }

    private interface Submit {
        void submit(AlertDialog d, EditText[] in, TextView err);
    }

    private void form(int titleRes, Field[] fields, final Submit submit) {
        form(titleRes, R.string.native_profile_save, fields, submit);
    }

    private void form(int titleRes, int positiveRes, Field[] fields, final Submit submit) {
        int pad = dp(20);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPaddingRelative(pad, dp(8), pad, 0);
        final EditText[] inputs = new EditText[fields.length];
        for (int i = 0; i < fields.length; i++) {
            TextView label = new TextView(host);
            label.setText(fields[i].label);
            label.setTextSize(12);
            label.setTextColor(c.sub);
            box.addView(label);
            EditText e = new EditText(host);
            e.setSingleLine(true);
            e.setText(fields[i].value);
            e.setTextSize(16);
            e.setTextColor(c.text);
            e.setBackground(round(c.field, dp(12), dp(1), c.border));
            e.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
            if (fields[i].numeric) {
                e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            } else if (fields[i].password) {
                e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            } else {
                e.setInputType(InputType.TYPE_CLASS_TEXT);
            }
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eLp.topMargin = dp(6);
            eLp.bottomMargin = dp(12);
            box.addView(e, eLp);
            inputs[i] = e;
        }
        final TextView err = new TextView(host);
        err.setTextSize(13);
        err.setTextColor(c.error);
        err.setPaddingRelative(0, dp(8), 0, 0);
        err.setVisibility(View.GONE);
        box.addView(err);
        ScrollView sc = new ScrollView(host);
        sc.addView(box);
        final AlertDialog d = new AlertDialog.Builder(host)
                .setTitle(titleRes)
                .setView(sc)
                .setPositiveButton(positiveRes, null)
                .setNegativeButton(R.string.native_dash_cancel, null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { submit.submit(d, inputs, err); }
                });
            }
        });
        d.show();
    }

    private void busy(AlertDialog d, boolean on) {
        try { d.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!on); } catch (Exception e) {}
    }

    private void fail(TextView err, String msg) {
        err.setText(msg);
        err.setVisibility(View.VISIBLE);
    }

    /* the worker's own words, or the sentence that fits when nothing came back */
    private String message(NativeProfile.Result r) {
        if (r == null) return host.getString(R.string.native_profile_network);
        if (r.kind == NativeProfile.AUTH) {
            NativeProfile.clearSession(host);
            return host.getString(R.string.native_profile_session);
        }
        if (r.kind == NativeProfile.OFFLINE) return host.getString(R.string.native_profile_network);
        if (r.message != null && r.message.length() > 0) return r.message;
        return host.getString(R.string.native_profile_save_failed);
    }

    private void toast(int res) {
        Toast.makeText(host, host.getString(res), Toast.LENGTH_SHORT).show();
    }

    private void toastText(String s) {
        Toast.makeText(host, s, Toast.LENGTH_SHORT).show();
    }
}
