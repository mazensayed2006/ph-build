package com.devicehealth.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.CancellationSignal;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/* OURS: the fingerprint unlock, for the native PIN screen.

   This is the same lock the WebView already uses (MainActivity, "fingerprint / face unlock for the
   chat lock"): one key in the phone's own keystore under BIO_ALIAS, made with
   setUserAuthenticationRequired(true) and setInvalidatedByBiometricEnrollment(true), so the system
   destroys it the moment a new fingerprint is enrolled. The key is never used to encrypt anything -
   opening it is only the question "has this phone gained a fingerprint since the PIN was last
   typed?", and init() throwing KeyPermanentlyInvalidatedException is the whole answer. The prompt
   itself carries no crypto object, so it shows on every sensor: fingerprint, under-display
   fingerprint or face.

   The alias and the "bio" preference are the same ones MainActivity uses, so turning the fingerprint
   on in the settings sheet and opening the app from this screen agree about the state. The keystore
   work is duplicated here on purpose: MainActivity's copies are private and this screen is not wired
   into it yet, so nothing in the existing file has to change for this one to exist. */
final class BioUnlock {

    static final String ALIAS = "ph_bio_unlock";
    private static final String PREFS = "ph";
    private static final String KEY_ON = "bio";

    interface Result {
        void onResult(boolean ok, String why);   /* why: "" ok, "cancel", "invalidated", "error", "old" */
    }

    private BioUnlock() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        try {
            return prefs(c).getBoolean(KEY_ON, false);
        } catch (Throwable t) {
            return false;
        }
    }

    static void setEnabled(Context c, boolean on) {
        try {
            prefs(c).edit().putBoolean(KEY_ON, on).apply();
        } catch (Throwable t) {}
    }

    /* the phone can show a biometric prompt at all (a sensor is enrolled and usable) */
    static boolean available(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                android.hardware.biometrics.BiometricManager bm =
                        c.getSystemService(android.hardware.biometrics.BiometricManager.class);
                return bm != null && bm.canAuthenticate(
                        android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;
            }
            androidx.biometric.BiometricManager legacy = androidx.biometric.BiometricManager.from(c);
            return legacy.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                    == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Throwable t) {
            return false;
        }
    }

    /* "missing" nothing made yet, "ok" the key still opens, "invalidated" the phone gained a
       fingerprint and the system destroyed the key */
    static String keyState() {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (!ks.containsAlias(ALIAS)) return "missing";
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            SecretKey k = (SecretKey) ks.getKey(ALIAS, null);
            c.init(Cipher.ENCRYPT_MODE, k);
            return "ok";
        } catch (android.security.keystore.KeyPermanentlyInvalidatedException e) {
            return "invalidated";
        } catch (Throwable t) {
            return "ok";
        }
    }

    static void makeKey() throws Exception {
        KeyGenerator kg = KeyGenerator.getInstance(
                android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT
                        | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build());
        kg.generateKey();
    }

    static void dropKey() {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
        } catch (Throwable t) {}
    }

    /* turns the fingerprint on: a fresh key, and the flag the settings sheet reads */
    static boolean turnOn() {
        try {
            dropKey();
            makeKey();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static void turnOff(Context c) {
        dropKey();
        setEnabled(c, false);
    }

    /* the web's rule, kept as it is: the button (and the automatic prompt) only exists when this
       build can really show it - a sensor, the setting on, and a key that was not invalidated */
    static boolean canOpen(Context c) {
        return available(c) && enabled(c) && !"invalidated".equals(keyState()) && Build.VERSION.SDK_INT >= 28;
    }

    /* shows the prompt. The result comes back on the main thread. */
    static void ask(final Activity act, final Result cb) {
        act.runOnUiThread(new Runnable() {
            public void run() {
                try {
                    if (Build.VERSION.SDK_INT < 28) {
                        cb.onResult(false, "old");
                        return;
                    }
                    if ("invalidated".equals(keyState())) {
                        cb.onResult(false, "invalidated");
                        return;
                    }
                    java.util.concurrent.Executor ex = new java.util.concurrent.Executor() {
                        public void execute(Runnable r) {
                            act.runOnUiThread(r);
                        }
                    };
                    android.hardware.biometrics.BiometricPrompt.Builder b =
                            new android.hardware.biometrics.BiometricPrompt.Builder(act)
                                    .setTitle(act.getString(R.string.pin_title))
                                    .setSubtitle(act.getString(R.string.pin_bio))
                                    .setNegativeButton(act.getString(R.string.pin_confirm_action), ex,
                                            new android.content.DialogInterface.OnClickListener() {
                                                public void onClick(android.content.DialogInterface d, int w) {
                                                    cb.onResult(false, "cancel");
                                                }
                                            });
                    if (Build.VERSION.SDK_INT >= 30) {
                        b.setAllowedAuthenticators(
                                android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK);
                    }
                    b.build().authenticate(new CancellationSignal(), ex,
                            new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                                public void onAuthenticationSucceeded(
                                        android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) {
                                    cb.onResult(true, "");
                                }

                                public void onAuthenticationFailed() {
                                    /* the system draws its own "not recognised" hint */
                                }

                                public void onAuthenticationError(int code, CharSequence msg) {
                                    cb.onResult(false, (code == 10 || code == 13) ? "cancel" : "error");
                                }
                            });
                } catch (Throwable t) {
                    cb.onResult(false, "error");
                }
            }
        });
    }
}
