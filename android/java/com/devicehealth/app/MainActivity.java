package com.devicehealth.app;

import com.devicehealth.app.passkey.PasskeyCallback;
import com.devicehealth.app.passkey.PasskeyOutcome;
import com.devicehealth.app.passkey.PasskeyState;
import com.devicehealth.app.passkey.PasskeyStateCallback;
import com.devicehealth.app.passkey.Passkeys;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.PowerManager;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.content.ContentUris;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.graphics.BitmapFactory;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.os.StatFs;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.json.JSONObject;

public class MainActivity extends Activity {

    /* the phone's language, asked in one place: a dialog on an English phone must not open in
       Arabic. Same shape as MediaPickerActivity.L and VideoEditActivity.L, which take both
       halves; this one answers yes or no for the call sites that already hold both strings. */
    private static boolean ar() {
        return java.util.Locale.getDefault().getLanguage().startsWith("ar");
    }

  /**
   * OURS. The ported conversation fragment calls this when its first render has settled. Their activity
   * used the same signal to finish a postponed shared-element transition; ours has no such transition,
   * so there is nothing to finish - the method exists so their code has somewhere to call.
   */
  public void onFirstRender() {
  }

    /* OURS, not theirs: their ported screens return to the app root with these intents.
       In their app the root is their MainActivity; here it is this activity. */
    public static Intent clearTop(Context context) {
        return new Intent(context, MainActivity.class)
            .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    /* OURS: same root intent; our app has no list/detail pane to drop. */
    public static Intent clearTopAndExitDetail(Context context) {
        return clearTop(context);
    }
    static final String BASE = Endpoints.BASE;

    /** True only for our own page: the phone's camera, microphone and location go nowhere else. */
    static boolean isOurOrigin(String origin) {
        if (origin == null) return false;
        String host = Uri.parse(origin).getHost();
        String ours = Uri.parse(BASE).getHost();
        return host != null && ours != null && host.equalsIgnoreCase(ours);
    }
    static final int REQ_FILE = 1001;
    static final int REQ_EDIT = 1100;
    static final int REQ_MIC = 1002;
    static final int REQ_NOTIF = 1003;
    static final int REQ_LOC = 1004;
    static final int REQ_CONTACT = 1005;
    static final int REQ_CPERM = 1006;
    static final int REQ_CAM = 1007;
    static final int REQ_MEDIA = 1008;
    static final int REQ_MIC_ASK = 1009;
    private android.media.MediaRecorder recorder;
    private long recStart = 0;
    private String recPath = "";
    private long recPausedAt = 0;
    private long recPausedTotal = 0;
    private int recPeak = 0;
    private FrameLayout root;
    Bridge bridge;
    private FrameLayout camLayer;
    private Camera hwCam;
    private int camId = 0;
    private boolean camBusy = false;
    static final int REQ_CAM_UI = 1010;
    static final int REQ_GAL = 1012;
    static final int REQ_SAVE = 1013;
    static final int REQ_CAM_ACT = 1011;
    static final int REQ_MULTI = 1012;
    static final int REQ_PICK = 1020;
    static final int REQ_VEDIT = 1021;
    static final int REQ_LOGIN = 1022;

    /* OURS: the native health screen. It is opened for a result because it hands two things back -
       the ⋮ (settings) and the five taps (the chat's gate) - and because back on it leaves the app.
       healthOpen keeps a second start from stacking another copy; fromHealth marks the one resume
       that is not a return to the app (see onResume). */
    private boolean healthOpen;

    /* Which app screen he was on, so a return can put him back there instead of on the page.
       One switch: REOPEN_NATIVE off leaves every return on the page, exactly as before. */
    static final boolean REOPEN_NATIVE = true;
    private static String lastNative = "";
    private static long lastNativeAt = 0L;

    /** Called by each opener below: this is where he is now. */
    private static void noteNative(String name) {
        lastNative = name == null ? "" : name;
        lastNativeAt = System.currentTimeMillis();
    }
    private boolean fromHealth;

    WebView web;
    TextView cover;
    TextView openingText;
    /* what is on top of the page until the page has drawn something: the page is fetched from the
       network, and an empty WebView shows only its own background - a black screen for as long as
       the network takes. This is drawn over that, and taken away the moment the page is ready. */
    android.widget.LinearLayout opening;
    boolean pageReady;
    ValueCallback<Uri[]> filePathCallback;
    PermissionRequest pendingPerm;
    GeolocationPermissions.Callback pendingGeo;
    String pendingGeoOrigin;
    boolean skipReset = false;
    boolean pickAfterPerm = false;

    /* the page was asked to open its own chat because the native host could not: set from the
       intent the host (or ChatEntry) starts this activity with, cleared once the page has it */
    boolean pendingWebChat = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Recents.on(this);   /* API 33+: an icon in the switcher, not the page */
        pendingWebChat = b != null && b.getBoolean(EXTRA_OPEN_WEB_CHAT, false);
        root = new FrameLayout(this);
        web = new WebView(this);
        web.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        /* the page's own background, night and day (res/values/colors.xml: bg) */
        web.setBackgroundColor(getResources().getColor(R.color.bg, getTheme()));
        root.addView(web);

        /* a plain cover that sits over the page: if the system ever snapshots this window
           while the app is in the background, the thumbnail is this and never the chat */
        cover = new TextView(this);
        cover.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cover.setBackgroundColor(getResources().getColor(R.color.bg, getTheme()));
        cover.setTextColor(getResources().getColor(R.color.signal_colorOnSurfaceVariant, getTheme()));
        cover.setTextSize(16);
        cover.setGravity(android.view.Gravity.CENTER);
        cover.setText("Device Health");
        cover.setVisibility(View.GONE);
        root.addView(cover);

        /* the last crash, before anything else is shown: it is the only way the reason survives a
           dead process on a phone with no log */
        try {
            if (Crash.has(this)) startActivity(new Intent(this, CrashActivity.class));
        } catch (Throwable t) {
            android.util.Log.w("MainActivity", "the crash screen did not open", t);
        }

        opening = new android.widget.LinearLayout(this);
        opening.setOrientation(android.widget.LinearLayout.VERTICAL);
        opening.setGravity(android.view.Gravity.CENTER);
        opening.setBackgroundColor(getResources().getColor(R.color.bg, getTheme()));
        opening.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        openingText = new TextView(this);
        openingText.setTextColor(getResources().getColor(R.color.signal_colorOnSurfaceVariant, getTheme()));
        openingText.setTextSize(16);
        openingText.setGravity(android.view.Gravity.CENTER);
        openingText.setText(R.string.native_open_waiting);
        opening.addView(openingText);
        root.addView(opening);
        /* nothing waits forever: after eight seconds the cover says so and offers the retry, which
           is the difference between a slow page and a page that will never arrive */
        opening.postDelayed(new Runnable() {
            public void run() {
                if (pageReady || opening == null) return;
                openingText.setText(R.string.native_open_slow);
                opening.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        try {
                            openingText.setText(R.string.native_open_waiting);
                            opening.setOnClickListener(null);
                            if (web != null) web.reload();
                        } catch (Throwable t) {}
                    }
                });
            }
        }, 8000);

        setContentView(root);

        /* Android 13+: no Recents screenshot of this app at all */
        if (Build.VERSION.SDK_INT >= 33) {
            try { setRecentsScreenshotEnabled(false); } catch (Throwable t) {}
        }

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        // use the device's own font family so the OEM face (MiSans / vivo Sans) is what renders
        s.setStandardFontFamily("sans-serif");
        s.setSansSerifFontFamily("sans-serif");
        s.setSerifFontFamily("sans-serif");
        s.setFixedFontFamily("monospace");
        s.setMinimumFontSize(8);
        s.setTextZoom(100);
        try {
            if (Build.VERSION.SDK_INT >= 26) web.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_YES);
        } catch (Exception e) {}

        web.setWebViewClient(new WebViewClient() {
            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                try {
                    if (r != null && r.getUrl() != null && "local.invalid".equals(r.getUrl().getHost())) {
                        android.webkit.WebResourceResponse res = serveLocalFile(r);
                        if (res != null) return res;
                    }
                } catch (Throwable t) {}
                return super.shouldInterceptRequest(v, r);
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String h = u.getHost();
                /* only our own page loads here; a link someone taps opens in the browser instead */
                if (h != null && h.equalsIgnoreCase(Uri.parse(BASE).getHost())) return false;
                String scheme = u.getScheme();
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) {}
                }
                return true;
            }
            @Override
            public void onPageFinished(WebView v, String url) {
                super.onPageFinished(v, url);
                pageReady = true;
                if (opening != null) opening.setVisibility(View.GONE);
                /* the document is here: back to the normal cache for everything it loads next */
                try { v.getSettings().setCacheMode(android.webkit.WebSettings.LOAD_DEFAULT); } catch (Throwable t) {}
                /* a cold start that is already a fallback: the page can only take the request
                   once its script is there */
                if (pendingWebChat) { pendingWebChat = false; askWebChat(); }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                /* OURS, matching theirs: their File tile opens the system document picker itself
                   (DocumentsUI with Recent and the Images/Audio/Videos/Docs filters), not a chooser
                   wrapped around a get-content. ACTION_OPEN_DOCUMENT is that screen, and it keeps a
                   grant we can read the picked file with. */
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                /* follow the picker's own accept list: the gallery offers photos and video, the
                   document picker offers everything (PDF, docs, zip ...) */
                String[] acc = null;
                try { acc = p.getAcceptTypes(); } catch (Exception e) {}
                i.setType("*/*");
                if (acc != null && acc.length > 0) {
                    java.util.ArrayList<String> keep = new java.util.ArrayList<String>();
                    for (String a : acc) {
                        if (a == null) continue;
                        String t = a.trim();
                        if (t.length() == 0 || t.equals("*/*")) { keep.clear(); break; }
                        keep.add(t);
                    }
                    if (!keep.isEmpty()) i.putExtra(Intent.EXTRA_MIME_TYPES, keep.toArray(new String[0]));
                }
                try {
                    boolean many = false;
                    try { many = p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE; } catch (Exception ignored) {}
                    if (many) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    skipReset = true;
                    startActivityForResult(i, REQ_FILE);
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
            }

            /* sharing the current location needs the device permission; ask for it here */
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                if (!isOurOrigin(origin)) {
                    cb.invoke(origin, false, false);
                    return;
                }
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    cb.invoke(origin, true, true);
                    return;
                }
                pendingGeo = cb;
                pendingGeoOrigin = origin;
                skipReset = true;
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                if (!isOurOrigin(request.getOrigin() == null ? null : request.getOrigin().toString())) {
                    request.deny();
                    return;
                }
                boolean audio = false, video = false;
                for (String r : request.getResources()) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) audio = true;
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) video = true;
                }
                /* the in-app camera and the voice notes run inside the page: both are granted here */
                if (video && !audio) {
                    if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        request.grant(request.getResources());
                    } else {
                        pendingPerm = request;
                        skipReset = true;
                        requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM);
                    }
                    return;
                }
                if (!audio) { request.deny(); return; }
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    request.grant(request.getResources());
                } else {
                    pendingPerm = request;
                    skipReset = true;
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                }
            }
        });

        bridge = new Bridge();
        web.addJavascriptInterface(bridge, "PhoneHealthBridge");

        /* the page comes over the network, so a new build must not run the copy the WebView still
           holds: without this an English phone kept the Arabic login screen of an older build
           until the cache expired. The version makes every install ask for its own page. */
        /* The document is fetched from the network every open, and only the document: the
           version code in the query does not change when the page does, so it was never a cache
           barrier. The mode is put back in onPageFinished, so the pictures, fonts and the rest of
           the assets still come from the WebView's cache and the load stays quick. */
        try { web.getSettings().setCacheMode(android.webkit.WebSettings.LOAD_NO_CACHE); } catch (Throwable t) {}
        if (!startupLogged) { startupLogged = true; fallback(this, "startup page load"); }
        web.loadUrl(BASE + "?v=" + BuildConfig.VERSION_CODE);

        // bring the monitoring service up as soon as the app is opened, so it is running
        // before the user ever leaves the app (the web layer refreshes the token later)
        try {
            String tok = getSharedPreferences("ph", MODE_PRIVATE).getString("token", "");
            if (tok != null && tok.length() >= 10) {
                WatchService.start(this);
                WatchService.scheduleAlarm(this);
                DrainReceiver.schedule(this);
            }
        } catch (Exception e) {}

        /* OURS: the app opens on the health screen, and that screen is the native one when this
           build has it. Started here rather than from the page so it is the first thing on screen
           instead of a flash of the page's copy; the page loads underneath and stays the fallback.
           A launch that is already headed for the chat skips it. */
        if (!pendingWebChat) {
            try {
                if (NativeHealth.start(this)) {
                    healthOpen = true;
                    fromHealth = true;
                    noteNative("health");
                }
            } catch (Throwable t) {
                android.util.Log.w("MainActivity", "the native health screen did not start", t);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        WatchService.appVisible = true;
        /* opening the app is the same as reading: drop the one pending notification */
        try { WatchService.clearMessageNotification(this); } catch (Exception e) {}
        /* back in front: the window is visible to the user again, so screenshots work normally */
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Exception e) {}
        if (cover != null) cover.setVisibility(View.GONE);
        try { if (web != null) web.setVisibility(View.VISIBLE); } catch (Exception e) {}
        /* a PIN set from the settings screen (no page behind it) is pushed into the page's own
           storage here, the first time the page is in front again */
        try { PinWebMirror.pushPending(this, web); } catch (Throwable t) {}
        /* THE DOOR. The lock's own comment says it is asked on every open, and the call that does
           it belongs here: without it the PIN was asked only when the page decided to, which is
           why the app opened on the health screen and the username and password came back instead
           of the PIN. gate() makes every decision itself (armed, already asking, no record on this
           phone), so this is one line and no second lock. */
        try { PinActivity.gate(this); } catch (Throwable t) {}
        /* back from our own picker / permission dialog: the screen he was on has to come back,
           never the health screen. skipReset only suppresses the reset, not the restore. */
        boolean returning = skipReset;
        skipReset = false;
        /* back from the native health screen is not a return to the app: the page is still on its
           own health screen underneath, and asking it to resume would put the health screen back up
           and start the native one again - a back button that never leaves the app */
        boolean backFromHealth = fromHealth;
        fromHealth = false;
        if (!backFromHealth) healthOpen = false;
        if (web != null && !backFromHealth) web.evaluateJavascript("window.__phResume && window.__phResume();", null);
        /* a camera screen is the place the app is in: the health page here is covering it, so
           passing the page hands the camera back instead of opening the chat in front of it */
        if (web != null) {
            if (CameraActivity.isOpen()) web.evaluateJavascript("window.__phCameraCover && window.__phCameraCover();", null);
            else web.evaluateJavascript("window.__phCameraClear && window.__phCameraClear();", null);
        }
        if (returning) return;
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        if (web != null) {
            int m = cfg.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
            web.setBackgroundColor(getResources().getColor(R.color.bg, getTheme()));
            web.evaluateJavascript("window.__phTheme && window.__phTheme();", null);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        WatchService.appVisible = false;
        /* leaving the foreground: blank the Recents thumbnail right now (FLAG_SECURE only while
           paused, so a screenshot the user takes inside the app still works), and put the cover
           over the page in case the snapshot is taken before the web layer repaints */
        try { getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Exception e) {}
        if (cover != null) cover.setVisibility(View.VISIBLE);
        /* a native screen is in front: the page is not drawn at all, so the two can never be seen
           over each other - not during a transition, not under a dialog */
        try { if (web != null) web.setVisibility(View.INVISIBLE); } catch (Exception e) {}
        if (skipReset) return;
        // hide the hidden screen right away so Recents never shows it, but keep a grace record
        // so a system overlay (autofill sheet, keyboard, permission dialog) can be restored
        if (web != null) web.evaluateJavascript("window.__phPause && window.__phPause();", null);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // a real move to background: drop the grace record, the reset stands.
        // Our own camera / gallery / contact picker also stops this activity, and that is not
        // leaving the app: the grace record stays, so the chat is still there on the way back.
        if (skipReset) return;
        if (web != null) web.evaluateJavascript("window.__phStopped && window.__phStopped();", null);
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        if (skipReset) return;
        if (web != null) web.evaluateJavascript("window.__phHome && window.__phHome();", null);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getBooleanExtra("reset_home", false) && web != null) {
            web.evaluateJavascript("window.__phHome && window.__phHome();", null);
        }
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_WEB_CHAT, false)) askWebChat();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_MIC_ASK) {
            try {
                boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
                /* the answer is the app's now, not only the page's: a native screen reads the same
                   record instead of asking the WebView what happened */
                NativeMedia.setMic(MainActivity.this, ok);
                if (web != null) web.evaluateJavascript("window.__phMicReady && window.__phMicReady(" + ok + ");", null);
            } catch (Exception e) {}
        }
        if (code == REQ_MEDIA) {
            try {
                NativeMedia.setMedia(MainActivity.this, true);
                if (web != null) web.evaluateJavascript("window.__phMediaReady && window.__phMediaReady();", null);
            } catch (Exception e) {}
            if (pickAfterPerm) {
                pickAfterPerm = false;
                boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
                if (ok) {
                    try {
                        skipReset = true;
                        startActivityForResult(new Intent(MainActivity.this, MediaPickerActivity.class), REQ_PICK);
                    } catch (Throwable t) {}
                }
            }
        }
        if (code == REQ_CPERM) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
                try {
                    skipReset = true;
                    startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_CONTACT);
                } catch (Exception e) {}
            }
        }
        if (code == REQ_LOC && pendingGeo != null) {
            boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            try { pendingGeo.invoke(pendingGeoOrigin, ok, true); } catch (Exception e) {}
            pendingGeo = null;
            pendingGeoOrigin = null;
        }
        if (code == REQ_CAM_UI) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
                try { skipReset = true; startActivityForResult(new Intent(MainActivity.this, CameraActivity.class), REQ_CAM_ACT); } catch (Exception e) {}
            }
        }
        if (code == REQ_CAM && pendingPerm != null) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) pendingPerm.grant(pendingPerm.getResources());
            else pendingPerm.deny();
            pendingPerm = null;
        }
        if (code == REQ_MIC && pendingPerm != null) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) pendingPerm.grant(pendingPerm.getResources());
            else pendingPerm.deny();
            pendingPerm = null;
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_LOGIN) {
            /* the native sign-in is back: it stores the token before it finishes, so the page
               only has to take it and carry on from where it was standing */
            if (res == RESULT_OK) {
                /* signed in: the conversation opens here, natively, exactly as it does behind the
                   PIN. The page is told too, but nothing waits on it - a page that never finished
                   loading was a black screen with no way out. ChatEntry answers with a screen of
                   its own when the account is not ready, so this cannot end in silence either. */
                if (NativeDoor.openConversation(this)) return;
                try {
                    org.thoughtcrime.securesms.bridge.ChatEntry.open(this);
                } catch (Throwable t) {
                    android.util.Log.w("MainActivity", "the chat did not open after the sign-in", t);
                }
            }
            jsCall("window.__phNativeLogin && window.__phNativeLogin("
                    + JSONObject.quote(res == RESULT_OK ? "ok" : "cancel") + ");");
            return;
        }

        if (req == NativeHealth.REQ_HEALTH) {
            healthOpen = false;
            if (res == NativeHealth.RESULT_HIDDEN) {
                if (NativeDoor.ENABLED) {
                    /* the native door: the same lock screen, and what it opens is the native
                       conversation. The page is not touched on the way, so nothing can put its
                       own chat in front of this one. */
                    PinActivity.gateForChat(MainActivity.this);
                } else {
                    /* the page's own gate in front of the chat: /api/me, the PIN, then the chat host */
                    askPage("window.__phHiddenEntry && window.__phHiddenEntry();");
                }
            } else if (res == NativeHealth.RESULT_SETTINGS) {
                askPage("window.__phOpenSettings && window.__phOpenSettings();");
            } else if (res == NativeHealth.RESULT_BACK) {
                /* back on the health screen leaves the app, exactly as the page's own back does */
                leaveApp();
            }
            /* anything else - a screen that could not build itself - leaves him on the page */
            return;
        }
        if (req == REQ_GAL) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                android.net.Uri u = data.getData();
                String mime = null;
                try { mime = getContentResolver().getType(u); } catch (Exception e) {}
                boolean vid = mime != null && mime.startsWith("video");
                String p = copyToCache(u, vid ? ".mp4" : ".jpg");
                if (p != null) {
                    /* a picture from the gallery takes the same road as a picture from their camera:
                       the same editor, the same HUD, the same result. It used to go to the page's
                       own picture screen instead, which is why the two editors did not match. */
                    if (!vid) {
                        openEditor(p);
                    } else if (web != null) {
                        try { web.evaluateJavascript("window.__phCamVideo && window.__phCamVideo(" + JSONObject.quote(p) + ");", null); } catch (Exception e) {}
                    }
                }
            }
            return;
        }
        if (req == REQ_PICK) {
            if (res == RESULT_OK && data != null) {
                String picked = data.getStringExtra("picked");
                String caption = data.getStringExtra("caption");
                jsCall("window.__phPickedNative && window.__phPickedNative("
                        + JSONObject.quote(picked == null ? "[]" : picked) + ","
                        + JSONObject.quote(caption == null ? "" : caption) + ");");
            } else {
                jsCall("window.__phPickedNative && window.__phPickedNative('[]','');");
            }
            return;
        }
        if (req == REQ_MULTI) {
            java.util.List<String> paths = new java.util.ArrayList<String>();
            try {
                if (res == RESULT_OK && data != null) {
                    android.content.ClipData clip = data.getClipData();
                    if (clip != null) {
                        for (int i = 0; i < clip.getItemCount() && paths.size() < 10; i++) {
                            android.net.Uri u = clip.getItemAt(i).getUri();
                            String cp = copyToCache(u, ".jpg");
                            if (cp != null) paths.add(cp);
                        }
                    } else if (data.getData() != null) {
                        String cp = copyToCache(data.getData(), ".jpg");
                        if (cp != null) paths.add(cp);
                    }
                }
            } catch (Throwable t) {}
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < paths.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append(JSONObject.quote(paths.get(i)));
            }
            sb.append("]");
            jsCall("window.__phMulti && window.__phMulti(" + sb.toString() + ");");
            return;
        }
        if (req == REQ_VEDIT) {
            if (res == RESULT_OK && data != null) {
                org.json.JSONObject o = new org.json.JSONObject();
                try {
                    o.put("path", data.getStringExtra("path"));
                    o.put("trimStart", data.getLongExtra("trimStart", 0));
                    o.put("trimEnd", data.getLongExtra("trimEnd", 0));
                    o.put("muted", data.getBooleanExtra("muted", false));
                } catch (Throwable t) {}
                jsCall("window.__phVideoEdited && window.__phVideoEdited(" + JSONObject.quote(o.toString()) + ");");
            } else {
                jsCall("window.__phVideoEdited && window.__phVideoEdited('[]');");
            }
            return;
        }
        if (req == REQ_CAM_ACT) {
            if (res == RESULT_OK && data != null) {
                String path = data.getStringExtra("path");
                String kind = data.getStringExtra("kind");
                try {
                    if (web == null) { /* nothing to tell */ }
                    else if ("gallery".equals(kind)) {
                        pickFromGallery("image");
                    } else if ("media".equals(kind)) {
                        long mid = data.getLongExtra("mediaId", 0);
                        String mime = data.getStringExtra("mime");
                        String name = data.getStringExtra("name");
                        web.evaluateJavascript("window.__phPickMedia && window.__phPickMedia(" + mid + "," + JSONObject.quote(mime == null ? "" : mime) + "," + JSONObject.quote(name == null ? "" : name) + ");", null);
                    } else if (path != null && path.length() > 0 && !"video".equals(kind) && !"note".equals(kind)) {
                        /* a photo from their camera goes straight into their editor */
                        /* their capture result goes into their editor, and nowhere else. It used to
                           fall back to the page's picture screen when the editor could not be
                           started, which is how a shot ended up as a plain picture with no tools
                           and no way to tell that the editor never opened. If it cannot open now,
                           that is said out loud instead. */
                        openEditor(path);
                    } else if (path != null && path.length() > 0) {
                        String fn = "video".equals(kind) || "note".equals(kind) ? "window.__phCamVideo" : "window.__phCamShot";
                        web.evaluateJavascript(fn + " && " + fn + "(" + JSONObject.quote(path) + ");", null);
                    }
                } catch (Exception e) {}
            }
            return;
        }
        if (req == REQ_EDIT) {
            if (res == RESULT_OK && data != null && data.getStringExtra("path") != null) {
                String p = data.getStringExtra("path");
                /* the caption typed in their message pill travels with the picture: the page already
                   takes it as the second argument and sends it as the message body */
                String cap = data.getStringExtra("caption");
                if (cap == null) cap = "";
                try {
                    web.evaluateJavascript("window.__phPhotoEdited && window.__phPhotoEdited(" + JSONObject.quote(p) + "," + JSONObject.quote(cap) + ");", null);
                } catch (Exception e) {}
            }
            return;
        }
        if (req == REQ_CONTACT) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                String name = "", number = "";
                try {
                    android.database.Cursor c = getContentResolver().query(data.getData(),
                        new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null);
                    if (c != null) {
                        if (c.moveToFirst()) { name = c.getString(0); number = c.getString(1); }
                        c.close();
                    }
                } catch (Exception e) {}
                try {
                    JSONObject o = new JSONObject();
                    o.put("n", name == null ? "" : name);
                    o.put("p", number == null ? "" : number);
                    final String payload = JSONObject.quote(o.toString());
                    if (web != null) web.evaluateJavascript("window.__phContact && window.__phContact(" + payload + ");", null);
                } catch (Exception e) {}
            }
            return;
        }
        if (req == REQ_FILE) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null) {
                /* the document picker can hand back several files at once */
                android.content.ClipData clip = data.getClipData();
                if (clip != null && clip.getItemCount() > 0) {
                    java.util.ArrayList<Uri> list = new java.util.ArrayList<Uri>();
                    for (int ci = 0; ci < clip.getItemCount(); ci++) {
                        Uri u = clip.getItemAt(ci).getUri();
                        if (u != null) list.add(u);
                    }
                    if (!list.isEmpty()) out = list.toArray(new Uri[0]);
                } else if (data.getData() != null) {
                    out = new Uri[]{data.getData()};
                }
            }
            if (filePathCallback != null) filePathCallback.onReceiveValue(out);
            filePathCallback = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    /* the phone's stock gallery (vivo Gallery, MIUI Gallery ...): ACTION_PICK on MediaStore, with an
       app chooser when more than one gallery answers, so Google Photos never wins by default */
    /** One road into their editor, for every picture, whatever picked it. */
    private void openEditor(String path) {
        if (path == null || path.length() == 0) return;
        try {
            /* OURS: the capture path now ends on their Edit screen (MediaEditActivity), which is the
               screen they actually ship; our old EditorActivity host stays in the tree, off this path. */
            /* OURS: the same flag the camera's launch sets. Without it onStop/onRestart fire the
               cover, which is why a send from the editor landed him on the health page. */
            skipReset = true;
            /* tell the page this is our own trip to an editor, exactly as the camera's launch does:
               otherwise the pause on the way out reads as him leaving and the health page covers the
               chat he came from */
            try { web.evaluateJavascript("window.__phIntentStart && window.__phIntentStart();", null); } catch (Exception ignored) {}
            Intent ed = new Intent(MainActivity.this, MediaEditActivity.class);
            ed.putExtra(MediaEditActivity.EXTRA_PATH, path);
            startActivityForResult(ed, REQ_EDIT);
        } catch (android.content.ActivityNotFoundException notFound) {
            /* OURS: never leave him with nothing. If their screen cannot be launched, the old editor
               still opens, so a picture always has somewhere to go. */
            Intent ed = new Intent(MainActivity.this, EditorActivity.class);
            ed.putExtra(EditorActivity.EXTRA_PATH, path);
            startActivityForResult(ed, REQ_EDIT);
        } catch (Exception e) {
            android.widget.Toast.makeText(MainActivity.this,
                "editor could not open: " + e, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void pickFromGallery() { pickFromGallery("image"); }

    /* "image" or "video": ACTION_PICK straight into the stock gallery's own collection */
    private void pickFromGallery(String kind) {
        boolean vid = "video".equals(kind);
        String mime = vid ? "video/*" : "image/*";
        android.net.Uri coll = vid ? android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                   : android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        try {
            skipReset = true;
            Intent pick = new Intent(Intent.ACTION_PICK, coll);
            pick.setType(mime);
            startActivityForResult(Intent.createChooser(pick, ""), REQ_GAL);
        } catch (Exception e) {
            try {
                skipReset = true;
                Intent any = new Intent(Intent.ACTION_GET_CONTENT);
                any.addCategory(Intent.CATEGORY_OPENABLE);
                any.setType(mime);
                startActivityForResult(Intent.createChooser(any, ""), REQ_GAL);
            } catch (Exception e2) {}
        }
    }

    /* a picked item is a content:// uri; the page needs a real file */
    private String copyToCache(android.net.Uri u, String ext) {
        try {
            java.io.InputStream in = getContentResolver().openInputStream(u);
            if (in == null) return null;
            java.io.File f = new java.io.File(getCacheDir(), "pick_" + System.currentTimeMillis() + ext);
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            try { in.close(); } catch (Exception e) {}
            try { out.close(); } catch (Exception e) {}
            return f.getAbsolutePath();
        } catch (Exception e) { return null; }
    }

    /* Back walks the app's own stack first (profile -> chat -> health screen) and only leaves
       the app when the web layer says there is nowhere left to go. */
    private void leaveApp() { super.onBackPressed(); }


    /* OURS: the way back to the page's own chat when the native one cannot open. `ConversationHost`
       and `ChatEntry` both land here - no conversation in the store yet, or their screen threw on
       its first build - so a chat that cannot start leaves him with a chat, not with a closed app
       or a dead screen. It is an intent to this activity because the page, not the host, is what
       paints that chat; the page opens it only from behind the lock (see `__phOpenWebChat`). */
    static final String EXTRA_OPEN_WEB_CHAT = "open_web_chat";

    public static void openWebChat(Context c) {
        fallback(c, "openWebChat");
        try {
            Intent i = new Intent(c, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra(EXTRA_OPEN_WEB_CHAT, true);
            c.startActivity(i);
        } catch (Throwable t) {
            android.util.Log.w("MainActivity", "the web chat could not be opened", t);
        }
    }

    /* Every way back to the page is a bug now: the goal is no page at all. They are logged under
       one tag so the error log and the server show exactly which paths still reach the WebView,
       and how often - the list shrinks until it is empty. */
    static final String FALLBACK = "webview-fallback";

    /* the startup load happens on every launch and would fill the ring on its own: it is worth
       knowing once per process, not two hundred times */
    static boolean startupLogged;

    static void fallback(Context c, String why) {
        try {
            ErrorLog.note(c, FALLBACK + " " + why);
        } catch (Throwable t) {
            /* the log is the diagnostic, not the feature */
        }
    }

    /* one line to the page, for the screens that hand a tap back to it */
    private void askPage(String js) {
        fallback(this, "askPage " + (js == null ? "?" : js));
        try {
            if (web != null) web.evaluateJavascript(js, null);
        } catch (Throwable t) {
            android.util.Log.w("MainActivity", "the page was not asked", t);
        }
    }

    private void askWebChat() {
        /* the page is asked, always. The native conversation belongs to the hidden door alone
           (five taps -> PIN -> ChatEntry): routing this through it made a loop, because ChatEntry
           hands a failure back by starting this activity again with EXTRA_OPEN_WEB_CHAT, which
           lands here. One entry, one owner. */
        try {
            if (web == null) { pendingWebChat = true; return; }
            web.evaluateJavascript("window.__phOpenWebChat && window.__phOpenWebChat();", null);
        } catch (Throwable t) {
            android.util.Log.w("MainActivity", "the page was not asked for the web chat", t);
        }
    }

    @Override
    public void onBackPressed() {
        if (web == null) { leaveApp(); return; }
        try {
            web.evaluateJavascript("(function(){try{return String(window.phBack?window.phBack():'exit');}catch(e){return 'exit';}})()",
                    new android.webkit.ValueCallback<String>() {
                        @Override public void onReceiveValue(String v) {
                            boolean handled = v != null && v.indexOf("handled") >= 0;
                            if (!handled) {
                                try { if (web != null && web.canGoBack()) { web.goBack(); return; } } catch (Exception e) {}
                                leaveApp();
                            }
                        }
                    });
        } catch (Exception e) { leaveApp(); }
    }

    /* ---------- fingerprint / face unlock for the chat lock ----------
       the biometric only releases this phone's lock screen. it never touches the account, the
       password or the message keys. the proof of a fingerprint is a key in the phone's own keystore:
       the system destroys that key the moment a new fingerprint is added, which is exactly when the
       PIN has to be typed once more before the fingerprint is allowed again. */
    static final String BIO_ALIAS = "ph_bio_unlock";

    private SharedPreferences bioPrefs() { return getSharedPreferences("ph", 0); }
    private boolean bioEnabled() { try { return bioPrefs().getBoolean("bio", false); } catch (Throwable t) { return false; } }
    private void bioSetEnabled(boolean on) { try { bioPrefs().edit().putBoolean("bio", on).apply(); } catch (Throwable t) {} }

    private boolean bioHasHardware() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                android.hardware.biometrics.BiometricManager bm =
                        getSystemService(android.hardware.biometrics.BiometricManager.class);
                return bm != null && bm.canAuthenticate(
                        android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;
            }
            /* android.hardware.fingerprint is gone from SDK 37, and its replacement for these
               versions is androidx.biometric, which answers for every API level the same way */
            androidx.biometric.BiometricManager legacy = androidx.biometric.BiometricManager.from(this);
            return legacy.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                    == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Throwable t) {}
        return false;
    }

    private java.security.KeyStore bioStore() throws Exception {
        java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        return ks;
    }

    private void bioMakeKey() throws Exception {
        javax.crypto.KeyGenerator kg = javax.crypto.KeyGenerator.getInstance(
                android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new android.security.keystore.KeyGenParameterSpec.Builder(BIO_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build());
        kg.generateKey();
    }

    private void bioDropKey() {
        try {
            java.security.KeyStore ks = bioStore();
            if (ks.containsAlias(BIO_ALIAS)) ks.deleteEntry(BIO_ALIAS);
        } catch (Throwable t) {}
    }

    /* the key is a canary, not a lock: it is only ever opened to ask "did this phone gain a new
       fingerprint since the PIN was last typed?" the system wipes it on enrolment, and init() then
       throws - that is the whole check. the prompt itself carries no crypto object, so it shows on
       every kind of sensor: fingerprint, under-display fingerprint or face, strong or weak. */
    private String bioKeyState() {
        try {
            java.security.KeyStore ks = bioStore();
            if (!ks.containsAlias(BIO_ALIAS)) return "missing";
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            javax.crypto.SecretKey k = (javax.crypto.SecretKey) ks.getKey(BIO_ALIAS, null);
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, k);
            return "ok";
        } catch (android.security.keystore.KeyPermanentlyInvalidatedException e) {
            return "invalidated";
        } catch (Throwable t) {
            return "ok";
        }
    }

    private volatile String bioLastError = "";

    private void bioReply(final boolean ok, final String why) {
        runOnUiThread(new Runnable() { public void run() {
            try {
                if (web != null) web.evaluateJavascript("window.__phBio && window.__phBio(" + ok + ","
                        + JSONObject.quote(why == null ? "" : why) + ");", null);
            } catch (Throwable t) {}
        }});
    }

    private void bioShowPrompt() {
        runOnUiThread(new Runnable() { public void run() {
            try {
                if (Build.VERSION.SDK_INT < 28) { bioReply(false, "error: android " + Build.VERSION.SDK_INT); return; }
                if ("invalidated".equals(bioKeyState())) { bioReply(false, "invalidated"); return; }
                java.util.concurrent.Executor ex = new java.util.concurrent.Executor() {
                    public void execute(Runnable r) { runOnUiThread(r); }
                };
                android.hardware.biometrics.BiometricPrompt.Builder b =
                        new android.hardware.biometrics.BiometricPrompt.Builder(MainActivity.this)
                                .setTitle(ar() ? "فتح الدردشة" : "Open the chat")
                                .setSubtitle(ar() ? "بصمة الصباع" : "Fingerprint")
                                .setNegativeButton(ar() ? "استخدم الـPIN" : "Use the PIN", ex, new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) { bioReply(false, "cancel"); }
                                });
                if (Build.VERSION.SDK_INT >= 30) {
                    b.setAllowedAuthenticators(
                            android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK);
                }
                b.build().authenticate(new android.os.CancellationSignal(), ex,
                        new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                            public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) { bioReply(true, ""); }
                            public void onAuthenticationFailed() { /* the system shows its own hint */ }
                            public void onAuthenticationError(int code, CharSequence msg) {
                                bioReply(false, (code == 10 || code == 13) ? "cancel" : "error");
                            }
                        });
            } catch (Throwable t) {
                bioLastError = t.getClass().getSimpleName() + ": " + t.getMessage();
                bioReply(false, "error: " + t.getClass().getSimpleName() + " " + (t.getMessage() == null ? "" : t.getMessage()));
            }
        }});
    }

    /* ---------- a phone upload that survives a weak link ----------
       the file is cut into 2 MB pieces. each piece is retried on its own three times before the whole
       upload is called failed, the screen shows how far it got, and it can be cancelled. */
    static volatile boolean upCancelled = false;
    static final int UP_CHUNK = 2 * 1024 * 1024;

    private void jsCall(final String js) {
        runOnUiThread(new Runnable() { public void run() {
            try { if (web != null) web.evaluateJavascript(js, null); } catch (Throwable t) {}
        }});
    }

    private String httpBody(String method, String url, String token, String ct, byte[] body, int readTimeout) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000);
        c.setReadTimeout(readTimeout);
        c.setRequestProperty("Authorization", "Bearer " + token);
        if (ct != null) c.setRequestProperty("content-type", ct);
        if (body != null) {
            c.setDoOutput(true);
            java.io.OutputStream os = c.getOutputStream();
            os.write(body);
            os.close();
        }
        int code = c.getResponseCode();
        java.io.InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        java.io.ByteArrayOutputStream rb = new java.io.ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) rb.write(buf, 0, n);
            in.close();
        }
        String txt = new String(rb.toByteArray(), "UTF-8");
        if (code < 200 || code >= 300) return "{\"error\":\"HTTP " + code + "\",\"status\":" + code + "}";
        return txt;
    }

    private String uploadChunked(String base, String token, byte[] data, String ct) {
        try {
            String init = httpBody("POST", base + "api/up/init", token, "application/json",
                    ("{\"size\":" + data.length + ",\"type\":\"" + ct.replace("\"", "") + "\"}").getBytes("UTF-8"), 30000);
            org.json.JSONObject o = new org.json.JSONObject(init);
            if (!o.has("id")) return null;                     /* the server said no: fall back */
            String id = o.getString("id");
            int parts = (data.length + UP_CHUNK - 1) / UP_CHUNK;
            long t0 = System.currentTimeMillis();
            int sent = 0;
            for (int i = 0; i < parts; i++) {
                if (upCancelled) return "{\"error\":\"cancelled\",\"code\":\"cancel\"}";
                int from = i * UP_CHUNK;
                int len = Math.min(UP_CHUNK, data.length - from);
                byte[] slice = new byte[len];
                System.arraycopy(data, from, slice, 0, len);
                String res = null;
                for (int attempt = 0; attempt < 4; attempt++) {
                    res = httpBody("PUT", base + "api/up/part?id=" + id + "&n=" + i, token,
                            "application/octet-stream", slice, 120000);
                    if (!res.contains("\"error\"")) break;
                    if (upCancelled) return "{\"error\":\"cancelled\",\"code\":\"cancel\"}";
                    try { Thread.sleep(500L * (attempt + 1)); } catch (Exception e) {}
                }
                if (res == null || res.contains("\"error\"")) return res == null ? "{\"error\":\"part\"}" : res;
                sent += len;
                final int pct = (int) Math.round(sent * 100.0 / data.length);
                final int s2 = sent;
                final long secs = Math.max(1, (System.currentTimeMillis() - t0) / 1000);
                jsCall("window.__phUpProg && window.__phUpProg(" + pct + "," + s2 + "," + data.length + "," + secs + ");");
            }
            return httpBody("POST", base + "api/up/done", token, "application/json",
                    ("{\"id\":\"" + id + "\",\"parts\":" + parts + ",\"type\":\"" + ct.replace("\"", "") + "\"}").getBytes("UTF-8"), 60000);
        } catch (Throwable t) {
            return null;
        }
    }

    /* the old one-POST upload, kept only as a fallback: the whole file in one request */
    private String singleUpload(String base, String token, byte[] data, String ct, String nm) {
        try {
            java.net.URL url = new java.net.URL(base + "api/upload?name=" + java.net.URLEncoder.encode(nm, "UTF-8"));
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) url.openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(20000);
            c.setReadTimeout(120000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("content-type", ct);
            java.io.OutputStream os = c.getOutputStream();
            os.write(data);
            os.close();
            int code = c.getResponseCode();
            if (code == 200) {
                java.io.InputStream rs = c.getInputStream();
                java.io.ByteArrayOutputStream rb = new java.io.ByteArrayOutputStream();
                byte[] b2 = new byte[65536];
                int r;
                while ((r = rs.read(b2)) > 0) rb.write(b2, 0, r);
                rs.close();
                return new String(rb.toByteArray(), "UTF-8");
            }
            return "{\"error\":\"HTTP " + code + "\",\"status\":" + code + "}";
        } catch (Exception e) {
            return "{\"error\":\"upload failed\"}";
        }
    }

    /* ---------- a tiny loopback server ----------
       the page is https, so it cannot open a file:// path: the phone's own recordings are served to
       the WebView over 127.0.0.1, which is exempt from the mixed-content block. that is what lets
       the video preview play the clip the moment it is recorded, with no upload and no network. */
    private java.net.ServerSocket phSrv;
    private int phSrvPort = 0;
    private final String phSrvToken = Long.toHexString(new java.util.Random().nextLong());

    private void startLocalServer() {
        if (phSrvPort > 0) return;
        Thread t = new Thread(new Runnable() { public void run() {
            try {
                phSrv = new java.net.ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1"));
                phSrvPort = phSrv.getLocalPort();
                while (true) {
                    final java.net.Socket sk = phSrv.accept();
                    Thread w = new Thread(new Runnable() { public void run() { serveLocal(sk); } });
                    w.setDaemon(true);
                    w.start();
                }
            } catch (Throwable e) { phSrvPort = 0; }
        }});
        t.setDaemon(true);
        t.start();
        try { Thread.sleep(60); } catch (Exception e) {}
    }

    private void serveLocal(java.net.Socket sk) {
        try {
            java.io.InputStream in = sk.getInputStream();
            java.io.OutputStream out = sk.getOutputStream();
            java.io.BufferedReader rd = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"));
            String line = rd.readLine();
            if (line == null) { sk.close(); return; }
            String[] parts = line.split(" ");
            String target = parts.length > 1 ? parts[1] : "/";
            String range = null, h;
            while ((h = rd.readLine()) != null && h.length() > 0) {
                if (h.toLowerCase().startsWith("range:")) range = h.substring(6).trim();
            }
            String tok = null, fp = null;
            int qi = target.indexOf('?');
            if (qi >= 0) {
                for (String kv : target.substring(qi + 1).split("&")) {
                    int i = kv.indexOf('=');
                    if (i < 0) continue;
                    String k = kv.substring(0, i);
                    String v = java.net.URLDecoder.decode(kv.substring(i + 1), "UTF-8");
                    if (k.equals("t")) tok = v; else if (k.equals("p")) fp = v;
                }
            }
            if (!phSrvToken.equals(tok) || fp == null) { out.write("HTTP/1.1 403 Forbidden\r\n\r\n".getBytes()); sk.close(); return; }
            java.io.File f = new java.io.File(fp);
            String canon = f.getCanonicalPath();
            String base = getCacheDir().getCanonicalPath();
            if (!canon.startsWith(base) || !f.exists()) { out.write("HTTP/1.1 404 Not Found\r\n\r\n".getBytes()); sk.close(); return; }
            long total = f.length();
            long start = 0, end = total - 1;
            boolean partial = false;
            if (range != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("bytes=(\\d*)-(\\d*)").matcher(range);
                if (m.find()) {
                    partial = true;
                    if (m.group(1).length() > 0) start = Long.parseLong(m.group(1));
                    if (m.group(2).length() > 0) end = Long.parseLong(m.group(2));
                    if (end >= total) end = total - 1;
                }
            }
            if (start > end) { out.write("HTTP/1.1 416 Range Not Satisfiable\r\n\r\n".getBytes()); sk.close(); return; }
            /* the type follows the file. everything but a clip used to answer as
               application/octet-stream, and an <img> will not decode that: the editor's picture
               failed the instant it was asked for, which is the "could not open the image" he saw */
            String ct = "application/octet-stream";
            String lc = canon.toLowerCase();
            if (lc.endsWith(".mp4") || lc.endsWith(".m4v")) ct = "video/mp4";
            else if (lc.endsWith(".jpg") || lc.endsWith(".jpeg")) ct = "image/jpeg";
            else if (lc.endsWith(".png")) ct = "image/png";
            else if (lc.endsWith(".webp")) ct = "image/webp";
            else if (lc.endsWith(".gif")) ct = "image/gif";
            else if (lc.endsWith(".heic") || lc.endsWith(".heif")) ct = "image/heic";
            else if (lc.endsWith(".3gp")) ct = "video/3gpp";
            else if (lc.endsWith(".webm")) ct = "video/webm";
            else if (lc.endsWith(".m4a") || lc.endsWith(".aac")) ct = "audio/mp4";
            else if (lc.endsWith(".opus") || lc.endsWith(".ogg")) ct = "audio/ogg";
            StringBuilder hd = new StringBuilder();
            hd.append(partial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
            hd.append("Content-Type: ").append(ct).append("\r\n");
            /* the page reads these files with a canvas (the editor draws the picture), and a
               canvas will not take pixels from a source that does not allow it. the server is
               bound to 127.0.0.1 and every path needs the per-launch token, so this opens
               nothing to anyone else. */
            hd.append("Access-Control-Allow-Origin: *\r\n");
            hd.append("Accept-Ranges: bytes\r\n");
            hd.append("Content-Length: ").append(end - start + 1).append("\r\n");
            if (partial) hd.append("Content-Range: bytes ").append(start).append("-").append(end).append("/").append(total).append("\r\n");
            hd.append("Cache-Control: no-store\r\nConnection: close\r\n\r\n");
            out.write(hd.toString().getBytes("UTF-8"));
            java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "r");
            raf.seek(start);
            byte[] buf = new byte[65536];
            long left = end - start + 1;
            while (left > 0) {
                int n = raf.read(buf, 0, (int) Math.min(buf.length, left));
                if (n <= 0) break;
                out.write(buf, 0, n);
                left -= n;
            }
            raf.close();
            out.flush();
            sk.close();
        } catch (Throwable t) { try { sk.close(); } catch (Throwable t2) {} }
    }

    /* ---------- the phone's own files, served to the page over a fake https address ----------
       a loopback http address is refused by some WebViews, but a request the WebView never sends is
       always answered: this one is caught here and answered from the cache directory, with Range
       support so the progress bar and seeking work. */
    private static class BoundedStream extends java.io.FilterInputStream {
        private long left;
        BoundedStream(java.io.InputStream in, long n) { super(in); left = n; }
        public int read() throws java.io.IOException {
            if (left <= 0) return -1;
            int b = super.read();
            if (b >= 0) left--;
            return b;
        }
        public int read(byte[] b, int off, int len) throws java.io.IOException {
            if (left <= 0) return -1;
            int n = super.read(b, off, (int) Math.min(len, left));
            if (n > 0) left -= n;
            return n;
        }
    }

    private android.webkit.WebResourceResponse serveLocalFile(android.webkit.WebResourceRequest req) {
        try {
            String u = req.getUrl().toString();
            if (!u.startsWith("https://local.invalid/")) return null;
            android.net.Uri uri = android.net.Uri.parse(u);
            String tok = uri.getQueryParameter("t");
            String fp = uri.getQueryParameter("p");
            if (!phSrvToken.equals(tok) || fp == null) return null;
            java.io.File f = new java.io.File(fp);
            String canon = f.getCanonicalPath();
            if (!canon.startsWith(getCacheDir().getCanonicalPath()) || !f.exists() || f.length() <= 0) return null;
            long total = f.length();
            long start = 0, end = total - 1;
            int status = 200;
            String range = null;
            try {
                java.util.Map<String, String> rh = req.getRequestHeaders();
                range = rh.get("Range");
                if (range == null) range = rh.get("range");
            } catch (Throwable t) {}
            if (range != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("bytes=(\\d*)-(\\d*)").matcher(range);
                if (m.find()) {
                    status = 206;
                    if (m.group(1).length() > 0) start = Long.parseLong(m.group(1));
                    if (m.group(2).length() > 0) end = Long.parseLong(m.group(2));
                    if (end >= total) end = total - 1;
                }
            }
            if (start < 0 || start >= total) start = 0;
            if (end < start) end = total - 1;
            java.util.HashMap<String, String> hd = new java.util.HashMap<String, String>();
            hd.put("Accept-Ranges", "bytes");
            hd.put("Content-Length", String.valueOf(end - start + 1));
            hd.put("Cache-Control", "no-store");
            if (status == 206) hd.put("Content-Range", "bytes " + start + "-" + end + "/" + total);
            String ct = canon.endsWith(".mp4") ? "video/mp4"
                    : (canon.endsWith(".jpg") || canon.endsWith(".jpeg") ? "image/jpeg" : "application/octet-stream");
            java.io.FileInputStream fin = new java.io.FileInputStream(f);
            long skip = start;
            while (skip > 0) {
                long sk = fin.skip(skip);
                if (sk <= 0) break;
                skip -= sk;
            }
            return new android.webkit.WebResourceResponse(ct, null, status,
                    status == 206 ? "Partial Content" : "OK", hd, new BoundedStream(fin, end - start + 1));
        } catch (Throwable t) {
            return null;
        }
    }

    public class Bridge {
        /* the chat's encryption key lives behind the Android Keystore: the app keeps only a
           wrapped copy, so nothing outside this app can read it, not even with the files */

        /* a link in a message goes to whatever app owns it: YouTube in YouTube, a map in Maps,
           a shop in the browser. Android itself picks; if nothing can take it, the browser does. */
        /* OURS: the hidden entry's native side. The page calls this instead of painting its own
           chat when the native host is switched on (`NATIVE_CHAT` in src/app.js). Nothing else
           starts that activity, and it is not exported, so this call is the only way in. The PIN
           gate stays where it is, on the page: the page only reaches this after the unlock.
           ChatEntry resolves the two ids the conversation screen needs from the ported store and
           starts the host; it does that off the main thread, because the first touch of the
           database runs the migrations. */
        /* the page's own keys, pushed here the moment it writes one: the native screens read
           the copy (WebSession) because another context's localStorage is not readable */
        @JavascriptInterface
        public void pref(String key, String value) {
            WebSession.write(MainActivity.this, key, value);
            /* the mute is one value with two readers: this page's copy, and the flag the
               notifications check before they post (WatchService). One write keeps both. */
            if ("ph_mute".equals(key)) {
                try {
                    getSharedPreferences("ph", MODE_PRIVATE).edit().putBoolean("muted", "1".equals(value)).apply();
                } catch (Exception e) {}
            }
        }

        /* OURS: the page's health screen, natively (NativeHealthActivity). The page asks for it when
           it shows its own health screen (src/app.js openNativeHealth) and keeps painting that
           screen underneath: a false here - no native screen in this build, or an activity that
           will not start - leaves him on the page, and nothing else changes. */
        @JavascriptInterface
        public boolean openNativeHealth() {
            if (healthOpen) return true;
            if (!NativeHealth.start(MainActivity.this)) return false;
            healthOpen = true;
            fromHealth = true;
            noteNative("health");
            return true;
        }

        /* the copy of a page key that a native screen can read (WebSession): the page's own value,
           pushed across the bridge when it writes one. The page asks for the same key it wrote, so
           there is still one value and one writer. */
        @JavascriptInterface
        public String getPref(String key) {
            try {
                return WebSession.read(MainActivity.this, key);
            } catch (Throwable t) {
                return "";
            }
        }

        @JavascriptInterface
        public void openNativeChat() {
            try {
                org.thoughtcrime.securesms.bridge.ChatEntry.open(MainActivity.this);
            } catch (Throwable t) {
                /* the health page is still the app he is on: a host that cannot start leaves him
                   there rather than on a blank screen */
                android.util.Log.w("MainActivity", "native chat host did not start", t);
            }
        }

        /* The chat header's picture. It has opened the page's own profile until now; the native
           screen is the one that replaces it. */
        @JavascriptInterface
        public void openNativePeerProfile() {
            try {
                NativePeerProfile.startIfEnabled(MainActivity.this);
                noteNative("peerProfile");
            } catch (Throwable t) {
                android.util.Log.w("MainActivity", "native peer profile did not start", t);
            }
        }

        /* The sheet's "linked account" row, and the page's "manage account" row, which still calls
           this method on a page built before openNativeProfile existed (src/app.js openManage:
           `b.openNativeAccount()`). NativeAccountActivity is retired, so this opens the screen that
           replaced it - NativeProfileActivity, the account block - instead of a screen nothing
           declares any more. The account screen of its own (the four sections) is not here: it
           opens from the chat's settings. */
        /* the error log, from the page or any native row that has a bridge: it is the screen a
           person opens when something went wrong and there is no log to read */
        @JavascriptInterface
        public void openNativeErrors() {
            try {
                startActivity(new Intent(MainActivity.this, ErrorsActivity.class));
            } catch (Throwable t) {
                android.util.Log.w("MainActivity", "the error log did not open", t);
            }
        }

        @JavascriptInterface
        public void openNativeAccount() {
            try {
                NativeOwnerDashActivity.open(MainActivity.this);
                noteNative("profile");
            } catch (Throwable t) {
                android.util.Log.w("MainActivity", "native account screen did not start", t);
            }
        }

        /* The settings sheet's own account screen: the account block, the picture, the name, the
           username, the password and the sign-out, drawn by the app. Same shape as the row above. */
        @JavascriptInterface
        public void openNativeProfile() {
            /* the profile screen is gone: the account screen is the only one, and both entries
               open it, so a page built against either name lands in the same place */
            NativeOwnerDashActivity.open(MainActivity.this);
            noteNative("account");
        }

        /* The health page's "Device scan" button, and the one last-scan value behind it. The scan
           is the health screen's own scan (NativeHealthActivity): one scan in the app, reached
           from the page's button or from the button under the battery card. An empty answer means
           the screen did not open, and the page keeps its own scan (a browser has no screen to
           open). "read" answers the value the screen stamps (one key in WebSession), so the page
           and the screen cannot show two different times. */
        @JavascriptInterface
        public String nativeScan(String action) {
            if ("read".equals(action)) return NativeHealth.lastScanText(MainActivity.this);
            try {
                if (!NativeHealth.start(MainActivity.this, true)) return "";
                noteNative("scan");
                return "1";
            } catch (Throwable t) {
                android.util.Log.w("MainActivity", "the scan screen did not start", t);
                return "";
            }
        }

        /* OURS: the hidden entry's sign-in. The page asks for the app's own screen instead of
           painting its own form, and the screen is started for a result so the page can be told
           when the token is in. A screen that cannot start answers 'failed' straight away, and
           the page then puts its own form up: the web path stays the way in on any build that
           has no native screen. */
        @JavascriptInterface
        public void openNativeLogin() {
            runOnUiThread(new Runnable() {
                public void run() {
                    if (!NativeLogin.start(MainActivity.this, REQ_LOGIN)) {
                        runPage("window.__phNativeLogin && window.__phNativeLogin('failed');");
                    }
                }
            });
        }

        /* The session the native screen just stored, for the page to take as its own: the page
           cannot read what the screen wrote into another context's localStorage, and the copy it
           pushes across this bridge (WebSession) is the one both sides agree on. Empty means
           there is nothing to take. */
        @JavascriptInterface
        public String sessionToken() {
            try {
                return WebSession.read(MainActivity.this, NativeLogin.KEY_TOKEN);
            } catch (Throwable t) {
                return "";
            }
        }

        /* The page's settings screen has painted the settings until now (src/index.html lines
           157-179). Its settings button now asks for the native one; a browser has no bridge, so
           the page paints its own screen there and the two read and write the same keys. */
        /* The hidden entry is the only place the lock is asked for. It used to be asked on every
           resume, which put the lock in front of the health page - the one screen that must open
           like any other device-care app. The page calls this after the five taps; PinActivity
           decides the rest, and answers the page when the PIN is accepted (__phPinPassed). */
        @JavascriptInterface
        public void askPinNow() {
            try { PinActivity.gate(MainActivity.this); } catch (Throwable t) {
                android.util.Log.w("MainActivity", "the lock screen did not start", t);
            }
        }

        @JavascriptInterface
        public void openNativeSettings() {
            try {
                NativeSettings.startIfEnabled(MainActivity.this);
                noteNative("settings");
            } catch (Throwable t) {
                android.util.Log.w("MainActivity", "native settings screen did not start", t);
            }
        }

        /* Which app screen he was on ("health", "settings", ...), or "" when there is none. The page
           asks on a return and puts him back there instead of on the health page. */
        @JavascriptInterface
        public String lastNative() {
            return REOPEN_NATIVE ? lastNative : "";
        }

        /* The return itself. Refused when he has only just come back from that same screen - a
           reopen on every resume would bounce between the two - and never for the lock, which has
           its own way in. */
        @JavascriptInterface
        public void reopenLastNative() {
            if (!REOPEN_NATIVE) return;
            String which = lastNative;
            if (which == null || which.length() == 0) return;
            if (System.currentTimeMillis() - lastNativeAt < 4000L) return;
            /* one return per visit: the screen is forgotten the moment it is reopened, so a back
               press out of it lands on the page instead of reopening it - no loop either way */
            lastNative = "";
            lastNativeAt = System.currentTimeMillis();
            try {
                if ("health".equals(which)) { openNativeHealth(); return; }
                if ("settings".equals(which)) { NativeSettings.startIfEnabled(MainActivity.this); return; }
                if ("profile".equals(which)) { NativeOwnerDashActivity.open(MainActivity.this); return; }
                /* the tag an older build wrote; the screen it opened is the profile screen now */
                if ("account".equals(which)) { NativeOwnerDashActivity.open(MainActivity.this); return; }
                if ("peerProfile".equals(which)) { NativePeerProfile.startIfEnabled(MainActivity.this); return; }
                if ("scan".equals(which)) { NativeHealth.start(MainActivity.this, true); return; }
            } catch (Throwable t) {
                android.util.Log.w("MainActivity", "the last screen did not reopen", t);
            }
        }

        @JavascriptInterface public void openNativePerf(String snapshot) { NativePerfDialog.open(MainActivity.this, snapshot); }
        /* The page asked the server and learned this account has no PIN: the phone's copy of the old
           record must go with it, or the door keeps asking for a PIN that belongs to nobody. */
        @JavascriptInterface
        public void pinForgetLocal() {
            try { PinStore.clear(MainActivity.this); } catch (Throwable t) {}
        }

        /* OURS: the passkey row on the account screen. The page has painted that row with a software
           key of its own until now (WebCrypto, then POST /api/passkey); a passkey is the Credential
           Manager's, and the routes it talks to live on the bridge, so every call is made here and
           the page only shows the answer. That also keeps the page's own origin out of it: the
           routes and the page are not the same origin, and a session is not passed around twice.

           The token the page holds is the session a registration proves itself with, so it is
           handed over as it is; nothing here reads, keeps or writes it. */
        @JavascriptInterface
        public void passkeyRegister(String token) {
            final String session = token == null ? "" : token;
            runOnUiThread(new Runnable() {
                public void run() {
                    Passkeys.register(MainActivity.this, session, new PasskeyCallback() {
                        @Override public void onResult(PasskeyOutcome outcome) {
                            passkeyAnswer("register", outcome);
                        }
                    });
                }
            });
        }

        @JavascriptInterface
        public void passkeySignIn() {
            runOnUiThread(new Runnable() {
                public void run() {
                    Passkeys.signIn(MainActivity.this, new PasskeyCallback() {
                        @Override public void onResult(PasskeyOutcome outcome) {
                            passkeyAnswer("signIn", outcome);
                        }
                    });
                }
            });
        }

        /* What the row says before anyone taps it: whether this account holds a passkey, and whether
           this device can run a ceremony at all. A device that cannot says so instead of hiding the
           row, so the row does not appear and disappear between phones. */
        @JavascriptInterface
        public void passkeyStatus(String token) {
            final String session = token == null ? "" : token;
            runOnUiThread(new Runnable() {
                public void run() {
                    Passkeys.status(MainActivity.this, session, new PasskeyStateCallback() {
                        @Override public void onState(PasskeyState state) {
                            try {
                                org.json.JSONObject o = new org.json.JSONObject();
                                o.put("registered", state.getRegistered());
                                o.put("supported", state.getSupported());
                                runPage("window.__phPasskeyState && window.__phPasskeyState(" + o.toString() + ");");
                            } catch (Throwable t) {
                                android.util.Log.w("MainActivity", "the passkey state did not reach the page", t);
                            }
                        }
                    });
                }
            });
        }

        @JavascriptInterface
        public boolean passkeySupported() {
            return Passkeys.isSupported(MainActivity.this);
        }

        /* The one line back to the page: ok, which failure, the server's own code, and the session a
           sign-in produced. The screen turns those into words, so no sentence is built here. */
        private void passkeyAnswer(String action, PasskeyOutcome outcome) {
            try {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("action", action);
                o.put("ok", outcome.getOk());
                o.put("failure", outcome.getFailure() == null ? "" : outcome.getFailure().name());
                o.put("code", outcome.getCode() == null ? "" : outcome.getCode());
                o.put("session", outcome.getSession() == null ? "" : outcome.getSession());
                runPage("window.__phPasskey && window.__phPasskey(" + o.toString() + ");");
            } catch (Throwable t) {
                android.util.Log.w("MainActivity", "the passkey answer did not reach the page", t);
            }
        }

        private void runPage(final String js) {
            runOnUiThread(new Runnable() {
                public void run() {
                    if (web != null) web.evaluateJavascript(js, null);
                }
            });
        }

        /* is this phone on Wi-Fi right now: the chat only pulls media on Wi-Fi when asked to */
        @JavascriptInterface
        public boolean isWifi() {
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                if (cm == null) return false;
                android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
                if (ni == null || !ni.isConnected()) return false;
                return ni.getType() == ConnectivityManager.TYPE_WIFI || ni.getType() == ConnectivityManager.TYPE_ETHERNET;
            } catch (Throwable t) { return false; }
        }

        /* What the health screen is showing right now, so the notification in the shade says the
           same numbers. The page writes it every time it paints; the notification reads it. Only
           values cross this line - the words come from resources, so the shade follows the phone's
           language like everything else. */
        @JavascriptInterface
        public void saveHealthLine(String json) {
            try {
                JSONObject o = new JSONObject(json == null ? "{}" : json);
                getSharedPreferences("ph", MODE_PRIVATE).edit()
                        .putInt("hl_batt", o.optInt("batt", -1))
                        .putString("hl_temp", o.optString("temp", ""))
                        .putString("hl_status", o.optString("status", ""))
                        .putLong("hl_at", System.currentTimeMillis())
                        .apply();
            } catch (Throwable t) {}
        }

        @JavascriptInterface
        public boolean openUrl(String u) {
            try {
                String s = u == null ? "" : u.trim();
                if (s.isEmpty()) return false;
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(s));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public boolean ekSave(String rawB64) {
            return Ek.save(MainActivity.this, rawB64);
        }

        @JavascriptInterface
        public boolean ekClear() {
            return Ek.clear(MainActivity.this);
        }

        /* the bytes leave this phone sealed when a key is on it: 'E1' + iv + ciphertext, the same
           layout the page uses, so either side can open what the other sent */
        private byte[] ekSeal(byte[] data) {
            try {
                String rawB64 = ekLoad();
                if (rawB64 == null || rawB64.length() == 0) return null;
                byte[] raw = android.util.Base64.decode(rawB64, android.util.Base64.NO_WRAP);
                javax.crypto.spec.SecretKeySpec sk = new javax.crypto.spec.SecretKeySpec(raw, "AES");
                javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
                byte[] iv = new byte[12];
                new java.security.SecureRandom().nextBytes(iv);
                c.init(javax.crypto.Cipher.ENCRYPT_MODE, sk, new javax.crypto.spec.GCMParameterSpec(128, iv));
                byte[] ct = c.doFinal(data);
                byte[] out = new byte[2 + 12 + ct.length];
                out[0] = 0x45; out[1] = 0x31;
                System.arraycopy(iv, 0, out, 2, 12);
                System.arraycopy(ct, 0, out, 14, ct.length);
                return out;
            } catch (Throwable t) { return null; }
        }

        /* the keystore work lives in Ek now, so a native screen (the recovery row) reads the same
           blob the page does; this method is the bridge's name for it and behaves exactly as before */
        @JavascriptInterface
        public String ekLoad() {
            return Ek.load(MainActivity.this);
        }

        @JavascriptInterface
        public void startWatch(String token, String base) {
            try {
                getSharedPreferences("ph", MODE_PRIVATE).edit().putString("token", token).putString("base", base).apply();
                Intent i = new Intent(MainActivity.this, WatchService.class);
                i.putExtra("token", token);
                i.putExtra("base", base);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
                DrainReceiver.schedule(MainActivity.this);
                askBackgroundPermission();
            } catch (Exception e) {}
        }

        /* system bars take the app's own colours, so there is no black strip above or below the app */
        @JavascriptInterface
        public void setBars(final String statusColor, final String navColor, final boolean lightIcons) {
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        int sc = android.graphics.Color.parseColor(statusColor);
                        int nc = android.graphics.Color.parseColor(navColor);
                        getWindow().setStatusBarColor(sc);
                        getWindow().setNavigationBarColor(nc);
                        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
                        int flags = getWindow().getDecorView().getSystemUiVisibility();
                        if (lightIcons) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                        else flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
                        getWindow().getDecorView().setSystemUiVisibility(flags);
                    } catch (Exception e) {}
                }
            });
        }

        /* the phone's own contacts list, like any messenger: picked here, sent from the web layer */
        @JavascriptInterface
        public void pickContact() {
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                            skipReset = true;
                            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CPERM);
                            return;
                        }
                        skipReset = true;
                        startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_CONTACT);
                    } catch (Exception e) {}
                }
            });
        }

        /* ---------- in-app gallery: the phone's own photos and videos, no jump to another app ---------- */
        @JavascriptInterface
        public boolean mediaAllowed() {
            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    return checkSelfPermission("android.permission.READ_MEDIA_IMAGES") == PackageManager.PERMISSION_GRANTED
                        || checkSelfPermission("android.permission.READ_MEDIA_VIDEO") == PackageManager.PERMISSION_GRANTED;
                }
                return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public void askMedia() {
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        skipReset = true;
                        if (Build.VERSION.SDK_INT >= 33) {
                            requestPermissions(new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO"}, REQ_MEDIA);
                        } else {
                            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_MEDIA);
                        }
                    } catch (Exception e) {}
                }
            });
        }

        /* newest first: id, name, mime, size, date */
        @JavascriptInterface
        public String mediaList(int limit) {
            org.json.JSONArray out = new org.json.JSONArray();
            if (!mediaAllowed()) return out.toString();
            android.database.Cursor c = null;
            try {
                Uri coll = MediaStore.Files.getContentUri("external");
                String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED};
                String sel = "(" + MediaStore.MediaColumns.MIME_TYPE + " LIKE 'image/%' OR " + MediaStore.MediaColumns.MIME_TYPE + " LIKE 'video/%')";
                c = getContentResolver().query(coll, proj, sel, null, MediaStore.MediaColumns.DATE_ADDED + " DESC");
                int n = 0;
                int max = limit <= 0 ? 120 : Math.min(limit, 300);
                while (c != null && c.moveToNext() && n < max) {
                    JSONObject o = new JSONObject();
                    o.put("id", c.getLong(0));
                    o.put("name", c.getString(1) == null ? "" : c.getString(1));
                    o.put("mime", c.getString(2) == null ? "" : c.getString(2));
                    o.put("size", c.getLong(3));
                    o.put("date", c.getLong(4));
                    out.put(o);
                    n++;
                }
            } catch (Exception e) {
            } finally {
                try { if (c != null) c.close(); } catch (Exception e) {}
            }
            return out.toString();
        }

        /* one window of the library, for the grid that loads as he scrolls: the same query as
           mediaList, starting at `offset`, so the picker is never limited to a first page */
        @JavascriptInterface
        public String mediaListFrom(int offset, int limit) {
            org.json.JSONArray out = new org.json.JSONArray();
            if (!mediaAllowed()) return out.toString();
            android.database.Cursor c = null;
            try {
                Uri coll = MediaStore.Files.getContentUri("external");
                String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED};
                String sel = "(" + MediaStore.MediaColumns.MIME_TYPE + " LIKE 'image/%' OR " + MediaStore.MediaColumns.MIME_TYPE + " LIKE 'video/%')";
                c = getContentResolver().query(coll, proj, sel, null, MediaStore.MediaColumns.DATE_ADDED + " DESC");
                if (c == null) return out.toString();
                int skip = Math.max(0, offset);
                if (skip > 0) c.moveToPosition(skip - 1);
                int max = limit <= 0 ? 60 : Math.min(limit, 200);
                int n = 0;
                while (c.moveToNext() && n < max) {
                    JSONObject o = new JSONObject();
                    o.put("id", c.getLong(0));
                    o.put("name", c.getString(1) == null ? "" : c.getString(1));
                    o.put("mime", c.getString(2) == null ? "" : c.getString(2));
                    o.put("size", c.getLong(3));
                    o.put("date", c.getLong(4));
                    out.put(o);
                    n++;
                }
            } catch (Exception e) {
            } finally {
                try { if (c != null) c.close(); } catch (Exception e) {}
            }
            return out.toString();
        }

        @JavascriptInterface
        public String mediaThumb(long id) {
            try {
                Uri u = ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id);
                Bitmap bm = null;
                if (Build.VERSION.SDK_INT >= 29) {
                    bm = getContentResolver().loadThumbnail(u, new android.util.Size(240, 240), null);
                } else {
                    java.io.InputStream in = getContentResolver().openInputStream(u);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = 8;
                    bm = BitmapFactory.decodeStream(in, null, o);
                    try { if (in != null) in.close(); } catch (Exception e) {}
                }
                if (bm == null) return "";
                int w = bm.getWidth(), h = bm.getHeight();
                int side = Math.min(w, h);
                if (side > 240) {
                    Bitmap cut = Bitmap.createBitmap(bm, (w - side) / 2, (h - side) / 2, side, side);
                    bm = Bitmap.createScaledBitmap(cut, 240, 240, true);
                }
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                bm.compress(Bitmap.CompressFormat.JPEG, 72, bo);
                return "data:image/jpeg;base64," + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
            } catch (Exception e) { return ""; }
        }

        /* upload a picked photo/video straight from the app: no copy through the page */
        @JavascriptInterface
        public void uploadMedia(final long id, final String mime, final String name, final String kind) {
            new Thread(new Runnable() {
                public void run() {
                    String result = "";
                    try {
                        Uri u = ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id);
                        java.io.InputStream in = getContentResolver().openInputStream(u);
                        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[65536];
                        int n, total = 0;
                        while ((n = in.read(buf)) > 0) {
                            total += n;
                            if (total > 25 * 1024 * 1024) throw new Exception("too big");
                            bos.write(buf, 0, n);
                        }
                        in.close();
                        byte[] data = bos.toByteArray();
                        /* the copy on the phone is handed to the page straight away, so a video from
                           the gallery plays in the preview before a single byte is uploaded */
                        try {
                            java.io.File tmp = new java.io.File(getCacheDir(),
                                    "gal" + System.currentTimeMillis() + ("video".equals(kind) ? ".mp4" : ".jpg"));
                            java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
                            fo.write(data);
                            fo.close();
                            if ("video".equals(kind)) {
                                jsCall("window.__phVidLocal && window.__phVidLocal(" + JSONObject.quote(tmp.getAbsolutePath()) + ");");
                            }
                        } catch (Throwable t) {}
                        String ct = mime == null || mime.length() == 0 ? "application/octet-stream" : mime;
                        byte[] sealed = ekSeal(data);
                        if (sealed != null) { data = sealed; ct = "application/octet-stream"; }
                        String token = getSharedPreferences("ph", MODE_PRIVATE).getString("token", "");
                        String base = getSharedPreferences("ph", MODE_PRIVATE).getString("base", BASE);
                        if (base == null || base.length() == 0) base = BASE;
                        if (!base.endsWith("/")) base = base + "/";
                        String nm = (name == null || name.length() == 0) ? "media" : name;
                        upCancelled = false;
                        /* the file goes up in 2 MB pieces, each retried on its own, with the progress
                           drawn on screen (uploadChunked). this path used to send the whole file in
                           one POST: on a weak link that either crawled or died, which is the "could
                           not upload" he saw. the single POST stays as a fallback for a server that
                           will not take pieces. */
                        result = uploadChunked(base, token, data, ct);
                        if (result == null || result.contains("\"error\"")) {
                            result = singleUpload(base, token, data, ct, nm);
                        }
                    } catch (Exception e) {
                        result = "{\"error\":\"upload failed\"}";
                    }
                    final String payload = result;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            try {
                                if (web != null) web.evaluateJavascript("window.__phUploaded && window.__phUploaded(" + JSONObject.quote(payload) + ");", null);
                            } catch (Exception e) {}
                        }
                    });
                }
            }).start();
        }

        /* ---------- in-app camera: its own screen inside the app (CameraActivity) ---------- */
        @JavascriptInterface
        public void startCam() {
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                            skipReset = true;
                            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM_UI);
                            return;
                        }
                        skipReset = true;
                        startActivityForResult(new Intent(MainActivity.this, CameraActivity.class), REQ_CAM_ACT);
                    } catch (Exception e) {}
                }
            });
        }

        @JavascriptInterface
        public void stopCam() { }

        /* the health page was passed while it was covering the camera: close the cover and the
           camera underneath comes back, at the state it was left in */
        @JavascriptInterface
        public void backToCamera() {
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        if (web != null) web.evaluateJavascript("window.__phCameraClear && window.__phCameraClear();", null);
                    } catch (Exception e) {}
                    finish();
                }
            });
        }

        @JavascriptInterface
        public String bioStatus() {
            try {
                boolean avail = bioHasHardware();
                boolean on = bioEnabled();
                boolean usable = !"invalidated".equals(bioKeyState());
                JSONObject o = new JSONObject();
                o.put("available", avail);
                o.put("enabled", on && avail);
                o.put("invalidated", on && avail && !usable);
                o.put("lastError", bioLastError);
                return o.toString();
            } catch (Throwable t) {
                return "{\"available\":false,\"enabled\":false,\"invalidated\":false,\"lastError\":\"status failed\"}";
            }
        }

        @JavascriptInterface
        public String bioTurnOn() {
            try {
                if (!bioHasHardware()) return "{\"ok\":false,\"why\":\"none\"}";
                bioDropKey();
                bioMakeKey();
                bioSetEnabled(true);
                return "{\"ok\":true}";
            } catch (Throwable t) {
                return "{\"ok\":false,\"why\":\"error\"}";
            }
        }

        @JavascriptInterface
        public String bioTurnOff() {
            try { bioDropKey(); bioSetEnabled(false); return "{\"ok\":true}"; }
            catch (Throwable t) { return "{\"ok\":false}"; }
        }

        @JavascriptInterface
        public void bioAsk() { bioShowPrompt(); }

        /* Signal's order for a picked picture: the preview opens first, and nothing is uploaded
           until he confirms (MediaSendFlowActivityContract.java:43 - the selection travels into the
           send flow as PreUploadHandle/SelectedMedia, and the upload starts on submit). so the
           phone hands the page a URL for its own copy of the item and keeps the upload for later. */
        @JavascriptInterface
        public String stageMedia(final long id, final String mime) {
            try {
                Uri u = ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id);
                java.io.InputStream in = getContentResolver().openInputStream(u);
                java.io.File tmp = new java.io.File(getCacheDir(), "stage" + System.currentTimeMillis() + (mime != null && mime.startsWith("video") ? ".mp4" : ".jpg"));
                java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
                byte[] buf = new byte[65536];
                int n; long total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > 25 * 1024 * 1024) throw new Exception("too big");
                    fo.write(buf, 0, n);
                }
                fo.close(); in.close();
                return "https://local.invalid/v?t=" + phSrvToken + "&p=" + java.net.URLEncoder.encode(tmp.getAbsolutePath(), "UTF-8");
            } catch (Throwable t) { return ""; }
        }

        /* the real file behind a media-store id, for the flows that work on a path (the trim screen).
           when the row has no usable path the file is copied into the cache and that copy is handed
           back, so a video picked from the strip always has somewhere to open from. */
        @JavascriptInterface
        public String mediaPath(final long id) {
            try {
                Uri files = ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id);
                String p = pathOf(files);
                if (p != null) {
                    java.io.File f = new java.io.File(p);
                    if (f.exists() && f.canRead() && f.length() > 0) return p;
                }
                String mime = null;
                try { mime = getContentResolver().getType(files); } catch (Throwable t) {}
                String cp = copyToCache(files, mime != null && mime.startsWith("video") ? ".mp4" : ".jpg");
                return cp == null ? "" : cp;
            } catch (Throwable t) { return ""; }
        }

        @JavascriptInterface
        public String localVideoUrl(String path) {
            try {
                if (path == null) return "";
                return "https://local.invalid/v?t=" + phSrvToken + "&p="
                        + java.net.URLEncoder.encode(path, "UTF-8");
            } catch (Throwable t) { return ""; }
        }

        /* the clip's screen: their player and their trim bar, natively, the way the camera opens.
           it hands back the same shape the camera does - the path, the range and the mute - so the
           page keeps its one send path */
        /* OURS: the page's own gallery entry points hand a picture here instead of opening the
           web editor, so every gallery picture ends on their Edit screen. */
        @JavascriptInterface
        public void editPhoto(final String path) {
            runOnUiThread(new Runnable() { public void run() { skipReset = true; openEditor(path); } });
        }

        @JavascriptInterface
        public void openVideoEditor(final String path) {
            runOnUiThread(new Runnable() { public void run() {
                try {
                    skipReset = true;
                    Intent i = new Intent(MainActivity.this, VideoEditActivity.class);
                    i.putExtra("path", path);
                    startActivityForResult(i, REQ_VEDIT);
                } catch (Throwable t) {
                    jsCall("window.__phVideoEditFail && window.__phVideoEditFail();");
                }
            }});
        }

        /* the app's own media screen: photos and videos in one grid, several at a time */
        @JavascriptInterface
        public void openPicker() {
            runOnUiThread(new Runnable() { public void run() {
                try {
                    if (!mediaAllowed()) {
                        skipReset = true;
                        pickAfterPerm = true;
                        askMedia();
                        return;
                    }
                    skipReset = true;
                    Intent i = new Intent(MainActivity.this, MediaPickerActivity.class);
                    startActivityForResult(i, REQ_PICK);
                } catch (Throwable t) {
                    jsCall("window.__phPickedNative && window.__phPickedNative('[]','');");
                }
            }});
        }

        @JavascriptInterface
        public void upCancel() { upCancelled = true; }

        /* several pictures at once: the phone's own picker hands back a list, each one is copied
           here and the page shows them together before anything is sent */
        @JavascriptInterface
        public void pickMulti() {
            runOnUiThread(new Runnable() { public void run() {
                try {
                    Intent i = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    i.setType("image/*");
                    startActivityForResult(i, REQ_MULTI);
                } catch (Throwable t) {
                    jsCall("window.__phMulti && window.__phMulti('[]');");
                }
            }});
        }


        /* the same thumbnails as above, made off the JS thread: the page shows the screen at once and
           fills it when the picture is ready, instead of freezing while a 12MP photo is decoded */
        private String videoThumbOfPath(String path, int max) {
            String ck = cacheKey(path, max);
            String hit = thumbCacheGet(ck);
            if (hit != null) return hit;
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            try {
                r.setDataSource(path);
                android.graphics.Bitmap b = null;
                long dur = 0;
                try {
                    String d = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
                    dur = d == null ? 0 : Long.parseLong(d.trim());
                } catch (Throwable t) { dur = 0; }
                /* a small step in, never frame zero: the opening frame of a clip is often black, and
                   that black square is what he would see in the strip. Signal's video decoder does
                   the same - it asks the retriever for a frame at a time, not for the first byte. */
                long first = dur > 0 ? Math.min(1000L, Math.max(120L, dur / 4)) : 1000L;
                b = r.getFrameAtTime(first * 1000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (b == null || isBlack(b)) {
                    long second = dur > 0 ? Math.min(dur - 1, first + 1500L) : 2500L;
                    if (second > first) {
                        android.graphics.Bitmap b2 = r.getFrameAtTime(second * 1000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                        if (b2 != null && !isBlack(b2)) b = b2;
                    }
                }
                if (b == null || isBlack(b)) {
                    android.graphics.Bitmap b3 = r.getFrameAtTime(0);
                    if (b3 != null && (b == null || !isBlack(b3))) b = b3;
                }
                if (b == null) return "";
                try {
                    String rot = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                    int deg = rot == null ? 0 : Integer.parseInt(rot.trim());
                    if (deg != 0) {
                        android.graphics.Matrix m = new android.graphics.Matrix();
                        m.postRotate(deg);
                        android.graphics.Bitmap rb = android.graphics.Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                        if (rb != b) { b.recycle(); b = rb; }
                    }
                } catch (Throwable t) {}
                int w = b.getWidth(), h = b.getHeight();
                float sc = Math.min(1f, (float) max / Math.max(w, h));
                if (sc < 1f) b = android.graphics.Bitmap.createScaledBitmap(b, Math.max(1, (int) (w * sc)), Math.max(1, (int) (h * sc)), true);
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, bos);
                String out = "data:image/jpeg;base64," + android.util.Base64.encodeToString(bos.toByteArray(), android.util.Base64.NO_WRAP);
                thumbCachePut(ck, out);
                return out;
            } catch (Throwable t) { return ""; }
            finally { try { r.release(); } catch (Throwable t) {} }
        }

        /* thumbnails are kept by uri + size + last modified, so scrolling the strip does not decode
           the same frame again and an edited or re-recorded clip is decoded afresh */
        private final java.util.LinkedHashMap<String, String> thumbCache =
                new java.util.LinkedHashMap<String, String>(64, 0.75f, true) {
                    protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) { return size() > 64; }
                };

        private String cacheKey(String path, int max) {
            long mod = 0;
            try { mod = new java.io.File(path).lastModified(); } catch (Throwable t) {}
            return path + "|" + max + "|" + mod;
        }

        private String thumbCacheGet(String k) {
            synchronized (thumbCache) { return thumbCache.get(k); }
        }

        private void thumbCachePut(String k, String v) {
            if (k == null || v == null || v.length() == 0) return;
            synchronized (thumbCache) { thumbCache.put(k, v); }
        }

        private void jsCall(final String js) {
            runOnUiThread(new Runnable() { public void run() {
                try { if (web != null) web.evaluateJavascript(js, null); } catch (Throwable t) {}
            }});
        }

        @JavascriptInterface
        public void localThumbAsync(final String path, final int max) {
            new Thread(new Runnable() { public void run() {
                jsCall("window.__phThumb && window.__phThumb(" + JSONObject.quote(path) + ","
                        + JSONObject.quote(thumbOfPath(path, max)) + ");");
            }}).start();
        }

        @JavascriptInterface
        public void mediaThumbAsync(final long id, final int max) {
            new Thread(new Runnable() { public void run() {
                jsCall("window.__phThumb && window.__phThumb(\"\"," + JSONObject.quote(mediaThumb(String.valueOf(id), max)) + ");");
            }}).start();
        }

        @JavascriptInterface
        public void videoThumbAsync(final String path, final int max) {
            new Thread(new Runnable() { public void run() {
                jsCall("window.__phVidThumb && window.__phVidThumb(" + JSONObject.quote(path) + ","
                        + JSONObject.quote(videoThumbOfPath(path, max)) + ");");
            }}).start();
        }

        /* the video the camera just made, kept in the phone's own gallery when he asks for it */
        @JavascriptInterface
        public void savePathToGallery(final String path, final String mime) {
            new Thread(new Runnable() { public void run() {
                String res = "err";
                try {
                    java.io.File f = new java.io.File(path);
                    if (!f.exists() || f.length() == 0) throw new Exception("missing");
                    boolean vid = mime == null || mime.startsWith("video");
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
                    v.put(MediaStore.MediaColumns.MIME_TYPE, vid ? "video/mp4" : "image/jpeg");
                    if (Build.VERSION.SDK_INT >= 29) {
                        v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                                vid ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES);
                    }
                    android.net.Uri coll = vid ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                    android.net.Uri u = getContentResolver().insert(coll, v);
                    if (u != null) {
                        java.io.OutputStream os = getContentResolver().openOutputStream(u);
                        java.io.FileInputStream in = new java.io.FileInputStream(f);
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                        in.close();
                        os.close();
                        res = "ok";
                    }
                } catch (Throwable t) { res = "err"; }
                final String r = res;
                runOnUiThread(new Runnable() { public void run() {
                    try {
                        if (web != null) web.evaluateJavascript("window.__phSaved && window.__phSaved(" + JSONObject.quote(r) + ");", null);
                    } catch (Throwable t) {}
                }});
            }});
        }

        /* voice notes recorded by the app itself: no dependence on the WebView's media stack */
        @JavascriptInterface
        public boolean startRec() {
            try {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false;
                java.io.File dir = new java.io.File(getCacheDir(), "rec");
                if (!dir.exists()) dir.mkdirs();
                recPath = new java.io.File(dir, "v" + System.currentTimeMillis() + ".m4a").getAbsolutePath();
                recorder = new android.media.MediaRecorder();
                recorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
                recorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
                recorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
                recorder.setAudioEncodingBitRate(64000);
                recorder.setAudioSamplingRate(44100);
                recorder.setOutputFile(recPath);
                recorder.prepare();
                recorder.start();
                /* the recording is the app's state now, not only the page's: a native screen asks
                   NativeMedia instead of the WebView, which is what __phStopped/__phRecStopped did */
                NativeMedia.recording(MainActivity.this);
                recStart = System.currentTimeMillis();
                recPausedAt = 0;
                recPausedTotal = 0;
                recPeak = 0;
                return true;
            } catch (Exception e) {
                try { if (recorder != null) recorder.release(); } catch (Exception e2) {}
                recorder = null;
                return false;
            }
        }

        /* the level of the moment: the live wave in the recording bar is drawn from this */
        @JavascriptInterface
        public int recAmp() {
            try {
                if (recorder == null || recPausedAt != 0) return 0;
                int a = recorder.getMaxAmplitude();
                if (a > recPeak) recPeak = a;
                return a;
            } catch (Throwable t) { return 0; }
        }

        @JavascriptInterface
        public boolean recPause() {
            try {
                if (recorder == null || recPausedAt != 0) return false;
                recorder.pause();
                recPausedAt = System.currentTimeMillis();
                return true;
            } catch (Throwable t) { return false; }
        }

        @JavascriptInterface
        public boolean recResume() {
            try {
                if (recorder == null || recPausedAt == 0) return false;
                recorder.resume();
                recPausedTotal += Math.max(0, System.currentTimeMillis() - recPausedAt);
                recPausedAt = 0;
                return true;
            } catch (Throwable t) { return false; }
        }

        @JavascriptInterface
        public void stopRec() {
            long paused = recPausedTotal;
            if (recPausedAt != 0) paused += Math.max(0, System.currentTimeMillis() - recPausedAt);
            final long ms = Math.max(0, System.currentTimeMillis() - recStart - paused);
            final int peak = recPeak;
            final String p = recPath;
            recPausedAt = 0;
            recPausedTotal = 0;
            try {
                if (recorder != null) { recorder.stop(); recorder.release(); NativeMedia.stopped(MainActivity.this); }
            } catch (Exception e) {}
            recorder = null;
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        if (web != null) web.evaluateJavascript("window.__phRecStopped && window.__phRecStopped(" + JSONObject.quote(p) + "," + ms + "," + peak + ");", null);
                    } catch (Exception e) {}
                }
            });
        }

        @JavascriptInterface
        public void cancelRec() {
            try { if (recorder != null) { recorder.stop(); recorder.release(); } } catch (Exception e) {}
            recorder = null;
            recPausedAt = 0;
            recPausedTotal = 0;
            try { new java.io.File(recPath).delete(); } catch (Exception e) {}
        }

        /* a small copy of a picture that is still only on this phone: the editor opens with it
           at once, instead of waiting for an upload, a download and a decrypt */
        private String thumbOfPath(String path, int max) {
            /* the picture itself, byte for byte, when it is small enough to hand over whole: no
               decode, no scale, no re-encode, so the colour profile inside the file is the camera's
               own and nothing of ours can rewrite a pixel. the decode-and-scale path below stays for
               files too big to carry as a data url. */
            try {
                java.io.File f = new java.io.File(path);
                String lc = path == null ? "" : path.toLowerCase();
                if (f.exists() && f.length() > 0 && f.length() <= 6_000_000L
                        && (lc.endsWith(".jpg") || lc.endsWith(".jpeg"))) {
                    byte[] raw = new byte[(int) f.length()];
                    java.io.FileInputStream in = new java.io.FileInputStream(f);
                    try {
                        int off = 0;
                        while (off < raw.length) {
                            int n = in.read(raw, off, raw.length - off);
                            if (n <= 0) break;
                            off += n;
                        }
                    } finally { try { in.close(); } catch (Throwable t) { } }
                    return "data:image/jpeg;base64," + android.util.Base64.encodeToString(raw, android.util.Base64.NO_WRAP);
                }
            } catch (Throwable t) { }
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(path, o);
                int big = Math.max(o.outWidth, o.outHeight);
                int k = 1;
                while (big / k > max * 2) k *= 2;
                android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
                o2.inSampleSize = k;
                android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(path, o2);
                if (b == null) return "";
                int bw = b.getWidth(), bh = b.getHeight();
                float sc = Math.min(1f, (float) max / Math.max(bw, bh));
                if (sc < 1f) b = android.graphics.Bitmap.createScaledBitmap(b, Math.max(1, (int) (bw * sc)), Math.max(1, (int) (bh * sc)), true);
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, bos);
                return "data:image/jpeg;base64," + android.util.Base64.encodeToString(bos.toByteArray(), android.util.Base64.NO_WRAP);
            } catch (Throwable t) { return ""; }
        }

        @JavascriptInterface
        public String localThumb(String path, int max) { return thumbOfPath(path, max); }

        /* ---------- their thumbnail, taken by their code ----------
           MediaUtil.getVideoThumbnail takes a frame two ways: ThumbnailUtils.createVideoThumbnail for
           a file (app/.../util/MediaUtil.java:513-516) and MediaMetadataRetriever.getFrameAtTime for a
           stream (:546-555). both run here, in the shell, and the frame goes to the page as a JPEG data
           URL. a received clip is fetched with the session this phone already holds and opened first,
           because the bytes on the server are sealed. off the UI thread: a fetch is not a thing to do
           while the page waits. */
        private final java.util.LinkedHashMap<String, String> stillCache =
            new java.util.LinkedHashMap<String, String>(40, 0.75f, true) {
                protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) { return size() > 40; }
            };

        @JavascriptInterface
        public void videoStill(final String src, final int atMs, final int max, final String tag) {
            new Thread(new Runnable() {
                public void run() {
                    String out = "";
                    try { out = videoStillNow(src, atMs, max); } catch (Throwable t) { out = ""; }
                    final String payload = out == null ? "" : out;
                    final String tg = tag == null ? "" : tag;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            try {
                                if (web != null) web.evaluateJavascript(
                                    "window.__phStill && window.__phStill(" + JSONObject.quote(tg) + ","
                                    + JSONObject.quote(payload) + ");", null);
                            } catch (Throwable t) {}
                        }
                    });
                }
            }).start();
        }

        private String videoStillNow(String src, int atMs, int max) {
            if (src == null || src.length() == 0) return "";
            int side = Math.max(160, Math.min(1440, max <= 0 ? 720 : max));
            String key = src + "|" + atMs + "|" + side;
            synchronized (stillCache) {
                String hit = stillCache.get(key);
                if (hit != null) return hit;
            }
            java.io.File f = stillFile(src);
            if (f == null || !f.exists() || f.length() == 0) return "";
            android.graphics.Bitmap bm = null;
            if (!isRemoteSrc(src)) {
                try {
                    bm = android.media.ThumbnailUtils.createVideoThumbnail(f.getAbsolutePath(),
                            android.provider.MediaStore.Video.Thumbnails.MINI_KIND);
                } catch (Throwable t) { bm = null; }
            }
            if (bm == null) {
                android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                try {
                    r.setDataSource(f.getAbsolutePath());
                    bm = r.getFrameAtTime(Math.max(0, atMs) * 1000L,
                            android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (bm == null) bm = r.getFrameAtTime(0);
                } catch (Throwable t) { bm = null; }
                finally { try { r.release(); } catch (Throwable t) {} }
            }
            if (bm == null) return "";
            int w = bm.getWidth(), h = bm.getHeight();
            if (w <= 0 || h <= 0) return "";
            float k = Math.min(1f, side / (float) Math.max(w, h));
            android.graphics.Bitmap out = bm;
            if (k < 1f) out = android.graphics.Bitmap.createScaledBitmap(bm, Math.round(w * k), Math.round(h * k), true);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, bos);
            String url = "data:image/jpeg;base64," + android.util.Base64.encodeToString(bos.toByteArray(), android.util.Base64.NO_WRAP);
            synchronized (stillCache) { stillCache.put(key, url); }
            return url;
        }

        private boolean isRemoteSrc(String src) {
            return src.startsWith("http") || src.startsWith("/api/");
        }

        /* a file the retriever can open: the path itself, or the media pulled down and opened into
           the cache when it arrived sealed */
        private java.io.File stillFile(String src) {
            try {
                if (!isRemoteSrc(src)) {
                    return new java.io.File(src.startsWith("file://") ? src.substring(7) : src);
                }
                String base = getSharedPreferences("ph", MODE_PRIVATE).getString("base", BASE);
                if (base == null || base.length() == 0) base = BASE;
                String url = src.startsWith("http") ? src : base + src;
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                String token = getSharedPreferences("ph", MODE_PRIVATE).getString("token", "");
                if (token != null && token.length() > 0) c.setRequestProperty("Authorization", "Bearer " + token);
                java.io.InputStream in = c.getInputStream();
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
                byte[] data = bos.toByteArray();
                byte[] plain = ekOpen(data);
                if (plain != null) data = plain;
                java.io.File f = new java.io.File(getCacheDir(), "still" + Integer.toHexString(url.hashCode()) + ".mp4");
                java.io.FileOutputStream os = new java.io.FileOutputStream(f);
                os.write(data);
                os.close();
                return f;
            } catch (Throwable t) { return null; }
        }

        /* the inverse of ekSeal: 'E1' + 12-byte iv + ciphertext, opened with the key on this phone */
        private byte[] ekOpen(byte[] data) {
            try {
                if (data == null || data.length < 15) return null;
                if ((data[0] & 0xFF) != 0x45 || (data[1] & 0xFF) != 0x31) return null;
                String rawB64 = ekLoad();
                if (rawB64 == null || rawB64.length() == 0) return null;
                byte[] raw = android.util.Base64.decode(rawB64, android.util.Base64.NO_WRAP);
                javax.crypto.spec.SecretKeySpec sk = new javax.crypto.spec.SecretKeySpec(raw, "AES");
                javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
                c.init(javax.crypto.Cipher.DECRYPT_MODE, sk,
                       new javax.crypto.spec.GCMParameterSpec(128, java.util.Arrays.copyOfRange(data, 2, 14)));
                return c.doFinal(java.util.Arrays.copyOfRange(data, 14, data.length));
            } catch (Throwable t) { return null; }
        }

        /* the same small copy for a picture picked from the phone's gallery */
        @JavascriptInterface
        /* the thumbnail of anything in the media store, video included. it used to query the IMAGES
           table only, so every video id came back empty and the attachment strip drew a grey tile
           for it (his report). a video now gets a real frame, and if that frame is black the
           retriever is asked for a later one. */
        public String mediaThumb(String id, int max) {
            try {
                long lid = Long.parseLong(String.valueOf(id).trim());
                android.net.Uri files = ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), lid);
                String idKey = "id:" + lid + "|" + max + "|" + modifiedOf(files);
                String cached = thumbCacheGet(idKey);
                if (cached != null) return cached;
                android.graphics.Bitmap bm = null;
                if (Build.VERSION.SDK_INT >= 29) {
                    try { bm = getContentResolver().loadThumbnail(files, new android.util.Size(Math.max(120, max), Math.max(120, max)), null); }
                    catch (Throwable t) { bm = null; }
                }
                if (bm == null) {
                    String path = pathOf(files);
                    if (path == null) path = pathOf(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, lid));
                    if (path == null) path = pathOf(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, lid));
                    if (path == null) return "";
                    boolean isVideo = path.toLowerCase().matches(".*\\.(mp4|mov|m4v|3gp|mkv|webm)$");
                    if (isVideo) {
                        try { bm = android.media.ThumbnailUtils.createVideoThumbnail(path, android.provider.MediaStore.Video.Thumbnails.MINI_KIND); }
                        catch (Throwable t) { bm = null; }
                        if (bm == null || isBlack(bm)) {
                            android.graphics.Bitmap later = frameOfVideo(path, 1000000L);
                            if (later != null) bm = later;
                        }
                        if (bm == null || isBlack(bm)) {
                            android.graphics.Bitmap later = frameOfVideo(path, 2500000L);
                            if (later != null && !isBlack(later)) bm = later;
                        }
                    } else {
                        bm = thumbOfPathBitmap(path, max);
                    }
                }
                if (bm == null) return "";
                String out = jpegData(bm, max);
                thumbCachePut(idKey, out);
                return out;
            } catch (Throwable t) { return ""; }
        }

        private long modifiedOf(android.net.Uri uri) {
            android.database.Cursor c = null;
            try {
                c = getContentResolver().query(uri, new String[]{"date_modified"}, null, null, null);
                if (c != null && c.moveToFirst()) return c.getLong(0);
            } catch (Throwable t) {
            } finally { try { if (c != null) c.close(); } catch (Throwable t) {} }
            return 0;
        }

        private String pathOf(android.net.Uri uri) {
            android.database.Cursor c = null;
            try {
                c = getContentResolver().query(uri, new String[]{"_data"}, null, null, null);
                if (c != null && c.moveToFirst()) {
                    String p = c.getString(0);
                    if (p != null && p.length() > 0) return p;
                }
            } catch (Throwable t) {
            } finally { try { if (c != null) c.close(); } catch (Throwable t) {} }
            return null;
        }

        /* a frame from the clip itself: the first one, then a second in if the first is black */
        private android.graphics.Bitmap frameOfVideo(String path, long atUs) {
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            try {
                r.setDataSource(path);
                android.graphics.Bitmap b = r.getFrameAtTime(atUs, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (b == null) b = r.getFrameAtTime(0);
                return b;
            } catch (Throwable t) { return null; }
            finally { try { r.release(); } catch (Throwable t) {} }
        }

        private boolean isBlack(android.graphics.Bitmap b) {
            try {
                int w = b.getWidth(), h = b.getHeight();
                long sum = 0; int n = 0;
                for (int y = 0; y < h; y += Math.max(1, h / 8)) {
                    for (int x = 0; x < w; x += Math.max(1, w / 8)) {
                        int c = b.getPixel(x, y);
                        sum += ((c >> 16) & 0xff) + ((c >> 8) & 0xff) + (c & 0xff);
                        n++;
                    }
                }
                return n == 0 || sum / (n * 3) < 12;
            } catch (Throwable t) { return false; }
        }

        private android.graphics.Bitmap thumbOfPathBitmap(String path, int max) {
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = 4;
                return android.graphics.BitmapFactory.decodeFile(path, o);
            } catch (Throwable t) { return null; }
        }

        private String jpegData(android.graphics.Bitmap bm, int max) {
            try {
                int w = bm.getWidth(), h = bm.getHeight();
                int side = Math.min(w, h);
                if (side > max && max > 0) {
                    android.graphics.Bitmap cut = android.graphics.Bitmap.createBitmap(bm, (w - side) / 2, (h - side) / 2, side, side);
                    bm = android.graphics.Bitmap.createScaledBitmap(cut, max, max, true);
                }
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, bo);
                return "data:image/jpeg;base64," + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
            } catch (Throwable t) { return ""; }
        }

        /* send a file the app itself created (a voice note) to the server */
        @JavascriptInterface
        public void uploadPath(final String path, final String mime) { uploadOne(path, mime, ""); }

        /* the same upload, answering on a tag of its own: that is how several pictures picked at
           once are sent one after another without mixing up their answers */
        @JavascriptInterface
        public void uploadPathTagged(final String path, final String mime, final String tag) { uploadOne(path, mime, tag); }

        /* ---------- cutting a clip for real ----------
           the selection is re-encoded into a new file (720p H.264 / AAC, Signal's high tier), and a
           muted clip leaves with no audio track at all. The page uploads the result when it is done. */
        @JavascriptInterface
        public void trimVideo(final String path, final int startMs, final int endMs, final boolean mute, final boolean highQuality) {
            final java.io.File out = new java.io.File(getCacheDir(), "trim" + System.currentTimeMillis() + ".mp4");
            VideoTrim.start(MainActivity.this, path, out.getAbsolutePath(), startMs, endMs, mute, highQuality, new VideoTrim.Callback() {
                public void onProgress(final float f) {
                    jsCall("window.__phTrimProg && window.__phTrimProg(" + f + ");");
                }
                public void onDone(final String outPath) {
                    jsCall("window.__phTrimDone && window.__phTrimDone(" + org.json.JSONObject.quote(outPath) + ");");
                }
                public void onFail(final String why) {
                    try { out.delete(); } catch (Throwable t) {}
                    jsCall("window.__phTrimFail && window.__phTrimFail(" + org.json.JSONObject.quote(why == null ? "" : why) + ");");
                }
            });
        }

        @JavascriptInterface
        public void trimCancel() { VideoTrim.cancel(); }

        /* the build actually installed, so the version on the phone can be checked against the
           APK that was handed over */
        @JavascriptInterface
        public String appVersion() {
            try {
                android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                return pi.versionName + " (" + pi.versionCode + ")";
            } catch (Throwable t) {
                return "";
            }
        }

        private void uploadOne(final String path, final String mime, final String tag) {
            new Thread(new Runnable() {
                public void run() {
                    String result;
                    try {
                        java.io.File f = new java.io.File(path);
                        if (!f.exists() || f.length() == 0) throw new Exception("missing");
                        java.io.FileInputStream in = new java.io.FileInputStream(f);
                        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                        in.close();
                        byte[] data = bos.toByteArray();
                        String ct = mime == null || mime.length() == 0 ? "audio/mp4" : mime;
                        /* a phone camera picture is several megabytes; the same picture at 2560px is
                           a fraction of that and looks the same on a screen. anything that cannot be
                           read with certainty goes up untouched, so a photo is never lost or sideways */
                        if (ct.startsWith("image/") && data.length > 700000) {
                            byte[] small = shrinkImage(f);
                            if (small != null && small.length > 0 && small.length < data.length) {
                                data = small;
                                ct = "image/jpeg";
                            }
                        }
                        byte[] sealed = ekSeal(data);
                        if (sealed != null) { data = sealed; ct = "application/octet-stream"; }
                        String token = getSharedPreferences("ph", MODE_PRIVATE).getString("token", "");
                        String base = getSharedPreferences("ph", MODE_PRIVATE).getString("base", BASE);
                        if (base == null || base.length() == 0) base = BASE;
                        if (!base.endsWith("/")) base = base + "/";
                        upCancelled = false;
                        /* big files go up in pieces with progress; small ones keep the single POST */
                        if (data.length > 1048576) {
                            String chunked = uploadChunked(base, token, data, ct);
                            if (chunked != null && !chunked.contains("\"error\"")) {
                                result = chunked;
                            } else if (chunked != null && chunked.contains("cancel")) {
                                result = "{\"error\":\"cancelled\",\"code\":\"cancel\"}";
                            } else {
                                result = chunked != null ? chunked : "{\"error\":\"upload failed\"}";
                            }
                        } else {
                            result = httpBody("POST", base + "api/upload?name="
                                    + java.net.URLEncoder.encode(f.getName(), "UTF-8"), token, ct, data, 120000);
                        }
                    } catch (Exception e) {
                        result = "{\"error\":\"upload failed\"}";
                    }
                    try { f_delete(path); } catch (Exception e) {}
                    final String payload = result;
                    final String tg = tag == null ? "" : tag;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            try {
                                String call = tg.length() == 0
                                        ? "window.__phUploaded && window.__phUploaded(" + JSONObject.quote(payload) + ");"
                                        : "window.__phUploadedTag && window.__phUploadedTag(" + JSONObject.quote(tg) + "," + JSONObject.quote(payload) + ");";
                                if (web != null) web.evaluateJavascript(call, null);
                            } catch (Exception e) {}
                        }
                    });
                }
            }).start();
        }

        /* one picture, made small enough to send without losing what it shows.
           EXIF decides which way up it goes; if EXIF cannot be read the original is kept. */
        private byte[] shrinkImage(java.io.File f) {
            android.graphics.Bitmap src = null;
            try {
                android.graphics.BitmapFactory.Options b = new android.graphics.BitmapFactory.Options();
                b.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), b);
                if (b.outWidth <= 0 || b.outHeight <= 0) return null;
                int max = 2560;
                int sample = 1;
                while (Math.max(b.outWidth, b.outHeight) / (sample * 2) >= max) sample *= 2;
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = sample;
                o.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
                src = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                if (src == null) return null;

                int rot = 0; boolean flip = false;
                try {
                    android.media.ExifInterface ex = new android.media.ExifInterface(f.getAbsolutePath());
                    int or = ex.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                    if (or == 6) rot = 90;
                    else if (or == 3) rot = 180;
                    else if (or == 8) rot = 270;
                    else if (or == 2) flip = true;
                    else if (or == 7) { rot = 270; flip = true; }
                    else if (or == 5) { rot = 90; flip = true; }
                } catch (Throwable t) { return null; }

                float sc = Math.min(1f, (float) max / (float) Math.max(src.getWidth(), src.getHeight()));
                android.graphics.Matrix m = new android.graphics.Matrix();
                if (rot != 0) m.postRotate(rot);
                if (flip) m.postScale(-1f, 1f);
                if (sc < 1f) m.postScale(sc, sc);
                android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
                byte[] best = null;
                int[] qs = {82, 70, 60};
                for (int i = 0; i < qs.length; i++) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    out.compress(android.graphics.Bitmap.CompressFormat.JPEG, qs[i], bo);
                    byte[] got = bo.toByteArray();
                    best = got;
                    if (got.length <= 1400000) break;
                }
                try { if (out != src) out.recycle(); } catch (Throwable t) {}
                try { src.recycle(); } catch (Throwable t) {}
                return best;
            } catch (Throwable t) {
                try { if (src != null) src.recycle(); } catch (Throwable t2) {}
                return null;
            }
        }

        private void f_delete(String p) { try { new java.io.File(p).delete(); } catch (Exception e) {} }

        /* how much room the system bars take: the page keeps its composer above them */
        @JavascriptInterface
        public String insets() {
            try {
                if (Build.VERSION.SDK_INT >= 23) {
                    android.view.WindowInsets wi = getWindow().getDecorView().getRootWindowInsets();
                    if (wi != null) {
                        int top, bottom;
                        if (Build.VERSION.SDK_INT >= 30) {
                            android.graphics.Insets i = wi.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                            top = i.top; bottom = i.bottom;
                        } else {
                            top = wi.getSystemWindowInsetTop(); bottom = wi.getSystemWindowInsetBottom();
                        }
                        return top + "," + bottom;
                    }
                }
            } catch (Exception e) {}
            return "0,0";
        }

        /* the attachment sheet's Gallery tile: hand it to the phone's own gallery app */
        @JavascriptInterface
        public void pickGallery() { pickGallery("image"); }

        @JavascriptInterface
        public void pickGallery(final String kind) {
            runOnUiThread(new Runnable() {
                public void run() { pickFromGallery("video".equals(kind) ? "video" : "image"); }
            });
        }

        /* voice notes: the page can only record once Android has allowed the microphone */
        @JavascriptInterface
        public boolean micGranted() {
            try { return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
            catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public void askMic() {
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return;
                        skipReset = true;
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC_ASK);
                    } catch (Exception e) {}
                }
            });
        }

        /* the phone's font-size setting, so chat text matches the rest of the system */
        @JavascriptInterface
        public String fontScale() {
            try { return String.valueOf(getResources().getConfiguration().fontScale); } catch (Exception e) { return "1"; }
        }

        /* live health of the delivery path: the web layer shows it instead of failing silently */
        @JavascriptInterface
        public String health() {
            boolean notif = true, batt = true, exact = true;
            try {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                notif = nm != null && nm.areNotificationsEnabled();
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) notif = false;
            } catch (Exception e) {}
            try {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                batt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
            } catch (Exception e) {}
            try {
                if (Build.VERSION.SDK_INT >= 31) {
                    AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
                    exact = am == null || am.canScheduleExactAlarms();
                }
            } catch (Exception e) {}
            boolean svc = WatchService.running;
            int drainAge = -1;
            try {
                long last = getSharedPreferences("ph", MODE_PRIVATE).getLong("lastDrain", 0);
                if (last > 0) drainAge = (int) ((System.currentTimeMillis() - last) / 60000L);
            } catch (Exception e) {}
            return "{\"notif\":" + notif + ",\"battery\":" + batt + ",\"exact\":" + exact
                    + ",\"service\":" + svc + ",\"alarm\":" + drainAge + "}";
        }

        @JavascriptInterface
        public void openSettings(String what) {
            String w = what == null ? "" : what;
            try {
                if (w.equals("notif")) {
                    Intent i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                    i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                    return;
                }
                if (w.equals("battery")) {
                    Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    i.setData(android.net.Uri.parse("package:" + getPackageName()));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { startActivity(i); return; } catch (Exception e) {}
                    Intent i2 = new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                    i2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i2);
                    return;
                }
                if (w.equals("autostart")) {
                    String[][] tries = new String[][]{
                        {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                        {"com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"},
                        {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                        {"com.oppo.launcher", "com.oppo.launcher.setting.SettingActivity"},
                        {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                        {"com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"}
                    };
                    for (String[] t : tries) {
                        try {
                            Intent i = new Intent();
                            i.setClassName(t[0], t[1]);
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(i);
                            return;
                        } catch (Exception e) {}
                    }
                }
                Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(android.net.Uri.parse("package:" + getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception e) {}
        }

        /* the only way anything reaches the device gallery or Downloads: the user taps save.
           Everything else stays inside the app's private cache. */
        @JavascriptInterface
        public void saveMedia(final String url, final String name, final String mime) {
            if (url == null || url.length() == 0) { toastUi(false); return; }
            final String m = (mime == null || mime.length() == 0) ? "application/octet-stream" : mime;
            final String nm = (name == null || name.length() == 0) ? "file" : name;
            new Thread(new Runnable() {
                public void run() {
                    boolean ok = false;
                    try {
                        /* a page-relative address is useless to the downloader: make it absolute */
                        String full = url;
                        if (!full.startsWith("http")) {
                            String base = getSharedPreferences("ph", MODE_PRIVATE).getString("base", BASE);
                            if (base == null || base.length() == 0) base = BASE;
                            if (full.startsWith("/")) full = base.replaceAll("/+$", "") + full;
                            else full = base.replaceAll("/+$", "") + "/" + full;
                        }
                        java.net.URL u = new java.net.URL(full);
                        java.net.HttpURLConnection c = (java.net.HttpURLConnection) u.openConnection();
                        c.setConnectTimeout(20000);
                        c.setReadTimeout(60000);
                        if (c.getResponseCode() != 200) { toastUi(false); return; }
                        java.io.InputStream in = c.getInputStream();
                        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                        in.close();
                        byte[] data = bos.toByteArray();
                        if (data.length == 0) { toastUi(false); return; }

                        ok = writeGallery(data, nm, m);
                    } catch (Exception e) {
                        ok = false;
                    }
                    toastUi(ok);
                }
            }).start();
        }

        /* put bytes in the gallery: used by the plain download and by the opened file when a key is on */
        private boolean writeGallery(byte[] data, String nm, String m) {
            try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, nm);
            v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, m);

            android.net.Uri coll;
            String rel;
            if (m.startsWith("image/")) { coll = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI; rel = android.os.Environment.DIRECTORY_PICTURES; }
            else if (m.startsWith("video/")) { coll = android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI; rel = android.os.Environment.DIRECTORY_MOVIES; }
            else if (m.startsWith("audio/")) { coll = android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI; rel = android.os.Environment.DIRECTORY_MUSIC; }
            else { coll = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI; rel = android.os.Environment.DIRECTORY_DOWNLOADS; }

            if (Build.VERSION.SDK_INT < 29
                    && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        try {
                            skipReset = true;
                            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_SAVE);
                        } catch (Exception e) {}
                    }
                });
                return false;
            }
            if (Build.VERSION.SDK_INT >= 29) {
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, rel + "/Device Health");
                v.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
            } else {
                java.io.File dir = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(rel), "Device Health");
                if (!dir.exists()) dir.mkdirs();
                java.io.File f = new java.io.File(dir, nm);
                java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                fo.write(data);
                fo.close();
                android.media.MediaScannerConnection.scanFile(MainActivity.this, new String[]{f.getAbsolutePath()}, new String[]{m}, null);
                toastUi(true);
                return true;
            }

            android.net.Uri target = getContentResolver().insert(coll, v);
            if (target == null) { return false; }
            java.io.OutputStream os = getContentResolver().openOutputStream(target);
            if (os == null) { return false; }
            os.write(data);
            os.close();
            if (Build.VERSION.SDK_INT >= 29) {
                android.content.ContentValues done = new android.content.ContentValues();
                done.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(target, done, null, null);
            }
            return true;
            } catch (Throwable t) { return false; }
        }

        /* the page opened the file itself (it is sealed on the server): save those bytes */
        @JavascriptInterface
        public void saveMediaB64(final String b64, final String name, final String mime) {
            final String m = (mime == null || mime.length() == 0) ? "application/octet-stream" : mime;
            final String nm = (name == null || name.length() == 0) ? "file" : name;
            new Thread(new Runnable() {
                public void run() {
                    boolean ok = false;
                    try {
                        byte[] data = android.util.Base64.decode(b64, android.util.Base64.NO_WRAP);
                        if (data.length > 0) ok = writeGallery(data, nm, m);
                    } catch (Throwable t) { ok = false; }
                    toastUi(ok);
                }
            }).start();
        }

        @JavascriptInterface
        public void setMuted(boolean m) {
            try { getSharedPreferences("ph", MODE_PRIVATE).edit().putBoolean("muted", m).apply(); } catch (Exception e) {}
        }

        @JavascriptInterface
        public void cancelMsgNotif() {
            try {
                android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null) nm.cancel(WatchService.ID_MSG);
            } catch (Exception e) {}
        }

        @JavascriptInterface
        public void askBackground() { askBackgroundPermission(); }

        @JavascriptInterface
        public void stopWatch() {
            try { stopService(new Intent(MainActivity.this, WatchService.class)); } catch (Exception e) {}
        }

        @JavascriptInterface
        public void copyText(String s) {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("", s == null ? "" : s));
            } catch (Exception e) {}
        }

        @JavascriptInterface
        public void setChatOpen(boolean open) {
            WatchService.chatOpen = open;
        }

        @JavascriptInterface
        public String deviceBrand() {
            try { return (android.os.Build.MANUFACTURER + " " + android.os.Build.BRAND + " " + android.os.Build.MODEL).toLowerCase(); }
            catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public String locale() {
            try {
                if (Build.VERSION.SDK_INT >= 24) {
                    android.content.res.Configuration c = getResources().getConfiguration();
                    if (c.getLocales() != null && c.getLocales().size() > 0) return c.getLocales().get(0).toString();
                }
                return java.util.Locale.getDefault().toString();
            } catch (Exception e) { return ""; }
        }

        /* OURS: the accent the chat is using, so the native editor's controls follow the same
           theme he picked. The page sends it whenever the theme or the accent changes. */
        @JavascriptInterface
        public void setEditorAccent(String hex) { OurEditorTheme.setAccent(hex); }

        @JavascriptInterface
        public String theme() {
            /* the page asks what it should draw: the chosen theme when there is one, the system's
               answer when there is not - the same rule every native screen now uses */
            try {
                int m = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
                boolean systemDark = m == android.content.res.Configuration.UI_MODE_NIGHT_YES;
                return NativeTheme.dark(NativeTheme.read(MainActivity.this), systemDark) ? "dark" : "light";
            } catch (Exception e) { return "light"; }
        }

        /* the one place a theme is chosen: it is written once, applied to the app, and the page is
           asked to repaint in place, so the open screen changes without a restart */
        @JavascriptInterface
        public void setTheme(String mode) {
            NativeTheme.write(MainActivity.this, mode);
            NativeTheme.applyStored(MainActivity.this);
            try {
                if (web != null) web.evaluateJavascript("window.__phTheme && window.__phTheme();", null);
            } catch (Throwable t) {}
        }

        @JavascriptInterface
        public String deviceInfo() {
            JSONObject o = new JSONObject();
            try {
                android.content.Intent b = registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
                if (b != null) {
                    int lvl = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                    int scale = b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                    int pct = (scale > 0 && lvl >= 0) ? Math.round(lvl * 100f / scale) : -1;
                    o.put("level", pct);
                    int status = b.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
                    o.put("charging", status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL);
                    int t = b.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0);
                    if (t > 0) o.put("temp", Math.round(t / 10.0 * 10) / 10.0);
                }
                StatFs st = new StatFs(Environment.getDataDirectory().getPath());
                long total = st.getBlockCountLong() * st.getBlockSizeLong();
                long avail = st.getAvailableBlocksLong() * st.getBlockSizeLong();
                if (total > 0) {
                    o.put("stoPct", Math.round((total - avail) * 100.0 / total));
                    o.put("stoTotal", Math.round(total / 1073741824.0));
                }
                ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                double mt = Math.round(mi.totalMem / 1073741824.0 * 10) / 10.0;
                double ma = Math.round(mi.availMem / 1073741824.0 * 10) / 10.0;
                o.put("memTotal", mt);
                o.put("memUsed", Math.round((mt - ma) * 10) / 10.0);
                o.put("cores", Runtime.getRuntime().availableProcessors());
                o.put("uptimeH", Math.round(SystemClock.elapsedRealtime() / 3600000.0 * 10) / 10.0);
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                NetworkInfo ni = cm.getActiveNetworkInfo();
                if (ni != null && ni.isConnected()) o.put("net", ni.getType() == ConnectivityManager.TYPE_WIFI ? "WIFI" : "4G");
            } catch (Exception e) {}
            return o.toString();
        }
    }

    void toastUi(final boolean ok) {
        runOnUiThread(new Runnable() {
            public void run() {
                try {
                    boolean ar = java.util.Locale.getDefault().getLanguage().startsWith("ar");
                    String msg = ok ? (ar ? "تم الحفظ في الجهاز" : "Saved to device")
                                    : (ar ? "تعذّر الحفظ" : "Could not save");
                    android.widget.Toast.makeText(MainActivity.this, msg, android.widget.Toast.LENGTH_SHORT).show();
                } catch (Exception e) {}
            }
        });
    }

    /* Ask the two permissions Android needs for the monitor to keep working with the app
       closed: an exemption from battery optimisation, and (12+) permission to use exact
       alarms for the watchdog. Both open the system's own screen; asked once. */
    void askBackgroundPermission() {
        try {
            SharedPreferences sp = getSharedPreferences("ph", MODE_PRIVATE);
            if (sp.getBoolean("bgAsked", false)) return;
            sp.edit().putBoolean("bgAsked", true).apply();
            boolean ar = false;
            try { ar = java.util.Locale.getDefault().getLanguage().startsWith("ar"); } catch (Exception e) {}
            final boolean isAr = ar;
            String title = ar ? "تحسين مراقبة الجهاز" : "Improve device monitoring";
            String msg = ar
                ? "عشان مراقبة حالة الجهاز تشتغل في الخلفية من غير ما تقطع، اسمح للتطبيق بالعمل في الخلفية. مش هيستهلك بيانات زيادة."
                : "To keep monitoring device health in the background without interruptions, allow this app to run in the background. It will not use extra data.";
            String ok = ar ? "السماح" : "Allow";
            String no = ar ? "لاحقًا" : "Later";
            new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton(ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            if (Build.VERSION.SDK_INT >= 23) {
                                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                                if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                                    Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                                    i.setData(Uri.parse("package:" + getPackageName()));
                                    startActivity(i);
                                }
                            }
                        } catch (Exception e) {}
                        askExactAlarm(isAr);
                    }
                })
                .setNegativeButton(no, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { askExactAlarm(isAr); }
                })
                .show();
        } catch (Exception e) {}
    }

    void askExactAlarm(boolean ar) {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
                if (am != null && !am.canScheduleExactAlarms()) {
                    Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                }
            }
        } catch (Exception e) {}
    }
}


