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
import android.widget.ImageView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/* OURS: the profile picture, in one place.

   Pick from the gallery, show the picture as the avatar it becomes, upload it, and put the key on
   the account. The picture is used WHOLE: no crop, no zoom, no pan (his decision, 2:37). It is
   scaled down to fit and nothing else, and the avatar draws it fitted inside the disc with the
   background showing at the two sides it does not fill, so what the dialog shows is exactly what the
   avatar shows. The picture is sealed on the phone before it goes up (AvatarSeal): the worker stores
   ciphertext, and the key stays here.

   The caller keeps its own request code and hands the result back here:
     NativePicture.pick(this, REQ_PICK);
     ... onActivityResult: NativePicture.onResult(this, req, REQ_PICK, res, data, token, after); */
final class NativePicture {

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

    /* true when this was the picker's result: the caller stops there */
    static boolean onResult(final Activity host, int req, int expected, int res, Intent data,
                            final String token, final Runnable after) {
        if (host == null || req != expected) return false;
        if (res != Activity.RESULT_OK || data == null) return true;
        final Uri u = data.getData();
        if (u == null) return true;
        new Thread(new Runnable() {
            public void run() {
                final byte[] jpeg = avatarJpeg(host, u);
                host.runOnUiThread(new Runnable() {
                    public void run() { ask(host, jpeg, token, after); }
                });
            }
        }).start();
        return true;
    }

    /* The picture, shown as the avatar it is about to become - the same disc the dashboard draws,
       the whole picture inside it - and then accept or cancel. It is not an editor: there is nothing
       to drag, nothing to zoom, nothing to crop, because the picture goes up whole. */
    private static void ask(final Activity host, final byte[] jpeg, final String token, final Runnable after) {
        if (host.isFinishing()) return;
        if (jpeg == null) { toast(host, R.string.native_profile_picture_failed); return; }
        final Bitmap bm = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (bm == null) { toast(host, R.string.native_profile_picture_failed); return; }
        int density = Math.max(1, Math.round(host.getResources().getDisplayMetrics().density));
        ImageView preview = new ImageView(host);
        preview.setImageBitmap(circle(bm, 200 * density));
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

    /* The picture that goes up: the whole frame, scaled down so its longer side is at most 640px,
       and nothing else - no square, no cut, no stretch. The aspect ratio is the source's own, which
       is why a wide picture stays wide and the disc letterboxes it instead of cutting his face off.
       640px is more than the disc can show even on a 3x screen; the JPEG quality is the one the page
       wrote (src/app.js lines 1815-1820). */
    private static byte[] avatarJpeg(Activity host, Uri u) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in1 = host.getContentResolver().openInputStream(u);
            BitmapFactory.decodeStream(in1, null, bounds);
            try { in1.close(); } catch (Exception e) {}
            int w = bounds.outWidth, h = bounds.outHeight;
            if (w <= 0 || h <= 0) return null;
            int sample = 1;
            while (w / sample > 1024 || h / sample > 1024) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            InputStream in2 = host.getContentResolver().openInputStream(u);
            Bitmap src = BitmapFactory.decodeStream(in2, null, opts);
            try { in2.close(); } catch (Exception e) {}
            if (src == null) return null;
            int sw = src.getWidth(), sh = src.getHeight();
            if (sw <= 0 || sh <= 0) return null;
            Bitmap out = src;
            int longestSide = Math.max(sw, sh);
            if (longestSide > 640) {
                float scale = 640f / longestSide;
                out = Bitmap.createScaledBitmap(src, Math.max(1, Math.round(sw * scale)),
                        Math.max(1, Math.round(sh * scale)), true);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.JPEG, 88, bos);
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    /* the round avatar: the whole picture, scaled to fit inside the disc, with the background showing
       at the two sides it does not fill. It used to fill the disc by cutting the middle square out of
       the picture, which is why the framing he saw was not the framing he got. */
    static Bitmap circle(Bitmap src, int size) {
        return circle(src, size, 0);
    }

    /** the same disc, with the letterbox painted in the surface it will sit on (0 leaves it clear) */
    static Bitmap circle(Bitmap src, int size, int background) {
        try {
            if (src == null || size <= 0) return src;
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(background);
            cv.drawCircle(size / 2f, size / 2f, size / 2f, p);

            int sw = src.getWidth(), sh = src.getHeight();
            if (sw <= 0 || sh <= 0) return out;
            float scale = Math.min(size / (float) sw, size / (float) sh);
            float w = sw * scale, h = sh * scale;
            android.graphics.RectF dst = new android.graphics.RectF(
                    (size - w) / 2f, (size - h) / 2f, (size + w) / 2f, (size + h) / 2f);

            android.graphics.Path disc = new android.graphics.Path();
            disc.addCircle(size / 2f, size / 2f, size / 2f, android.graphics.Path.Direction.CW);
            cv.save();
            cv.clipPath(disc);
            Paint img = new Paint(Paint.ANTI_ALIAS_FLAG);
            img.setFilterBitmap(true);
            cv.drawBitmap(src, null, dst, img);
            cv.restore();
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    private static void toast(Activity host, int res) {
        Toast.makeText(host, host.getString(res), Toast.LENGTH_SHORT).show();
    }
}
