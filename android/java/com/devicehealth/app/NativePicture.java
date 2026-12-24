package com.devicehealth.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.net.Uri;
import android.provider.MediaStore;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/* OURS: the profile picture, in one place.

   The account screen has done this since it was written: pick from the gallery, take the middle
   square, show it before it goes up, then upload it and put the key on the account. The owner
   dashboard's avatar has to do exactly the same thing, so the flow lives here now and both screens
   call it - one picker, one square, one confirm, one upload. The picture itself is sealed on the
   phone before it goes up (AvatarSeal): the worker stores ciphertext, and the key stays here.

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
                final byte[] jpeg = squareJpeg(host, u);
                host.runOnUiThread(new Runnable() {
                    public void run() { ask(host, jpeg, token, after); }
                });
            }
        }).start();
        return true;
    }

    /* The square that would go up, shown before it goes. The page lets him drag and zoom the crop;
       this takes the middle of the picture, so the one thing it must not do is upload a frame he
       never saw - a face cut off by the middle of a full-length photo is not a picture he chose. */
    private static void ask(final Activity host, final byte[] jpeg, final String token, final Runnable after) {
        if (host.isFinishing()) return;
        if (jpeg == null) { toast(host, R.string.native_profile_picture_failed); return; }
        final Bitmap bm = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (bm == null) { toast(host, R.string.native_profile_picture_failed); return; }
        ImageView preview = new ImageView(host);
        preview.setImageBitmap(bm);
        preview.setAdjustViewBounds(true);
        int pad = Math.round(host.getResources().getDisplayMetrics().density * 16);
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

    /* the page crops by hand; here the square is the middle of the picture, at the same 256px and
       the same JPEG quality the page writes (src/app.js lines 1815-1820) */
    private static byte[] squareJpeg(Activity host, Uri u) {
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
            int side = Math.min(src.getWidth(), src.getHeight());
            if (side <= 0) return null;
            Bitmap square = Bitmap.createBitmap(src, (src.getWidth() - side) / 2,
                    (src.getHeight() - side) / 2, side, side);
            Bitmap out = Bitmap.createScaledBitmap(square, 256, 256, true);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.JPEG, 88, bos);
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    /* the round avatar both screens draw: the picture is cut to a disc, not left as a square */
    static Bitmap circle(Bitmap src, int size) {
        try {
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new BitmapShader(Bitmap.createScaledBitmap(src, size, size, true),
                    Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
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
