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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/* the app's own camera screen, at their numbers: close and flash on top, the duration in the
   middle, and one row of gallery / shutter / switch over a mode bar (StandardCameraHud.kt,
   MediaCaptureScreen.kt). */
public class CameraActivity extends Activity {

    private SurfaceView surface;
    private Camera cam;
    private MediaRecorder rec;
    private int camId = 0;
    /* one capture button, the way Signal's camera has it: tap = photo, hold = clip.
       held is true while a finger is the only thing keeping the clip alive; locked is set when
       the finger dragged far enough up to leave the clip running on its own. */
    private boolean held = false, locked = false;
    private CaptureButtonView shot;
    private TextView lockChip;
    private boolean busy = false;
    private boolean finished = false;
    private boolean recording = false;
    private String videoPath = "";
    private int videoTry = 2;          /* 2 = 1080p, 1 = 720p, 0 = 480p */
    /* two states only, his call: on and off. no auto. the camera opens with the flash ON - his
       report was that it did not open with the flash at all. */
    private String flashMode = Camera.Parameters.FLASH_MODE_ON;

    private ImageView flashBtn, closeBtn, galleryBtn, flip;
    private View shutterVeil;   /* their shutter flash: black over the preview, in 50ms, out 200ms */
    private boolean videoMode = false;
    private android.view.ScaleGestureDetector scaleDet;
    private int zoomMax = 0, zoomNow = 0;
    private TextView zoomChip;
    private TextView diag;              /* long-press the flash icon to see the camera's own numbers */
    private int sensorDeg = 90;
    private int prevW = 0, prevH = 0;   /* the preview size the surface was fitted to */
    private boolean frontCam = false;
    private String lastDiag = "";
    private TextView timer;
    private LinearLayout tabs;
    private long recT0 = 0;
    private final android.os.Handler h = new android.os.Handler();

    /* true while a camera screen is where the app is: MainActivity reads it to know that the health
       page it is showing is covering a camera, and that passing the page hands the camera back. It
       goes false the moment this screen finishes, before the page underneath is resumed. */
    private static volatile boolean alive = false;
    static boolean isOpen() { return alive; }

    /* a real leave is covered by the health page and the camera comes back after it is passed;
       wentBackground is set on the stop that follows a leave, coverUp while the page is on top. */
    private boolean wentBackground = false;
    private boolean coverUp = false;

    private String L(String ar, String en) {
        String l = java.util.Locale.getDefault().getLanguage();
        return "ar".equals(l) ? ar : en;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    /* their lock geometry (feature/camera/.../hud/CaptureButton.kt:82-104): the lock is found by
       proximity to the lock button, not by a distance from the shutter. a drag has to carry 8dp
       toward the lock before it counts as heading there, it snaps when it comes within 20dp past
       the lock's own edge, and it only lets go 12dp further out - the hysteresis that stops a thumb
       on the boundary from chattering. a tick on the snap, a long press when the lock takes. */
    private static final float LOCK_SNAP_MARGIN_DP = 20f;
    private static final float LOCK_SNAP_RELEASE_DP = 12f;
    private static final float LOCK_DRAG_SLOP_DP = 8f;
    private float lockDownX = 0f, lockDownY = 0f;
    private boolean lockSnapped = false;

    private boolean lockReach(float rawX, float rawY, float marginDp) {
        if (lockChip == null || lockChip.getVisibility() != View.VISIBLE) return false;
        int[] loc = new int[2];
        lockChip.getLocationOnScreen(loc);
        float m = marginDp * getResources().getDisplayMetrics().density;
        return rawX >= loc[0] - m && rawX <= loc[0] + lockChip.getWidth() + m
                && rawY >= loc[1] - m && rawY <= loc[1] + lockChip.getHeight() + m;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        /* their camera hud, at their measured numbers. close is a 48dp circle 16dp in from the
           top-start corner; the flash sits the same distance in at the top-end and cycles their
           three modes; the recording duration rides top-centre and is only there while a clip runs.
           (StandardCameraHud.kt: TOP_CONTROL_SIZE 48 :102, TOP_CONTROL_MARGIN 16 :105, close
           TopStart :298-309, flash TopEnd :324-341, duration TopCenter :349-355) */
        /* their viewport maths (CameraXFragment.kt:641-657): the preview is a 9:16 box centred in
           the window and the hud lives inside it, so the hud's top edge is the gap the centring
           leaves plus the 16dp control margin, and its bottom edge is the capture margin (128dp on
           a 19.5:9 screen, less the 24dp the 124dp button is bigger than its 76dp ring) less that
           same gap. on a 390x844 window that puts the hud's top 91dp down and its bottom 104dp up
           from the screen edges, and the shutter row 144dp up once its own 40dp is added. */
        int wpx = getResources().getDisplayMetrics().widthPixels;
        int hpx = getResources().getDisplayMetrics().heightPixels;
        float viewportH = wpx / (9f / 16f);
        int gapPx = Math.max(0, (int) ((hpx - viewportH) / 2f));
        int hudBottomPx = Math.max(0, dp(104) - gapPx);
        int rowBottomPx = gapPx + hudBottomPx + dp(40);
        int topPx = gapPx + dp(16);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(0xFF000000);

        surface = new SurfaceView(this);
        frame.addView(surface, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        closeBtn = mkCircleIcon(R.drawable.cam_icon_x, 48, 24);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(48), dp(48));
        clp.gravity = Gravity.TOP | Gravity.START;
        clp.topMargin = topPx;
        clp.leftMargin = dp(16);
        frame.addView(closeBtn, clp);

        flashBtn = mkCircleIcon(R.drawable.cam_icon_flash_on, 48, 24);
        flashBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleFlash(); }
        });
        flashBtn.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { showDiag(); return true; }
        });
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(48), dp(48));
        flp.gravity = Gravity.TOP | Gravity.END;
        flp.topMargin = topPx;
        flp.rightMargin = dp(16);
        frame.addView(flashBtn, flp);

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

        /* the duration, top-centre, shown only while a clip runs */
        timer = new TextView(this);
        timer.setTextColor(0xFFFFFFFF);
        timer.setTextSize(14);
        timer.setPadding(dp(10), dp(4), dp(10), dp(4));
        timer.setBackground(pill(0xCC333333));
        timer.setVisibility(View.GONE);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        tlp.topMargin = topPx;
        frame.addView(timer, tlp);

        /* the bottom row, their split: the gallery thumbnail at the start, the shutter in the
           middle, the camera switch at the end, 40dp in from the sides and the bottom. the shutter
           is a 124dp target with a 76dp ring. (StandardCameraHud.kt:645-660,
           res/values/dimen.xml camera_capture_button_size 124 / camera_capture_image_button_size 76,
           GalleryThumbnailButton.kt 52dp box / 44dp image) */
        FrameLayout row = new FrameLayout(this);
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(124));
        rp.gravity = Gravity.BOTTOM;
        rp.bottomMargin = rowBottomPx;
        row.setPadding(dp(40), 0, dp(40), 0);
        frame.addView(row, rp);

        galleryBtn = mkCircleIcon(R.drawable.cam_icon_album_plus, 52, 44);
        galleryBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (recording) return;
                finished = true;
                setResult(RESULT_OK, new Intent().putExtra("kind", "gallery"));
                finish();
            }
        });
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(dp(52), dp(52));
        glp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        row.addView(galleryBtn, glp);
        loadLatestThumb();

        shot = new CaptureButtonView(this);   /* their own numbers, see CaptureButtonView */
        shot.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (recording) { held = false; locked = false; stopVideo(); return; }
                if (videoMode) { startVideo(); return; }
                shootPhoto();
            }
        });
        shot.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                if (recording || busy) return true;
                held = true; locked = false;
                startVideo();
                return true;
            }
        });
        shot.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent ev) {
                int a = ev.getActionMasked();
                if (a == android.view.MotionEvent.ACTION_DOWN) {
                    lockDownX = ev.getRawX(); lockDownY = ev.getRawY();
                    lockSnapped = false;
                    if (shot != null && !recording) shot.setState(CaptureButtonView.PRESSED);
                }
                if (a == android.view.MotionEvent.ACTION_MOVE && recording && held) {
                    float dx = ev.getRawX() - lockDownX, dy = ev.getRawY() - lockDownY;
                    /* how far the finger has carried toward the lock. below their slop the drag is
                       still the zoom's, so a wandering thumb does not take the lock */
                    boolean heading = Math.abs(dx) + Math.abs(dy) > LOCK_DRAG_SLOP_DP * getResources().getDisplayMetrics().density;
                    if (!locked && heading && lockReach(ev.getRawX(), ev.getRawY(), LOCK_SNAP_MARGIN_DP)) {
                        locked = true;
                        lockSnapped = true;
                        if (lockChip != null) lockChip.setVisibility(View.VISIBLE);
                        if (shot != null) shot.setState(CaptureButtonView.LOCKED);
                        /* their LockSnapHaptic, then their LockHaptic */
                        try { v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); } catch (Exception e) {}
                        try { v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); } catch (Exception e2) {}
                    } else if (locked && !lockReach(ev.getRawX(), ev.getRawY(), LOCK_SNAP_MARGIN_DP + LOCK_SNAP_RELEASE_DP)) {
                        /* further out than the release margin: the lock lets go, the clip runs on held */
                        locked = false;
                        if (lockChip != null) lockChip.setVisibility(View.GONE);
                        if (shot != null) shot.setState(CaptureButtonView.HELD);
                    }
                }
                if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                    if (recording && held && !locked) stopVideo();
                    held = false;
                    lockSnapped = false;
                    if (shot != null && !recording) shot.setState(CaptureButtonView.IDLE);
                }
                return false;
            }
        });
        FrameLayout.LayoutParams shlp = new FrameLayout.LayoutParams(dp(124), dp(124));
        shlp.gravity = Gravity.CENTER;
        row.addView(shot, shlp);

        flip = mkCircleIcon(R.drawable.cam_icon_switch, 48, 24);
        flip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (recording) return;
                camId = (camId == 0) ? 1 : 0;
                reopen();
            }
        });
        FrameLayout.LayoutParams swp = new FrameLayout.LayoutParams(dp(48), dp(48));
        swp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        row.addView(flip, swp);

        /* the lock the finger drags to, so a clip can go on without holding the button */
        lockChip = new TextView(this);
        lockChip.setText("\uD83D\uDD12");
        lockChip.setTextSize(14);
        lockChip.setGravity(Gravity.CENTER);
        lockChip.setVisibility(View.GONE);
        lockChip.setBackground(circle(0x99000000));
        FrameLayout.LayoutParams lcp = new FrameLayout.LayoutParams(dp(34), dp(34));
        lcp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lcp.bottomMargin = rowBottomPx + dp(124) + dp(40);
        frame.addView(lockChip, lcp);

        /* the mode bar, 44dp tall at the bottom-start, its 2dp inset above the 20dp the controls
           sit up from the bottom, a pill with the two capture modes.
           (MediaCaptureScreen.kt:58-61, MediaCaptureModeBar.kt:65, CameraDisplay DISPLAY_19_9
           getToggleBottomMargin 20) */
        tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setBackground(pill(0xCC333333));
        final TextView modePhoto = new TextView(this);
        final TextView modeVideo = new TextView(this);
        android.widget.LinearLayout.LayoutParams mp = new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        mp.leftMargin = dp(20); mp.rightMargin = dp(20);
        modePhoto.setText(L("صورة", "Photo"));
        modeVideo.setText(L("فيديو", "Video"));
        for (TextView t : new TextView[]{modePhoto, modeVideo}) {
            t.setTextSize(14);
            t.setGravity(Gravity.CENTER);
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            t.setPadding(dp(4), 0, dp(4), 0);
        }
        modePhoto.setLayoutParams(new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        modeVideo.setLayoutParams(new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        modePhoto.setPadding(dp(20), 0, dp(20), 0);
        modeVideo.setPadding(dp(20), 0, dp(20), 0);
        modePhoto.setTextColor(0xFFFFFFFF);
        modeVideo.setTextColor(0xB3FFFFFF);
        modePhoto.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (recording) return;
                videoMode = false;
                modePhoto.setTextColor(0xFFFFFFFF);
                modeVideo.setTextColor(0xB3FFFFFF);
            }
        });
        modeVideo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (recording) return;
                videoMode = true;
                modePhoto.setTextColor(0xB3FFFFFF);
                modeVideo.setTextColor(0xFFFFFFFF);
            }
        });
        tabs.addView(modePhoto);
        tabs.addView(modeVideo);
        FrameLayout.LayoutParams mbp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        mbp.gravity = Gravity.BOTTOM | Gravity.START;
        mbp.bottomMargin = dp(22);
        frame.addView(tabs, mbp);

        /* their shutter flash (StandardCameraHud.kt:400-413): the whole frame goes black for the
           shot, in over 50ms and out over 200ms, clipped to the preview's 16dp corners */
        shutterVeil = new View(this);
        android.graphics.drawable.GradientDrawable vg = new android.graphics.drawable.GradientDrawable();
        vg.setColor(0xFF000000);
        vg.setCornerRadius(dp(16));
        shutterVeil.setBackground(vg);
        shutterVeil.setAlpha(0f);
        shutterVeil.setVisibility(View.INVISIBLE);
        frame.addView(shutterVeil, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(frame);

        /* zoom, in the bar's slot above the row: 40dp bottom padding + the 124dp button + 16dp */
        zoomChip = new TextView(this);
        zoomChip.setTextSize(13);
        zoomChip.setTextColor(0xFFFFFFFF);
        zoomChip.setPadding(dp(10), dp(5), dp(10), dp(5));
        zoomChip.setBackground(pill(0xCC333333));
        zoomChip.setVisibility(View.GONE);
        FrameLayout.LayoutParams zlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        zlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        zlp.bottomMargin = rowBottomPx + dp(124) + dp(16);
        frame.addView(zoomChip, zlp);

        scaleDet = new android.view.ScaleGestureDetector(this, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(android.view.ScaleGestureDetector d) {
                if (zoomMax <= 0) return false;
                float step = Math.max(1f, zoomMax / 6f) * (d.getScaleFactor() - 1f);
                applyZoom(Math.round(zoomNow + step));
                return true;
            }
        });
        surface.setClickable(true);
        surface.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent ev) {
                if (scaleDet != null) scaleDet.onTouchEvent(ev);
                return true;
            }
        });

        /* the preview opens with the surface, and again whenever the surface comes back (a return
           from the cover, or the window being rebuilt). without this the screen stayed black until
           the switch was pressed. */
        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            public void surfaceCreated(SurfaceHolder sh) { startPreview(sh); }
            public void surfaceChanged(SurfaceHolder sh, int fmt, int w, int ht) { if (cam != null) startPreview(sh); }
            public void surfaceDestroyed(SurfaceHolder sh) { release(); }
        });

        alive = true;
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
        /* their control background: #CC333333 (feature/camera res/values/colors.xml:8) */
        g.setColor(0xCC333333);
        v.setBackground(g);
        return v;
    }

    private final Runnable hideZoom = new Runnable() { public void run() { if (zoomChip != null) zoomChip.setVisibility(View.GONE); } };

    /* the camera's own zoom steps: 0..getMaxZoom(). shown as 1.0x .. 4.0x like a phone camera */
    private void applyZoom(int z) {
        if (cam == null || zoomMax <= 0) return;
        z = Math.max(0, Math.min(zoomMax, z));
        if (z == zoomNow) return;
        zoomNow = z;
        try {
            Camera.Parameters p = cam.getParameters();
            p.setZoom(z);
            cam.setParameters(p);
        } catch (Exception e) {}
        if (zoomChip != null) {
            float f = 1f + (float) z / (float) zoomMax * 3f;
            zoomChip.setText(String.format(java.util.Locale.US, "%.1fx", f));
            zoomChip.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideZoom);
            h.postDelayed(hideZoom, 1200);
        }
    }

    /* their timing: fade in 50ms, fade out 200ms (StandardCameraHud.kt:403-404) */
    private void shutterFlash() {
        if (shutterVeil == null) return;
        shutterVeil.setVisibility(View.VISIBLE);
        shutterVeil.animate().cancel();
        shutterVeil.setAlpha(0f);
        shutterVeil.animate().alpha(1f).setDuration(50).withEndAction(new Runnable() {
            public void run() {
                if (shutterVeil == null) return;
                shutterVeil.animate().alpha(0f).setDuration(200).withEndAction(new Runnable() {
                    public void run() { if (shutterVeil != null) shutterVeil.setVisibility(View.INVISIBLE); }
                }).start();
            }
        }).start();
    }

    private android.graphics.drawable.GradientDrawable pill(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        g.setCornerRadius(dp(22));
        g.setColor(color);
        return g;
    }

    private android.graphics.drawable.GradientDrawable circle(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    /* the mode the camera will really take: the one asked for when the phone lists it, torch when
       it does not (torch lights the LED for a photo just as FLASH_MODE_ON does), and off as the
       last resort. setParameters throws for an unsupported mode and the flash silently stays off,
       which is what happened before. */
    private String supportedFlash(Camera.Parameters p, String want) {
        try {
            java.util.List<String> sup = p.getSupportedFlashModes();
            if (sup == null || sup.isEmpty()) return Camera.Parameters.FLASH_MODE_OFF;
            if (sup.contains(want)) return want;
            if (!Camera.Parameters.FLASH_MODE_OFF.equals(want) && sup.contains(Camera.Parameters.FLASH_MODE_TORCH))
                return Camera.Parameters.FLASH_MODE_TORCH;
            return Camera.Parameters.FLASH_MODE_OFF;
        } catch (Exception e) { return Camera.Parameters.FLASH_MODE_OFF; }
    }

    private void toggleFlash() {
        if (cam == null) return;
        try {
            Camera.Parameters p = cam.getParameters();
            if (recording) {
                /* a clip has no flash of its own: the light stays on for the whole take */
                flashMode = Camera.Parameters.FLASH_MODE_TORCH.equals(flashMode)
                        ? Camera.Parameters.FLASH_MODE_OFF : Camera.Parameters.FLASH_MODE_TORCH;
            } else if (Camera.Parameters.FLASH_MODE_OFF.equals(flashMode)) {
                flashMode = Camera.Parameters.FLASH_MODE_ON;
            } else if (Camera.Parameters.FLASH_MODE_ON.equals(flashMode)) {
                flashMode = Camera.Parameters.FLASH_MODE_AUTO;
            } else {
                flashMode = Camera.Parameters.FLASH_MODE_OFF;
            }
            flashMode = supportedFlash(p, flashMode);
            p.setFlashMode(flashMode);
            cam.setParameters(p);
            /* their icons, one per mode: FlashOff = symbol_flash_slash_24,
               FlashOn = symbol_flash_24, FlashAuto = symbol_flash_auto_24 (SignalIcons.kt:92-94) */
            flashBtn.setImageResource(Camera.Parameters.FLASH_MODE_OFF.equals(flashMode) ? R.drawable.cam_icon_flash_off
                    : (Camera.Parameters.FLASH_MODE_AUTO.equals(flashMode) ? R.drawable.cam_icon_flash_auto
                    : R.drawable.cam_icon_flash_on));
        } catch (Exception e) {}
    }

    /* the gallery button is the phone's most recent picture, the way their gallery button is
       (GalleryThumbnailButton.kt: a 44dp CENTER_CROP image in a 52dp circle) */
    private void loadLatestThumb() {
        if (galleryBtn == null) return;
        final ImageView target = galleryBtn;
        h.post(new Runnable() {
            public void run() {
                try {
                    Uri coll = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                    Cursor c = getContentResolver().query(coll, new String[]{MediaStore.MediaColumns._ID}, null, null,
                            MediaStore.MediaColumns.DATE_ADDED + " DESC");
                    if (c != null && c.moveToNext()) {
                        long id = c.getLong(0);
                        c.close();
                        final Bitmap bm = getContentResolver().loadThumbnail(ContentUris.withAppendedId(coll, id), new android.util.Size(180, 180), null);
                        if (bm != null) runOnUiThread(new Runnable() {
                            public void run() {
                                target.setPadding(0, 0, 0, 0);
                                target.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                target.setImageBitmap(bm);
                            }
                        });
                    } else if (c != null) c.close();
                } catch (Throwable t) {}
            }
        });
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
            try {
                if (p.isZoomSupported()) {
                    zoomMax = p.getMaxZoom();
                    /* the zoom he set survives a reopen: a new camera starts at 0 */
                    zoomNow = Math.max(0, Math.min(zoomMax, zoomNow));
                    p.setZoom(zoomNow);
                } else { zoomMax = 0; zoomNow = 0; }
            } catch (Exception e) { zoomMax = 0; }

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
                prevW = prev.width; prevH = prev.height;
                fitPreview(prev.width, prev.height);
            }

            try {
                java.util.List<String> fm = p.getSupportedFocusModes();
                if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                else if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_AUTO)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
            } catch (Exception e) {}
            try { flashMode = supportedFlash(p, flashMode); p.setFlashMode(flashMode); } catch (Exception e) {}
            try { if (flashBtn != null) flashBtn.setImageResource(Camera.Parameters.FLASH_MODE_OFF.equals(flashMode) ? R.drawable.cam_flash : R.drawable.cam_flash_on); } catch (Exception e) {}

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
        shutterFlash();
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
                /* Signal records at Quality.HD (720p) in 16:9 - CameraScreenViewModel.kt:616-628.
                   the same target here: 1280x720 if the sensor offers it, else the largest 16:9
                   size under it, so a clip is never 4:3 or a postage stamp. */
                int capPx = 1280 * 720;
                java.util.List<Camera.Size> list = cp0.getSupportedVideoSizes();
                if (list == null || list.isEmpty()) list = cp0.getSupportedPreviewSizes();
                for (Camera.Size sz : list) {
                    long px = (long) sz.width * sz.height;
                    if (px > capPx) continue;
                    boolean wide = Math.abs((double) Math.max(sz.width, sz.height) / Math.min(sz.width, sz.height) - 16.0 / 9.0) < 0.08;
                    boolean bestWide = Math.abs((double) Math.max(vw, vh) / Math.max(1, Math.min(vw, vh)) - 16.0 / 9.0) < 0.08;
                    if (wide && (!bestWide || px > (long) vw * vh)) { vw = sz.width; vh = sz.height; }
                    else if (!bestWide && !wide && px > (long) vw * vh && vw == 0) { vw = sz.width; vh = sz.height; }
                }
            } catch (Exception e) {}
            /* a clip that came out 176x144 is the recorder's own default: it means no size was
               handed to it. fall back to the preview size, and to 720p if even that is unknown. */
            if (vw <= 0 || vh <= 0) { vw = prevW; vh = prevH; }
            if (vw <= 0 || vh <= 0) { vw = 1280; vh = 720; }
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
                if (vw > 0 && vh > 0) rec.setVideoSize(vw, vh);
                /* 4 Mbps is Signal's own 720p ceiling: CameraDependencies.kt,
                   DEFAULT_MAX_VIDEO_BITRATE_BPS = 4_000_000. 30 fps is CameraX's default rate. */
                rec.setVideoEncodingBitRate(4000000);
                rec.setVideoFrameRate(30);
                /* audio follows CameraX's defaults: AAC LC, 48 kHz mono */
                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                rec.setAudioEncodingBitRate(96000);
                rec.setAudioSamplingRate(48000);
                rec.setAudioChannels(1);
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
            /* their held state: the shape stays at the pressed size and turns their red over 200ms */
            if (shot != null) shot.setState(CaptureButtonView.HELD);
            /* the switch goes while a clip runs, the way theirs hides it */
            if (flip != null) flip.setVisibility(View.INVISIBLE);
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
        held = false; locked = false;
        h.removeCallbacks(tick);
        timer.setVisibility(View.GONE);
        if (lockChip != null) lockChip.setVisibility(View.GONE);
        if (shot != null) shot.setState(CaptureButtonView.IDLE);
        if (flip != null) flip.setVisibility(View.VISIBLE);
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
    protected void onResume() {
        super.onResume();
        /* back from a real leave: the health page goes up over the camera first, and the camera is
           handed back only after that page is passed */
        if (wentBackground) { wentBackground = false; raiseCover(); return; }
        coverUp = false;
        if (cam == null && surface != null && surface.getHolder().getSurface() != null) reopen();
    }

    @Override
    protected void onStop() {
        super.onStop();
        /* stopped and not finishing is a leave: the next resume is covered. a stop caused by the
           cover itself is not a leave. */
        if (!isFinishing() && !coverUp) wentBackground = true;
    }

    /* the health page over this screen, at the app's own cover. it is the same page the app shows
       on every other return, with the chat locked behind it, so the way in is the five taps or the
       PIN and nothing new. */
    private void raiseCover() {
        coverUp = true;
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
        } catch (Exception e) {
            /* no cover could be raised: the camera comes back rather than a black window */
            coverUp = false;
            if (cam == null) { try { reopen(); } catch (Exception e2) {} }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (isFinishing()) alive = false;
        if (recording) {
            recording = false;
            h.removeCallbacks(tick);
            try { rec.stop(); } catch (Exception e) {}
            cleanupRec();
            try { new File(videoPath).delete(); } catch (Exception e) {}
        }
        release();
        /* a leave no longer ends the camera: the health page covers it and he comes back to it.
           the close button, back, a delivered file and the gallery trip still finish it. */
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        alive = false;
        release();
        cleanupRec();
    }
}
