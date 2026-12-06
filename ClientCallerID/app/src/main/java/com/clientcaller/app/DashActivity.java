package com.clientcaller.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.os.Bundle;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * "My board": each technician / manager chooses which panels are shown, their order (drag) and their width
 * (half / full), saved on this phone. Panels: today's time line, the route, open tickets, tasks, reminders, numbers,
 * quick actions.
 */
public class DashActivity extends Activity {
    private static final String KEY = "dash_layout";
    private static final String[][] PANELS = {
            {"stats", "\uD83D\uDCCA", "\u05DE\u05E1\u05E4\u05E8\u05D9\u05DD \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD"},
            {"day", "\uD83D\uDD52", "\u05E6\u05D9\u05E8 \u05D4\u05D6\u05DE\u05DF \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD"},
            {"route", "\uD83D\uDDFA\uFE0F", "\u05D4\u05DE\u05E1\u05DC\u05D5\u05DC \u05D5\u05D4\u05DC\u05D5\"\u05D6"},
            {"tickets", "\uD83C\uDFAB", "\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"},
            {"tasks", "\u2705", "\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD"},
            {"rem", "\uD83D\uDD14", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05E7\u05E8\u05D5\u05D1\u05D5\u05EA"},
            {"quick", "\u26A1", "\u05E4\u05E2\u05D5\u05DC\u05D5\u05EA \u05DE\u05D4\u05D9\u05E8\u05D5\u05EA"}};

    private LinearLayout page;
    private boolean editing;
    private JSONArray layout;
    private LinearLayout editList;
    private View dragging;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.applyWindow(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 40));
        ScrollView sv = new ScrollView(this);
        sv.addView(page);
        setContentView(sv);
        He.rtl(this);
        layout = load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!editing) draw();
    }

    private JSONArray load() {
        JSONArray a;
        try { a = new JSONArray(CallLogger.prefs(this).getString(KEY, "[]")); } catch (Exception e) { a = new JSONArray(); }
        // panels added in a later version come at the end, off
        java.util.Set<String> have = new java.util.HashSet<>();
        for (int i = 0; i < a.length(); i++) have.add(a.optJSONObject(i).optString("id"));
        boolean first = a.length() == 0;
        for (String[] p : PANELS) if (!have.contains(p[0])) try {
            boolean on = first && !"quick".equals(p[0]);
            a.put(new JSONObject().put("id", p[0]).put("on", on).put("w", "stats".equals(p[0]) || "day".equals(p[0]) || "route".equals(p[0]) ? 2 : 1));
        } catch (Exception ignored) { }
        return a;
    }

    private String[] panel(String id) {
        for (String[] p : PANELS) if (p[0].equals(id)) return p;
        return null;
    }

    // ------------------------------------------------------------------ the board

    private void draw() {
        page.removeAllViews();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = Theme.header(this, "\uD83E\uDDE9 " + T.t("\u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9"));
        top.addView(h, new LinearLayout.LayoutParams(0, -2, 1f));
        Button ed = Theme.secondaryButton(this, "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05D4\u05DC\u05D5\u05D7"));
        ed.setOnClickListener(v -> edit());
        top.addView(ed);
        page.addView(top);
        LinearLayout row = null;
        for (int i = 0; i < layout.length(); i++) {
            JSONObject x = layout.optJSONObject(i);
            if (x == null || !x.optBoolean("on")) continue;
            String[] p = panel(x.optString("id"));
            if (p == null) continue;
            View card = card(p);
            LinearLayout.LayoutParams lp;
            if (x.optInt("w", 1) == 2) {
                row = null;
                lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = Ui.dp(this, 8);
                page.addView(card, lp);
            } else {
                if (row == null || row.getChildCount() >= 2) {
                    row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
                    rp.topMargin = Ui.dp(this, 8);
                    page.addView(row, rp);
                }
                lp = new LinearLayout.LayoutParams(0, -2, 1f);
                if (row.getChildCount() == 1) lp.setMarginStart(Ui.dp(this, 8));
                row.addView(card, lp);
            }
        }
        if (row != null && row.getChildCount() == 1) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
    }

    private LinearLayout card(String[] p) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Theme.cardBg(this));
        c.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 10));
        c.addView(Ui.text(this, p[1] + " " + T.t(p[2]), 15, Theme.CALL_FG, true));
        try { fill(p[0], c); } catch (Exception e) { c.addView(line("\u26A0\uFE0F " + e.getMessage(), null)); }
        return c;
    }

    private TextView line(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 13, Theme.TEXT_PRIMARY, false);
        t.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (l != null) t.setOnClickListener(l);
        return t;
    }

    private TextView more(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s + " \u203A", 13, Theme.CALL_FG, true);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        t.setOnClickListener(l);
        return t;
    }

    private void fill(String id, LinearLayout c) {
        long now = System.currentTimeMillis(), d0 = RouteDay.dayStart(now), d1 = d0 + 86400000L;
        switch (id) {
            case "stats": {
                int open = 0, late = 0, tasks = 0, meets = 0;
                for (TicketDb.Ticket t : TicketDb.get(this).all()) if (t.isOpen()) { open++; if (t.isOverdue()) late++; }
                for (Tasks.Task k : Tasks.all(this)) if (!k.isDone() && k.dueAt > 0 && k.dueAt < d1) tasks++;
                JSONArray ms = MeetingsActivity.Store.all(this);
                for (int i = 0; i < ms.length(); i++) { JSONObject m = ms.optJSONObject(i); if (m != null && !m.optBoolean("deleted") && m.optLong("start") >= d0 && m.optLong("start") < d1) meets++; }
                LinearLayout r = new LinearLayout(this);
                r.addView(num(open, T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), v -> startActivity(new Intent(this, TicketsActivity.class))), new LinearLayout.LayoutParams(0, -2, 1f));
                r.addView(num(late, T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"), v -> startActivity(new Intent(this, TicketsActivity.class))), new LinearLayout.LayoutParams(0, -2, 1f));
                r.addView(num(tasks, T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD"), v -> startActivity(new Intent(this, TasksActivity.class))), new LinearLayout.LayoutParams(0, -2, 1f));
                r.addView(num(meets, T.t("\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD"), v -> startActivity(new Intent(this, DayActivity.class))), new LinearLayout.LayoutParams(0, -2, 1f));
                c.addView(r);
                break;
            }
            case "day": {
                List<Object[]> l = new ArrayList<>();
                JSONArray ms = MeetingsActivity.Store.all(this);
                for (int i = 0; i < ms.length(); i++) {
                    JSONObject m = ms.optJSONObject(i);
                    if (m != null && !m.optBoolean("deleted") && m.optLong("start") >= d0 && m.optLong("start") < d1) l.add(new Object[]{m.optLong("start"), "\uD83D\uDCC5 " + m.optString("title")});
                }
                JSONArray rs = Reminders.all(this);
                for (int i = 0; i < rs.length(); i++) {
                    JSONObject r = rs.optJSONObject(i);
                    if (r == null || r.optBoolean("done") || !Reminders.mine(r)) continue;
                    long w = r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when");
                    if (w >= d0 && w < d1) l.add(new Object[]{w, (r.optJSONArray("items") != null ? "\uD83D\uDCDD " : "\uD83D\uDD14 ") + r.optString("text")});
                }
                java.util.Collections.sort(l, (a, b) -> Long.compare((Long) a[0], (Long) b[0]));
                if (l.isEmpty()) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05D4\u05D9\u05D5\u05DD \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D0\u05D5 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D1\u05E9\u05E2\u05D4 \u05E7\u05D1\u05D5\u05E2\u05D4"), null));
                for (Object[] o : l) c.addView(line(RouteDay.hm((Long) o[0]) + "  " + o[1], v -> startActivity(new Intent(this, DayActivity.class))));
                c.addView(more(T.t("\u05DE\u05E1\u05DA \u05D4\u05D9\u05D5\u05DD"), v -> startActivity(new Intent(this, DayActivity.class))));
                break;
            }
            case "route": {
                JSONArray st = RouteDay.stops(RouteDay.load(this, d0));
                if (st.length() == 0) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD"), null));
                for (int i = 0; i < st.length() && i < 8; i++) {
                    JSONObject x = st.optJSONObject(i);
                    if (x == null) continue;
                    c.addView(line((i + 1) + ". " + (x.optLong("arr") > 0 ? RouteDay.hm(x.optLong("arr")) + "  " : "") + x.optString("title") + (x.optBoolean("done") ? " \u2705" : ""),
                            v -> startActivity(new Intent(this, RouteActivity.class))));
                }
                c.addView(more(T.t("\u05DE\u05E4\u05D4 \u05D5\u05DE\u05E1\u05DC\u05D5\u05DC"), v -> startActivity(new Intent(this, DayActivity.class))));
                break;
            }
            case "tickets": {
                List<TicketDb.Ticket> l = new ArrayList<>();
                for (TicketDb.Ticket t : TicketDb.get(this).all()) if (t.isOpen()) l.add(t);
                java.util.Collections.sort(l, (a, b) -> a.isOverdue() != b.isOverdue() ? (a.isOverdue() ? -1 : 1) : Long.compare(b.updated, a.updated));
                if (l.isEmpty()) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), null));
                for (int i = 0; i < l.size() && i < 6; i++) {
                    final TicketDb.Ticket t = l.get(i);
                    c.addView(line((t.isOverdue() ? "\u26A0\uFE0F " : "") + "#" + t.id + " " + t.title + (t.clientName.isEmpty() ? "" : " \u00B7 " + t.clientName),
                            v -> startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id))));
                }
                c.addView(more(l.size() + " " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"), v -> startActivity(new Intent(this, TicketsActivity.class))));
                break;
            }
            case "tasks": {
                List<Tasks.Task> l = new ArrayList<>();
                for (Tasks.Task k : Tasks.all(this)) if (!k.isDone() && k.dueAt > 0 && k.dueAt < d1) l.add(k);
                java.util.Collections.sort(l, (a, b) -> Long.compare(a.dueAt, b.dueAt));
                if (l.isEmpty()) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD"), null));
                for (int i = 0; i < l.size() && i < 6; i++) {
                    final Tasks.Task k = l.get(i);
                    c.addView(line((k.dueAt < now ? "\u26A0\uFE0F " : "") + RouteDay.hm(k.dueAt) + "  " + k.title,
                            v -> startActivity(new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, k.id))));
                }
                c.addView(more(T.t("\u05DB\u05DC \u05D4\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), v -> startActivity(new Intent(this, TasksActivity.class))));
                break;
            }
            case "rem": {
                List<Object[]> l = new ArrayList<>();
                JSONArray rs = Reminders.all(this);
                for (int i = 0; i < rs.length(); i++) {
                    JSONObject r = rs.optJSONObject(i);
                    if (r == null || r.optBoolean("done") || !Reminders.mine(r)) continue;
                    long w = r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when");
                    if (w > 0 && w < now + 7 * 86400000L) l.add(new Object[]{w, r.optString("text")});
                }
                java.util.Collections.sort(l, (a, b) -> Long.compare((Long) a[0], (Long) b[0]));
                if (l.isEmpty()) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D1\u05E9\u05D1\u05D5\u05E2 \u05D4\u05E7\u05E8\u05D5\u05D1"), null));
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d/M HH:mm", java.util.Locale.ROOT);
                for (int i = 0; i < l.size() && i < 6; i++) c.addView(line(f.format(new java.util.Date((Long) l.get(i)[0])) + "  " + l.get(i)[1], v -> startActivity(new Intent(this, RemindersActivity.class))));
                c.addView(more(T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"), v -> startActivity(new Intent(this, RemindersActivity.class))));
                break;
            }
            case "quick": {
                String[][] qa = {{"\uD83C\uDFAB", "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"}, {"\u2705", "\u05DE\u05E9\u05D9\u05DE\u05D4"}, {"\uD83D\uDCC5", "\u05E4\u05D2\u05D9\u05E9\u05D4"}, {"\uD83D\uDD14", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA"}};
                Class<?>[] to = {TicketActivity.class, TasksActivity.class, MeetingsActivity.class, RemindersActivity.class};
                LinearLayout r = new LinearLayout(this);
                for (int i = 0; i < qa.length; i++) {
                    final Class<?> cl = to[i];
                    Button bt = Theme.secondaryButton(this, qa[i][0] + "\n" + T.t(qa[i][1]));
                    bt.setOnClickListener(v -> startActivity(new Intent(this, cl)));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                    lp.setMarginEnd(Ui.dp(this, 4));
                    r.addView(bt, lp);
                }
                c.addView(r);
                break;
            }
        }
    }

    private View num(int n, String label, View.OnClickListener l) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        TextView t = Ui.text(this, String.valueOf(n), 24, Theme.TEXT_PRIMARY, true);
        t.setGravity(Gravity.CENTER);
        TextView s = Ui.text(this, label, 11, Ui.MUTED, false);
        s.setGravity(Gravity.CENTER);
        b.addView(t);
        b.addView(s);
        b.setOnClickListener(l);
        return b;
    }

    // ------------------------------------------------------------------ editing: on/off, width, drag to reorder

    private void edit() {
        editing = true;
        page.removeAllViews();
        page.addView(Theme.header(this, "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05D4\u05DC\u05D5\u05D7")));
        page.addView(Ui.text(this, T.t("\u05E1\u05DE\u05DF \u05D0\u05D9\u05DC\u05D5 \u05D7\u05DC\u05D5\u05E0\u05D5\u05EA \u05D9\u05D5\u05E4\u05D9\u05E2\u05D5, \u05D1\u05D7\u05E8 \u05E8\u05D5\u05D7\u05D1 (\u05D7\u05E6\u05D9 / \u05DE\u05DC\u05D0), \u05D5\u05D2\u05E8\u05D5\u05E8 \u05D1\u05E2\u05D6\u05E8\u05EA \u2261 \u05DB\u05D3\u05D9 \u05DC\u05E1\u05D3\u05E8."), 13, Ui.MUTED, false));
        editList = new LinearLayout(this);
        editList.setOrientation(LinearLayout.VERTICAL);
        editList.setOnDragListener(this::onDrag);
        for (int i = 0; i < layout.length(); i++) {
            JSONObject x = layout.optJSONObject(i);
            String[] p = x == null ? null : panel(x.optString("id"));
            if (p != null) editList.addView(editRow(x, p));
        }
        page.addView(editList);
        Button done = Theme.primaryButton(this, "\u2714\uFE0F " + T.t("\u05E9\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D9\u05E1\u05D4"));
        done.setOnClickListener(v -> {
            JSONArray out = new JSONArray();
            for (int i = 0; i < editList.getChildCount(); i++) out.put(editList.getChildAt(i).getTag());
            layout = out;
            CallLogger.prefs(this).edit().putString(KEY, out.toString()).apply();
            editing = false;
            draw();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 12);
        page.addView(done, lp);
    }

    private View editRow(final JSONObject x, String[] p) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Theme.cardBg(this));
        r.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        r.setTag(x);
        TextView handle = Ui.text(this, "\u2261", 26, Ui.MUTED, true);
        handle.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 10), 0);
        handle.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                dragging = r;
                r.startDragAndDrop(ClipData.newPlainText("panel", x.optString("id")), new View.DragShadowBuilder(r), r, 0);
                r.setAlpha(0.3f);
                return true;
            }
            return false;
        });
        r.addView(handle);
        CheckBox cb = new CheckBox(this);
        cb.setChecked(x.optBoolean("on"));
        cb.setText(p[1] + " " + T.t(p[2]));
        cb.setTextColor(Theme.TEXT_PRIMARY);
        cb.setOnCheckedChangeListener((v, on) -> { try { x.put("on", on); } catch (Exception ignored) { } });
        r.addView(cb, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView w = Ui.text(this, "", 13, Theme.CALL_FG, true);
        w.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        Runnable lbl = () -> w.setText(x.optInt("w", 1) == 2 ? T.t("\u25AD \u05E8\u05D5\u05D7\u05D1 \u05DE\u05DC\u05D0") : T.t("\u25E7 \u05D7\u05E6\u05D9"));
        lbl.run();
        w.setOnClickListener(v -> { try { x.put("w", x.optInt("w", 1) == 2 ? 1 : 2); } catch (Exception ignored) { } lbl.run(); });
        r.addView(w);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 6);
        r.setLayoutParams(lp);
        return r;
    }

    private boolean onDrag(View target, DragEvent e) {
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_LOCATION: {
                if (dragging == null) return true;
                float y = e.getY();
                int to = editList.getChildCount() - 1;
                for (int i = 0; i < editList.getChildCount(); i++) {
                    View ch = editList.getChildAt(i);
                    if (y < ch.getTop() + ch.getHeight() / 2f) { to = i; break; }
                }
                int from = editList.indexOfChild(dragging);
                if (from >= 0 && to != from) {
                    editList.removeView(dragging);
                    editList.addView(dragging, Math.min(to, editList.getChildCount()));
                }
                return true;
            }
            case DragEvent.ACTION_DROP:
            case DragEvent.ACTION_DRAG_ENDED:
                if (dragging != null) { dragging.setAlpha(1f); dragging = null; }
                return true;
            default:
                return true;
        }
    }

    @Override
    public void onBackPressed() {
        if (editing) { editing = false; layout = load(); draw(); return; }
        super.onBackPressed();
    }
}
