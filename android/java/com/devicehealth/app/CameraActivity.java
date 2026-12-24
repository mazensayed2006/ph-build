package com.devicehealth.app;

import android.Manifest;
import android.content.Intent;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.activity.ComponentActivity;
import androidx.compose.ui.platform.ComposeView;
import androidx.lifecycle.ViewModelProvider;

import org.signal.camera.CameraScreenViewModel;

import java.io.File;

/* OURS, not theirs.
 *
 * The screen that hosts their camera. Everything drawn is theirs - their CameraScreen, their
 * CameraScreenViewModel, their StandardCameraHud, at their numbers - and this class owns only what
 * their host app owns: the window, the file handed back to the chat, the audio permission, and the
 * health page cover. The old hand-drawn camera (android.hardware.Camera, our own buttons) is gone.
 *
 * The result contract is the one MainActivity already reads: "path" plus "kind" (photo / video),
 * and "kind" = gallery for the gallery trip. */
public class CameraActivity extends ComponentActivity implements OurCameraSink {

    private static final int REQ_AUDIO = 4321;

    /* true while a camera screen is where the app is: MainActivity reads it to know that the health
       page it is showing is covering a camera, and that passing the page hands the camera back. */
    private static volatile boolean alive = false;
    static boolean isOpen() { return alive; }

    /* a real leave is covered by the health page and the camera comes back after it is passed;
       wentBackground is set on the stop that follows a leave, coverUp while the page is on top. */
    private boolean wentBackground = false;
    private boolean coverUp = false;

    private CameraScreenViewModel vm;
    private File dir;
    private boolean delivered = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        /* a switched-off area closes before it builds anything (android/FEATURE-FLAGS.md) */
        if (FeatureFlags.guard(this, FeatureFlags.MEDIA_PICKER)) {
          return;
        }
        Recents.on(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        ComposeView compose = new ComposeView(this);
        root.addView(compose, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        /* their two dependency objects, answered by us (see OurCameraWiring.kt) */
        OurCameraWiring.install(getApplication());

        vm = new ViewModelProvider(this).get(CameraScreenViewModel.class);
        dir = new File(getCacheDir(), "camera");
        dir.mkdirs();

        OurCameraHost.attach(
                compose, this, vm, this, dir,
                R.string.camera_error_capture, R.string.camera_error_processing);

        alive = true;
    }

    /* ---------- what their camera tells us ---------- */

    @Override
    public void photoSaved(File file) { deliver(file, "photo"); }

    @Override
    public void videoSaved(File file) { deliver(file, "video"); }

    @Override
    public void closeRequested() { finish(); }

    @Override
    public void galleryRequested() {
        setResult(RESULT_OK, new Intent().putExtra("kind", "gallery"));
        finish();
    }

    @Override
    public void audioPermissionNeeded() {
        try {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
        } catch (Exception e) {
            /* no dialog could be raised: a clip without sound beats a dead button */
        }
    }

    private void deliver(final File file, final String kind) {
        if (file == null || !file.exists() || file.length() == 0) return;
        runOnUiThread(new Runnable() {
            public void run() {
                if (delivered || isFinishing()) return;
                delivered = true;
                Intent out = new Intent();
                out.putExtra("path", file.getAbsolutePath());
                out.putExtra("kind", kind);
                setResult(RESULT_OK, out);
                finish();
            }
        });
    }

    /* ---------- the cover, unchanged from the screen this replaces ---------- */

    @Override
    protected void onResume() {
        super.onResume();
        Recents.show(this);
        /* back from a real leave: the health page goes up over the camera first, and the camera is
           handed back only after that page is passed */
        if (wentBackground) { wentBackground = false; raiseCover(); return; }
        coverUp = false;
    }

    @Override
    protected void onStop() {
        super.onStop();
        /* stopped and not finishing is a leave: the next resume is covered. a stop caused by the
           cover itself is not a leave. */
        if (!isFinishing() && !coverUp) wentBackground = true;
    }

    private void raiseCover() {
        coverUp = true;
        try {
            Intent i = NativeHealth.openIntent(this);
            i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
        } catch (Exception e) {
            coverUp = false;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Recents.hide(this);
        if (isFinishing()) alive = false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        alive = false;
    }
}
