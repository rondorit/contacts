package com.clientcaller.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A long history (ticket notes, a task's log) -> an AI summary card on top; only the latest and the important entries
 * stay open, the rest is folded behind one row. The summary is kept on the phone until the history changes.
 */
final class NoteSum {
    private NoteSum() { }

    /** Entries above this are folded. */
    static final int FOLD = 3;
    /** How many of the newest entries always stay open. */
    static final int KEEP = 3;

    private static final Set<String> asking = new HashSet<>();
    private static final Set<String> open = new HashSet<>();

    static final class Sum {
        String[] lines = new String[0];
        Set<Integer> imp = new HashSet<>();
        boolean fresh;
    }

    private static SharedPreferences p(Activity a) { return a.getSharedPreferences("note_sum", 0); }

    private static String hash(List<String> es) {
        StringBuilder b = new StringBuilder("v2");   // v2: summaries stay on the card's own subject
        for (String e : es) b.append(e).append('\u0001');
        return es.size() + ":" + Integer.toHexString(b.toString().hashCode());
    }

    /** The saved summary (maybe of an older history: then fresh = false). */
    static Sum cached(Activity a, String key, List<String> es) {
        Sum s = new Sum();
        try {
            JSONObject o = new JSONObject(p(a).getString(key, "{}"));
            JSONArray l = o.optJSONArray("sum"), im = o.optJSONArray("imp");
            if (l == null) return null;
            s.lines = new String[l.length()];
            for (int i = 0; i < l.length(); i++) s.lines[i] = l.optString(i);
            if (im != null) for (int i = 0; i < im.length(); i++) s.imp.add(im.optInt(i));
            s.fresh = hash(es).equals(o.optString("h"));
            if (!s.fresh) s.imp.clear();   // the numbers belong to the old list
            return s;
        } catch (Exception e) { return null; }
    }

    /** Per screen: is the history unfolded. */
    static final class State { boolean open; }

    /** Draws one entry (index into the list given to render). */
    interface Row { void add(LinearLayout into, int i); }

    /**
     * Draws a history: up to FOLD entries as is; longer -> the AI summary card, a fold row, and only the newest KEEP
     * and the important entries (all of them when unfolded). {@code texts} are the entries as text, in the order shown
     * ({@code newestFirst} says which end is new).
     */
    /** Entries starting with this are shown in the history but not given to the AI (linked items of other things). */
    static final String SHOWN_ONLY = "\u2063";

    static void render(final Activity a, final LinearLayout into, final String key, String ctx, final List<String> texts,
                       final boolean newestFirst, final State st, Row row, final Runnable redraw) {
        int n = texts.size();
        if (n <= FOLD) { for (int i = 0; i < n; i++) row.add(into, i); return; }
        // the AI works on the history oldest first
        final java.util.List<String> chrono = new java.util.ArrayList<>(texts);
        if (newestFirst) java.util.Collections.reverse(chrono);
        for (java.util.Iterator<String> it = chrono.iterator(); it.hasNext(); ) if (it.next().startsWith(SHOWN_ONLY)) it.remove();
        card(a, into, key, ctx, chrono, redraw);
        // folded: only the summary; the arrow opens the whole history
        TextView fold = Ui.text(a, st.open ? "\u25B4 " + T.t("\u05E7\u05E4\u05DC \u2013 \u05E8\u05E7 \u05D4\u05E1\u05D9\u05DB\u05D5\u05DD") : "\u25BE " + T.t("\u05D4\u05E6\u05D2 \u05D0\u05EA \u05DB\u05DC \u05D4\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D4") + " (" + n + ")", 14, Theme.MINT, true);
        fold.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
        fold.setOnClickListener(x -> { st.open = !st.open; redraw.run(); });
        into.addView(fold);
        if (st.open) for (int i = 0; i < n; i++) row.add(into, i);
    }

    static boolean expanded(String key) { return open.contains(key); }
    static void toggle(String key) { if (!open.remove(key)) open.add(key); }

    /** Asks the server for a new summary (once at a time per card); {@code done} runs on the UI thread when it arrives. */
    static void request(final Activity a, final String key, String about, final List<String> es, final Runnable done) {
        if (asking.contains(key) || !Sync.on() || Cloud.user() == null) return;
        JSONArray arr = new JSONArray();
        int total = 0;
        int from = es.size();
        while (from > 0 && total + Math.min(700, es.get(from - 1).length()) + 8 < 10000 && es.size() - from < 80) { from--; total += Math.min(700, es.get(from).length()) + 8; }
        for (int i = from; i < es.size(); i++) { String e = es.get(i); arr.put(e.length() > 700 ? e.substring(0, 700) : e); }
        final int shift = from;
        Map<String, Object> m = new HashMap<>();
        m.put("kind", "notesum");
        m.put("text", about.length() > 900 ? about.substring(0, 900) : about);
        m.put("cands", arr.toString());
        m.put("by", Cloud.user().getUid());
        m.put("at", System.currentTimeMillis());
        asking.add(key);
        final String h = hash(es);
        Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
            final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
            reg[0] = ref.addSnapshotListener((d, err) -> {
                if (d == null || d.getString("status") == null) return;
                if (reg[0] != null) reg[0].remove();
                asking.remove(key);
                if (!"done".equals(d.getString("status"))) return;
                try {
                    JSONObject o = new JSONObject(String.valueOf(d.getString("sumJson")));
                    JSONArray im = o.optJSONArray("imp"), out = new JSONArray();
                    if (im != null) for (int i = 0; i < im.length(); i++) out.put(im.optInt(i) + shift);
                    o.put("imp", out).put("h", h).put("at", System.currentTimeMillis());
                    p(a).edit().putString(key, o.toString()).apply();
                } catch (Exception e) { return; }
                if (!a.isFinishing() && done != null) a.runOnUiThread(done);
            });
        }).addOnFailureListener(x -> asking.remove(key));
    }

    /** The summary card (or "summarizing\u2026"); tap = summarize again. */
    static void card(final Activity a, LinearLayout into, final String key, final String about, final List<String> es, final Runnable redraw) {
        Sum s = cached(a, key, es);
        boolean cloud = Sync.on() && Cloud.user() != null;
        if (s == null && !cloud) return;
        if ((s == null || !s.fresh) && cloud) request(a, key, about, es, redraw);
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        int pd = Ui.dp(a, 10);
        c.setPadding(pd, pd, pd, pd);
        c.setBackground(Theme.shape(Theme.SURFACE_RAISED, 14, a));
        String head = "\uD83E\uDD16 " + T.t("\u05E1\u05D9\u05DB\u05D5\u05DD AI") + " \u00B7 " + es.size() + T.t(" \u05E8\u05E9\u05D5\u05DE\u05D5\u05EA");
        if (s == null) head += "\n" + T.t("\u05DE\u05E1\u05DB\u05DD \u05D0\u05EA \u05D4\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D4\u2026");
        else if (!s.fresh) head += "  \u00B7 " + (asking.contains(key) ? T.t("\u05DE\u05EA\u05E2\u05D3\u05DB\u05DF\u2026") : T.t("\u05D9\u05E9 \u05E8\u05E9\u05D5\u05DE\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA"));
        LinearLayout hr = new LinearLayout(a);
        hr.setGravity(android.view.Gravity.CENTER_VERTICAL);
        hr.addView(Ui.text(a, head, 13, Theme.MINT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        if (s != null) {   // \uD83D\uDD0A read the summary aloud
            final StringBuilder all = new StringBuilder(T.t("\u05E1\u05D9\u05DB\u05D5\u05DD: "));
            for (String l : s.lines) all.append(l).append(". ");
            TextView sp = Ui.text(a, "\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0"), 14, Theme.TEXT_PRIMARY, true);
            sp.setPadding(Ui.dp(a, 12), Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 6));
            sp.setBackground(Theme.shape(0xFF1F6FEB, 14, a));
            sp.setTextColor(0xFFFFFFFF);
            sp.setOnClickListener(v -> { if (Speak.speaking()) Speak.stop(); else Speak.say(a, all.toString()); });
            hr.addView(sp);
            // \uD83D\uDCC4 the summary as a clean PDF (to view / send to the client)
            final String[] lines = s.lines;
            TextView ex = Ui.text(a, "\uD83D\uDCC4 " + T.t("\u05D9\u05D9\u05E6\u05D5\u05D0"), 14, Theme.TEXT_PRIMARY, true);
            ex.setPadding(Ui.dp(a, 12), Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 6));
            ex.setBackground(Theme.shape(Theme.MINT, 14, a));
            ex.setTextColor(Theme.ON_MINT);
            ex.setOnClickListener(v -> SummaryPdf.menu(a, key, about, lines));
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-2, -2);
            elp.setMarginStart(Ui.dp(a, 6));
            hr.addView(ex, elp);
        }
        c.addView(hr);
        if (s != null) for (String l : s.lines) {
            TextView v = Ui.text(a, "\u2022 " + l, 14, Theme.TEXT_PRIMARY, false);
            v.setPadding(0, Ui.dp(a, 3), 0, 0);
            c.addView(v);
        }
        c.setOnClickListener(v -> {
            if (!cloud) return;
            p(a).edit().remove(key).apply();
            request(a, key, about, es, redraw);
            redraw.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(a, 8);
        into.addView(c, lp);
    }

    /** Which entries stay open while folded: the KEEP newest (by index: the last ones) and the important ones. */
    static boolean visible(Sum s, int index, int count) {
        return index >= count - KEEP || (s != null && s.imp.contains(index));
    }

    /** The row that opens / folds the rest. */
    static void foldRow(final Activity a, LinearLayout into, final String key, int hidden, final Runnable redraw) {
        boolean ex = expanded(key);
        TextView v = Ui.text(a, ex ? "\u25B4 " + T.t("\u05E7\u05E4\u05DC \u05D0\u05EA \u05D4\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D4") : "\u25BE " + T.t("\u05E2\u05D5\u05D3 ") + hidden + T.t(" \u05E8\u05E9\u05D5\u05DE\u05D5\u05EA \u05DE\u05D5\u05E7\u05D3\u05DE\u05D5\u05EA \u2013 \u05D4\u05E6\u05D2 \u05D4\u05DB\u05DC"), 14, Theme.MINT, true);
        v.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        v.setOnClickListener(x -> { toggle(key); redraw.run(); });
        into.addView(v);
    }
}
