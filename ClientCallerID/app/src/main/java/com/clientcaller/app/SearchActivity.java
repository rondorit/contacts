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
        box.setHint(T.t("\u05E9\u05DD, \u05D8\u05DC\u05E4\u05D5\u05DF, MAC, \u05D0\u05D5 \u05DE\u05D4 \u05E8\u05D5\u05E6\u05D9\u05DD \u05DC\u05E2\u05E9\u05D5\u05EA \u2013 \"\u05DC\u05D0 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05E1\u05D9\u05DB\u05D5\u05DD \u05D1\u05E1\u05D2\u05D9\u05E8\u05D4\"\u2026"));
        box.setSingleLine(true);
        box.setBackground(Theme.fieldBg(this));
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        box.setTextColor(Theme.TEXT_PRIMARY);
        box.setHintTextColor(Theme.TEXT_TERTIARY);
        // the keyboard's search key: the best screen / action opens at once ("\u05E1\u05D5\u05DB\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA" + search)
        box.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        box.setOnEditorActionListener((v, id, ev) -> {
            h.removeCallbacks(run); search();
            if (firstScreen != null) { firstScreen.run(); return true; }
            return false;
        });
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(Editable e) { h.removeCallbacks(run); h.postDelayed(run, 250); }
        });
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView mic = Ui.text(this, "\uD83C\uDFA4", 22, Theme.ON_MINT, true);
        mic.setGravity(android.view.Gravity.CENTER);
        mic.setBackground(Theme.shape(Theme.MINT, 14, this));
        mic.setContentDescription(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05D1\u05E7\u05D5\u05DC"));
        mic.setOnClickListener(v -> {
            try {
                startActivityForResult(new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "he-IL"), REQ_VOICE);
            } catch (Exception e) { android.widget.Toast.makeText(this, T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D4\u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF"), android.widget.Toast.LENGTH_SHORT).show(); }
        });
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 50));
        ml.setMarginStart(Ui.dp(this, 8));
        row.addView(mic, ml);
        LinearLayout.LayoutParams bl = Ui.cardParams(this);
        bl.leftMargin = bl.rightMargin = Ui.dp(this, 12);
        root.addView(row, bl);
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

    private static final int REQ_VOICE = 41;

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VOICE || res != RESULT_OK || data == null) return;
        java.util.ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        if (r != null && !r.isEmpty()) { box.setText(r.get(0)); box.setSelection(box.getText().length()); }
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

    private String q, qd, qm = "";
    private Runnable firstScreen;

    /** Does any of the fields contain the text (or, for a number, the phone digits)? */
    private boolean hit(String... fs) {
        for (String f : fs) {
            if (f == null || f.isEmpty()) continue;
            if (lc(f).contains(q)) return true;
            if (!qm.isEmpty() && ClientStore.macText(f).contains(qm)) return true;   // a MAC: any case, any separators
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
        qm = ClientStore.macQuery(raw);
        String d = digits(raw);
        qd = d.length() * 2 >= raw.replace(" ", "").length() ? d : "";
        if (q.length() < 2) {
            out.addView(Ui.text(this, T.t("\u05DB\u05D5\u05EA\u05D1\u05D9\u05DD \u05DC\u05E4\u05D7\u05D5\u05EA 2 \u05D0\u05D5\u05EA\u05D9\u05D5\u05EA. \u05D4\u05D7\u05D9\u05E4\u05D5\u05E9 \u05E2\u05D5\u05D1\u05E8 \u05E2\u05DC \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA, \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D5\u05D4\u05E2\u05E8\u05D5\u05EA \u05E9\u05DC\u05D4\u05DF, \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA, \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA, \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD, \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8, \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA."), 14, Theme.TEXT_SECONDARY, false));
            return;
        }
        List<Group> gs = new ArrayList<>();

        // \u26A1 screens and actions by name ("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA" -> the reminders screen, "\u05E1\u05D5\u05DB\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA" -> the agent): always first
        final Group sc = new Group("\u26A1 " + T.t("\u05DE\u05E1\u05DB\u05D9\u05DD \u05D5\u05E4\u05E2\u05D5\u05DC\u05D5\u05EA"));
        for (final String[] it : Screens.INSTANCE.find(raw, 5)) sc.add(it[1], "", () -> Screens.INSTANCE.open(this, it[0]));
        gs.add(sc);

        // settings and actions (the \u2699\uFE0F manage tiles), by meaning: a whole sentence works
        Group st = new Group("\u2699\uFE0F " + T.t("\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D5\u05E4\u05E2\u05D5\u05DC\u05D5\u05EA"));
        for (final String[] it : SmartFind.find(this, raw, 6)) st.add(it[0], it[2], () -> openTile(it[0]));
        gs.add(st);

        // the user guide: the paragraphs that answer it (opens the guide at the best one)
        Group gd = new Group("\uD83D\uDCD6 " + T.t("\u05DE\u05D3\u05E8\u05D9\u05DA \u05DC\u05DE\u05E9\u05EA\u05DE\u05E9"));
        for (final String[] it : guideHits(raw, 4)) gd.add(it[0], it[1], () -> startActivity(new Intent(this, GuideActivity.class).putExtra("q", raw)));
        gs.add(gd);

        // clients
        Group g = new Group("\uD83D\uDC65 " + T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"));
        try {
            ClientStore s = Data.get(this);
            for (int r : s.search(raw)) {
                final int row = r;
                g.add(s.name(r), s.firstPhone(r), () -> startActivity(new Intent(this, DetailActivity.class).putExtra(DetailActivity.EXTRA_ROW, row)));
            }
        } catch (Exception ignored) { Err.log(ignored); }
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
        } catch (Exception ignored) { Err.log(ignored); }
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
        } catch (Exception ignored) { Err.log(ignored); }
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
        } catch (Exception ignored) { Err.log(ignored); }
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
        } catch (Exception ignored) { Err.log(ignored); }
        gs.add(g);

        // quotes
        g = new Group("\uD83D\uDCB0 " + T.t("\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8"));
        try {
            for (QuoteDb.Quote x : QuoteDb.get(this).all()) {
                if (!hit(x.title, x.clientName, x.clientPhone, x.clientEmail, x.notes)) continue;
                final long id = x.id;
                g.add(x.title.isEmpty() ? x.clientName : x.title, x.clientName, () -> startActivity(new Intent(this, QuoteActivity.class).putExtra(QuoteActivity.EXTRA_QUOTE, id)));
            }
        } catch (Exception ignored) { Err.log(ignored); }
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
        } catch (Exception ignored) { Err.log(ignored); }
        gs.add(g);

        // providers
        g = new Group("\uD83D\uDC77 " + T.t("\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA"));
        try {
            for (TicketDb.Provider pv : TicketDb.get(this).providers()) {
                if (!hit(pv.name, pv.phone, pv.email)) continue;
                g.add(pv.name, pv.phone, () -> startActivity(new Intent(this, ProvidersActivity.class)));
            }
        } catch (Exception ignored) { Err.log(ignored); }
        gs.add(g);

        // the groups whose name fits the query come right after the screens ("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA" -> the reminders found), then the rest in order
        final List<String> terms = SmartFind.terms(raw);
        List<Group> ordered = new ArrayList<>();
        ordered.add(sc);
        for (Group x : gs) if (x != sc && x != st && x != gd && SmartFind.score(terms, x.title, "", "") > 0) ordered.add(x);
        for (Group x : gs) if (!ordered.contains(x)) ordered.add(x);
        gs = ordered;
        // Enter / the keyboard's search key: the first screen opens at once
        firstScreen = sc.opens.isEmpty() ? null : sc.opens.get(0);
        int total = 0;
        for (Group x : gs) total += x.rows.size();
        if (total == 0) out.addView(Ui.text(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D3\u05D1\u05E8 \u05E2\u05D1\u05D5\u05E8 \"") + raw + "\"", 15, Theme.TEXT_SECONDARY, false));
        for (final Group x : gs) if (!x.rows.isEmpty()) draw(x, MAX);
        // a question in words that found no setting: the AI looks for the place in the app
        if (st.rows.isEmpty() && SmartFind.terms(raw).size() >= 2 && Sync.on() && Modules.on(this, Modules.AI) && Cloud.user() != null) {
            TextView ai = Ui.text(this, "\uD83E\uDD16 " + T.t("\u05DC\u05D0 \u05DE\u05E6\u05D0\u05EA\u05D9 \u05D4\u05D2\u05D3\u05E8\u05D4 \u2013 \u05DC\u05E9\u05D0\u05D5\u05DC \u05D0\u05EA \u05D4-AI \u05D0\u05D9\u05E4\u05D4 \u05D6\u05D4 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4?"), 15, Theme.MINT, true);
            ai.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 8));
            ai.setOnClickListener(v -> askAi(raw));
            out.addView(ai, 0);
        }
    }

    /** The guide's paragraphs [section, text], read once from the bundled user-guide.html. */
    private static List<String[]> guide;

    private List<String[]> guide() {
        if (guide != null) return guide;
        List<String[]> out = new ArrayList<>();
        try (java.io.InputStream in = getAssets().open("user-guide.html")) {
            String h = new String(readAll(in), "UTF-8");
            int b = h.indexOf("<section"), e = h.lastIndexOf("<footer");
            if (b > 0 && e > b) h = h.substring(b, e);
            h = h.replaceAll("(?s)<script.*?</script>|<style.*?</style>", "");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?s)<(h2|li|p|tr)[^>]*>(.*?)(?=<(?:h2|li|p|tr|/ul|/ol|/table|/section)[\\s>])").matcher(h);
            String sec = "";
            while (m.find()) {
                String txt = android.text.Html.fromHtml(m.group(2), android.text.Html.FROM_HTML_MODE_LEGACY).toString().replaceAll("\\s+", " ").trim();
                if ("h2".equals(m.group(1))) { sec = txt; continue; }
                if (txt.length() > 6 && !sec.contains("\u05DE\u05D4 \u05D7\u05D3\u05E9")) out.add(new String[]{sec, txt});
            }
        } catch (Exception ignored) { Err.log(ignored); }
        guide = out;
        return out;
    }

    private static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        return o.toByteArray();
    }

    private List<String[]> guideHits(String q, int max) {
        final List<String> terms = SmartFind.terms(q);
        final java.util.Map<String[], Integer> sc = new java.util.HashMap<>();
        List<String[]> hits = new ArrayList<>();
        if (terms.isEmpty()) return hits;
        for (String[] it : guide()) {
            int s = SmartFind.score(terms, "", it[0], it[1]);
            if (s <= 0) continue;
            s -= Math.min(60, it[1].length() / 40);   // a short exact paragraph beats a long one
            sc.put(it, s);
            hits.add(it);
        }
        java.util.Collections.sort(hits, (a, b) -> sc.get(b) - sc.get(a));
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < Math.min(max, hits.size()); i++) {
            String t = hits.get(i)[1];
            out.add(new String[]{hits.get(i)[0], t.length() > 140 ? t.substring(0, 140) + "\u2026" : t});
        }
        return out;
    }

    private void openTile(String title) {
        startActivity(new Intent(this, MainActivity.class).putExtra(MainActivity.EXTRA_TILE, title)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    /** The AI gets the list of settings and the question, and picks where it is (or says it does not exist). */
    private void askAi(final String q) {
        final java.util.List<String[]> idx = SmartFind.index(this);
        if (idx.isEmpty()) { open(T.t("\u05E4\u05EA\u05D7 \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA \u05D0\u05EA \u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u05D5\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1")); return; }
        out.removeAllViews();
        out.addView(Ui.text(this, "\uD83E\uDD16 " + T.t("\u05D4-AI \u05DE\u05D7\u05E4\u05E9\u2026"), 15, Theme.TEXT_SECONDARY, false));
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("kind", "findsetting");
        m.put("text", q.length() > 900 ? q.substring(0, 900) : q);
        m.put("items", SmartFind.forAi(this));
        m.put("lang", T.lang());
        m.put("by", Cloud.user().getUid());
        m.put("at", System.currentTimeMillis());
        Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
            final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
            reg[0] = ref.addSnapshotListener((d, e) -> {
                if (d == null || !d.exists() || d.getString("status") == null) return;
                reg[0].remove();
                ref.delete();
                if (isFinishing()) return;
                out.removeAllViews();
                if (!"done".equals(d.getString("status"))) { open(T.t("\u05D4-AI \u05DC\u05D0 \u05E2\u05E0\u05D4: ") + d.getString("error")); return; }
                try {
                    JSONObject j = new JSONObject(String.valueOf(d.getString("sumJson")));
                    String ans = j.optString("answer");
                    if (!ans.isEmpty()) out.addView(Ui.text(this, "\uD83E\uDD16 " + ans, 15, Theme.TEXT_PRIMARY, false));
                    Group g = new Group("\u2699\uFE0F " + T.t("\u05DB\u05D0\u05DF \u05D6\u05D4 \u05E0\u05DE\u05E6\u05D0"));
                    JSONArray ps = j.optJSONArray("picks");
                    for (int i = 0; ps != null && i < ps.length(); i++) {
                        JSONObject x = ps.optJSONObject(i);
                        int n = x == null ? -1 : x.optInt("i", -1);
                        if (n < 0 || n >= idx.size()) continue;
                        final String title = idx.get(n)[0];
                        g.add(title, x.optString("why"), () -> openTile(title));
                    }
                    if (!g.rows.isEmpty()) draw(g, MAX);
                } catch (Exception x) { open(String.valueOf(x.getMessage())); }
            });
        }).addOnFailureListener(e -> open(String.valueOf(e.getMessage())));
    }

    private void open(String msg) {
        out.removeAllViews();
        out.addView(Ui.text(this, msg, 15, Theme.TEXT_SECONDARY, false));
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
