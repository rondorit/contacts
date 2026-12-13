package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * \uD83E\uDDFE Invoices & bookkeeping: the documents issued (Morning), payments / debts, expenses (with a receipt photo read by AI),
 * a monthly / bi-monthly report (income, expenses, VAT, profit per client) with export for the accountant, and the
 * connection to Morning (managers).
 */
public class AcctActivity extends Activity {
    private static final String[] TABS = {"\uD83E\uDDFE \u05DE\u05E1\u05DE\u05DB\u05D9\u05DD", "\uD83D\uDCB8 \u05D4\u05D5\u05E6\u05D0\u05D5\u05EA", "\uD83D\uDCCA \u05D3\u05D5\u05D7\u05D5\u05EA", "\u2699\uFE0F \u05D7\u05D9\u05D1\u05D5\u05E8"};
    private static final String[] CATS = {"\u05E6\u05D9\u05D5\u05D3 \u05D5\u05D7\u05D5\u05DE\u05E8\u05D9\u05DD", "\u05E7\u05D1\u05DC\u05E0\u05D9 \u05DE\u05E9\u05E0\u05D4", "\u05E8\u05DB\u05D1 \u05D5\u05D3\u05DC\u05E7", "\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05D5\u05D8\u05DC\u05E4\u05D5\u05DF", "\u05EA\u05D5\u05DB\u05E0\u05D4 \u05D5\u05DE\u05E0\u05D5\u05D9\u05D9\u05DD", "\u05DE\u05E9\u05E8\u05D3", "\u05D0\u05D7\u05E8"};
    private static final String PHOTO_NEW = "expnew";
    private int tab = 0, filter = 0, period = 0;   // filter: open / paid / all; period: months back from now
    private boolean biMonth = false;
    private String search = "";
    private LinearLayout page, body;
    private final List<Map<String, Object>> invs = new ArrayList<>();
    private final List<Map<String, Object>> exps = new ArrayList<>();
    private Map<String, Object> cfg;
    private boolean loaded;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modules.gate(this, Modules.ACCT)) return;
        setTitle(T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05D5\u05D4\u05E0\u05D4\u05DC\u05EA \u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA"));
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 60));
        ScrollView sv = new ScrollView(this);
        sv.addView(page);
        setContentView(sv);
        He.rtl(this);
        tab = getIntent().getIntExtra("tab", 0);
        if (!Sync.on()) {
            page.addView(Theme.header(this, T.t("\uD83E\uDDFE \u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA")));
            page.addView(Ui.text(this, T.t("\u05D4\u05E4\u05E7\u05EA \u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05E2\u05D5\u05D1\u05E8\u05EA \u05D3\u05E8\u05DA \u05D4\u05E9\u05E8\u05EA \u05E9\u05DC \u05E2\u05E0\u05DF \u05D4\u05E6\u05D5\u05D5\u05EA. \u05D4\u05EA\u05D7\u05D1\u05E8 \u05DC\u05E2\u05E0\u05DF (\u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF) \u05D5\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1."), 15, Theme.TEXT_SECONDARY, false));
            return;
        }
        load();
    }

    private boolean mgr() {
        return Acct.manager();
    }

    private void load() {
        Query q = Cloud.col("invoices");
        if (mgr()) q = q.orderBy("at", Query.Direction.DESCENDING).limit(500);
        else q = q.whereEqualTo("by", Cloud.user() == null ? "-" : Cloud.user().getUid()).limit(300);
        q.get().addOnSuccessListener(qs -> {
            invs.clear();
            for (DocumentSnapshot d : qs.getDocuments()) { Map<String, Object> m = d.getData(); if (m != null) { m.put("mid", d.getId()); invs.add(m); } }
            Collections.sort(invs, (x, y) -> Double.compare(Acct.d(y, "at"), Acct.d(x, "at")));
            loaded = true;
            render();
        }).addOnFailureListener(e -> { loaded = true; render(); toast(String.valueOf(e.getMessage())); });
        if (mgr()) {
            Cloud.col("expenses").orderBy("date", Query.Direction.DESCENDING).limit(800).get().addOnSuccessListener(qs -> {
                exps.clear();
                for (DocumentSnapshot d : qs.getDocuments()) { Map<String, Object> m = d.getData(); if (m != null) { m.put("id", d.getId()); exps.add(m); } }
                render();
            });
            Cloud.col("acct").document("cfg").get().addOnSuccessListener(d -> { cfg = d.exists() ? d.getData() : null; render(); });
        }
        render();
    }

    private void render() {
        page.removeAllViews();
        page.addView(Theme.header(this, T.t("\uD83E\uDDFE \u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05D5\u05D4\u05E0\u05D4\u05DC\u05EA \u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA")));
        if (mgr() && cfg != null && "sandbox".equals(Acct.s(cfg, "env")) && Boolean.TRUE.equals(cfg.get("ok")))
            page.addView(Ui.text(this, T.t("\u26A0\uFE0F \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05E1\u05D1\u05D9\u05D1\u05EA \u05D4\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05E9\u05DC \u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2 \u2013 \u05D4\u05DE\u05E1\u05DE\u05DB\u05D9\u05DD \u05D0\u05D9\u05E0\u05DD \u05D0\u05DE\u05D9\u05EA\u05D9\u05D9\u05DD"), 13, Theme.WARNING, true));
        else if (mgr() && (cfg == null || !Boolean.TRUE.equals(cfg.get("ok"))) && loaded)
            page.addView(Ui.text(this, T.t("\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2 \u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05E2\u05D3\u05D9\u05D9\u05DF \u2013 \u05DC\u05E9\u05D5\u05E0\u05D9\u05EA \u2699\uFE0F \u05D7\u05D9\u05D1\u05D5\u05E8") + (cfg != null && !Acct.s(cfg, "err").isEmpty() ? " (" + Acct.errHe(Acct.s(cfg, "err")) + ")" : ""), 13, Theme.WARNING, true));
        LinearLayout tabs = new LinearLayout(this);
        int n = mgr() ? TABS.length : 1;
        for (int i = 0; i < n; i++) {
            final int f = i;
            tabs.addView(pill(T.t(TABS[i]), i == tab, v -> { tab = f; render(); }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        page.addView(tabs);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        page.addView(body);
        if (!loaded) { body.addView(Ui.text(this, T.t("\u05D8\u05D5\u05E2\u05DF\u2026"), 14, Theme.TEXT_SECONDARY, false)); return; }
        if (tab == 0) docs();
        else if (tab == 1) expenses();
        else if (tab == 2) report();
        else settings();
    }

    private TextView pill(String s, boolean on, View.OnClickListener l) {
        TextView t = Theme.text(this, s, 13, on ? Theme.MINT : Theme.TEXT_SECONDARY, on ? 1 : 0);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 9), Ui.dp(this, 4), Ui.dp(this, 9));
        t.setBackground(Theme.pillBg(this, on ? Theme.MINT_CONTAINER : Theme.SURFACE_RAISED));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        t.setLayoutParams(lp);
        return t;
    }

    /** One dense row: title + details on the right side, amount + status on the left (one tap = the actions). */
    private View row(String title, String sub, String amount, String badge, int badgeColor, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        r.setBackground(Theme.cardBg(this));
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = Theme.text(this, title, 15, Theme.TEXT_PRIMARY, 1);
        t1.setSingleLine(true);
        t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
        txt.addView(t1);
        if (sub != null && !sub.isEmpty()) {
            TextView t2 = Theme.text(this, sub, 12, Theme.TEXT_SECONDARY, 0);
            t2.setSingleLine(true);
            t2.setEllipsize(android.text.TextUtils.TruncateAt.END);
            txt.addView(t2);
        }
        r.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setGravity(Gravity.END);
        side.addView(Theme.text(this, amount, 15, Theme.TEXT_PRIMARY, 1));
        if (badge != null && !badge.isEmpty()) side.addView(Theme.badge(this, badge, badgeColor));
        r.addView(side);
        r.setOnClickListener(l);
        r.setForeground(Theme.pressable(this, null));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 4);
        r.setLayoutParams(lp);
        return r;
    }

    private static boolean overdue(Map<String, Object> m) {
        return "open".equals(Acct.s(m, "status")) && System.currentTimeMillis() - Acct.d(m, "at") > 30L * 86400000L;
    }

    private static String day(Map<String, Object> m) {
        String d = Acct.s(m, "date");
        return d.length() == 10 ? d.substring(8) + "/" + d.substring(5, 7) + "/" + d.substring(2, 4) : d;
    }

    // ------------------------------------------------------------------ documents

    private void docs() {
        double debt = 0, month = 0;
        int open = 0, late = 0;
        String ym = new SimpleDateFormat("yyyy-MM", Locale.US).format(new Date());
        for (Map<String, Object> m : invs) {
            if ("open".equals(Acct.s(m, "status"))) { open++; debt += Acct.d(m, "total"); if (overdue(m)) late++; }
            long t = (long) Acct.d(m, "type");
            if (Acct.s(m, "date").startsWith(ym) && income(t)) month += Acct.d(m, "net");
        }
        List<View> tools = new ArrayList<>();
        tools.add(Ui.tile(this, "\u2795", T.t("\u05DE\u05E1\u05DE\u05DA \u05D7\u05D3\u05E9"), T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA / \u05E7\u05D1\u05DC\u05D4"), Ui.MUTED, v -> newDoc()));
        tools.add(Ui.tile(this, "\uD83D\uDD04", T.t("\u05E8\u05E2\u05E0\u05D5\u05DF \u05EA\u05E9\u05DC\u05D5\u05DE\u05D9\u05DD"), T.t("\u05DE\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2"), Ui.MUTED, v -> refresh()));
        if (Modules.on(this, Modules.QUOTES))
            tools.add(Ui.tile(this, "\uD83D\uDCB0", T.t("\u05DE\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8"), T.t("\u05E9\u05D0\u05D5\u05E9\u05E8\u05D4"), Ui.MUTED, v -> fromQuote()));
        Ui.grid(this, body, tools, 3);
        List<View> st = new ArrayList<>();
        st.add(Ui.stat(this, "\uD83D\uDCC2", QuoteDb.money(debt), open + T.t(" \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u05DC\u05EA\u05E9\u05DC\u05D5\u05DD"), late > 0 ? Ui.RED : Ui.PRIMARY, v -> { filter = 0; render(); }));
        st.add(Ui.stat(this, "\uD83D\uDCC8", QuoteDb.money(month), T.t("\u05D4\u05DB\u05E0\u05E1\u05D5\u05EA \u05D4\u05D7\u05D5\u05D3\u05E9 (\u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE)"), Ui.GREEN, v -> { tab = 2; period = 0; biMonth = false; render(); }));
        Ui.grid(this, body, st, 2);
        if (late > 0) body.addView(Ui.text(this, "\u23F0 " + late + T.t(" \u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u05DE\u05E2\u05DC 30 \u05D9\u05D5\u05DD \u2013 \u05D4\u05E7\u05E9 \u05DC\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05EA\u05E9\u05DC\u05D5\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), 13, Ui.RED, true));

        LinearLayout f = new LinearLayout(this);
        String[] fl = {T.t("\u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), T.t("\u05E9\u05D5\u05DC\u05DE\u05D5"), T.t("\u05D4\u05DB\u05DC")};
        for (int i = 0; i < fl.length; i++) {
            final int k = i;
            f.addView(pill(fl[i], i == filter, v -> { filter = k; render(); }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        body.addView(f);
        final EditText q = new EditText(this);
        q.setHint(T.t("\uD83D\uDD0D \u05D7\u05D9\u05E4\u05D5\u05E9 \u05DC\u05E7\u05D5\u05D7 / \u05DE\u05E1\u05E4\u05E8"));
        q.setText(search);
        q.setSingleLine(true);
        Ui.styleField(q);
        body.addView(q);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list);
        final Runnable fill = () -> {
            list.removeAllViews();
            int shown = 0;
            for (final Map<String, Object> m : invs) {
                String stt = Acct.s(m, "status");
                if (filter == 0 && !"open".equals(stt)) continue;
                if (filter == 1 && !"paid".equals(stt)) continue;
                String cn = Acct.s(Acct.client(m), "name");
                if (!search.isEmpty() && !(cn.contains(search) || Acct.s(m, "num").contains(search) || Acct.s(m, "title").contains(search))) continue;
                long t = (long) Acct.d(m, "type");
                String badge = "open".equals(stt) ? (overdue(m) ? T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8") : T.t("\u05E4\u05EA\u05D5\u05D7\u05D4")) : "paid".equals(stt) ? T.t("\u05E9\u05D5\u05DC\u05DD") : "credit".equals(stt) ? T.t("\u05D6\u05D9\u05DB\u05D5\u05D9") : "canceled".equals(stt) ? T.t("\u05D1\u05D5\u05D8\u05DC") : stt;
                int col = "open".equals(stt) ? (overdue(m) ? Ui.RED : Ui.ORANGE) : "paid".equals(stt) ? Ui.GREEN : Ui.MUTED;
                list.addView(row(Acct.typeIcon(t) + " " + cn, Acct.typeName(t) + " " + Acct.s(m, "num") + " \u00B7 " + day(m)
                                + ("sandbox".equals(Acct.s(m, "env")) ? T.t(" \u00B7 \u05D1\u05D3\u05D9\u05E7\u05D4") : "") + (Acct.s(m, "alloc").isEmpty() ? "" : T.t(" \u00B7 \u05D4\u05E7\u05E6\u05D0\u05D4 \u2713")),
                        QuoteDb.money(Acct.d(m, "total")), badge, col, v -> docActions(m)));
                if (++shown >= 200) break;
            }
            if (shown == 0) list.addView(Ui.text(this, invs.isEmpty() ? T.t("\u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0 \u05D4\u05D5\u05E4\u05E7\u05D5 \u05DE\u05E1\u05DE\u05DB\u05D9\u05DD. \u2795 \u05DE\u05E1\u05DE\u05DA \u05D7\u05D3\u05E9, \u05D0\u05D5 \"\uD83E\uDDFE \u05D4\u05E4\u05E7 \u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA\" \u05DE\u05EA\u05D5\u05DA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 / \u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA.") : T.t("\u05D0\u05D9\u05DF \u05DE\u05E1\u05DE\u05DB\u05D9\u05DD \u05D1\u05E1\u05D9\u05E0\u05D5\u05DF \u05D4\u05D6\u05D4"), 14, Theme.TEXT_SECONDARY, false));
        };
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { search = s.toString().trim(); fill.run(); }
        });
        fill.run();
    }

    private static boolean income(long t) {
        return t == Acct.T_INVOICE || t == Acct.T_INV_RECEIPT || t == Acct.T_CREDIT;
    }

    private void docActions(final Map<String, Object> m) {
        final boolean open = "open".equals(Acct.s(m, "status"));
        final long t = (long) Acct.d(m, "type");
        List<String> o = new ArrayList<>();
        final List<Runnable> r = new ArrayList<>();
        o.add(T.t("\uD83D\uDCC4 \u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05DE\u05E1\u05DE\u05DA")); r.add(() -> Acct.open(this, m));
        o.add(T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")); r.add(() -> Acct.whatsapp(this, m, false));
        o.add(T.t("\u2709\uFE0F \u05E9\u05DC\u05D7 \u05D1\u05DE\u05D9\u05D9\u05DC")); r.add(() -> Acct.email(this, m));
        if (open) {
            o.add(T.t("\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05EA\u05E9\u05DC\u05D5\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")); r.add(() -> Acct.whatsapp(this, m, true));
            o.add(T.t("\uD83D\uDCB5 \u05E7\u05D1\u05DC\u05D4 \u05E2\u05DC \u05D4\u05EA\u05E9\u05DC\u05D5\u05DD")); r.add(() -> {
                Acct.Draft d = draftOf(m);
                d.fixedType = Acct.T_RECEIPT;
                d.amount = Acct.d(m, "total");
                Acct.issue(this, d, this::load);
            });
            if (mgr()) { o.add(T.t("\u2713 \u05E1\u05DE\u05DF \u05DB\u05E9\u05D5\u05DC\u05DD (\u05D1\u05DC\u05D9 \u05E7\u05D1\u05DC\u05D4)")); r.add(() -> setStatus(m, "paid")); }
        } else if ("paid".equals(Acct.s(m, "status")) && mgr() && "manual".equals(Acct.s(m, "paidVia"))) {
            o.add(T.t("\u21BA \u05D4\u05D7\u05D6\u05E8 \u05DC\u05E4\u05EA\u05D5\u05D7\u05D4")); r.add(() -> setStatus(m, "open"));
        }
        if (t == Acct.T_INVOICE || t == Acct.T_INV_RECEIPT) {
            o.add(T.t("\u21A9\uFE0F \u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA \u05D6\u05D9\u05DB\u05D5\u05D9 (\u05EA\u05D9\u05E7\u05D5\u05DF / \u05D1\u05D9\u05D8\u05D5\u05DC)")); r.add(() -> {
                Acct.Draft d = draftOf(m);
                d.fixedType = Acct.T_CREDIT;
                d.amount = Math.abs(Acct.d(m, "net"));
                d.title = T.t("\u05D6\u05D9\u05DB\u05D5\u05D9 \u05DC") + Acct.typeName(t) + " " + Acct.s(m, "num");
                Acct.issue(this, d, this::load);
            });
        }
        new AlertDialog.Builder(this).setTitle(Acct.typeName(t) + " " + Acct.s(m, "num") + " \u00B7 " + QuoteDb.money(Acct.d(m, "total")))
                .setItems(o.toArray(new String[0]), (d, w) -> r.get(w).run()).show();
    }

    private Acct.Draft draftOf(Map<String, Object> m) {
        Map<String, Object> c = Acct.client(m);
        Acct.Draft d = new Acct.Draft();
        d.name = Acct.s(c, "name");
        d.phone = Acct.s(c, "phone");
        d.email = Acct.s(c, "email");
        d.taxId = Acct.s(c, "taxId");
        d.title = Acct.s(m, "title");
        d.linked = Acct.s(m, "mid");
        return d;
    }

    private void setStatus(Map<String, Object> m, String st) {
        Map<String, Object> u = new HashMap<>();
        u.put("status", st);
        u.put("paidAt", "paid".equals(st) ? System.currentTimeMillis() : 0);
        u.put("paidVia", "paid".equals(st) ? "manual" : "");
        Cloud.col("invoices").document(Acct.s(m, "mid")).update(u).addOnSuccessListener(x -> { m.putAll(u); render(); })
                .addOnFailureListener(e -> toast(String.valueOf(e.getMessage())));
    }

    private void newDoc() {
        ClientPick.show(this, "", (name, phone) -> {
            Acct.Draft d = new Acct.Draft();
            d.name = name;
            d.phone = phone;
            Acct.issue(this, d, this::load);
        });
    }

    private void fromQuote() {
        final List<QuoteDb.Quote> qs = new ArrayList<>();
        for (QuoteDb.Quote q : QuoteDb.get(this).all()) if (!"Rejected".equals(q.status) && !q.lines.isEmpty()) qs.add(q);
        if (qs.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8 \u05E2\u05DD \u05E9\u05D5\u05E8\u05D5\u05EA")); return; }
        String[] names = new String[Math.min(qs.size(), 60)];
        for (int i = 0; i < names.length; i++) {
            QuoteDb.Quote q = qs.get(i);
            names[i] = ("Approved".equals(q.status) ? "\u2705 " : "\uD83D\uDCDD ") + q.clientName + " \u00B7 " + q.title + " \u00B7 " + QuoteDb.money(q.total());
        }
        new AlertDialog.Builder(this).setTitle(T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA \u05DE\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8"))
                .setItems(names, (d, w) -> Acct.issue(this, Acct.Draft.of(QuoteDb.get(this).load(qs.get(w).id)), this::load)).show();
    }

    private void refresh() {
        final ProgressDialog pd = ProgressDialog.show(this, null, T.t("\u05D1\u05D5\u05D3\u05E7 \u05EA\u05E9\u05DC\u05D5\u05DE\u05D9\u05DD \u05D1\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2\u2026"), true, false);
        Acct.request("refresh", new HashMap<>(), new Acct.Done() {
            @Override public void ok(DocumentSnapshot d) {
                if (isFinishing()) return;
                pd.dismiss();
                Long n = d.getLong("changed");
                toast(n == null || n == 0 ? T.t("\u05D0\u05D9\u05DF \u05E9\u05D9\u05E0\u05D5\u05D9\u05D9\u05DD") : n + T.t(" \u05DE\u05E1\u05DE\u05DB\u05D9\u05DD \u05E2\u05D5\u05D3\u05DB\u05E0\u05D5"));
                load();
            }
            @Override public void err(String e) { if (isFinishing()) return; pd.dismiss(); toast(Acct.errHe(e)); }
        });
    }

    // ------------------------------------------------------------------ expenses

    private void expenses() {
        List<View> tools = new ArrayList<>();
        tools.add(Ui.tile(this, "\uD83D\uDCF7", T.t("\u05E6\u05DC\u05DD \u05E7\u05D1\u05DC\u05D4"), T.t("AI \u05DE\u05DE\u05DC\u05D0 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D8\u05D9\u05DD"), Ui.MUTED, v -> {
            Media.deleteAll(this, PHOTO_NEW);
            Media.addMenu(this, PHOTO_NEW);
        }));
        tools.add(Ui.tile(this, "\u2795", T.t("\u05D4\u05D5\u05E6\u05D0\u05D4 \u05D9\u05D3\u05E0\u05D9\u05EA"), "", Ui.MUTED, v -> editExpense(null, null)));
        Ui.grid(this, body, tools, 2);
        String ym = new SimpleDateFormat("yyyy-MM", Locale.US).format(new Date());
        double month = 0;
        for (Map<String, Object> m : exps) if (Acct.s(m, "date").startsWith(ym)) month += Acct.d(m, "net");
        body.addView(Ui.text(this, T.t("\u05D4\u05D5\u05E6\u05D0\u05D5\u05EA \u05D4\u05D7\u05D5\u05D3\u05E9 (\u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE): ") + QuoteDb.money(month), 14, Theme.TEXT_PRIMARY, true));
        int shown = 0;
        for (final Map<String, Object> m : exps) {
            String sub = day(m) + " \u00B7 " + T.t(Acct.s(m, "category")) + (Acct.s(m, "client").isEmpty() ? "" : " \u00B7 " + Acct.s(m, "client"))
                    + (Media.photos(this, "exp_" + Acct.s(m, "id")).isEmpty() ? "" : " \u00B7 \uD83D\uDCCE");
            body.addView(row("\uD83D\uDCB8 " + Acct.s(m, "supplier") + (Acct.s(m, "desc").isEmpty() ? "" : " \u2013 " + Acct.s(m, "desc")), sub, QuoteDb.money(Acct.d(m, "total")), null, 0,
                    v -> expActions(m)));
            if (++shown >= 200) break;
        }
        if (exps.isEmpty()) body.addView(Ui.text(this, T.t("\u05E2\u05D3\u05D9\u05D9\u05DF \u05D0\u05D9\u05DF \u05D4\u05D5\u05E6\u05D0\u05D5\u05EA. \u05E6\u05DC\u05DD \u05E7\u05D1\u05DC\u05D4 \u05E9\u05DC \u05E1\u05E4\u05E7 \u2013 \u05D4-AI \u05D9\u05DE\u05DC\u05D0 \u05E1\u05E4\u05E7, \u05EA\u05D0\u05E8\u05D9\u05DA, \u05E1\u05DB\u05D5\u05DD \u05D5\u05DE\u05E2\"\u05DE."), 14, Theme.TEXT_SECONDARY, false));
    }

    private void expActions(final Map<String, Object> m) {
        final String id = Acct.s(m, "id");
        final List<File> ph = Media.photos(this, "exp_" + id);
        List<String> o = new ArrayList<>();
        o.add(T.t("\u270F\uFE0F \u05E2\u05E8\u05D9\u05DB\u05D4"));
        if (!ph.isEmpty()) o.add(T.t("\uD83D\uDDBC\uFE0F \u05E6\u05E4\u05D4 \u05D1\u05E7\u05D1\u05DC\u05D4"));
        o.add(T.t("\uD83D\uDDD1\uFE0F \u05DE\u05D7\u05E7"));
        new AlertDialog.Builder(this).setTitle(Acct.s(m, "supplier")).setItems(o.toArray(new String[0]), (d, w) -> {
            String c = o.get(w);
            if (c.contains("\u270F\uFE0F")) editExpense(m, null);
            else if (c.contains("\uD83D\uDDBC\uFE0F")) {
                try {
                    File dir = new File(getCacheDir(), "share");
                    dir.mkdirs();
                    File cp = new File(dir, "receipt_" + id + ".jpg");
                    try (java.io.InputStream in = new java.io.FileInputStream(ph.get(0)); FileOutputStream o2 = new FileOutputStream(cp)) {
                        byte[] buf = new byte[65536];
                        int k;
                        while ((k = in.read(buf)) > 0) o2.write(buf, 0, k);
                    }
                    startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(FilesProvider.uriFor(cp), "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                } catch (Exception e) { toast(String.valueOf(e.getMessage())); }
            } else new AlertDialog.Builder(this).setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05D4\u05D5\u05E6\u05D0\u05D4?"))
                    .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d2, w2) -> Cloud.col("expenses").document(id).delete().addOnSuccessListener(x -> {
                        Media.deleteAll(this, "exp_" + id);
                        exps.remove(m);
                        render();
                    })).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
        }).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (Media.onResult(this, req, res, data)) {
            List<File> ph = Media.photos(this, PHOTO_NEW);
            if (!ph.isEmpty()) scan(ph.get(ph.size() - 1));
        }
    }

    /** Sends the receipt photo (small JPEG) to the server; the AI answer fills the expense form. */
    private void scan(final File f) {
        final ProgressDialog pd = ProgressDialog.show(this, null, T.t("\u05D4-AI \u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D4\u05E7\u05D1\u05DC\u05D4\u2026"), true, false);
        new Thread(() -> {
            String b64 = null;
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                int s = 1;
                while (Math.max(o.outWidth, o.outHeight) / s > 1600) s *= 2;
                o = new BitmapFactory.Options();
                o.inSampleSize = s;
                Bitmap bm = BitmapFactory.decodeFile(f.getPath(), o);
                int q = 80;
                ByteArrayOutputStream out;
                do {
                    out = new ByteArrayOutputStream();
                    bm.compress(Bitmap.CompressFormat.JPEG, q, out);
                    q -= 15;
                } while (out.size() > 600000 && q > 20);
                b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
            } catch (Throwable e) { /* below */ }
            final String img = b64;
            runOnUiThread(() -> {
                if (img == null) { pd.dismiss(); editExpense(null, null); return; }
                Map<String, Object> m = new HashMap<>();
                m.put("img", img);
                Acct.request("scan", m, new Acct.Done() {
                    @Override public void ok(DocumentSnapshot d) {
                        if (isFinishing()) return;
                        pd.dismiss();
                        @SuppressWarnings("unchecked") Map<String, Object> s = (Map<String, Object>) d.get("scan");
                        editExpense(null, s);
                    }
                    @Override public void err(String e) {
                        if (isFinishing()) return;
                        pd.dismiss();
                        toast(Acct.errHe(e) + T.t(" \u2013 \u05DE\u05DC\u05D0 \u05D9\u05D3\u05E0\u05D9\u05EA"));
                        editExpense(null, null);
                    }
                });
            });
        }).start();
    }

    private EditText field(LinearLayout box, String label, String v, int type) {
        box.addView(Ui.text(this, label, 13, Theme.TEXT_SECONDARY, false));
        EditText e = new EditText(this);
        e.setText(v);
        e.setInputType(type);
        Ui.styleField(e);
        box.addView(e);
        return e;
    }

    private static String money0(double v) {
        return v == 0 ? "" : String.format(Locale.US, "%.2f", v);
    }

    private static double num(EditText e) {
        try { return Double.parseDouble(e.getText().toString().replace(",", "").trim()); } catch (Exception x) { return 0; }
    }

    /** New (old == null, maybe filled from a scanned receipt) or edit. */
    private void editExpense(final Map<String, Object> old, Map<String, Object> scan) {
        final Map<String, Object> src = old != null ? old : scan != null ? scan : new HashMap<>();
        int p = Ui.dp(this, 16);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p / 2, p, 0);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        final EditText date = field(box, T.t("\u05EA\u05D0\u05E8\u05D9\u05DA (\u05E9\u05E0\u05D4-\u05D7\u05D5\u05D3\u05E9-\u05D9\u05D5\u05DD)"), Acct.s(src, "date").isEmpty() ? today : Acct.s(src, "date"), InputType.TYPE_CLASS_DATETIME);
        final EditText sup = field(box, T.t("\u05E1\u05E4\u05E7"), Acct.s(src, "supplier"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText desc = field(box, T.t("\u05DE\u05D4 \u05E0\u05E7\u05E0\u05D4"), Acct.s(src, "desc"), InputType.TYPE_CLASS_TEXT);
        final EditText total = field(box, T.t("\u05E1\u05D4\"\u05DB \u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\"\u05DE"), money0(Acct.d(src, "total")), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText vat = field(box, T.t("\u05DE\u05E2\"\u05DE (0 = \u05E1\u05E4\u05E7 \u05E4\u05D8\u05D5\u05E8 / \u05DC\u05DC\u05D0 \u05DE\u05E2\"\u05DE)"), Acct.d(src, "total") > 0 ? String.format(Locale.US, "%.2f", Acct.d(src, "vat")) : "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final boolean[] vatTouched = {old != null || scan != null};
        total.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (!vatTouched[0]) vat.setText(String.format(Locale.US, "%.2f", QuoteDb.round(num(total) * QuoteDb.VAT / (1 + QuoteDb.VAT))));
            }
        });
        vat.setOnFocusChangeListener((v, has) -> { if (has) vatTouched[0] = true; });
        box.addView(Ui.text(this, T.t("\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4"), 13, Theme.TEXT_SECONDARY, false));
        final Spinner cat = new Spinner(this);
        String[] cn = new String[CATS.length];
        int sel = CATS.length - 1;
        for (int i = 0; i < CATS.length; i++) { cn[i] = T.t(CATS[i]); if (CATS[i].equals(Acct.s(src, "category"))) sel = i; }
        cat.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, cn));
        cat.setSelection(sel);
        Ui.styleSpinner(cat);
        box.addView(cat);
        final EditText client = field(box, T.t("\u05E9\u05D9\u05D9\u05DA \u05DC\u05DC\u05E7\u05D5\u05D7 / \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 (\u05DC\u05E8\u05D5\u05D5\u05D7\u05D9\u05D5\u05EA)"), Acct.s(src, "client"), InputType.TYPE_CLASS_TEXT);
        TextView pick = Theme.text(this, T.t("\uD83D\uDC65 \u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7"), 14, Theme.MINT, 1);
        pick.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        pick.setOnClickListener(v -> ClientPick.show(this, client.getText().toString(), (n, ph) -> client.setText(n)));
        box.addView(pick);
        final EditText taxId = field(box, T.t("\u05D7.\u05E4. / \u05E2.\u05DE. \u05E9\u05DC \u05D4\u05E1\u05E4\u05E7"), Acct.s(src, "taxId"), InputType.TYPE_CLASS_NUMBER);
        final EditText docNum = field(box, T.t("\u05DE\u05E1\u05E4\u05E8 \u05DE\u05E1\u05DE\u05DA"), Acct.s(src, "docNum"), InputType.TYPE_CLASS_TEXT);
        final EditText note = field(box, T.t("\u05D4\u05E2\u05E8\u05D4"), Acct.s(src, "note"), InputType.TYPE_CLASS_TEXT);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        Theme.applyRtl(sv);
        final AlertDialog dlg = new AlertDialog.Builder(this).setTitle(old == null ? (scan != null ? T.t("\uD83D\uDCB8 \u05D4\u05D5\u05E6\u05D0\u05D4 \u05DE\u05D4\u05E7\u05D1\u05DC\u05D4 \u2013 \u05D1\u05D3\u05D5\u05E7 \u05D5\u05E9\u05DE\u05D5\u05E8") : T.t("\uD83D\uDCB8 \u05D4\u05D5\u05E6\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4")) : T.t("\uD83D\uDCB8 \u05E2\u05E8\u05D9\u05DB\u05EA \u05D4\u05D5\u05E6\u05D0\u05D4"))
                .setView(sv).setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), null)
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), (d, w) -> { if (old == null) Media.deleteAll(this, PHOTO_NEW); }).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String dt = date.getText().toString().trim();
            if (!dt.matches("\\d{4}-\\d{2}-\\d{2}")) { date.setError(T.t("\u05DC\u05DE\u05E9\u05DC ") + today); return; }
            double tt = num(total), vv = num(vat);
            if (tt <= 0) { total.setError(T.t("\u05D7\u05E1\u05E8 \u05E1\u05DB\u05D5\u05DD")); return; }
            if (vv < 0 || vv > tt) { vat.setError("?"); return; }
            if (sup.getText().toString().trim().isEmpty()) { sup.setError(T.t("\u05D7\u05E1\u05E8 \u05E1\u05E4\u05E7")); return; }
            Map<String, Object> m = new HashMap<>();
            m.put("date", dt);
            m.put("supplier", sup.getText().toString().trim());
            m.put("desc", desc.getText().toString().trim());
            m.put("total", QuoteDb.round(tt));
            m.put("vat", QuoteDb.round(vv));
            m.put("net", QuoteDb.round(tt - vv));
            m.put("category", CATS[cat.getSelectedItemPosition()]);
            m.put("client", client.getText().toString().trim());
            m.put("taxId", taxId.getText().toString().replaceAll("\\D", ""));
            m.put("docNum", docNum.getText().toString().trim());
            m.put("note", note.getText().toString().trim());
            m.put("at", System.currentTimeMillis());
            m.put("by", Cloud.user() == null ? "" : Cloud.user().getUid());
            final String id = old != null ? Acct.s(old, "id") : Cloud.col("expenses").document().getId();
            Cloud.col("expenses").document(id).set(m).addOnSuccessListener(z -> {
                if (old == null) Media.rename(this, PHOTO_NEW, "exp_" + id);
                m.put("id", id);
                if (old != null) exps.remove(old);
                exps.add(m);
                Collections.sort(exps, (a, b) -> Acct.s(b, "date").compareTo(Acct.s(a, "date")));
                render();
            }).addOnFailureListener(e -> toast(String.valueOf(e.getMessage())));
            dlg.dismiss();
        }));
        dlg.show();
    }

    // ------------------------------------------------------------------ reports

    /** The period: [from, to) as "yyyy-MM" strings; bi-monthly = the VAT reporting pairs (Jan-Feb, Mar-Apr ...). */
    private String[] range() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.DAY_OF_MONTH, 1);
        if (biMonth) {
            c.add(Calendar.MONTH, -(c.get(Calendar.MONTH) % 2));
            c.add(Calendar.MONTH, -2 * period);
        } else c.add(Calendar.MONTH, -period);
        String from = new SimpleDateFormat("yyyy-MM", Locale.US).format(c.getTime());
        c.add(Calendar.MONTH, biMonth ? 2 : 1);
        String to = new SimpleDateFormat("yyyy-MM", Locale.US).format(c.getTime());
        return new String[]{from, to};
    }

    private static boolean in(String date, String[] r) {
        if (date.length() < 7) return false;
        String ym = date.substring(0, 7);
        return ym.compareTo(r[0]) >= 0 && ym.compareTo(r[1]) < 0;
    }

    private static String label(String[] r, boolean bi) {
        String a = r[0].substring(5) + "/" + r[0].substring(0, 4);
        if (!bi) return a;
        Calendar c = Calendar.getInstance();
        c.set(Integer.parseInt(r[0].substring(0, 4)), Integer.parseInt(r[0].substring(5)) - 1, 1);
        c.add(Calendar.MONTH, 1);
        return a + " \u2013 " + new SimpleDateFormat("MM/yyyy", Locale.US).format(c.getTime());
    }

    private void report() {
        final String[] r = range();
        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.addView(pill("\u25C0", false, v -> { period++; render(); }));
        TextView lab = Theme.text(this, label(r, biMonth), 16, Theme.TEXT_PRIMARY, 1);
        lab.setGravity(Gravity.CENTER);
        nav.addView(lab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        nav.addView(pill("\u25B6", false, v -> { if (period > 0) { period--; render(); } }));
        body.addView(nav);
        LinearLayout kind = new LinearLayout(this);
        kind.addView(pill(T.t("\u05D7\u05D5\u05D3\u05E9\u05D9"), !biMonth, v -> { biMonth = false; period = 0; render(); }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        kind.addView(pill(T.t("\u05D3\u05D5-\u05D7\u05D5\u05D3\u05E9\u05D9 (\u05DE\u05E2\"\u05DE)"), biMonth, v -> { biMonth = true; period = 0; render(); }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(kind);

        double inNet = 0, inVat = 0, exNet = 0, exVat = 0, debt = 0;
        Map<String, double[]> perClient = new HashMap<>();   // income net, expenses net
        Map<String, Double> perCat = new TreeMap<>();
        for (Map<String, Object> m : invs) {
            long t = (long) Acct.d(m, "type");
            if ("open".equals(Acct.s(m, "status"))) debt += Acct.d(m, "total");
            if ("sandbox".equals(Acct.s(m, "env")) || !income(t) || !in(Acct.s(m, "date"), r)) continue;
            inNet += Acct.d(m, "net");
            inVat += Acct.d(m, "vat");
            String c = Acct.s(Acct.client(m), "name");
            double[] a = perClient.get(c);
            if (a == null) perClient.put(c, a = new double[2]);
            a[0] += Acct.d(m, "net");
        }
        for (Map<String, Object> m : exps) {
            if (!in(Acct.s(m, "date"), r)) continue;
            exNet += Acct.d(m, "net");
            exVat += Acct.d(m, "vat");
            String cat = T.t(Acct.s(m, "category"));
            perCat.put(cat, (perCat.containsKey(cat) ? perCat.get(cat) : 0) + Acct.d(m, "net"));
            String c = Acct.s(m, "client");
            if (!c.isEmpty()) {
                double[] a = perClient.get(c);
                if (a == null) perClient.put(c, a = new double[2]);
                a[1] += Acct.d(m, "net");
            }
        }
        LinearLayout card = Theme.card(this);
        card.addView(line(T.t("\u05D4\u05DB\u05E0\u05E1\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE"), QuoteDb.money(inNet), Theme.TEXT_PRIMARY));
        card.addView(line(T.t("\u05D4\u05D5\u05E6\u05D0\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE"), QuoteDb.money(exNet), Theme.TEXT_PRIMARY));
        card.addView(line(T.t("\u05E8\u05D5\u05D5\u05D7 \u05DE\u05E9\u05D5\u05E2\u05E8"), QuoteDb.money(inNet - exNet), inNet - exNet >= 0 ? Ui.GREEN : Ui.RED));
        card.addView(Theme.divider(this));
        card.addView(line(T.t("\u05DE\u05E2\"\u05DE \u05E2\u05E1\u05E7\u05D0\u05D5\u05EA"), QuoteDb.money(inVat), Theme.TEXT_PRIMARY));
        card.addView(line(T.t("\u05DE\u05E2\"\u05DE \u05EA\u05E9\u05D5\u05DE\u05D5\u05EA"), QuoteDb.money(exVat), Theme.TEXT_PRIMARY));
        card.addView(line(T.t("\u05DE\u05E2\"\u05DE \u05DC\u05EA\u05E9\u05DC\u05D5\u05DD (\u05DE\u05E9\u05D5\u05E2\u05E8)"), QuoteDb.money(inVat - exVat), Ui.ORANGE));
        card.addView(Theme.divider(this));
        card.addView(line(T.t("\u05D7\u05D5\u05D1\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D9\u05DD (\u05DB\u05DC \u05D4\u05D6\u05DE\u05DF)"), QuoteDb.money(debt), debt > 0 ? Ui.RED : Theme.TEXT_PRIMARY));
        body.addView(card, Theme.cardParams(this));

        if (!perClient.isEmpty()) {
            body.addView(Ui.sectionTitle(this, T.t("\u05E8\u05D5\u05D5\u05D7\u05D9\u05D5\u05EA \u05DC\u05E4\u05D9 \u05DC\u05E7\u05D5\u05D7")));
            List<Map.Entry<String, double[]>> l = new ArrayList<>(perClient.entrySet());
            Collections.sort(l, (a, b) -> Double.compare(b.getValue()[0] - b.getValue()[1], a.getValue()[0] - a.getValue()[1]));
            LinearLayout pc = Theme.card(this);
            int k = 0;
            for (Map.Entry<String, double[]> e : l) {
                double pr = e.getValue()[0] - e.getValue()[1];
                pc.addView(line(e.getKey().isEmpty() ? T.t("(\u05DC\u05DC\u05D0 \u05DC\u05E7\u05D5\u05D7)") : e.getKey(),
                        QuoteDb.money(pr) + (e.getValue()[1] > 0 ? "  (" + QuoteDb.money(e.getValue()[0]) + " \u2212 " + QuoteDb.money(e.getValue()[1]) + ")" : ""), pr >= 0 ? Theme.TEXT_PRIMARY : Ui.RED));
                if (++k >= 15) break;
            }
            body.addView(pc, Theme.cardParams(this));
        }
        if (!perCat.isEmpty()) {
            body.addView(Ui.sectionTitle(this, T.t("\u05D4\u05D5\u05E6\u05D0\u05D5\u05EA \u05DC\u05E4\u05D9 \u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4")));
            LinearLayout cc = Theme.card(this);
            for (Map.Entry<String, Double> e : perCat.entrySet()) cc.addView(line(e.getKey(), QuoteDb.money(e.getValue()), Theme.TEXT_PRIMARY));
            body.addView(cc, Theme.cardParams(this));
        }
        List<View> tools = new ArrayList<>();
        tools.add(Ui.tile(this, "\uD83D\uDCE4", T.t("\u05D9\u05D9\u05E6\u05D5\u05D0 \u05DC\u05E8\u05D5\u05D0\u05D4 \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF"), T.t("CSV \u05DC\u05EA\u05E7\u05D5\u05E4\u05D4"), Ui.MUTED, v -> export(r)));
        Ui.grid(this, body, tools, 1);
        body.addView(Ui.text(this, T.t("\u05D4\u05D3\u05D5\u05D7 \u05D4\u05D5\u05D0 \u05D4\u05E2\u05E8\u05DB\u05D4 \u05DC\u05E0\u05D9\u05D4\u05D5\u05DC \u05D4\u05E2\u05E1\u05E7 (\u05D1\u05DC\u05D9 \u05DE\u05E1\u05DE\u05DB\u05D9 \u05E1\u05D1\u05D9\u05D1\u05EA \u05D4\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA). \u05D4\u05D3\u05D9\u05D5\u05D5\u05D7 \u05D4\u05E8\u05E9\u05DE\u05D9 \u05DC\u05DE\u05E2\"\u05DE \u05D5\u05DC\u05DE\u05E1 \u05D4\u05DB\u05E0\u05E1\u05D4 \u05E0\u05E2\u05E9\u05D4 \u05D0\u05E6\u05DC \u05E8\u05D5\u05D0\u05D4 \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF."), 12, Theme.TEXT_SECONDARY, false));
    }

    private View line(String k, String v, int color) {
        LinearLayout l = new LinearLayout(this);
        l.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        l.addView(Theme.text(this, k, 14, Theme.TEXT_SECONDARY, 0), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        l.addView(Theme.text(this, v, 15, color, 1));
        return l;
    }

    private static String csv(Object v) {
        String s = v == null ? "" : String.valueOf(v);
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    /** One CSV (opens in Excel, Hebrew included): the documents and the expenses of the period. */
    private void export(String[] r) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(T.t("\u05E1\u05D5\u05D2,\u05E1\u05D5\u05D2 \u05DE\u05E1\u05DE\u05DA,\u05DE\u05E1\u05E4\u05E8,\u05EA\u05D0\u05E8\u05D9\u05DA,\u05DC\u05E7\u05D5\u05D7 / \u05E1\u05E4\u05E7,\u05D7.\u05E4.,\u05EA\u05D9\u05D0\u05D5\u05E8,\u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE,\u05DE\u05E2\"\u05DE,\u05E1\u05D4\"\u05DB,\u05E1\u05D8\u05D8\u05D5\u05E1,\u05DE\u05E1\u05E4\u05E8 \u05D4\u05E7\u05E6\u05D0\u05D4,\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4\n"));
        for (Map<String, Object> m : invs) {
            if ("sandbox".equals(Acct.s(m, "env")) || !in(Acct.s(m, "date"), r)) continue;
            Map<String, Object> c = Acct.client(m);
            sb.append(csv(T.t("\u05D4\u05DB\u05E0\u05E1\u05D4"))).append(',').append(csv(Acct.typeName((long) Acct.d(m, "type")))).append(',').append(csv(Acct.s(m, "num"))).append(',')
                    .append(csv(Acct.s(m, "date"))).append(',').append(csv(Acct.s(c, "name"))).append(',').append(csv(Acct.s(c, "taxId"))).append(',')
                    .append(csv(Acct.s(m, "title"))).append(',').append(Acct.d(m, "net")).append(',').append(Acct.d(m, "vat")).append(',').append(Acct.d(m, "total")).append(',')
                    .append(csv(Acct.s(m, "status"))).append(',').append(csv(Acct.s(m, "alloc"))).append(",\n");
        }
        for (Map<String, Object> m : exps) {
            if (!in(Acct.s(m, "date"), r)) continue;
            sb.append(csv(T.t("\u05D4\u05D5\u05E6\u05D0\u05D4"))).append(",,").append(csv(Acct.s(m, "docNum"))).append(',').append(csv(Acct.s(m, "date"))).append(',')
                    .append(csv(Acct.s(m, "supplier"))).append(',').append(csv(Acct.s(m, "taxId"))).append(',').append(csv(Acct.s(m, "desc"))).append(',')
                    .append(Acct.d(m, "net")).append(',').append(Acct.d(m, "vat")).append(',').append(Acct.d(m, "total")).append(",,,").append(csv(Acct.s(m, "category"))).append('\n');
        }
        try {
            File dir = new File(getCacheDir(), "share");
            dir.mkdirs();
            File f = new File(dir, "onit-books-" + r[0] + (biMonth ? "-2m" : "") + ".csv");
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(sb.toString().getBytes("UTF-8")); }
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/csv")
                    .putExtra(Intent.EXTRA_STREAM, FilesProvider.uriFor(f))
                    .putExtra(Intent.EXTRA_SUBJECT, T.t("\u05D4\u05DB\u05E0\u05E1\u05D5\u05EA \u05D5\u05D4\u05D5\u05E6\u05D0\u05D5\u05EA ") + label(r, biMonth))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, T.t("\u05E9\u05DC\u05D7 \u05DC\u05E8\u05D5\u05D0\u05D4 \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF")));
        } catch (Exception e) { toast(String.valueOf(e.getMessage())); }
    }

    // ------------------------------------------------------------------ connection

    private void settings() {
        boolean ok = cfg != null && Boolean.TRUE.equals(cfg.get("ok"));
        LinearLayout card = Theme.card(this);
        card.addView(Theme.subtitle(this, ok ? T.t("\u2705 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2") : T.t("\u26AA \u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8"), ok ? Ui.GREEN : Theme.TEXT_PRIMARY));
        if (ok) {
            @SuppressWarnings("unchecked") Map<String, Object> biz = cfg.get("biz") instanceof Map ? (Map<String, Object>) cfg.get("biz") : new HashMap<>();
            if (!Acct.s(biz, "name").isEmpty()) card.addView(line(T.t("\u05D4\u05E2\u05E1\u05E7"), Acct.s(biz, "name"), Theme.TEXT_PRIMARY));
            card.addView(line(T.t("\u05E1\u05D1\u05D9\u05D1\u05D4"), "sandbox".equals(Acct.s(cfg, "env")) ? T.t("\uD83E\uDDEA \u05D1\u05D3\u05D9\u05E7\u05D5\u05EA") : T.t("\u2705 \u05D0\u05DE\u05D9\u05EA\u05D9\u05EA"), Theme.TEXT_PRIMARY));
            card.addView(line(T.t("\u05DE\u05D6\u05D4\u05D4 \u05DE\u05E4\u05EA\u05D7"), Acct.s(cfg, "keyId"), Theme.TEXT_SECONDARY));
        } else if (cfg != null && !Acct.s(cfg, "err").isEmpty()) card.addView(Ui.text(this, Acct.errHe(Acct.s(cfg, "err")), 13, Ui.RED, false));
        card.addView(Ui.text(this, T.t("\u05D4\u05DE\u05E1\u05DE\u05DB\u05D9\u05DD \u05DE\u05D5\u05E4\u05E7\u05D9\u05DD \u05D1\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2 (\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA \u05D9\u05E8\u05D5\u05E7\u05D4) \u2013 \u05EA\u05D5\u05DB\u05E0\u05D4 \u05E8\u05E9\u05D5\u05DE\u05D4 \u05D1\u05E8\u05E9\u05D5\u05EA \u05D4\u05DE\u05E1\u05D9\u05DD \u05E9\u05DE\u05D1\u05E7\u05E9\u05EA \u05D2\u05DD \u05D0\u05EA \u05DE\u05E1\u05E4\u05E8 \u05D4\u05D4\u05E7\u05E6\u05D0\u05D4 (\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05D9\u05E9\u05E8\u05D0\u05DC). \u05E0\u05D3\u05E8\u05E9 \u05DE\u05E0\u05D5\u05D9 Best \u05D5\u05DE\u05E2\u05DC\u05D4.\n\u05D4\u05DE\u05E4\u05EA\u05D7 \u05E0\u05E9\u05DE\u05E8 \u05D1\u05E9\u05E8\u05EA \u05D1\u05DC\u05D1\u05D3 \u2013 \u05D0\u05E3 \u05D8\u05DC\u05E4\u05D5\u05DF \u05D0\u05D5 \u05D3\u05E4\u05D3\u05E4\u05DF \u05DC\u05D0 \u05D9\u05DB\u05D5\u05DC \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05D5\u05EA\u05D5."), 13, Theme.TEXT_SECONDARY, false));
        body.addView(card, Theme.cardParams(this));
        List<View> tools = new ArrayList<>();
        tools.add(Ui.tile(this, "\uD83D\uDD11", ok ? T.t("\u05D4\u05D7\u05DC\u05E3 \u05DE\u05E4\u05EA\u05D7") : T.t("\u05D7\u05D1\u05E8 \u05D0\u05EA \u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2"), "", Ui.MUTED, v -> connect()));
        tools.add(Ui.tile(this, "\uD83C\uDF10", T.t("\u05D9\u05E6\u05D9\u05E8\u05EA \u05DE\u05E4\u05EA\u05D7 API"), T.t("\u05D1\u05D0\u05EA\u05E8 \u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2"), Ui.MUTED,
                v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://app.greeninvoice.co.il/settings/developers/api")))));
        if (ok) tools.add(Ui.tile(this, "\u26D4", T.t("\u05E0\u05EA\u05E7"), "", Ui.RED, v -> new AlertDialog.Builder(this).setMessage(T.t("\u05DC\u05E0\u05EA\u05E7 \u05D0\u05EA \u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2? \u05D4\u05DE\u05E1\u05DE\u05DB\u05D9\u05DD \u05E9\u05DB\u05D1\u05E8 \u05D4\u05D5\u05E4\u05E7\u05D5 \u05E0\u05E9\u05D0\u05E8\u05D9\u05DD."))
                .setPositiveButton(T.t("\u05E0\u05EA\u05E7"), (d, w) -> call("disconnect", new HashMap<>(), T.t("\u05E0\u05D5\u05EA\u05E7"))).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()));
        Ui.grid(this, body, tools, 3);
        body.addView(Ui.text(this, T.t("\u05DE\u05D9 \u05DE\u05E4\u05D9\u05E7? \u05DE\u05E0\u05D4\u05DC\u05D9\u05DD \u05DB\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC. \u05DC\u05D8\u05DB\u05E0\u05D0\u05D9: \u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \uD83E\uDDE9 \u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u2190 \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u2190 \uD83E\uDDFE \u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA."), 13, Theme.TEXT_SECONDARY, false));
    }

    private void connect() {
        int p = Ui.dp(this, 16);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p / 2, p, 0);
        box.addView(Ui.text(this, T.t("\u05D1\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2: \u05D0\u05D6\u05D5\u05E8 \u05D0\u05D9\u05E9\u05D9 \u2190 \u05DB\u05DC\u05D9\u05DD \u05DC\u05DE\u05E4\u05EA\u05D7\u05D9\u05DD \u2190 \u05DE\u05E4\u05EA\u05D7\u05D5\u05EA API \u2190 \u05D9\u05E6\u05D9\u05E8\u05EA \u05DE\u05E4\u05EA\u05D7. \u05D4\u05E2\u05EA\u05E7 \u05DC\u05DB\u05D0\u05DF \u05D0\u05EA \u05D4\u05DE\u05D6\u05D4\u05D4 (ID) \u05D5\u05D0\u05EA \u05D4\u05E1\u05D5\u05D3 (Secret)."), 13, Theme.TEXT_SECONDARY, false));
        final Spinner env = new Spinner(this);
        env.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{T.t("\uD83E\uDDEA \u05E1\u05D1\u05D9\u05D1\u05EA \u05D1\u05D3\u05D9\u05E7\u05D5\u05EA (sandbox) \u2013 \u05DC\u05D0 \u05D0\u05DE\u05D9\u05EA\u05D9"), T.t("\u2705 \u05D0\u05DE\u05D9\u05EA\u05D9 \u2013 \u05DE\u05E1\u05DE\u05DB\u05D9\u05DD \u05E8\u05E9\u05DE\u05D9\u05D9\u05DD")}));
        env.setSelection(cfg != null && "prod".equals(Acct.s(cfg, "env")) ? 1 : 0);
        Ui.styleSpinner(env);
        box.addView(env);
        final EditText id = field(box, T.t("\u05DE\u05D6\u05D4\u05D4 \u05D4\u05DE\u05E4\u05EA\u05D7 (ID)"), "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final EditText sec = field(box, T.t("\u05E1\u05D5\u05D3 (Secret)"), "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(Ui.text(this, T.t("\u05DC\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05E6\u05E8\u05D9\u05DA \u05DE\u05E4\u05EA\u05D7 \u05DE\u05D7\u05E9\u05D1\u05D5\u05DF \u05D1\u05E1\u05D1\u05D9\u05D1\u05EA \u05D4\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05E9\u05DC \u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2 (\u05E0\u05E4\u05E8\u05D3 \u05DE\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D4\u05D0\u05DE\u05D9\u05EA\u05D9)."), 12, Theme.TEXT_SECONDARY, false));
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        Theme.applyRtl(sv);
        final AlertDialog dlg = new AlertDialog.Builder(this).setTitle(T.t("\uD83D\uDD11 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2")).setView(sv)
                .setPositiveButton(T.t("\u05D7\u05D1\u05E8 \u05D5\u05D1\u05D3\u05D5\u05E7"), null).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (id.getText().toString().trim().isEmpty()) { id.setError(T.t("\u05D7\u05E1\u05E8")); return; }
            if (sec.getText().toString().trim().isEmpty()) { sec.setError(T.t("\u05D7\u05E1\u05E8")); return; }
            Map<String, Object> m = new HashMap<>();
            m.put("env", env.getSelectedItemPosition() == 0 ? "sandbox" : "prod");
            m.put("keyId", id.getText().toString().trim());
            m.put("secret", sec.getText().toString().trim());
            dlg.dismiss();
            call("connect", m, T.t("\u2705 \u05DE\u05D7\u05D5\u05D1\u05E8"));
        }));
        dlg.show();
    }

    private void call(String op, Map<String, Object> m, final String okMsg) {
        final ProgressDialog pd = ProgressDialog.show(this, null, T.t("\u05D1\u05D5\u05D3\u05E7 \u05DE\u05D5\u05DC \u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2\u2026"), true, false);
        Acct.request(op, m, new Acct.Done() {
            @Override public void ok(DocumentSnapshot d) { if (isFinishing()) return; pd.dismiss(); toast(okMsg); load(); }
            @Override public void err(String e) {
                if (isFinishing()) return;
                pd.dismiss();
                new AlertDialog.Builder(AcctActivity.this).setTitle(T.t("\u05D4\u05D7\u05D9\u05D1\u05D5\u05E8 \u05E0\u05DB\u05E9\u05DC")).setMessage(Acct.errHe(e)).setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
            }
        });
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
