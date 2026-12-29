package com.devicehealth.app.update;

import org.json.JSONObject;

import java.util.Locale;

/**
 * OURS. One published build, as the worker describes it.
 *
 * The manifest is the only thing that says an update exists. Nothing on this phone checks on launch
 * and nothing polls (his decision, 12:53): the row in the settings screen asks when he taps it, and
 * that answer is the only one this app ever sees.
 *
 * THE SHAPE IS THE WORKER'S, NOT MINE: `GET /api/update` answers exactly versionCode, versionName,
 * sha256, size and url, and nothing else. A 404 with code `no_build` means nothing is published; a
 * 503 means the store or the database could not answer, which is "later" - never "no build".
 *
 * A manifest without a full sha256, a size and a key is not a build this app can verify, so it is
 * refused here rather than halfway through a download: every later step - the resume check, the
 * hash, the certificate - is built on these four numbers being present.
 */
public final class UpdateManifest {

    public final int versionCode;
    public final String versionName;
    public final String sha256;
    public final long size;
    public final String url;

    public UpdateManifest(int versionCode, String versionName, String sha256, long size, String url) {
        this.versionCode = versionCode;
        this.versionName = versionName == null ? "" : versionName;
        this.sha256 = sha256;
        this.size = size;
        this.url = url;
    }

    /** Null when nothing is published yet (versionCode 0) or the answer is not a usable build. */
    public static UpdateManifest from(JSONObject o) {
        if (o == null) return null;
        int vc = o.optInt("versionCode", 0);
        if (vc <= 0) return null;
        String sha = o.optString("sha256", "").toLowerCase(Locale.US);
        String url = o.optString("url", "");
        long size = o.optLong("size", 0L);
        if (sha.length() != 64 || url.length() == 0 || size <= 0L) return null;
        for (int i = 0; i < sha.length(); i++) {
            char ch = sha.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f');
            if (!hex) return null;
        }
        return new UpdateManifest(vc, o.optString("versionName", ""), sha, size, url);
    }

    public boolean isNewerThan(int installedVersionCode) {
        return versionCode > installedVersionCode;
    }

    /** The line the row shows when a build is waiting: the version, not the build number alone. */
    public String label() {
        if (versionName.length() == 0) return String.valueOf(versionCode);
        return versionName + " (" + versionCode + ")";
    }
}
