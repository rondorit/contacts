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

    /**
     * The phone number of a WhatsApp chat from its notification's shortcut id - only when it really is one:
     * "972501234567@s.whatsapp.net" (or "@c.us") -> "972501234567". Newer WhatsApp versions name many chats by a private
     * id instead ("123456789012345@lid") - that is not a phone number, and reading it as one gave numbers that matched
     * nobody; it gives "" (the number is then found by the chat's name: contacts, the client list, tickets).
     */
    static String phoneOfShortcut(String sid) {
        if (sid == null) return "";
        String s = sid.trim().toLowerCase(java.util.Locale.ROOT);
        if (!s.endsWith("@s.whatsapp.net") && !s.endsWith("@c.us")) return "";
        String d = s.replaceAll("@.*", "").replaceAll("[^0-9]", "");
        return d.length() >= 9 && d.length() <= 15 ? d : "";
    }
    static final String[] MODES = {"ask", "business", "personal", "telegram"};
    /** Telegram, Telegram (web build), Telegram X */
    static final String[] TELEGRAM = {"org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"};
    static Context app;

    private WaApp() { }

    /** The next send (within a minute or two) goes to this app: a "Telegram" button on a screen. */
    private static String once;
    private static long onceAt;
    static void telegramNext() { once = "telegram"; onceAt = System.currentTimeMillis(); }
    static void clearNext() { once = null; }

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
        return new String[]{T.t("\u05DC\u05E9\u05D0\u05D5\u05DC \u05D1\u05DB\u05DC \u05E4\u05E2\u05DD"), "WhatsApp Business", T.t("WhatsApp \u05E8\u05D2\u05D9\u05DC (\u05E4\u05E8\u05D8\u05D9)"), "Telegram"};
    }

    /** The installed Telegram app, or null. */
    static String telegram() {
        for (String p : TELEGRAM) if (installed(p)) return p;
        return null;
    }

    /**
     * The same message in Telegram: wa.me/972501234567?text=... -> tg://resolve?phone=972501234567&text=...
     * (opens the client's chat with the text ready; wa.me/?text=... -> choose a chat). Files / shares go as they are.
     */
    static Intent toTelegram(Intent i, String pkg) {
        Uri u = i.getData();
        if (Intent.ACTION_VIEW.equals(i.getAction()) && u != null && "wa.me".equalsIgnoreCase(u.getHost())) {
            String phone = u.getPath() == null ? "" : u.getPath().replaceAll("[^0-9]", "");
            String text = u.getQueryParameter("text");
            Uri.Builder b = new Uri.Builder().scheme("tg");
            if (phone.isEmpty()) b.authority("msg");
            else b.authority("resolve").appendQueryParameter("phone", phone);
            if (text != null && !text.isEmpty()) b.appendQueryParameter("text", text);
            Intent t = new Intent(Intent.ACTION_VIEW, b.build());
            t.addFlags(i.getFlags());
            return t.setPackage(pkg);
        }
        return new Intent(i).setPackage(pkg);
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
        String tg = telegram();
        String m = mode();
        if (once != null && System.currentTimeMillis() - onceAt < 120000) m = once;
        once = null;
        if ("telegram".equals(m) && tg == null)   // no Telegram on the phone: its page in Play
            return new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=org.telegram.messenger"));
        if ("business".equals(m) && b) return i.setPackage(BUSINESS);
        if ("personal".equals(m) && p) return i.setPackage(PERSONAL);
        if ("telegram".equals(m) && tg != null) return toTelegram(i, tg);
        // Ask: only the messaging apps in the list (no browsers) - WhatsApp Business / WhatsApp / Telegram.
        java.util.List<Intent> opts = new java.util.ArrayList<>();
        if (b) opts.add(new Intent(i).setPackage(BUSINESS));
        if (p) opts.add(new Intent(i).setPackage(PERSONAL));
        if (tg != null) opts.add(toTelegram(i, tg));
        if (opts.isEmpty()) return i;
        if (opts.size() == 1) return opts.get(0);
        Intent ch = Intent.createChooser(opts.get(0), T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D1\u05D0\u05D9\u05D6\u05D5 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4?"));
        ch.putExtra(Intent.EXTRA_INITIAL_INTENTS, opts.subList(1, opts.size()).toArray(new Intent[0]));
        if ((i.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) ch.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return ch;
    }

    static void choose(final Activity a, final Runnable after) {
        int cur = Math.max(0, java.util.Arrays.asList(MODES).indexOf(mode()));
        new AlertDialog.Builder(a)
                .setTitle("\uD83D\uDCF2 " + T.t("\u05D1\u05D0\u05D9\u05D6\u05D5 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DC\u05E9\u05DC\u05D5\u05D7?"))
                .setSingleChoiceItems(names(), cur, (d, w) -> {
                    CallLogger.prefs(a).edit().putString(KEY, MODES[w]).apply();
                    d.dismiss();
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }
}
