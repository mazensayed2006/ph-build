package com.devicehealth.app;

import android.app.Activity;
import android.content.DialogInterface;
import android.os.Build;
import android.os.CancellationSignal;

/* OURS: the platform biometric prompt, kept in its own class on purpose.

   android.hardware.biometrics.BiometricPrompt only exists from API 28. On API 26 and 27 the class
   must never even be resolved, so nothing here is touched unless BioUnlock has already checked the
   version: a separate class is loaded the first time it is used, which is the one guarantee that a
   phone below 28 runs the PIN alone and never trips over a missing class. */
final class BioPrompt28 {

    private BioPrompt28() {}

    static void show(final Activity act, final BioUnlock.Result cb) {
        if (Build.VERSION.SDK_INT < 28) {
            cb.onResult(false, "old");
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
                                new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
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
    }
}
