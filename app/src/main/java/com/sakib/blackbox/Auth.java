package com.sakib.blackbox;

import android.app.Activity;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;

final class Auth {
    private static boolean pinOpen;

    /**
     * Fingerprint/face first (with a "Use PIN" button). Without biometrics, or before a PIN exists,
     * the BlackBox PIN screen is used instead.
     */
    static void prompt(Activity a, String title, Runnable ok, Runnable fail) {
        if (!Prefs.hasPin(a)) {
            PinDialog.setup(a, ok, fail);
            return;
        }
        BiometricManager bm = a.getSystemService(BiometricManager.class);
        boolean bio = bm != null && bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                == BiometricManager.BIOMETRIC_SUCCESS;
        if (!bio) {
            pin(a, title, ok, fail);
            return;
        }
        BiometricPrompt p = new BiometricPrompt.Builder(a)
                .setTitle(title)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .setNegativeButton("Use PIN", a.getMainExecutor(), (d, w) -> pin(a, title, ok, fail))
                .build();
        p.authenticate(new CancellationSignal(), a.getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                        ok.run();
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence msg) {
                        if (pinOpen) return;
                        if (code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT
                                || code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT) {
                            pin(a, title, ok, fail);
                        } else {
                            fail.run();
                        }
                    }
                });
    }

    private static void pin(Activity a, String t, Runnable ok, Runnable fail) {
        pinOpen = true;
        PinDialog.verify(a, t, () -> { pinOpen = false; ok.run(); }, () -> { pinOpen = false; fail.run(); });
    }
}
