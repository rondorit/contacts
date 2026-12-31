package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * "The day screen": two columns. Right: today's meetings (On IT and the connected calendars), reminders and lists with
 * a time, on one time line with a "now" mark. Left: the day's route (stops in order, arrival times) with a button that
 * opens the map with the route and the stops on the way.
 */
public class DayActivity extends Activity {
    protected LinearLayout right, left;
    protected long day0;

    /** Hooks for the home screen (HomeActivity): the top part, the bottom bar, the column titles, more in the left column. */
    protected void top(LinearLayout page) {
        Calendar k = Calendar.getInstance();
        page.addView(Theme.header(this, "\uD83D\uDCC5 " + T.t("\u05DE\u05E1\u05DA \u05D4\u05D9\u05D5\u05DD") + " \u00B7 "
                + new java.text.SimpleDateFormat("EEEE d/M", java.util.Locale.getDefault()).format(k.getTime())));
    }
    protected void bottom(LinearLayout page) { }
    protected String rightTitle() { return "\uD83D\uDD52 " + T.t("\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D5\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"); }
    protected String leftTitle() { return "\uD83D\uDDFA\uFE0F " + T.t("\u05D4\u05DC\u05D5\"\u05D6 \u05D5\u05D4\u05DE\u05E1\u05DC\u05D5\u05DC"); }
    protected void moreLeft() { }
    /** false: no two columns on this screen (the home screen opens the day screen from a button instead). */
    protected boolean columns() { return true; }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.applyWindow(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), 0);
        right = column();
        left = column();
        if (!columns()) {
            // the top part scrolls and fills the screen; the bottom bar stays at the bottom
            LinearLayout inner = new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            top(inner);
            ScrollView sv = new ScrollView(this);
            sv.addView(inner);
            page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
            bottom(page);
            setContentView(page);
            He.rtl(this);
            day0 = RouteDay.dayStart(System.currentTimeMillis());
            return;
        }
        top(page);
        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        cols.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);   // first child on the right
        cols.addView(scroll(right), new LinearLayout.LayoutParams(0, -1, 1f));
        View sep = new View(this);
        sep.setBackgroundColor(Theme.SURFACE_RAISED);
        cols.addView(sep, new LinearLayout.LayoutParams(Ui.dp(this, 1), -1));
        cols.addView(scroll(left), new LinearLayout.LayoutParams(0, -1, 1f));
        page.addView(cols, new LinearLayout.LayoutParams(-1, 0, 1f));
        bottom(page);
        setContentView(page);
        He.rtl(this);
        day0 = RouteDay.dayStart(System.currentTimeMillis());
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
        // today's meetings with a place join the route by themselves (they used to wait for the route screen to be opened)
        if (day0 == RouteDay.dayStart(System.currentTimeMillis())) new Thread(() -> {
            if (RouteDay.syncToday(this)) runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) draw(); });
        }).start();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), Ui.dp(this, 40));
        return l;
    }

    private ScrollView scroll(LinearLayout l) {
        ScrollView s = new ScrollView(this);
        s.addView(l);
        return s;
    }

    private static final class Ev {
        long at, end;
        String icon, title, sub;
        int color;
        Runnable open;
    }

    protected void draw() {
        right.removeAllViews();
        left.removeAllViews();
        final List<Ev> evs = new ArrayList<>();
        long d1 = day0 + 86400000L;
        // meetings of On IT
        JSONArray ms = MeetingsActivity.Store.all(this);
        for (int i = 0; i < ms.length(); i++) {
            final JSONObject m = ms.optJSONObject(i);
            if (m == null || m.optBoolean("deleted") || m.optLong("start") < day0 || m.optLong("start") >= d1) continue;
            Ev e = new Ev();
            e.at = m.optLong("start"); e.end = m.optLong("end");
            e.icon = "\uD83D\uDCC5"; e.title = m.optString("title"); e.sub = m.optString("place"); e.color = Theme.CALL_FG;
            e.open = () -> startActivity(new Intent(this, MeetingsActivity.class).putExtra("show", m.optString("id")));
            evs.add(e);
        }
        // reminders and lists with a time
        JSONArray rs = Reminders.all(this);
        for (int i = 0; i < rs.length(); i++) {
            final JSONObject r = rs.optJSONObject(i);
            if (r == null || r.optBoolean("done") || !Reminders.mine(r)) continue;
            long w = r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when");
            if (w < day0 || w >= d1) continue;
            JSONArray items = r.optJSONArray("items");
            int open = 0;
            if (items != null) for (int j = 0; j < items.length(); j++) if (items.optJSONObject(j) != null && !items.optJSONObject(j).optBoolean("d")) open++;
            Ev e = new Ev();
            e.at = w;
            e.icon = items != null ? "\uD83D\uDCDD" : "\uD83D\uDD14";
            e.title = r.optString("text");
            e.sub = items != null ? open + " " + T.t("\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05E4\u05EA\u05D5\u05D7\u05D9\u05DD") : "";
            e.color = 0xFFF5B841;
            e.open = () -> startActivity(new Intent(this, RemindersActivity.class));
            evs.add(e);
        }
        timeline(evs);
        // the other connected calendars (Outlook, Gmail...) come a moment later
        new Thread(() -> {
            JSONArray x = CalSync.external(this, day0, d1);
            runOnUiThread(() -> {
                if (x.length() == 0) return;
                for (int i = 0; i < x.length(); i++) {
                    final JSONObject o = x.optJSONObject(i);
                    if (o == null || o.optLong("start") < day0 || o.optLong("start") >= d1) continue;
                    Ev e = new Ev();
                    e.at = o.optLong("start"); e.end = o.optLong("end");
                    e.icon = "\uD83D\uDD17"; e.title = o.optString("title"); e.sub = o.optString("src") + (o.optString("loc").isEmpty() ? "" : " \u00B7 " + o.optString("loc"));
                    e.color = 0xFF6EA8FE;
                    e.open = () -> CalSync.open(this, o);
                    evs.add(e);
                }
                right.removeAllViews();
                timeline(evs);
            });
        }).start();
        route();
        moreLeft();
    }

    /** Right column: everything of today by time, with a line at the current time. */
    private void timeline(List<Ev> evs) {
        java.util.Collections.sort(evs, (a, b) -> Long.compare(a.at, b.at));
        right.addView(title(rightTitle()));
        if (evs.isEmpty()) right.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05D4\u05D9\u05D5\u05DD \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D0\u05D5 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D1\u05E9\u05E2\u05D4 \u05E7\u05D1\u05D5\u05E2\u05D4."), 13, Ui.MUTED, false));
        long now = System.currentTimeMillis();
        boolean nowShown = false;
        for (final Ev e : evs) {
            if (!nowShown && e.at > now) { right.addView(nowLine()); nowShown = true; }
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Theme.cardBg(this));
            card.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            TextView tm = Ui.text(this, RouteDay.hm(e.at) + (e.end > e.at ? "\u2013" + RouteDay.hm(e.end) : ""), 13, e.color, true);
            card.addView(tm);
            card.addView(Ui.text(this, e.icon + " " + e.title, 14, e.at + Math.max(e.end - e.at, 0) < now ? Ui.MUTED : Theme.TEXT_PRIMARY, true));
            if (e.sub != null && !e.sub.isEmpty()) card.addView(Ui.text(this, e.sub, 12, Ui.MUTED, false));
            card.setOnClickListener(v -> { if (e.open != null) e.open.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, 6);
            right.addView(card, lp);
        }
        if (!nowShown && !evs.isEmpty()) right.addView(nowLine());
    }

    private View nowLine() {
        TextView t = Ui.text(this, "\u25C0 " + T.t("\u05E2\u05DB\u05E9\u05D9\u05D5") + " " + RouteDay.hm(System.currentTimeMillis()) + " \u2014\u2014\u2014", 12, 0xFFFF6B6B, true);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        return t;
    }

    protected TextView title(String s) {
        TextView t = Ui.text(this, s, 15, Theme.TEXT_PRIMARY, true);
        t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
        return t;
    }

    /** Left column: the day's route and the map. */
    private void route() {
        final JSONObject r = RouteDay.load(this, day0);
        final JSONArray st = RouteDay.stops(r);
        left.addView(title(leftTitle()));
        Button map = Theme.primaryButton(this, "\uD83D\uDDFA\uFE0F " + T.t("\u05DE\u05E4\u05D4 \u05D5\u05DE\u05E1\u05DC\u05D5\u05DC"));
        map.setOnClickListener(v -> openMap(r, st));
        left.addView(map, new LinearLayout.LayoutParams(-1, -2));
        Button edit = Theme.secondaryButton(this, "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D5\u05DA \u05D0\u05EA \u05D4\u05DE\u05E1\u05DC\u05D5\u05DC"));
        edit.setOnClickListener(v -> startActivity(new Intent(this, RouteActivity.class)));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, -2);
        ep.topMargin = Ui.dp(this, 4);
        left.addView(edit, ep);
        if (st.length() == 0) {
            left.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05EA\u05D7\u05E0\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DE\u05E7\u05E8\u05D9\u05D0\u05D4 / \u05DE\u05E9\u05D9\u05DE\u05D4 (\"\u05D4\u05D5\u05E1\u05E3 \u05DC\u05DC\u05D5\"\u05D6\") \u05D0\u05D5 \u05D1\u05DE\u05E1\u05DA \u05D4\u05DE\u05E1\u05DC\u05D5\u05DC."), 13, Ui.MUTED, false));
            return;
        }
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null) continue;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Theme.cardBg(this));
            card.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            String when = x.optLong("arr") > 0 ? RouteDay.hm(x.optLong("arr")) : "";
            String drive = x.optLong("drive") > 0 ? " \u00B7 \uD83D\uDE97 " + x.optLong("drive") + " " + T.t("\u05D3\u05E7'") : "";
            TextView h = Ui.text(this, (i + 1) + ". " + when + drive + (x.optBoolean("done") ? " \u2705" : "") + (x.optLong("late") > 0 ? " \u26A0\uFE0F" : ""), 13, x.optLong("late") > 0 ? 0xFFFF6B6B : Theme.CALL_FG, true);
            card.addView(h);
            card.addView(Ui.text(this, x.optString("title"), 14, x.optBoolean("done") ? Ui.MUTED : Theme.TEXT_PRIMARY, true));
            String sub = (x.optString("client").isEmpty() ? "" : x.optString("client")) + (x.optString("addr").isEmpty() ? "" : (x.optString("client").isEmpty() ? "" : " \u00B7 ") + x.optString("addr"));
            if (!sub.isEmpty()) card.addView(Ui.text(this, sub, 12, Ui.MUTED, false));
            card.setOnClickListener(v -> startActivity(new Intent(this, RouteActivity.class)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, 6);
            left.addView(card, lp);
        }
    }

    /** Google Maps with the route: from the start point (or here), through the stops not done yet, to the last one. */
    private void openMap(JSONObject r, JSONArray st) {
        List<String> pts = new ArrayList<>();
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.optJSONObject(i);
            if (x == null || x.optBoolean("done")) continue;
            double la = x.optDouble("lat", 0), lo = x.optDouble("lng", 0);
            if (la != 0 || lo != 0) pts.add(la + "," + lo);
            else if (!x.optString("addr").isEmpty()) pts.add(x.optString("addr"));
        }
        if (pts.isEmpty()) { android.widget.Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D5\u05EA \u05E2\u05DD \u05DE\u05E7\u05D5\u05DD \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC"), android.widget.Toast.LENGTH_SHORT).show(); return; }
        StringBuilder u = new StringBuilder("https://www.google.com/maps/dir/?api=1&travelmode=driving");
        double sl = r.optDouble("slat", 0), sg = r.optDouble("slng", 0);
        if (sl != 0 || sg != 0) u.append("&origin=").append(Uri.encode(sl + "," + sg));
        u.append("&destination=").append(Uri.encode(pts.get(pts.size() - 1)));
        if (pts.size() > 1) {
            StringBuilder w = new StringBuilder();
            for (int i = 0; i < pts.size() - 1 && i < 9; i++) w.append(i > 0 ? "|" : "").append(pts.get(i));
            u.append("&waypoints=").append(Uri.encode(w.toString()));
        }
        Nav.mapsApp(this, Uri.parse(u.toString()));
    }
}
