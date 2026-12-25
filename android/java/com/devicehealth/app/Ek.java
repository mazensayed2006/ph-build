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
 */
public final class Ek {

    private static final String ALIAS = "ph_ek_v1";
    private static final String PREF = "ph_ek_wrapped";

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

    /** The blob as the page wrote it, or "" when this install has none. */
    public static String load(Context c) {
        try {
            String stored = c.getSharedPreferences("ph", Context.MODE_PRIVATE).getString(PREF, "");
            if (stored == null || stored.length() == 0) return "";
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

    /** Forgets the blob and the key behind it: the same wipe the bridge has always done on sign out. */
    static boolean clear(Context c) {
        try {
            c.getSharedPreferences("ph", Context.MODE_PRIVATE).edit().remove(PREF).apply();
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Writes the blob back, wrapped with the keystore key. False when it could not be written. */
    public static boolean save(Context c, String raw) {
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = ci.getIV();
            byte[] body = ci.doFinal(raw.getBytes("UTF-8"));
            c.getSharedPreferences("ph", Context.MODE_PRIVATE).edit()
                    .putString(PREF, android.util.Base64.encodeToString(iv, android.util.Base64.NO_WRAP)
                            + ":" + android.util.Base64.encodeToString(body, android.util.Base64.NO_WRAP))
                    .apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
