package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One search over everything on the phone: clients, tickets (and their notes), tasks, meetings, projects, quotes, reminders, providers. */
public class SearchActivity extends Activity {
    private EditText box;
    private LinearLayout out;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable run = this::search;
    private static final int MAX = 25;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(T.dir());
        root.addView(Theme.header(this, "\uD83D\uDD0E " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05DB\u05DC\u05DC\u05D9")));
        box = new EditText(this);
        box.setHint(T.t("\u05E9\u05DD, \u05D8\u05DC\u05E4\u05D5\u05DF, \u05E0\u05D5\u05E9\u05D0, MAC, \u05DE\u05D9\u05DC\u05D4 \u05DE\u05D4\u05E2\u05E8\u05D4\u2026"));
        box.setSingleLine(true);
        box.setBackground(Theme.fieldBg(this));
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        box.setTextColor(Theme.TEXT_PRIMARY);
        box.setHintTextColor(Theme.TEXT_TERTIARY);
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(Editable e) { h.removeCallbacks(run); h.postDelayed(run, 250); }
        });
        LinearLayout.LayoutParams bl = Ui.cardParams(this);
        bl.leftMargin = bl.rightMargin = Ui.dp(this, 12);
        root.addView(box, bl);
        ScrollView sv = new ScrollView(this);
        out = new LinearLayout(this);
        out.setOrientation(LinearLayout.VERTICAL);
        out.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 24));
        sv.addView(out);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        String pre = getIntent().getStringExtra("q");
        if (pre != null) box.setText(pre);
        box.requestFocus();
        h.postDelayed(() -> {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(box, InputMethodManager.SHOW_IMPLICIT);
        }, 250);
        search();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (out != null && box.getText().length() > 0) search();   // back from an item: it may have changed
    }

    private static String lc(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }

    private static String digits(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : String.valueOf(s).toCharArray()) if (c >= '0' && c <= '9') b.append(c);
        String d = b.toString();
        return d.startsWith("972") ? d.substring(3) : d.startsWith("0") ? d.substring(1) : d;
    }

    private String q, qd;

    /** Does any of the fields contain the text (or, for a number, the phone digits)? */
    private boolean hit(String... fs) {
        for (String f : fs) {
            if (f == null || f.isEmpty()) continue;
            if (lc(f).contains(q)) return true;
            if (qd.length() >= 4 && digits(f).contains(qd)) return true;
        }
        return false;
    }

    /** A short piece of the text around the match. */
    private String around(String t) {
        if (t == null) return "";
        String one = t.replace('\n', ' ');
        int i = lc(one).indexOf(q);
        if (i < 0) return one.length() > 90 ? one.substring(0, 90) + "\u2026" : one;
        int a = Math.max(0, i - 35), z = Math.min(one.length(), i + q.length() + 55);
        return (a > 0 ? "\u2026" : "") + one.substring(a, z) + (z < one.length() ? "\u2026" : "");
    }

    private final class Group {
        final String title;
        final List<String[]> rows = new ArrayList<>();
        final List<Runnable> opens = new ArrayList<>();
        Group(String t) { title = t; }
        void add(String main, String sub, Runnable open) { rows.add(new String[]{main, sub}); opens.add(open); }
    }

    private void search() {
        out.removeAllViews();
        String raw = box.getText().toString().trim();
        q = lc(raw);
        String d = digits(raw);
        qd = d.length() * 2 >= raw.replace(" ", "").length() ? d : "";
        if (q.length() < 2) {
            out.addView(Ui.text(this, T.t("\u05DB\u05D5\u05EA\u05D1\u05D9\u05DD \u05DC\u05E4\u05D7\u05D5\u05EA 2 \u05D0\u05D5\u05EA\u05D9\u05D5\u05EA. \u05D4\u05D7\u05D9\u05E4\u05D5\u05E9 \u05E2\u05D5\u05D1\u05E8 \u05E2\u05DC \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA, \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D5\u05D4\u05E2\u05E8\u05D5\u05EA \u05E9\u05DC\u05D4\u05DF, \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA, \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA, \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD, \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8, \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA."), 14, Theme.TEXT_SECONDARY, false));
            return;
        }
        List<Group> gs = new ArrayList<>();

        // clients
        Group g = new Group("\uD83D\uDC65 " + T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"));
        try {
            ClientStore s = Data.get(this);
            for (int r : s.search(raw)) {
                final int row = r;
                g.add(s.name(r), s.firstPhone(r), () -> startActivity(new Intent(this, DetailActivity.class).putExtra(DetailActivity.EXTRA_ROW, row)));
            }
        } catch (Exception ignored) { }
        gs.add(g);

        // tickets and their notes
        g = new Group("\uD83C\uDFAB " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"));
        try {
            TicketDb db = TicketDb.get(this);
            java.util.Map<Long, String> notes = db.noteHits(raw);
            for (TicketDb.Ticket t : db.all()) {
                String sub;
                if (hit(t.title, t.clientName, t.clientPhone, t.equipment, t.mac, t.provider, t.assignee)) sub = t.clientName + (t.equipment.isEmpty() ? "" : " \u00B7 " + t.equipment);
                else if (hit(t.description)) sub = around(t.description);
                else if (notes.containsKey(t.id)) sub = "\uD83D\uDCDD " + around(notes.get(t.id));
                else continue;
                final long id = t.id;
                g.add((t.isOpen() ? "\uD83D\uDFE2 " : "\u26AA ") + "#" + t.id + " " + t.title, sub, () -> startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, id)));
            }
        } catch (Exception ignored) { }
        gs.add(g);

        // tasks
        g = new Group("\u2705 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"));
        try {
            for (Tasks.Task k : Tasks.all(this)) {
                String sub;
                if (hit(k.title, k.client, k.phone, k.place, k.list)) sub = k.client;
                else if (hit(k.notes)) sub = around(k.notes);
                else continue;
                final long id = k.id;
                g.add((k.doneAt > 0 ? "\u2714\uFE0F " : "") + k.title, sub, () -> startActivity(new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, id)));
            }
        } catch (Exception ignored) { }
        gs.add(g);

        // meetings
        g = new Group("\uD83D\uDCC5 " + T.t("\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"));
        try {
            JSONArray ms = MeetingsActivity.Store.all(this);
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault());
            for (int i = 0; i < ms.length(); i++) {
                JSONObject m = ms.optJSONObject(i);
                if (m == null || m.optBoolean("deleted")) continue;
                if (!hit(m.optString("title"), m.optString("client"), m.optString("address"), m.optString("notes"), m.optString("summary"))) continue;
                final String id = m.optString("id");
                g.add(m.optString("title"), f.format(new java.util.Date(m.optLong("start"))) + (m.optString("client").isEmpty() ? "" : " \u00B7 " + m.optString("client")),
                        () -> startActivity(new Intent(this, MeetingsActivity.class).putExtra("show", id)));
            }
        } catch (Exception ignored) { }
        gs.add(g);

        // projects
        g = new Group("\uD83D\uDCD0 " + T.t("\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD"));
        try {
            JSONArray ps = ProjectsActivity.Store.all(this);
            for (int i = 0; i < ps.length(); i++) {
                JSONObject p = ps.optJSONObject(i);
                if (p == null) continue;
                String sub = null;
                if (hit(p.optString("name"), p.optString("client"))) sub = p.optString("client");
                else if (hit(p.optString("notes"))) sub = around(p.optString("notes"));
                else {
                    JSONArray its = p.optJSONArray("items");
                    for (int k = 0; its != null && k < its.length() && sub == null; k++) {
                        JSONObject it = its.optJSONObject(k);
                        if (it != null && hit(it.optString("name"), it.optString("notes"), it.optString("owner"))) sub = "\u2022 " + it.optString("name");
                    }
                    JSONArray qs = p.optJSONArray("quotes");
                    for (int k = 0; qs != null && k < qs.length() && sub == null; k++) {
                        JSONObject x = qs.optJSONObject(k);
                        if (x != null && hit(x.optString("supplier"), x.optString("text"))) sub = "\uD83D\uDD0D " + x.optString("supplier");
                    }
                }
                if (sub == null) continue;
                final String id = p.optString("id");
                g.add(("done".equals(p.optString("status")) ? "\u26AA " : "\uD83D\uDFE2 ") + p.optString("name"), sub, () -> startActivity(new Intent(this, ProjectsActivity.class).putExtra("id", id)));
            }
        } catch (Exception ignored) { }
        gs.add(g);

        // quotes
        g = new Group("\uD83D\uDCB0 " + T.t("\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8"));
        try {
            for (QuoteDb.Quote x : QuoteDb.get(this).all()) {
                if (!hit(x.title, x.clientName, x.clientPhone, x.clientEmail, x.notes)) continue;
                final long id = x.id;
                g.add(x.title.isEmpty() ? x.clientName : x.title, x.clientName, () -> startActivity(new Intent(this, QuoteActivity.class).putExtra(QuoteActivity.EXTRA_QUOTE, id)));
            }
        } catch (Exception ignored) { }
        gs.add(g);

        // reminders and lists
        g = new Group("\uD83D\uDD14 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E8\u05E9\u05D9\u05DE\u05D5\u05EA"));
        try {
            JSONArray rs = Reminders.all(this);
            for (int i = 0; i < rs.length(); i++) {
                JSONObject r = rs.optJSONObject(i);
                if (r == null || r.optBoolean("deleted")) continue;
                boolean in = hit(r.optString("text"), r.optString("notes"));
                JSONArray its = r.optJSONArray("items");
                for (int k = 0; !in && its != null && k < its.length(); k++) { JSONObject it = its.optJSONObject(k); in = it != null && hit(it.optString("t"), it.optString("text")); }
                if (!in) continue;
                final String id = r.optString("id");
                g.add((r.optBoolean("done") ? "\u2714\uFE0F " : "") + r.optString("text"), its != null ? T.t("\u05E8\u05E9\u05D9\u05DE\u05D4") : "", () -> RemindersActivity.openId(this, id));
            }
        } catch (Exception ignored) { }
        gs.add(g);

        // providers
        g = new Group("\uD83D\uDC77 " + T.t("\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA"));
        try {
            for (TicketDb.Provider pv : TicketDb.get(this).providers()) {
                if (!hit(pv.name, pv.phone, pv.email)) continue;
                g.add(pv.name, pv.phone, () -> startActivity(new Intent(this, ProvidersActivity.class)));
            }
        } catch (Exception ignored) { }
        gs.add(g);

        int total = 0;
        for (Group x : gs) total += x.rows.size();
        if (total == 0) { out.addView(Ui.text(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D3\u05D1\u05E8 \u05E2\u05D1\u05D5\u05E8 \"") + raw + "\"", 15, Theme.TEXT_SECONDARY, false)); return; }
        for (final Group x : gs) if (!x.rows.isEmpty()) draw(x, MAX);
    }

    private void draw(final Group x, int max) {
        final LinearLayout sec = new LinearLayout(this);
        sec.setOrientation(LinearLayout.VERTICAL);
        out.addView(sec);
        fill(sec, x, max);
    }

    private void fill(final LinearLayout sec, final Group x, int max) {
        sec.removeAllViews();
        TextView head = Ui.text(this, x.title + " (" + x.rows.size() + ")", 14, Theme.MINT, true);
        head.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 4));
        sec.addView(head);
        int n = Math.min(max, x.rows.size());
        for (int i = 0; i < n; i++) {
            String[] r = x.rows.get(i);
            final Runnable open = x.opens.get(i);
            TextView v = Ui.text(this, r[0] + (r[1] == null || r[1].isEmpty() ? "" : "\n" + r[1]), 14, Theme.TEXT_PRIMARY, false);
            v.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
            v.setBackground(Theme.shape(Theme.SURFACE_RAISED, 12, this));
            v.setOnClickListener(z -> open.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 5);
            sec.addView(v, lp);
        }
        if (x.rows.size() > n) {
            TextView more = Ui.text(this, "\u25BE " + T.t("\u05E2\u05D5\u05D3 ") + (x.rows.size() - n), 14, Theme.MINT, true);
            more.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            more.setOnClickListener(z -> fill(sec, x, Integer.MAX_VALUE));
            sec.addView(more);
        }
    }
}
