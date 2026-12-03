package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * "Find a professional / purchasing": the user's own providers first, then suppliers registered in On IT
 * (collection "suppliers", approved ones; "recommended" first and marked). A contact is counted in "leads".
 * Same categories and areas as web/pm/market-data.js.
 */
final class Market {
    private Market() { }

    interface Contacted { void on(String biz, String phone, String kind); }

    static final String[][] CATS = {
            {"electric", "\u26A1 \u05D7\u05E9\u05DE\u05DC", "\u05D7\u05E9\u05DE\u05DC,\u05E9\u05E7\u05E2,\u05DC\u05D5\u05D7 \u05D7\u05E9\u05DE\u05DC,\u05E7\u05E6\u05E8,\u05D4\u05D0\u05E8\u05E7\u05D4,\u05EA\u05D0\u05D5\u05E8\u05D4,\u05E0\u05D5\u05E8\u05D4,ups,\u05D0\u05DC \u05E4\u05E1\u05E7"},
            {"network", "\uD83C\uDF10 \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05D5\u05E8\u05E9\u05EA\u05D5\u05EA", "\u05E8\u05E9\u05EA,wifi,wi-fi,\u05D5\u05D5\u05D9 \u05E4\u05D9\u05D9,\u05D5\u05D5\u05D9\u05E4\u05D9,\u05E0\u05EA\u05D1,\u05E8\u05D0\u05D5\u05D8\u05E8,router,\u05E1\u05D5\u05D5\u05D9\u05E5,switch,\u05DE\u05EA\u05D2,\u05DB\u05D1\u05DC,\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8,\u05E1\u05D9\u05D1,\u05D0\u05E7\u05E1\u05E1 \u05E4\u05D5\u05D9\u05E0\u05D8,access point,\u05E4\u05E8\u05D9\u05E1\u05D4"},
            {"cctv", "\uD83D\uDCF9 \u05DE\u05E6\u05DC\u05DE\u05D5\u05EA \u05D5\u05D0\u05D1\u05D8\u05D7\u05D4", "\u05DE\u05E6\u05DC\u05DE,\u05D0\u05D6\u05E2\u05E7\u05D4,dvr,nvr,\u05D1\u05E7\u05E8\u05EA \u05DB\u05E0\u05D9\u05E1\u05D4,\u05E7\u05D5\u05D3\u05DF,\u05D0\u05D9\u05E0\u05D8\u05E8\u05E7\u05D5\u05DD,\u05D0\u05D1\u05D8\u05D7\u05D4"},
            {"computers", "\uD83D\uDCBB \u05DE\u05D7\u05E9\u05D1\u05D9\u05DD \u05D5\u05EA\u05D9\u05E7\u05D5\u05E0\u05D9\u05DD", "\u05DE\u05D7\u05E9\u05D1,\u05DC\u05E4\u05D8\u05D5\u05E4,laptop,\u05E0\u05D9\u05D9\u05D3,\u05DE\u05E1\u05DA,windows,\u05D5\u05D5\u05D9\u05E0\u05D3\u05D5\u05E1,\u05D5\u05D9\u05E8\u05D5\u05E1,\u05E9\u05E8\u05EA,server,\u05D2\u05D9\u05D1\u05D5\u05D9"},
            {"printers", "\uD83D\uDDA8\uFE0F \u05DE\u05D3\u05E4\u05E1\u05D5\u05EA \u05D5\u05E6\u05D9\u05DC\u05D5\u05DD", "\u05DE\u05D3\u05E4\u05E1\u05EA,\u05D8\u05D5\u05E0\u05E8,\u05D3\u05D9\u05D5,\u05E1\u05D5\u05E8\u05E7,\u05E6\u05D9\u05DC\u05D5\u05DD,printer"},
            {"phones", "\u260E\uFE0F \u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05D4 \u05D5\u05DE\u05E8\u05DB\u05D6\u05D9\u05D5\u05EA", "\u05DE\u05E8\u05DB\u05D6\u05D9\u05D4,\u05DE\u05E8\u05DB\u05D6\u05D9\u05D9\u05D4,\u05E9\u05DC\u05D5\u05D7\u05D4,\u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05D4,voip,ip phone,\u05E7\u05D5\u05D5\u05D9"},
            {"ac", "\u2744\uFE0F \u05DE\u05D9\u05D6\u05D5\u05D2 \u05D0\u05D5\u05D5\u05D9\u05E8", "\u05DE\u05D6\u05D2\u05DF,\u05DE\u05D9\u05D6\u05D5\u05D2,\u05DE\u05D6\u05D2\u05E0\u05D9\u05DD"},
            {"plumbing", "\uD83D\uDEB0 \u05D0\u05D9\u05E0\u05E1\u05D8\u05DC\u05E6\u05D9\u05D4", "\u05E0\u05D6\u05D9\u05DC\u05D4,\u05D0\u05D9\u05E0\u05E1\u05D8\u05DC\u05D8\u05D5\u05E8,\u05D1\u05D9\u05D5\u05D1,\u05E6\u05E0\u05E8\u05EA,\u05E1\u05EA\u05D9\u05DE\u05D4,\u05D3\u05D5\u05D3"},
            {"build", "\uD83E\uDDF1 \u05E9\u05D9\u05E4\u05D5\u05E6\u05D9\u05DD \u05D5\u05D1\u05E0\u05D9\u05D9\u05D4", "\u05E9\u05D9\u05E4\u05D5\u05E5,\u05E6\u05D1\u05E2,\u05D2\u05D1\u05E1,\u05E0\u05D2\u05E8,\u05E8\u05D9\u05E6\u05D5\u05E3,\u05D1\u05E0\u05D9\u05D9\u05D4,\u05DE\u05E0\u05E2\u05D5\u05DC\u05DF,\u05DE\u05E0\u05E2\u05D5\u05DC,\u05D7\u05DC\u05D5\u05DF,\u05D3\u05DC\u05EA"},
            {"it_buy", "\uD83D\uDED2 \u05E8\u05DB\u05E9 \u05E6\u05D9\u05D5\u05D3 \u05DE\u05D7\u05E9\u05D5\u05D1", "\u05DC\u05E7\u05E0\u05D5\u05EA,\u05E8\u05DB\u05E9,\u05D4\u05D6\u05DE\u05E0\u05D4,\u05DC\u05D4\u05D6\u05DE\u05D9\u05DF,\u05E6\u05D9\u05D5\u05D3,\u05D3\u05D9\u05E1\u05E7,\u05D6\u05D9\u05DB\u05E8\u05D5\u05DF,\u05DB\u05D5\u05E0\u05DF,ssd,\u05DE\u05E7\u05DC\u05D3\u05EA,\u05E2\u05DB\u05D1\u05E8,\u05DB\u05D1\u05DC\u05D9\u05DD,\u05E8\u05DB\u05D9\u05E9\u05D4"},
            {"office", "\uD83D\uDCE6 \u05E6\u05D9\u05D5\u05D3 \u05DE\u05E9\u05E8\u05D3\u05D9 \u05D5\u05E8\u05D9\u05D4\u05D5\u05D8", "\u05E6\u05D9\u05D5\u05D3 \u05DE\u05E9\u05E8\u05D3\u05D9,\u05E8\u05D9\u05D4\u05D5\u05D8,\u05DB\u05D9\u05E1\u05D0,\u05E9\u05D5\u05DC\u05D7\u05DF,\u05D0\u05E8\u05D5\u05DF,\u05E0\u05D9\u05D9\u05E8"},
            {"software", "\uD83E\uDDE9 \u05EA\u05D5\u05DB\u05E0\u05D4 \u05D5\u05E8\u05D9\u05E9\u05D5\u05D9", "\u05E8\u05D9\u05E9\u05D9\u05D5\u05DF,\u05E8\u05E9\u05D9\u05D5\u05DF,\u05EA\u05D5\u05DB\u05E0\u05D4,\u05D0\u05D5\u05E4\u05D9\u05E1,office,\u05D0\u05E0\u05D8\u05D9 \u05D5\u05D9\u05E8\u05D5\u05E1,antivirus,microsoft,\u05DE\u05D9\u05E7\u05E8\u05D5\u05E1\u05D5\u05E4\u05D8,365"},
            {"cleaning", "\uD83E\uDDF9 \u05E0\u05D9\u05E7\u05D9\u05D5\u05DF, \u05D4\u05D3\u05D1\u05E8\u05D4 \u05D5\u05D2\u05D9\u05E0\u05D5\u05DF", "\u05E0\u05D9\u05E7\u05D9\u05D5\u05DF,\u05D4\u05D3\u05D1\u05E8\u05D4,\u05D2\u05D9\u05E0\u05D5\u05DF,\u05D2\u05E0\u05DF"},
            {"other", "\uD83D\uDD27 \u05D0\u05D7\u05E8", ""}};
    static final String[][] AREAS = {{"all", "\u05DB\u05DC \u05D4\u05D0\u05E8\u05E5"}, {"north", "\u05E6\u05E4\u05D5\u05DF"}, {"haifa", "\u05D7\u05D9\u05E4\u05D4 \u05D5\u05D4\u05E7\u05E8\u05D9\u05D5\u05EA"}, {"sharon", "\u05E9\u05E8\u05D5\u05DF"}, {"center", "\u05DE\u05E8\u05DB\u05D6"},
            {"jerusalem", "\u05D9\u05E8\u05D5\u05E9\u05DC\u05D9\u05DD \u05D5\u05D4\u05E1\u05D1\u05D9\u05D1\u05D4"}, {"shfela", "\u05E9\u05E4\u05DC\u05D4"}, {"south", "\u05D3\u05E8\u05D5\u05DD"}};

    static String guess(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        String best = "";
        int n = 0;
        for (String[] c : CATS) {
            int hits = 0;
            for (String w : c[2].split(",")) if (!w.isEmpty() && t.contains(w)) hits++;
            if (hits > n) { n = hits; best = c[0]; }
        }
        return best;
    }

    private static final String[] BUY = "\u05DC\u05E7\u05E0\u05D5\u05EA,\u05DC\u05E8\u05DB\u05D5\u05E9,\u05E8\u05DB\u05D9\u05E9\u05D4,\u05E8\u05DB\u05E9,\u05DC\u05D4\u05D6\u05DE\u05D9\u05DF,\u05D4\u05D6\u05DE\u05E0\u05D4,\u05D4\u05D6\u05DE\u05E0\u05EA,\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8,\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8,\u05DC\u05D4\u05D7\u05DC\u05D9\u05E3,\u05D4\u05D7\u05DC\u05E4\u05EA,\u05D7\u05E1\u05E8,\u05E0\u05D2\u05DE\u05E8,\u05E0\u05D2\u05DE\u05E8\u05D5,\u05D8\u05D5\u05E0\u05E8,\u05D3\u05D9\u05D5,\u05E8\u05D9\u05E9\u05D9\u05D5\u05DF,\u05E8\u05E9\u05D9\u05D5\u05DF,\u05DE\u05E0\u05D5\u05D9,\u05DC\u05D7\u05D3\u05E9".split(",");
    private static final String[] OUT = "\u05D8\u05DB\u05E0\u05D0\u05D9,\u05D0\u05D9\u05E9 \u05DE\u05E7\u05E6\u05D5\u05E2,\u05D1\u05E2\u05DC \u05DE\u05E7\u05E6\u05D5\u05E2,\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5,\u05E7\u05D1\u05DC\u05DF,\u05D7\u05E9\u05DE\u05DC\u05D0\u05D9,\u05D0\u05D9\u05E0\u05E1\u05D8\u05DC\u05D8\u05D5\u05E8,\u05DE\u05EA\u05E7\u05D9\u05DF,\u05E0\u05D2\u05E8,\u05DE\u05E0\u05E2\u05D5\u05DC\u05DF,\u05D4\u05D3\u05D1\u05E8\u05D4,\u05E1\u05E4\u05E7 \u05D7\u05D9\u05E6\u05D5\u05E0\u05D9,\u05DE\u05E2\u05D1\u05D3\u05D4,\u05DC\u05D4\u05D6\u05DE\u05D9\u05DF \u05D8\u05DB\u05E0\u05D0\u05D9".split(",");

    /** "buy" / "out" when the text shows a purchase or an outside professional, else null. Same words as market-data.js. */
    static String need(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        boolean b = false, o = false;
        for (String w : BUY) if (t.contains(w)) { b = true; break; }
        for (String w : OUT) if (t.contains(w)) { o = true; break; }
        return !b && !o ? null : o && !b ? "out" : "buy";
    }

    /** Automatic suggestion when a ticket / task / project opens: "off", "sup" (suppliers) or "ai" (suppliers + AI web search). */
    static String mode(android.content.Context c) {
        String m = CallLogger.prefs(c).getString("mk_auto", "sup");
        return "ai".equals(m) && !(Sync.on() && Modules.on(c, Modules.AI)) ? "sup" : m;
    }

    private static String modeName(String m) {
        return "off".equals(m) ? T.t("\u05DB\u05D1\u05D5\u05D9\u05D4") : "ai".equals(m) ? T.t("\u05E1\u05E4\u05E7\u05D9\u05DD + AI") : T.t("\u05E1\u05E4\u05E7\u05D9\u05DD");
    }

    /** Pops the supplier window by itself when the new item's text shows a need; then runs "after" (also when nothing pops). */
    static void suggest(Activity a, String text, Contacted cb, Runnable after) {
        String n = need(text);
        if (n == null || "off".equals(mode(a))) { if (after != null) after.run(); return; }
        String cat = guess(text);
        String reason = ("buy".equals(n) ? "\uD83D\uDED2 " + T.t("\u05E0\u05E8\u05D0\u05D4 \u05E9\u05E6\u05E8\u05D9\u05DA \u05E8\u05DB\u05E9") : "\uD83E\uDDD1\u200D\uD83D\uDD27 " + T.t("\u05E0\u05E8\u05D0\u05D4 \u05E9\u05E6\u05E8\u05D9\u05DA \u05D0\u05D9\u05E9 \u05DE\u05E7\u05E6\u05D5\u05E2 \u05D7\u05D9\u05E6\u05D5\u05E0\u05D9")) + (cat.isEmpty() ? "" : ": " + catName(cat));
        open(a, text, cb, reason, "ai".equals(mode(a)), after);
    }

    private static String catName(String k) { for (String[] c : CATS) if (c[0].equals(k)) return T.t(c[1]); return k; }
    private static String areaName(String k) { for (String[] c : AREAS) if (c[0].equals(k)) return T.t(c[1]); return k; }

    static final class Sup {
        String id, biz, contact, phone, email, site, desc, items;
        List<String> cats = new ArrayList<>(), areas = new ArrayList<>();
        boolean featured;
    }

    private static List<Sup> cache;
    private static long cacheAt;

    @SuppressWarnings("unchecked")
    private static Sup sup(DocumentSnapshot d) {
        Sup s = new Sup();
        s.id = d.getId();
        s.biz = str(d.getString("biz"));
        s.contact = str(d.getString("contact"));
        s.phone = str(d.getString("phone"));
        s.email = str(d.getString("email"));
        s.site = str(d.getString("site"));
        s.desc = str(d.getString("desc"));
        s.items = str(d.getString("items"));
        Object c = d.get("cats"), a = d.get("areas");
        if (c instanceof List) for (Object o : (List<Object>) c) s.cats.add(String.valueOf(o));
        if (a instanceof List) for (Object o : (List<Object>) a) s.areas.add(String.valueOf(o));
        s.featured = Boolean.TRUE.equals(d.getBoolean("featured"));
        return s;
    }

    private static String str(String s) { return s == null ? "" : s; }

    static void open(final Activity a, final String text, final Contacted cb) {
        open(a, text, cb, null, false, null);
    }

    static void open(final Activity a, final String text, final Contacted cb, String reason, boolean autoAi, final Runnable onClose) {
        final String[] cat = {guess(text)};
        final String[] area = {CallLogger.prefs(a).getString("mk_area", "all")};
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 16), Ui.dp(a, 10));
        if (reason != null) {
            TextView rs = Ui.text(a, "\uD83D\uDCA1 " + reason + "\n" + T.t("\u05D4\u05E0\u05D4 \u05D0\u05E4\u05E9\u05E8\u05D5\u05D9\u05D5\u05EA \u2013 \u05D0\u05D5 \u05E1\u05D2\u05D5\u05E8 \u05D5\u05EA\u05DE\u05E9\u05D9\u05DA."), 15, Theme.WARNING, true);
            rs.setPadding(0, 0, 0, Ui.dp(a, 8));
            box.addView(rs);
        }
        LinearLayout filt = new LinearLayout(a);
        final TextView catTv = chip(a, ""), areaTv = chip(a, "");
        filt.addView(catTv, new LinearLayout.LayoutParams(0, -2, 1.3f));
        filt.addView(areaTv, new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(filt);
        final EditText q = new EditText(a);
        q.setSingleLine(true);
        q.setHint(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05D7\u05D5\u05E4\u05E9\u05D9 (\u05DE\u05D5\u05E6\u05E8, \u05DE\u05D5\u05EA\u05D2, \u05E9\u05D9\u05E8\u05D5\u05EA)"));
        q.setTextSize(15);
        box.addView(q);
        final LinearLayout aiBox = new LinearLayout(a);
        aiBox.setOrientation(LinearLayout.VERTICAL);
        final TextView aiBtn = Ui.text(a, "\uD83E\uDD16 " + T.t("\u05D7\u05E4\u05E9 \u05D1\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8 \u05E2\u05DD AI"), 15, Theme.MINT, true);
        aiBtn.setGravity(Gravity.CENTER);
        aiBtn.setPadding(0, Ui.dp(a, 11), 0, Ui.dp(a, 11));
        android.graphics.drawable.GradientDrawable aiBg = new android.graphics.drawable.GradientDrawable();
        aiBg.setCornerRadius(Ui.dp(a, 10));
        aiBg.setStroke(Ui.dp(a, 1), Theme.MINT);
        aiBtn.setBackground(aiBg);
        if (Sync.on() && Modules.on(a, Modules.AI)) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
            blp.topMargin = Ui.dp(a, 8);
            box.addView(aiBtn, blp);
            box.addView(aiBox);
        }
        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);
        final TextView autoTv = Ui.text(a, "", 13, Theme.TEXT_SECONDARY, false);
        autoTv.setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 4));
        autoTv.setText("\u2699\uFE0F " + T.t("\u05D4\u05E6\u05E2\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05E4\u05EA\u05D9\u05D7\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4 / \u05DE\u05E9\u05D9\u05DE\u05D4 / \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8: ") + modeName(mode(a)));
        autoTv.setOnClickListener(v -> {
            boolean ai = Sync.on() && Modules.on(a, Modules.AI);
            String cur = mode(a), nx = "off".equals(cur) ? "sup" : "sup".equals(cur) ? (ai ? "ai" : "off") : "off";
            CallLogger.prefs(a).edit().putString("mk_auto", nx).apply();
            autoTv.setText("\u2699\uFE0F " + T.t("\u05D4\u05E6\u05E2\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05E4\u05EA\u05D9\u05D7\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4 / \u05DE\u05E9\u05D9\u05DE\u05D4 / \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8: ") + modeName(nx));
        });
        box.addView(autoTv);
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        final AlertDialog dlg = new AlertDialog.Builder(a).setTitle("\uD83D\uDD0D " + T.t("\u05D0\u05D9\u05E9 \u05DE\u05E7\u05E6\u05D5\u05E2 / \u05E8\u05DB\u05E9")).setView(sv)
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).create();
        final Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            catTv.setText((cat[0].isEmpty() ? T.t("\u05DB\u05DC \u05D4\u05EA\u05D7\u05D5\u05DE\u05D9\u05DD") : catName(cat[0])) + " \u25BE");
            areaTv.setText("\uD83D\uDCCD " + areaName(area[0]) + " \u25BE");
            list.removeAllViews();
            String qq = q.getText().toString().trim().toLowerCase(Locale.ROOT);
            // the user's own providers
            List<TicketDb.Provider> mine = new ArrayList<>();
            for (TicketDb.Provider p : TicketDb.get(a).providers())
                if (qq.isEmpty() || p.name.toLowerCase(Locale.ROOT).contains(qq)) mine.add(p);
            if (!mine.isEmpty()) {
                list.addView(head(a, "\uD83D\uDCC7 " + T.t("\u05D4\u05E1\u05E4\u05E7\u05D9\u05DD \u05E9\u05DC\u05D9")));
                for (final TicketDb.Provider p : mine) {
                    TextView r = Ui.text(a, "\uD83D\uDC64 " + p.name + (p.phone.isEmpty() ? "" : "  \u00B7  " + p.phone), 15, Theme.TEXT_PRIMARY, false);
                    r.setPadding(0, Ui.dp(a, 9), 0, Ui.dp(a, 9));
                    r.setOnClickListener(v -> contact(a, p.name, "", p.phone, p.email, null, text, (b, ph, k) -> { if (cb != null) cb.on(b, ph, k); dlg.dismiss(); }));
                    list.addView(r);
                }
            }
            list.addView(head(a, "\uD83E\uDDF0 " + T.t("\u05E1\u05E4\u05E7\u05D9\u05DD \u05D1-On IT") + "  \u00B7  \u2B50 " + T.t("\u05DE\u05D5\u05DE\u05DC\u05E5 = \u05DE\u05DE\u05D5\u05DE\u05DF")));
            if (Cloud.user() == null) {
                list.addView(Ui.text(a, T.t("\u05DB\u05D3\u05D9 \u05DC\u05E8\u05D0\u05D5\u05EA \u05E1\u05E4\u05E7\u05D9\u05DD \u05E8\u05E9\u05D5\u05DE\u05D9\u05DD \u2013 \u05D4\u05EA\u05D7\u05D1\u05E8 \u05DC\u05E2\u05E0\u05DF (\u2601\uFE0F \u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA)."), 14, Theme.TEXT_SECONDARY, false));
                return;
            }
            if (cache == null) { list.addView(Ui.text(a, T.t("\u05D8\u05D5\u05E2\u05DF\u2026"), 14, Theme.TEXT_SECONDARY, false)); return; }
            List<Sup> hit = new ArrayList<>();
            for (Sup s : cache) {
                if (!cat[0].isEmpty() && !s.cats.contains(cat[0])) continue;
                if (!"all".equals(area[0]) && !s.areas.contains(area[0]) && !s.areas.contains("all")) continue;
                if (!qq.isEmpty() && !(s.biz + " " + s.desc + " " + s.items + " " + s.contact).toLowerCase(Locale.ROOT).contains(qq)) continue;
                hit.add(s);
            }
            Collections.sort(hit, (x, y) -> x.featured != y.featured ? (x.featured ? -1 : 1) : x.biz.compareToIgnoreCase(y.biz));
            if (hit.isEmpty()) list.addView(Ui.text(a, T.t("\u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05E1\u05E4\u05E7\u05D9\u05DD \u05D1\u05EA\u05D7\u05D5\u05DD \u05D5\u05D1\u05D0\u05D6\u05D5\u05E8 \u05D4\u05D0\u05DC\u05D4. \u05E0\u05E1\u05D4 \"\u05DB\u05DC \u05D4\u05EA\u05D7\u05D5\u05DE\u05D9\u05DD\" \u05D0\u05D5 \"\u05DB\u05DC \u05D4\u05D0\u05E8\u05E5\"."), 14, Theme.TEXT_SECONDARY, false));
            for (final Sup s : hit) {
                LinearLayout card = new LinearLayout(a);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(Theme.SURFACE);
                bg.setCornerRadius(Ui.dp(a, 12));
                bg.setStroke(Ui.dp(a, 1), s.featured ? Theme.WARNING : Theme.HAIRLINE);
                card.setBackground(bg);
                card.addView(Ui.text(a, (s.featured ? "\u2B50 " : "") + s.biz + (s.featured ? "  \u00B7  " + T.t("\u05DE\u05D5\u05DE\u05DC\u05E5") : ""), 16, s.featured ? Theme.WARNING : Theme.TEXT_PRIMARY, true));
                StringBuilder sub = new StringBuilder();
                if (!s.contact.isEmpty()) sub.append(s.contact).append(" \u00B7 ");
                for (int i = 0; i < s.cats.size(); i++) sub.append(i == 0 ? "" : " \u00B7 ").append(catName(s.cats.get(i)));
                if (!s.desc.isEmpty()) sub.append("\n").append(s.desc);
                card.addView(Ui.text(a, sub.toString(), 13, Theme.TEXT_SECONDARY, false));
                card.setOnClickListener(v -> contact(a, s.biz, s.contact, s.phone, s.email, s, text, (b, ph, k) -> { if (cb != null) cb.on(b, ph, k); dlg.dismiss(); }));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = Ui.dp(a, 8);
                list.addView(card, lp);
            }
        };
        catTv.setOnClickListener(v -> {
            String[] names = new String[CATS.length + 1];
            names[0] = T.t("\u05DB\u05DC \u05D4\u05EA\u05D7\u05D5\u05DE\u05D9\u05DD");
            for (int i = 0; i < CATS.length; i++) names[i + 1] = T.t(CATS[i][1]);
            new AlertDialog.Builder(a).setItems(names, (d, w) -> { cat[0] = w == 0 ? "" : CATS[w - 1][0]; draw[0].run(); }).show();
        });
        areaTv.setOnClickListener(v -> {
            String[] names = new String[AREAS.length];
            for (int i = 0; i < AREAS.length; i++) names[i] = T.t(AREAS[i][1]);
            new AlertDialog.Builder(a).setItems(names, (d, w) -> {
                area[0] = AREAS[w][0];
                CallLogger.prefs(a).edit().putString("mk_area", area[0]).apply();
                draw[0].run();
            }).show();
        });
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            public void onTextChanged(CharSequence s, int st, int b, int c) { }
            public void afterTextChanged(Editable e) { draw[0].run(); }
        });
        aiBtn.setOnClickListener(v -> ai(a, (text + " " + q.getText()).trim(), cat[0], area[0], aiBtn, aiBox,
                (b, ph, k) -> { if (cb != null) cb.on(b, ph, k); dlg.dismiss(); }));
        draw[0].run();
        if (onClose != null) dlg.setOnDismissListener(d -> onClose.run());
        dlg.show();
        if (autoAi && aiBtn.getParent() != null) aiBtn.performClick();
        if (Cloud.user() != null && (cache == null || System.currentTimeMillis() - cacheAt > 300_000)) {
            Cloud.db().collection("suppliers").whereEqualTo("status", "approved").get()
                    .addOnSuccessListener(qs -> {
                        List<Sup> l = new ArrayList<>();
                        for (DocumentSnapshot d : qs.getDocuments()) l.add(sup(d));
                        cache = l;
                        cacheAt = System.currentTimeMillis();
                        if (dlg.isShowing()) draw[0].run();
                    })
                    .addOnFailureListener(e -> { cache = new ArrayList<>(); if (dlg.isShowing()) draw[0].run(); });
        }
    }

    /** Asks the server (Claude with web search) for businesses; answers come back in the same document. */
    private static void ai(final Activity a, String text, String cat, String area, final TextView btn, final LinearLayout out, final Contacted cb) {
        btn.setEnabled(false);
        btn.setText("\uD83E\uDD16 " + T.t("\u05DE\u05D7\u05E4\u05E9 \u05D1\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8\u2026 (\u05E2\u05D3 \u05D3\u05E7\u05D4)"));
        out.removeAllViews();
        Map<String, Object> m = new HashMap<>();
        m.put("text", text.length() > 900 ? text.substring(0, 900) : text);
        m.put("cat", cat);
        m.put("catName", cat.isEmpty() ? "" : catName(cat));
        m.put("area", area);
        m.put("areaName", areaName(area));
        m.put("lang", T.lang());
        m.put("by", Cloud.user().getUid());
        m.put("at", System.currentTimeMillis());
        final String msg = T.t("\u05E9\u05DC\u05D5\u05DD, ") + (text.length() > 300 ? text.substring(0, 300) : text);
        Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
            final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
            reg[0] = ref.addSnapshotListener((d, e) -> {
                if (d == null || d.getString("status") == null) return;
                if (reg[0] != null) reg[0].remove();
                btn.setEnabled(true);
                btn.setText("\uD83E\uDD16 " + T.t("\u05D7\u05E4\u05E9 \u05E9\u05D5\u05D1"));
                if ("error".equals(d.getString("status"))) {
                    String er = String.valueOf(d.getString("error"));
                    out.addView(Ui.text(a, "daily_limit".equals(er) ? T.t("\u05D4\u05D2\u05E2\u05EA\u05DD \u05DC\u05EA\u05E7\u05E8\u05EA \u05D4\u05D7\u05D9\u05E4\u05D5\u05E9\u05D9\u05DD \u05D4\u05D9\u05D5\u05DE\u05D9\u05EA") : "not_configured".equals(er)
                            ? T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05D4-AI \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D5\u05D2\u05D3\u05E8 (\u05D7\u05E1\u05E8 \u05DE\u05E4\u05EA\u05D7 API)") : T.t("\u05D4\u05D7\u05D9\u05E4\u05D5\u05E9 \u05E0\u05DB\u05E9\u05DC: ") + er, 14, Theme.TEXT_SECONDARY, false));
                    return;
                }
                out.addView(Ui.text(a, "\uD83C\uDF10 " + T.t("\u05DE\u05D4\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8 \u2013 \u05DC\u05D0 \u05E0\u05D1\u05D3\u05E7. \u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D8\u05D9\u05DD \u05DC\u05E4\u05E0\u05D9 \u05E9\u05DE\u05D6\u05DE\u05D9\u05E0\u05D9\u05DD."), 13, Theme.WARNING, false));
                Object rs = d.get("results");
                if (!(rs instanceof List) || ((List<?>) rs).isEmpty()) { out.addView(Ui.text(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5 \u05EA\u05D5\u05E6\u05D0\u05D5\u05EA \u05DE\u05EA\u05D0\u05D9\u05DE\u05D5\u05EA."), 14, Theme.TEXT_SECONDARY, false)); return; }
                for (Object o : (List<?>) rs) {
                    if (!(o instanceof Map)) continue;
                    final Map<?, ?> x = (Map<?, ?>) o;
                    final String name = String.valueOf(x.get("name")), phone = x.get("phone") == null ? "" : String.valueOf(x.get("phone"));
                    final String site = x.get("website") == null ? "" : String.valueOf(x.get("website"));
                    String why = x.get("why") == null ? "" : String.valueOf(x.get("why")), ar = x.get("area") == null ? "" : String.valueOf(x.get("area"));
                    TextView r = Ui.text(a, "\uD83C\uDF10 " + name + (phone.isEmpty() ? "" : "  \u00B7  " + phone) + (ar.isEmpty() ? "" : "\n\uD83D\uDCCD " + ar) + (why.isEmpty() ? "" : "\n" + why), 14, Theme.TEXT_PRIMARY, false);
                    r.setPadding(0, Ui.dp(a, 9), 0, Ui.dp(a, 9));
                    r.setOnClickListener(v -> {
                        List<String> opts = new ArrayList<>();
                        opts.add("\u2B50 " + T.t("\u05D1\u05D7\u05E8 \u2013 \u05D4\u05D5\u05E1\u05E3 \u05DC\u05E1\u05E4\u05E7\u05D9\u05DD \u05E9\u05DC\u05D9"));
                        if (!phone.isEmpty()) { opts.add("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")); opts.add("\uD83D\uDCDE " + T.t("\u05D7\u05D9\u05D9\u05D2")); }
                        if (!site.isEmpty()) opts.add("\uD83C\uDF10 " + T.t("\u05D0\u05EA\u05E8"));
                        new AlertDialog.Builder(a).setTitle(name).setItems(opts.toArray(new String[0]), (dd, w) -> {
                            String pick = opts.get(w);
                            try {
                                if (pick.startsWith("\u2B50")) {
                                    // the chosen supplier: into "my suppliers" (the ticket's supplier list) and onto this ticket / task
                                    addProvider(a, name, phone, "");
                                    Toast.makeText(a, "\u2B50 " + name + " " + T.t("\u05E0\u05D5\u05E1\u05E3 \u05DC\u05E1\u05E4\u05E7\u05D9\u05DD \u05E9\u05DC\u05D9"), Toast.LENGTH_SHORT).show();
                                    cb.on(name, phone, "pick");
                                    return;
                                }
                                addProvider(a, name, phone, "");   // contacted = one of my suppliers from now on
                                if (pick.startsWith("\uD83D\uDCAC")) {
                                    a.startActivity(WaApp.view(Uri.parse("https://wa.me/" + phone.replaceAll("\\D", "").replaceFirst("^0", "972") + "?text=" + Uri.encode(msg))));
                                    cb.on(name + " (AI)", phone, "wa");
                                } else if (pick.startsWith("\uD83D\uDCDE")) {
                                    a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.replaceAll("[^\\d+]", ""))));
                                    cb.on(name + " (AI)", phone, "call");
                                } else a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(site.matches("(?i)^https?://.*") ? site : "https://" + site)));
                            } catch (Exception ex) { Toast.makeText(a, ex.getMessage(), Toast.LENGTH_SHORT).show(); }
                        }).show();
                    });
                    out.addView(r);
                }
            });
        }).addOnFailureListener(e -> {
            btn.setEnabled(true);
            btn.setText("\uD83E\uDD16 " + T.t("\u05D7\u05E4\u05E9 \u05D1\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8 \u05E2\u05DD AI"));
            Toast.makeText(a, T.t("\u05D4\u05D7\u05D9\u05E4\u05D5\u05E9 \u05E0\u05DB\u05E9\u05DC: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        });
    }

    private static TextView chip(Activity a, String t) {
        TextView v = Ui.text(a, t, 14, Theme.TEXT_PRIMARY, false);
        v.setPadding(Ui.dp(a, 10), Ui.dp(a, 9), Ui.dp(a, 10), Ui.dp(a, 9));
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Theme.SURFACE_RAISED);
        bg.setCornerRadius(Ui.dp(a, 18));
        v.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(Ui.dp(a, 3), 0, Ui.dp(a, 3), 0);
        v.setLayoutParams(lp);
        return v;
    }

    private static TextView head(Activity a, String t) {
        TextView v = Ui.text(a, t, 13, Theme.MINT, true);
        v.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 2));
        return v;
    }

    /** WhatsApp / call / quote request; a registered supplier's contact is counted. */
    private static void contact(final Activity a, final String biz, String person, final String phone, final String email, final Sup s, String text, final Contacted cb) {
        final String msg = T.t("\u05E9\u05DC\u05D5\u05DD ") + (person.isEmpty() ? biz : person) + (s != null ? T.t(", \u05D4\u05D2\u05E2\u05EA\u05D9 \u05D0\u05DC\u05D9\u05DA \u05D3\u05E8\u05DA On IT.") : ",") + "\n" + (text.trim().length() > 300 ? text.trim().substring(0, 300) : text.trim());
        final List<String> opts = new ArrayList<>();
        final List<String> kinds = new ArrayList<>();
        if (!phone.isEmpty()) { opts.add("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")); kinds.add("wa"); opts.add("\uD83D\uDCDE " + T.t("\u05D7\u05D9\u05D9\u05D2")); kinds.add("call"); }
        if (!email.isEmpty()) { opts.add("\u2709\uFE0F " + T.t("\u05D1\u05E7\u05E9\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D1\u05DE\u05D9\u05D9\u05DC")); kinds.add("quote"); }
        if (s != null && !s.site.isEmpty()) { opts.add("\uD83C\uDF10 " + T.t("\u05D0\u05EA\u05E8")); kinds.add("site"); }
        if (opts.isEmpty()) { Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05E4\u05E8\u05D8\u05D9 \u05E7\u05E9\u05E8"), Toast.LENGTH_SHORT).show(); return; }
        new AlertDialog.Builder(a).setTitle(biz).setItems(opts.toArray(new String[0]), (d, w) -> {
            String k = kinds.get(w);
            try {
                if ("wa".equals(k)) {
                    String dg = phone.replaceAll("\\D", "").replaceFirst("^0", "972");
                    a.startActivity(WaApp.view(Uri.parse("https://wa.me/" + dg + "?text=" + Uri.encode(msg))));
                } else if ("call".equals(k)) {
                    a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.replaceAll("[^\\d+]", ""))));
                } else if ("quote".equals(k)) {
                    Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + email));
                    i.putExtra(Intent.EXTRA_SUBJECT, T.t("\u05D1\u05E7\u05E9\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u2013 ") + (text.trim().length() > 60 ? text.trim().substring(0, 60) : text.trim()));
                    i.putExtra(Intent.EXTRA_TEXT, msg);
                    a.startActivity(i);
                } else {
                    String u = s.site.matches("(?i)^https?://.*") ? s.site : "https://" + s.site;
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
                    return;
                }
            } catch (Exception e) {
                Toast.makeText(a, e.getMessage(), Toast.LENGTH_SHORT).show();
                return;
            }
            if (s != null && Cloud.user() != null) {
                Map<String, Object> l = new HashMap<>();
                l.put("sup", s.id);
                l.put("supName", s.biz);
                l.put("kind", k);
                l.put("cat", s.cats.isEmpty() ? "" : s.cats.get(0));
                l.put("area", CallLogger.prefs(a).getString("mk_area", "all"));
                l.put("at", System.currentTimeMillis());
                l.put("by", Cloud.user().getUid());
                l.put("src", "android");
                Cloud.db().collection("leads").add(l);
            }
            if (cb != null) cb.on(biz, phone, k);
        }).show();
    }

    /** The line added to the ticket / task / project after a contact. */
    /** Adds a supplier to "my suppliers" (the list on the ticket), or fills the phone of the one with that name. */
    static void addProvider(android.content.Context c, String name, String phone, String email) {
        if (name == null || name.trim().isEmpty()) return;
        TicketDb db = TicketDb.get(c);
        for (TicketDb.Provider p : db.providers()) {
            if (p.name.trim().equalsIgnoreCase(name.trim())) {
                if (p.phone.isEmpty() && phone != null && !phone.isEmpty()) { p.phone = phone; db.saveProvider(p); }
                return;
            }
        }
        TicketDb.Provider p = new TicketDb.Provider();
        p.name = name.trim();
        p.phone = phone == null ? "" : phone;
        p.email = email == null ? "" : email;
        db.saveProvider(p);
    }

    static String note(String biz, String phone, String kind) {
        if ("pick".equals(kind)) return "\uD83E\uDDF0 " + T.t("\u05E0\u05D1\u05D7\u05E8 \u05E1\u05E4\u05E7: ") + biz + (phone.isEmpty() ? "" : " (" + phone + ")");
        return "\uD83E\uDDF0 " + ("quote".equals(kind) ? T.t("\u05D1\u05E7\u05E9\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DE") : T.t("\u05E4\u05E0\u05D9\u05D9\u05D4 \u05DC")) + biz + (phone.isEmpty() ? "" : " (" + phone + ")");
    }
}
