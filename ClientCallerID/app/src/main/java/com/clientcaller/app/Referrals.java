package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Clients referred by a referral service (e.g. "Midrag", a partner, an installer) and what is owed to it.
 * The client's source and date are two columns of the client list ("\u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4", "\u05EA\u05D0\u05E8\u05D9\u05DA \u05D4\u05E4\u05E0\u05D9\u05D4"), so they go
 * with the Excel / Access file and the team cloud. Each source has its terms: % of the deal (before VAT), a fixed
 * sum per deal, per referred client (lead) and / or a monthly fee. The report adds up, per period, the leads, the
 * approved quotes of referred clients (and deals added by hand) and the monthly fees; lines are marked as paid.
 */
final class Referrals {
    private Referrals() { }

    static final String COL = "\u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4", COL_AT = "\u05EA\u05D0\u05E8\u05D9\u05DA \u05D4\u05E4\u05E0\u05D9\u05D4";
    private static final String SRC = "ref_sources", PAID = "ref_paid", DEALS = "ref_deals";
    private static final SimpleDateFormat DMY = new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT);

    // ------------------------------------------------------------------ sources and their terms

    static JSONArray sources(Context c) {
        try { return new JSONArray(CallLogger.prefs(c).getString(SRC, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static void saveSources(Context c, JSONArray a) { CallLogger.prefs(c).edit().putString(SRC, a.toString()).apply(); }

    static JSONObject source(Context c, String name) {
        JSONArray a = sources(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optString("name").trim().equalsIgnoreCase(name == null ? "" : name.trim())) return o;
        }
        return null;
    }

    static String terms(JSONObject s) {
        List<String> t = new ArrayList<>();
        if (s.optDouble("pct", 0) > 0) t.add(num(s.optDouble("pct")) + "% " + T.t("\u05DE\u05D4\u05E2\u05E1\u05E7\u05D4 (\u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE)"));
        if (s.optDouble("deal", 0) > 0) t.add(QuoteDb.money(s.optDouble("deal")) + " " + T.t("\u05DC\u05E2\u05E1\u05E7\u05D4"));
        if (s.optDouble("lead", 0) > 0) t.add(QuoteDb.money(s.optDouble("lead")) + " " + T.t("\u05DC\u05DC\u05E7\u05D5\u05D7 \u05DE\u05D5\u05E4\u05E0\u05D4"));
        if (s.optDouble("month", 0) > 0) t.add(QuoteDb.money(s.optDouble("month")) + " " + T.t("\u05DC\u05D7\u05D5\u05D3\u05E9"));
        return t.isEmpty() ? T.t("\u05DC\u05DC\u05D0 \u05E2\u05DE\u05DC\u05D4 \u05DE\u05D5\u05D2\u05D3\u05E8\u05EA") : String.join(" + ", t);
    }

    private static String num(double v) { return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v); }

    // ------------------------------------------------------------------ the client's source (two columns)

    private static int col(ClientStore s, String name) {
        for (int i = 0; i < s.headers.size(); i++) if (s.headers.get(i).trim().equals(name)) return i;
        return -1;
    }

    private static String cell(ClientStore s, int r, int c) {
        if (c < 0 || r < 0 || r >= s.rows.size()) return "";
        List<String> row = s.rows.get(r);
        return c < row.size() ? row.get(c).trim() : "";
    }

    static String of(Context c, int r) { ClientStore s = Data.get(c); return cell(s, r, col(s, COL)); }

    static String dateOf(Context c, int r) { ClientStore s = Data.get(c); return cell(s, r, col(s, COL_AT)); }

    static void set(Context c, int r, String src, long at) {
        ClientStore s = Data.get(c);
        int a = col(s, COL), b = col(s, COL_AT);
        if (src == null || src.isEmpty()) {
            if (a >= 0) s.setCell(r, a, "");
            if (b >= 0) s.setCell(r, b, "");
        } else {
            if (a < 0) a = s.ensureColumn(COL);
            if (b < 0) b = s.ensureColumn(COL_AT);
            s.setCell(r, a, src);
            s.setCell(r, b, DMY.format(new Date(at)));
        }
        try { Data.recordEdit(c, Data.identity(s, r)); Data.saveEdits(c); } catch (Exception ignored) { Err.log(ignored); }
    }

    private static long parse(String d) {
        try { return DMY.parse(d).getTime(); } catch (Exception e) { return 0; }
    }

    /** Picker on the client card: the source, then the date of the referral. */
    static void choose(final Activity a, final int r, final Runnable after) {
        final JSONArray src = sources(a);
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < src.length(); i++) if (src.optJSONObject(i) != null && src.optJSONObject(i).optBoolean("on", true)) names.add(src.optJSONObject(i).optString("name"));
        String cur = of(a, r);
        List<String> items = new ArrayList<>();
        items.add(T.t("\u05DC\u05D0 \u05D4\u05D5\u05E4\u05E0\u05D4 (\u05DC\u05DC\u05D0)"));
        for (String n : names) items.add("\uD83E\uDD1D " + n);
        items.add("\u2795 " + T.t("\u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 \u05D7\u05D3\u05E9\u2026"));
        int sel = cur.isEmpty() ? 0 : names.indexOf(cur) + 1;
        new AlertDialog.Builder(a).setTitle("\uD83E\uDD1D " + T.t("\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D5\u05E4\u05E0\u05D4 \u05E2\"\u05D9"))
                .setSingleChoiceItems(items.toArray(new String[0]), sel, (d, w) -> {
                    d.dismiss();
                    if (w == 0) { set(a, r, "", 0); if (after != null) after.run(); }
                    else if (w == items.size() - 1) edit(a, null, n -> pickDate(a, r, n, after));
                    else pickDate(a, r, names.get(w - 1), after);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private static void pickDate(Activity a, int r, String src, Runnable after) {
        long cur = parse(dateOf(a, r));
        Calendar k = Calendar.getInstance();
        if (cur > 0) k.setTimeInMillis(cur);
        DatePickerDialog dp = new DatePickerDialog(a, (v, y, m, d) -> {
            Calendar x = Calendar.getInstance();
            x.set(y, m, d, 12, 0, 0);
            set(a, r, src, x.getTimeInMillis());
            Toast.makeText(a, "\u2705 " + T.t("\u05D4\u05D5\u05E4\u05E0\u05D4 \u05E2\"\u05D9 ") + src, Toast.LENGTH_SHORT).show();
            if (after != null) after.run();
        }, k.get(Calendar.YEAR), k.get(Calendar.MONTH), k.get(Calendar.DAY_OF_MONTH));
        dp.setTitle(T.t("\u05EA\u05D0\u05E8\u05D9\u05DA \u05D4\u05D4\u05E4\u05E0\u05D9\u05D4"));
        dp.show();
    }

    interface Named { void done(String name); }

    private static EditText field(Activity a, LinearLayout box, String label, String val, boolean number) {
        TextView l = Ui.text(a, label, 13, Theme.TEXT_SECONDARY, false);
        l.setPadding(0, Ui.dp(a, 8), 0, 0);
        box.addView(l);
        EditText e = new EditText(a);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(val);
        box.addView(e);
        return e;
    }

    /** Adds / edits a source with its terms. */
    static void edit(final Activity a, final JSONObject cur, final Named done) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
        final EditText nm = field(a, box, T.t("\u05E9\u05DD (\u05DC\u05DE\u05E9\u05DC: \u05DE\u05D9\u05D3\u05E8\u05D2)"), cur == null ? "" : cur.optString("name"), false);
        final EditText pct = field(a, box, T.t("% \u05E2\u05DE\u05DC\u05D4 \u05DE\u05DB\u05DC \u05E2\u05E1\u05E7\u05D4 (\u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE)"), cur == null || cur.optDouble("pct", 0) == 0 ? "" : num(cur.optDouble("pct")), true);
        final EditText deal = field(a, box, T.t("\u20AA \u05E7\u05D1\u05D5\u05E2 \u05DC\u05DB\u05DC \u05E2\u05E1\u05E7\u05D4 \u05E9\u05E0\u05E1\u05D2\u05E8\u05D4"), cur == null || cur.optDouble("deal", 0) == 0 ? "" : num(cur.optDouble("deal")), true);
        final EditText lead = field(a, box, T.t("\u20AA \u05DC\u05DB\u05DC \u05DC\u05E7\u05D5\u05D7 \u05DE\u05D5\u05E4\u05E0\u05D4 (\u05DC\u05D9\u05D3)"), cur == null || cur.optDouble("lead", 0) == 0 ? "" : num(cur.optDouble("lead")), true);
        final EditText month = field(a, box, T.t("\u20AA \u05D3\u05DE\u05D9 \u05DE\u05E0\u05D5\u05D9 \u05D7\u05D5\u05D3\u05E9\u05D9\u05D9\u05DD"), cur == null || cur.optDouble("month", 0) == 0 ? "" : num(cur.optDouble("month")), true);
        final EditText note = field(a, box, T.t("\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 / \u05D4\u05E2\u05E8\u05D4"), cur == null ? "" : cur.optString("note"), false);
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("\uD83E\uDD1D " + (cur == null ? T.t("\u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 \u05D7\u05D3\u05E9") : T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4"))).setView(sv)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    String n = nm.getText().toString().trim();
                    if (n.isEmpty()) return;
                    JSONArray all = sources(a);
                    JSONObject o = null;
                    String old = cur == null ? "" : cur.optString("name");
                    for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null && all.optJSONObject(i).optString("name").equals(old) && cur != null) o = all.optJSONObject(i);
                    if (o == null) { o = new JSONObject(); all.put(o); }
                    try {
                        o.put("name", n).put("pct", dbl(pct)).put("deal", dbl(deal)).put("lead", dbl(lead)).put("month", dbl(month))
                                .put("note", note.getText().toString().trim()).put("on", true);
                        if (!o.has("since")) o.put("since", System.currentTimeMillis());
                    } catch (Exception ignored) { Err.log(ignored); }
                    saveSources(a, all);
                    if (cur != null && !old.equals(n)) rename(a, old, n);
                    if (done != null) done.done(n);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (cur != null) b.setNeutralButton(T.t("\u05D4\u05E1\u05E8"), (d, w) -> {
            JSONArray all = sources(a), keep = new JSONArray();
            for (int i = 0; i < all.length(); i++) if (!all.optJSONObject(i).optString("name").equals(cur.optString("name"))) keep.put(all.optJSONObject(i));
            saveSources(a, keep);
            if (done != null) done.done(null);
        });
        b.show();
    }

    private static double dbl(EditText e) {
        try { return Double.parseDouble(e.getText().toString().trim().replace(",", ".")); } catch (Exception x) { return 0; }
    }

    private static void rename(Context c, String from, String to) {
        ClientStore s = Data.get(c);
        int a = col(s, COL);
        if (a < 0) return;
        for (int r = 0; r < s.rows.size(); r++) if (cell(s, r, a).equals(from)) { s.setCell(r, a, to); Data.recordEdit(c, Data.identity(s, r)); }
        try { Data.saveEdits(c); } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ deals added by hand

    static JSONArray deals(Context c) {
        try { return new JSONArray(CallLogger.prefs(c).getString(DEALS, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static Set<String> paid(Context c) {
        Set<String> s = new HashSet<>();
        try { JSONArray a = new JSONArray(CallLogger.prefs(c).getString(PAID, "[]")); for (int i = 0; i < a.length(); i++) s.add(a.getString(i)); } catch (Exception ignored) { Err.log(ignored); }
        return s;
    }

    private static void setPaid(Context c, List<String> ids, boolean on) {
        Set<String> s = paid(c);
        if (on) s.addAll(ids); else s.removeAll(ids);
        CallLogger.prefs(c).edit().putString(PAID, new JSONArray(s).toString()).apply();
    }

    // ------------------------------------------------------------------ the settlement

    static final class Line {
        String id, text;
        double base, fee;
        long at;
    }

    /** All the lines owed to one source between from and to. */
    static List<Line> lines(Context c, JSONObject src, long from, long to) {
        List<Line> out = new ArrayList<>();
        String name = src.optString("name");
        double pct = src.optDouble("pct", 0), perDeal = src.optDouble("deal", 0), perLead = src.optDouble("lead", 0), month = src.optDouble("month", 0);
        ClientStore s = Data.get(c);
        int a = col(s, COL), b = col(s, COL_AT);
        List<String> keys = new ArrayList<>(), cnames = new ArrayList<>();
        List<Long> since = new ArrayList<>();
        // leads (\uD83D\uDCE5) from this source are charged per lead, closed or not
        List<String> leadKeys = new ArrayList<>();
        JSONArray la = Leads.all(c);
        for (int i = 0; i < la.length(); i++) {
            JSONObject x = la.optJSONObject(i);
            if (x == null || !x.optString("src").equalsIgnoreCase(name)) continue;
            String lk = ClientStore.key(x.optString("phone"));
            if (!lk.isEmpty()) leadKeys.add(lk);
            long at = x.optLong("at");
            if (perLead > 0 && at >= from && at < to && !"\u05DC\u05D9\u05D3 \u05DB\u05E4\u05D5\u05DC / \u05E9\u05D2\u05D5\u05D9".equals(x.optString("why"))) {
                Line l = new Line();
                l.id = "L:lead:" + x.optString("id"); l.at = at; l.fee = perLead;
                l.text = "\uD83D\uDCE5 " + (x.optString("name").isEmpty() ? ClientStore.pretty(x.optString("phone")) : x.optString("name")) + " \u00B7 " + T.t("\u05DC\u05D9\u05D3") + " \u00B7 " + DMY.format(new Date(at))
                        + ("lost".equals(x.optString("stage")) ? " (" + T.t("\u05DC\u05D0 \u05E0\u05E1\u05D2\u05E8") + ")" : "");
                out.add(l);
            }
        }
        if (a >= 0) for (int r = 0; r < s.rows.size(); r++) {
            if (!cell(s, r, a).equalsIgnoreCase(name)) continue;
            long at = parse(cell(s, r, b));
            keys.add(ClientStore.key(s.firstPhone(r)));
            cnames.add(s.name(r).trim());
            since.add(at);
            if (perLead > 0 && at >= from && at < to && !leadKeys.contains(ClientStore.key(s.firstPhone(r)))) {
                Line l = new Line();
                l.id = "L:" + Data.identity(s, r); l.at = at; l.fee = perLead;
                l.text = "\uD83D\uDC64 " + s.name(r) + " \u00B7 " + T.t("\u05DC\u05D9\u05D3") + " \u00B7 " + DMY.format(new Date(at));
                out.add(l);
            }
        }
        if (pct > 0 || perDeal > 0) {
            for (QuoteDb.Quote q : QuoteDb.get(c).all()) {
                if (!"Approved".equals(q.status)) continue;
                long at = q.updated > 0 ? q.updated : q.created;
                if (at < from || at >= to) continue;
                int i = keys.indexOf(ClientStore.key(q.clientPhone));
                if (i < 0 || ClientStore.key(q.clientPhone).isEmpty()) i = cnames.indexOf(q.clientName.trim());
                if (i < 0 || q.created < since.get(i) - 86400000L) continue;   // only deals after the referral
                Line l = new Line();
                l.id = "Q:" + q.id; l.at = at; l.base = q.net();
                l.fee = QuoteDb.round(q.net() * pct / 100.0 + perDeal);
                l.text = "\uD83D\uDCB0 " + q.clientName + " \u00B7 " + (q.title.isEmpty() ? T.t("\u05D4\u05E6\u05E2\u05D4 #") + q.id : q.title) + " \u00B7 " + QuoteDb.money(q.net()) + " \u00B7 " + DMY.format(new Date(at));
                out.add(l);
            }
            JSONArray d = deals(c);
            for (int i = 0; i < d.length(); i++) {
                JSONObject o = d.optJSONObject(i);
                if (o == null || !o.optString("src").equalsIgnoreCase(name)) continue;
                long at = o.optLong("at");
                if (at < from || at >= to) continue;
                Line l = new Line();
                l.id = "D:" + o.optString("id"); l.at = at; l.base = o.optDouble("net");
                l.fee = QuoteDb.round(l.base * pct / 100.0 + perDeal);
                l.text = "\u270D\uFE0F " + o.optString("client") + " \u00B7 " + o.optString("what") + " \u00B7 " + QuoteDb.money(l.base) + " \u00B7 " + DMY.format(new Date(at));
                out.add(l);
            }
        }
        if (month > 0) {
            long start = Math.max(from, src.optLong("since", from));
            long end = Math.min(to, System.currentTimeMillis());
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(start);
            k.set(Calendar.DAY_OF_MONTH, 1); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
            SimpleDateFormat mf = new SimpleDateFormat("MM/yyyy", Locale.ROOT);
            while (k.getTimeInMillis() < end) {
                Line l = new Line();
                l.id = "M:" + name + ":" + mf.format(k.getTime()); l.at = k.getTimeInMillis(); l.fee = month;
                l.text = "\uD83D\uDCC5 " + T.t("\u05D3\u05DE\u05D9 \u05DE\u05E0\u05D5\u05D9 ") + mf.format(k.getTime());
                out.add(l);
                k.add(Calendar.MONTH, 1);
            }
        }
        java.util.Collections.sort(out, (x, y) -> Long.compare(x.at, y.at));
        return out;
    }

    static int referred(Context c, String name) {
        ClientStore s = Data.get(c);
        int a = col(s, COL), n = 0;
        if (a >= 0) for (int r = 0; r < s.rows.size(); r++) if (cell(s, r, a).equalsIgnoreCase(name)) n++;
        return n;
    }

    // ------------------------------------------------------------------ the screen

    public static class Report extends Activity {
        private LinearLayout page;
        private int period = 1;   // 0 this month, 1 last month, 2 this year, 3 all

        @Override
        protected void onCreate(Bundle b) {
            super.onCreate(b);
            Theme.applyWindow(this);
            page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 60));
            ScrollView sv = new ScrollView(this);
            sv.addView(page);
            setContentView(sv);
            He.rtl(this);
            period = CallLogger.prefs(this).getInt("ref_period", 1);
            draw();
        }

        private long[] range() {
            Calendar k = Calendar.getInstance();
            k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
            k.set(Calendar.DAY_OF_MONTH, 1);
            if (period == 0) { long f = k.getTimeInMillis(); k.add(Calendar.MONTH, 1); return new long[]{f, k.getTimeInMillis()}; }
            if (period == 1) { long t = k.getTimeInMillis(); k.add(Calendar.MONTH, -1); return new long[]{k.getTimeInMillis(), t}; }
            if (period == 2) { k.set(Calendar.MONTH, 0); long f = k.getTimeInMillis(); k.add(Calendar.YEAR, 1); return new long[]{f, k.getTimeInMillis()}; }
            return new long[]{0, Long.MAX_VALUE / 4};
        }

        private LinearLayout.LayoutParams gap(int top) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, top);
            return lp;
        }

        private void draw() {
            page.removeAllViews();
            page.addView(Theme.header(this, "\uD83E\uDD1D " + T.t("\u05D4\u05E4\u05E0\u05D9\u05D5\u05EA \u05D5\u05E2\u05DE\u05DC\u05D5\u05EA")));
            page.addView(Ui.text(this, T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05E9\u05D4\u05D5\u05E4\u05E0\u05D5 \u05DE\u05E9\u05D9\u05E8\u05D5\u05EA \u05D4\u05E4\u05E0\u05D9\u05D4 (\u05DE\u05D9\u05D3\u05E8\u05D2, \u05E9\u05D5\u05EA\u05E3, \u05DE\u05EA\u05E7\u05D9\u05DF\u2026) \u05D5\u05D4\u05EA\u05D7\u05E9\u05D1\u05E0\u05D5\u05EA \u05D0\u05D9\u05EA\u05D5: \u05DC\u05D9\u05D3\u05D9\u05DD, \u05E2\u05E1\u05E7\u05D0\u05D5\u05EA \u05E9\u05D0\u05D5\u05E9\u05E8\u05D5 \u05D5\u05D3\u05DE\u05D9 \u05DE\u05E0\u05D5\u05D9 \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D0\u05D9\u05DD \u05E9\u05DC \u05DB\u05DC \u05DE\u05E7\u05D5\u05E8. \u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7: \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7 \u2190 \uD83E\uDD1D."), 13, Theme.TEXT_SECONDARY, false));
            String[] per = {T.t("\u05D4\u05D7\u05D5\u05D3\u05E9"), T.t("\u05D7\u05D5\u05D3\u05E9 \u05E9\u05E2\u05D1\u05E8"), T.t("\u05D4\u05E9\u05E0\u05D4"), T.t("\u05D4\u05DB\u05DC")};
            LinearLayout chips = new LinearLayout(this);
            for (int i = 0; i < per.length; i++) {
                final int w = i;
                Button bt = i == period ? Theme.primaryButton(this, per[i]) : Theme.secondaryButton(this, per[i]);
                bt.setOnClickListener(v -> { period = w; CallLogger.prefs(this).edit().putInt("ref_period", w).apply(); draw(); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMarginEnd(Ui.dp(this, 3));
                chips.addView(bt, lp);
            }
            page.addView(chips, gap(10));
            long[] rg = range();
            JSONArray src = sources(this);
            if (src.length() == 0) page.addView(Ui.text(this, T.t("\u05E2\u05D5\u05D3 \u05D0\u05D9\u05DF \u05DE\u05E7\u05D5\u05E8\u05D5\u05EA \u05D4\u05E4\u05E0\u05D9\u05D4. \u05D4\u05D5\u05E1\u05E3 \u05DE\u05E7\u05D5\u05E8 (\u05DC\u05DE\u05E9\u05DC \"\u05DE\u05D9\u05D3\u05E8\u05D2\") \u05E2\u05DD \u05EA\u05E0\u05D0\u05D9 \u05D4\u05E2\u05DE\u05DC\u05D4 \u05E9\u05DC\u05D5."), 15, Theme.TEXT_PRIMARY, false), gap(14));
            Set<String> pd = paid(this);
            for (int i = 0; i < src.length(); i++) {
                final JSONObject s = src.optJSONObject(i);
                if (s == null) continue;
                final List<Line> ls = lines(this, s, rg[0], rg[1]);
                double due = 0, done = 0, base = 0;
                for (Line l : ls) { if (pd.contains(l.id)) done += l.fee; else due += l.fee; base += l.base; }
                LinearLayout card = Theme.card(this);
                card.addView(Ui.text(this, "\uD83E\uDD1D " + s.optString("name") + " \u00B7 " + referred(this, s.optString("name")) + T.t(" \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), 18, Theme.TEXT_PRIMARY, true));
                card.addView(Ui.text(this, terms(s) + (s.optString("note").isEmpty() ? "" : "\n" + s.optString("note")), 13, Theme.TEXT_SECONDARY, false));
                card.addView(Ui.text(this, (base > 0 ? T.t("\u05DE\u05D7\u05D6\u05D5\u05E8 \u05E2\u05E1\u05E7\u05D0\u05D5\u05EA: ") + QuoteDb.money(base) + "  \u00B7  " : "") + T.t("\u05DC\u05EA\u05E9\u05DC\u05D5\u05DD: ") + QuoteDb.money(QuoteDb.round(due))
                        + (done > 0 ? "  \u00B7  \u2705 " + T.t("\u05E9\u05D5\u05DC\u05DD: ") + QuoteDb.money(QuoteDb.round(done)) : ""), 16, due > 0 ? Theme.WARNING : Theme.MINT, true));
                if (ls.isEmpty()) card.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05D7\u05D9\u05D5\u05D1\u05D9\u05DD \u05D1\u05EA\u05E7\u05D5\u05E4\u05D4 \u05D4\u05D6\u05D5."), 13, Theme.TEXT_TERTIARY, false));
                for (final Line l : ls) {
                    boolean p = pd.contains(l.id);
                    TextView t = Ui.text(this, (p ? "\u2705 " : "\u25AB\uFE0F ") + l.text + (l.fee > 0 ? "  \u2192  " + QuoteDb.money(l.fee) : ""), 14, p ? Theme.TEXT_TERTIARY : Theme.TEXT_PRIMARY, false);
                    t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
                    t.setOnClickListener(v -> { setPaid(this, java.util.Collections.singletonList(l.id), !pd.contains(l.id)); draw(); });
                    card.addView(t);
                }
                LinearLayout acts = new LinearLayout(this);
                acts.setOrientation(LinearLayout.VERTICAL);
                if (due > 0) {
                    Button all = Theme.primaryButton(this, "\u2705 " + T.t("\u05E1\u05DE\u05DF \u05D4\u05DB\u05DC \u05DB\u05E9\u05D5\u05DC\u05DD"));
                    all.setOnClickListener(v -> {
                        List<String> ids = new ArrayList<>();
                        for (Line l : ls) ids.add(l.id);
                        setPaid(this, ids, true);
                        draw();
                    });
                    acts.addView(all, gap(8));
                }
                LinearLayout row = new LinearLayout(this);
                Button share = Theme.secondaryButton(this, "\uD83D\uDCE4 " + T.t("\u05D3\u05D5\u05D7"));
                share.setOnClickListener(v -> WebLinks.share(this, text(s, ls, rg)));
                Button add = Theme.secondaryButton(this, "\u270D\uFE0F " + T.t("\u05E2\u05E1\u05E7\u05D4"));
                add.setOnClickListener(v -> addDeal(s));
                Button ed = Theme.secondaryButton(this, "\u270F\uFE0F " + T.t("\u05EA\u05E0\u05D0\u05D9\u05DD"));
                ed.setOnClickListener(v -> edit(this, s, n -> draw()));
                for (Button bt : new Button[]{share, add, ed}) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                    lp.setMarginEnd(Ui.dp(this, 3));
                    row.addView(bt, lp);
                }
                acts.addView(row, gap(6));
                card.addView(acts);
                page.addView(card, gap(12));
            }
            Button nw = Theme.secondaryButton(this, "\u2795 " + T.t("\u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 \u05D7\u05D3\u05E9"));
            nw.setOnClickListener(v -> edit(this, null, n -> draw()));
            page.addView(nw, gap(14));
            page.addView(Ui.text(this, T.t("\u05E2\u05E1\u05E7\u05D4 = \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05E9\u05DC \u05DC\u05E7\u05D5\u05D7 \u05DE\u05D5\u05E4\u05E0\u05D4 \u05D1\u05E1\u05D8\u05D8\u05D5\u05E1 \"\u05D0\u05D5\u05E9\u05E8\u05D4\" (\u05DC\u05E4\u05D9 \u05EA\u05D0\u05E8\u05D9\u05DA \u05D4\u05D0\u05D9\u05E9\u05D5\u05E8), \u05D0\u05D5 \u05E2\u05E1\u05E7\u05D4 \u05E9\u05D4\u05D5\u05E1\u05E4\u05EA \u05D9\u05D3\u05E0\u05D9\u05EA (\u270D\uFE0F) \u05DC\u05E2\u05D1\u05D5\u05D3\u05D4 \u05D1\u05DC\u05D9 \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8. \u05D4\u05E7\u05E9\u05D4 \u05E2\u05DC \u05E9\u05D5\u05E8\u05D4 \u05DE\u05E1\u05DE\u05E0\u05EA \u05D0\u05D5\u05EA\u05D4 \u05DB\u05E9\u05D5\u05DC\u05DE\u05D4 / \u05DC\u05D0 \u05E9\u05D5\u05DC\u05DE\u05D4."), 12, Theme.TEXT_TERTIARY, false), gap(10));
        }

        private String text(JSONObject s, List<Line> ls, long[] rg) {
            StringBuilder b = new StringBuilder();
            b.append("\uD83E\uDD1D ").append(T.t("\u05D4\u05EA\u05D7\u05E9\u05D1\u05E0\u05D5\u05EA \u2013 ")).append(s.optString("name")).append("\n");
            if (rg[0] > 0) b.append(DMY.format(new Date(rg[0]))).append(" \u2013 ").append(DMY.format(new Date(Math.min(rg[1], System.currentTimeMillis()) - 1))).append("\n");
            b.append(terms(s)).append("\n\n");
            Set<String> pd = paid(this);
            double due = 0, all = 0;
            for (Line l : ls) {
                b.append(pd.contains(l.id) ? "\u2705 " : "\u2022 ").append(l.text).append(l.fee > 0 ? " \u2192 " + QuoteDb.money(l.fee) : "").append("\n");
                all += l.fee;
                if (!pd.contains(l.id)) due += l.fee;
            }
            b.append("\n").append(T.t("\u05E1\u05D4\"\u05DB: ")).append(QuoteDb.money(QuoteDb.round(all)));
            if (due != all) b.append("\n").append(T.t("\u05E4\u05EA\u05D5\u05D7 \u05DC\u05EA\u05E9\u05DC\u05D5\u05DD: ")).append(QuoteDb.money(QuoteDb.round(due)));
            b.append("\n").append(T.t("(\u05D4\u05E1\u05DB\u05D5\u05DE\u05D9\u05DD \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE)"));
            return b.toString();
        }

        private void addDeal(JSONObject s) {
            final List<String> clients = new ArrayList<>();
            ClientStore cs = Data.get(this);
            int a = col(cs, COL);
            if (a >= 0) for (int r = 0; r < cs.rows.size(); r++) if (cell(cs, r, a).equalsIgnoreCase(s.optString("name"))) clients.add(cs.name(r));
            if (clients.isEmpty()) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05E9\u05D4\u05D5\u05E4\u05E0\u05D5 \u05DE\u05DE\u05E7\u05D5\u05E8 \u05D6\u05D4"), Toast.LENGTH_LONG).show(); return; }
            new AlertDialog.Builder(this).setTitle(T.t("\u05E2\u05E1\u05E7\u05D4 \u05E9\u05DC \u05D0\u05D9\u05D6\u05D4 \u05DC\u05E7\u05D5\u05D7?")).setItems(clients.toArray(new String[0]), (d, w) -> {
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
                final EditText what = field(this, box, T.t("\u05DE\u05D4 \u05D1\u05D5\u05E6\u05E2"), "", false);
                final EditText net = field(this, box, T.t("\u05E1\u05DB\u05D5\u05DD \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE (\u20AA)"), "", true);
                new AlertDialog.Builder(this).setTitle("\u270D\uFE0F " + clients.get(w)).setView(box).setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d2, w2) -> {
                    double v = dbl(net);
                    if (v <= 0) return;
                    JSONArray all = deals(this);
                    try {
                        all.put(new JSONObject().put("id", Long.toString(System.currentTimeMillis(), 36)).put("src", s.optString("name")).put("client", clients.get(w))
                                .put("what", what.getText().toString().trim()).put("net", v).put("at", System.currentTimeMillis()));
                    } catch (Exception ignored) { Err.log(ignored); }
                    CallLogger.prefs(this).edit().putString(DEALS, all.toString()).apply();
                    draw();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
            }).show();
        }
    }
}
