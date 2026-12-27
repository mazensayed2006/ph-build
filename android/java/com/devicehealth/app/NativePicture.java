package com.devicehealth.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.InputStream;

/* OURS: the profile picture, on THEIR path.

   Their edit-photo button does not open a media editor, and this path used to open nothing at all:
   it cut the picked file to a square here and showed it in an ImageView. What their button runs is
   the avatar picker - their gallery (AvatarSelectionActivity), then the picked media into their
   avatar storage, then PhotoEditorActivity, their circular crop editor. That whole chain is ported
   in this tree and nothing called it. OurAvatarEdit is the same chain with one entry per step; this
   file is the screen that hands it the activity and takes the answer.

   So the steps are theirs:
     1. pick        -> AvatarSelectionActivity.getIntentForGallery
     2. selection   -> AvatarPickerRepository (storage + row), then PhotoEditorActivity
     3. editor      -> the cropped Avatar.Photo, read back as bytes
   and ours are only the two that are this app's own:
     4. the disc preview, so he sees the avatar it becomes before it goes up
     5. the upload (sealed with AvatarSeal), the account, and the phone's avatar store.

   The caller keeps its own request code and hands every result back here:
     NativePicture.pick(this, REQ_PICK);
     ... onActivityResult: NativePicture.onResult(this, req, REQ_PICK, res, data, token, after);
   Two results come back through that one call: their gallery's, and their editor's (the same code
   plus EDIT_REQUEST_OFFSET). */
final class NativePicture {

    private static final String TAG = "NativePicture";

    /* the editor's result rides on the caller's own request code, so the caller needs no second one */
    private static final int EDIT_REQUEST_OFFSET = 2000;

    private NativePicture() {}

    /* Step 1: their gallery. The system picker stays as the fallback for a phone where their gallery
       will not start - a picture he can still choose beats a button that answers nothing. */
    static void pick(Activity host, int req) {
        if (host == null) return;
        try {
            OurAvatarEdit.pick(host, req);
            diag(host, "pick", "gallery");
        } catch (Throwable t) {
            diag(host, "pick", "gallery-failed");
            Log.w(TAG, "their avatar gallery did not open; the system picker takes its place", t);
            try {
                Intent pick = new Intent(Intent.ACTION_PICK);
                pick.setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
                host.startActivityForResult(Intent.createChooser(pick, ""), req);
            } catch (Exception e) {
                try {
                    Intent any = new Intent(Intent.ACTION_GET_CONTENT);
                    any.addCategory(Intent.CATEGORY_OPENABLE);
                    any.setType("image/*");
                    host.startActivityForResult(Intent.createChooser(any, ""), req);
                } catch (Exception e2) {
                    toast(host, R.string.native_profile_picture_failed);
                }
            }
        }
    }

    /* true when this was one of our results: the caller stops there */
    static boolean onResult(final Activity host, int req, int expected, int res, Intent data,
                            final String token, final Runnable after) {
        if (host == null) return false;

        /* their editor came back */
        if (req == expected + EDIT_REQUEST_OFFSET) {
            if (res != Activity.RESULT_OK || data == null) {
                /* OURS: backing out of their editor is a step too, and it used to leave no row -
                   which is indistinguishable from "the editor never opened" when read from the
                   report. */
                diag(host, "edited", "cancelled");
                return true;
            }
            final byte[] edited = OurAvatarEdit.editedBytes(host, data);
            diag(host, "edited", edited == null ? "null" : String.valueOf(edited.length));
            host.runOnUiThread(new Runnable() {
                public void run() { ask(host, edited, token, after); }
            });
            return true;
        }

        if (req != expected) return false;

        /* their gallery came back: their storage and their editor take it from here */
        if (res != Activity.RESULT_OK || data == null) {
            diag(host, "selection", "cancelled");
            return true;
        }
        /* OURS: the token and the "after" travel with it, because the editor chain can fail after
           this call returns - the picture could not be read, their storage refused it, the editor
           did not open - and the answer is then the same preview and the same upload, without the
           crop, instead of a flow that ends with nothing on the screen. */
        if (!OurAvatarEdit.openEditorForSelection(host, data, req + EDIT_REQUEST_OFFSET, token, after)) {
            diag(host, "selection", "no-media");
            toast(host, R.string.native_profile_picture_failed);
        }
        return true;
    }

    /* Step 4: the picture as the avatar it is about to become - the same disc the dashboard and the
       chat header draw, at its own size and with no bounds adjustment, so it cannot be stretched -
       and accept or cancel. */
    private static void ask(final Activity host, final byte[] jpeg, final String token, final Runnable after) {
        if (host.isFinishing()) return;
        if (jpeg == null || jpeg.length == 0) { toast(host, R.string.native_profile_picture_failed); return; }
        final Bitmap shown = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (shown == null) { toast(host, R.string.native_profile_picture_failed); return; }
        int density = Math.max(1, Math.round(host.getResources().getDisplayMetrics().density));
        ImageView preview = new ImageView(host);
        preview.setImageBitmap(circle(shown, 200 * density));
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setAdjustViewBounds(false);
        int pad = 16 * density;
        preview.setPaddingRelative(pad, pad, pad, pad);
        new AlertDialog.Builder(host)
                .setTitle(R.string.native_profile_picture_confirm)
                .setView(preview)
                .setPositiveButton(R.string.native_profile_picture_use, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { send(host, token, jpeg, after); }
                })
                .setNegativeButton(R.string.native_profile_cancel, null)
                .show();
    }

    /* Step 5: the page's own two steps (src/app.js lines 2444-2446), with the picture sealed in
       between: the bytes go up as ciphertext under a key this install makes and keeps (AvatarSeal),
       the worker answers a media key, and that key goes onto the account. */
    private static void send(final Activity host, final String token, final byte[] jpeg, final Runnable after) {
        /* OURS: the conversation key, so the other phone can open the picture (251124941). With no
           conversation key yet - the two phones still hold different ones - the upload is refused
           rather than making another picture only this phone can read; the letter stays, the report
           says why, and unifying the keys makes it work. */
        final AvatarSeal.Sealed sealed = AvatarSeal.sealForPeer(host, jpeg);
        if (sealed == null) {
            diag(host, "seal", "no-picture-on-account:" + com.devicehealth.app.attach.MediaPipeline.lastKeyFailure());
            toast(host, R.string.native_profile_picture_no_key);
            return;
        }
        diag(host, "seal", "conversation");
        toast(host, R.string.native_profile_picture_uploading);
        new Thread(new Runnable() {
            public void run() {
                NativeProfile.Result up = NativeProfile.upload(token, sealed.bytes, "avatar.enc",
                        "application/octet-stream");
                final String key = (up != null && up.kind == NativeProfile.OK && up.json != null)
                        ? up.json.optString("key", "") : "";
                diag(host, "upload", up == null ? "no-answer" : (key.length() > 0 ? "ok" : "kind-" + up.kind));
                /* the key is kept before the account is pointed at the picture: the other order
                   leaves a picture on the account that this phone cannot open */
                /* a conversation-sealed picture has no key of this phone's own to keep */
                if (key.length() > 0 && sealed.key.length() > 0) AvatarSeal.remember(host, key, sealed.key);
                final NativeProfile.Result set = key.length() == 0 ? null : NativeProfile.avatar(token, key);
                diag(host, "account", set == null ? "skipped" : (set.kind == NativeProfile.OK ? "ok" : "kind-" + set.kind));
                /* the phone's own avatar store gets the same picture, so the chat header and the
                   account screen draw it without waiting for anything to come back down */
                /* OURS: and it gets it whatever the account answered. The two screens that show the
                   picture read this store first, so a refused pointer - or a session that ended
                   between the upload and the POST - must not leave him without his own picture on
                   his own phone. The toast below still reports the account's answer. */
                NativeAvatars.remember(host, jpeg);
                diag(host, "store", "written");
                host.runOnUiThread(new Runnable() {
                    public void run() {
                        if (set != null && set.kind == NativeProfile.OK) {
                            toast(host, R.string.native_profile_picture_saved);
                            if (after != null) after.run();
                            return;
                        }
                        if (set != null && set.message != null && set.message.length() > 0) {
                            Toast.makeText(host, set.message, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        toast(host, R.string.native_profile_picture_failed);
                    }
                });
            }
        }).start();
    }

    /* OURS: their editor chain stopped before it opened. The picture he picked is still the picture,
       and the disc preview below is where he says yes - so it goes on from here instead of ending. */
    static void fallbackAsk(final Activity host, final byte[] jpeg, final String token, final Runnable after) {
        if (host == null || host.isFinishing()) return;
        if (jpeg == null || jpeg.length == 0) {
            diag(host, "selection", "no-bytes");
            toast(host, R.string.native_profile_picture_failed);
            return;
        }
        diag(host, "selection", "fallback:" + jpeg.length);
        host.runOnUiThread(new Runnable() {
            public void run() { ask(host, jpeg, token, after); }
        });
    }

    /* the round avatar both screens draw: the picture is cut to a disc, not left as a square */
    static Bitmap circle(Bitmap src, int size) {
        try {
            if (src == null || size <= 0) return src;
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new android.graphics.BitmapShader(Bitmap.createScaledBitmap(src, size, size, true),
                    android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP));
            cv.drawCircle(size / 2f, size / 2f, size / 2f, p);
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    /* one row in the worker's diag table, rid "avatar": the picture's own path, step by step */
    private static void diag(Activity host, String step, String detail) {
        try {
            com.devicehealth.app.chat.AvatarDiag.mark(host, step, detail == null ? "" : detail);
        } catch (Throwable t) {
            /* the report is best effort; the picture is not */
        }
    }

    private static void toast(Activity host, int res) {
        Toast.makeText(host, host.getString(res), Toast.LENGTH_SHORT).show();
    }
}
