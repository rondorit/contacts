package com.clientcaller.app;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** App lock: after the app was in the background for a while (or on a fresh start), fingerprint / face / phone lock code
 * is needed to see it again. Off by default; turned on in Manage. Quick actions from notifications and widgets stay free. */
final class AppLock {
    static final String KEY_ON = "app_lock", KEY_MIN = "app_lock_min";
    private static boolean unlocked = false;
    private static long bgAt = 0;
    private static int started = 0;

    private AppLock() { }

    static boolean on(Context c) { return Build.VERSION.SDK_INT >= 29 && CallLogger.prefs(c).getBoolean(KEY_ON, false); }
    static int minutes(Context c) { return CallLogger.prefs(c).getInt(KEY_MIN, 5); }

    static void unlockNow() { unlocked = true; bgAt = 0; }

    private static boolean free(Activity a) {
        String n = a.getClass().getName();
        return a instanceof Screen || n.endsWith("MeetRec$Start") || n.endsWith("ReminderGo") || n.endsWith("ListenActivity") || n.endsWith("VoiceActivity");
    }

    static void install(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity a) {
                started++;
                if (bgAt > 0 && System.currentTimeMillis() - bgAt >= minutes(a) * 60_000L) unlocked = false;
                bgAt = 0;
            }
            @Override public void onActivityStopped(Activity a) {
                if (--started <= 0) { started = 0; bgAt = System.currentTimeMillis(); }
            }
            @Override public void onActivityResumed(Activity a) {
                if (unlocked || !on(a) || free(a)) return;
                a.startActivity(new Intent(a, Screen.class).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
                a.overridePendingTransition(0, 0);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    /** Asks for fingerprint / phone lock; ok runs after success (also when the phone has no lock at all). */
    static void ask(final Activity a, String title, final Runnable ok) {
        try {
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(a).setTitle(title);
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else {
                b.setDeviceCredentialAllowed(true);
            }
            b.build().authenticate(new CancellationSignal(), a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { ok.run(); }
                @Override public void onAuthenticationError(int code, CharSequence msg) {
                    if (code == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL || code == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT
                            || code == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS) {
                        Toast.makeText(a, T.t("\u05DC\u05D8\u05DC\u05E4\u05D5\u05DF \u05D0\u05D9\u05DF \u05E0\u05E2\u05D9\u05DC\u05EA \u05DE\u05E1\u05DA \u2013 \u05DB\u05D3\u05D0\u05D9 \u05DC\u05D4\u05D2\u05D3\u05D9\u05E8 \u05E7\u05D5\u05D3 / \u05D8\u05D1\u05D9\u05E2\u05EA \u05D0\u05E6\u05D1\u05E2 \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF"), Toast.LENGTH_LONG).show();
                        ok.run();
                    }
                }
            });
        } catch (Exception ex) {
            ok.run();
        }
    }

    /** The lock screen over the app. */
    public static class Screen extends Activity {
        @Override protected void onCreate(Bundle s) {
            super.onCreate(s);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            LinearLayout l = new LinearLayout(this);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setGravity(Gravity.CENTER);
            l.setBackgroundColor(Theme.CANVAS);
            TextView ic = new TextView(this);
            ic.setText("\uD83D\uDD12");
            ic.setTextSize(64);
            ic.setGravity(Gravity.CENTER);
            l.addView(ic);
            TextView t = Ui.text(this, "On IT " + T.t("\u05E0\u05E2\u05D5\u05DC\u05D4"), 20, Ui.TEXT, true);
            t.setGravity(Gravity.CENTER);
            l.addView(t);
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setText(T.t("\uD83D\uDD13 \u05E4\u05EA\u05D9\u05D7\u05D4"));
            b.setOnClickListener(v -> ask());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = Ui.dp(this, 24);
            l.addView(b, lp);
            setContentView(l);
        }
        @Override protected void onStart() {
            super.onStart();
            if (!unlocked) ask();   // once per visit; a cancelled prompt waits for the button
        }
        @Override protected void onResume() {
            super.onResume();
            if (unlocked) finish();
        }
        private void ask() {
            AppLock.ask(this, "On IT", () -> { unlockNow(); finish(); overridePendingTransition(0, 0); });
        }
        @Override public void onBackPressed() { moveTaskToBack(true); }
    }
}
