package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * \uD83C\uDFE2 Office work (managers): the tickets at a glance, the technicians' load and attendance, today's calendar and
 * reminders, and the reports \u2013 one screen, everything one touch away.
 */
public class OfficeActivity extends Activity {
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modes.allowed(this, Modes.OFFICE)) {
            android.widget.Toast.makeText(this, "\uD83C\uDFE2 \u05DE\u05E1\u05DA \u05D4\u05DE\u05E0\u05D4\u05DC\u05D4 \u2013 \u05DC\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD \u05D1\u05DC\u05D1\u05D3", android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Modes.set(this, Modes.OFFICE);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Theme.CANVAS);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        page.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        sv.addView(page);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (page != null) build();
    }

    static TextView chip(Activity a, String s, View.OnClickListener l) {
        TextView t = Ui.text(a, s, 14, Theme.TEXT_PRIMARY, true);
        t.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8));
        t.setBackground(Theme.shape(Theme.SURFACE_RAISED, 14, a));
        t.setOnClickListener(l);
        return t;
    }

    /** The title row with the four modes. */
    static void header(final Activity a, LinearLayout page, String title, String mine) {
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(a, title, 22, Theme.TEXT_PRIMARY, true), new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(chip(a, "\u2699\uFE0F", v -> Modes.settings(a, a::recreate)));
        page.addView(top);
        LinearLayout modes = new LinearLayout(a);
        modes.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 4));
        for (final String m : Modes.ALL) {
            if (!Modes.allowed(a, m)) continue;
            TextView t = Ui.text(a, Modes.name(m), 13, m.equals(mine) ? Theme.ON_MINT : Theme.TEXT_PRIMARY, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
            t.setBackground(Theme.shape(m.equals(mine) ? Theme.MINT : Theme.SURFACE, 12, a));
            t.setOnClickListener(v -> { if (!m.equals(mine)) Modes.open(a, m); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMarginEnd(Ui.dp(a, 6));
            modes.addView(t, lp);
        }
        page.addView(modes);
    }

    private void go(Class<?> k) { startActivity(new Intent(this, k)); }

    private void tickets(int f) { startActivity(new Intent(this, TicketsActivity.class).putExtra(TicketsActivity.EXTRA_FILTER, f)); }

    private void build() {
        page.removeAllViews();
        header(this, page, "\uD83C\uDFE2 \u05DE\u05E0\u05D4\u05DC\u05D4", Modes.OFFICE);

        // the tickets
        List<TicketDb.Ticket> all = TicketDb.get(this).all();
        int open = 0, late = 0, urgent = 0, none = 0, waiting = 0;
        Map<String, Integer> by = new LinkedHashMap<>();
        for (TicketDb.Ticket t : all) {
            if (!t.isOpen()) continue;
            open++;
            if (t.isOverdue()) late++;
            if ("Urgent".equals(t.priority)) urgent++;
            if ("Waiting for client".equals(t.status)) waiting++;
            String a = t.assignee == null || t.assignee.isEmpty() ? "" : t.assignee;
            if (a.isEmpty()) none++;
            else by.put(a, (by.containsKey(a) ? by.get(a) : 0) + 1);
        }
        page.addView(Ui.sectionTitle(this, "\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"));
        List<View> st = new ArrayList<>();
        st.add(Ui.stat(this, "\uD83D\uDCC2", String.valueOf(open), "\u05E4\u05EA\u05D5\u05D7\u05D5\u05EA", Theme.MINT, v -> tickets(TicketsActivity.OPEN)));
        st.add(Ui.stat(this, "\u23F0", String.valueOf(late), "\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8", late > 0 ? Theme.DANGER : Theme.TEXT_SECONDARY, v -> tickets(TicketsActivity.OVERDUE)));
        st.add(Ui.stat(this, "\uD83D\uDD25", String.valueOf(urgent), "\u05D3\u05D7\u05D5\u05E4\u05D5\u05EA", urgent > 0 ? Theme.WARNING : Theme.TEXT_SECONDARY, v -> tickets(TicketsActivity.OPEN)));
        st.add(Ui.stat(this, "\u2754", String.valueOf(none), "\u05D1\u05DC\u05D9 \u05D8\u05DB\u05E0\u05D0\u05D9", none > 0 ? Theme.WARNING : Theme.TEXT_SECONDARY, v -> tickets(TicketsActivity.OPEN)));
        Ui.grid(this, page, st, 2);
        if (waiting > 0) page.addView(Ui.rowCard(this, "\u23F3 \u05DE\u05DE\u05EA\u05D9\u05E0\u05D5\u05EA \u05DC\u05DC\u05E7\u05D5\u05D7: " + waiting, "\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E9\u05DE\u05D7\u05DB\u05D5\u05EA \u05DC\u05EA\u05E9\u05D5\u05D1\u05D4 \u05D0\u05D5 \u05DC\u05E4\u05E8\u05D8\u05D9\u05DD \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7", "", 0, v -> tickets(TicketsActivity.OPEN)));

        // the technicians
        page.addView(Ui.sectionTitle(this, "\uD83D\uDC77 \u05D8\u05DB\u05E0\u05D0\u05D9\u05DD \u05D5\u05E2\u05D5\u05DE\u05E1"));
        List<Map.Entry<String, Integer>> l = new ArrayList<>(by.entrySet());
        l.sort((x, y) -> y.getValue() - x.getValue());
        if (l.isEmpty()) page.addView(Ui.text(this, "\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u05DE\u05E9\u05D5\u05D9\u05DB\u05D5\u05EA \u05DC\u05D8\u05DB\u05E0\u05D0\u05D9\u05DD", 14, Theme.TEXT_SECONDARY, false));
        for (Map.Entry<String, Integer> e : l)
            page.addView(Ui.rowCard(this, e.getKey(), e.getValue() + " \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA", e.getValue() >= 5 ? "\u05E2\u05DE\u05D5\u05E1" : "", e.getValue() >= 5 ? Theme.WARNING : 0, v -> tickets(TicketsActivity.OPEN)));
        List<View> tt = new ArrayList<>();
        tt.add(Ui.tile(this, "\u23F1\uFE0F", "\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", "\u05DB\u05E0\u05D9\u05E1\u05D5\u05EA, \u05D9\u05E6\u05D9\u05D0\u05D5\u05EA, \u05D0\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD", 0, v -> go(AttendActivity.class)));
        tt.add(Ui.tile(this, "\uD83D\uDDFA\uFE0F", "\u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD", "", 0, v -> go(RouteActivity.class)));
        tt.add(Ui.tile(this, "\uD83D\uDC77", "\u05D0\u05E0\u05E9\u05D9 \u05E6\u05D5\u05D5\u05EA", "", 0, v -> Team.manage(this)));
        tt.add(Ui.tile(this, "\u2601\uFE0F", "\u05E6\u05D5\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF", "\u05EA\u05E4\u05E7\u05D9\u05D3\u05D9\u05DD \u05D5\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA", 0, v -> go(CloudActivity.class)));
        Ui.grid(this, page, tt, 2);

        // today
        page.addView(Ui.sectionTitle(this, "\uD83D\uDCC5 \u05D4\u05D9\u05D5\u05DD"));
        long d0 = RouteDay.dayStart(System.currentTimeMillis()), d1 = d0 + 24 * 3600_000L;
        List<JSONObject> meets = new ArrayList<>();
        try {
            JSONArray a = MeetingsActivity.Store.all(this);
            for (int i = 0; i < a.length(); i++) {
                JSONObject m = a.optJSONObject(i);
                if (m != null && m.optLong("start") >= d0 && m.optLong("start") < d1) meets.add(m);
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        meets.sort((x, y) -> Long.compare(x.optLong("start"), y.optLong("start")));
        int rem = 0;
        try {
            JSONArray r = Reminders.all(this);
            for (int i = 0; i < r.length(); i++) {
                JSONObject x = r.optJSONObject(i);
                if (x == null || x.optBoolean("done") || !Reminders.mine(x)) continue;
                long n = Reminders.next(x);
                if (n >= d0 && n < d1) rem++;
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.ROOT);
        if (meets.isEmpty()) page.addView(Ui.text(this, "\u05D0\u05D9\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD", 14, Theme.TEXT_SECONDARY, false));
        for (int i = 0; i < Math.min(5, meets.size()); i++) {
            JSONObject m = meets.get(i);
            page.addView(Ui.rowCard(this, hm.format(new Date(m.optLong("start"))) + "  " + m.optString("title"),
                    m.optString("client") + (m.optString("place").isEmpty() ? "" : " \u00B7 " + m.optString("place")), "", 0, v -> go(MeetingsActivity.class)));
        }
        List<View> td = new ArrayList<>();
        td.add(Ui.tile(this, "\uD83D\uDCC5", "\u05D9\u05D5\u05DE\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA", meets.size() + " \u05D4\u05D9\u05D5\u05DD", 0, v -> go(MeetingsActivity.class)));
        td.add(Ui.tile(this, "\uD83D\uDD14", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA", rem + " \u05DC\u05D4\u05D9\u05D5\u05DD", 0, v -> go(RemindersActivity.class)));
        td.add(Ui.tile(this, "\u2705", "\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA", "", 0, v -> go(TasksActivity.class)));
        td.add(Ui.tile(this, "\uD83D\uDCCB", "\u05E1\u05D9\u05DB\u05D5\u05DD \u05D9\u05D5\u05DE\u05D9", "", 0, v -> go(DayActivity.class)));
        Ui.grid(this, page, td, 2);

        // reports
        page.addView(Ui.sectionTitle(this, "\uD83D\uDCCA \u05D3\u05D5\u05D7\u05D5\u05EA"));
        List<View> rp = new ArrayList<>();
        rp.add(Ui.tile(this, "\uD83D\uDCCA", "\u05D3\u05D5\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA", "\u05DC\u05E4\u05D9 \u05EA\u05E7\u05D5\u05E4\u05D4, \u05DC\u05E7\u05D5\u05D7, \u05D8\u05DB\u05E0\u05D0\u05D9", 0, v -> go(ReportActivity.class)));
        rp.add(Ui.tile(this, "\uD83D\uDCC8", "\u05DC\u05D5\u05D7 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD", "\u05DE\u05D2\u05DE\u05D5\u05EA \u05D5\u05D8\u05DB\u05E0\u05D0\u05D9\u05DD", 0, v -> go(StatsActivity.class)));
        rp.add(Ui.tile(this, "\uD83C\uDFC1", "\u05E0\u05E1\u05D2\u05E8\u05D5 \u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4", "", 0, v -> go(ClosedActivity.class)));
        rp.add(Ui.tile(this, "\uD83D\uDCB0", "\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8", "", 0, v -> go(QuotesActivity.class)));
        if (Acct.available(this)) rp.add(Ui.tile(this, "\uD83E\uDDFE", T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05D5\u05D4\u05E0\u05D4\u05DC\u05EA \u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA"), "", 0, v -> go(AcctActivity.class)));
        Ui.grid(this, page, rp, 2);
    }
}
