package com.clientcaller.app;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.List;
import java.util.Locale;

/** All equipment on loan: out / overdue / returned. */
public class LoansActivity extends Activity {
    private static final String[] FILTERS = {T.t("\u05DE\u05D5\u05E9\u05D0\u05DC\u05D9\u05DD"), T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"), T.t("\u05D4\u05D5\u05D7\u05D6\u05E8\u05D5"), T.t("\u05D4\u05DB\u05DC")};
    private int filter = 0;
    private int kindFilter = 0;   // 0 all, 1 work, 2 personal
    private static final String[] KINDS = {T.t("\u05D4\u05DB\u05DC"), T.t("\uD83D\uDCBC \u05E2\u05D1\u05D5\u05D3\u05D4"), T.t("\uD83C\uDFE0 \u05D0\u05D9\u05E9\u05D9")};
    private final Button[] kindTabs = new Button[KINDS.length];
    private LinearLayout list;
    private EditText search;
    private final Button[] tabs = new Button[FILTERS.length];

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modules.gate(this, Modules.MAINT)) return;
        setTitle(T.t("\u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 12);
        root.setPadding(p, p, p, 0);
        root.addView(Theme.header(this, T.t("\uD83D\uDCE6 \u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4")));

        Button add = new Button(this);
        add.setAllCaps(false);
        add.setTextSize(18);
        add.setText(T.t("+ \u05D4\u05E9\u05D0\u05DC\u05D4 \u05D7\u05D3\u05E9\u05D4"));
        add.setOnClickListener(v -> Loans.edit(this, new Loans.Loan(), this::refresh));
        root.addView(add);

        search = new EditText(this);
        search.setHint(T.t("\uD83D\uDD0D \u05D7\u05D9\u05E4\u05D5\u05E9 \u05E4\u05E8\u05D9\u05D8 / \u05DC\u05E7\u05D5\u05D7 / \u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9"));
        Ui.styleField(search);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { refresh(); }
            public void afterTextChanged(Editable s) { }
        });
        root.addView(search);

        LinearLayout tabRow = new LinearLayout(this);
        for (int i = 0; i < FILTERS.length; i++) {
            final int f = i;
            Button t = new Button(this);
            t.setAllCaps(false);
            t.setOnClickListener(v -> { filter = f; refresh(); });
            tabRow.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabs[i] = t;
        }
        root.addView(tabRow);

        LinearLayout kindRow = new LinearLayout(this);
        for (int i = 0; i < KINDS.length; i++) {
            final int f = i;
            Button t = new Button(this);
            t.setAllCaps(false);
            t.setOnClickListener(v -> { kindFilter = f; CallLogger.prefs(this).edit().putInt("loan_kind_filter", f).apply(); refresh(); });
            kindRow.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            kindTabs[i] = t;
        }
        root.addView(kindRow);
        kindFilter = CallLogger.prefs(this).getInt("loan_kind_filter", 0);

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, Ui.dp(this, 24));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        He.rtl(this);

        long id = getIntent().getLongExtra(Loans.EXTRA_ID, 0);
        if (id > 0) {
            Loans.Loan l = Loans.load(this, id);
            if (l != null) Loans.options(this, l, this::refresh);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (Loans.onResult(this, req, res, data)) return;
        if (Media.onResult(this, req, res, data)) refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        List<Loans.Loan> every = Loans.all(this);
        int[] kc = {0, 0, 0};
        List<Loans.Loan> all = new java.util.ArrayList<>();
        for (Loans.Loan l : every) {
            if (l.isOut()) { kc[0]++; kc[l.personal() ? 2 : 1]++; }
            if (kindFilter == 1 && l.personal()) continue;
            if (kindFilter == 2 && !l.personal()) continue;
            all.add(l);
        }
        for (int i = 0; i < kindTabs.length; i++) {
            kindTabs[i].setText(KINDS[i] + " (" + kc[i] + ")");
            kindTabs[i].setAlpha(i == kindFilter ? 1f : 0.55f);
        }
        int out = 0, late = 0, back = 0;
        for (Loans.Loan l : all) { if (l.isOut()) out++; if (l.isOverdue()) late++; if (!l.isOut()) back++; }
        int[] cnt = {out, late, back, all.size()};
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setText(FILTERS[i] + " (" + cnt[i] + ")");
            tabs[i].setAlpha(i == filter ? 1f : 0.55f);
        }
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        list.removeAllViews();
        int shown = 0;
        for (final Loans.Loan l : all) {
            if (filter == 0 && !l.isOut()) continue;
            if (filter == 1 && !l.isOverdue()) continue;
            if (filter == 2 && l.isOut()) continue;
            if (!q.isEmpty() && !(l.item + " " + l.borrower + " " + l.serial + " " + l.phone).toLowerCase(Locale.ROOT).contains(q)) continue;
            int ph = Loans.photoCount(this, l);
            String sub = l.borrower + " \u2022 " + l.when() + (l.serial.isEmpty() ? "" : " \u2022 " + l.serial) + (ph > 0 ? " \u2022 \uD83D\uDCF7" + ph : "");
            String badge = l.isOverdue() ? T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8") : l.isDueToday() ? T.t("\u05D4\u05D9\u05D5\u05DD") : l.isOut() ? T.t("\u05DE\u05D5\u05E9\u05D0\u05DC") : T.t("\u05D4\u05D5\u05D7\u05D6\u05E8");
            int color = l.isOverdue() ? Ui.RED : l.isDueToday() ? Ui.ORANGE : l.isOut() ? Ui.PRIMARY : Ui.GREEN;
            list.addView(Ui.rowCard(this, l.icon() + " " + l.item, sub, badge, color, v -> Loans.options(this, l, this::refresh)), Ui.cardParams(this));
            shown++;
        }
        if (shown == 0) list.addView(Ui.text(this, filter == 1 ? T.t("\u05D0\u05D9\u05DF \u05E6\u05D9\u05D5\u05D3 \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8 \uD83D\uDC4D") : T.t("\u05D0\u05D9\u05DF \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD"), 15, Ui.MUTED, false));
    }
}
