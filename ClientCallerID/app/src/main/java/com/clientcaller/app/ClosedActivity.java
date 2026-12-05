package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** "Recently closed": tickets closed and tasks done in the last days, newest first; open one, or reopen it. */
public class ClosedActivity extends Activity {
    private LinearLayout list;
    private static final int[] DAYS = {1, 7, 30};

    private static final class Item {
        long when;
        String icon, title, sub;
        Intent open;
        Runnable reopen;
    }

    /** How many closed in the last 7 days (for the tile). */
    static int count(Activity a) {
        long from = System.currentTimeMillis() - 7L * 86400000L;
        int n = 0;
        if (Modules.on(a, Modules.TICKETS)) for (TicketDb.Ticket t : TicketDb.get(a).all()) if (!t.isOpen() && t.updated >= from) n++;
        if (Modules.on(a, Modules.TASKS)) for (Tasks.Task k : Tasks.all(a)) if (k.isDone() && k.doneAt >= from) n++;
        return n;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(T.t("\u05E0\u05E1\u05D2\u05E8\u05D5 \u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"));
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 12);
        box.setPadding(p, p, p, p);
        box.addView(Theme.header(this, T.t("\uD83C\uDFC1 \u05E0\u05E1\u05D2\u05E8\u05D5 \u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4")));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);
        sv.addView(box);
        setContentView(sv);
        He.rtl(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        list.removeAllViews();
        final int days = CallLogger.prefs(this).getInt("closed_days", 7);
        // the period: today / 7 days / 30 days (remembered)
        LinearLayout seg = new LinearLayout(this);
        seg.setBackground(Ui.rounded(0xFF172022, 8, this));
        int sp = Ui.dp(this, 3);
        seg.setPadding(sp, sp, sp, sp);
        String[] names = {T.t("\u05D4\u05D9\u05D5\u05DD"), T.t("7 \u05D9\u05DE\u05D9\u05DD"), T.t("30 \u05D9\u05D5\u05DD")};
        for (int i = 0; i < DAYS.length; i++) {
            final int d = DAYS[i];
            TextView b = Ui.text(this, names[i], 13, d == days ? Theme.ON_MINT : Theme.TEXT_PRIMARY, true);
            b.setGravity(android.view.Gravity.CENTER);
            b.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
            if (d == days) b.setBackground(Ui.rounded(Theme.MINT, 6, this));
            b.setOnClickListener(v -> { CallLogger.prefs(this).edit().putInt("closed_days", d).apply(); refresh(); });
            seg.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 8));
        list.addView(seg, slp);

        java.util.Calendar c0 = java.util.Calendar.getInstance();
        c0.set(java.util.Calendar.HOUR_OF_DAY, 0);
        c0.set(java.util.Calendar.MINUTE, 0);
        c0.set(java.util.Calendar.SECOND, 0);
        long from = days == 1 ? c0.getTimeInMillis() : System.currentTimeMillis() - days * 86400000L;
        List<Item> items = new ArrayList<>();
        int nt = 0, nk = 0;
        if (Modules.on(this, Modules.TICKETS)) for (final TicketDb.Ticket t : TicketDb.get(this).all()) {
            if (t.isOpen() || t.updated < from) continue;
            Item it = new Item();
            it.when = t.updated;
            it.icon = "\uD83C\uDFAB ";
            it.title = "#" + t.id + " " + t.title;
            it.sub = T.t("\u05E7\u05E8\u05D9\u05D0\u05D4") + (t.clientName.isEmpty() ? "" : " \u2022 " + t.clientName) + (t.assignee.isEmpty() ? "" : " \u2022 " + t.assignee);
            it.open = new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id);
            it.reopen = () -> {
                TicketDb db = TicketDb.get(this);
                t.status = "Open";
                db.save(t);
                db.addNote(t.id, T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E0\u05E4\u05EA\u05D7\u05D4 \u05DE\u05D7\u05D3\u05E9"));
                Followups.schedule(this, t);
            };
            items.add(it);
            nt++;
        }
        if (Modules.on(this, Modules.TASKS)) for (final Tasks.Task k : Tasks.all(this)) {
            if (!k.isDone() || k.doneAt < from) continue;
            Item it = new Item();
            it.when = k.doneAt;
            it.icon = "\u2705 ";
            it.title = k.title;
            it.sub = T.t("\u05DE\u05E9\u05D9\u05DE\u05D4") + (k.client.isEmpty() ? "" : " \u2022 " + k.client);
            it.open = new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, k.id);
            it.reopen = () -> Tasks.setDone(this, k.id, false);
            items.add(it);
            nk++;
        }
        Collections.sort(items, (a, b) -> Long.compare(b.when, a.when));

        TextView sum = Ui.text(this, items.isEmpty() ? T.t("\u05DC\u05D0 \u05E0\u05E1\u05D2\u05E8 \u05DB\u05DC\u05D5\u05DD \u05D1\u05EA\u05E7\u05D5\u05E4\u05D4 \u05D4\u05D6\u05D0\u05EA")
                : nt + T.t(" \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u00B7 ") + nk + T.t(" \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), 15, Ui.MUTED, true);
        sum.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        list.addView(sum);

        long lastDay = -1;
        java.text.SimpleDateFormat dayFmt = new java.text.SimpleDateFormat("EEEE dd/MM", new java.util.Locale(T.lang()));
        for (final Item it : items) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(it.when);
            c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0);
            long d = c.getTimeInMillis();
            if (d != lastDay) {
                lastDay = d;
                list.addView(Ui.sectionTitle(this, d == c0.getTimeInMillis() ? T.t("\u05D4\u05D9\u05D5\u05DD") : d == c0.getTimeInMillis() - 86400000L ? T.t("\u05D0\u05EA\u05DE\u05D5\u05DC") : dayFmt.format(new java.util.Date(d))));
            }
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(android.view.Gravity.CENTER_VERTICAL);
            card.setBackground(Ui.rounded(Theme.SURFACE, 12, this));
            int p = Ui.dp(this, 10);
            card.setPadding(p, p, p, p);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            TextView time = Ui.text(this, String.format(java.util.Locale.ROOT, "%tH:%<tM", it.when), 14, Ui.MUTED, true);
            card.addView(time, new LinearLayout.LayoutParams(Ui.dp(this, 50), -2));
            LinearLayout txt = new LinearLayout(this);
            txt.setOrientation(LinearLayout.VERTICAL);
            txt.addView(Ui.text(this, it.icon + it.title, 15, Ui.TEXT, true));
            txt.addView(Ui.text(this, it.sub, 12, Ui.MUTED, false));
            card.addView(txt, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView re = Ui.text(this, "\u21A9\uFE0F", 20, Ui.PRIMARY, true);
            re.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
            re.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage(T.t("\u05DC\u05E4\u05EA\u05D5\u05D7 \u05DE\u05D7\u05D3\u05E9?") + "\n" + it.title)
                    .setPositiveButton(T.t("\u05E4\u05EA\u05D7 \u05DE\u05D7\u05D3\u05E9"), (dd, w) -> { it.reopen.run(); refresh(); })
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show());
            card.addView(re);
            card.setOnClickListener(v -> startActivity(it.open));
            list.addView(card, lp);
        }
    }
}
