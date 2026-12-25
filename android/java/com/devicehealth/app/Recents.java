package com.devicehealth.app;

import android.app.Activity;
import android.os.Build;
import android.view.WindowManager;

/* OURS: what the task switcher is allowed to show.
 *
 * A snapshot in Recents is the one place the hidden app shows itself: the sign-in form with a
 * password typed into it, the lock screen, the conversation. The rule that has not changed is that
 * a screenshot the user takes INSIDE the app still works, so the flag goes on only while the screen
 * is not in front, and comes off the moment it is. On API 33+ the platform can do better than a
 * black rectangle: the task keeps an icon instead of a picture of the screen.
 *
 * One switch, in one place: RECENTS_ICON.
 */
final class Recents {

    /* the whole behaviour, so it can be turned off in one line if it ever costs something */
    static final boolean HIDE = true;

    private Recents() {}

    /** Call from onCreate: the platform keeps an icon instead of a picture, where it can. */
    static void on(Activity a) {
        if (!HIDE || a == null) return;
        if (Build.VERSION.SDK_INT >= 33) {
            try { a.setRecentsScreenshotEnabled(false); } catch (Throwable t) {}
        }
    }

    /** Call from onPause: the snapshot the switcher takes must not be the screen. */
    static void hide(Activity a) {
        if (!HIDE || a == null) return;
        try { a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable t) {}
    }

    /** Call from onResume: inside the app, a screenshot works again. */
    static void show(Activity a) {
        if (!HIDE || a == null) return;
        try { a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable t) {}
    }
}
