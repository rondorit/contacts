package com.clientcaller.app;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * \uD83D\uDEF0\uFE0F The client card's monitoring section: the client's monitored devices with their status (tap - the client's monitoring),
 * and the quick actions - the client's monitoring, a network scan for the client, assigning devices, adding one.
 * The devices are the team's (orgs/{org}/monDevices); a device is the client's by its "clientPhone" (else its "client" name).
 */
final class MonClient {
    private MonClient() { }

    static boolean on() {
        return Sync.on() && Cloud.user() != null && !Cloud.org().isEmpty();
    }

    static void show(final Activity a, final LinearLayout box, final String name, final String phone) {
        if (box == null) return;
        if (!on() || !Modules.on(a, Modules.MONITOR) || name == null || name.trim().isEmpty()) { box.removeAllViews(); return; }
        Cloud.col("monDevices").get().addOnSuccessListener(q -> {
            if (a.isFinishing()) return;
            List<DocumentSnapshot> mine = new ArrayList<>();
            for (DocumentSnapshot d : q.getDocuments())
                if (MonLogic.ofClient(str(d, "client"), str(d, "clientPhone"), name, phone)) mine.add(d);
            draw(a, box, name, phone, mine);
        }).addOnFailureListener(e -> box.removeAllViews());   // not a member of the monitoring: no section
    }

    /**
     * 10.459: the monitoring inside a service ticket - the devices of the ticket (its MAC, and the client's), each with its state,
     * and one tap into the monitoring searched for the ticket's MAC (else the client's name).
     */
    static void showForTicket(final Activity a, final LinearLayout box, final String name, final String phone, final String mac) {
        if (box == null) return;
        final String find = MonLogic.ticketFind(mac, name);
        if (!on() || !Modules.on(a, Modules.MONITOR) || find.isEmpty()) { box.removeAllViews(); return; }
        Cloud.col("monDevices").get().addOnSuccessListener(q -> {
            if (a.isFinishing()) return;
            List<DocumentSnapshot> mine = new ArrayList<>();
            for (DocumentSnapshot d : q.getDocuments())
                if (MonLogic.ofTicket(str(d, "mac"), str(d, "client"), str(d, "clientPhone"), name, phone, mac)) mine.add(d);
            drawTicket(a, box, find, mine);
        }).addOnFailureListener(e -> box.removeAllViews());   // not a member of the monitoring: no section
    }

    private static void drawTicket(final Activity a, LinearLayout box, final String find, List<DocumentSnapshot> mine) {
        box.removeAllViews();
        int down = 0;
        for (DocumentSnapshot d : mine) if (!Boolean.FALSE.equals(d.getBoolean("on")) && "down".equals(d.getString("st"))) down++;
        LinearLayout card = Ui.card(a);
        card.addView(Ui.text(a, "\uD83D\uDEF0\uFE0F " + T.t("\u05E0\u05D9\u05D8\u05D5\u05E8 \u05D4\u05E6\u05D9\u05D5\u05D3 \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7") + " (" + mine.size() + ")" + (down > 0 ? "  \uD83D\uDD34 " + down : ""), 15, Ui.TEXT, true));
        for (DocumentSnapshot d : mine) {
            String st = str(d, "st");
            String dot = Boolean.FALSE.equals(d.getBoolean("on")) ? "\u23F8\uFE0F" : "up".equals(st) ? "\uD83D\uDFE2" : "slow".equals(st) ? "\uD83D\uDFE0" : "down".equals(st) ? "\uD83D\uDD34" : "\u26AA";
            String title = str(d, "name").isEmpty() ? str(d, "host") : str(d, "name");
            final String key = !MonLogic.macKey(str(d, "mac")).isEmpty() ? MonLogic.ticketFind(str(d, "mac"), "") : str(d, "host");
            String addr = str(d, "mac").isEmpty() ? str(d, "host") : str(d, "mac");
            TextView tv = Ui.text(a, dot + " " + title + "\n" + MonitorActivity.Companion.kindLabel(str(d, "kind")) + " \u00B7 \u200E" + addr + "\u200F",
                    15, "down".equals(st) ? Ui.RED : Ui.TEXT, "down".equals(st));
            tv.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
            tv.setOnClickListener(v -> a.startActivity(MonitorActivity.search(a, key)));   // straight to this device
            card.addView(tv);
        }
        if (mine.isEmpty()) card.addView(Ui.text(a, T.t("\u05D0\u05D9\u05DF \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8 \u05E9\u05DE\u05E9\u05D5\u05D9\u05DA \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D0\u05D5 \u05DC-MAC \u05E9\u05DC \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u2013 \u05D4\u05D7\u05D9\u05E4\u05D5\u05E9 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8 \u05DE\u05D5\u05E6\u05D0 \u05D2\u05DD \u05DC\u05E4\u05D9 \u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA."), 13, Ui.MUTED, false));
        card.addView(link(a, "\uD83D\uDEF0\uFE0F " + T.t("\u05E4\u05EA\u05D7 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8") + "  \u200E" + find + "\u200F", v -> a.startActivity(MonitorActivity.search(a, find))));
        box.addView(card);
    }

    private static String str(DocumentSnapshot d, String f) {
        String s = d.getString(f);
        return s == null ? "" : s;
    }

    private static void draw(final Activity a, LinearLayout box, final String name, final String phone, List<DocumentSnapshot> mine) {
        box.removeAllViews();
        int down = 0;
        for (DocumentSnapshot d : mine) if (!Boolean.FALSE.equals(d.getBoolean("on")) && "down".equals(d.getString("st"))) down++;
        box.addView(Ui.sectionTitle(a, "\uD83D\uDEF0\uFE0F " + T.t("\u05E0\u05D9\u05D8\u05D5\u05E8 \u05E6\u05D9\u05D5\u05D3") + " (" + mine.size() + ")" + (down > 0 ? "  \uD83D\uDD34 " + down : "")));
        LinearLayout card = Ui.card(a);
        for (DocumentSnapshot d : mine) {
            String st = str(d, "st");
            String dot = Boolean.FALSE.equals(d.getBoolean("on")) ? "\u23F8\uFE0F" : "up".equals(st) ? "\uD83D\uDFE2" : "slow".equals(st) ? "\uD83D\uDFE0" : "down".equals(st) ? "\uD83D\uDD34" : "\u26AA";
            String title = str(d, "name").isEmpty() ? str(d, "host") : str(d, "name");
            TextView tv = Ui.text(a, dot + " " + title + "\n" + MonitorActivity.Companion.kindLabel(str(d, "kind")) + " \u00B7 \u200E" + str(d, "host") + "\u200F",
                    15, "down".equals(st) ? Ui.RED : Ui.TEXT, "down".equals(st));
            tv.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
            tv.setOnClickListener(v -> a.startActivity(MonitorActivity.intent(a, name, phone, "")));
            card.addView(tv);
        }
        if (mine.isEmpty()) card.addView(Ui.text(a, T.t("\u05D0\u05D9\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7 \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8."), 14, Ui.MUTED, false));
        card.addView(link(a, "\uD83D\uDEF0\uFE0F " + T.t("\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8 \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7"), v -> a.startActivity(MonitorActivity.intent(a, name, phone, ""))));
        if (Sync.admin()) {
            card.addView(link(a, "\uD83D\uDD0D " + T.t("\u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA \u05DC\u05DC\u05E7\u05D5\u05D7"), v -> a.startActivity(MonitorActivity.intent(a, name, phone, "scan"))));
            card.addView(link(a, "\uD83D\uDC64 " + T.t("\u05E9\u05D9\u05D5\u05DA \u05E6\u05D9\u05D5\u05D3 \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7"), v -> a.startActivity(MonitorActivity.intent(a, name, phone, "assign"))));
            card.addView(link(a, "\u2795 " + T.t("\u05D4\u05D5\u05E1\u05E3 \u05E6\u05D9\u05D5\u05D3 \u05DC\u05E0\u05D9\u05D8\u05D5\u05E8"), v -> a.startActivity(MonitorActivity.intent(a, name, phone, "add"))));
        }
        box.addView(card);
    }

    private static TextView link(Activity a, String s, View.OnClickListener l) {
        TextView t = Ui.text(a, s, 15, Ui.PRIMARY, true);
        t.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 6));
        t.setOnClickListener(l);
        return t;
    }
}
