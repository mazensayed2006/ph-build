package com.devicehealth.app;

import android.content.Context;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * OURS: the wrapped copy of the chat's encryption key, and the identity blob that lives inside it.
 *
 * It was two methods on MainActivity's javascript bridge, which meant only a page could read it.
 * The recovery screen is native and needs the same blob (the words are `rec.w` in it), so the
 * keystore work moved here: `Bridge.ekLoad()`/`ekSave()` call these and behave exactly as before,
 * and a native screen calls the same two.
 *
 * The key itself never leaves the Android Keystore; this app keeps only the wrapped copy, so
 * nothing outside the app can read it, not even with the files.
 *
 * OURS: the blob lives in a file of its own now, not in the 'ph' preferences.
 *
 * It used to sit in `SharedPreferences("ph")` under `ph_ek_wrapped`, and the sign-out clears that
 * whole file (`NativeSignOut.wipeLocal`). So signing out took this phone's identity key with it, and
 * the first key use afterwards made a new one: everything sealed to the old pair stopped opening,
 * and the 24 words - `rec.w` in the same blob - went with it.
 *
 * The wrapped blob has a file in `noBackupFilesDir` instead. A preferences clear cannot reach it, no
 * backup carries it to another device, and the wrapping is unchanged: AES-GCM under a key that never
 * leaves the Android Keystore. The old location is still read once, moved, and only then removed.
 *
 * DECIDED, do not re-open: the keystore key is NOT bound to the device being unlocked.
 *
 * `setUserAuthenticationRequired(true)` (and StrongBox) would make the key unusable until the person
 * unlocks the phone, which sounds strictly better and is not: this app reads and writes sealed
 * messages, files and avatars from background work - the watch service, the sync, the retry pass for
 * a body whose key had not arrived. All of those would fail on a locked phone, and the chat would
 * stop working exactly when a message arrives and nobody is holding it. The user's own instruction
 * (25 Dec, 21:00) is that this trade is not worth it: the app already keeps the key inside the
 * keystore, the blob out of every backup, and the cache behind the app's own directory, and breaking
 * background sync to raise a bar it already meets elsewhere is the wrong way round.
 */
public final class Ek {

    private static final String ALIAS = "ph_ek_v1";
    private static final String PREF = "ph_ek_wrapped";

    /** The blob's home: a file this app owns, outside every preferences file. */
    private static final String FILE = "ph_ek.blob";

    private Ek() {}

    private static SecretKey key() throws Exception {
        java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        java.security.Key k = ks.getKey(ALIAS, null);
        if (k instanceof SecretKey) return (SecretKey) k;
        javax.crypto.KeyGenerator g = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore");
        g.init(new android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return g.generateKey();
    }

    private static java.io.File home(Context c) {
        return new java.io.File(c.getApplicationContext().getNoBackupFilesDir(), FILE);
    }

    /** The wrapped text in the file, or "" when there is none. */
    private static String readFile(Context c) {
        try {
            java.io.File f = home(c);
            if (!f.exists()) return "";
            long size = f.length();
            if (size <= 0 || size > (1 << 20)) return "";
            byte[] all = new byte[(int) size];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                int off = 0;
                while (off < all.length) {
                    int n = in.read(all, off, all.length - off);
                    if (n <= 0) break;
                    off += n;
                }
                if (off != all.length) return "";
            } finally {
                in.close();
            }
            return new String(all, "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    /** Writes the wrapped text through a temporary copy, so a torn write keeps the old one. */
    private static boolean writeFile(Context c, String wrapped) {
        try {
            java.io.File f = home(c);
            java.io.File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            java.io.File tmp = new java.io.File(f.getPath() + ".new");
            java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
            try {
                out.write(wrapped.getBytes("UTF-8"));
                out.flush();
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (tmp.renameTo(f)) return true;
            return f.delete() && tmp.renameTo(f);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Opens a wrapped value back to the blob, or "" when it cannot. */
    private static String unwrap(String stored) {
        try {
            if (stored == null) return "";
            int at = stored.indexOf(':');
            if (at < 1) return "";
            byte[] iv = android.util.Base64.decode(stored.substring(0, at), android.util.Base64.NO_WRAP);
            byte[] ct = android.util.Base64.decode(stored.substring(at + 1), android.util.Base64.NO_WRAP);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(ci.doFinal(ct), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    /** The wrapped text as stored, wherever it is stored. "" when there is none. */
    static String wrapped(Context c) {
        String inFile = readFile(c);
        if (inFile.length() > 0) return inFile;
        try {
            String legacy = c.getSharedPreferences("ph", Context.MODE_PRIVATE).getString(PREF, "");
            if (legacy != null && legacy.length() > 0) {
                /* reading it is what moves it, the same way load() does */
                load(c);
                return readFile(c);
            }
        } catch (Throwable ignored) {
            /* no preferences to read */
        }
        return "";
    }

    /** Puts a wrapped value back byte for byte: the undo copy's own path. */
    static boolean putWrapped(Context c, String wrapped) {
        if (wrapped == null || wrapped.length() == 0) return false;
        if (!writeFile(c, wrapped)) return false;
        return wrapped.equals(readFile(c));
    }

    /** The blob as the page wrote it, or "" when this install has none. */
    public static String load(Context c) {
        String inFile = readFile(c);
        if (inFile.length() > 0) {
            String plain = unwrap(inFile);
            if (plain.length() > 0) return plain;
        }

        /* the old home, read once. A phone that updated still has its identity in 'ph', and losing it
           here would be the same loss this file exists to prevent - so it is moved, read back, and
           only then removed from the preferences. */
        String legacy = "";
        try {
            legacy = c.getSharedPreferences("ph", Context.MODE_PRIVATE).getString(PREF, "");
        } catch (Throwable ignored) {
            legacy = "";
        }
        if (legacy == null || legacy.length() == 0) return "";
        String plain = unwrap(legacy);
        if (plain.length() == 0) return "";                     /* cannot open it: leave it where it is */

        if (!writeFile(c, legacy)) return plain;                /* the file refused it: keep reading the old copy */
        if (!plain.equals(unwrap(readFile(c)))) return plain;   /* it did not read back: keep the old copy */
        try {
            c.getSharedPreferences("ph", Context.MODE_PRIVATE).edit().remove(PREF).apply();
        } catch (Throwable ignored) {
            /* the copy left behind is stale, and a stale copy is only read when the file is empty */
        }
        Trace.mark("ek.moved");
        return plain;
    }

    /** No blob has ever been written here: this phone has no identity yet. */
    public static final int STATE_ABSENT = 0;

    /** There is a blob and it opens. */
    public static final int STATE_OK = 1;

    /** There is a blob and this phone cannot open it: the keystore key is gone or was invalidated. */
    public static final int STATE_UNREADABLE = 2;

    /**
     * OURS: which of the three this phone is in, because [load] answers "" for two of them.
     *
     * "Never had a blob" and "has one that will not open" are the same empty string out of `load`,
     * and the difference is the whole of a data-loss bug: `IdentityKey.publicB64` mints a new pair
     * when the blob has none, so a read that landed while the keystore could not unwrap the blob
     * made a NEW identity, published it, and every body sealed to the old one stopped opening. On
     * his phone that happened at 02:23 on 27 Dec - one read, one new identity, 31 bodies locked with
     * "no key" - and it must never happen again: an unreadable blob is a state to report, not a
     * reason to make a new key.
     */
    public static int state(Context c) {
        if (c == null) return STATE_ABSENT;
        try {
            String inFile = readFile(c);
            if (inFile.length() > 0) {
                return unwrap(inFile).length() > 0 ? STATE_OK : STATE_UNREADABLE;
            }
            String legacy = "";
            try {
                legacy = c.getSharedPreferences("ph", Context.MODE_PRIVATE).getString(PREF, "");
            } catch (Throwable ignored) {
                legacy = "";
            }
            if (legacy == null || legacy.length() == 0) return STATE_ABSENT;
            return unwrap(legacy).length() > 0 ? STATE_OK : STATE_UNREADABLE;
        } catch (Throwable t) {
            /* a keystore that throws is a blob that cannot be opened, never a phone with no identity */
            return STATE_UNREADABLE;
        }
    }

    /** Writes the blob, wrapped with the keystore key, into its file. False when it did not land. */
    public static boolean save(Context c, String raw) {
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = ci.getIV();
            byte[] body = ci.doFinal(raw.getBytes("UTF-8"));
            String wrapped = android.util.Base64.encodeToString(iv, android.util.Base64.NO_WRAP)
                    + ":" + android.util.Base64.encodeToString(body, android.util.Base64.NO_WRAP);
            if (!writeFile(c, wrapped)) return false;
            /* read it back before saying it landed: a key that is not there is worse than an error */
            if (!raw.equals(unwrap(readFile(c)))) return false;
            try {
                c.getSharedPreferences("ph", Context.MODE_PRIVATE).edit().remove(PREF).apply();
            } catch (Throwable ignored) {
                /* a stale copy is only read when the file is empty */
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * OURS: keep the blob where a sign-out cannot reach it, without changing a byte of it.
     *
     * Called before `NativeSignOut.wipeLocal` clears the 'ph' preferences file. `load` is what moves
     * it, and this answers whether it is in its own file afterwards.
     */
    static boolean keep(Context c) {
        try {
            if (readFile(c).length() > 0) return true;
            String plain = load(c);
            return plain.length() > 0 && readFile(c).length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Forgets the blob and the key behind it: the same wipe the bridge has always done on sign out. */
    static boolean clear(Context c) {
        try {
            try {
                c.getSharedPreferences("ph", Context.MODE_PRIVATE).edit().remove(PREF).apply();
            } catch (Throwable ignored) {
                /* nothing to remove */
            }
            try {
                home(c).delete();
            } catch (Throwable ignored) {
                /* nothing to delete */
            }
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
