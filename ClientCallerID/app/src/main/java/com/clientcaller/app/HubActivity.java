package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/**
 * The hub: one screen with what is open (tickets, tasks, reminders, lists, meetings), one search over all of
 * them (name, subject, phone, service provider\u2026), and new ticket / task / reminder / meeting / list \u2013 typed or by voice.
 */
public class HubActivity extends Activity {
    private EditText search;
    private LinearLayout list, chips;
    private String filter = "";
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable redraw = this::fill;

    private int dp(int v) { return Ui.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.applyWindow(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.CANVAS);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(14), dp(14), dp(14), 0);

        // header: name, today, and "all screens"
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        ht.addView(Theme.title(this, "On IT", Theme.TEXT_PRIMARY));
        ht.addView(Theme.caption(this, new java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(new java.util.Date()), Theme.TEXT_SECONDARY));
        head.addView(ht, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView all = pill("\u2630 " + T.t("\u05DB\u05DC \u05D4\u05DE\u05E1\u05DB\u05D9\u05DD"), v -> {
            startActivity(new Intent(this, MainActivity.class).putExtra("from_hub", true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        });
        head.addView(all);
        root.addView(head);

        // search
        LinearLayout sb = new LinearLayout(this);
        sb.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(Theme.SURFACE_RAISED);
        sg.setCornerRadius(dp(24));
        sg.setStroke(dp(1), Theme.HAIRLINE);
        sb.setBackground(sg);
        sb.setPadding(dp(14), 0, dp(6), 0);
        search = new EditText(this);
        search.setHint("\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9: \u05E9\u05DD, \u05E0\u05D5\u05E9\u05D0, \u05D8\u05DC\u05E4\u05D5\u05DF, \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA\u2026"));
        search.setSingleLine(true);
        search.setBackground(null);
        search.setTextSize(16);
        search.setTextColor(Theme.TEXT_PRIMARY);
        search.setHintTextColor(Theme.TEXT_SECONDARY);
        sb.addView(search, new LinearLayout.LayoutParams(0, dp(50), 1f));
        TextView clr = Ui.text(this, "\u2715", 18, Theme.TEXT_SECONDARY, false);
        clr.setPadding(dp(10), dp(8), dp(10), dp(8));
        clr.setOnClickListener(v -> search.setText(""));
        sb.addView(clr);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = dp(12);
        root.addView(sb, sl);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) { }
            @Override public void afterTextChanged(Editable e) { h.removeCallbacks(redraw); h.postDelayed(redraw, 180); }
        });

        // new: tap = type it, \uD83C\uDFA4 = say it
        LinearLayout make = new LinearLayout(this);
        String[][] k = {{HubData.TICKET, "\uD83C\uDFAB", "\u05E7\u05E8\u05D9\u05D0\u05D4", Modules.TICKETS}, {HubData.TASK, "\u2705", "\u05DE\u05E9\u05D9\u05DE\u05D4", Modules.TASKS},
                {HubData.REM, "\uD83D\uDD14", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA", Modules.REMINDERS}, {HubData.MEET, "\uD83D\uDCC5", "\u05E4\u05D2\u05D9\u05E9\u05D4", Modules.CALENDAR}, {HubData.LIST, "\uD83D\uDCDD", "\u05E8\u05E9\u05D9\u05DE\u05D4", Modules.REMINDERS}};
        for (String[] x : k) {
            if (!Modules.on(this, x[3])) continue;
            make.addView(tile(x[0], x[1], T.t(x[2])), new LinearLayout.LayoutParams(0, -2, 1f));
        }
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.topMargin = dp(12);
        root.addView(make, ml);

        // filter
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        hs.addView(chips);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = dp(12);
        root.addView(hs, cl);

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(6), 0, dp(24));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        Intent i = getIntent();
        if (i.hasExtra("open_kind")) { try { startActivity(HubData.open(this, i.getStringExtra("open_kind"), i.getStringExtra("open_id"))); } catch (Exception ignored) { } }
        if (i.getBooleanExtra("focus_search", false)) focusSearch();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.hasExtra("open_kind")) { try { startActivity(HubData.open(this, i.getStringExtra("open_kind"), i.getStringExtra("open_id"))); } catch (Exception ignored) { } }
        if (i.getBooleanExtra("focus_search", false)) focusSearch();
    }

    private void focusSearch() {
        search.requestFocus();
        h.postDelayed(() -> { try { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(search, 0); } catch (Exception ignored) { } }, 250);
    }

    @Override
    protected void onResume() {
        super.onResume();
        fill();
    }

    private View tile(final String kind, String icon, String label) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), Theme.HAIRLINE);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setBackground(g);
        top.setPadding(0, dp(10), 0, dp(8));
        top.addView(Ui.text(this, icon, 24, Theme.TEXT_PRIMARY, false));
        TextView l = Ui.text(this, label, 12, Theme.TEXT_PRIMARY, true);
        l.setGravity(Gravity.CENTER);
        top.addView(l);
        top.setOnClickListener(v -> go(HubData.create(this, kind, false)));
        TextView mic = Ui.text(this, "\uD83C\uDFA4", 18, Theme.ON_MINT, false);
        mic.setGravity(Gravity.CENTER);
        GradientDrawable mg = new GradientDrawable();
        mg.setColor(Theme.MINT);
        mg.setCornerRadius(dp(14));
        mic.setBackground(mg);
        mic.setPadding(0, dp(6), 0, dp(6));
        mic.setOnClickListener(v -> go(HubData.create(this, kind, true)));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        t.addView(top, tl);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-1, -2);
        il.topMargin = dp(5);
        t.addView(mic, il);
        t.setPadding(dp(3), 0, dp(3), 0);
        return t;
    }

    private void go(Intent i) {
        try { startActivity(i); } catch (Exception e) { android.widget.Toast.makeText(this, String.valueOf(e.getMessage()), android.widget.Toast.LENGTH_SHORT).show(); }
    }

    private TextView pill(String text, View.OnClickListener l) {
        TextView c = Ui.text(this, text, 13, Theme.TEXT_PRIMARY, true);
        c.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(1), Theme.HAIRLINE);
        c.setBackground(g);
        c.setOnClickListener(l);
        return c;
    }

    private void fill() {
        String q = search.getText().toString();
        List<HubData.Item> allItems = HubData.items(this, "", q);
        int[] n = new int[5];
        String[] ks = {HubData.TICKET, HubData.TASK, HubData.REM, HubData.LIST, HubData.MEET};
        for (HubData.Item it : allItems) for (int i = 0; i < 5; i++) if (ks[i].equals(it.kind)) n[i]++;
        chips.removeAllViews();
        String[] lb = {"\uD83C\uDFAB", "\u2705", "\uD83D\uDD14", "\uD83D\uDCDD", "\uD83D\uDCC5"};
        addChip((q.trim().isEmpty() ? T.t("\u05E4\u05EA\u05D5\u05D7\u05D9\u05DD") : T.t("\u05E0\u05DE\u05E6\u05D0\u05D5")) + " " + allItems.size(), "");
        for (int i = 0; i < 5; i++) if (n[i] > 0 || filter.equals(ks[i])) addChip(lb[i] + " " + n[i], ks[i]);
        list.removeAllViews();
        int shown = 0;
        for (HubData.Item it : allItems) {
            if (!filter.isEmpty() && !filter.equals(it.kind)) continue;
            if (++shown > 200) break;
            list.addView(row(it));
        }
        if (shown == 0) {
            TextView e = Ui.text(this, q.trim().isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05DE\u05E9\u05D4\u05D5 \u05E4\u05EA\u05D5\u05D7 \uD83C\uDF89") : T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u2013 \u05E0\u05E1\u05D4 \u05DE\u05D9\u05DC\u05D4 \u05D0\u05D7\u05E8\u05EA"), 14, Theme.TEXT_SECONDARY, false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, dp(30), 0, 0);
            list.addView(e);
        }
    }

    private void addChip(String text, final String k) {
        TextView c = pill(text, v -> { filter = filter.equals(k) ? "" : k; fill(); });
        GradientDrawable g = (GradientDrawable) c.getBackground();
        boolean sel = filter.equals(k);
        g.setStroke(dp(sel ? 2 : 1), sel ? Theme.MINT : Theme.HAIRLINE);
        if (sel) c.setTextColor(Theme.MINT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(dp(8));
        chips.addView(c, lp);
    }

    private View row(final HubData.Item it) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(dp(12));
        if (it.urgent || it.late) g.setStroke(dp(1), 0xAAFF6B6B);
        r.setBackground(g);
        TextView t = Ui.text(this, it.title, 15, it.done ? Theme.TEXT_SECONDARY : Theme.TEXT_PRIMARY, true);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(t);
        if (!it.sub.isEmpty()) {
            TextView s = Ui.text(this, (it.late ? "\u23F0 " : "") + it.sub, 12, it.late ? 0xFFFF6B6B : Theme.TEXT_SECONDARY, false);
            s.setMaxLines(2);
            r.addView(s);
        }
        r.setOnClickListener(v -> go(HubData.open(this, it.kind, it.id)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        r.setLayoutParams(lp);
        return r;
    }
}
