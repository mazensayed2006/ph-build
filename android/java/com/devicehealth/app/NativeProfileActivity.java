package com.devicehealth.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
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
import com.devicehealth.app.passkey.PasskeyState;
import com.devicehealth.app.passkey.PasskeyStateCallback;
import com.devicehealth.app.passkey.PasskeyText;
import com.devicehealth.app.passkey.Passkeys;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/* OURS: the native account screen - the account block and the rows of the page's settings sheet
   (src/index.html lines 501-521, src/app.js lines 10581-10626 and 1705-1709), against the
   worker's account routes, plus the passkey row moved here from the account screen this replaces.

   It is the screen the page's account block opens: MainActivity's openNativeProfile bridge calls
   NativeProfile.startIfEnabled(), and this activity is declared in AndroidManifest.xml. See
   android/NATIVE-PROFILE.md.

   The look is the app's own (the green #03CF78, rounded rows, light and dark), the words are the
   page's. Nothing here changes how the app behaves around it: no window flags, so screenshots keep
   working; no lock of its own, because it opens from inside the chat behind the PIN; and back just
   closes the screen and lands on the chat underneath, exactly like the page's back. */
public class NativeProfileActivity extends Activity {

    private static final int REQ_PICK = 1201;
    private static final int AV = 76;

    private String token = "";
    private String origin = "";
    private JSONObject me;

    private FrameLayout avBox;
    private ImageView avImage;
    private TextView avLetter;
    private TextView nameView;
    private TextView userView;
    private TextView errView;
    private View signOutRow;

    /* the owner dashboard's three slots: above the account block, between the password and the
       passkey, and below the passkey. They stay empty unless the worker says this is the owner's
       account, so the other account's screen is the screen it was. */
    private LinearLayout dashTop;
    private LinearLayout dashLock;
    private LinearLayout dashBottom;
    private TextView passkeyValue;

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
        if (!NativeProfile.ENABLED) { finish(); return; }

        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int bg = night ? 0xFF070B12 : 0xFFF5F7F8;
        cardColor = night ? 0xFF111820 : 0xFFFFFFFF;
        textColor = night ? 0xFFF1F5F7 : 0xFF0F1519;
        subColor = night ? 0xFF8FA1AC : 0xFF6B7A85;
        fieldColor = night ? 0xFF1A232C : 0xFFF2F5F6;
        borderColor = night ? 0xFF26323C : 0xFFE2E8EB;
        errorColor = night ? 0xFFFF6B6B : 0xFFE5484D;
        accent = getColor(R.color.native_accent);

        origin = NativeProfile.originOf(MainActivity.BASE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bg);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(28), dp(20), dp(28));
        scroll.addView(page, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        /* the header */
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(28);
        back.setTextColor(textColor);
        back.setGravity(Gravity.CENTER);
        back.setPaddingRelative(0, 0, dp(12), 0);
        back.setContentDescription(getString(R.string.native_profile_back));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        TextView title = new TextView(this);
        title.setText(R.string.native_profile_title);
        title.setTextSize(20);
        title.setTextColor(textColor);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(back);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(head);

        /* where the dashboard's own section name goes, once the worker says this is the owner */
        dashTop = new LinearLayout(this);
        dashTop.setOrientation(LinearLayout.VERTICAL);
        page.addView(dashTop);

        /* the account block: the picture, the name, @username, and "الحساب المرتبط" under it */
        LinearLayout acct = new LinearLayout(this);
        acct.setOrientation(LinearLayout.HORIZONTAL);
        acct.setGravity(Gravity.CENTER_VERTICAL);
        acct.setPadding(dp(18), dp(18), dp(18), dp(18));
        acct.setBackground(round(cardColor, dp(20), dp(1), night ? 0xFF1D2731 : 0xFFE8EDF0));
        LinearLayout.LayoutParams acctLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acctLp.topMargin = dp(22);
        page.addView(acct, acctLp);

        avBox = new FrameLayout(this);
        avBox.setLayoutParams(new LinearLayout.LayoutParams(dp(AV), dp(AV)));
        avLetter = new TextView(this);
        avLetter.setGravity(Gravity.CENTER);
        avLetter.setTextSize(28);
        avLetter.setTextColor(0xFF06231A);
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(accent);
        avLetter.setBackground(disc);
        avImage = new ImageView(this);
        avImage.setScaleType(ImageView.ScaleType.FIT_XY);
        avImage.setVisibility(View.GONE);
        avBox.addView(avLetter, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        avBox.addView(avImage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        acct.addView(avBox);

        LinearLayout acctText = new LinearLayout(this);
        acctText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMarginStart(dp(16));
        nameView = new TextView(this);
        nameView.setTextSize(18);
        nameView.setTextColor(textColor);
        nameView.setTypeface(Typeface.DEFAULT_BOLD);
        userView = new TextView(this);
        userView.setTextSize(13);
        userView.setTextColor(subColor);
        userView.setGravity(Gravity.START);
        userView.setTextDirection(View.TEXT_DIRECTION_LTR);
        TextView linked = new TextView(this);
        linked.setText(R.string.native_profile_linked);
        linked.setTextSize(11);
        linked.setTextColor(subColor);
        LinearLayout.LayoutParams linkedLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        linkedLp.topMargin = dp(4);
        acctText.addView(nameView);
        acctText.addView(userView);
        acctText.addView(linked, linkedLp);
        acct.addView(acctText, textLp);

        errView = new TextView(this);
        errView.setTextSize(13);
        errView.setTextColor(errorColor);
        errView.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = dp(14);
        page.addView(errView, errLp);

        /* the rows, in the page's order */
        page.addView(row(R.string.native_profile_picture, false, new View.OnClickListener() {
            public void onClick(View v) { pickPicture(); }
        }), gap(22));
        page.addView(row(R.string.native_profile_display_row, false, new View.OnClickListener() {
            public void onClick(View v) { editDisplay(); }
        }), gap(10));
        page.addView(row(R.string.native_profile_username_row, false, new View.OnClickListener() {
            public void onClick(View v) { editUsername(); }
        }), gap(10));
        page.addView(row(R.string.native_profile_password_row, false, new View.OnClickListener() {
            public void onClick(View v) { editPassword(); }
        }), gap(10));
        /* where the dashboard's app-lock row goes: it belongs to the account block, next to the
           password, exactly where the page puts it */
        dashLock = new LinearLayout(this);
        dashLock.setOrientation(LinearLayout.VERTICAL);
        page.addView(dashLock);

        /* the passkey row, moved here from the account screen this replaces: the account's own
           credential and not an owner setting, so both accounts get it - and it is left out on a
           phone that cannot run the ceremony at all, rather than shown as a row that can only fail */
        if (Passkeys.isSupported(this)) {
            passkeyValue = new TextView(this);
            passkeyValue.setTextSize(13);
            passkeyValue.setTextColor(subColor);
            passkeyValue.setText("\u2014");
            page.addView(rowValue(R.string.passkey_set_up, passkeyValue, new View.OnClickListener() {
                public void onClick(View v) { setUpPasskey(); }
            }), gap(10));
        }

        /* and where the dashboard's other three sections go: the other phone, recovery, usage */
        dashBottom = new LinearLayout(this);
        dashBottom.setOrientation(LinearLayout.VERTICAL);
        page.addView(dashBottom);

        signOutRow = row(R.string.native_profile_signout_row, true, new View.OnClickListener() {
            public void onClick(View v) { signOut(); }
        });
        page.addView(signOutRow, gap(22));

        setContentView(scroll);
        load();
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

    /* one rounded row: the label on the reading side, a chevron on the other */
    private View row(int labelRes, boolean danger, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(18), 0, dp(16), 0);
        row.setMinimumHeight(dp(54));
        row.setBackground(round(cardColor, dp(14), dp(1), borderColor));
        row.setOnClickListener(click);
        TextView label = new TextView(this);
        label.setText(labelRes);
        label.setTextSize(15);
        label.setTextColor(danger ? errorColor : textColor);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chev = new TextView(this);
        chev.setText("\u2039");
        chev.setTextSize(20);
        chev.setTextColor(subColor);
        row.addView(chev);
        return row;
    }

    /* the same row with a value on it: the account's own state (a passkey set up or not) belongs
       beside the row that changes it, not on a screen of its own */
    private View rowValue(int labelRes, TextView value, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(18), 0, dp(16), 0);
        row.setMinimumHeight(dp(54));
        row.setBackground(round(cardColor, dp(14), dp(1), borderColor));
        row.setOnClickListener(click);
        TextView label = new TextView(this);
        label.setText(labelRes);
        label.setTextSize(15);
        label.setTextColor(textColor);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(value);
        TextView chev = new TextView(this);
        chev.setText("\u2039");
        chev.setTextSize(20);
        chev.setTextColor(subColor);
        chev.setPaddingRelative(dp(8), 0, 0, 0);
        row.addView(chev);
        return row;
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
        if (r.kind == NativeProfile.AUTH) {
            NativeProfile.clearSession(this);
            showError(getString(R.string.native_profile_session));
            return;
        }
        if (r.kind == NativeProfile.OFFLINE) { showError(getString(R.string.native_profile_network)); return; }
        if (r.kind == NativeProfile.FAILED) { showError(r.message); return; }
        errView.setVisibility(View.GONE);
        me = r.json == null ? null : r.json.optJSONObject("user");
        if (me == null) return;
        paintOwner(r.json);
        paintPasskey();
        final String name = me.optString("displayName", "");
        final String user = me.optString("username", "");
        nameView.setText(name.length() == 0 ? user : name);
        userView.setText(user.length() == 0 ? "" : "@" + user);
        final String letter = (name.length() == 0 ? user : name).trim();
        avLetter.setText(letter.length() == 0 ? "?" : letter.substring(0, 1).toUpperCase());
        final String key = r.json.optString("avatar", "");
        if (key.length() == 0) {
            avImage.setVisibility(View.GONE);
            avLetter.setVisibility(View.VISIBLE);
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                final Bitmap bm = NativeProfile.picture(token, key);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (bm == null) { avImage.setVisibility(View.GONE); avLetter.setVisibility(View.VISIBLE); return; }
                        avImage.setImageBitmap(circle(bm, dp(AV)));
                        avImage.setVisibility(View.VISIBLE);
                        avLetter.setVisibility(View.GONE);
                    }
                });
            }
        }).start();
    }

    /* The owner dashboard's four sections, and the one gate that decides whether they exist at all:
       the worker's own answer (/api/me -> user.isOwner), never a row that opened this screen. An
       account that is not the owner's gets the account screen it has always had, with nothing of
       the dashboard on it. Rebuilt on every load, so a change made here is shown without leaving. */
    private void paintOwner(JSONObject full) {
        if (!NativeDash.ENABLED || dashTop == null || full == null) return;
        dashTop.removeAllViews();
        dashLock.removeAllViews();
        dashBottom.removeAllViews();
        NativeDashSections.Colors colors = new NativeDashSections.Colors(
                cardColor, textColor, subColor, borderColor, errorColor, accent, fieldColor);
        NativeDashSections.build(this, colors, token, full, dashTop, dashLock, dashBottom);
    }

    /* whether this account holds a passkey, asked of the app: the credential is the phone's and the
       routes are the bridge's, so the answer comes from there rather than from this screen */
    private void paintPasskey() {
        if (passkeyValue == null) return;
        if (token.length() == 0) { passkeyValue.setText("\u2014"); return; }
        Passkeys.status(this, token, new PasskeyStateCallback() {
            @Override public void onState(PasskeyState state) {
                if (isFinishing() || passkeyValue == null) return;
                passkeyValue.setText(!state.getSupported() ? R.string.native_dash_passkey_unsupported
                        : state.getRegistered() ? R.string.native_dash_passkey_registered
                        : R.string.native_dash_passkey_none);
            }
        });
    }

    private Bitmap circle(Bitmap src, int size) {
        try {
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new BitmapShader(Bitmap.createScaledBitmap(src, size, size, true), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            c.drawCircle(size / 2f, size / 2f, size / 2f, p);
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    /* ---------- the four edits ---------- */

    private void editDisplay() {
        form(R.string.native_profile_display_title, new Field[]{
                new Field(R.string.native_profile_display_label, me == null ? "" : me.optString("displayName", ""), false),
                new Field(R.string.native_profile_peer_label, "", false)
        }, new FormSubmit() {
            public void submit(final AlertDialog d, EditText[] in, final TextView err) {
                final String name = in[0].getText().toString().trim();
                if (name.length() == 0) { fail(err, getString(R.string.native_profile_name_required)); return; }
                final String peer = in[1].getText().toString().trim();
                final String old = me == null ? "" : me.optString("displayName", "");
                if (name.equals(old) && peer.length() == 0) { d.dismiss(); toast(R.string.native_profile_nothing_changed); return; }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeProfile.display(token, name, peer);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) { d.dismiss(); toast(R.string.native_profile_display_saved); load(); }
                                else fail(err, message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    private void editUsername() {
        form(R.string.native_profile_username_title, new Field[]{
                new Field(R.string.native_profile_new_username, "", false),
                new Field(R.string.native_profile_current_password, "", true)
        }, new FormSubmit() {
            public void submit(final AlertDialog d, EditText[] in, final TextView err) {
                final String user = in[0].getText().toString().trim().toLowerCase();
                final String current = in[1].getText().toString();
                if (user.length() == 0) { fail(err, getString(R.string.native_profile_username_required)); return; }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeProfile.username(token, user, current);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) {
                                    d.dismiss();
                                    toastText(getString(R.string.native_profile_username_changed) + user);
                                    load();
                                } else fail(err, message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    private void editPassword() {
        form(R.string.native_profile_password_title, new Field[]{
                new Field(R.string.native_profile_current_password, "", true),
                new Field(R.string.native_profile_new_password, "", true),
                new Field(R.string.native_profile_confirm_password, "", true)
        }, new FormSubmit() {
            public void submit(final AlertDialog d, EditText[] in, final TextView err) {
                final String current = in[0].getText().toString();
                final String next = in[1].getText().toString();
                final String confirm = in[2].getText().toString();
                if (next.length() < 8) { fail(err, getString(R.string.native_profile_password_short)); return; }
                if (!next.equals(confirm)) { fail(err, getString(R.string.native_profile_password_mismatch)); return; }
                busy(d, true);
                new Thread(new Runnable() {
                    public void run() {
                        final NativeProfile.Result r = NativeProfile.password(token, current, next);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                busy(d, false);
                                if (r.kind == NativeProfile.OK) { d.dismiss(); toast(R.string.native_profile_password_changed); }
                                else fail(err, message(r));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    /* ---------- the picture ---------- */

    private void pickPicture() {
        try {
            /* the collection and the type go on together: setType() after a data URI clears the URI,
               and an ACTION_PICK with no collection is not the gallery's own picker */
            Intent pick = new Intent(Intent.ACTION_PICK);
            pick.setDataAndType(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
            startActivityForResult(Intent.createChooser(pick, ""), REQ_PICK);
        } catch (Exception e) {
            try {
                Intent any = new Intent(Intent.ACTION_GET_CONTENT);
                any.addCategory(Intent.CATEGORY_OPENABLE);
                any.setType("image/*");
                startActivityForResult(Intent.createChooser(any, ""), REQ_PICK);
            } catch (Exception e2) {
                toast(R.string.native_profile_picture_failed);
            }
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null) return;
        final Uri u = data.getData();
        if (u == null) return;
        new Thread(new Runnable() {
            public void run() {
                final byte[] jpeg = squareJpeg(u);
                runOnUiThread(new Runnable() {
                    public void run() { askPicture(jpeg); }
                });
            }
        }).start();
    }

    /* The square that would go up, shown before it goes. The page lets him drag and zoom the crop;
       this takes the middle of the picture, so the one thing it must not do is upload a frame he
       never saw - a face cut off by the middle of a full-length photo is not a picture he chose. */
    private void askPicture(final byte[] jpeg) {
        if (isFinishing()) return;
        if (jpeg == null) { toast(R.string.native_profile_picture_failed); return; }
        final Bitmap bm = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (bm == null) { toast(R.string.native_profile_picture_failed); return; }
        ImageView preview = new ImageView(this);
        preview.setImageBitmap(bm);
        preview.setAdjustViewBounds(true);
        int pad = dp(16);
        preview.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
                .setTitle(R.string.native_profile_picture_confirm)
                .setView(preview)
                .setPositiveButton(R.string.native_profile_picture_use, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { sendPicture(jpeg); }
                })
                .setNegativeButton(R.string.native_profile_cancel, null)
                .show();
    }

    /* the page's own two steps (src/app.js lines 2444-2446): the bytes up plain, then the key onto
       the account. Nothing here is sealed - a profile picture is the one file everybody may see. */
    private void sendPicture(final byte[] jpeg) {
        toast(R.string.native_profile_picture_uploading);
        new Thread(new Runnable() {
            public void run() {
                NativeProfile.Result up = NativeProfile.upload(token, jpeg, "avatar.jpg");
                final String key = (up != null && up.kind == NativeProfile.OK && up.json != null) ? up.json.optString("key", "") : "";
                final NativeProfile.Result set = key.length() == 0 ? null : NativeProfile.avatar(token, key);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (set != null && set.kind == NativeProfile.OK) { toast(R.string.native_profile_picture_saved); load(); }
                        else if (set != null) showError(message(set));
                        else toast(R.string.native_profile_picture_failed);
                    }
                });
            }
        }).start();
    }

    /* the page crops by hand; here the square is the middle of the picture, at the same 256px and
       the same JPEG quality the page writes (src/app.js lines 1815-1820) */
    private byte[] squareJpeg(Uri u) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in1 = getContentResolver().openInputStream(u);
            BitmapFactory.decodeStream(in1, null, bounds);
            try { in1.close(); } catch (Exception e) {}
            int w = bounds.outWidth, h = bounds.outHeight;
            if (w <= 0 || h <= 0) return null;
            int sample = 1;
            while (w / sample > 1024 || h / sample > 1024) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            InputStream in2 = getContentResolver().openInputStream(u);
            Bitmap src = BitmapFactory.decodeStream(in2, null, opts);
            try { in2.close(); } catch (Exception e) {}
            if (src == null) return null;
            int side = Math.min(src.getWidth(), src.getHeight());
            if (side <= 0) return null;
            Bitmap square = Bitmap.createBitmap(src, (src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
            Bitmap out = Bitmap.createScaledBitmap(square, 256, 256, true);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.JPEG, 88, bos);
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    /* ---------- the passkey ---------- */

    /* Registering needs the session the page holds. This screen already has it in `token`, read from
       the same copy every other call here uses, so it goes to the ceremony as it is - no second
       WebView, no second read of the same key. */
    private void setUpPasskey() {
        final String t = token;
        if (t.length() == 0) { showError(getString(R.string.passkey_err_session)); return; }
        Passkeys.register(this, t, new PasskeyCallback() {
            @Override public void onResult(PasskeyOutcome outcome) {
                if (outcome.getOk()) {
                    Toast.makeText(NativeProfileActivity.this,
                            PasskeyText.registered(NativeProfileActivity.this), Toast.LENGTH_LONG).show();
                    paintPasskey();
                    return;
                }
                if (outcome.getFailure() == PasskeyFailure.CANCELED) return;
                Toast.makeText(NativeProfileActivity.this,
                        PasskeyText.message(NativeProfileActivity.this, outcome), Toast.LENGTH_LONG).show();
            }
        });
    }

    /* ---------- sign out ---------- */

    /* the page's logoutBtn (src/app.js lines 1705-1709): the call, then the local sign-out, and a
       failed call is not a reason to stay signed in on this phone */
    private void signOut() {
        signOutRow.setEnabled(false);
        new Thread(new Runnable() {
            public void run() {
                NativeProfile.logout(token);
                runOnUiThread(new Runnable() {
                    public void run() {
                        NativeProfile.clearSession(NativeProfileActivity.this);
                        try { stopService(new Intent(NativeProfileActivity.this, WatchService.class)); } catch (Exception e) {}
                        setResult(RESULT_OK);
                        finish();
                    }
                });
            }
        }).start();
    }

    /* ---------- the form the page's openForm draws ---------- */

    private static final class Field {
        final int label;
        final String value;
        final boolean password;
        Field(int label, String value, boolean password) {
            this.label = label;
            this.value = value;
            this.password = password;
        }
    }

    private interface FormSubmit {
        void submit(AlertDialog d, EditText[] in, TextView err);
    }

    private void form(int titleRes, Field[] fields, final FormSubmit submit) {
        int pad = dp(20);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, dp(8), pad, 0);
        final EditText[] inputs = new EditText[fields.length];
        for (int i = 0; i < fields.length; i++) {
            TextView label = new TextView(this);
            label.setText(fields[i].label);
            label.setTextSize(12);
            label.setTextColor(subColor);
            box.addView(label);
            EditText e = new EditText(this);
            e.setSingleLine(true);
            e.setText(fields[i].value);
            e.setTextSize(16);
            e.setTextColor(textColor);
            e.setBackground(round(fieldColor, dp(12), dp(1), borderColor));
            e.setPadding(dp(12), dp(10), dp(12), dp(10));
            e.setInputType(fields[i].password
                    ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                    : InputType.TYPE_CLASS_TEXT);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eLp.topMargin = dp(6);
            eLp.bottomMargin = dp(12);
            box.addView(e, eLp);
            inputs[i] = e;
        }
        final TextView err = new TextView(this);
        err.setTextSize(13);
        err.setTextColor(errorColor);
        err.setPadding(0, dp(8), 0, 0);
        err.setVisibility(View.GONE);
        box.addView(err);
        ScrollView sc = new ScrollView(this);
        sc.addView(box);
        final AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setView(sc)
                .setPositiveButton(R.string.native_profile_save, null)
                .setNegativeButton(R.string.native_profile_cancel, null)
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
        if (r.kind == NativeProfile.AUTH) {
            NativeProfile.clearSession(this);
            return getString(R.string.native_profile_session);
        }
        if (r.kind == NativeProfile.OFFLINE) return getString(R.string.native_profile_network);
        if (r.message != null && r.message.length() > 0) return r.message;
        return getString(R.string.native_profile_save_failed);
    }

    private void showError(String s) {
        errView.setText(s);
        errView.setVisibility(View.VISIBLE);
    }

    private void toast(int res) {
        Toast.makeText(this, getString(res), Toast.LENGTH_SHORT).show();
    }

    private void toastText(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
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
