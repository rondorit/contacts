package com.clientcaller.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.view.View;

import org.json.JSONObject;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * App language. Every text shown is written in Hebrew in the code and passes through {@link #t};
 * in another language it is looked up in assets/i18n/<lang>.json (Hebrew text -> translation).
 * A text missing from the file stays in Hebrew. Words the app RECOGNISES in incoming
 * messages (WhatsApp replies, Excel column titles, dates) are not translated.
 */
final class T {
    static final String KEY = "app_lang";
    static final String[] CODES = {"he", "en"};
    static final String[] NAMES = {"עברית", "English"};

    private static String lang = "he";
    private static Map<String, String> map;

    private T() { }

    static synchronized void init(Context c) {
        lang = CallLogger.prefs(c).getString(KEY, "he");
        map = null;
        if ("he".equals(lang)) return;
        try (InputStream in = c.getAssets().open("i18n/" + lang + ".json")) {
            JSONObject o = new JSONObject(new String(ClientStore.readAll(in), "UTF-8"));
            Map<String, String> m = new HashMap<>(o.length() * 2);
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                m.put(k, o.getString(k));
            }
            map = m;
        } catch (Exception e) {
            lang = "he";
        }
    }

    /** The text in the app's language. */
    static String t(String he) {
        Map<String, String> m = map;
        if (m == null || he == null) return he;
        String v = m.get(he);
        return v == null ? he : v;
    }

    static String lang() { return lang; }

    static boolean rtl() { return "he".equals(lang) || "ar".equals(lang); }

    /** Layout direction for the app's language. */
    static int dir() { return rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR; }

    /** Language picker; the app restarts in the new language. */
    static void choose(final Activity a) {
        int cur = 0;
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(lang)) cur = i;
        new AlertDialog.Builder(a)
                .setTitle("🌐 שפה / Language")
                .setSingleChoiceItems(NAMES, cur, (d, w) -> {
                    d.dismiss();
                    if (CODES[w].equals(lang)) return;
                    CallLogger.prefs(a).edit().putString(KEY, CODES[w]).commit();
                    restart(a);
                })
                .setNegativeButton("Cancel / ביטול", null)
                .show();
    }

    private static void restart(Activity a) {
        Intent i = a.getPackageManager().getLaunchIntentForPackage(a.getPackageName());
        if (i == null) i = new Intent(a, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(a, 4790, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT);
        // Start again in a fresh process so every screen and list loads in the new language.
        a.getSystemService(AlarmManager.class).set(AlarmManager.RTC, System.currentTimeMillis() + 600, pi);
        a.startActivity(i);
        a.finishAffinity();
        Runtime.getRuntime().exit(0);
    }
}
