package com.devicehealth.app.update;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import com.devicehealth.app.Trace;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/**
 * OURS. The checks a downloaded package passes before the installer is allowed to see it.
 *
 * The media path proves a file by opening it: the GCM tag refuses anything that was tampered with.
 * That is not a hash and it says nothing about who signed a package, so none of it carries over.
 * What a package needs is checked here, in this order:
 *
 *   size    the bytes on disk are the size the manifest announced
 *   sha256  the bytes hash to the manifest's sha256
 *   signer  the package inside is this app, at the version the manifest named, signed by the same
 *           key as the app that is installed
 *
 * The signer check is what makes the other two worth doing: a hash proves the file is the one the
 * worker described, and the certificate proves the worker could not have described someone else's
 * package in its place.
 */
public final class UpdateVerifier {

    private UpdateVerifier() {}

    public static final class Verdict {
        public final boolean ok;
        /** "", "size", "sha256", "package", "version" or "signer". */
        public final String reason;

        Verdict(boolean ok, String reason) {
            this.ok = ok;
            this.reason = reason;
        }
    }

    public static Verdict check(Context c, File apk, UpdateManifest m) {
        if (apk == null || !apk.exists()) return new Verdict(false, "size");
        long onDisk = apk.length();
        if (onDisk != m.size) {
            Trace.mark("update.check.size " + onDisk + " wanted " + m.size);
            return new Verdict(false, "size");
        }
        String sha = sha256(apk);
        if (sha == null || !sha.equalsIgnoreCase(m.sha256)) {
            Trace.mark("update.check.sha256 " + (sha == null ? "?" : sha.substring(0, 12)));
            return new Verdict(false, "sha256");
        }
        return signer(c, apk, m);
    }

    private static Verdict signer(Context c, File apk, UpdateManifest m) {
        PackageManager pm = c.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
        PackageInfo archive;
        try {
            archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        } catch (Throwable t) {
            archive = null;
        }
        if (archive == null) return new Verdict(false, "package");
        if (!c.getPackageName().equals(archive.packageName)) {
            Trace.mark("update.check.package " + archive.packageName);
            return new Verdict(false, "package");
        }
        long vc = Build.VERSION.SDK_INT >= 28 ? archive.getLongVersionCode() : archive.versionCode;
        if (vc != m.versionCode) {
            Trace.mark("update.check.version " + vc + " wanted " + m.versionCode);
            return new Verdict(false, "version");
        }
        String mine = installedSigner(pm, c.getPackageName(), flags);
        String theirs = signerOf(archive, flags);
        if (mine == null || theirs == null || !mine.equals(theirs)) {
            Trace.mark("update.check.signer " + (theirs == null ? "?" : theirs.substring(0, 8)));
            return new Verdict(false, "signer");
        }
        return new Verdict(true, "");
    }

    private static String installedSigner(PackageManager pm, String pkg, int flags) {
        try {
            return signerOf(pm.getPackageInfo(pkg, flags), flags);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String signerOf(PackageInfo info, int flags) {
        if (info == null) return null;
        Signature[] sigs = null;
        if (Build.VERSION.SDK_INT >= 28 && info.signingInfo != null) {
            sigs = info.signingInfo.hasMultipleSigners()
                    ? info.signingInfo.getApkContentsSigners()
                    : info.signingInfo.getSigningCertificateHistory();
        } else if (info.signatures != null) {
            sigs = info.signatures;
        }
        if (sigs == null || sigs.length == 0) return null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(sigs[0].toByteArray());
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    public static String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            while (true) {
                int n = in.read(buf);
                if (n < 0) break;
                md.update(buf, 0, n);
            }
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }
}
