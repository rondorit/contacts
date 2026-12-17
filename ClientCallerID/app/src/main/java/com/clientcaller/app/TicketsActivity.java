package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** List of service tickets: Open / Overdue / Closed / All. */
public class TicketsActivity extends Activity {
    static final String EXTRA_FILTER = "filter";
    static final int OPEN = 0, OVERDUE = 1, CLOSED = 2, ALL = 3;
    private static final String[] NAMES = {T.t("\u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"), T.t("\u05E1\u05D2\u05D5\u05E8\u05D5\u05EA"), T.t("\u05D4\u05DB\u05DC")};

    private int filter = OPEN;
    private final Button[] tabs = new Button[4];
    private EditText search;
    private TextView empty;
    private ArrayAdapter<String> adapter;
    private final List<Long> shown = new ArrayList<>();
    /** \u2611\uFE0F selection mode: tap = tick; then delete them all at once. */
    private boolean picking = false;
    private final java.util.Set<Long> picked = new java.util.HashSet<>();
    private LinearLayout pickBar;
    private Button pickAll, pickDel, pickBtn;
    /** Swiped away, waiting a few seconds for "undo" before they are really deleted. */
    private final java.util.Set<Long> pending = new java.util.LinkedHashSet<>();
    private TextView undoBar;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable commit = this::commitPending;
    private ListView list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Modules.gate(this, Modules.TICKETS)) return;
        filter = getIntent().getIntExtra(EXTRA_FILTER, OPEN);
        setTitle(T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(12);
        root.setPadding(p, p, p, p);
        root.addView(Theme.header(this, T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA")));

        LinearLayout tabRow = new LinearLayout(this);
        for (int i = 0; i < 4; i++) {
            final int f = i;
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setOnClickListener(v -> {
                filter = f;
                refresh();
            });
            tabs[i] = b;
            tabRow.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(tabRow);

        Button add = new Button(this);
        add.setAllCaps(false);
        add.setText(T.t("+ \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"));
        add.setOnClickListener(v -> startActivity(new Intent(this, TicketActivity.class)));
        LinearLayout addRow = new LinearLayout(this);
        addRow.addView(add, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button prov = new Button(this);
        prov.setAllCaps(false);
        prov.setText(T.t("\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA"));
        prov.setOnClickListener(v -> startActivity(new Intent(this, ProvidersActivity.class)));
        addRow.addView(prov, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button tpls = new Button(this);
        tpls.setAllCaps(false);
        tpls.setText(T.t("\u05EA\u05D1\u05E0\u05D9\u05D5\u05EA"));
        tpls.setOnClickListener(v -> startActivity(new Intent(this, TemplatesActivity.class)));
        addRow.addView(tpls, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pickBtn = new Button(this);
        pickBtn.setAllCaps(false);
        pickBtn.setText("\u2611\uFE0F " + T.t("\u05D1\u05D7\u05D9\u05E8\u05D4"));
        pickBtn.setOnClickListener(v -> setPicking(!picking));
        addRow.addView(pickBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(addRow);

        // \u2611\uFE0F the selection bar: select all shown / delete the ticked ones / cancel
        pickBar = new LinearLayout(this);
        pickAll = new Button(this);
        pickAll.setAllCaps(false);
        pickAll.setOnClickListener(v -> {
            boolean all = !shown.isEmpty() && picked.containsAll(shown);
            if (all) picked.removeAll(shown); else picked.addAll(shown);
            adapter.notifyDataSetChanged(); pickLabels();
        });
        pickBar.addView(pickAll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pickDel = new Button(this);
        pickDel.setAllCaps(false);
        pickDel.setTextColor(Theme.DANGER);
        pickDel.setOnClickListener(v -> deletePicked());
        pickBar.addView(pickDel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pickBar.setVisibility(android.view.View.GONE);
        root.addView(pickBar);

        search = new EditText(this);
        search.setHint(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05DC\u05E7\u05D5\u05D7, \u05E0\u05D5\u05E9\u05D0, \u05E6\u05D9\u05D5\u05D3\u2026"));
        search.setSingleLine(true);
        search.setCompoundDrawablePadding(dp(8));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { refresh(); }
        });
        root.addView(search);

        empty = Theme.body(this, "", Theme.TEXT_SECONDARY);
        empty.setPadding(0, dp(12), 0, 0);
        root.addView(empty);

        list = new ListView(this);
        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @Override
            public android.view.View getView(int position, android.view.View convertView, ViewGroup parent) {
                return ticketCard(position, getItem(position));
            }
        };
        list.setDivider(new android.graphics.drawable.ColorDrawable(0x00000000));
        list.setDividerHeight(dp(8));
        list.setPadding(0, dp(8), 0, dp(8));
        list.setClipToPadding(false);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, pos, id) -> {
            if (picking) {   // selection mode: tap = tick / untick
                long tid = shown.get(pos);
                if (!picked.remove(tid)) picked.add(tid);
                adapter.notifyDataSetChanged(); pickLabels();
                return;
            }
            startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, shown.get(pos)));
        });
        swipeToDelete(list);
        list.setOnItemLongClickListener((parent, view, pos, id) -> {   // long press: read it aloud
            TicketDb.Ticket tk = TicketDb.get(this).load(shown.get(pos));
            if (tk != null) Speak.say(this, Speak.ticket(tk, TicketDb.get(this).notes(tk.id), 2));
            android.widget.Toast.makeText(this, "\uD83D\uDD0A " + T.t("\u05DE\u05E7\u05E8\u05D9\u05D0\u2026 (\u05E2\u05E6\u05D9\u05E8\u05D4 \u2013 \u05D1\u05D4\u05EA\u05E8\u05D0\u05D4)"), android.widget.Toast.LENGTH_SHORT).show();
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // \u21A9\uFE0F after a swipe: "deleted - undo" for a few seconds
        undoBar = new TextView(this);
        undoBar.setTextSize(16);
        undoBar.setTextColor(Theme.TEXT_PRIMARY);
        undoBar.setBackground(Theme.pillBg(this, Theme.SURFACE_RAISED));
        undoBar.setPadding(dp(16), dp(14), dp(16), dp(14));
        undoBar.setVisibility(android.view.View.GONE);
        undoBar.setOnClickListener(v -> { h.removeCallbacks(commit); pending.clear(); undoBar.setVisibility(android.view.View.GONE); refresh(); });
        root.addView(undoBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        He.rtl(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private final List<Integer> shownColors = new ArrayList<>();

    /** A white card with a coloured status stripe; the first line (number + status) is bold and coloured. */
    private android.view.View ticketCard(int pos, String text) {
        int color = pos < shownColors.size() ? shownColors.get(pos) : Ui.PRIMARY;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackground(Theme.cardBg(this));
        card.setElevation(0);
        android.view.View stripe = new android.view.View(this);
        stripe.setBackground(Ui.rounded(color, 3, this));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(4), ViewGroup.LayoutParams.MATCH_PARENT);
        slp.setMargins(dp(8), dp(12), dp(8), dp(12));
        card.addView(stripe, slp);
        if (picking && pos < shown.size()) {
            TextView box = new TextView(this);
            box.setText(picked.contains(shown.get(pos)) ? "\u2611\uFE0F" : "\u2B1C");
            box.setTextSize(22);
            box.setGravity(android.view.Gravity.CENTER);
            card.addView(box, new LinearLayout.LayoutParams(dp(40), ViewGroup.LayoutParams.MATCH_PARENT));
        }
        TextView tv = new TextView(this);
        android.text.SpannableString sp = new android.text.SpannableString(text);
        int nl = text.indexOf('\n');
        int end = nl < 0 ? text.length() : nl;
        sp.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, end, 0);
        sp.setSpan(new android.text.style.ForegroundColorSpan(color), 0, end, 0);
        sp.setSpan(new android.text.style.RelativeSizeSpan(1.1f), 0, end, 0);
        tv.setText(sp);
        tv.setTextSize(15);
        tv.setTextColor(Ui.TEXT);
        tv.setLineSpacing(dp(4), 1f);
        tv.setTextAlignment(android.view.View.TEXT_ALIGNMENT_VIEW_START);
        tv.setPadding(dp(8), dp(12), dp(12), dp(12));
        tv.setLetterSpacing(0f);
        card.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.setLayoutDirection(T.dir());
        return card;
    }

    @Override
    protected void onPause() {
        super.onPause();
        commitPending();   // leaving the screen: a swiped ticket is deleted now
        TicketsWidget.updateAll(this);
    }

    private void refresh() {
        List<TicketDb.Ticket> all = TicketDb.get(this).all();
        int[] counts = new int[4];
        for (TicketDb.Ticket t : all) {
            if (t.isOpen()) counts[OPEN]++; else counts[CLOSED]++;
            if (t.isOverdue()) counts[OVERDUE]++;
        }
        counts[ALL] = all.size();
        for (int i = 0; i < 4; i++) {
            tabs[i].setText(NAMES[i] + " (" + counts[i] + ")");
            tabs[i].setTypeface(null, i == filter ? Typeface.BOLD : Typeface.NORMAL);
            tabs[i].setTextColor(i == filter ? Theme.MINT : (i == OVERDUE && counts[i] > 0 ? Theme.DANGER : Theme.TEXT_SECONDARY));
            tabs[i].setBackground(Theme.ripple(this,
                    Theme.pillBg(this, i == filter ? Theme.MINT_CONTAINER : Theme.SURFACE_RAISED)));
        }

        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<TicketDb.Ticket> sel = new ArrayList<>();
        for (TicketDb.Ticket t : all) {
            if (pending.contains(t.id)) continue;   // swiped away (undo still possible)
            boolean ok = filter == ALL
                    || (filter == OPEN && t.isOpen())
                    || (filter == OVERDUE && t.isOverdue())
                    || (filter == CLOSED && !t.isOpen());
            if (!ok) continue;
            if (!q.isEmpty()) {
                String hay = (t.clientName + " " + t.clientPhone + " " + t.title + " " + t.description + " "
                        + t.equipment + " " + t.mac + " " + t.outsource + " " + t.provider + " " + t.assignee + " #" + t.id).toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) continue;
            }
            sel.add(t);
        }
        // Open lists: soonest follow-up first (no follow-up last); others: newest first.
        if (filter == OPEN || filter == OVERDUE) {
            Collections.sort(sel, (a, b) -> {
                long fa = a.followupAt == 0 ? Long.MAX_VALUE : a.followupAt;
                long fb = b.followupAt == 0 ? Long.MAX_VALUE : b.followupAt;
                if (fa != fb) return fa < fb ? -1 : 1;
                return Long.compare(b.updated, a.updated);
            });
        }

        shown.clear();
        shownColors.clear();
        List<String> items = new ArrayList<>();
        for (TicketDb.Ticket t : sel) {
            shown.add(t.id);
            shownColors.add(Ui.statusColor(t.status, t.isOverdue()));
            StringBuilder sb = new StringBuilder();
            if (t.isOverdue()) sb.append(T.t("\u26A0 \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8  "));
            if ("Urgent".equals(t.priority)) sb.append(T.t("\uD83D\uDD34 \u05D3\u05D7\u05D5\u05E3  "));
            sb.append('#').append(t.id).append("  ").append(He.status(t.status)).append('\n');
            sb.append(t.clientName.isEmpty() ? T.t("(\u05DC\u05DC\u05D0 \u05DC\u05E7\u05D5\u05D7)") : t.clientName).append(" \u2014 ").append(t.title);
            if (t.followupAt > 0 && t.isOpen()) sb.append(T.t("\n\u05DE\u05E2\u05E7\u05D1: ")).append(TicketDb.fmt(t.followupAt));
            if (!t.provider.isEmpty() || !t.outsource.isEmpty())
                sb.append(T.t("\n\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5: ")).append(t.provider).append(t.provider.isEmpty() || t.outsource.isEmpty() ? "" : " - ").append(t.outsource);
            if (!t.outStatus.isEmpty()) sb.append("  [").append(Outsource.label(t.outStatus)).append("]");
            if (!t.assignee.isEmpty()) sb.append("\n\uD83D\uDC77 ").append(t.assignee);
            items.add(sb.toString());
        }
        adapter.clear();
        adapter.addAll(items);
        empty.setText(items.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05DB\u05D0\u05DF.") : "");
        picked.retainAll(shown);
        pickLabels();
    }

    private void setPicking(boolean on) {
        picking = on;
        picked.clear();
        pickBar.setVisibility(on ? android.view.View.VISIBLE : android.view.View.GONE);
        pickBtn.setText(on ? "\u2715 " + T.t("\u05E1\u05D9\u05D5\u05DD \u05D1\u05D7\u05D9\u05E8\u05D4") : "\u2611\uFE0F " + T.t("\u05D1\u05D7\u05D9\u05E8\u05D4"));
        adapter.notifyDataSetChanged();
        pickLabels();
    }

    private void pickLabels() {
        if (pickAll == null) return;
        boolean all = !shown.isEmpty() && picked.containsAll(shown);
        pickAll.setText(all ? "\u2B1C " + T.t("\u05D1\u05D8\u05DC \u05D4\u05DB\u05DC") : "\u2611\uFE0F " + T.t("\u05D1\u05D7\u05E8 \u05D4\u05DB\u05DC") + " (" + shown.size() + ")");
        pickDel.setText("\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05E7") + " (" + picked.size() + ")");
        pickDel.setEnabled(!picked.isEmpty());
    }

    /** \uD83D\uDDD1\uFE0F Delete the ticked tickets at once (asks first; and the fingerprint / screen lock, when set for deleting). */
    private void deletePicked() {
        if (picked.isEmpty()) return;
        final List<Long> ids = new ArrayList<>(picked);
        new android.app.AlertDialog.Builder(this)
                .setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7") + " " + ids.size() + " " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA? \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E9\u05D7\u05D6\u05E8."))
                .setPositiveButton("\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05E7"), (d, w) -> Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA") + " " + ids.size() + " " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"), () -> {
                    for (long id : ids) deleteNow(id);
                    android.widget.Toast.makeText(this, "\uD83D\uDDD1\uFE0F " + ids.size() + " " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E0\u05DE\u05D7\u05E7\u05D5"), android.widget.Toast.LENGTH_SHORT).show();
                    setPicking(false);
                    refresh();
                }))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private void deleteNow(long id) {
        TicketDb db = TicketDb.get(this);
        TicketDb.Ticket t = db.load(id);
        Followups.cancel(this, id);
        if (t != null) try { Followups.removeEvent(this, t); } catch (Throwable ignored) { Err.log(ignored); }
        db.delete(id);
    }

    /** A swiped ticket goes away at once; it is really deleted after a few seconds (or on leaving the screen) unless "undo". */
    private void swipeDelete(long id) {
        Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4 #") + id, () -> {
            pending.add(id);
            refresh();
            undoBar.setText("\uD83D\uDDD1\uFE0F " + (pending.size() == 1 ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id + " " + T.t("\u05E0\u05DE\u05D7\u05E7\u05D4") : pending.size() + " " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E0\u05DE\u05D7\u05E7\u05D5")) + "   \u00B7   \u21A9\uFE0F " + T.t("\u05D1\u05D8\u05DC"));
            undoBar.setVisibility(android.view.View.VISIBLE);
            h.removeCallbacks(commit);
            h.postDelayed(commit, 5000);
        });
    }

    private void commitPending() {
        h.removeCallbacks(commit);
        if (pending.isEmpty()) return;
        for (long id : new ArrayList<>(pending)) deleteNow(id);
        pending.clear();
        if (undoBar != null) undoBar.setVisibility(android.view.View.GONE);
        TicketsWidget.updateAll(this);
    }

    /** \uD83D\uDC49 Swipe a ticket to the right = quick delete (with undo). Up / down still scrolls, a tap still opens it. */
    private void swipeToDelete(final ListView lv) {
        final int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop() * 2;
        lv.setOnTouchListener(new android.view.View.OnTouchListener() {
            float x0, y0; boolean swiping; android.view.View row; int pos = -1;
            @Override public boolean onTouch(android.view.View v, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        x0 = e.getX(); y0 = e.getY(); swiping = false;
                        pos = picking ? -1 : lv.pointToPosition((int) x0, (int) y0);
                        row = pos < 0 ? null : lv.getChildAt(pos - lv.getFirstVisiblePosition());
                        return false;
                    case android.view.MotionEvent.ACTION_MOVE: {
                        if (row == null) return false;
                        float dx = e.getX() - x0, dy = e.getY() - y0;
                        if (!swiping && dx > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                            swiping = true;
                            lv.requestDisallowInterceptTouchEvent(true);
                            android.view.MotionEvent c = android.view.MotionEvent.obtain(e);   // no click / long press / scroll for this touch
                            c.setAction(android.view.MotionEvent.ACTION_CANCEL);
                            lv.onTouchEvent(c); c.recycle();
                        }
                        if (swiping) { float t = Math.max(0, dx); row.setTranslationX(t); row.setAlpha(1f - Math.min(0.7f, t / row.getWidth())); return true; }
                        return false;
                    }
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL: {
                        if (!swiping) return false;
                        swiping = false;
                        final android.view.View r = row; final int p = pos; row = null;
                        float dx = e.getX() - x0;
                        if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP && dx > r.getWidth() * 0.35f && p < shown.size()) {
                            final long id = shown.get(p);
                            r.animate().translationX(r.getWidth()).alpha(0f).setDuration(150).withEndAction(() -> { r.setTranslationX(0); r.setAlpha(1f); swipeDelete(id); }).start();
                        } else r.animate().translationX(0).alpha(1f).setDuration(150).start();
                        return true;
                    }
                }
                return false;
            }
        });
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
