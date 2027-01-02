package com.devicehealth.app.update;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.devicehealth.app.R;
import com.devicehealth.app.Trace;

import java.io.File;
import java.util.Locale;

/**
 * OURS. The Updates row, in the six states he approved as mocks (297798950).
 *
 *   nothing known      title, the row's own line, "تحقق"
 *   an update waiting  the version, "حدث" and "إلغاء"
 *   downloading        the numbers, the bar, "إلغاء"
 *   after cancel       "تم إلغاء التنزيل", "تحقق"
 *   up to date         "إنت على آخر إصدار", "تحقق"
 *   check failed       "مش قادر أوصل للسيرفر - جرّب تاني", "تحقق"
 *
 * Three states the mocks did not draw are here because the work between them is visible for a few
 * seconds and a row that shows nothing for six seconds looks broken: checking, checking the
 * downloaded file, and installing. There is no fourth thing: nothing is checked on launch, nothing
 * polls, and nothing posts a notification (his decision, 12:53).
 *
 * The row owns the whole flow - check, resume, verify, install - because splitting it would put the
 * decision "is this file the build we were told about" in one class and the file in another. It runs
 * the work on its own thread and touches views only through the activity's queue.
 */
public final class UpdateRow {

    private static final int IDLE = 0;
    private static final int CHECKING = 1;
    private static final int FOUND = 2;
    private static final int DOWNLOADING = 3;
    private static final int VERIFYING = 4;
    private static final int INSTALLING = 5;
    private static final int CANCELLED = 6;
    private static final int UP_TO_DATE = 7;
    private static final int FAILED = 8;
    private static final int NEED_PERMISSION = 9;

    private final Activity a;
    private final int accent;
    private final int textColor;
    private final int subColor;
    private final int errorColor;

    private final LinearLayout rowView;
    private final TextView title;
    private final TextView sub;
    private final TextView checkBtn;
    private final TextView updateBtn;
    private final TextView cancelBtn;

    private final LinearLayout dlView;
    private final TextView dlTitle;
    private final TextView dlNums;
    private final TextView dlPct;
    private final TextView dlSpeed;
    private final View barFill;
    private final TextView dlCancel;

    private volatile int state = IDLE;
    private volatile boolean cancelled;
    /** Why the last attempt failed, when the reason is known; null means the generic line. */
    private volatile String failReason;
    /** How long the installer is given to answer before silence counts as a failure. */
    private static final long INSTALL_WAIT_MS = 10L * 60L * 1000L;
    /** He pressed cancel: a part on disk is his to keep, but not to resume behind his back. */
    private volatile boolean userCancelled;
    private volatile UpdateManifest manifest;

    private long shownAt;
    private long shownBytes;
    private double speed;

    public UpdateRow(Activity activity, LinearLayout card, LinearLayout.LayoutParams lp,
                     int accent, int textColor, int subColor, int borderColor, int errorColor) {
        this.a = activity;
        this.accent = accent;
        this.textColor = textColor;
        this.subColor = subColor;
        this.errorColor = errorColor;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);

        /* ---- the row: what is happening, and the one button that fits it ---- */
        rowView = new LinearLayout(activity);
        rowView.setOrientation(LinearLayout.HORIZONTAL);
        rowView.setGravity(Gravity.CENTER_VERTICAL);
        rowView.setPaddingRelative(0, dp(12), 0, dp(12));

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        title = new TextView(activity);
        title.setText(R.string.native_update_title);
        title.setTextSize(15);
        title.setTextColor(textColor);
        sub = new TextView(activity);
        sub.setText(R.string.native_update_sub);
        sub.setTextSize(12);
        sub.setTextColor(subColor);
        sub.setPaddingRelative(0, dp(3), 0, 0);
        texts.addView(title);
        texts.addView(sub);
        rowView.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        checkBtn = button(R.string.native_update_check, false);
        checkBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { check(); }
        });
        updateBtn = button(R.string.native_update_start, true);
        updateBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (state == NEED_PERMISSION) {
                    if (!UpdateInstaller.askUnknownSources(a)) {
                        /* no such screen on this device: say so rather than leave the tap silent */
                        setState(FAILED);
                    }
                    return;
                }
                startDownload();
            }
        });
        cancelBtn = textButton(R.string.native_update_cancel);
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cancel(); }
        });
        rowView.addView(checkBtn);
        rowView.addView(updateBtn);
        rowView.addView(cancelBtn);

        /* ---- the download block: the numbers, the bar, and cancel ---- */
        dlView = new LinearLayout(activity);
        dlView.setOrientation(LinearLayout.VERTICAL);
        dlView.setPaddingRelative(0, dp(14), 0, dp(10));
        dlView.setVisibility(View.GONE);

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        dlTitle = new TextView(activity);
        dlTitle.setText(R.string.native_update_title);
        dlTitle.setTextSize(15);
        dlTitle.setTextColor(textColor);
        top.addView(dlTitle);

        LinearLayout nums = new LinearLayout(activity);
        nums.setOrientation(LinearLayout.HORIZONTAL);
        nums.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams numsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        numsLp.setMarginStart(dp(10));
        dlNums = new TextView(activity);
        dlNums.setTextSize(11);
        dlNums.setTextColor(subColor);
        dlNums.setTextDirection(View.TEXT_DIRECTION_LTR);
        dlPct = new TextView(activity);
        dlPct.setTextSize(11);
        dlPct.setTextColor(accent);
        dlPct.setTextDirection(View.TEXT_DIRECTION_LTR);
        dlPct.setPaddingRelative(dp(8), 0, dp(8), 0);
        dlSpeed = new TextView(activity);
        dlSpeed.setTextSize(11);
        dlSpeed.setTextColor(subColor);
        dlSpeed.setTextDirection(View.TEXT_DIRECTION_LTR);
        nums.addView(dlNums);
        nums.addView(dlPct);
        nums.addView(dlSpeed);
        top.addView(nums, numsLp);
        dlView.addView(top);

        LinearLayout track = new LinearLayout(activity);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(round(0xFFE2E8EB, dp(6)));
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        trackLp.topMargin = dp(10);
        barFill = new View(activity);
        barFill.setBackground(round(accent, dp(6)));
        barFill.setLayoutParams(new LinearLayout.LayoutParams(0, dp(6)));
        track.addView(barFill);
        dlView.addView(track, trackLp);

        dlCancel = textButton(R.string.native_update_cancel);
        dlCancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cancel(); }
        });
        LinearLayout foot = new LinearLayout(activity);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setPaddingRelative(0, dp(4), 0, 0);
        foot.addView(dlCancel);
        dlView.addView(foot);

        box.addView(rowView);
        box.addView(dlView);
        card.addView(box, lp);

        render();
    }

    /* ---------- what he can tap ---------- */

    /** Ask the worker what the newest build is. The only way a check ever happens. */
    public void check() {
        if (state == DOWNLOADING || state == VERIFYING) return;
        failReason = null;
        setState(CHECKING);
        run(new Runnable() {
            public void run() {
                try {
                    UpdateManifest m = UpdateHttp.manifest(a);
                    manifest = m;
                    int installed = installedVersionCode();
                    if (m == null || !m.isNewerThan(installed)) {
                        setState(UP_TO_DATE);
                        return;
                    }
                    setState(FOUND);
                } catch (Throwable t) {
                    setState(FAILED);
                }
            }
        });
    }

    /** He said yes to the build that was found. Resumes a partial that belongs to it. */
    private void startDownload() {
        final UpdateManifest m = manifest;
        if (m == null) {
            check();
            return;
        }
        failReason = null;
        cancelled = false;
        userCancelled = false;
        /* THE SERVICE OWNS THE TRANSFER WHEN IT CAN START (31/12, build 149). Leaving the settings
           page, locking the screen or minimizing the app no longer ends the download, because it is
           no longer a daemon thread in this Activity. If the service cannot start at all - Android
           12+ refuses a foreground start from the background, and a vendor ROM may refuse anything -
           this method falls through to the thread it always used, so the download never stops
           silently and nothing regresses. */
        if (UpdateDownloadService.start(a, m)) {
            setState(DOWNLOADING);
            watchService();
            return;
        }
        Trace.mark("update.download.thread-fallback");
        setState(DOWNLOADING);
        run(new Runnable() {
            public void run() {
                try {
                    UpdateFiles.discardOthers(a, m.versionCode);
                    long from = UpdateFiles.resumable(a, m);
                    File part = UpdateFiles.part(a, m.versionCode);
                    if (from >= m.size) {
                        /* THE FILE IS ALREADY ALL HERE. A download that finished and was killed
                           before the rename leaves a part at the announced size; asking for a range
                           from there is a 416 and throws away a complete file. The hash decides. */
                        Trace.mark("update.part.complete " + from);
                    } else try {
                        UpdateHttp.download(a, m, part, from, progress, isCancelled);
                    } catch (UpdateHttp.RangePastEnd e) {
                        /* the byte we asked from is past the end of the file the worker holds: the
                           partial is not a prefix of this build any more */
                        /* the byte we asked from is past the end of what the worker holds. The
                           contract says: read /api/update once more, then restart from zero once. */
                        UpdateFiles.drop(part);
                        UpdateFiles.drop(UpdateFiles.sidecar(a, m.versionCode));
                        UpdateManifest again = null;
                        try { again = UpdateHttp.manifest(a); } catch (Throwable ignored) { }
                        if (again != null && (again.versionCode != m.versionCode
                                || again.size != m.size || !again.sha256.equals(m.sha256))) {
                            /* a DIFFERENT build is published now, so this one cannot be finished:
                               the numbers the hash will be checked against have moved. Show it and
                               let him tap again, rather than finishing the old file under the new
                               manifest's name. */
                            Trace.mark("update.manifest.moved " + again.versionCode);
                            manifest = again;
                            setState(FOUND);
                            return;
                        }
                        /* the same build: the partial was past the end for some other reason, so
                           the contract's restart from zero once applies */
                        UpdateHttp.download(a, m, part, 0L, progress, isCancelled);
                    } catch (UpdateHttp.Restart e) {
                        UpdateFiles.drop(part);
                        UpdateFiles.drop(UpdateFiles.sidecar(a, m.versionCode));
                        UpdateHttp.download(a, m, part, 0L, progress, isCancelled);
                    }
                    if (cancelled) {
                        setState(CANCELLED);
                        return;
                    }
                    setState(VERIFYING);
                    UpdateVerifier.Verdict v = UpdateVerifier.check(a, part, m);
                    if (!v.ok) {
                        UpdateFiles.drop(part);
                        UpdateFiles.drop(UpdateFiles.sidecar(a, m.versionCode));
                        setState(FAILED);
                        return;
                    }
                    /* the only moment the installer's file comes into being: a rename of a file
                       that already passed size, hash and certificate */
                    File ready = UpdateFiles.ready(a, m.versionCode);
                    UpdateFiles.drop(ready);
                    if (!part.renameTo(ready)) {
                        UpdateFiles.drop(part);
                        setState(FAILED);
                        return;
                    }
                    UpdateFiles.drop(UpdateFiles.sidecar(a, m.versionCode));
                    if (!UpdateInstaller.canInstall(a)) {
                        setState(NEED_PERMISSION);
                        return;
                    }
                    installReady(m.versionCode);
                } catch (UpdateHttp.Stopped s) {
                    setState(CANCELLED);
                } catch (Throwable t) {
                    if (cancelled) {
                        setState(CANCELLED);
                    } else {
                        setState(FAILED);
                    }
                }
            }
        });
    }

    private void installReady(int versionCode) {
        File ready = UpdateFiles.ready(a, versionCode);
        failReason = null;
        setState(INSTALLING);
        if (UpdateInstaller.install(a, ready, versionCode)) {
            /* the installer answers later, through UpdateInstallReceiver; the row waits there,
               and stops waiting if no answer comes at all */
            armInstallWait();
            return;
        }
        failReason = a.getString(R.string.native_update_install_failed);
        setState(FAILED);
    }

    /** Watches the service's own numbers until it finishes, fails, or stops running. */
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        public void run() {
            if (state != DOWNLOADING) return;
            if (UpdateDownloadService.error != null) {
                Trace.mark("update.service.error " + UpdateDownloadService.error);
                setState(FAILED);
                return;
            }
            if (UpdateDownloadService.finished) {
                installReady(UpdateDownloadService.versionCode);
                return;
            }
            if (!UpdateDownloadService.running) {
                /* stopped without an error and without finishing: nothing is downloading, and the
                   row must not keep saying it is */
                setState(FAILED);
                return;
            }
            paintProgress(UpdateDownloadService.written, UpdateDownloadService.total);
            ui.postDelayed(this, 400L);
        }
    };

    private void watchService() {
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    private void cancel() {
        userCancelled = true;
        UpdateDownloadService.stop(a);
        ui.removeCallbacks(tick);
        if (state == FOUND) {
            /* nothing has been downloaded yet: cancel simply puts the row back */
            setState(IDLE);
            return;
        }
        cancelled = true;
        if (state != DOWNLOADING) return;
        setState(CANCELLED);
    }

    /** Back on the screen: the installer may have answered while the app was in the background. */
    public void onResume() {
        if (state == DOWNLOADING || state == VERIFYING) return;
        /* BACK ON THE PAGE WHILE THE SERVICE IS STILL DOWNLOADING: show its numbers, not a fresh row. */
        if (UpdateDownloadService.running && manifest != null
            && UpdateDownloadService.versionCode == manifest.versionCode) {
            setState(DOWNLOADING);
            watchService();
            return;
        }
        /* AND A DOWNLOAD THAT WAS INTERRUPTED BEFORE THIS CHANGE IS PICKED UP, unless he cancelled
           it himself: a part on disk that belongs to this build is a transfer to continue, not a
           thing to make him ask for again. */
        if (!userCancelled && manifest != null && UpdateFiles.resumable(a, manifest) > 0L) {
            startDownload();
            return;
        }
        /* THE ANSWER IS READ IN EVERY STATE, including installing: waiting on that state and never
           looking at what the installer said is how the row used to hang there for good. */
        if (consumeInstallResult()) return;
        if (state == INSTALLING) {
            armInstallWait();
            return;
        }
        /* a fresh screen after the app was killed or replaced mid-install: the build it was handed
           is on disk, so the row says installing and keeps waiting for the answer */
        if (a.getSharedPreferences("ph", Context.MODE_PRIVATE)
                .getInt(UpdateInstaller.KEY_TARGET, 0) > 0) {
            setState(INSTALLING);
            armInstallWait();
        }
    }

    /**
     * The installer's answer, checked against the package that is actually on the phone.
     * "Installed" is not what the installer says; it is the version code the phone reports after it.
     */
    private boolean consumeInstallResult() {
        android.content.SharedPreferences p = a.getSharedPreferences("ph", Context.MODE_PRIVATE);
        String result = p.getString(UpdateInstaller.KEY_RESULT, "");
        if (result.length() == 0) return false;
        int target = p.getInt(UpdateInstaller.KEY_TARGET, 0);
        p.edit()
                .remove(UpdateInstaller.KEY_RESULT)
                .remove(UpdateInstaller.KEY_TARGET)
                .remove(UpdateInstaller.KEY_AT)
                .commit();
        ui.removeCallbacks(installTimeout);
        if (!UpdateInstaller.RESULT_OK.equals(result)) {
            Trace.mark("update.install.reported failed target=" + target);
            failReason = a.getString(R.string.native_update_install_failed);
            setState(FAILED);
            return true;
        }
        int now = installedVersionCode();
        Trace.mark("update.install.done target=" + target + " now=" + now);
        if (target > 0 && now != target) {
            /* the installer said it worked and the phone disagrees: that is a failure, not a success,
               and it is the one case where the row must not say "on the latest version" */
            failReason = a.getString(R.string.native_update_still_old);
            setState(FAILED);
            return true;
        }
        failReason = null;
        /* THE FILE IS SPENT. It was the installer's source, the install happened, and what is left
           is about 76 MB of nothing in the app's own storage. */
        if (target > 0) {
            UpdateFiles.drop(UpdateFiles.ready(a, target));
            UpdateFiles.drop(UpdateFiles.part(a, target));
            UpdateFiles.drop(UpdateFiles.sidecar(a, target));
            Trace.mark("update.files.cleared target=" + target);
        }
        setState(UP_TO_DATE);
        return true;
    }

    /** Waits for the installer's answer, and stops waiting: silence is a failure with a reason. */
    private void armInstallWait() {
        ui.removeCallbacks(installTimeout);
        long at = a.getSharedPreferences("ph", Context.MODE_PRIVATE)
                .getLong(UpdateInstaller.KEY_AT, 0L);
        long waited = at > 0 ? System.currentTimeMillis() - at : INSTALL_WAIT_MS;
        long left = INSTALL_WAIT_MS - waited;
        if (left <= 0L) {
            Trace.mark("update.install.timeout waited=" + waited);
            clearInstallTarget();
            failReason = a.getString(R.string.native_update_no_answer);
            setState(FAILED);
            return;
        }
        ui.postDelayed(installTimeout, left);
    }

    /** The wait is over, one way or another: nothing is pending any more, so no second wait starts. */
    private void clearInstallTarget() {
        a.getSharedPreferences("ph", Context.MODE_PRIVATE).edit()
                .remove(UpdateInstaller.KEY_TARGET)
                .remove(UpdateInstaller.KEY_AT)
                .commit();
    }

    private final Runnable installTimeout = new Runnable() {
        public void run() {
            if (state != INSTALLING) return;
            Trace.mark("update.install.timeout");
            clearInstallTarget();
            failReason = a.getString(R.string.native_update_no_answer);
            setState(FAILED);
        }
    };

    /** The permission screen came back. If it was granted, the verified file installs now. */
    public void onActivityResult(int requestCode, int resultCode) {
        if (requestCode != UpdateInstaller.REQ_UNKNOWN_SOURCES) return;
        if (state == NEED_PERMISSION && UpdateInstaller.canInstall(a) && manifest != null) {
            installReady(manifest.versionCode);
        }
    }

    /* ---------- the states ---------- */

    private void setState(int next) {
        state = next;
        a.runOnUiThread(new Runnable() {
            public void run() { render(); }
        });
    }

    private void render() {
        if (a.isFinishing()) return;
        int s = state;
        boolean downloading = s == DOWNLOADING;
        rowView.setVisibility(downloading ? View.GONE : View.VISIBLE);
        dlView.setVisibility(downloading ? View.VISIBLE : View.GONE);

        checkBtn.setVisibility(View.GONE);
        updateBtn.setVisibility(View.GONE);
        cancelBtn.setVisibility(View.GONE);
        sub.setTextColor(subColor);

        if (downloading) {
            dlTitle.setText(R.string.native_update_title);
            dlCancel.setText(R.string.native_update_cancel);
            return;
        }

        switch (s) {
            case CHECKING:
                sub.setText(R.string.native_update_checking);
                break;
            case FOUND:
                sub.setText(manifest == null ? "" : manifest.label());
                updateBtn.setVisibility(View.VISIBLE);
                cancelBtn.setVisibility(View.VISIBLE);
                break;
            case VERIFYING:
                sub.setText(R.string.native_update_verifying);
                break;
            case INSTALLING:
                sub.setText(R.string.native_update_installing);
                break;
            case CANCELLED:
                sub.setText(R.string.native_update_cancelled);
                sub.setTextColor(accent);
                checkBtn.setVisibility(View.VISIBLE);
                break;
            case UP_TO_DATE:
                sub.setText(R.string.native_update_latest);
                sub.setTextColor(accent);
                checkBtn.setVisibility(View.VISIBLE);
                break;
            case FAILED:
                sub.setText(failReason != null ? failReason : a.getString(R.string.native_update_failed));
                sub.setTextColor(errorColor);
                checkBtn.setVisibility(View.VISIBLE);
                break;
            case NEED_PERMISSION:
                sub.setText(R.string.native_update_need_permission);
                sub.setTextColor(accent);
                updateBtn.setVisibility(View.VISIBLE);
                break;
            case IDLE:
            default:
                sub.setText(R.string.native_update_sub);
                checkBtn.setVisibility(View.VISIBLE);
                break;
        }
    }

    private void paintProgress(long written, long total) {
        if (a.isFinishing()) return;
        long now = System.currentTimeMillis();
        if (now - shownAt > 250L) {
            long deltaBytes = written - shownBytes;
            long deltaMs = Math.max(1L, now - shownAt);
            if (shownAt > 0 && deltaBytes > 0) {
                speed = (deltaBytes * 1000.0) / deltaMs;
            }
            shownAt = now;
            shownBytes = written;
        }
        int pct = total > 0 ? (int) Math.min(100L, (written * 100L) / total) : 0;
        dlNums.setText(size(written) + " " + a.getString(R.string.native_update_of) + " " + size(total));
        dlPct.setText(pct + "%");
        dlSpeed.setText(speed > 0 ? size((long) speed) + "/s" : "");
        View track = (View) barFill.getParent();
        int w = track == null ? 0 : track.getWidth();
        ViewGroup.LayoutParams lp = barFill.getLayoutParams();
        lp.width = Math.max(1, (int) (w * (pct / 100.0)));
        barFill.setLayoutParams(lp);
    }

    private final UpdateHttp.Progress progress = new UpdateHttp.Progress() {
        public void on(final long written, final long total) {
            a.runOnUiThread(new Runnable() {
                public void run() { paintProgress(written, total); }
            });
        }
    };

    private final UpdateHttp.Cancelled isCancelled = new UpdateHttp.Cancelled() {
        public boolean cancelled() { return cancelled; }
    };

    /* ---------- the pieces ---------- */

    private void run(final Runnable body) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    body.run();
                } catch (Throwable ignored) {
                    /* every path inside sets its own state; a throw here is already reported */
                }
            }
        }, "update");
        t.setDaemon(true);
        t.start();
    }

    private int installedVersionCode() {
        try {
            return (int) (Build.VERSION.SDK_INT >= 28
                    ? a.getPackageManager().getPackageInfo(a.getPackageName(), 0).getLongVersionCode()
                    : a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionCode);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 5.6 MB, 1.2 MB/s: the units a person reads, not bytes. */
    private static String size(long bytes) {
        if (bytes <= 0) return "0 MB";
        double mb = bytes / (1024.0 * 1024.0);
        if (mb >= 10) return String.format(Locale.US, "%.0f MB", mb);
        if (mb >= 1) return String.format(Locale.US, "%.1f MB", mb);
        double kb = bytes / 1024.0;
        return String.format(Locale.US, "%.0f KB", kb);
    }

    private TextView button(int textRes, boolean filled) {
        TextView v = new TextView(a);
        v.setText(textRes);
        v.setTextSize(13);
        v.setGravity(Gravity.CENTER);
        v.setPaddingRelative(dp(14), dp(8), dp(14), dp(8));
        if (filled) {
            v.setTextColor(0xFF04241A);
            v.setBackground(round(accent, dp(10)));
        } else {
            v.setTextColor(accent);
            v.setBackground(round(0x00000000, dp(10), dp(1), accent));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(8));
        v.setLayoutParams(lp);
        return v;
    }

    private TextView textButton(int textRes) {
        TextView v = new TextView(a);
        v.setText(textRes);
        v.setTextSize(13);
        v.setTextColor(subColor);
        v.setGravity(Gravity.CENTER);
        v.setPaddingRelative(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(4));
        v.setLayoutParams(lp);
        return v;
    }

    private GradientDrawable round(int fill, int radius) {
        return round(fill, radius, 0, 0);
    }

    private GradientDrawable round(int fill, int radius, int stroke, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radius);
        d.setColor(fill);
        if (stroke > 0) d.setStroke(stroke, strokeColor);
        return d;
    }

    private int dp(int v) {
        return Math.round(a.getResources().getDisplayMetrics().density * v);
    }
}
