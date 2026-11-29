package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/**
 * Which WhatsApp the app's buttons open: Business, personal, or ask each time.
 * Every "open WhatsApp" in the app goes through view() / send().
 */
final class WaApp {
    static final String KEY = "wa_app";
    static final String BUSINESS = "com.whatsapp.w4b", PERSONAL = "com.whatsapp";
    static final String[] MODES = {"ask", "business", "personal"};
    static Context app;

    private WaApp() { }

    static String mode() {
        return app == null ? "ask" : CallLogger.prefs(app).getString(KEY, "ask");
    }

    static boolean installed(String pkg) {
        if (app == null) return false;
        try {
            app.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static String[] names() {
        return new String[]{T.t("\u05DC\u05E9\u05D0\u05D5\u05DC \u05D1\u05DB\u05DC \u05E4\u05E2\u05DD"), "WhatsApp Business", T.t("WhatsApp \u05E8\u05D2\u05D9\u05DC (\u05E4\u05E8\u05D8\u05D9)")};
    }

    static String label() {
        int i = java.util.Arrays.asList(MODES).indexOf(mode());
        return names()[Math.max(0, i)];
    }

    /** wa.me link opened in the chosen WhatsApp. */
    static Intent view(Uri u) {
        return apply(new Intent(Intent.ACTION_VIEW, u));
    }

    /** A share intent (files / text) sent to the chosen WhatsApp. */
    static Intent send(Intent i) {
        return apply(i);
    }

    private static Intent apply(Intent i) {
        boolean b = installed(BUSINESS), p = installed(PERSONAL);
        String m = mode();
        if ("business".equals(m) && b) return i.setPackage(BUSINESS);
        if ("personal".equals(m) && p) return i.setPackage(PERSONAL);
        if (b && p) {
            // Ask: only the two WhatsApp apps in the list (no browsers).
            Intent bi = new Intent(i).setPackage(BUSINESS);
            Intent pi = new Intent(i).setPackage(PERSONAL);
            Intent ch = Intent.createChooser(bi, T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05DE\u05D0\u05D9\u05D6\u05D4 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4?"));
            ch.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{pi});
            if ((i.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) ch.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return ch;
        }
        if (b) return i.setPackage(BUSINESS);
        if (p) return i.setPackage(PERSONAL);
        return i;
    }

    static void choose(final Activity a, final Runnable after) {
        int cur = Math.max(0, java.util.Arrays.asList(MODES).indexOf(mode()));
        new AlertDialog.Builder(a)
                .setTitle("\uD83D\uDCF2 " + T.t("\u05DE\u05D0\u05D9\u05D6\u05D4 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05E9\u05DC\u05D5\u05D7?"))
                .setSingleChoiceItems(names(), cur, (d, w) -> {
                    CallLogger.prefs(a).edit().putString(KEY, MODES[w]).apply();
                    d.dismiss();
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }
}
