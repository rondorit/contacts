package com.clientcaller.app;

import android.app.Activity;
import android.content.Context;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.widget.Toast;

/** Fingerprint (or phone lock code) confirmation before deleting data. */
final class Auth {
    static final String KEY_ENABLED = "auth_delete";

    private Auth() { }

    static boolean enabled(Context c) {
        return CallLogger.prefs(c).getBoolean(KEY_ENABLED, true);
    }

    /** Runs action only after the user confirms with fingerprint / face / phone lock. */
    static void confirm(final Activity a, final String what, final Runnable action) {
        if (!enabled(a) || Build.VERSION.SDK_INT < 28) {
            action.run();
            return;
        }
        // Shown right after the "delete?" dialog closes: some phones (Samsung) cancel a prompt opened while a dialog
        // is still closing, and then nothing happened. A short delay lets the dialog go first.
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> prompt(a, what, action), 250);
    }

    /** The prompt could not run (cancelled by the system, locked out, timed out\u2026): ask in the app instead of doing nothing. */
    private static void fallback(final Activity a, String what, final Runnable action) {
        if (a.isFinishing() || a.isDestroyed()) return;
        new android.app.AlertDialog.Builder(a)
                .setTitle("\uD83D\uDD0F " + T.t("\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05D7\u05D9\u05E7\u05D4"))
                .setMessage(T.t("\u05D0\u05D9\u05DE\u05D5\u05EA \u05D8\u05D1\u05D9\u05E2\u05EA \u05D4\u05D0\u05E6\u05D1\u05E2 / \u05E0\u05E2\u05D9\u05DC\u05EA \u05D4\u05DE\u05E1\u05DA \u05DC\u05D0 \u05D4\u05E6\u05DC\u05D9\u05D7 \u05DC\u05D4\u05D9\u05E4\u05EA\u05D7 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF.") + "\n\n" + what + "\n\n" + T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D1\u05DB\u05DC \u05D6\u05D0\u05EA?"))
                .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d, w) -> action.run())
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private static CancellationSignal pending;   // kept, so the prompt is not cancelled by the garbage collector

    private static void prompt(final Activity a, final String what, final Runnable action) {
        if (a.isFinishing() || a.isDestroyed()) return;
        try {
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(a)
                    .setTitle(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05D7\u05D9\u05E7\u05D4"))
                    .setSubtitle(what);
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
                        | android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else if (Build.VERSION.SDK_INT >= 29) {
                b.setDeviceCredentialAllowed(true);
            } else {
                b.setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), a.getMainExecutor(), (d, w) -> { });
            }
            pending = new CancellationSignal();
            b.build().authenticate(pending, a.getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            action.run();
                        }

                        @Override
                        public void onAuthenticationError(int code, CharSequence msg) {
                            if (code == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT
                                    || code == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE
                                    || code == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS
                                    || code == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL) {
                                // No fingerprint / lock set up on this phone: the confirm dialog is enough.
                                action.run();
                            } else if (code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                    || code == BiometricPrompt.BIOMETRIC_ERROR_NEGATIVE_BUTTON) {
                                Toast.makeText(a, T.t("\u05D1\u05D5\u05D8\u05DC \u2013 \u05DC\u05D0 \u05E0\u05DE\u05D7\u05E7"), Toast.LENGTH_SHORT).show();
                            } else {
                                // cancelled by the system, lockout, timeout, \u2026: don't leave the user stuck
                                fallback(a, what, action);
                            }
                        }
                    });
        } catch (Exception e) {
            fallback(a, what, action);
        }
    }
}
