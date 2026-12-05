package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Jobs referred by a contractor platform (Midrag and the like) that takes a commission: the sources and their
 * default %, the source on a quote (remembered for the client), and the report of commissions owed / paid.
 * A commission is owed once the quote is approved; by default on the amount before VAT, after the discount.
 */
public class Referrals extends Activity {
    private static final String KEY = "referrers", BY_CLIENT = "referrer_by_client";

    // ------------------------------------------------------------------ the sources

    static final class Src {
        String name = "";
        double pct;
        boolean vat;
    }

    static List<Src> list(Context c) {
        List<Src> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Src s = new Src();
                s.name = o.optString("n");
                s.pct = o.optDouble("p", 0);
                s.vat = o.optBoolean("v");
                if (!s.name.isEmpty()) out.add(s);
            }
        } catch (Exception ignored) { }
        return out;
    }

    static void save(Context c, List<Src> l) {
        JSONArray a = new JSONArray();
        try { for (Src s : l) a.put(new JSONObject().put("n", s.name).put("p", s.pct).put("v", s.vat)); } catch (Exception ignored) { }
        CallLogger.prefs(c).edit().putString(KEY, a.toString()).apply();
    }

    static Src find(Context c, String name) {
        for (Src s : list(c)) if (s.name.equals(name)) return s;
        return null;
    }

    /** The source last used for this client (by phone, else name). */
    static String forClient(Context c, String name, String phone) {
        try {
            JSONObject m = new JSONObject(CallLogger.prefs(c).getString(BY_CLIENT, "{}"));
            String k = key(name, phone);
            return k.isEmpty() ? "" : m.optString(k);
        } catch (Exception e) { return ""; }
    }

    static void remember(Context c, String name, String phone, String src) {
        String k = key(name, phone);
        if (k.isEmpty()) return;
        try {
            JSONObject m = new JSONObject(CallLogger.prefs(c).getString(BY_CLIENT, "{}"));
            if (src == null || src.isEmpty()) m.remove(k); else m.put(k, src);
            CallLogger.prefs(c).edit().putString(BY_CLIENT, m.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static String key(String name, String phone) {
        String p = phone == null ? "" : phone.replaceAll("\\D", "");
        if (p.length() >= 9) return "p" + p.substring(p.length() - 9);
        return name == null || name.trim().isEmpty() ? "" : "n" + name.trim().toLowerCase(Locale.ROOT);
    }

    interface Picked { void on(String name, double pct, boolean vat); }

    /** Choose the source of a quote: none / a known source / a new one; the % can be changed for this job. */
    static void choose(final Activity a, String current, double curPct, boolean curVat, final Picked cb) {
        final List<Src> l = list(a);
        List<String> names = new ArrayList<>();
        names.add("\u2014 " + T.t("\u05DC\u05DC\u05D0 \u05D4\u05E4\u05E0\u05D9\u05D4"));
        for (Src s : l) names.add("\uD83E\uDD1D " + s.name + "  \u00B7  " + QuoteDb.qty(s.pct) + "%" + (s.vat ? " " + T.t("\u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\"\u05DE") : ""));
        names.add("\u2795 " + T.t("\u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 \u05D7\u05D3\u05E9"));
        new AlertDialog.Builder(a).setTitle("\uD83E\uDD1D " + T.t("\u05D4\u05E4\u05E0\u05D9\u05D4 \u05DE\u2026"))
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    if (w == 0) cb.on("", 0, false);
                    else if (w <= l.size()) { Src s = l.get(w - 1); edit(a, s.name, s.pct, s.vat, false, cb); }
                    else edit(a, "", 0, false, true, cb);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private static void edit(final Activity a, String name, double pct, boolean vat, final boolean isNew, final Picked cb) {
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(Ui.dp(a, 18), Ui.dp(a, 6), Ui.dp(a, 18), 0);
        final EditText n = new EditText(a);
        n.setHint(T.t("\u05E9\u05DD (\u05DC\u05DE\u05E9\u05DC: \u05DE\u05D3\u05E8\u05D2)"));
        n.setText(name);
        n.setEnabled(isNew);
        f.addView(n);
        final EditText p = new EditText(a);
        p.setHint(T.t("\u05E2\u05DE\u05DC\u05D4 \u05D1\u05D0\u05D7\u05D5\u05D6\u05D9\u05DD (\u05DC\u05DE\u05E9\u05DC 10)"));
        p.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        p.setText(pct > 0 ? QuoteDb.qty(pct) : "");
        f.addView(p);
        final CheckBox v = new CheckBox(a);
        v.setText(T.t("\u05D4\u05E2\u05DE\u05DC\u05D4 \u05E2\u05DC \u05D4\u05E1\u05DB\u05D5\u05DD \u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\"\u05DE (\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC: \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE)"));
        v.setChecked(vat);
        f.addView(v);
        final CheckBox def = new CheckBox(a);
        def.setText(T.t("\u05DC\u05E9\u05DE\u05D5\u05E8 \u05DB\u05D1\u05E8\u05D9\u05E8\u05EA \u05D4\u05DE\u05D7\u05D3\u05DC \u05E9\u05DC \u05D4\u05DE\u05E7\u05D5\u05E8"));
        def.setChecked(isNew);
        f.addView(def);
        new AlertDialog.Builder(a).setTitle("\uD83E\uDD1D " + (isNew ? T.t("\u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 \u05D7\u05D3\u05E9") : name)).setView(f)
                .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), (d, w) -> {
                    String nm = n.getText().toString().trim();
                    if (nm.isEmpty()) return;
                    double pc = QuoteActivity.parse(p.getText().toString(), 0);
                    if (def.isChecked() || isNew) {
                        List<Src> l = list(a);
                        Src s = null;
                        for (Src x : l) if (x.name.equals(nm)) s = x;
                        if (s == null) { s = new Src(); s.name = nm; l.add(s); }
                        s.pct = pc;
                        s.vat = v.isChecked();
                        save(a, l);
                    }
                    cb.on(nm, pc, v.isChecked());
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    // ------------------------------------------------------------------ the report

    private LinearLayout page;
    private int period = 1;   // 0 this month, 1 last 3 months, 2 this year, 3 all
    private static final String[] PERIODS = {"\u05D4\u05D7\u05D5\u05D3\u05E9", "3 \u05D7\u05D5\u05D3\u05E9\u05D9\u05DD", "\u05D4\u05E9\u05E0\u05D4", "\u05D4\u05DB\u05DC"};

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
        show(null);
    }

    private long since() {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0);
        k.set(Calendar.MINUTE, 0);
        k.set(Calendar.SECOND, 0);
        k.set(Calendar.DAY_OF_MONTH, 1);
        if (period == 0) return k.getTimeInMillis();
        if (period == 1) { k.add(Calendar.MONTH, -2); return k.getTimeInMillis(); }
        if (period == 2) { k.set(Calendar.MONTH, 0); return k.getTimeInMillis(); }
        return 0;
    }

    /** Approved quotes with a source, in the period; and quotes still waiting (sent / draft) with one. */
    private List<QuoteDb.Quote> approved(String src) {
        List<QuoteDb.Quote> out = new ArrayList<>();
        long from = since();
        for (QuoteDb.Quote q : QuoteDb.get(this).all()) {
            if (q.referrer.isEmpty() || !"Approved".equals(q.status)) continue;
            if (src != null && !src.equals(q.referrer)) continue;
            long at = q.approvedAt > 0 ? q.approvedAt : q.updated;
            if (at >= from) out.add(q);
        }
        java.util.Collections.sort(out, (x, y) -> Long.compare(y.approvedAt, x.approvedAt));
        return out;
    }

    private static String day(long t) {
        return t <= 0 ? "" : new SimpleDateFormat("dd/MM/yy", Locale.US).format(new Date(t));
    }

    /** src null = all the sources; else that source's quotes. */
    private void show(final String src) {
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83E\uDD1D " + (src == null ? T.t("\u05E2\u05DE\u05DC\u05D5\u05EA \u05D4\u05E4\u05E0\u05D9\u05D4") : src)));
        page.addView(Ui.text(this, T.t("\u05E2\u05D1\u05D5\u05D3\u05D5\u05EA \u05E9\u05D4\u05D2\u05D9\u05E2\u05D5 \u05D3\u05E8\u05DA \u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 (\u05DE\u05D3\u05E8\u05D2 \u05D5\u05DB\u05D3'): \u05D4\u05E2\u05DE\u05DC\u05D4 \u05E0\u05E1\u05E4\u05E8\u05EA \u05DB\u05E9\u05D4\u05D4\u05E6\u05E2\u05D4 \u05DE\u05D0\u05D5\u05E9\u05E8\u05EA. \u05DE\u05E1\u05DE\u05E0\u05D9\u05DD \u05DE\u05D4 \u05E9\u05D5\u05DC\u05DD."), 13, Theme.TEXT_SECONDARY, false));
        LinearLayout per = new LinearLayout(this);
        for (int i = 0; i < PERIODS.length; i++) {
            final int k = i;
            Button bt = k == period ? Theme.primaryButton(this, T.t(PERIODS[i])) : Theme.secondaryButton(this, T.t(PERIODS[i]));
            bt.setOnClickListener(v -> { period = k; show(src); });
            per.addView(bt, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        page.addView(per);

        List<QuoteDb.Quote> qs = approved(src);
        double owed = 0, paid = 0, sales = 0;
        Map<String, double[]> by = new LinkedHashMap<>();   // source -> {jobs, sales, commission, paid}
        for (QuoteDb.Quote q : qs) {
            double cm = q.commission();
            sales += q.net();
            if (q.refPaid > 0) paid += cm; else owed += cm;
            double[] x = by.get(q.referrer);
            if (x == null) by.put(q.referrer, x = new double[4]);
            x[0]++; x[1] += q.net(); x[2] += cm; if (q.refPaid > 0) x[3] += cm;
        }
        LinearLayout sum = Ui.card(this);
        sum.addView(Ui.text(this, T.t("\u05DC\u05EA\u05E9\u05DC\u05D5\u05DD: ") + QuoteDb.money(QuoteDb.round(owed)), 20, owed > 0 ? Theme.WARNING : Theme.MINT, true));
        sum.addView(Ui.text(this, T.t("\u05E9\u05D5\u05DC\u05DD: ") + QuoteDb.money(QuoteDb.round(paid)) + "   \u00B7   " + qs.size() + T.t(" \u05E2\u05D1\u05D5\u05D3\u05D5\u05EA") + "   \u00B7   " + T.t("\u05D4\u05D9\u05E7\u05E3 \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE: ") + QuoteDb.money(QuoteDb.round(sales)), 13, Theme.TEXT_SECONDARY, false));
        page.addView(sum, Ui.cardParams(this));

        if (src == null) {
            if (by.isEmpty()) page.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05E2\u05D1\u05D5\u05D3\u05D5\u05EA \u05DE\u05D0\u05D5\u05E9\u05E8\u05D5\u05EA \u05E2\u05DD \u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 \u05D1\u05EA\u05E7\u05D5\u05E4\u05D4 \u05D4\u05D6\u05D5. \u05D1\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8: \"\uD83E\uDD1D \u05D4\u05E4\u05E0\u05D9\u05D4 \u05DE\u2026\"."), 14, Theme.TEXT_SECONDARY, false));
            for (Map.Entry<String, double[]> e : by.entrySet()) {
                final String name = e.getKey();
                double[] x = e.getValue();
                double left = x[2] - x[3];
                page.addView(Ui.rowCard(this, "\uD83E\uDD1D " + name, (int) x[0] + T.t(" \u05E2\u05D1\u05D5\u05D3\u05D5\u05EA \u00B7 \u05D4\u05D9\u05E7\u05E3 ") + QuoteDb.money(QuoteDb.round(x[1])) + "\n"
                                + T.t("\u05E2\u05DE\u05DC\u05D4 ") + QuoteDb.money(QuoteDb.round(x[2])) + T.t(" \u00B7 \u05E9\u05D5\u05DC\u05DD ") + QuoteDb.money(QuoteDb.round(x[3])),
                        left > 0.005 ? T.t("\u05DC\u05EA\u05E9\u05DC\u05D5\u05DD ") + QuoteDb.money(QuoteDb.round(left)) : "\u2713 " + T.t("\u05E9\u05D5\u05DC\u05DD"), left > 0.005 ? Theme.WARNING : Theme.MINT,
                        v -> show(name)), Ui.cardParams(this));
            }
            Button sources = Theme.secondaryButton(this, "\u2699\uFE0F " + T.t("\u05DE\u05E7\u05D5\u05E8\u05D5\u05EA \u05D4\u05E4\u05E0\u05D9\u05D4 \u05D5\u05D0\u05D7\u05D5\u05D6\u05D9\u05DD"));
            sources.setOnClickListener(v -> manage());
            page.addView(sources);
        } else {
            for (final QuoteDb.Quote q : qs) {
                String sub = day(q.approvedAt) + " \u00B7 " + q.clientName + (q.title.isEmpty() ? "" : " \u00B7 " + q.title) + "\n"
                        + QuoteDb.money(q.net()) + T.t(" \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE") + " \u00B7 " + QuoteDb.qty(q.refPct) + "%" + (q.refVat ? T.t(" \u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\"\u05DE") : "")
                        + " = " + QuoteDb.money(q.commission());
                page.addView(Ui.rowCard(this, T.t("\u05D4\u05E6\u05E2\u05D4 ") + q.id, sub, q.refPaid > 0 ? "\u2713 " + T.t("\u05E9\u05D5\u05DC\u05DD ") + day(q.refPaid) : T.t("\u05DC\u05EA\u05E9\u05DC\u05D5\u05DD"),
                        q.refPaid > 0 ? Theme.MINT : Theme.WARNING, v -> togglePaid(q, src)), Ui.cardParams(this));
            }
            if (owed > 0) {
                Button all = Theme.primaryButton(this, "\u2713 " + T.t("\u05E1\u05DE\u05DF \u05D4\u05DB\u05DC \u05DB\u05E9\u05D5\u05DC\u05DD") + " (" + QuoteDb.money(QuoteDb.round(owed)) + ")");
                all.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage(T.t("\u05DC\u05E1\u05DE\u05DF \u05D0\u05EA \u05DB\u05DC \u05D4\u05E2\u05DE\u05DC\u05D5\u05EA \u05DC") + src + T.t(" \u05D1\u05EA\u05E7\u05D5\u05E4\u05D4 \u05DB\u05E9\u05D5\u05DC\u05DE\u05D5?"))
                        .setPositiveButton(T.t("\u05E1\u05DE\u05DF"), (d, w) -> {
                            long now = System.currentTimeMillis();
                            for (QuoteDb.Quote q : qs) if (q.refPaid == 0) { QuoteDb.Quote f = QuoteDb.get(this).load(q.id); f.refPaid = now; QuoteDb.get(this).save(f); }
                            show(src);
                        }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show());
                page.addView(all);
            }
            Button back = Theme.secondaryButton(this, "\u2039 " + T.t("\u05DB\u05DC \u05D4\u05DE\u05E7\u05D5\u05E8\u05D5\u05EA"));
            back.setOnClickListener(v -> show(null));
            page.addView(back);
        }
        LinearLayout out = new LinearLayout(this);
        final double fOwed = owed, fPaid = paid;
        Button share = Theme.secondaryButton(this, "\uD83D\uDCE4 " + T.t("\u05E9\u05EA\u05E3 \u05D3\u05D5\u05D7"));
        share.setOnClickListener(v -> WebLinks.share(this, text(src, qs, fOwed, fPaid)));
        Button csv = Theme.secondaryButton(this, "\uD83D\uDCCA Excel");
        csv.setOnClickListener(v -> csv(src, qs));
        out.addView(share, new LinearLayout.LayoutParams(0, -2, 1f));
        out.addView(csv, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(out);
    }

    private void togglePaid(final QuoteDb.Quote q, final String src) {
        new AlertDialog.Builder(this).setTitle(T.t("\u05D4\u05E6\u05E2\u05D4 ") + q.id + " \u00B7 " + QuoteDb.money(q.commission()))
                .setItems(new String[]{q.refPaid > 0 ? "\u21A9 " + T.t("\u05E1\u05DE\u05DF \u05DB\u05DC\u05D0 \u05E9\u05D5\u05DC\u05DD") : "\u2713 " + T.t("\u05E1\u05DE\u05DF \u05DB\u05E9\u05D5\u05DC\u05DD"), "\uD83D\uDCC4 " + T.t("\u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05D4\u05E6\u05E2\u05D4")}, (d, w) -> {
                    if (w == 1) { startActivity(new Intent(this, QuoteActivity.class).putExtra(QuoteActivity.EXTRA_QUOTE, q.id)); return; }
                    QuoteDb.Quote f = QuoteDb.get(this).load(q.id);
                    f.refPaid = f.refPaid > 0 ? 0 : System.currentTimeMillis();
                    QuoteDb.get(this).save(f);
                    show(src);
                }).show();
    }

    private String text(String src, List<QuoteDb.Quote> qs, double owed, double paid) {
        StringBuilder s = new StringBuilder("\uD83E\uDD1D " + T.t("\u05E2\u05DE\u05DC\u05D5\u05EA \u05D4\u05E4\u05E0\u05D9\u05D4") + (src == null ? "" : " \u2013 " + src) + " \u00B7 " + T.t(PERIODS[period]) + "\n\n");
        for (QuoteDb.Quote q : qs) {
            s.append(day(q.approvedAt)).append(" \u00B7 ").append(q.referrer).append(" \u00B7 ").append(T.t("\u05D4\u05E6\u05E2\u05D4 ")).append(q.id).append(" \u00B7 ").append(q.clientName)
                    .append(" \u00B7 ").append(QuoteDb.money(q.net())).append(" \u00B7 ").append(QuoteDb.qty(q.refPct)).append("% = ").append(QuoteDb.money(q.commission()))
                    .append(q.refPaid > 0 ? " \u2713 " + T.t("\u05E9\u05D5\u05DC\u05DD") : "").append("\n");
        }
        s.append("\n").append(T.t("\u05DC\u05EA\u05E9\u05DC\u05D5\u05DD: ")).append(QuoteDb.money(QuoteDb.round(owed))).append("\n").append(T.t("\u05E9\u05D5\u05DC\u05DD: ")).append(QuoteDb.money(QuoteDb.round(paid)));
        return s.toString();
    }

    /** A CSV (opens in Excel, Hebrew kept by the BOM). */
    private void csv(String src, List<QuoteDb.Quote> qs) {
        try {
            StringBuilder s = new StringBuilder("\uFEFF");
            s.append(T.t("\u05EA\u05D0\u05E8\u05D9\u05DA \u05D0\u05D9\u05E9\u05D5\u05E8,\u05DE\u05E7\u05D5\u05E8,\u05D4\u05E6\u05E2\u05D4,\u05DC\u05E7\u05D5\u05D7,\u05E0\u05D5\u05E9\u05D0,\u05E1\u05DB\u05D5\u05DD \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE,\u05D0\u05D7\u05D5\u05D6,\u05E2\u05DC,\u05E2\u05DE\u05DC\u05D4,\u05E9\u05D5\u05DC\u05DD")).append("\r\n");
            for (QuoteDb.Quote q : qs) {
                s.append(day(q.approvedAt)).append(',').append(cell(q.referrer)).append(',').append(q.id).append(',').append(cell(q.clientName)).append(',').append(cell(q.title))
                        .append(',').append(String.format(Locale.US, "%.2f", q.net())).append(',').append(QuoteDb.qty(q.refPct)).append(',')
                        .append(q.refVat ? T.t("\u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\"\u05DE") : T.t("\u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE")).append(',').append(String.format(Locale.US, "%.2f", q.commission()))
                        .append(',').append(q.refPaid > 0 ? day(q.refPaid) : "").append("\r\n");
            }
            File dir = new File(getCacheDir(), "share");
            dir.mkdirs();
            File f = new File(dir, "referral-commissions.csv");
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.toString().getBytes(StandardCharsets.UTF_8)); }
            Uri u = FilesProvider.uriFor(f);
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, T.t("\u05D3\u05D5\u05D7 \u05E2\u05DE\u05DC\u05D5\u05EA")));
        } catch (Exception e) {
            Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private static String cell(String v) {
        String s = v == null ? "" : v.replace("\"", "\"\"");
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s + "\"" : s;
    }

    /** The sources and their default %. */
    private void manage() {
        final List<Src> l = list(this);
        List<String> names = new ArrayList<>();
        for (Src s : l) names.add("\uD83E\uDD1D " + s.name + "  \u00B7  " + QuoteDb.qty(s.pct) + "%" + (s.vat ? " " + T.t("\u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\"\u05DE") : ""));
        names.add("\u2795 " + T.t("\u05DE\u05E7\u05D5\u05E8 \u05D4\u05E4\u05E0\u05D9\u05D4 \u05D7\u05D3\u05E9"));
        new AlertDialog.Builder(this).setTitle(T.t("\u05DE\u05E7\u05D5\u05E8\u05D5\u05EA \u05D4\u05E4\u05E0\u05D9\u05D4"))
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    if (w == l.size()) edit(this, "", 0, false, true, (n, p, v) -> show(null));
                    else {
                        final Src s = l.get(w);
                        new AlertDialog.Builder(this).setTitle(s.name)
                                .setItems(new String[]{"\u270F\uFE0F " + T.t("\u05E9\u05E0\u05D4 \u05D0\u05D7\u05D5\u05D6"), "\uD83D\uDDD1 " + T.t("\u05DE\u05D7\u05E7 \u05DE\u05E7\u05D5\u05E8")}, (d2, w2) -> {
                                    if (w2 == 0) edit(this, s.name, s.pct, s.vat, false, (n, p, v) -> {
                                        List<Src> l2 = list(this);
                                        for (Src x : l2) if (x.name.equals(n)) { x.pct = p; x.vat = v; }
                                        save(this, l2);
                                        show(null);
                                    });
                                    else { l.remove(s); save(this, l); show(null); }
                                }).show();
                    }
                }).show();
    }
}
