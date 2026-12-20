package com.devicehealth.app;

import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.hardware.Camera;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/* the app's own camera screen, laid out like WhatsApp's: recent media strip, shutter row
   (flip / shutter / gallery), flash and close on top, and two tabs: video and photo. */
public class CameraActivity extends Activity {
    private static final int MODE_VIDEO = 0, MODE_PHOTO = 1;

    private SurfaceView surface;
    private Camera cam;
    private MediaRecorder rec;
    private int camId = 0;
    private int mode = MODE_PHOTO;
    private boolean busy = false;
    private boolean finished = false;
    private boolean recording = false;
    private String videoPath = "";
    private int videoTry = 2;          /* 2 = 1080p, 1 = 720p, 0 = 480p */
    private String flashMode = Camera.Parameters.FLASH_MODE_OFF;

    private ImageView flashBtn;
    private TextView diag;              /* long-press the flash icon to see the camera's own numbers */
    private int sensorDeg = 90;
    private boolean frontCam = false;
    private String lastDiag = "";
    private TextView tabVideo, tabPhoto;
    private TextView timer;
    private LinearLayout tabs;
    private long recT0 = 0;
    private final android.os.Handler h = new android.os.Handler();

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        /* camera frame on top, black tab bar at the bottom: nothing else below it */
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);

        FrameLayout frame = new FrameLayout(this);
        root.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        surface = new SurfaceView(this);
        frame.addView(surface, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        /* top row: flash on the left, close on the right */
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(22);
        tp.leftMargin = dp(9);
        tp.rightMargin = dp(14);
        frame.addView(top, tp);
        flashBtn = mkCircleIcon(R.drawable.cam_flash, 36, 22);
        flashBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleFlash(); }
        });
        flashBtn.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { showDiag(); return true; }
        });
        ImageView close = mkIcon(R.drawable.cam_close, 40, 26);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        top.addView(flashBtn, new LinearLayout.LayoutParams(dp(36), dp(36)));
        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, dp(1), 1f));
        top.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));

        /* a thin line of numbers, hidden until he long-presses the flash icon */
        diag = new TextView(this);
        diag.setTextSize(11);
        diag.setTextColor(0xFFFFD24D);
        diag.setBackgroundColor(0x99000000);
        diag.setPadding(dp(6), dp(4), dp(6), dp(4));
        diag.setVisibility(View.GONE);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.gravity = Gravity.TOP | Gravity.LEFT;
        dlp.topMargin = dp(66);
        dlp.leftMargin = dp(8);
        frame.addView(diag, dlp);

        /* recent media strip, sitting just above the shutter row */
        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout thumbs = new LinearLayout(this);
        thumbs.setOrientation(LinearLayout.HORIZONTAL);
        strip.addView(thumbs, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(74)));
        FrameLayout.LayoutParams sp2 = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(74));
        sp2.gravity = Gravity.BOTTOM;
        sp2.bottomMargin = dp(96);
        strip.setLayoutParams(sp2);
        frame.addView(strip);
        fillRecent(thumbs);

        /* shutter row: flip / shutter / gallery */
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(74));
        rp.gravity = Gravity.BOTTOM;
        rp.bottomMargin = dp(14);
        row.setLayoutParams(rp);
        row.setPadding(dp(22), 0, dp(22), 0);

        ImageView flip = mkCircleIcon(R.drawable.cam_flip, 48, 26);
        flip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (recording) return;
                camId = (camId == 0) ? 1 : 0;
                reopen();
            }
        });
        ImageView shot = mkIcon(R.drawable.cam_shutter, 62, 62);
        shot.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (mode == MODE_PHOTO) shootPhoto();
                else { if (recording) stopVideo(); else startVideo(); }
            }
        });
        ImageView gallery = mkCircleIcon(R.drawable.cam_gallery, 45, 24);
        gallery.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (recording) return;
                finished = true;
                setResult(RESULT_OK, new Intent().putExtra("kind", "gallery"));
                finish();
            }
        });
        row.addView(flip, new LinearLayout.LayoutParams(dp(48), dp(48)));
        View s1 = new View(this); row.addView(s1, new LinearLayout.LayoutParams(0, dp(1), 1f));
        row.addView(shot, new LinearLayout.LayoutParams(dp(62), dp(62)));
        View s2 = new View(this); row.addView(s2, new LinearLayout.LayoutParams(0, dp(1), 1f));
        row.addView(gallery, new LinearLayout.LayoutParams(dp(45), dp(45)));
        frame.addView(row);

        /* recording timer */
        timer = new TextView(this);
        timer.setTextColor(0xFFFF5252);
        timer.setTextSize(14);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        tlp.topMargin = dp(30);
        timer.setLayoutParams(tlp);
        timer.setVisibility(View.GONE);
        frame.addView(timer);

        /* black bar with the tabs, the last thing on the screen */
        LinearLayout tabbar = new LinearLayout(this);
        tabbar.setOrientation(LinearLayout.HORIZONTAL);
        tabbar.setGravity(Gravity.CENTER);
        tabbar.setBackgroundColor(0xFF000000);
        tabbar.setPadding(dp(0), dp(8), dp(0), dp(12));
        tabVideo = mkTab("\u0641\u064A\u062F\u064A\u0648");
        tabPhoto = mkTab("\u0635\u0648\u0631\u0629");
        tabVideo.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { setMode(MODE_VIDEO); } });
        tabPhoto.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { setMode(MODE_PHOTO); } });
        LinearLayout.LayoutParams tlp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp2.leftMargin = dp(6); tlp2.rightMargin = dp(6);
        tabbar.addView(tabVideo, tlp2);
        tabbar.addView(tabPhoto, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(tabbar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        setMode(MODE_PHOTO);

        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            public void surfaceCreated(SurfaceHolder sh) { startPreview(sh); }
            public void surfaceChanged(SurfaceHolder sh, int f, int w, int ht) { startPreview(sh); }
            public void surfaceDestroyed(SurfaceHolder sh) { }
        });
    }

    /* his own icons: white on transparent, no box around them */
    private ImageView mkIcon(int res, int boxDp, int iconDp) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = Math.max(0, (boxDp - iconDp) / 2);
        v.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));
        return v;
    }

    private ImageView mkCircleIcon(int res, int boxDp, int iconDp) {
        ImageView v = mkIcon(res, boxDp, iconDp);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(0x61000000);
        v.setBackground(g);
        return v;
    }

    private TextView mkTab(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(17);
        t.setTextColor(0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(20), dp(9), dp(20), dp(9));
        return t;
    }

    private void setMode(int m) {
        if (recording) return;
        mode = m;
        tabVideo.setBackground(m == MODE_VIDEO ? pill() : null);
        tabPhoto.setBackground(m == MODE_PHOTO ? pill() : null);
        tabVideo.setTypeface(null, m == MODE_VIDEO ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        tabPhoto.setTypeface(null, m == MODE_PHOTO ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private android.graphics.drawable.GradientDrawable pill() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        g.setCornerRadius(dp(22));
        g.setColor(0xFF2A3942);
        return g;
    }

    private void toggleFlash() {
        if (cam == null) return;
        try {
            Camera.Parameters p = cam.getParameters();
            if (Camera.Parameters.FLASH_MODE_TORCH.equals(flashMode)) flashMode = Camera.Parameters.FLASH_MODE_OFF;
            else flashMode = Camera.Parameters.FLASH_MODE_TORCH;
            p.setFlashMode(flashMode);
            cam.setParameters(p);
            boolean on = Camera.Parameters.FLASH_MODE_TORCH.equals(flashMode);
            flashBtn.setImageResource(on ? R.drawable.cam_flash_on : R.drawable.cam_flash);
        } catch (Exception e) {}
    }

    /* the phone's own recent photos and videos */
    private void fillRecent(LinearLayout thumbs) {
        try {
            Uri coll = MediaStore.Files.getContentUri("external");
            String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DISPLAY_NAME};
            String sel = "(" + MediaStore.MediaColumns.MIME_TYPE + " LIKE 'image/%' OR " + MediaStore.MediaColumns.MIME_TYPE + " LIKE 'video/%')";
            Cursor c = getContentResolver().query(coll, proj, sel, null, MediaStore.MediaColumns.DATE_ADDED + " DESC");
            int n = 0;
            while (c != null && c.moveToNext() && n < 14) {
                final long id = c.getLong(0);
                final String mime = c.getString(1) == null ? "" : c.getString(1);
                final String name = c.getString(2) == null ? "" : c.getString(2);
                ImageView iv = new ImageView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(58), dp(58));
                lp.rightMargin = dp(4);
                lp.topMargin = dp(4);
                iv.setLayoutParams(lp);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundColor(0xFF22303A);
                try {
                    Bitmap bm = getContentResolver().loadThumbnail(ContentUris.withAppendedId(coll, id), new android.util.Size(180, 180), null);
                    if (bm != null) iv.setImageBitmap(bm);
                } catch (Exception e) {}
                iv.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (recording) return;
                        finished = true;
                        Intent out = new Intent();
                        out.putExtra("kind", "media");
                        out.putExtra("mediaId", id);
                        out.putExtra("mime", mime);
                        out.putExtra("name", name);
                        setResult(RESULT_OK, out);
                        finish();
                    }
                });
                thumbs.addView(iv);
                n++;
            }
            try { if (c != null) c.close(); } catch (Exception e) {}
        } catch (Exception e) {}
    }

    private void openCam() {
        release();
        try {
            cam = Camera.open(camId);
        } catch (Exception e) {
            try { cam = Camera.open(0); camId = 0; } catch (Exception e2) { cam = null; }
        }
        /* the sensor's own mounting angle and which way it looks: everything else is derived from
           these two, so the preview and the saved picture can never disagree */
        try {
            android.hardware.Camera.CameraInfo ci = new android.hardware.Camera.CameraInfo();
            android.hardware.Camera.getCameraInfo(camId, ci);
            sensorDeg = ((ci.orientation % 360) + 360) % 360;
            frontCam = ci.facing == android.hardware.Camera.CameraInfo.CAMERA_FACING_FRONT;
        } catch (Exception e) { sensorDeg = 90; frontCam = false; }
    }

    /* how far the screen itself is turned; the camera screen is locked upright, so this is 0 in
       practice, but it is read rather than assumed */
    private int displayDegrees() {
        try {
            int r = getWindowManager().getDefaultDisplay().getRotation();
            if (r == android.view.Surface.ROTATION_90) return 90;
            if (r == android.view.Surface.ROTATION_180) return 180;
            if (r == android.view.Surface.ROTATION_270) return 270;
        } catch (Exception e) {}
        return 0;
    }

    /* the standard Camera1 formula, from the sensor's mounting angle and the screen's turn:
       the preview and the saved file are two answers to the same question, so they cannot disagree.
       the front camera is the mirrored case - that is exactly the 180 that went wrong before. */
    private int previewDegrees() {
        int o = sensorDeg, d = displayDegrees();
        if (frontCam) return (360 - ((o + d) % 360)) % 360;
        return (o - d + 360) % 360;
    }

    /* the file's own angle. the front preview is drawn through the screen's mirror, and a mirror
       turns a rotation the other way round: the preview looks right at one angle while the file
       stored at that same angle comes out 180 out. this is the angle that lands the file upright,
       and the mirror is added on top of it. */
    private int captureDegrees() {
        int o = sensorDeg, d = displayDegrees();
        if (frontCam) return (o - d + 360) % 360;
        return (o + d) % 360;
    }

    /* the biggest picture the sensor offers, up to 12MP, and a preview that keeps its aspect */
    private void startPreview(SurfaceHolder holder) {
        if (cam == null) openCam();
        if (cam == null) { finish(); return; }
        try {
            Camera.Parameters p = cam.getParameters();
            p.setPictureFormat(ImageFormat.JPEG);
            p.setJpegQuality(97);

            Camera.Size pic = null;
            for (Camera.Size sz : p.getSupportedPictureSizes()) {
                long px = (long) sz.width * sz.height;
                if (px > 12000000L) continue;
                if (pic == null || px > (long) pic.width * pic.height) pic = sz;
            }
            if (pic != null) p.setPictureSize(pic.width, pic.height);

            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            double want = (double) Math.max(dm.widthPixels, dm.heightPixels) / Math.min(dm.widthPixels, dm.heightPixels);
            Camera.Size prev = null;
            double bestDiff = 99;
            for (Camera.Size sz : p.getSupportedPreviewSizes()) {
                double a = (double) Math.max(sz.width, sz.height) / Math.min(sz.width, sz.height);
                double diff = Math.abs(a - want);
                if (sz.width > 1920) diff += 0.15;          /* keep it smooth */
                if (diff < bestDiff) { bestDiff = diff; prev = sz; }
            }
            if (prev != null) {
                p.setPreviewSize(prev.width, prev.height);
                fitPreview(prev.width, prev.height);
            }

            try {
                java.util.List<String> fm = p.getSupportedFocusModes();
                if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                else if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_AUTO)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
            } catch (Exception e) {}
            try { p.setFlashMode(flashMode); } catch (Exception e) {}

            cam.setParameters(p);
            cam.setDisplayOrientation(previewDegrees());
            cam.setPreviewDisplay(holder);
            cam.startPreview();
        } catch (Exception e) { finish(); }
    }

    /* the preview keeps the sensor's aspect: no stretching, black bars where needed */
    private void fitPreview(int pw, int ph) {
        try {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            double camAspect = (double) Math.max(pw, ph) / Math.min(pw, ph);
            int w = dm.widthPixels;
            int hgt = (int) Math.round(w * camAspect);
            if (hgt > dm.heightPixels) { hgt = dm.heightPixels; w = (int) Math.round(hgt / camAspect); }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, hgt);
            lp.gravity = Gravity.CENTER;
            surface.setLayoutParams(lp);
        } catch (Exception e) {}
    }

    private void reopen() {
        release();
        openCam();
        startPreview(surface.getHolder());
    }

    private File outFile(String prefix, String ext) throws Exception {
        File dir = new File(getCacheDir(), "cam");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, prefix + System.currentTimeMillis() + ext);
    }

    /* the picture the camera hands over is the sensor's own frame. it is turned upright by the very
       number the preview was turned by, and then, for the front camera only, flipped sideways so the
       saved picture is exactly the one he was looking at. EXIF is never read: the file is ours. */
    private File fixPhoto(File f) {
        int rot = captureDegrees();
        boolean front = frontCam;
        if (!front && rot == 0) return f;
        Bitmap src = null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try { src = BitmapFactory.decodeFile(f.getAbsolutePath(), o); }
            catch (OutOfMemoryError e1) { o.inSampleSize = 2; src = BitmapFactory.decodeFile(f.getAbsolutePath(), o); }
            if (src == null) return f;
            Matrix m = new Matrix();
            m.postRotate(rot);                 /* 1. upright: the same angle the preview uses */
            if (front) m.postScale(-1f, 1f);   /* 2. the mirror, once, after the rotation */
            Bitmap out = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
            File f2 = new File(f.getParentFile(), "m" + f.getName());
            FileOutputStream fo = new FileOutputStream(f2);
            out.compress(Bitmap.CompressFormat.JPEG, 95, fo);
            fo.flush();
            fo.close();
            int ow = out.getWidth(), oh = out.getHeight();
            int sw = src.getWidth(), sh = src.getHeight();
            lastDiag = (front ? "front" : "back") + "  sensor=" + sensorDeg + "  rot=" + rot
                    + (front ? "  mirror=1" : "  mirror=0") + "  disp=" + displayDegrees() + "  in=" + sw + "x" + sh
                    + "  out=" + ow + "x" + oh;
            try { if (out != src) out.recycle(); } catch (Throwable t) {}
            try { src.recycle(); } catch (Throwable t) {}
            /* read the new file back before handing it over: a half-written picture is never sent */
            BitmapFactory.Options chk = new BitmapFactory.Options();
            chk.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f2.getAbsolutePath(), chk);
            if (chk.outWidth == ow && chk.outHeight == oh && chk.outWidth > 0) {
                try { f.delete(); } catch (Exception e) {}
                return f2;
            }
            try { f2.delete(); } catch (Exception e) {}
        } catch (Throwable t) {}
        return f;
    }

    private void showDiag() {
        if (diag == null) return;
        String t = lastDiag;
        if (t.length() == 0) t = (frontCam ? "front" : "back") + "  sensor=" + sensorDeg + "  rot=" + captureDegrees()
                + (frontCam ? "  mirror=1" : "  mirror=0") + "  disp=" + displayDegrees() + "  (no picture yet)";
        diag.setText(t);
        diag.setVisibility(View.VISIBLE);
        h.postDelayed(new Runnable() { public void run() { if (diag != null) diag.setVisibility(View.GONE); } }, 12000);
    }

    private void shootPhoto() {
        if (cam == null || busy || recording) return;
        busy = true;
        try {
            /* the frame comes out exactly as the sensor saw it: the turning happens in one place,
               fixPhoto(), with the same number the preview uses */
            try {
                android.hardware.Camera.Parameters pp = cam.getParameters();
                pp.setRotation(0);
                cam.setParameters(pp);
            } catch (Exception e) {}
            cam.takePicture(null, null, new Camera.PictureCallback() {
                public void onPictureTaken(byte[] data, Camera camera) {
                    busy = false;
                    try {
                        File f = outFile("p", ".jpg");
                        FileOutputStream fo = new FileOutputStream(f);
                        fo.write(data);
                        fo.close();
                        f = fixPhoto(f);
                        deliver(f.getAbsolutePath(), "image");
                    } catch (Exception e) {
                        setResult(RESULT_CANCELED);
                        finish();
                    }
                }
            });
        } catch (Exception e) {
            busy = false;
            finish();
        }
    }

    private void startVideo() {
        if (cam == null || recording) return;
        try {
            File f = outFile("v", ".mp4");
            videoPath = f.getAbsolutePath();
            /* the size and the bitrate are read while the camera still belongs to us: after
               unlock() the parameters are no longer reliable, and that is how the recording fell
               back to a soft 480p */
            int vw = 0, vh = 0;
            try {
                Camera.Parameters cp0 = cam.getParameters();
                cp0.setRecordingHint(true);
                cam.setParameters(cp0);
                int capPx = videoTry >= 2 ? 1920 * 1080 : (videoTry == 1 ? 1280 * 720 : 848 * 480);
                java.util.List<Camera.Size> list = cp0.getSupportedVideoSizes();
                if (list == null || list.isEmpty()) list = cp0.getSupportedPreviewSizes();
                for (Camera.Size sz : list) {
                    long px = (long) sz.width * sz.height;
                    if (px > capPx) continue;
                    if (px > (long) vw * vh) { vw = sz.width; vh = sz.height; }
                }
            } catch (Exception e) {}
            try { cam.stopPreview(); } catch (Exception e) {}
            cam.unlock();
            rec = new MediaRecorder();
            rec.setCamera(cam);
            rec.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
            rec.setVideoSource(MediaRecorder.VideoSource.CAMERA);
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            rec.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            rec.setOutputFile(videoPath);
            try {
                if (vw > 0 && vh > 0) {
                    rec.setVideoSize(vw, vh);
                    long px = (long) vw * vh;
                    /* sharp at every size: 1080p ~9 Mbps, 720p ~6, 480p ~3 */
                    rec.setVideoEncodingBitRate((int) (px >= 1920L * 1080L ? 9000000 : (px >= 1280L * 720L ? 6000000 : (px >= 848L * 480L ? 3000000 : 2000000))));
                }
                rec.setVideoFrameRate(30);
                rec.setAudioEncodingBitRate(128000);
                rec.setAudioSamplingRate(44100);
            } catch (Exception e) {}
            /* the sensor records in its own orientation: without this the file plays sideways.
               it is the same number the photo is turned by, so the editor, the other phone and the
               gallery all show the same picture the camera showed. */
            try { rec.setOrientationHint(captureDegrees()); } catch (Exception e) {}
            rec.prepare();
            rec.start();
            recording = true;
            recT0 = System.currentTimeMillis();
            timer.setVisibility(View.VISIBLE);
            h.post(tick);
        } catch (Exception e) {
            recording = false;
            cleanupRec();
            try { cam.lock(); cam.startPreview(); } catch (Exception e2) {}
            /* the phone refused this size: come back one step lower rather than lose the video */
            if (videoTry > 0) {
                videoTry--;
                try { new File(videoPath).delete(); } catch (Exception e3) {}
                h.post(new Runnable() { public void run() { startVideo(); } });
            }
        }
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!recording) return;
            long s = (System.currentTimeMillis() - recT0) / 1000;
            timer.setText(String.format("%02d:%02d", s / 60, s % 60));
            long limit = 120;
            if (s >= limit) { stopVideo(); return; }
            h.postDelayed(this, 500);
        }
    };

    private void stopVideo() {
        if (!recording) return;
        recording = false;
        h.removeCallbacks(tick);
        timer.setVisibility(View.GONE);
        try { rec.stop(); } catch (Exception e) {
            cleanupRec();
            try { cam.lock(); cam.startPreview(); } catch (Exception e2) {}
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        cleanupRec();
        videoTry = 2;
        try { cam.lock(); Camera.Parameters cp1 = cam.getParameters(); cp1.setRecordingHint(false); cam.setParameters(cp1); } catch (Exception e) {}
        if (videoPath != null && new File(videoPath).length() > 0) deliver(videoPath, "video");
        else { setResult(RESULT_CANCELED); finish(); }
    }

    private void cleanupRec() {
        try { if (rec != null) rec.release(); } catch (Exception e) {}
        rec = null;
    }

    private void deliver(String path, String kind) {
        finished = true;
        Intent out = new Intent();
        out.putExtra("path", path);
        out.putExtra("kind", kind);
        setResult(RESULT_OK, out);
        finish();
    }

    private void release() {
        try {
            if (cam != null) { cam.stopPreview(); cam.release(); }
        } catch (Exception e) {}
        cam = null;
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (recording) {
            recording = false;
            h.removeCallbacks(tick);
            try { rec.stop(); } catch (Exception e) {}
            cleanupRec();
            try { new File(videoPath).delete(); } catch (Exception e) {}
        }
        release();
        if (!finished) { setResult(RESULT_CANCELED); finish(); }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        release();
        cleanupRec();
    }
}
