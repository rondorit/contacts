package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;

/**
 * Simulation: test the call / ticket / template flows with a test phone. An incoming call from the test number is
 * simulated, and everything that would go to a provider (HOT, the local office\u2026) by WhatsApp or e-mail goes to
 * the test number's WhatsApp instead. Turns itself off after 3 hours.
 */
final class Sim {
    private Sim() { }

    static final long FOR = 3 * 3600_000L;

    static boolean on(Context c) { return CallLogger.prefs(c).getLong("sim_until", 0) > System.currentTimeMillis(); }

    static String phone(Context c) { return CallLogger.prefs(c).getString("sim_phone", "0538277229"); }

    static String summary(Context c) { return on(c) ? "\uD83E\uDDEA " + T.t("\u05E4\u05E2\u05D9\u05DC \u2013 ") + phone(c) : T.t("\u05DB\u05D1\u05D5\u05D9"); }

    static void settings(final Activity a, final Runnable after) {
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 18);
        f.setPadding(p, Ui.dp(a, 6), p, 0);
        f.addView(Ui.text(a, T.t("\u05D1\u05D4\u05D3\u05DE\u05D9\u05D4: \u05DE\u05D3\u05DE\u05D9\u05DD \u05E9\u05D9\u05D7\u05D4 \u05E0\u05DB\u05E0\u05E1\u05EA \u05DE\u05D4\u05DE\u05E1\u05E4\u05E8, \u05D5\u05DB\u05DC \u05DE\u05D4 \u05E9\u05D4\u05D9\u05D4 \u05E0\u05E9\u05DC\u05D7 \u05DC\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA (\u05D4\u05D5\u05D8, \u05D4\u05E2\u05E1\u05E7\u05D9 \u05D4\u05DE\u05E7\u05D5\u05DE\u05D9\u2026) \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D0\u05D5 \u05D1\u05DE\u05D9\u05D9\u05DC \u2013 \u05E0\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DE\u05E1\u05E4\u05E8 \u05D4\u05D6\u05D4. \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D5\u05DC\u05DB\u05D5\u05EA \u05DC\u05DE\u05E1\u05E4\u05E8 \u05D4\u05D6\u05D4 \u05DE\u05DE\u05D9\u05DC\u05D0 (\u05D4\u05D5\u05D0 \u05D4\"\u05DC\u05E7\u05D5\u05D7\"). \u05E0\u05DB\u05D1\u05D4 \u05DC\u05D1\u05D3 \u05D0\u05D7\u05E8\u05D9 3 \u05E9\u05E2\u05D5\u05EA."), 13, Ui.MUTED, false));
        f.addView(Ui.text(a, T.t("\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D1\u05D3\u05D9\u05E7\u05D4"), 13, Ui.MUTED, true));
        final EditText ph = new EditText(a);
        ph.setInputType(InputType.TYPE_CLASS_PHONE);
        ph.setText(phone(a));
        f.addView(ph);
        f.addView(Ui.text(a, T.t("\u05E9\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D4\u05D3\u05DE\u05D9\u05D4 (\u05D0\u05DD \u05D4\u05DE\u05E1\u05E4\u05E8 \u05DC\u05D0 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA)"), 13, Ui.MUTED, true));
        final EditText nm = new EditText(a);
        nm.setText(CallLogger.prefs(a).getString("sim_name", T.t("\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D3\u05D9\u05E7\u05D4")));
        f.addView(nm);
        new AlertDialog.Builder(a).setTitle("\uD83E\uDDEA " + T.t("\u05DE\u05E6\u05D1 \u05D4\u05D3\u05DE\u05D9\u05D4") + (on(a) ? " \u2013 " + T.t("\u05E4\u05E2\u05D9\u05DC") : ""))
                .setView(f)
                .setPositiveButton("\uD83D\uDCDE " + T.t("\u05D4\u05D3\u05DE\u05D4 \u05E9\u05D9\u05D7\u05D4 \u05E0\u05DB\u05E0\u05E1\u05EA"), (d, w) -> {
                    save(a, ph, nm, true);
                    if (!android.provider.Settings.canDrawOverlays(a)) {
                        android.widget.Toast.makeText(a, T.t("\u05E6\u05E8\u05D9\u05DA \u05D4\u05E8\u05E9\u05D0\u05EA \"\u05D4\u05E6\u05D2\u05D4 \u05DE\u05E2\u05DC \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA\" \u05DB\u05D3\u05D9 \u05DC\u05E8\u05D0\u05D5\u05EA \u05D0\u05EA \u05D0\u05E8\u05D9\u05D7 \u05D4\u05E9\u05D9\u05D7\u05D4"), android.widget.Toast.LENGTH_LONG).show();
                    }
                    CallPopup.simulate(a, phone(a), CallLogger.prefs(a).getString("sim_name", ""));
                    if (after != null) after.run();
                })
                .setNeutralButton(on(a) ? T.t("\u05DB\u05D1\u05D4 \u05D4\u05D3\u05DE\u05D9\u05D4") : T.t("\u05D4\u05E4\u05E2\u05DC \u05D1\u05DC\u05D1\u05D3"), (d, w) -> {
                    if (on(a)) CallLogger.prefs(a).edit().putLong("sim_until", 0).apply();
                    else save(a, ph, nm, true);
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private static void save(Context c, EditText ph, EditText nm, boolean turnOn) {
        String p = ph.getText().toString().trim();
        CallLogger.prefs(c).edit().putString("sim_phone", p.isEmpty() ? "0538277229" : p)
                .putString("sim_name", nm.getText().toString().trim())
                .putLong("sim_until", turnOn ? System.currentTimeMillis() + FOR : 0).apply();
    }
}
