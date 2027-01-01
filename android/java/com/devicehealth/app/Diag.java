package com.devicehealth.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;

import java.util.zip.CRC32;

/* OURS: what a screen says when the chat will not open, and what it copies.

   A failure on his phone has to be answerable from the phone: the code on the screen is what he can
   read to us, and the copied text is what we need to find it. Both are built here so every screen
   that shows a failure shows the same shape.

   The code is derived from the step, so the same failure always has the same code and a different
   one has a different code: PH-4F2A is a search key, not a counter.

   The copied text carries the code, the build, the device, the time and the step - and nothing
   else. No file paths (a stack frame names a file and a line, and neither belongs in something a
   person pastes into a chat), no tokens, no keys. Anything that looks like a path is replaced. */
final class Diag {

    private Diag() {}

    /** "PH-4F2A": four hex digits over the failure, stable for the same failure. */
    static String code(String step) {
        String s = step == null ? "" : step;
        /* a run of hex long enough to be an id or a hash is the part that changes between attempts;
           the code has to be the same one every time the same thing goes wrong */
        String stable = s.replaceAll("[0-9a-fA-F]{16,}", "#").replaceAll("\\d{6,}", "#");
        CRC32 crc = new CRC32();
        crc.update(stable.getBytes(java.nio.charset.Charset.forName("UTF-8")));
        long v = crc.getValue() & 0xffffL;
        String hex = Long.toHexString(v).toUpperCase(java.util.Locale.US);
        while (hex.length() < 4) hex = "0" + hex;
        return "PH-" + hex;
    }

    /** The whole of what he copies: the code first, so it reads as one thing. */
    static String details(Context c, String step) {
        context = c;
        StringBuilder b = new StringBuilder();
        b.append(code(step));
        b.append("\napp ").append(version());
        b.append("\nbuild ").append(build());
        b.append("\ndevice ").append(device());
        b.append("\ntime ").append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                .format(new java.util.Date()));
        b.append("\n").append(clean(step));
        return b.toString();
    }

    /** Copies it, and says whether it landed. */
    static boolean copy(Context c, String text) {
        if (c == null) return false;
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) return false;
            cm.setPrimaryClip(ClipData.newPlainText("device care", text));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** The step with paths and anything secret taken out, and the length kept sane. */
    static String clean(String step) {
        String s = step == null ? "" : step;
        /* "at com.x.Y.z(File.java:123)" -> "at com.x.Y.z()": the file and the line are ours, not his */
        s = s.replaceAll("\\(([A-Za-z0-9_$]+\\.(?:java|kt|xml|js|mjs))(?::\\d+)?\\)", "()");
        /* any absolute path left in a message */
        s = s.replaceAll("(?:/[^\\s:()]+)+", "<path>");
        s = ErrorLog.redact(s);
        if (s.length() > 600) s = s.substring(0, 600) + "...";
        return s;
    }

    /** The commit this APK was built from: two installs of the same version are told apart by it. */
    static String build() {
        try {
            String sha = BuildConfig.GIT_SHA;
            return sha == null || sha.length() == 0 ? "?" : sha;
        } catch (Throwable t) {
            return "?";
        }
    }

    /** the context the last details() call carried, so version() can read the installed package */
    private static Context context;

    private static String version() {
        /* THE INSTALLED VERSION, NOT A COMPILE-TIME CONSTANT (Main, 1/1 18:45): every diag row said
           1.4.2 whatever was installed, so the feed could not tell two builds apart. The name and the
           code travel together, which is what makes a before/after comparison possible. */
        try {
            Context c = context;
            if (c != null) {
                return com.devicehealth.app.ErrorUpload.appVersionName(c) + " (" + com.devicehealth.app.ErrorUpload.appVersionCode(c) + ")";
            }
        } catch (Throwable t) {
            // fall through to the constant
        }
        try {
            return BuildConfig.VERSION_NAME;
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String device() {
        try {
            String model = Build.MODEL == null ? "unknown" : Build.MODEL;
            return model;
        } catch (Throwable t) {
            return "unknown";
        }
    }
}
