package com.devicehealth.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import org.signal.core.models.recipients.RecipientId;
import org.signal.core.ui.util.ExpirationUtil;
import org.thoughtcrime.securesms.recipients.ui.disappearingmessages.RecipientDisappearingMessagesActivity;

import com.devicehealth.app.chat.ChatPeer;
import com.devicehealth.app.chat.PeerName;

/**
 * The other account's profile, opened by the owner.
 *
 * Rows and sizes follow their contact-profile screen; the icon set and colours are theirs. The three
 * rows we add (edit username, edit password, show the current password) are the owner's controls over
 * the other account and use the same row shape as everything else.
 *
 * OURS: the "Disappearing messages" row used to be a label with the word "Off" beside it and no
 * listener at all - a tap that nothing answered. It now opens their own timer screen for this
 * conversation and shows the timer the conversation holds.
 */
public class NativePeerProfileActivity extends Activity {

    private static final int DP_GUTTER = 16;
    private static final int DP_ROW_VERTICAL = 16;
    private static final int DP_ICON = 24;
    private static final int DP_AVATAR = 96;
    private static final float DIVIDER_PAD = 16.25f;
    private static final float DIVIDER_H = 1.5f;

    private int surface, surface2, surfaceVariant, onSurface, onSurfaceVariant;

    private String displayName = "";
    private String username = "";
    private String password = "";
    private boolean revealed = false;
    private boolean muted = false;
    private String peerId = "";
    private String safetyNumber = "";
    private TextView passwordValue;
    private TextView disappearingValue;
    private TextView lockValue;
    /* the account's lock, as the worker last answered it; null means "the phone's record decides" */
    private Boolean accountHasPin;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Recents.on(this);
        readPalette();
        setContentView(build());
        load();
    }

    /* the timer row is the one row whose value changes on another screen: coming back from their
       timer screen, it has to read the timer the conversation now holds */
    @Override protected void onResume() {
        super.onResume();
        Recents.show(this);
        if (disappearingValue != null) disappearingValue.setText(disappearingLabel());
        refreshLock();
    }

    private void readPalette() {
        surface = col(R.color.signal_colorSurface);
        surface2 = col(R.color.signal_colorSurface2);
        surfaceVariant = col(R.color.signal_colorSurfaceVariant);
        onSurface = col(R.color.signal_colorOnSurface);
        onSurfaceVariant = col(R.color.signal_colorOnSurfaceVariant);
    }

    private int col(int id) { return getResources().getColor(id, getTheme()); }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(surface);
        root.addView(toolbar());

        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        body.addView(avatarBlock());
        body.addView(buttonRow());
        body.addView(divider());

        body.addView(disappearingRow());
        body.addView(textRow(R.drawable.symbol_color_24, getString(R.string.native_cc_title), null, new View.OnClickListener() {
            @Override public void onClick(View v) { NativeChatColors.show(NativePeerProfileActivity.this); }
        }));
        body.addView(textRow(R.drawable.symbol_bell_24, getString(R.string.native_peer_sounds), getString(R.string.native_peer_on), null));
        body.addView(textRow(R.drawable.symbol_safety_number_24, getString(R.string.native_peer_safety), safetyNumber, new View.OnClickListener() {
            @Override public void onClick(View v) { showSafety(); }
        }));
        /* the two rows he asked to sit together: the name this account is shown by, and the lock */
        body.addView(nameRow());
        body.addView(lockRow());

        body.addView(divider());
        body.addView(textRow(R.drawable.symbol_at_24, getString(R.string.native_peer_username), username, new View.OnClickListener() {
            @Override public void onClick(View v) { editUsername(); }
        }));
        body.addView(textRow(R.drawable.symbol_person_24, getString(R.string.native_peer_change_password), null, new View.OnClickListener() {
            @Override public void onClick(View v) { editPassword(); }
        }));
        body.addView(passwordRow());

        body.addView(divider());
        body.addView(sectionHeader(getString(R.string.native_peer_shared_media)));
        body.addView(footer(getString(R.string.native_peer_shared_media_empty)));

        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private View toolbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(dp(DP_GUTTER), 0, dp(DP_GUTTER), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.symbol_arrow_start_24);
        back.setColorFilter(onSurface);
        back.setContentDescription(getString(R.string.native_peer_back));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(DP_ICON), dp(DP_ICON)));
        return bar;
    }

    private View avatarBlock() {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setGravity(Gravity.CENTER_HORIZONTAL);
        block.setPaddingRelative(0, dp(8), 0, dp(16));

        FrameLayout frame = new FrameLayout(this);
        ImageView av = new ImageView(this);
        av.setImageResource(R.drawable.ic_avatar_abstract_01);
        av.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(av, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        block.addView(frame, new LinearLayout.LayoutParams(dp(DP_AVATAR), dp(DP_AVATAR)));

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        nameRow.setPaddingRelative(0, dp(12), 0, 0);
        TextView name = new TextView(this);
        name.setText(displayName);
        name.setTextColor(onSurface);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        nameRow.addView(name);
        /* OURS: no chevron here. The block shows the connected account - avatar, name - and it is
           not a button: a trailing arrow promised a screen behind it that nothing opens. The name
           itself is changed from the "Change the name" row below, which is the control that acts. */
        block.addView(nameRow);
        return block;
    }

    /** Their two small buttons: Mute and Search. Calls and video are not part of this app. */
    private View buttonRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        row.setPaddingRelative(dp(DP_GUTTER), 0, dp(DP_GUTTER), dp(16));
        row.addView(smallButton(R.drawable.symbol_bell_slash_24,
                getString(muted ? R.string.native_peer_unmute : R.string.native_peer_mute),
                new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMute(); }
        }));
        View gap = new View(this);
        row.addView(gap, new LinearLayout.LayoutParams(dp(12), 1));
        row.addView(smallButton(R.drawable.symbol_search_24, getString(R.string.native_peer_search), new View.OnClickListener() {
            @Override public void onClick(View v) { toast(getString(R.string.native_peer_search_in_chat)); }
        }));
        return row;
    }

    private View smallButton(int iconRes, String label, View.OnClickListener onClick) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPaddingRelative(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(surface2);
        pill.setCornerRadius(dp(20));
        b.setBackground(pill);
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(onSurface);
        b.addView(ic, new LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(onSurface);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = dp(8);
        b.addView(t, tp);
        b.setOnClickListener(onClick);
        return b;
    }

    /*
     * OURS: the disappearing-messages row.
     *
     * Their timer screen is the one that decides the value (RecipientDisappearingMessagesActivity,
     * which writes the recipient's expire timer); this row only opens it and reads the answer back.
     * A tap with no listener here was a row that showed "Off" and did nothing.
     */
    private View disappearingRow() {
        disappearingValue = new TextView(this);
        disappearingValue.setTextColor(onSurfaceVariant);
        disappearingValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        disappearingValue.setText(disappearingLabel());

        View row = textRow(R.drawable.symbol_timer_24,
                getString(R.string.native_peer_disappearing),
                null,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { openDisappearingMessages(); }
                });
        if (row instanceof LinearLayout) ((LinearLayout) row).addView(disappearingValue);
        return row;
    }

    /** The conversation's timer, in their own words ("Off", "1 hour", "1 day"). */
    private String disappearingLabel() {
        try {
            return ExpirationUtil.getExpirationAbbreviatedDisplayValue(this, ChatPeer.expireSeconds());
        } catch (Throwable t) {
            android.util.Log.w("NativePeerProfile", "Could not read the conversation's timer", t);
            return getString(R.string.native_peer_off);
        }
    }

    private void openDisappearingMessages() {
        try {
            RecipientId peer = ChatPeer.recipientId();
            if (peer == null) {
                toast(getString(R.string.native_peer_none));
                return;
            }
            startActivity(RecipientDisappearingMessagesActivity.forRecipient(this, peer));
        } catch (Throwable t) {
            /* a screen that will not open has to say so, in the log and on the screen */
            android.util.Log.e("NativePeerProfile", "the disappearing-messages screen did not start", t);
            toast(getString(R.string.native_peer_none));
        }
    }

    /*
     * OURS: the lock, on this screen too.
     *
     * The owner's account screen has this row; he asked for the same entry here, on the other
     * account's screen, and not a second lock. Everything behind the tap is NativeDashSections
     * .lockRow - the menu, the PIN form, the two calls to the worker, the phone's record and the
     * fingerprint - so turning the fingerprint on here turns it on there. This screen adds the row
     * and the value.
     *
     * The value comes from the account when the worker can answer (GET api/me -> hasPin, the same
     * flag the dashboard reads) and from the phone's own record when it cannot, which is the order
     * the lock itself uses.
     */
    /*
     * OURS: the name this account is shown by.
     *
     * The account's name is the worker's - POST /api/manage/peer {displayName} - but the chat header
     * and every other label read the recipient's profile name on this phone, which PeerName keeps.
     * So a save here does both: the account is renamed, and the name is remembered and written onto
     * the conversation's recipient, so the header changes with it instead of on the next open.
     *
     * The row it replaces was the same control labelled "Nickname", which read as a local alias for
     * the chat rather than the name of the account.
     */
    private View nameRow() {
        return textRow(R.drawable.symbol_edit_24, getString(R.string.native_peer_change_name), displayName,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { editName(); }
                });
    }

    private View lockRow() {
        lockValue = new TextView(this);
        lockValue.setTextColor(onSurfaceVariant);
        lockValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        paintLockRow();

        View row = textRow(R.drawable.symbol_lock_24, getString(R.string.native_dash_lock_row), null,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { openLock(); }
                });
        if (row instanceof LinearLayout) ((LinearLayout) row).addView(lockValue);
        return row;
    }

    private boolean lockOn() {
        if (accountHasPin != null) return accountHasPin.booleanValue();
        return PinStore.has(this);
    }

    private void paintLockRow() {
        if (lockValue == null) return;
        lockValue.setText(NativeDashSections.lockValueRes(this, lockOn()));
    }

    /* one question to the worker, off the main thread; a phone with no answer keeps its own record */
    private void refreshLock() {
        if (!PinServer.hasSession(this)) { accountHasPin = null; paintLockRow(); return; }
        new Thread(new Runnable() {
            public void run() {
                final Boolean on = PinServer.hasPinOnAccount(NativePeerProfileActivity.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        accountHasPin = on;
                        paintLockRow();
                    }
                });
            }
        }, "peer-lock-state").start();
    }

    private void openLock() {
        final boolean on = lockOn();
        NativeAccount.withToken(this, new NativeAccount.TokenCallback() {
            @Override public void onToken(String token) {
                if (token == null || token.length() < 10) {
                    toast(getString(R.string.native_profile_session));
                    return;
                }
                final String t = token;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        NativeDashSections.lockRow(NativePeerProfileActivity.this, lockColors(), t, on,
                                new Runnable() {
                                    @Override public void run() { paintLockRow(); }
                                });
                    }
                });
            }
        });
    }

    /* the lock form's palette: the dashboard's own colours, so the same form looks the same
       whichever screen opened it */
    private NativeDashSections.Colors lockColors() {
        return new NativeDashSections.Colors(
                col(R.color.native_dash_card), col(R.color.native_dash_text), col(R.color.native_dash_sub),
                col(R.color.native_dash_border), col(R.color.native_dash_error),
                col(R.color.native_accent), col(R.color.native_dash_field));
    }

    private View textRow(int iconRes, String text, String value, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(DP_GUTTER), dp(DP_ROW_VERTICAL), dp(DP_GUTTER), dp(DP_ROW_VERTICAL));
        /* the ripple only on a row that answers a tap: a press that lights up and does nothing is
           the same lie as a chevron on a row with no screen behind it */
        if (onClick != null) row.setBackground(ripple());

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(onSurface);
        row.addView(icon, new LinearLayout.LayoutParams(dp(DP_ICON), dp(DP_ICON)));

        View gap = new View(this);
        row.addView(gap, new LinearLayout.LayoutParams(dp(DP_ICON), 1));

        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(onSurface);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (value != null && !value.isEmpty()) {
            TextView v = new TextView(this);
            v.setText(value);
            v.setTextColor(onSurfaceVariant);
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            row.addView(v);
        }
        if (onClick != null) row.setOnClickListener(onClick);
        return row;
    }

    /** The current password, stars by default, with their show/hide control next to it. */
    private View passwordRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(DP_GUTTER), dp(DP_ROW_VERTICAL), dp(DP_GUTTER), dp(DP_ROW_VERTICAL));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.symbol_visible_24);
        icon.setColorFilter(onSurface);
        row.addView(icon, new LinearLayout.LayoutParams(dp(DP_ICON), dp(DP_ICON)));

        View gap = new View(this);
        row.addView(gap, new LinearLayout.LayoutParams(dp(DP_ICON), 1));

        TextView label = new TextView(this);
        label.setText(R.string.native_peer_show_password);
        label.setTextColor(onSurface);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        passwordValue = new TextView(this);
        passwordValue.setTextColor(onSurfaceVariant);
        passwordValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        paintPassword();
        row.addView(passwordValue);

        TextView toggle = new TextView(this);
        toggle.setText(revealed ? R.string.native_peer_hide : R.string.native_peer_show);
        toggle.setTextColor(col(R.color.signal_colorPrimary));
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        toggle.setPaddingRelative(dp(12), dp(8), 0, dp(8));
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                revealed = !revealed;
                ((TextView) v).setText(revealed ? R.string.native_peer_hide : R.string.native_peer_show);
                paintPassword();
            }
        });
        row.addView(toggle);
        return row;
    }

    private void paintPassword() {
        if (passwordValue == null) return;
        if (password == null || password.isEmpty()) {
            passwordValue.setText("");
            return;
        }
        if (revealed) {
            passwordValue.setText(password);
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < password.length(); i++) sb.append('\u2022');
            passwordValue.setText(sb.toString());
        }
    }

    private View sectionHeader(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(onSurfaceVariant);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPaddingRelative(dp(DP_GUTTER), dp(12), dp(DP_GUTTER), dp(8));
        return t;
    }

    private View footer(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(onSurfaceVariant);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPaddingRelative(dp(DP_GUTTER), 0, dp(DP_GUTTER), dp(24));
        return t;
    }

    private View divider() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPaddingRelative(0, dp(DIVIDER_PAD), 0, dp(DIVIDER_PAD));
        View line = new View(this);
        line.setBackgroundColor(surfaceVariant);
        wrap.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(DIVIDER_H))));
        return wrap;
    }

    private Drawable ripple() {
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return getResources().getDrawable(tv.resourceId, getTheme());
    }

    private void load() {
        NativePeerProfile.load(this, new NativePeerProfile.PeerCallback() {
            @Override public void done(JSONObject peer, String error) {
                if (error != null) { toast(error); return; }
                if (peer == null) { toast(getString(R.string.native_peer_none)); return; }
                displayName = peer.optString("displayName", "");
                username = peer.optString("username", "");
                password = peer.optString("password", "");
                peerId = String.valueOf(peer.opt("id"));
                safetyNumber = deriveSafetyNumber();
                revealed = false;
                setContentView(build());
                readMute();
            }
        });
    }


    /**
     * The safety number: sixty digits in twelve groups of five, derived from the other account's id
     * and username. It is stable for the same account and changes when the username does.
     */
    private String deriveSafetyNumber() {
        String seed = peerId + ":" + username;
        StringBuilder digits = new StringBuilder();
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] out = md.digest(seed.getBytes("UTF-8"));
            for (byte b : out) {
                int v = b & 0xFF;
                digits.append((char) ('0' + (v % 10)));
                digits.append((char) ('0' + ((v / 10) % 10)));
                if (digits.length() >= 60) break;
            }
        } catch (Exception e) {
            return "";
        }
        String sixty = digits.substring(0, 60);
        StringBuilder pretty = new StringBuilder();
        for (int i = 0; i < 60; i += 5) {
            if (i > 0) pretty.append(' ');
            pretty.append(sixty, i, i + 5);
        }
        return pretty.toString();
    }

    private void showSafety() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.native_peer_safety)
            .setMessage(safetyNumber)
            .setPositiveButton(android.R.string.ok, null)
            .show();
    }

    /**
     * The mute, read from the phone instead of from a hidden WebView.
     *
     * It is one value with two readers: the app's copy of the page's key (WebSession, which the page
     * reads back through the bridge) and the flag the notifications check before they post
     * (WatchService reads ph/muted). Both are written together, so a mute set here is a mute that
     * actually stops the notification.
     */
    private void readMute() {
        boolean on = "1".equals(WebSession.read(this, "ph_mute"))
                || getSharedPreferences("ph", MODE_PRIVATE).getBoolean("muted", false);
        if (on != muted) {
            muted = on;
            setContentView(build());
        }
    }

    private void toggleMute() {
        final boolean next = !muted;
        muted = next;
        WebSession.write(this, "ph_mute", next ? "1" : "0");
        try { getSharedPreferences("ph", MODE_PRIVATE).edit().putBoolean("muted", next).apply(); } catch (Exception e) {}
        setContentView(build());
    }

    private void editName() {
        prompt(R.string.native_peer_change_name, displayName, false, new OnText() {
            @Override public void run(String v) {
                final String name = v.trim();
                if (name.isEmpty()) { toast(getString(R.string.native_peer_write_name)); return; }
                NativePeerProfile.setNickname(NativePeerProfileActivity.this, name, save(name));
            }
        });
    }

    private void editUsername() {
        prompt(R.string.native_peer_username, username, false, new OnText() {
            @Override public void run(String v) {
                NativePeerProfile.setUsername(NativePeerProfileActivity.this, v.trim(), save());
            }
        });
    }

    private void editPassword() {
        prompt(R.string.native_peer_new_password, "", true, new OnText() {
            @Override public void run(String v) {
                NativePeerProfile.setPassword(NativePeerProfileActivity.this, v, save());
            }
        });
    }

    private interface OnText { void run(String value); }

    private void prompt(int titleRes, String initial, boolean secret, final OnText cb) {
        final EditText input = new EditText(this);
        input.setText(initial);
        input.setSingleLine(true);
        if (secret) input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
            .setTitle(titleRes)
            .setView(input)
            .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { cb.run(input.getText().toString()); }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private NativePeerProfile.PeerCallback save() {
        return save(null);
    }

    /* `newName` is the name the account was just given: the worker holds it now, and this writes it
       where the chat header reads it, so the header and this screen cannot disagree */
    private NativePeerProfile.PeerCallback save(final String newName) {
        return new NativePeerProfile.PeerCallback() {
            @Override public void done(JSONObject peer, String error) {
                if (error != null) { toast(error); return; }
                if (peer != null) {
                    displayName = peer.optString("displayName", displayName);
                    username = peer.optString("username", username);
                    password = peer.optString("password", password);
                }
                if (newName != null) {
                    PeerName.rename(NativePeerProfileActivity.this, newName);
                    displayName = newName;
                }
                revealed = false;
                setContentView(build());
                toast(getString(R.string.native_peer_saved));
            }
        };
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    @Override protected void onPause() {
        super.onPause();
        Recents.hide(this);
    }
}
