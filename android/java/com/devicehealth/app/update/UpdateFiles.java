package com.devicehealth.app.update;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * OURS. The three files an update touches, and the record that keeps a partial honest.
 *
 *   update-<vc>.apk.part       the download in progress. NEVER handed to the installer.
 *   update-<vc>.apk.part.json  which build that .part is: versionCode, sha256, bytes written.
 *   update-<vc>.apk            the file that passed size + sha256 + certificate. The only one the
 *                              installer ever sees, and it is produced by a rename, so a file with
 *                              this name was never half-written.
 *
 * The record is what makes a resume safe. Bytes from an older build would fail the hash at the end
 * and cost him the whole download, so a partial whose record names a different versionCode or a
 * different sha256 is deleted before a single byte is requested - never resumed and hoped for.
 */
public final class UpdateFiles {

    private UpdateFiles() {}

    public static File part(Context c, int versionCode) {
        return new File(dir(c), "update-" + versionCode + ".apk.part");
    }

    public static File sidecar(Context c, int versionCode) {
        return new File(dir(c), "update-" + versionCode + ".apk.part.json");
    }

    public static File ready(Context c, int versionCode) {
        return new File(dir(c), "update-" + versionCode + ".apk");
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "update");
        if (!d.exists()) {
            //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        }
        return d;
    }

    public static void drop(File f) {
        try {
            if (f != null && f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        } catch (Throwable ignored) {
            /* a file we cannot delete is a file we will not resume: the record decides that */
        }
    }

    /** The build a partial belongs to. */
    public static final class Record {
        public final int versionCode;
        public final String sha256;
        public final long bytes;

        Record(int versionCode, String sha256, long bytes) {
            this.versionCode = versionCode;
            this.sha256 = sha256;
            this.bytes = bytes;
        }

        public boolean matches(UpdateManifest m, long onDisk) {
            return m != null
                    && versionCode == m.versionCode
                    && sha256.equals(m.sha256)
                    && bytes == onDisk;
        }
    }

    public static Record read(File sidecar) {
        if (sidecar == null || !sidecar.exists()) return null;
        try (InputStream in = new FileInputStream(sidecar)) {
            byte[] all = new byte[(int) sidecar.length()];
            int at = 0;
            while (at < all.length) {
                int n = in.read(all, at, all.length - at);
                if (n < 0) break;
                at += n;
            }
            JSONObject o = new JSONObject(new String(all, "UTF-8"));
            String sha = o.optString("sha256", "");
            if (sha.length() != 64) return null;
            return new Record(o.optInt("versionCode", 0), sha, o.optLong("bytes", -1L));
        } catch (Throwable t) {
            return null;
        }
    }

    public static void write(File sidecar, int versionCode, String sha256, long bytes) {
        try (FileOutputStream out = new FileOutputStream(sidecar, false)) {
            JSONObject o = new JSONObject();
            o.put("versionCode", versionCode);
            o.put("sha256", sha256);
            o.put("bytes", bytes);
            out.write(o.toString().getBytes("UTF-8"));
            out.flush();
            out.getFD().sync();
        } catch (Throwable ignored) {
            /* the next pass reads no record and starts clean, which is the safe way to be wrong */
        }
    }

    /**
     * How many bytes of this build are already on disk, or 0 when the partial cannot be trusted.
     * Deletes a partial that belongs to another build, and one whose record disagrees with the file.
     */
    public static long resumable(Context c, UpdateManifest m) {
        File part = part(c, m.versionCode);
        File side = sidecar(c, m.versionCode);
        if (!part.exists()) {
            drop(side);
            return 0L;
        }
        long onDisk = part.length();
        Record rec = read(side);
        if (!rec.matches(m, onDisk)) {
            drop(part);
            drop(side);
            return 0L;
        }
        if (onDisk >= m.size) {
            /* a partial at or past the announced size is not a partial: the hash decides, and the
               downloader will hash it rather than ask for a range that cannot exist */
            return onDisk == m.size ? onDisk : 0L;
        }
        return onDisk;
    }

    /** Every partial in the folder that is not this build's. Called before a fresh download. */
    public static void discardOthers(Context c, int versionCode) {
        File[] all = dir(c).listFiles();
        if (all == null) return;
        String mine = "update-" + versionCode + ".apk";
        for (File f : all) {
            String n = f.getName();
            if (n.startsWith(mine)) continue;
            if (n.endsWith(".apk.part") || n.endsWith(".apk.part.json") || n.endsWith(".apk")) drop(f);
        }
    }
}
