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
    static final String[] CODES = {"he", "en", "ru", "pt", "ar", "es"};
    static final String[] NAMES = {"\u05E2\u05D1\u05E8\u05D9\u05EA", "English", "\u0420\u0443\u0441\u0441\u043A\u0438\u0439", "Portugu\u00EAs (Brasil)", "\u0627\u0644\u0639\u0631\u0628\u064A\u0629", "Espa\u00F1ol"};

    private static String lang = "he";
    private static Map<String, String> map;
    private static Context app;
    private static final Map<String, Map<String, String>> other = new HashMap<>();
    /** Language of the message being built right now (a client's language), else null. */
    private static final ThreadLocal<String> msg = new ThreadLocal<>();

    private T() { }

    static synchronized void init(Context c) {
        app = c.getApplicationContext();
        lang = CallLogger.prefs(c).getString(KEY, "he");
        map = null;
        if ("he".equals(lang)) return;
        map = load(c, lang);
        if (map == null) lang = "he";
    }

    private static Map<String, String> load(Context c, String code) {
        try (InputStream in = c.getAssets().open("i18n/" + code + ".json")) {
            JSONObject o = new JSONObject(new String(ClientStore.readAll(in), "UTF-8"));
            Map<String, String> m = new HashMap<>(o.length() * 2);
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                m.put(k, o.getString(k));
            }
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    private static synchronized Map<String, String> mapFor(String code) {
        if ("he".equals(code)) return null;
        if (code.equals(lang)) return map;
        if (!other.containsKey(code)) other.put(code, app == null ? null : load(app, code));
        return other.get(code);
    }

    /** The text in the app's language (or, while a client's message is built, in the client's). */
    static String t(String he) {
        String m0 = msg.get();
        Map<String, String> m = m0 == null ? map : mapFor(m0);
        if (m == null || he == null) return he;
        String v = m.get(he);
        return v == null ? he : v;
    }

    // ------------------------------------------------------------------ client language
    /** Column in the client list that holds the client's language. */
    static final String COL = "\u05E9\u05E4\u05D4";

    /**
     * Texts built between {@code begin} and {@code end} come out in this language (null = the app's).
     * Usage: {@code String prev = T.begin(lang); try { ... } finally { T.end(prev); }}
     */
    static String begin(String code) {
        String prev = msg.get();
        msg.set(code);
        return prev;
    }

    static void end(String prev) {
        msg.set(prev);
    }

    /** The language a message currently being built is in. */
    static String current() {
        String m0 = msg.get();
        return m0 != null ? m0 : lang;
    }

    /** "he" / "en" from a cell value ("English", "\u05D0\u05E0\u05D2\u05DC\u05D9\u05EA", "en"...); null when not set. */
    static String parse(String v) {
        if (v == null) return null;
        String x = v.trim().toLowerCase(java.util.Locale.ROOT);
        if (x.isEmpty()) return null;
        if (x.startsWith("en") || x.contains("\u05D0\u05E0\u05D2\u05DC")) return "en";
        if (x.startsWith("he") || x.startsWith("iw") || x.contains("\u05E2\u05D1\u05E8")) return "he";
        if (x.startsWith("ru") || x.contains("\u0440\u0443\u0441") || x.contains("\u05E8\u05D5\u05E1")) return "ru";
        if (x.startsWith("pt") || x.contains("portug") || x.contains("brasil") || x.contains("brazil") || x.contains("\u05E4\u05D5\u05E8\u05D8\u05D5")) return "pt";
        if (x.startsWith("ar") || x.contains("\u0639\u0631\u0628") || x.contains("\u05E2\u05E8\u05D1\u05D9")) return "ar";
        if (x.startsWith("es") || x.contains("spanish") || x.contains("espa\u00F1") || x.contains("\u05E1\u05E4\u05E8\u05D3")) return "es";
        return null;
    }

    private static int langCol(ClientStore s) {
        for (int i = 0; i < s.headers.size(); i++) {
            String h = s.headers.get(i).trim();
            if (h.equals(COL) || h.equalsIgnoreCase("language") || h.equalsIgnoreCase("lang")) return i;
        }
        return -1;
    }

    /** Language set for client row r; null = not set (the app's language is used). */
    static String ofRow(Context c, int r) {
        ClientStore s = Data.get(c);
        int col = langCol(s);
        if (col < 0 || r < 0 || r >= s.rows.size()) return null;
        java.util.List<String> row = s.rows.get(r);
        return col < row.size() ? parse(row.get(col)) : null;
    }

    /** Language of a client found by phone, else by name; null when unknown or not set. */
    static String ofClient(Context c, String name, String phone) {
        try {
            ClientStore s = Data.get(c);
            int r = phone == null || phone.trim().isEmpty() ? -1 : s.find(phone);
            if (r < 0 && name != null && !name.trim().isEmpty())
                for (int i = 0; i < s.rows.size(); i++) if (name.trim().equalsIgnoreCase(s.name(i).trim())) { r = i; break; }
            String l = r < 0 ? null : ofRow(c, r);
            if (l != null) return l;
            // a phone contact / free name (not in the client list): remembered in the settings
            android.content.SharedPreferences p = CallLogger.prefs(c);
            if (phone != null && !phone.trim().isEmpty()) {
                l = p.getString("clang_p_" + ClientStore.key(phone), null);
                if (l != null) return l;
            }
            return name == null || name.trim().isEmpty() ? null : p.getString("clang_n_" + name.trim().toLowerCase(java.util.Locale.ROOT), null);
        } catch (Exception e) {
            return null;
        }
    }

    /** Sets a client's language: in the client list when the client is there, else remembered by phone / name. */
    static void setClient(Context c, String name, String phone, String code) {
        ClientStore s = Data.get(c);
        int r = phone == null || phone.trim().isEmpty() ? -1 : s.find(phone);
        if (r < 0 && name != null && !name.trim().isEmpty())
            for (int i = 0; i < s.rows.size(); i++) if (name.trim().equalsIgnoreCase(s.name(i).trim())) { r = i; break; }
        if (r >= 0) setRow(c, r, code);
        android.content.SharedPreferences.Editor e = CallLogger.prefs(c).edit();
        if (phone != null && !phone.trim().isEmpty()) {
            String k = "clang_p_" + ClientStore.key(phone);
            if (code == null || r >= 0) e.remove(k); else e.putString(k, code);
        }
        if (name != null && !name.trim().isEmpty()) {
            String k = "clang_n_" + name.trim().toLowerCase(java.util.Locale.ROOT);
            if (code == null || r >= 0) e.remove(k); else e.putString(k, code);
        }
        e.apply();
    }

    /** Label for a client's language ("Same as the app" when not set). */
    static String label(String code) {
        int i = code == null ? -1 : java.util.Arrays.asList(CODES).indexOf(code);
        return i < 0 ? t("\u05DB\u05DE\u05D5 \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4") : NAMES[i];
    }

    /** Picker on a quote / ticket: the client's language for documents and messages. */
    static void chooseForClient(final Activity a, final String name, final String phone, final Runnable after) {
        if ((name == null || name.trim().isEmpty()) && (phone == null || phone.trim().isEmpty())) {
            android.widget.Toast.makeText(a, t("\u05D7\u05E1\u05E8 \u05E9\u05DD \u05DC\u05E7\u05D5\u05D7"), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String cur = ofClient(a, name, phone);
        String[] items = new String[CODES.length + 1];
        items[0] = t("\u05DB\u05DE\u05D5 \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4");
        System.arraycopy(NAMES, 0, items, 1, NAMES.length);
        int sel = cur == null ? 0 : java.util.Arrays.asList(CODES).indexOf(cur) + 1;
        new AlertDialog.Builder(a)
                .setTitle(t("\uD83C\uDF10 \u05E9\u05E4\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7"))
                .setSingleChoiceItems(items, sel, (d, w) -> {
                    d.dismiss();
                    setClient(a, name, phone, w == 0 ? null : CODES[w - 1]);
                    if (after != null) after.run();
                })
                .setNegativeButton(t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** Language code for a public page (never null). */
    static String page(Context c, String name, String phone) {
        String l = ofClient(c, name, phone);
        return l != null ? l : lang;
    }

    /** Sets client row r's language ("he", "en" or null = app language) in the "\u05E9\u05E4\u05D4" column. */
    static void setRow(Context c, int r, String code) {
        ClientStore s = Data.get(c);
        int col = langCol(s);
        if (col < 0) {
            if (code == null) return;
            col = s.ensureColumn(COL);
        }
        int i = code == null ? -1 : java.util.Arrays.asList(CODES).indexOf(code);
        s.setCell(r, col, i < 0 ? "" : NAMES[i]);
        try { Data.saveEdits(c); } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Picker on the client card. */
    static void chooseForClient(final Activity a, final int r, final Runnable after) {
        String cur = ofRow(a, r);
        String[] items = new String[CODES.length + 1];
        items[0] = t("\u05DB\u05DE\u05D5 \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4");
        System.arraycopy(NAMES, 0, items, 1, NAMES.length);
        int sel = cur == null ? 0 : java.util.Arrays.asList(CODES).indexOf(cur) + 1;
        new AlertDialog.Builder(a)
                .setTitle(t("\uD83C\uDF10 \u05E9\u05E4\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7"))
                .setSingleChoiceItems(items, sel, (d, w) -> {
                    d.dismiss();
                    setRow(a, r, w == 0 ? null : CODES[w - 1]);
                    if (after != null) after.run();
                })
                .setNegativeButton(t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    static String lang() { return lang; }

    static boolean rtl() { return rtlCode(lang); }

    static boolean rtlCode(String code) { return "he".equals(code) || "ar".equals(code); }

    /** Layout direction for the app's language. */
    static int dir() { return rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR; }

    /** Language picker; the app restarts in the new language. */
    /** "Language" in each language, in CODES order (the picker's title is readable whatever the app's language). */
    private static final String[] WORD = {"\u05E9\u05E4\u05D4", "Language", "\u042F\u0437\u044B\u043A", "Idioma", "\u0627\u0644\u0644\u063A\u0629", "Idioma"};

    /** A clear language button (globe + the current language's code): on the main screens when the app is not in Hebrew or English. */
    static android.widget.TextView langButton(final Activity a) {
        android.widget.TextView b = new android.widget.TextView(a);
        b.setText("\uD83C\uDF10 " + lang.toUpperCase(java.util.Locale.ROOT) + " \u25BE");
        b.setTextSize(15);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setTextColor(Theme.MINT);
        int p = Ui.dp(a, 10);
        b.setPadding(p, Ui.dp(a, 6), p, Ui.dp(a, 6));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Theme.MINT_CONTAINER);
        g.setCornerRadius(Ui.dp(a, 16));
        g.setStroke(Ui.dp(a, 1), Theme.MINT);
        b.setBackground(g);
        b.setContentDescription("Language / \u05E9\u05E4\u05D4");
        b.setOnClickListener(v -> choose(a));
        return b;
    }

    /** Whether to show the language button: the app is in a language other than Hebrew or English. */
    static boolean showLangButton() { return !"he".equals(lang) && !"en".equals(lang); }

    static void choose(final Activity a) {
        int cur = 0;
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(lang)) cur = i;
        StringBuilder title = new StringBuilder("\uD83C\uDF10 Language / \u05E9\u05E4\u05D4");
        if (cur >= 2 && cur < WORD.length) title.append(" / ").append(WORD[cur]);
        String[] items = new String[CODES.length];
        for (int i = 0; i < CODES.length; i++) items[i] = NAMES[i] + "  (" + CODES[i].toUpperCase(java.util.Locale.ROOT) + ")";
        new AlertDialog.Builder(a)
                .setTitle(title.toString())
                .setSingleChoiceItems(items, cur, (d, w) -> {
                    d.dismiss();
                    if (CODES[w].equals(lang)) return;
                    CallLogger.prefs(a).edit().putString(KEY, CODES[w]).commit();
                    restart(a);
                })
                .setNegativeButton("Cancel / \u05D1\u05D9\u05D8\u05D5\u05DC", null)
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
