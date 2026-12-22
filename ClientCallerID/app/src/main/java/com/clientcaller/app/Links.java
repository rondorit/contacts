package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** Important links for maintaining the system (install / Firebase / Google Cloud / Claude / GitHub).
 * The list is assets/links.json (web/pm/links.json), the same file the web app shows. Tap opens, long-press copies. */
final class Links {
    private Links() { }

    /** Shown to the platform's manager, or on a phone without the team cloud (the phone's owner). */
    static boolean allowed() { return !Sync.on() || Modules.platform(); }   // On IT's own maintenance links: not for a customer's owner

    static void show(final Activity a) {
        JSONObject root;
        try (InputStream in = a.getAssets().open("links.json")) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            root = new JSONObject(new String(b.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            Toast.makeText(a, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
            return;
        }
        ScrollView sv = new ScrollView(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pd = Ui.dp(a, 14);
        box.setPadding(pd, pd / 2, pd, pd);
        sv.addView(box);
        box.addView(Ui.text(a, T.t("\u05D4\u05E7\u05E9\u05D4 \u2013 \u05E4\u05EA\u05D9\u05D7\u05D4 \u00B7 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05D4\u05E2\u05EA\u05E7\u05EA \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8"), 13, Ui.MUTED, false));
        JSONArray groups = root.optJSONArray("groups");
        for (int g = 0; groups != null && g < groups.length(); g++) {
            JSONObject grp = groups.optJSONObject(g);
            if (grp == null) continue;
            box.addView(Ui.sectionTitle(a, grp.optString("title")));
            LinearLayout card = Ui.card(a);
            box.addView(card, Ui.cardParams(a));
            JSONArray ls = grp.optJSONArray("links");
            for (int i = 0; ls != null && i < ls.length(); i++) {
                JSONObject l = ls.optJSONObject(i);
                if (l == null) continue;
                final String t = l.optString("t"), u = l.optString("u");
                TextView tv = Ui.text(a, "\uD83D\uDD17 " + t, 15, Ui.TEXT, false);
                tv.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
                tv.setOnClickListener(v -> WebLinks.open(a, u));
                tv.setOnLongClickListener(v -> {
                    ClipboardManager cm = a.getSystemService(ClipboardManager.class);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(t, u));
                    Toast.makeText(a, T.t("\u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05D4\u05D5\u05E2\u05EA\u05E7"), Toast.LENGTH_SHORT).show();
                    return true;
                });
                card.addView(tv);
            }
        }
        new AlertDialog.Builder(a).setTitle("\uD83D\uDD17 " + T.t("\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD")).setView(sv)
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }
}
