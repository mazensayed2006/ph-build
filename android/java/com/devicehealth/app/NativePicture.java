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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/* OURS: the profile picture, in one place.

   The flow is the one he asked for, and the one the attach path already had: pick from the gallery,
   EDIT IT IN THEIR OWN EDITOR (MediaEditActivity - the ported image editor, pan, zoom, crop, rotate
   and draw, all of it theirs), then show him the disc the avatar will be, and only then upload it.
   What he confirms in the preview is what is saved: the bytes that go up are the middle square of
   the picture he left the editor with, at 512px, which is exactly what the disc shows.

   Before this, the profile path had no editor at all: the picked file was cut to a square here and
   shown in an ImageView, so the step answered no touch and showed a frame he had not chosen. Their
   editor was in the tree and wired into the attach flow, and nothing on the profile path ever opened
   it - the same "exists, nothing calls it" gap this build keeps finding.

   The picture also goes into the phone's own avatar store (NativeAvatars), so the chat header and
   every other avatar in the app draw the same picture instead of a placeholder.

   The caller keeps its own request code and hands every result back here:
     NativePicture.pick(this, REQ_PICK);
     ... onActivityResult: NativePicture.onResult(this, req, REQ_PICK, res, data, token, after);
   Two results come back through that one call: the gallery's, and the editor's (the same code plus
   EDIT_REQUEST_OFFSET). */
final class NativePicture {

    private static final String TAG = "NativePicture";

    /* the editor's result rides on the caller's own request code, so the caller needs no second one */
    private static final int EDIT_REQUEST_OFFSET = 2000;

    /* the saved avatar's side, in pixels: 512 is more than the disc shows on a 3x screen */
    private static final int AVATAR_SIDE = 512;

    private NativePicture() {}

    /* The gallery's own picker, and the document picker when there is no gallery. The collection
       and the type go on together: setType() after a data URI clears the URI, and an ACTION_PICK
       with no collection is not the gallery's own picker. */
    static void pick(Activity host, int req) {
        if (host == null) return;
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

    /* true when this was one of our results: the caller stops there */
    static boolean onResult(final Activity host, int req, int expected, int res, Intent data,
                            final String token, final Runnable after) {
        if (host == null) return false;

        /* 2. their editor came back */
        if (req == expected + EDIT_REQUEST_OFFSET) {
            if (res != Activity.RESULT_OK || data == null) return true;
            final String edited = data.getStringExtra("path");
            if (edited == null || !new File(edited).exists()) return true;
            new Thread(new Runnable() {
                public void run() {
                    final Bitmap bm = decodeFile(edited);
                    host.runOnUiThread(new Runnable() {
                        public void run() { ask(host, bm, token, after); }
                    });
                }
            }).start();
            return true;
        }

        if (req != expected) return false;

        /* 1. the gallery came back: their editor edits the file, so the pick becomes one */
        if (res != Activity.RESULT_OK || data == null) return true;
        final Uri u = data.getData();
        if (u == null) return true;
        new Thread(new Runnable() {
            public void run() {
                final String path = copyToCache(host, u);
                host.runOnUiThread(new Runnable() {
                    public void run() { openEditor(host, path, req + EDIT_REQUEST_OFFSET, token, after); }
                });
            }
        }).start();
        return true;
    }

    /* Their editor, with the picked file. When it cannot open, the picture is not lost: it goes to
       the preview as it was picked, which is what the attach flow does too. */
    private static void openEditor(Activity host, String path, int req, String token, Runnable after) {
        if (host.isFinishing()) return;
        if (path == null) { toast(host, R.string.native_profile_picture_failed); return; }
        try {
            host.startActivityForResult(
                    new Intent(host, MediaEditActivity.class).putExtra(MediaEditActivity.EXTRA_PATH, path), req);
        } catch (Throwable t) {
            Log.w(TAG, "their editor did not open; the picture goes to the preview as it was picked", t);
            final Bitmap bm = decodeFile(path);
            ask(host, bm, token, after);
        }
    }

    /* The picture as the avatar it is about to become: the same disc the dashboard and the chat
       header draw, at its own size and with no bounds adjustment, so it cannot be stretched - and
       accept or cancel. This is the last step before it goes up, so it shows the crop that is saved,
       not the file that came out of the editor. */
    private static void ask(final Activity host, final Bitmap edited, final String token, final Runnable after) {
        if (host.isFinishing()) return;
        final byte[] jpeg = avatarJpeg(edited);
        if (jpeg == null) { toast(host, R.string.native_profile_picture_failed); return; }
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

    /* The page's own two steps (src/app.js lines 2444-2446), with the picture sealed in between:
       the bytes go up as ciphertext under a key this install makes and keeps (AvatarSeal), the
       worker answers a media key, and that key goes onto the account. */
    private static void send(final Activity host, final String token, final byte[] jpeg, final Runnable after) {
        final AvatarSeal.Sealed sealed = AvatarSeal.seal(jpeg);
        if (sealed == null) { toast(host, R.string.native_profile_picture_failed); return; }
        toast(host, R.string.native_profile_picture_uploading);
        new Thread(new Runnable() {
            public void run() {
                NativeProfile.Result up = NativeProfile.upload(token, sealed.bytes, "avatar.enc",
                        "application/octet-stream");
                final String key = (up != null && up.kind == NativeProfile.OK && up.json != null)
                        ? up.json.optString("key", "") : "";
                /* the key is kept before the account is pointed at the picture: the other order
                   leaves a picture on the account that this phone cannot open */
                if (key.length() > 0) AvatarSeal.remember(host, key, sealed.key);
                final NativeProfile.Result set = key.length() == 0 ? null : NativeProfile.avatar(token, key);
                /* the phone's own avatar store gets the same picture, so the chat header draws it
                   without waiting for anything to come back down */
                if (set != null && set.kind == NativeProfile.OK) NativeAvatars.remember(host, jpeg);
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

    /* What the disc shows, as bytes: the middle square of what he left the editor with, at 512px and
       the same JPEG quality the page wrote. The avatar fills the disc from this square, so the circle
       he approved and the circle the header draws are the same picture. */
    private static byte[] avatarJpeg(Bitmap edited) {
        if (edited == null) return null;
        try {
            int w = edited.getWidth(), h = edited.getHeight();
            int side = Math.min(w, h);
            if (side <= 0) return null;
            Bitmap square = Bitmap.createBitmap(edited, (w - side) / 2, (h - side) / 2, side, side);
            Bitmap out = Bitmap.createScaledBitmap(square, AVATAR_SIDE, AVATAR_SIDE, true);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.JPEG, 88, bos);
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    /* their editor reads a file, the gallery answers a content URI */
    private static String copyToCache(Activity host, Uri u) {
        FileOutputStream out = null;
        InputStream in = null;
        try {
            File target = new File(host.getCacheDir(), "picked-" + System.currentTimeMillis() + ".jpg");
            in = host.getContentResolver().openInputStream(u);
            if (in == null) return null;
            out = new FileOutputStream(target);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            return target.getAbsolutePath();
        } catch (Throwable t) {
            Log.w(TAG, "the picked picture could not be copied for the editor", t);
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Exception e) {}
            try { if (out != null) out.close(); } catch (Exception e) {}
        }
    }

    /* the edited file, sampled down only so a big picture does not have to be held at full size */
    private static Bitmap decodeFile(String path) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            int w = bounds.outWidth, h = bounds.outHeight;
            if (w <= 0 || h <= 0) return null;
            int sample = 1;
            while (Math.max(w, h) / sample > 2048) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable t) {
            return null;
        }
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

    private static void toast(Activity host, int res) {
        Toast.makeText(host, host.getString(res), Toast.LENGTH_SHORT).show();
    }
}
