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
    /** Board 1 \u2013 "my board"; boards 2 and 3 \u2013 extra personal boards, each with its own panels / widths / design / order (start empty). */
    private int board = 1;
    private String KEY = "dash_layout";

    static String boardName(int b) { return b <= 1 ? T.t("\u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9") : T.t("\u05DC\u05D5\u05D7 \u05D0\u05D9\u05E9\u05D9") + " " + b; }
    private static final String[][] PANELS = {
            {"stats", "\uD83D\uDCCA", "\u05DE\u05E1\u05E4\u05E8\u05D9\u05DD \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD"},
            {"day", "\uD83D\uDD52", "\u05E6\u05D9\u05E8 \u05D4\u05D6\u05DE\u05DF \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD"},
            {"route", "\uD83D\uDDFA\uFE0F", "\u05D4\u05DE\u05E1\u05DC\u05D5\u05DC \u05D5\u05D4\u05DC\u05D5\"\u05D6"},
            {"routemap", "\uD83D\uDDFA\uFE0F", "\u05DE\u05E4\u05EA \u05D4\u05DE\u05E1\u05DC\u05D5\u05DC"},
            {"tickets", "\uD83C\uDFAB", "\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"},
            {"tasks", "\u2705", "\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD"},
            {"rem", "\uD83D\uDD14", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05E7\u05E8\u05D5\u05D1\u05D5\u05EA"},
            {"quick", "\u26A1", "\u05E4\u05E2\u05D5\u05DC\u05D5\u05EA \u05DE\u05D4\u05D9\u05E8\u05D5\u05EA"},
            {"bar", "\uD83E\uDDF0", "\u05E1\u05E8\u05D2\u05DC \u05E7\u05D9\u05E6\u05D5\u05E8\u05D9\u05DD (\u05DE\u05EA\u05E7\u05E4\u05DC)"},
            {"next", "\uD83D\uDE97", "\u05D4\u05EA\u05D7\u05E0\u05D4 \u05D4\u05D1\u05D0\u05D4"},
            {"week", "\uD83D\uDCC6", "\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05E9\u05D1\u05D5\u05E2"},
            {"quotes", "\uD83D\uDCB0", "\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DE\u05DE\u05EA\u05D9\u05E0\u05D5\u05EA"},
            {"projects", "\uD83D\uDCD0", "\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD \u05E4\u05E2\u05D9\u05DC\u05D9\u05DD"},
            {"closed", "\uD83C\uDFC1", "\u05E0\u05E1\u05D2\u05E8\u05D5 \u05D4\u05D9\u05D5\u05DD"},
            {"loans", "\uD83D\uDCE6", "\u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4"},
            {"lists", "\uD83D\uDCDD", "\u05E8\u05E9\u05D9\u05DE\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"},
            {"note", "\uD83D\uDDD2\uFE0F", "\u05E4\u05EA\u05E7 \u05D0\u05D9\u05E9\u05D9"}};

    /** Shortcuts for the folding bar: id, icon, label. */
    private static final String[][] SHORTS = {
            {"search", "\uD83D\uDD0E", "\u05D7\u05D9\u05E4\u05D5\u05E9"}, {"tnew", "\uD83C\uDFAB", "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"}, {"tickets", "\uD83D\uDCCB", "\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"}, {"knew", "\u2705", "\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"},
            {"meet", "\uD83D\uDCC5", "\u05D9\u05D5\u05DE\u05DF"}, {"rem", "\uD83D\uDD14", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"}, {"day", "\uD83D\uDD52", "\u05DE\u05E1\u05DA \u05D4\u05D9\u05D5\u05DD"},
            {"route", "\uD83D\uDDFA\uFE0F", "\u05DE\u05E1\u05DC\u05D5\u05DC"}, {"routemap", "\uD83D\uDDFA\uFE0F", "\u05DE\u05E4\u05EA \u05DE\u05E1\u05DC\u05D5\u05DC"}, {"monitor", "\uD83D\uDEF0\uFE0F", "\u05E0\u05D9\u05D8\u05D5\u05E8"}, {"qnew", "\uD83D\uDCB0", "\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8"}, {"qcheck", "\uD83D\uDD0D", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05D4"},
            {"proj", "\uD83D\uDCD0", "\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD"}, {"calls", "\uD83C\uDF99\uFE0F", "\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA"}, {"loans", "\uD83D\uDCE6", "\u05D4\u05E9\u05D0\u05DC\u05D5\u05EA"},
            {"catalog", "\uD83C\uDFF7\uFE0F", "\u05E7\u05D8\u05DC\u05D5\u05D2"}, {"providers", "\uD83D\uDC77", "\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA"}, {"stats", "\uD83D\uDCCA", "\u05E1\u05D8\u05D8\u05D9\u05E1\u05D8\u05D9\u05E7\u05D4"},
            {"map", "\uD83D\uDCCD", "\u05DE\u05E4\u05EA \u05E6\u05D5\u05D5\u05EA"}, {"guide", "\uD83D\uDCD8", "\u05DE\u05D3\u05E8\u05D9\u05DA"}, {"dash1", "\uD83E\uDDE9", "\u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9"}, {"dash2", "\uD83E\uDDE9", "\u05DC\u05D5\u05D7 \u05D0\u05D9\u05E9\u05D9 2"}, {"dash3", "\uD83E\uDDE9", "\u05DC\u05D5\u05D7 \u05D0\u05D9\u05E9\u05D9 3"}, {"main", "\u2630", "\u05DB\u05DC \u05D4\u05DE\u05E1\u05DB\u05D9\u05DD"}};

    private void go(String id) {
        Class<?> c = null;
        Intent extra = null;
        switch (id) {
            case "tnew": c = TicketActivity.class; break;
            case "tickets": c = TicketsActivity.class; break;
            case "knew": c = TasksActivity.class; break;
            case "meet": c = MeetingsActivity.class; break;
            case "rem": c = RemindersActivity.class; break;
            case "day": c = DayActivity.class; break;
            case "route": c = RouteActivity.class; break;
            case "qnew": c = QuoteActivity.class; break;
            case "qcheck": c = QuoteCheckActivity.class; break;
            case "search": c = SearchActivity.class; break;
            case "proj": c = ProjectsActivity.class; break;
            case "calls": c = CallRecsActivity.class; break;
            case "loans": c = LoansActivity.class; break;
            case "catalog": c = CatalogActivity.class; break;
            case "providers": c = ProvidersActivity.class; break;
            case "stats": c = StatsActivity.class; break;
            case "map": c = TeamMapActivity.class; break;
            case "guide": c = GuideActivity.class; break;
            case "routemap": extra = new Intent(this, RouteActivity.class).putExtra("map", true); break;
            case "monitor": c = MonitorActivity.class; break;
            case "dash1": case "dash2": case "dash3": extra = new Intent(this, DashActivity.class).putExtra("board", id.charAt(4) - '0'); break;
            case "main": c = MainActivity.class; extra = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT); break;
        }
        if (extra != null) startActivity(extra);
        else if (c != null) startActivity(new Intent(this, c));
    }

    /** Screens that can open when the app starts. */
    static final String[][] STARTS = {{"today", "\u05D4\u05D9\u05D5\u05DD \u05E9\u05DC\u05D9 \u2013 \u05DE\u05E1\u05DA \u05E4\u05E9\u05D5\u05D8 (\u05D1\u05E8\u05D9\u05E8\u05EA \u05D4\u05DE\u05D7\u05D3\u05DC)"}, {"home", "\u05DE\u05E1\u05DA \u05D4\u05D1\u05D9\u05EA \u2013 \u05E9\u05D8\u05D7"}, {"hub", "\u05DE\u05E8\u05DB\u05D6"}, {"main", "\u05D4\u05DE\u05E1\u05DA \u05D4\u05E8\u05D0\u05E9\u05D9"}, {"dash", "\u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9"},
            {"day", "\u05DE\u05E1\u05DA \u05D4\u05D9\u05D5\u05DD"}, {"route", "\u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD"}, {"tickets", "\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"}, {"tasks", "\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"}, {"meet", "\u05D9\u05D5\u05DE\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"}};

    /** The chosen start screen; whoever never chose gets "my day" (the hub's switch turned off: the main screen). */
    static String startKey(android.content.Context c) {
        return CallLogger.prefs(c).getString("start_screen", CallLogger.prefs(c).getBoolean("hub_home", true) ? "today" : "main");
    }

    static Class<?> startClass(android.content.Context c) {
        String s = startKey(c);
        switch (s) {
            case "today": return MyDayActivity.class;
            case "home": return HomeActivity.class;
            case "hub": return HubActivity.class;
            case "dash": return DashActivity.class;
            case "day": return DayActivity.class;
            case "route": return RouteActivity.class;
            case "tickets": return TicketsActivity.class;
            case "tasks": return TasksActivity.class;
            case "meet": return MeetingsActivity.class;
            default: return null;
        }
    }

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
        board = Math.max(1, Math.min(3, getIntent().getIntExtra("board", 1)));
        KEY = board == 1 ? "dash_layout" : "dash_layout_" + board;
        layout = load();
    }

    /** The live map views of the "map" panel (Google lite maps): their lifecycle follows the screen. */
    private final List<com.google.android.gms.maps.MapView> maps = new ArrayList<>();

    private void dropMaps() { for (com.google.android.gms.maps.MapView m : maps) try { m.onPause(); m.onDestroy(); } catch (Exception ignored) { Err.log(ignored); } maps.clear(); }

    @Override protected void onPause() { for (com.google.android.gms.maps.MapView m : maps) try { m.onPause(); } catch (Exception ignored) { Err.log(ignored); } super.onPause(); }
    @Override protected void onDestroy() { dropMaps(); super.onDestroy(); }
    @Override public void onLowMemory() { super.onLowMemory(); for (com.google.android.gms.maps.MapView m : maps) try { m.onLowMemory(); } catch (Exception ignored) { Err.log(ignored); } }

    @Override
    protected void onResume() {
        super.onResume();
        for (com.google.android.gms.maps.MapView m : maps) try { m.onResume(); } catch (Exception ignored) { Err.log(ignored); }
        if (getIntent().getBooleanExtra("edit", false) && !editing) { getIntent().removeExtra("edit"); edit(); return; }
        if (!editing) draw();
    }

    /** Management: which screen opens first. */
    static void chooseStart(final android.app.Activity a, final Runnable after) {
        String cur = startKey(a);
        String[] names = new String[STARTS.length];
        int sel = 0;
        for (int i = 0; i < STARTS.length; i++) { names[i] = T.t(STARTS[i][1]); if (STARTS[i][0].equals(cur)) sel = i; }
        new android.app.AlertDialog.Builder(a).setTitle("\uD83C\uDFE0 \u05DE\u05E1\u05DA \u05D4\u05E4\u05EA\u05D9\u05D7\u05D4")
                .setSingleChoiceItems(names, sel, (d, w) -> {
                    CallLogger.prefs(a).edit().putString("start_screen", STARTS[w][0]).commit();
                    d.dismiss();
                    if (after != null) after.run();
                    // open the chosen screen now: reopening the app from the launcher only brings back the screen that
                    // was already open, so without this the choice looked as if it was not taken
                    Class<?> cl = startClass(a);
                    if (cl != null && cl != a.getClass()) {
                        a.startActivity(new android.content.Intent(a, cl));
                        android.widget.Toast.makeText(a, "\uD83C\uDFE0 " + startName(a) + T.t(" \u2013 \u05DE\u05E2\u05DB\u05E9\u05D9\u05D5 \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E0\u05E4\u05EA\u05D7\u05EA \u05D1\u05D5"), android.widget.Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    static String startName(android.content.Context c) {
        String cur = startKey(c);
        for (String[] x : STARTS) if (x[0].equals(cur)) return T.t(x[1]);
        return "";
    }

    private JSONArray load() {
        JSONArray a;
        try { a = new JSONArray(CallLogger.prefs(this).getString(KEY, "[]")); } catch (Exception e) { a = new JSONArray(); }
        // panels added in a later version come at the end, off
        java.util.Set<String> have = new java.util.HashSet<>();
        for (int i = 0; i < a.length(); i++) have.add(a.optJSONObject(i).optString("id"));
        boolean first = a.length() == 0 && board == 1;   // boards 2 / 3 start empty \u2013 you choose the panels
        for (String[] p : PANELS) if (!have.contains(p[0])) try {
            boolean on = first && !"quick".equals(p[0]);
            a.put(new JSONObject().put("id", p[0]).put("on", on).put("w", "stats".equals(p[0]) || "day".equals(p[0]) || "route".equals(p[0]) ? 2 : 1));
        } catch (Exception ignored) { Err.log(ignored); }
        return a;
    }

    private String[] panel(String id) {
        if (!"stats".equals(id) && !ok(id)) return null;   // (the "stats" panel is today's numbers, not the reports) \uD83E\uDDFE its module is not in the plan / closed for this user
        for (String[] p : PANELS) if (p[0].equals(id)) return p;
        return null;
    }

    /** \uD83E\uDDFE A panel / shortcut is offered only when its module is in the organisation's plan and open for this user. */
    private boolean ok(String id) {
        String m;
        switch (id) {
            case "tnew": case "tickets": m = Modules.TICKETS; break;
            case "knew": case "tasks": m = Modules.TASKS; break;
            case "meet": case "week": m = Modules.CALENDAR; break;
            case "rem": m = Modules.REMINDERS; break;
            case "lists": m = Modules.LISTS; break;
            case "qnew": case "quotes": m = Modules.QUOTES; break;
            case "qcheck": m = Modules.QCHECK; break;
            case "catalog": m = Modules.CATALOG; break;
            case "route": case "routemap": m = Modules.ROUTE; break;
            case "proj": case "projects": m = Modules.PROJECTS; break;
            case "loans": m = Modules.LOANS; break;
            case "stats": case "map": m = Modules.REPORTS; break;
            case "calls": m = Modules.TRANSCRIBE; break;
            case "monitor": m = Modules.MONITOR; break;
            default: return true;
        }
        return Modules.on(this, m);
    }

    // ------------------------------------------------------------------ the board

    private void draw() {
        dropMaps();
        page.removeAllViews();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = Theme.header(this, "\uD83E\uDDE9 " + boardName(board));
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
            View card = card(p, x);
            LinearLayout.LayoutParams lp;
            int perRow = x.optInt("w", 1) == 3 ? 3 : 2;
            if (x.optInt("w", 1) == 2) {
                row = null;
                lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = Ui.dp(this, 8);
                page.addView(card, lp);
            } else {
                if (row == null || row.getChildCount() >= (int) row.getTag()) {
                    row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setTag(perRow);
                    LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
                    rp.topMargin = Ui.dp(this, 8);
                    page.addView(row, rp);
                }
                lp = new LinearLayout.LayoutParams(0, -2, 1f);
                if (row.getChildCount() >= 1) lp.setMarginStart(Ui.dp(this, 8));
                row.addView(card, lp);
            }
        }
        if (row != null) while (row.getChildCount() < (int) row.getTag()) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
    }

    private static final int[] COLORS = {0, 0xFF3DDC97, 0xFF6EA8FE, 0xFFF5B841, 0xFFFF6B6B, 0xFFB388FF, 0xFF4DD0E1};
    private JSONObject cur;   // the panel being filled (its settings)

    private int maxItems() { int n = cur == null ? 6 : cur.optInt("n", 6); return n <= 0 ? 6 : n; }

    private LinearLayout card(final String[] p, final JSONObject x) {
        cur = x;
        final LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int col = COLORS[Math.max(0, Math.min(COLORS.length - 1, x.optInt("c", 0)))];
        android.graphics.drawable.GradientDrawable bg = Theme.cardBg(this);
        if (col != 0) bg.setStroke(Ui.dp(this, 2), col);
        c.setBackground(bg);
        c.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 10));
        final boolean folded = x.optBoolean("fold");
        String name = x.optString("t").isEmpty() ? T.t(p[2]) : x.optString("t");
        TextView head = Ui.text(this, (folded ? "\u25B8 " : "\u25BE ") + p[1] + " " + name, x.optBoolean("big") ? 18 : 15, col != 0 ? col : Theme.CALL_FG, true);
        head.setOnClickListener(v -> { try { x.put("fold", !folded); } catch (Exception ignored) { Err.log(ignored); } saveLayout(); draw(); });   // fold / unfold
        c.addView(head);
        if (!folded) try { fill(p[0], c); } catch (Exception e) { c.addView(line("\u26A0\uFE0F " + e.getMessage(), null)); }
        return c;
    }

    private void saveLayout() { CallLogger.prefs(this).edit().putString(KEY, layout.toString()).apply(); }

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
                for (int i = 0; i < st.length() && i < maxItems() + 2; i++) {
                    JSONObject x = st.optJSONObject(i);
                    if (x == null) continue;
                    c.addView(line((i + 1) + ". " + (x.optLong("arr") > 0 ? RouteDay.hm(x.optLong("arr")) + "  " : "") + x.optString("title") + (x.optBoolean("done") ? " \u2705" : ""),
                            v -> startActivity(new Intent(this, RouteActivity.class))));
                }
                c.addView(more(T.t("\u05DE\u05E4\u05D4 \u05D5\u05DE\u05E1\u05DC\u05D5\u05DC"), v -> startActivity(new Intent(this, DayActivity.class))));
                break;
            }
            case "routemap": {
                // today's stops on a small map (Google lite map, free on the phone); a tap \u2013 the full-screen map
                JSONArray st = RouteDay.stops(RouteDay.load(this, d0));
                final JSONObject rr = RouteDay.load(this, d0);
                final List<double[]> pl = new ArrayList<>();
                final List<Object[]> pins = new ArrayList<>();
                if (rr.optDouble("slat", 0) != 0 || rr.optDouble("slng", 0) != 0) { pl.add(new double[]{rr.optDouble("slat"), rr.optDouble("slng")}); pins.add(new Object[]{pl.get(0), "\uD83D\uDEA9", 0xFF546E7A}); }
                boolean nextSet = false;
                int noLoc = 0;
                for (int i = 0; i < st.length(); i++) {
                    JSONObject x = st.optJSONObject(i);
                    if (x == null) continue;
                    boolean done = x.optBoolean("done");
                    int col = done ? 0xFF9E9E9E : !nextSet ? 0xFF1E88E5 : 0xFF3949AB;
                    if (!done) nextSet = true;
                    if (x.optDouble("lat", 0) == 0 && x.optDouble("lng", 0) == 0) { noLoc++; continue; }
                    double[] q = {x.optDouble("lat"), x.optDouble("lng")};
                    pl.add(q);
                    pins.add(new Object[]{q, String.valueOf(i + 1), col});
                }
                final View.OnClickListener open = v -> startActivity(new Intent(this, RouteActivity.class).putExtra("map", true));
                c.addView(line(st.length() + T.t(" \u05EA\u05D7\u05E0\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD") + (noLoc > 0 ? "  \u00B7  \u26A0\uFE0F " + noLoc + T.t(" \u05DC\u05DC\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD") : ""), open));
                int h = Ui.dp(this, cur != null && cur.optBoolean("big") ? 340 : 220);
                if (PlacePickerActivity.googleOk(this)) {
                    final com.google.android.gms.maps.MapView mv = new com.google.android.gms.maps.MapView(this,
                            new com.google.android.gms.maps.GoogleMapOptions().liteMode(true).mapToolbarEnabled(false));
                    mv.onCreate(null);
                    mv.onResume();
                    maps.add(mv);
                    c.addView(mv, new LinearLayout.LayoutParams(-1, h));
                    final List<double[]> road = RouteActivity.cachedRoad(this, pl);
                    mv.getMapAsync(m -> {
                        m.setOnMapClickListener(ll -> open.onClick(mv));
                        m.setOnMarkerClickListener(mk -> { open.onClick(mv); return true; });
                        com.google.android.gms.maps.model.LatLngBounds.Builder b = new com.google.android.gms.maps.model.LatLngBounds.Builder();
                        for (Object[] o : pins) {
                            double[] q = (double[]) o[0];
                            float[] ay = new float[1];
                            com.google.android.gms.maps.model.BitmapDescriptor ic = RouteActivity.pin(this, (String) o[1], "", (Integer) o[2], ay);
                            com.google.android.gms.maps.model.LatLng ll = new com.google.android.gms.maps.model.LatLng(q[0], q[1]);
                            m.addMarker(new com.google.android.gms.maps.model.MarkerOptions().position(ll).anchor(0.5f, ay[0]).icon(ic));
                            b.include(ll);
                        }
                        List<com.google.android.gms.maps.model.LatLng> ln = new ArrayList<>();
                        for (double[] q : road != null ? road : pl) ln.add(new com.google.android.gms.maps.model.LatLng(q[0], q[1]));
                        if (ln.size() > 1) m.addPolyline(new com.google.android.gms.maps.model.PolylineOptions().addAll(ln)
                                .color(road != null ? 0xFF2196F3 : 0x661E88E5).width(Ui.dp(this, road != null ? 5 : 3)));
                        final boolean any = !pins.isEmpty();
                        final com.google.android.gms.maps.model.LatLngBounds bb = any ? b.build() : null;
                        mv.post(() -> {
                            try {
                                if (!any) m.moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(new com.google.android.gms.maps.model.LatLng(32.25, 34.95), 8f));
                                else if (pins.size() == 1) m.moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(bb.getCenter(), 14f));
                                else m.moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngBounds(bb, Ui.dp(this, 36)));
                            } catch (Exception ignored) { Err.log(ignored); }
                        });
                    });
                } else {
                    // without Google: the same small map on OpenStreetMap
                    android.webkit.WebView w = new android.webkit.WebView(this);
                    w.getSettings().setJavaScriptEnabled(true);
                    JSONArray pj = new JSONArray();
                    try { for (Object[] o : pins) { double[] q = (double[]) o[0]; pj.put(new JSONArray().put(q[0]).put(q[1]).put(o[1]).put(String.format("#%06X", 0xFFFFFF & (Integer) o[2]))); } } catch (Exception ignored) { Err.log(ignored); }
                    String pg = "<!DOCTYPE html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                            + "<link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'><script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script>"
                            + "<style>html,body,#m{height:100%;margin:0}.p{color:#fff;border:2px solid #fff;border-radius:50%;width:26px;height:26px;line-height:26px;text-align:center;font:bold 13px sans-serif;box-shadow:0 1px 4px #0009}</style></head>"
                            + "<body><div id='m'></div><script>var p=" + pj + ";var map=L.map('m',{zoomControl:false,dragging:false,touchZoom:false,doubleClickZoom:false,scrollWheelZoom:false,attributionControl:false}).setView([32.25,34.95],8);"
                            + "L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19}).addTo(map);var b=[];"
                            + "p.forEach(function(q){L.marker([q[0],q[1]],{icon:L.divIcon({className:'',html:\"<div class='p' style='background:\"+q[3]+\"'>\"+q[2]+\"</div>\",iconSize:[26,26],iconAnchor:[13,13]})}).addTo(map);b.push([q[0],q[1]]);});"
                            + "if(b.length>1){L.polyline(b,{color:'#1E88E5',weight:3,opacity:.5}).addTo(map);map.fitBounds(b,{padding:[30,30]});}else if(b.length)map.setView(b[0],14);"
                            + "</script></body></html>";
                    w.loadDataWithBaseURL("https://rondorit.github.io/contacts/", pg, "text/html", "utf-8", null);
                    android.widget.FrameLayout fr = new android.widget.FrameLayout(this);
                    fr.addView(w, new android.widget.FrameLayout.LayoutParams(-1, -1));
                    View cover = new View(this);   // a tap anywhere opens the full map
                    cover.setOnClickListener(open);
                    fr.addView(cover, new android.widget.FrameLayout.LayoutParams(-1, -1));
                    c.addView(fr, new LinearLayout.LayoutParams(-1, h));
                }
                c.addView(more(T.t("\u05DE\u05E4\u05D4 \u05D1\u05DE\u05E1\u05DA \u05DE\u05DC\u05D0"), open));
                break;
            }
            case "tickets": {
                List<TicketDb.Ticket> l = new ArrayList<>();
                for (TicketDb.Ticket t : TicketDb.get(this).all()) if (t.isOpen()) l.add(t);
                java.util.Collections.sort(l, (a, b) -> a.isOverdue() != b.isOverdue() ? (a.isOverdue() ? -1 : 1) : Long.compare(b.updated, a.updated));
                if (l.isEmpty()) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), null));
                for (int i = 0; i < l.size() && i < maxItems(); i++) {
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
                for (int i = 0; i < l.size() && i < maxItems(); i++) {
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
                for (int i = 0; i < l.size() && i < maxItems(); i++) c.addView(line(f.format(new java.util.Date((Long) l.get(i)[0])) + "  " + l.get(i)[1], v -> startActivity(new Intent(this, RemindersActivity.class))));
                c.addView(more(T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"), v -> startActivity(new Intent(this, RemindersActivity.class))));
                break;
            }
            case "bar": {
                java.util.Set<String> on = new java.util.HashSet<>();
                JSONArray sel = cur == null ? null : cur.optJSONArray("s");
                if (sel == null) for (String id2 : new String[]{"tnew", "knew", "meet", "rem", "day", "route", "qnew", "calls"}) on.add(id2);
                else for (int i = 0; i < sel.length(); i++) on.add(sel.optString(i));
                android.widget.GridLayout g = new android.widget.GridLayout(this);
                g.setColumnCount(cur != null && cur.optInt("w", 1) == 2 ? 4 : 2);
                for (final String[] sh : SHORTS) {
                    if (!on.contains(sh[0]) || !ok(sh[0])) continue;
                    TextView b = Ui.text(this, sh[1] + "\n" + T.t(sh[2]), 12, Theme.TEXT_PRIMARY, true);
                    b.setGravity(Gravity.CENTER);
                    b.setBackground(Theme.shape(Theme.SURFACE_RAISED, 10, this));
                    b.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
                    b.setOnClickListener(v -> go(sh[0]));
                    android.widget.GridLayout.LayoutParams gp = new android.widget.GridLayout.LayoutParams(android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED), android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f));
                    gp.width = 0;
                    gp.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
                    g.addView(b, gp);
                }
                c.addView(g, new LinearLayout.LayoutParams(-1, -2));
                c.addView(more(T.t("\u05D1\u05D7\u05E8 \u05E7\u05D9\u05E6\u05D5\u05E8\u05D9\u05DD"), v -> pickShorts(cur)));
                break;
            }
            case "next": {
                JSONArray st = RouteDay.stops(RouteDay.load(this, d0));
                JSONObject nx = null;
                for (int i = 0; i < st.length(); i++) { JSONObject x = st.optJSONObject(i); if (x != null && !x.optBoolean("done")) { nx = x; break; } }
                if (nx == null) { c.addView(line(T.t("\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D4 \u05D4\u05D1\u05D0\u05D4 \u05D4\u05D9\u05D5\u05DD"), null)); break; }
                final JSONObject fx = nx;
                c.addView(line((nx.optLong("arr") > 0 ? RouteDay.hm(nx.optLong("arr")) + "  " : "") + nx.optString("title"), null));
                if (!nx.optString("addr").isEmpty()) c.addView(line("\uD83D\uDCCD " + nx.optString("addr"), null));
                c.addView(more("\uD83E\uDDED " + T.t("\u05E0\u05D5\u05D5\u05D8"), v -> {
                    double la = fx.optDouble("lat", 0), lo = fx.optDouble("lng", 0);
                    Nav.choose(this, la != 0 || lo != 0 ? la + "," + lo : fx.optString("addr"));
                }));
                break;
            }
            case "week": {
                List<Object[]> l = new ArrayList<>();
                JSONArray ms = MeetingsActivity.Store.all(this);
                for (int i = 0; i < ms.length(); i++) {
                    JSONObject m = ms.optJSONObject(i);
                    if (m != null && !m.optBoolean("deleted") && m.optLong("end") >= now && m.optLong("start") < d0 + 7 * 86400000L) l.add(new Object[]{m.optLong("start"), m.optString("title"), m.optString("id")});
                }
                java.util.Collections.sort(l, (a, b) -> Long.compare((Long) a[0], (Long) b[0]));
                if (l.isEmpty()) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05E9\u05D1\u05D5\u05E2"), null));
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d/M HH:mm", java.util.Locale.getDefault());
                for (int i = 0; i < l.size() && i < maxItems(); i++) {
                    final String mid = (String) l.get(i)[2];
                    c.addView(line(f.format(new java.util.Date((Long) l.get(i)[0])) + "  " + l.get(i)[1], v -> startActivity(new Intent(this, MeetingsActivity.class).putExtra("show", mid))));
                }
                c.addView(more(T.t("\u05D9\u05D5\u05DE\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"), v -> startActivity(new Intent(this, MeetingsActivity.class))));
                break;
            }
            case "quotes": {
                List<QuoteDb.Quote> l = new ArrayList<>();
                for (QuoteDb.Quote x : QuoteDb.get(this).all()) if ("Sent".equals(x.status) || "Draft".equals(x.status)) l.add(x);
                java.util.Collections.sort(l, (a, b) -> Long.compare(b.updated, a.updated));
                if (l.isEmpty()) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05DE\u05EA\u05D9\u05E0\u05D5\u05EA"), null));
                for (int i = 0; i < l.size() && i < maxItems(); i++) {
                    final QuoteDb.Quote x = l.get(i);
                    c.addView(line(("Sent".equals(x.status) ? "\uD83D\uDCE8 " : "\u270F\uFE0F ") + x.title + (x.clientName.isEmpty() ? "" : " \u00B7 " + x.clientName)
                            + " \u00B7 \u20AA" + Math.round(x.total()), v -> startActivity(new Intent(this, QuoteActivity.class).putExtra(QuoteActivity.EXTRA_QUOTE, x.id))));
                }
                c.addView(more(T.t("\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8"), v -> startActivity(new Intent(this, QuotesActivity.class))));
                break;
            }
            case "projects": {
                JSONArray ps = ProjectsActivity.Store.all(this);
                int n = 0;
                for (int i = 0; i < ps.length() && n < maxItems(); i++) {
                    JSONObject pj = ps.optJSONObject(i);
                    if (pj == null || pj.optBoolean("deleted") || !"active".equals(pj.optString("status", "active"))) continue;
                    n++;
                    c.addView(line("\uD83D\uDCD0 " + pj.optString("name") + (pj.optString("client").isEmpty() ? "" : " \u00B7 " + pj.optString("client")), v -> startActivity(new Intent(this, ProjectsActivity.class))));
                }
                if (n == 0) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD \u05E4\u05E2\u05D9\u05DC\u05D9\u05DD"), null));
                c.addView(more(T.t("\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD"), v -> startActivity(new Intent(this, ProjectsActivity.class))));
                break;
            }
            case "closed": {
                int n = 0;
                for (TicketDb.Ticket t : TicketDb.get(this).all()) {
                    if (t.isOpen() || t.updated < d0 || n >= maxItems()) continue;
                    n++;
                    final long tid = t.id;
                    c.addView(line("\u2714\uFE0F #" + t.id + " " + t.title, v -> startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, tid))));
                }
                if (n == 0) c.addView(line(T.t("\u05DC\u05D0 \u05E0\u05E1\u05D2\u05E8\u05D5 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD"), null));
                break;
            }
            case "loans": {
                int n = 0;
                for (Loans.Loan l : Loans.all(this)) {
                    if (!l.isOut() || n >= maxItems()) continue;
                    n++;
                    c.addView(line(l.icon() + " " + l.item + " \u2192 " + l.borrower + (l.dueAt > 0 && l.dueAt < now ? " \u26A0\uFE0F" : ""), v -> startActivity(new Intent(this, LoansActivity.class))));
                }
                if (n == 0) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4"), null));
                break;
            }
            case "lists": {
                JSONArray rs = Reminders.all(this);
                int n = 0;
                for (int i = 0; i < rs.length() && n < maxItems(); i++) {
                    JSONObject r = rs.optJSONObject(i);
                    JSONArray it = r == null ? null : r.optJSONArray("items");
                    if (it == null || r.optBoolean("done") || !Reminders.mine(r)) continue;
                    int open = 0;
                    StringBuilder first = new StringBuilder();
                    for (int j = 0; j < it.length(); j++) { JSONObject y = it.optJSONObject(j); if (y != null && !y.optBoolean("d")) { open++; if (first.length() < 40) first.append(first.length() > 0 ? ", " : "").append(y.optString("t")); } }
                    if (open == 0) continue;
                    n++;
                    c.addView(line("\uD83D\uDCDD " + r.optString("text") + " (" + open + "): " + first, v -> startActivity(new Intent(this, RemindersActivity.class))));
                }
                if (n == 0) c.addView(line(T.t("\u05D0\u05D9\u05DF \u05E8\u05E9\u05D9\u05DE\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), null));
                break;
            }
            case "note": {
                final android.widget.EditText ed = new android.widget.EditText(this);
                ed.setText(CallLogger.prefs(this).getString("dash_note", ""));
                ed.setHint(T.t("\u05DB\u05EA\u05D5\u05D1 \u05DB\u05D0\u05DF \u05DE\u05E9\u05D4\u05D5 \u05DC\u05D6\u05DB\u05D5\u05E8\u2026"));
                ed.setTextColor(Theme.TEXT_PRIMARY);
                ed.setMinLines(3);
                ed.setGravity(Gravity.TOP | Gravity.START);
                ed.addTextChangedListener(new android.text.TextWatcher() {
                    public void beforeTextChanged(CharSequence a, int b, int c2, int d) { }
                    public void onTextChanged(CharSequence a, int b, int c2, int d) { }
                    public void afterTextChanged(android.text.Editable a) { CallLogger.prefs(DashActivity.this).edit().putString("dash_note", a.toString()).apply(); }
                });
                c.addView(ed, new LinearLayout.LayoutParams(-1, -2));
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

    private void pickShorts(final JSONObject x) {
        if (x == null) return;
        JSONArray sel = x.optJSONArray("s");
        final boolean[] on = new boolean[SHORTS.length];
        String[] names = new String[SHORTS.length];
        for (int i = 0; i < SHORTS.length; i++) {
            names[i] = SHORTS[i][1] + " " + T.t(SHORTS[i][2]);
            if (sel == null) on[i] = java.util.Arrays.asList("tnew", "knew", "meet", "rem", "day", "route", "qnew", "calls").contains(SHORTS[i][0]);
            else for (int j = 0; j < sel.length(); j++) if (SHORTS[i][0].equals(sel.optString(j))) on[i] = true;
        }
        new android.app.AlertDialog.Builder(this).setTitle("\uD83E\uDDF0 " + T.t("\u05E7\u05D9\u05E6\u05D5\u05E8\u05D9\u05DD \u05D1\u05E1\u05E8\u05D2\u05DC"))
                .setMultiChoiceItems(names, on, (d, w, ok) -> on[w] = ok)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    JSONArray out = new JSONArray();
                    for (int i = 0; i < SHORTS.length; i++) if (on[i]) out.put(SHORTS[i][0]);
                    try { x.put("s", out); } catch (Exception ignored) { Err.log(ignored); }
                    saveLayout();
                    draw();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    /** Name, color, number of lines and title size of one panel. */
    private void design(final JSONObject x, final String[] p, final Runnable after) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(Ui.dp(this, 18), Ui.dp(this, 6), Ui.dp(this, 18), 0);
        f.addView(Ui.text(this, T.t("\u05E9\u05DD \u05D4\u05D7\u05DC\u05D5\u05DF"), 13, Ui.MUTED, true));
        final android.widget.EditText name = new android.widget.EditText(this);
        name.setText(x.optString("t"));
        name.setHint(T.t(p[2]));
        f.addView(name);
        f.addView(Ui.text(this, T.t("\u05E6\u05D1\u05E2 \u05DE\u05E1\u05D2\u05E8\u05EA"), 13, Ui.MUTED, true));
        LinearLayout cr = new LinearLayout(this);
        final int[] pick = {x.optInt("c", 0)};
        final List<TextView> dots = new ArrayList<>();
        for (int i = 0; i < COLORS.length; i++) {
            final int k = i;
            TextView d = Ui.text(this, i == 0 ? "\u2205" : "\u25CF", 26, i == 0 ? Ui.MUTED : COLORS[i], true);
            d.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
            d.setAlpha(i == pick[0] ? 1f : 0.45f);
            d.setOnClickListener(v -> { pick[0] = k; for (int j = 0; j < dots.size(); j++) dots.get(j).setAlpha(j == k ? 1f : 0.45f); });
            dots.add(d);
            cr.addView(d);
        }
        f.addView(cr);
        f.addView(Ui.text(this, T.t("\u05DB\u05DE\u05D4 \u05E9\u05D5\u05E8\u05D5\u05EA \u05DC\u05D4\u05E6\u05D9\u05D2"), 13, Ui.MUTED, true));
        final android.widget.Spinner n = new android.widget.Spinner(this);
        final Integer[] ns = {3, 4, 6, 8, 10, 15};
        n.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ns));
        n.setSelection(Math.max(0, java.util.Arrays.asList(ns).indexOf(x.optInt("n", 6))));
        f.addView(n);
        final CheckBox big = new CheckBox(this);
        big.setText(T.t("\u05DB\u05D5\u05EA\u05E8\u05EA \u05D2\u05D3\u05D5\u05DC\u05D4"));
        big.setTextColor(Theme.TEXT_PRIMARY);
        big.setChecked(x.optBoolean("big"));
        f.addView(big);
        new android.app.AlertDialog.Builder(this).setTitle("\uD83C\uDFA8 " + p[1] + " " + T.t(p[2])).setView(f)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    try { x.put("t", name.getText().toString().trim()).put("c", pick[0]).put("n", ns[n.getSelectedItemPosition()]).put("big", big.isChecked()); } catch (Exception ignored) { Err.log(ignored); }
                    after.run();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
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
        page.addView(Theme.header(this, "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05D4") + " \u2013 " + boardName(board)));
        page.addView(Ui.text(this, T.t("\u05E1\u05DE\u05DF \u05D0\u05D9\u05DC\u05D5 \u05D7\u05DC\u05D5\u05E0\u05D5\u05EA \u05D9\u05D5\u05E4\u05D9\u05E2\u05D5, \u05D1\u05D7\u05E8 \u05E8\u05D5\u05D7\u05D1 (\u05D7\u05E6\u05D9 / \u05DE\u05DC\u05D0 / \u05E9\u05DC\u05D9\u05E9), \uD83C\uDFA8 \u05DC\u05E9\u05DD, \u05E6\u05D1\u05E2, \u05DE\u05E1\u05E4\u05E8 \u05E9\u05D5\u05E8\u05D5\u05EA \u05D5\u05D2\u05D5\u05D3\u05DC \u05DB\u05D5\u05EA\u05E8\u05EA, \u05D5\u05D2\u05E8\u05D5\u05E8 \u05D1\u05E2\u05D6\u05E8\u05EA \u2261 \u05DB\u05D3\u05D9 \u05DC\u05E1\u05D3\u05E8. \u05D1\u05DC\u05D5\u05D7: \u05DC\u05D7\u05D9\u05E6\u05D4 \u05E2\u05DC \u05DB\u05D5\u05EA\u05E8\u05EA \u05D7\u05DC\u05D5\u05DF \u05DE\u05E7\u05E4\u05DC\u05EA / \u05E4\u05D5\u05EA\u05D7\u05EA \u05D0\u05D5\u05EA\u05D5."), 13, Ui.MUTED, false));
        editList = new LinearLayout(this);
        editList.setOrientation(LinearLayout.VERTICAL);
        editList.setOnDragListener(this::onDrag);
        for (int i = 0; i < layout.length(); i++) {
            JSONObject x = layout.optJSONObject(i);
            String[] p = x == null ? null : panel(x.optString("id"));
            if (p != null) editList.addView(editRow(x, p));
        }
        page.addView(editList);
        page.addView(Ui.text(this, "\uD83D\uDE80 " + T.t("\u05D4\u05DE\u05E1\u05DA \u05E9\u05E0\u05E4\u05EA\u05D7 \u05D1\u05D4\u05E4\u05E2\u05DC\u05EA \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"), 14, Theme.CALL_FG, true));
        final android.widget.Spinner start = new android.widget.Spinner(this);
        String[] sn = new String[STARTS.length];
        String curS = startKey(this);
        int sel = 0;
        for (int i = 0; i < STARTS.length; i++) { sn[i] = T.t(STARTS[i][1]); if (STARTS[i][0].equals(curS)) sel = i; }
        start.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, sn));
        start.setSelection(sel);
        page.addView(start);
        Button done = Theme.primaryButton(this, "\u2714\uFE0F " + T.t("\u05E9\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D9\u05E1\u05D4"));
        done.setOnClickListener(v -> {
            JSONArray out = new JSONArray();
            for (int i = 0; i < editList.getChildCount(); i++) out.put(editList.getChildAt(i).getTag());
            layout = out;
            CallLogger.prefs(this).edit().putString(KEY, out.toString()).putString("start_screen", STARTS[start.getSelectedItemPosition()][0]).apply();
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
        cb.setOnCheckedChangeListener((v, on) -> { try { x.put("on", on); } catch (Exception ignored) { Err.log(ignored); } });
        r.addView(cb, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView w = Ui.text(this, "", 13, Theme.CALL_FG, true);
        w.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        Runnable lbl = () -> w.setText(x.optInt("w", 1) == 2 ? T.t("\u25AD \u05DE\u05DC\u05D0") : x.optInt("w", 1) == 3 ? T.t("\u25AF \u05E9\u05DC\u05D9\u05E9") : T.t("\u25E7 \u05D7\u05E6\u05D9"));
        lbl.run();
        w.setOnClickListener(v -> { int k = x.optInt("w", 1); try { x.put("w", k == 1 ? 2 : k == 2 ? 3 : 1); } catch (Exception ignored) { Err.log(ignored); } lbl.run(); });
        r.addView(w);
        TextView des = Ui.text(this, "\uD83C\uDFA8", 20, Theme.TEXT_PRIMARY, false);
        des.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        des.setOnClickListener(v -> design(x, p, () -> { }));
        r.addView(des);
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
