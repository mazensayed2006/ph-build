package com.devicehealth.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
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

import com.devicehealth.app.passkey.PasskeyCallback;
import com.devicehealth.app.passkey.PasskeyFailure;
import com.devicehealth.app.passkey.PasskeyOutcome;
import com.devicehealth.app.passkey.PasskeyText;
import com.devicehealth.app.passkey.Passkeys;

import org.json.JSONObject;

/**
 * Native account screen: a faithful framework-views transfer of their profile screen
 * (EditProfileScreen) with About, Badges and the QR/link row removed, plus one extra row for
 * changing our own password.
 *
 * Every size and colour comes from their own components; NATIVE-ACCOUNT.md names the source of each
 * number. The font is the device default.
 *
 * Retired: the page's account block opens NativeProfileActivity now, and nothing else reaches this.
 * It stays in the tree for one case - a page deployed before that screen existed still asks for it
 * through NativeAccount.ENABLED and MainActivity's openNativeAccount() bridge. Its passkey row has
 * moved to NativeProfileActivity; this copy is left as it was.
 */
public class NativeAccountActivity extends Activity {

    private static final int DP_GUTTER = 16;
    private static final int DP_ROW_VERTICAL = 16;
    private static final int DP_ICON = 24;
    private static final int DP_AVATAR = 80;
    private static final float DIVIDER_PAD = 16.25f;
    private static final float DIVIDER_H = 1.5f;

    private int surface, surface2, surfaceVariant, onSurface, onSurfaceVariant;

    /** null until the worker has told us; true = owner, false = the other side. */
    private Boolean owner = null;

    public static void startIfEnabled(Activity from) {
        if (NativeAccount.ENABLED) {
            from.startActivity(new Intent(from, NativeAccountActivity.class));
            try { from.overridePendingTransition(0, 0); } catch (Throwable t) {}
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Recents.on(this);
        /* OPAQUE_WINDOW: a native screen covers the page completely - a solid window
           background, so the WebView behind it can never show through a transition */
        try {
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    getResources().getColor(R.color.bg, getTheme())));
        } catch (Throwable t) {}
        readPalette();
        setContentView(build());
        NativeAccount.checkRole(this, new NativeAccount.RoleCallback() {
            @Override public void onRole(boolean isOwner, boolean known) {
                if (!known) return;
                Boolean next = isOwner ? Boolean.TRUE : Boolean.FALSE;
                if (next.equals(owner)) return;
                owner = next;
                setContentView(build());
            }
        });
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
        body.addView(nameRow());
        body.addView(footer(R.string.native_account_profile_footer, 8, 16));
        body.addView(divider());
        // The other side sees the username but cannot change it, and has no password row at all:
        // only the owner can change either, and the worker enforces that as well.
        body.addView(textRow(R.drawable.symbol_at_24, getString(R.string.native_account_username),
                Boolean.FALSE.equals(owner) ? null : new View.OnClickListener() {
                    @Override public void onClick(View v) { editUsername(); }
                }));
        if (Boolean.TRUE.equals(owner)) {
            body.addView(textRow(R.drawable.symbol_person_24, getString(R.string.native_account_change_password), new View.OnClickListener() {
                @Override public void onClick(View v) { changePassword(); }
            }));
        }
        /* OURS: the passkey row. Both accounts can add one - it is the account's own credential and
           not an owner setting - and it is left out on a device that cannot run a ceremony at all,
           rather than shown as a row that can only fail. */
        if (Passkeys.isSupported(this)) {
            body.addView(textRow(R.drawable.symbol_key_24, getString(R.string.passkey_set_up), new View.OnClickListener() {
                @Override public void onClick(View v) { setUpPasskey(); }
            }));
        }
        body.addView(footer(R.string.native_account_username_footer, 0, 24));

        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private View toolbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(DP_GUTTER), 0, dp(DP_GUTTER), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.symbol_arrow_start_24);
        back.setColorFilter(onSurface);
        back.setContentDescription(getString(R.string.native_account_back));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(DP_ICON), dp(DP_ICON)));

        TextView title = new TextView(this);
        title.setText(R.string.native_account_title);
        title.setTextColor(onSurface);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = dp(DP_ICON);
        bar.addView(title, tp);
        return bar;
    }

    private View avatarBlock() {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setGravity(Gravity.CENTER_HORIZONTAL);
        block.setPadding(0, dp(16), 0, 0);

        FrameLayout frame = new FrameLayout(this);
        ImageView av = new ImageView(this);
        av.setImageResource(R.drawable.ic_avatar_abstract_01);
        av.setScaleType(ImageView.ScaleType.CENTER_CROP);
        av.setContentDescription(getString(R.string.native_account_set_avatar));
        frame.addView(av, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        block.addView(frame, new LinearLayout.LayoutParams(dp(DP_AVATAR), dp(DP_AVATAR)));

        TextView edit = new TextView(this);
        edit.setText(R.string.native_account_edit_photo);
        edit.setTextColor(onSurface);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        edit.setGravity(Gravity.CENTER);
        edit.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(surface2);
        pill.setCornerRadius(dp(20));
        edit.setBackground(pill);
        edit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { editPhoto(); }
        });
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.topMargin = dp(16);
        block.addView(edit, ep);
        return block;
    }

    private View nameRow() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dp(20), 0, 0);
        wrap.addView(textRow(R.drawable.symbol_person_24, getString(R.string.native_account_profile_name), new View.OnClickListener() {
            @Override public void onClick(View v) { editDisplayName(); }
        }));
        return wrap;
    }

    private View textRow(int iconRes, String text, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(DP_GUTTER), dp(DP_ROW_VERTICAL), dp(DP_GUTTER), dp(DP_ROW_VERTICAL));
        row.setBackground(ripple());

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
        row.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (onClick != null) row.setOnClickListener(onClick);
        return row;
    }

    private View footer(int textRes, int topDp, int bottomDp) {
        TextView t = new TextView(this);
        t.setText(textRes);
        t.setTextColor(onSurfaceVariant);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(dp(DP_GUTTER), dp(topDp), dp(DP_GUTTER), dp(bottomDp));
        return t;
    }

    private View divider() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dp(DIVIDER_PAD), 0, dp(DIVIDER_PAD));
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

    private void editDisplayName() {
        prompt(R.string.native_account_profile_name, false, new OnText() {
            @Override public void run(String value) {
                if (value.trim().isEmpty()) { show(R.string.native_account_write_name); return; }
                NativeAccount.setDisplayName(NativeAccountActivity.this, value.trim(), done());
            }
        });
    }

    private void editUsername() {
        prompt(R.string.native_account_username, false, new OnText() {
            @Override public void run(final String username) {
                prompt(R.string.native_account_current_password, true, new OnText() {
                    @Override public void run(String current) {
                        NativeAccount.setUsername(NativeAccountActivity.this, current, username.trim(), done());
                    }
                });
            }
        });
    }

    private void changePassword() {
        prompt(R.string.native_account_current_password, true, new OnText() {
            @Override public void run(final String current) {
                prompt(R.string.native_account_new_password, true, new OnText() {
                    @Override public void run(String next) {
                        NativeAccount.changePassword(NativeAccountActivity.this, current, next, done());
                    }
                });
            }
        });
    }

    /* ---------- the passkey row ---------- */

    /* Registering needs the session the page already holds, so it is read from the same place every
       other call on this screen reads it, and handed to the ceremony as it is. */
    private void setUpPasskey() {
        NativeAccount.withToken(this, new NativeAccount.TokenCallback() {
            @Override public void onToken(String token) {
                if (token == null) { show(R.string.passkey_err_session); return; }
                Passkeys.register(NativeAccountActivity.this, token, new PasskeyCallback() {
                    @Override public void onResult(PasskeyOutcome outcome) {
                        if (outcome.getOk()) {
                            Toast.makeText(NativeAccountActivity.this, PasskeyText.registered(NativeAccountActivity.this), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (outcome.getFailure() == PasskeyFailure.CANCELED) return;
                        Toast.makeText(NativeAccountActivity.this, PasskeyText.message(NativeAccountActivity.this, outcome), Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void editPhoto() {
        Toast.makeText(this, R.string.native_account_photo_not_wired, Toast.LENGTH_LONG).show();
    }

    private interface OnText { void run(String value); }

    private void prompt(int titleRes, boolean secret, final OnText cb) {
        final EditText input = new EditText(this);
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

    private NativeAccount.Callback done() {
        return new NativeAccount.Callback() {
            @Override public void done(JSONObject body, String error) {
                Toast.makeText(NativeAccountActivity.this,
                        error == null ? getString(R.string.native_account_saved) : error,
                        error == null ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
            }
        };
    }

    private void show(int res) {
        Toast.makeText(this, res, Toast.LENGTH_SHORT).show();
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        readPalette();
        setContentView(build());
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

