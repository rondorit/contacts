package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;

/** Task list with filters; tap to edit, tick to complete. */
public class TasksActivity extends Activity {
    private static final String[] FILTERS = {T.t("\u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), T.t("\u05D4\u05D9\u05D5\u05DD"), T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"), T.t("\u05D1\u05D5\u05E6\u05E2\u05D5"), T.t("\u05D4\u05DB\u05DC")};
    private int filter = 0;
    private String listFilter = "";
    private LinearLayout listRow;
    private LinearLayout list;
    private TextView countTv;
    private EditText searchBox, quick;
    private String query = "";
    private final TextView[] tabs = new TextView[FILTERS.length];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Modules.gate(this, Modules.TASKS)) return;
        setTitle(T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 12);
        root.setPadding(p, p, p, 0);
        // ---- header: title + open count + icon tools (search / board / my day)
        LinearLayout head = new LinearLayout(this);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView ht = Ui.text(this, T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), 21, Theme.TEXT_PRIMARY, true);
        head.addView(ht);
        countTv = new TextView(this);
        countTv.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        countTv.setTextSize(12);
        countTv.setTextColor(Theme.MINT);
        countTv.setPadding(Ui.dp(this, 7), Ui.dp(this, 1), Ui.dp(this, 7), Ui.dp(this, 1));
        countTv.setBackground(Ui.rounded(0xFF1C2B27, 6, this));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.setMargins(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        head.addView(countTv, clp);
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        head.addView(iconBtn(R.drawable.ic_t_search, T.t("\u05D7\u05D9\u05E4\u05D5\u05E9"), 36, v -> toggleSearch()));
        head.addView(iconBtn(R.drawable.ic_t_board, T.t("\u05DC\u05D5\u05D7"), 36, v -> startActivity(new Intent(this, TasksBoardActivity.class))));
        head.addView(iconBtn(R.drawable.ic_t_today, T.t("\u05D4\u05D9\u05D5\u05DD \u05E9\u05DC\u05D9"), 36, v -> startActivity(new Intent(this, TodayActivity.class))));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        root.addView(head, hlp);

        searchBox = new EditText(this);
        searchBox.setHint(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05D1\u05DB\u05D5\u05EA\u05E8\u05EA, \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8, \u05E4\u05E8\u05D8\u05D9\u05DD"));
        searchBox.setSingleLine(true);
        searchBox.setTextSize(14);
        Ui.styleField(searchBox);
        searchBox.setVisibility(View.GONE);
        searchBox.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            public void onTextChanged(CharSequence x, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable e) { query = e.toString().trim().toLowerCase(java.util.Locale.ROOT); refresh(); }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 40));
        slp.setMargins(0, 0, 0, Ui.dp(this, 8));
        root.addView(searchBox, slp);

        // ---- quick add: type and save in one tap ("\u05DE\u05D7\u05E8 10 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05D3\u05E0\u05D9"); \uD83C\uDFA4 = same by voice; empty + = full form
        LinearLayout qa = new LinearLayout(this);
        qa.setGravity(android.view.Gravity.CENTER_VERTICAL);
        quick = new EditText(this);
        quick.setHint(T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D4\u05D9\u05E8\u05D4\u2026 (\u05DE\u05D7\u05E8 10 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05D3\u05E0\u05D9)"));
        quick.setSingleLine(true);
        quick.setTextSize(14);
        quick.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        Ui.styleField(quick);
        quick.setOnEditorActionListener((v, id, ev) -> { quickAdd(); return true; });
        qa.addView(quick, new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1f));
        View mic = iconBtn(R.drawable.ic_t_mic, T.t("\u05D1\u05E7\u05D5\u05DC"), 42, v -> voice());
        qa.addView(mic);
        ImageView plus = (ImageView) iconBtn(R.drawable.ic_t_add, T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4"), 42, v -> quickAdd());
        plus.setBackground(Ui.rounded(Theme.MINT, 8, this));
        plus.setColorFilter(Theme.ON_MINT);
        plus.setOnLongClickListener(v -> { Tasks.Task nt = new Tasks.Task(); nt.list = listFilter; nt.title = quick.getText().toString().trim(); quick.setText(""); edit(nt); return true; });
        qa.addView(plus);
        root.addView(qa, new LinearLayout.LayoutParams(-1, -2));

        android.widget.HorizontalScrollView ls = new android.widget.HorizontalScrollView(this);
        ls.setHorizontalScrollBarEnabled(false);
        listRow = new LinearLayout(this);
        ls.addView(listRow);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.setMargins(0, Ui.dp(this, 8), 0, 0);
        root.addView(ls, llp);

        // Status filters: four equal parts in one row (no sideways scrolling).
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        tabRow.setBackground(Ui.rounded(0xFF172022, 8, this));
        for (int i = 0; i < FILTERS.length; i++) {
            final int f = i;
            TextView b = pill("", 13, 34);
            b.setOnClickListener(v -> { filter = f; refresh(); });
            tabRow.addView(b, new LinearLayout.LayoutParams(0, Ui.dp(this, 34), 1f));
            tabs[i] = b;
        }
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        root.addView(tabRow, tlp);

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, Ui.dp(this, 24));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        He.rtl(this);

        // Open the requested task only once: not again when Android rebuilds the screen
        // (back from the camera / contacts, or reopened from recent apps).
        boolean fresh = savedInstanceState == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0;
        Intent req = getIntent();
        setIntent(new Intent(this, TasksActivity.class));
        if (!fresh) return;
        long sn = req.getLongExtra("snooze", 0);
        if (sn > 0) {
            Tasks.Task st = Tasks.load(this, sn);
            if (st != null) snooze(st);
        }
        long id = req.getLongExtra(Tasks.EXTRA_ID, 0);
        if (id > 0) {
            Tasks.Task t = Tasks.load(this, id);
            if (t != null) edit(t);
        } else if (req.getBooleanExtra("new", false)) {
            Tasks.Task t = new Tasks.Task();
            t.client = str(req.getStringExtra(TicketActivity.EXTRA_NAME));
            t.phone = str(req.getStringExtra(TicketActivity.EXTRA_PHONE));
            t.ticketId = req.getLongExtra(TicketActivity.EXTRA_TICKET, 0);
            t.title = str(req.getStringExtra("title"));
            t.notes = str(req.getStringExtra("notes"));
            t.dueAt = req.getLongExtra("due", 0);
            // a place shared from Google Maps (ShareActivity): the task reminds on arriving there
            double pla = req.getDoubleExtra("place_lat", 0), plo = req.getDoubleExtra("place_lng", 0);
            if (pla != 0 || plo != 0) { t.place = str(req.getStringExtra("place")); t.lat = pla; t.lng = plo; t.radius = 200; }
            if (req.getBooleanExtra("voice", false)) { voice(); return; }
            edit(t);
        }
    }

    private static String str(String s) {
        return s == null ? "" : s;
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tasks.clearStale(this);   // badge = notifications in the shade: drop stale ones
        Geo.resume(this);
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        TasksWidget.updateAll(this);
    }

    private boolean matches(Tasks.Task t, int f) {
        if (!listFilter.isEmpty() && !listFilter.equals(t.list)) return false;
        if (!query.isEmpty() && !(t.title + " " + t.client + " " + t.notes + " " + t.assignee + " " + t.place)
                .toLowerCase(java.util.Locale.ROOT).contains(query)) return false;
        switch (f) {
            case 0: return !t.isDone();
            case 1: return !t.isDone() && t.isToday();
            case 2: return t.isOverdue();
            case 3: return t.isDone();
            default: return true;
        }
    }

    /** One look for the screen's buttons: centred, one line, fixed height. */
    private TextView pill(String text, int sp, int heightDp) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(sp);
        b.setGravity(android.view.Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setTypeface(Theme.typeface(1));
        b.setTextColor(Theme.TEXT_PRIMARY);
        b.setMinHeight(Ui.dp(this, heightDp));
        b.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        b.setClickable(true);
        return b;
    }

    /** Square icon button (vector icon, one colour), with a description for TalkBack. */
    private View iconBtn(int icon, String desc, int sizeDp, View.OnClickListener l) {
        ImageView b = new ImageView(this);
        b.setImageResource(icon);
        b.setColorFilter(0xFFB9C4C2);
        int pd = Ui.dp(this, sizeDp >= 40 ? 10 : 8);
        b.setPadding(pd, pd, pd, pd);
        android.graphics.drawable.GradientDrawable g = Ui.rounded(0xFF151C1D, 8, this);
        g.setStroke(Ui.dp(this, 1), Theme.HAIRLINE);
        b.setBackground(g);
        b.setContentDescription(desc);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, sizeDp), Ui.dp(this, sizeDp));
        lp.setMarginStart(Ui.dp(this, 6));
        b.setLayoutParams(lp);
        return b;
    }

    private void toggleSearch() {
        boolean show = searchBox.getVisibility() != View.VISIBLE;
        searchBox.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            searchBox.requestFocus();
        } else {
            searchBox.setText("");
            query = "";
            refresh();
        }
    }

    /** Saves a task from the quick line (date / time / contact understood), without opening the form. */
    /** "\u05DB\u05E9\u05D0\u05D2\u05D9\u05E2 \u05D4\u05D1\u05D9\u05EA\u05D4 / \u05D1\u05E2\u05D1\u05D5\u05D3\u05D4\u2026": the task gets that fixed place as its arrival reminder. */
    private void atPlace(Tasks.Task t) {
        MyPlaces.Said s = MyPlaces.match(this, t.title);
        if (s == null) return;
        t.place = s.place.name;
        t.lat = s.place.lat;
        t.lng = s.place.lng;
        t.radius = 200;
        if (!s.rest.isEmpty()) t.title = s.rest.substring(0, 1).toUpperCase() + s.rest.substring(1);
        if (!Geo.backgroundGranted(this)) Geo.ensureBackground(this);
    }

    /** New task whose text shows a purchase / outsourcing need: offer suppliers right away. */
    private void suggestNeed(final Tasks.Task t) {
        Market.suggest(this, t.title + " " + t.notes, (biz, ph, kind) -> {
            Tasks.Task cur = Tasks.load(this, t.id);
            if (cur == null) return;
            cur.notes = (cur.notes + "\n" + Market.note(biz, ph, kind)).trim();
            Tasks.save(this, cur);
            refresh();
        }, null);
    }

    private void quickAdd() {
        String txt = quick.getText().toString().trim();
        if (txt.isEmpty()) { Tasks.Task nt = new Tasks.Task(); nt.list = listFilter; edit(nt); return; }
        HebrewWhen.Parsed p = HebrewWhen.parse(txt);
        final Tasks.Task t = new Tasks.Task();
        t.title = p.rest.isEmpty() ? txt : p.rest;
        t.dueAt = p.when;
        t.list = listFilter;
        atPlace(t);
        quick.setText("");
        VoiceContact.apply(this, t.title, t, () -> {
            Tasks.save(this, t);
            refresh();
            suggestNeed(t);
            android.widget.Toast.makeText(this, T.t("\u2714 \u05E0\u05E9\u05DE\u05E8\u05D4: ") + t.title
                    + (t.dueAt > 0 ? " \u00B7 " + TicketDb.fmt(t.dueAt) : "") + (t.client.isEmpty() ? "" : " \u00B7 " + t.client), android.widget.Toast.LENGTH_SHORT).show();
        });
    }

    private void navigate(Tasks.Task t) {
        String q = (t.lat != 0 || t.lng != 0) ? String.format(java.util.Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f", t.lat, t.lng, t.lat, t.lng)
                : "geo:0,0?q=" + android.net.Uri.encode(t.place.isEmpty() ? Car.addressOf(this, t.client, t.phone) : t.place);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(q)));
        } catch (Exception e) {
            toast(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05E0\u05D9\u05D5\u05D5\u05D8"));
        }
    }

    private TextView toolBtn(String text, View.OnClickListener l) {
        TextView b = pill(text, 14, 42);
        b.setBackground(Theme.buttonShape(this, false));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1f);
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /** A steady colour for each list name. */
    static int listColor(String name) {
        int[] pal = {0xFF3FB68B, 0xFF58A6FF, 0xFFD29922, 0xFFBC8CFF, 0xFFFF7B72, 0xFF39C5CF, 0xFFF778BA};
        return pal[Math.abs(name.hashCode()) % pal.length];
    }

    static List<String> listNames(List<Tasks.Task> all) {
        List<String> out = new java.util.ArrayList<>();
        for (Tasks.Task t : all) if (!t.list.isEmpty() && !out.contains(t.list)) out.add(t.list);
        java.util.Collections.sort(out);
        return out;
    }

    private void drawLists(List<Tasks.Task> all) {
        listRow.removeAllViews();
        List<String> names = listNames(all);
        if (names.isEmpty()) return;
        names.add(0, "");
        for (final String n : names) {
            TextView chip = Ui.text(this, n.isEmpty() ? T.t("\uD83D\uDCC2 \u05DB\u05DC \u05D4\u05E8\u05E9\u05D9\u05DE\u05D5\u05EA") : "\u25CF " + n, 13,
                    n.equals(listFilter) ? 0xFF0D1117 : (n.isEmpty() ? Ui.TEXT : listColor(n)), true);
            chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
            int cc = n.isEmpty() ? Theme.MINT : listColor(n);
            android.graphics.drawable.GradientDrawable cg = Ui.rounded(n.equals(listFilter) ? 0xFF16201F : 0x00000000, 6, this);
            cg.setStroke(Ui.dp(this, 1), n.equals(listFilter) ? cc : Theme.HAIRLINE);
            chip.setBackground(cg);
            chip.setTextColor(n.isEmpty() && !n.equals(listFilter) ? Theme.TEXT_PRIMARY : cc);
            chip.setOnClickListener(v -> { listFilter = n; refresh(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), Ui.dp(this, 4));
            listRow.addView(chip, lp);
        }
    }

    private void refresh() {
        List<Tasks.Task> all = Tasks.all(this);
        drawLists(all);
        for (int i = 0; i < FILTERS.length; i++) {
            int n = 0;
            for (Tasks.Task t : all) if (matches(t, i)) n++;
            tabs[i].setText(FILTERS[i] + " " + n);
            boolean sel = i == filter;
            tabs[i].setTextColor(sel ? Theme.ON_MINT : (i == 2 && n > 0 ? Ui.RED : Theme.TEXT_PRIMARY));
            tabs[i].setBackground(sel ? Ui.rounded(Theme.MINT, 6, this) : null);
        }
        int open = 0;
        for (Tasks.Task x : all) if (!x.isDone() && (listFilter.isEmpty() || listFilter.equals(x.list))) open++;
        if (countTv != null) countTv.setText(String.valueOf(open));
        list.removeAllViews();
        int shown = 0;
        for (final Tasks.Task t : all) {
            if (!matches(t, filter)) continue;
            shown++;
            list.addView(row(t));
        }
        if (shown == 0) {
            TextView e = Ui.text(this, filter == 3 ? T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D5\u05E9\u05DC\u05DE\u05D5 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA") : T.t("\u05D0\u05D9\u05DF \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DB\u05D0\u05DF \uD83C\uDF89"), 16, Ui.MUTED, false);
            e.setPadding(0, Ui.dp(this, 24), 0, 0);
            e.setGravity(android.view.Gravity.CENTER);
            list.addView(e);
        }
    }

    private View row(final Tasks.Task t) {
        // Dense row: status bar \u00B7 check \u00B7 title + meta \u00B7 quick actions. Tap = edit, long press = all actions.
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(android.view.Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.rounded(0xFF151C1D, 8, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, 3), 0, Ui.dp(this, 3));
        card.setLayoutParams(lp);
        card.setMinimumHeight(Ui.dp(this, 56));

        View bar = new View(this);
        int barColor = t.isDone() ? Theme.HAIRLINE : t.isOverdue() ? Ui.RED : "High".equals(t.priority) ? 0xFFFFA657
                : t.stage == 1 ? 0xFF58A6FF : Theme.HAIRLINE;
        bar.setBackground(Ui.rounded(barColor, 2, this));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(this, 3), ViewGroup.LayoutParams.MATCH_PARENT);
        blp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        card.addView(bar, blp);

        final TextView cb = new TextView(this);
        cb.setGravity(android.view.Gravity.CENTER);
        cb.setTextSize(20);
        cb.setText(t.isDone() ? "\u2713" : "");
        cb.setTextColor(Theme.ON_MINT);
        android.graphics.drawable.GradientDrawable cbg = Ui.rounded(t.isDone() ? Theme.MINT : 0x00000000, 7, this);
        if (!t.isDone()) cbg.setStroke(Ui.dp(this, 2), 0xFF8E9C9A);
        cb.setBackground(cbg);
        cb.setContentDescription(T.t("\u05D1\u05D5\u05E6\u05E2"));
        cb.setOnClickListener(v -> { Tasks.setDone(this, t.id, !t.isDone()); refresh(); });
        // Bigger box (32dp) inside a 52dp touch area, so it is easy to hit with a thumb.
        FrameLayout cbHit = new FrameLayout(this);
        cbHit.addView(cb, new FrameLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32), android.view.Gravity.CENTER));
        cbHit.setOnClickListener(v -> cb.performClick());
        card.addView(cbHit, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        TextView title = Ui.text(this, t.title, 15, Theme.TEXT_PRIMARY, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (t.isDone()) {
            title.setPaintFlags(title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            title.setTextColor(Ui.MUTED);
        }
        txt.addView(title);
        android.text.SpannableStringBuilder meta = new android.text.SpannableStringBuilder();
        if (t.dueAt > 0) {
            int st = meta.length();
            meta.append(TicketDb.fmt(t.dueAt));
            meta.setSpan(new android.text.style.TypefaceSpan("monospace"), st, meta.length(), 0);
            if (t.isOverdue()) meta.setSpan(new android.text.style.ForegroundColorSpan(Ui.RED), st, meta.length(), 0);
        }
        if (!t.list.isEmpty() && listFilter.isEmpty()) {
            if (meta.length() > 0) meta.append("  \u00B7  ");
            int st = meta.length();
            meta.append(t.list);
            meta.setSpan(new android.text.style.ForegroundColorSpan(listColor(t.list)), st, meta.length(), 0);
        }
        if (!t.client.isEmpty()) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append(t.client);
        if (!t.assignee.isEmpty()) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append("\uD83D\uDC77 ").append(t.assignee);
        if (t.hasPlace()) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append(t.placeOut ? "\uD83D\uDEAA " : "\uD83D\uDCCD ").append(t.place);
        int extraPl = Geo.spots(t.places).size();
        if (t.hasPlace() && extraPl > 0) meta.append(" +").append(String.valueOf(extraPl));
        if (!t.repeat.isEmpty()) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append("\uD83D\uDD01");
        if (!t.trig.isEmpty()) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append(Triggers.describe(t.trig));
        int nph = t.id > 0 ? Media.photos(this, "k" + t.id).size() : 0;
        if (nph > 0) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append("\uD83D\uDCF7").append(String.valueOf(nph));
        int nfi = t.id > 0 ? TaskFiles.list(this, "k" + t.id).size() : 0;
        if (nfi > 0) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append("\uD83D\uDCCE").append(String.valueOf(nfi));
        if (t.stage == 1 && !t.isDone()) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append(T.t("\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC"));
        if (t.ticketId > 0) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append("#").append(String.valueOf(t.ticketId));
        if (!t.handlerKind.isEmpty() && !"team".equals(t.handlerKind)) meta.append(meta.length() > 0 ? "  \u00B7  " : "").append(TicketTasks.handlerLine(t));
        if (meta.length() > 0) {
            TextView mv = Ui.text(this, "", 12, 0xFF8E9C9A, false);
            mv.setText(meta);
            mv.setSingleLine(true);
            mv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            txt.addView(mv);
        }
        if (!t.notes.isEmpty()) {
            TextView nv = Ui.text(this, t.notes.replace('\n', ' '), 12, 0xFF6F7F7C, false);
            nv.setMaxLines(1);
            nv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            txt.addView(nv);
        }
        if (!t.items.isEmpty()) {
            txt.addView(Ui.text(this, t.progress(), 13, t.checkedCount() == t.items.size() ? Ui.PRIMARY : Ui.MUTED, true));
            for (final Tasks.Check k : t.items) {
                CheckBox ib = new CheckBox(this);
                ib.setText(k.text);
                ib.setTextSize(14);
                ib.setChecked(k.done);
                if (k.done) ib.setPaintFlags(ib.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                ib.setOnClickListener(v -> {
                    k.done = ib.isChecked();
                    Tasks.save(this, t);
                    if (!t.isDone() && t.checkedCount() == t.items.size()) {
                        new AlertDialog.Builder(this)
                                .setMessage(T.t("\u05DB\u05DC \u05D4\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05E1\u05D5\u05DE\u05E0\u05D5. \u05DC\u05E1\u05DE\u05DF \u05D0\u05EA \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DB\u05D1\u05D5\u05E6\u05E2\u05D4?"))
                                .setPositiveButton(T.t("\u2714 \u05DB\u05DF"), (d, w) -> { Tasks.setDone(this, t.id, true); refresh(); })
                                .setNegativeButton(T.t("\u05DC\u05D0"), (d, w) -> refresh())
                                .show();
                    } else {
                        refresh();
                    }
                });
                txt.addView(ib);
            }
        }
        card.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // quick actions
        if (!t.isDone()) {
            if (t.hasPlace() || t.lat != 0 || t.lng != 0) card.addView(quickBtn(R.drawable.ic_t_nav, T.t("\u05E0\u05D5\u05D5\u05D8"), v -> navigate(t)));
            if (!t.phone.isEmpty()) {
                card.addView(quickBtn(R.drawable.ic_t_phone, T.t("\u05D4\u05EA\u05E7\u05E9\u05E8"), v -> startActivity(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + t.phone)))));
                card.addView(quickBtn(R.drawable.ic_t_chat, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), v -> contactAction(1, t.client, t.phone, t.email, t.title, t.notes, "k" + t.id)));
            }
        }
        View end = new View(this);
        card.addView(end, new LinearLayout.LayoutParams(Ui.dp(this, 6), 1));
        card.setOnClickListener(v -> edit(t));
        card.setOnLongClickListener(v -> { more(t); return true; });
        return card;
    }

    private View quickBtn(int icon, String desc, View.OnClickListener l) {
        ImageView b = new ImageView(this);
        b.setImageResource(icon);
        b.setColorFilter(0xFF9FB0AD);
        int pd = Ui.dp(this, 8);
        b.setPadding(pd, pd, pd, pd);
        b.setBackground(Ui.rounded(0xFF1C2628, 8, this));
        b.setContentDescription(desc);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        lp.setMarginStart(Ui.dp(this, 6));
        b.setLayoutParams(lp);
        return b;
    }

    // ------------------------------------------------------------------ editor

    /** The task's history in the editor: e-mails / WhatsApp / answers logged in the notes, and the attached files (tap = open). */
    private void history(LinearLayout lay, final Tasks.Task t) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        StringBuilder cur = null;
        for (String l : t.notes.split("\n")) {
            if (l.matches("^\\d\\d/\\d\\d \\d\\d:\\d\\d  .*")) {
                if (cur != null) lines.add(cur.toString());
                cur = new StringBuilder(l);
            } else if (cur != null) cur.append('\n').append(l);
        }
        if (cur != null) lines.add(cur.toString());
        java.util.List<java.io.File> files = TaskFiles.list(this, "k" + t.id);
        // reminders linked to this task
        java.util.List<org.json.JSONObject> rems = new java.util.ArrayList<>();
        try {
            org.json.JSONArray ra = Reminders.all(this);
            for (int i = 0; i < ra.length(); i++) {
                org.json.JSONObject r = ra.getJSONObject(i), l = r.optJSONObject("link");
                if (!r.optBoolean("deleted") && l != null && "task".equals(l.optString("kind")) && String.valueOf(t.id).equals(l.optString("lid"))) rems.add(r);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        final java.util.List<org.json.JSONObject> lists = new java.util.ArrayList<>();
        for (java.util.Iterator<org.json.JSONObject> it = rems.iterator(); it.hasNext(); ) { org.json.JSONObject r = it.next(); if (r.optJSONArray("items") != null) { lists.add(r); it.remove(); } }
        for (org.json.JSONObject r : rems) {
            long at = r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when");
            lines.add("\u23F0 " + r.optString("text") + (at > 0 ? "  \u00B7 " + TicketDb.fmt(at) : "") + (r.optBoolean("done") ? "  \u2713" : ""));
        }
        if (lines.isEmpty() && files.isEmpty() && lists.isEmpty()) return;
        lay.addView(Ui.text(this, "\uD83D\uDCDC " + T.t("\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D4") + " (" + (lines.size() + files.size()) + ")", 13, Ui.MUTED, true));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        box.setBackgroundColor(0x14FFFFFF);
        final java.util.List<String> shown = new java.util.ArrayList<>();
        for (int i = lines.size() - 1; i >= 0; i--) shown.add(lines.get(i));   // newest first
        final NoteSum.State st = new NoteSum.State();
        final LinearLayout entries = new LinearLayout(this);
        entries.setOrientation(LinearLayout.VERTICAL);
        box.addView(entries);
        final String ctx = "\u05DE\u05E9\u05D9\u05DE\u05D4: " + t.title + (t.client == null || t.client.isEmpty() ? "" : " \u00B7 " + t.client);
        final Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            entries.removeAllViews();
            NoteSum.render(this, entries, "k" + t.id, ctx, shown, true, st, (into, i) -> {
                TextView v = Ui.text(this, shown.get(i), 13, Ui.TEXT, false);
                v.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
                into.addView(v);
            }, () -> draw[0].run());
        };
        draw[0].run();
        for (final org.json.JSONObject r : lists) {
            org.json.JSONArray its = r.optJSONArray("items");
            int dn = 0;
            for (int i = 0; i < its.length(); i++) if (its.optJSONObject(i) != null && its.optJSONObject(i).optBoolean("d")) dn++;
            TextView v = Ui.text(this, "\uD83D\uDCDD " + r.optString("text") + "  \u00B7 \u2611 " + dn + "/" + its.length(), 13, Theme.MINT, false);
            v.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            final String rid = r.optString("id");
            v.setOnClickListener(x -> RemindersActivity.openId(this, rid));
            box.addView(v);
        }
        for (final java.io.File f : files) {
            TextView v = Ui.text(this, "\uD83D\uDCCE " + TaskFiles.shownName(f) + "  \u00B7 " + TicketDb.fmt(f.lastModified()), 13, Theme.MINT, false);
            v.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            v.setOnClickListener(x -> TaskFiles.open(this, f));
            box.addView(v);
        }
        lay.addView(box);
    }

    private void edit(final Tasks.Task t) {
        // The list's copy may be older than the database: an e-mail / WhatsApp answer may have been added since.
        if (t.id > 0) {
            Tasks.Task fresh = Tasks.load(this, t.id);
            if (fresh != null) t.notes = fresh.notes;
        }
        final String notesAtOpen = t.notes;
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        lay.setLayoutDirection(T.dir());
        final EditText title = new EditText(this);
        title.setHint("\u270F\uFE0F " + T.t("\u05DE\u05D4 \u05E6\u05E8\u05D9\u05DA \u05DC\u05E2\u05E9\u05D5\u05EA?"));
        title.setText(t.title);
        title.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        lay.addView(title);
        final EditText notes = new EditText(this);
        notes.setHint("\uD83D\uDCDD " + T.t("\u05E4\u05E8\u05D8\u05D9\u05DD (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"));
        notes.setText(t.notes);
        notes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        notes.setMaxLines(6);   // a long log scrolls inside the field; the history below is summarised and folded
        notes.setVerticalScrollBarEnabled(true);
        lay.addView(notes);
        if (t.id > 0) history(lay, t);

        // ---- to-do list
        final List<Tasks.Check> work = new java.util.ArrayList<>();
        for (Tasks.Check k : t.items) work.add(new Tasks.Check(k.text, k.done));
        lay.addView(Ui.text(this, T.t("\u2611\uFE0F \u05E8\u05E9\u05D9\u05DE\u05EA \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD (Todo)"), 13, Ui.MUTED, true));
        final LinearLayout checks = new LinearLayout(this);
        checks.setOrientation(LinearLayout.VERTICAL);
        lay.addView(checks);
        LinearLayout addRow = new LinearLayout(this);
        addRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        final EditText newItem = new EditText(this);
        newItem.setHint(T.t("\u05E4\u05E8\u05D9\u05D8 \u05D7\u05D3\u05E9\u2026"));
        newItem.setSingleLine(true);
        newItem.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        addRow.addView(newItem, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button plus = new Button(this);
        plus.setText("\u2795");
        addRow.addView(plus);
        lay.addView(addRow);
        final Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            checks.removeAllViews();
            for (final Tasks.Check k : work) {
                LinearLayout r = new LinearLayout(this);
                r.setGravity(android.view.Gravity.CENTER_VERTICAL);
                CheckBox cb = new CheckBox(this);
                cb.setText(k.text);
                cb.setChecked(k.done);
                cb.setOnCheckedChangeListener((b, on) -> k.done = on);
                r.addView(cb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView x = Ui.text(this, "\u2716", 16, Ui.MUTED, false);
                x.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
                x.setOnClickListener(v -> { work.remove(k); draw[0].run(); });
                r.addView(x);
                checks.addView(r);
            }
        };
        draw[0].run();
        final Runnable addIt = () -> {
            String txt = newItem.getText().toString().trim();
            if (txt.isEmpty()) return;
            // Several lines pasted at once become several items.
            for (String line : txt.split("\n")) if (!line.trim().isEmpty()) work.add(new Tasks.Check(line.trim(), false));
            newItem.setText("");
            draw[0].run();
        };
        plus.setOnClickListener(v -> addIt.run());
        newItem.setOnEditorActionListener((v, id, ev) -> { addIt.run(); return true; });

        final long[] due = {t.dueAt};
        final TextView dueTv = link(lay, due[0] > 0 ? "\uD83D\uDCC5 " + TicketDb.fmt(due[0]) + " \u25BE" : T.t("\uD83D\uDCC5 \u05EA\u05D0\u05E8\u05D9\u05DA \u05D5\u05E9\u05E2\u05D4 \u25BE"));
        dueTv.setOnClickListener(v -> pickDue(due, dueTv));
        final CheckBox remind = new CheckBox(this);
        remind.setText(T.t("\uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05D6\u05DE\u05DF"));
        remind.setChecked(t.remind);
        lay.addView(remind);

        // ---- arrival reminder: one or more places (map / current location / address)
        final List<Geo.Spot> spots = new java.util.ArrayList<>();
        if (t.hasPlace()) {
            Geo.Spot first = new Geo.Spot();
            first.name = t.place;
            first.lat = t.lat;
            first.lng = t.lng;
            first.r = t.radius > 0 ? t.radius : 200;
            spots.add(first);
        }
        spots.addAll(Geo.spots(t.places));
        final LinearLayout plBox = new LinearLayout(this);
        plBox.setOrientation(LinearLayout.VERTICAL);
        final TextView plTv = link(lay, "");
        lay.addView(plBox);
        final Runnable[] drawPl = new Runnable[1];
        final TextView plCheck = Ui.text(this, "\uD83E\uDE7A " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD"), 13, Theme.TEXT_SECONDARY, false);
        plCheck.setPadding(Ui.dp(this, 26), Ui.dp(this, 2), 0, Ui.dp(this, 6));
        plCheck.setOnClickListener(v -> Geo.diagnose(this));
        final boolean[] plOut = {t.placeOut};
        final TextView plDir = Ui.text(this, "", 14, Theme.MINT, true);
        plDir.setPadding(Ui.dp(this, 26), Ui.dp(this, 4), 0, Ui.dp(this, 6));
        plDir.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("\uD83D\uDCCD " + T.t("\u05DE\u05EA\u05D9 \u05DC\u05D4\u05D6\u05DB\u05D9\u05E8?"))
                .setItems(new String[]{"\uD83D\uDCCD " + T.t("\u05D1\u05D4\u05D2\u05E2\u05D4 \u05DC\u05DE\u05E7\u05D5\u05DD"), "\uD83D\uDEAA " + T.t("\u05D1\u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05D4\u05DE\u05E7\u05D5\u05DD (\u05DC\u05DE\u05E9\u05DC: \u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05D4\u05DE\u05E9\u05E8\u05D3 / \u05DE\u05D4\u05D1\u05D9\u05EA)")}, (d, w) -> { plOut[0] = w == 1; drawPl[0].run(); }).show());
        drawPl[0] = () -> {
            plTv.setText(spots.isEmpty() ? "\uD83D\uDCCD " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05E4\u05D9 \u05DE\u05E7\u05D5\u05DD \u2013 \u05D1\u05D4\u05D2\u05E2\u05D4 / \u05D1\u05D9\u05E6\u05D9\u05D0\u05D4") + " \u25BE"
                    : (plOut[0] ? "\uD83D\uDEAA " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE-") : "\uD83D\uDCCD " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05D4\u05D2\u05E2\u05D4 \u05DC-")) + spots.size() + T.t(" \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA") + "  \u00B7  \u2795 " + T.t("\u05D4\u05D5\u05E1\u05E3"));
            plDir.setText((plOut[0] ? "\uD83D\uDEAA " + T.t("\u05D1\u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05D4\u05DE\u05E7\u05D5\u05DD") : "\uD83D\uDCCD " + T.t("\u05D1\u05D4\u05D2\u05E2\u05D4 \u05DC\u05DE\u05E7\u05D5\u05DD")) + "  \u25BE");
            plBox.removeAllViews();
            for (final Geo.Spot sp : spots) {
                LinearLayout r = new LinearLayout(this);
                r.setGravity(android.view.Gravity.CENTER_VERTICAL);
                r.setPadding(Ui.dp(this, 26), 0, 0, 0);
                TextView n = Ui.text(this, "\uD83D\uDCCD " + sp.name + "  \u00B7  " + (sp.r >= 1000 ? sp.r / 1000 + T.t(" \u05E7\"\u05DE") : sp.r + T.t(" \u05DE'")), 14, Theme.TEXT_PRIMARY, false);
                n.setSingleLine(true);
                n.setEllipsize(android.text.TextUtils.TruncateAt.END);
                r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView x = Ui.text(this, "\u2715", 17, 0xFF8E9C9A, false);
                x.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
                x.setContentDescription(T.t("\u05D4\u05E1\u05E8"));
                x.setOnClickListener(v -> { spots.remove(sp); drawPl[0].run(); });
                r.addView(x);
                plBox.addView(r);
            }
            if (!spots.isEmpty()) { plBox.addView(plDir); plBox.addView(plCheck); }
        };
        drawPl[0].run();
        plTv.setOnClickListener(v -> Geo.pick(this, client(lay), (name, lat, lng, r) -> {
            if (name.isEmpty() || (lat == 0 && lng == 0)) return;
            if (spots.size() >= Geo.MAX_SPOTS + 1) { toast(T.t("\u05E2\u05D3 21 \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05DC\u05DE\u05E9\u05D9\u05DE\u05D4")); return; }
            Geo.Spot sp = new Geo.Spot();
            sp.name = name;
            sp.lat = lat;
            sp.lng = lng;
            sp.r = r;
            spots.add(sp);
            drawPl[0].run();
        }));
        // ---- reminder by connection: Bluetooth (car) / Wi-Fi (office)
        final String[] trig = {t.trig};
        final TextView trTv = link(lay, trig[0].isEmpty() ? "\u26A1 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05D7\u05D9\u05D1\u05D5\u05E8 \u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' / \u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9") + " \u25BE" : "\u26A1 " + Triggers.describe(trig[0]) + " \u25BE");
        trTv.setOnClickListener(v -> Triggers.choose(this, client(lay), t.phone, tr -> {
            trig[0] = tr;
            trTv.setText(tr.isEmpty() ? "\u26A1 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05D7\u05D9\u05D1\u05D5\u05E8 \u05D1\u05DC\u05D5\u05D8\u05D5\u05EA' / \u05D5\u05D5\u05D9-\u05E4\u05D9\u05D9") + " \u25BE" : "\u26A1 " + Triggers.describe(tr) + " \u25BE");
        }));
        final String[] lst = {t.list};
        final TextView lsTv = link(lay, T.t("\uD83D\uDCC2 \u05E8\u05E9\u05D9\u05DE\u05D4: ") + (lst[0].isEmpty() ? T.t("\u05DC\u05DC\u05D0") : lst[0]) + " \u25BE");
        lsTv.setOnClickListener(v -> {
            final List<String> names = listNames(Tasks.all(this));
            String[] items = new String[names.size() + 2];
            for (int i = 0; i < names.size(); i++) items[i] = "\u25CF " + names.get(i);
            items[names.size()] = T.t("\u2795 \u05E8\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4");
            items[names.size() + 1] = T.t("\u2716 \u05DC\u05DC\u05D0 \u05E8\u05E9\u05D9\u05DE\u05D4");
            new AlertDialog.Builder(this).setItems(items, (d, w) -> {
                if (w < names.size()) {
                    lst[0] = names.get(w);
                    lsTv.setText(T.t("\uD83D\uDCC2 \u05E8\u05E9\u05D9\u05DE\u05D4: ") + lst[0] + " \u25BE");
                } else if (w == names.size()) {
                    final EditText e = new EditText(this);
                    e.setHint(T.t("\u05DC\u05DE\u05E9\u05DC: \u05E2\u05D1\u05D5\u05D3\u05D4, \u05E7\u05D9\u05D1\u05D5\u05E5, \u05D0\u05D9\u05E9\u05D9"));
                    new AlertDialog.Builder(this).setTitle(T.t("\u05E8\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4")).setView(e).setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d2, w2) -> {
                        String nn = e.getText().toString().trim();
                        if (nn.isEmpty()) return;
                        lst[0] = nn;
                        lsTv.setText(T.t("\uD83D\uDCC2 \u05E8\u05E9\u05D9\u05DE\u05D4: ") + nn + " \u25BE");
                    }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
                } else {
                    lst[0] = "";
                    lsTv.setText(T.t("\uD83D\uDCC2 \u05E8\u05E9\u05D9\u05DE\u05D4: \u05DC\u05DC\u05D0 \u25BE"));
                }
            }).show();
        });

        final String[] rpt = {t.repeat};
        final TextView rpTv = link(lay, "\uD83D\uDD01 " + Tasks.repeatHe(rpt[0]) + " \u25BE");
        rpTv.setOnClickListener(v -> new AlertDialog.Builder(this).setItems(Tasks.REPEAT_HE, (d, w) -> {
            rpt[0] = Tasks.REPEAT_KEYS[w];
            rpTv.setText("\uD83D\uDD01 " + Tasks.REPEAT_HE[w] + " \u25BE");
        }).show());

        final CheckBox nag = new CheckBox(this);
        nag.setText(T.t("\uD83D\uDCE3 \u05DC\u05D4\u05D6\u05DB\u05D9\u05E8 \u05DB\u05DC \u05E9\u05E2\u05D4 \u05E2\u05D3 \u05E9\u05D1\u05D5\u05E6\u05E2"));
        nag.setChecked(t.nag);
        lay.addView(nag);

        final String[] pr = {t.priority};
        final TextView prTv = link(lay, "\u26A1 " + T.t("\u05E2\u05D3\u05D9\u05E4\u05D5\u05EA: ") + Tasks.priorityHe(pr[0]) + " \u25BE");
        prTv.setOnClickListener(v -> new AlertDialog.Builder(this).setItems(Tasks.PRIORITY_HE, (d, w) -> {
            pr[0] = Tasks.PRIORITIES[w];
            prTv.setText("\u26A1 " + T.t("\u05E2\u05D3\u05D9\u05E4\u05D5\u05EA: ") + Tasks.PRIORITY_HE[w] + " \u25BE");
        }).show());

        final String phPre = t.id > 0 ? "k" + t.id : "kx" + System.currentTimeMillis();
        // ---- contact: from the client list (Excel) or the phone's contacts, with call / WhatsApp / e-mail
        lay.addView(Ui.text(this, T.t("\uD83D\uDC64 \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8"), 13, Ui.MUTED, true));
        LinearLayout cr = new LinearLayout(this);
        cr.setGravity(android.view.Gravity.CENTER_VERTICAL);
        final android.widget.AutoCompleteTextView client = new android.widget.AutoCompleteTextView(this);
        client.setHint("\uD83D\uDE4D " + T.t("\u05DC\u05E7\u05D5\u05D7 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"));
        client.setText(t.client);
        client.setThreshold(1);
        cr.addView(client, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button pickC = new Button(this);
        pickC.setText("\uD83D\uDCC7");
        cr.addView(pickC);
        lay.addView(cr);
        final EditText cPhone = new EditText(this);
        cPhone.setHint("\uD83D\uDCDE " + T.t("\u05D8\u05DC\u05E4\u05D5\u05DF"));
        cPhone.setInputType(InputType.TYPE_CLASS_PHONE);
        cPhone.setText(t.phone);
        lay.addView(cPhone);
        final EditText cMail = new EditText(this);
        cMail.setHint("\u2709\uFE0F " + T.t("\u05DE\u05D9\u05D9\u05DC"));
        cMail.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        cMail.setText(t.email);
        lay.addView(cMail);
        final java.util.Map<String, String[]> fromPhone = new java.util.HashMap<>();
        final ClientStore st = Data.get(this);
        List<String> cNames = new java.util.ArrayList<>();
        for (int r = 0; r < st.rows.size(); r++) { String n = st.name(r); if (n != null && !n.trim().isEmpty() && !cNames.contains(n.trim())) cNames.add(n.trim()); }
        for (String[] cp : Loans.phoneContacts(this)) if (!cNames.contains(cp[0])) { cNames.add(cp[0]); fromPhone.put(cp[0], new String[]{cp[1], ""}); }
        client.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, cNames));
        client.setOnItemClickListener((parent, view, pos, id) -> {
            String n = String.valueOf(parent.getItemAtPosition(pos));
            int r = CallPopup.findClientRow(this, n);
            if (r >= 0) {
                cPhone.setText(st.firstPhone(r));
                String m = emailOf(st, r);
                if (!m.isEmpty()) cMail.setText(m);
            } else if (fromPhone.containsKey(n)) {
                cPhone.setText(fromPhone.get(n)[0]);
                String m = contactEmail(n);
                if (!m.isEmpty()) cMail.setText(m);
            }
        });
        pickC.setOnClickListener(v -> new AlertDialog.Builder(this).setItems(new String[]{
                T.t("\uD83D\uDCCB \u05DE\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA (\u05D0\u05E7\u05E1\u05DC)"), T.t("\uD83D\uDCF1 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF")}, (d, w) -> {
            if (w == 0) {
                if (cNames.isEmpty()) { android.widget.Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05E8\u05E9\u05D9\u05DE\u05D4"), android.widget.Toast.LENGTH_SHORT).show(); return; }
                client.setText("");
                client.showDropDown();
                client.requestFocus();
                return;
            }
            pendingName = client;
            pendingPhone = cPhone;
            pendingMail = cMail;
            try {
                startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_CONTACT);
            } catch (Exception e) {
                android.widget.Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8"), android.widget.Toast.LENGTH_SHORT).show();
            }
        }).show());
        LinearLayout acts = new LinearLayout(this);
        String[] al = {T.t("\uD83D\uDCDE \u05D4\u05EA\u05E7\u05E9\u05E8"), T.t("\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), T.t("\u2709\uFE0F \u05DE\u05D9\u05D9\u05DC")};
        for (int i = 0; i < al.length; i++) {
            final int which = i;
            Button ab = new Button(this);
            ab.setAllCaps(false);
            ab.setTextSize(13);
            ab.setText(al[i]);
            ab.setOnClickListener(v -> contactAction(which, client.getText().toString().trim(), cPhone.getText().toString().trim(),
                    cMail.getText().toString().trim(), title.getText().toString().trim(), notes.getText().toString().trim(), phPre));
            acts.addView(ab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        lay.addView(acts);

        // ---- photos / scanned documents (kept under a temporary name until a new task is saved)
        final TextView phTv = Ui.text(this, "", 13, Ui.MUTED, true);
        phTv.setPadding(0, Ui.dp(this, 10), 0, 0);
        final Runnable phCount = () -> phTv.setText(T.t("\uD83D\uDCF7 \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D5\u05DE\u05E1\u05DE\u05DB\u05D9\u05DD: ") + Media.photos(this, phPre).size());
        phCount.run();
        lay.addView(phTv);
        LinearLayout phR = new LinearLayout(this);
        String[] pl = {T.t("\uD83D\uDCF7 \u05E6\u05DC\u05DD"), T.t("\uD83D\uDDBC\uFE0F \u05D2\u05DC\u05E8\u05D9\u05D4"), T.t("\uD83D\uDCC4 \u05E1\u05E8\u05D5\u05E7")};
        for (int i = 0; i < pl.length; i++) {
            final int which = i;
            Button pb = new Button(this);
            pb.setAllCaps(false);
            pb.setTextSize(13);
            pb.setText(pl[i]);
            pb.setOnClickListener(v -> {
                photoChanged = phCount;
                if (which == 0) Media.takePhoto(this, phPre);
                else if (which == 1) Media.pickPhotos(this, phPre);
                else Media.scan(this, phPre);
            });
            phR.addView(pb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        lay.addView(phR);
        phTv.setOnClickListener(v -> { if (t.id > 0) showPhotos(t); });

        // ---- more contacts + files to send them (same files as the main contact's WhatsApp / e-mail)
        ExtraContacts.section(this, lay, phPre, () -> phPre,
                () -> new String[]{title.getText().toString().trim(),
                        title.getText().toString().trim() + (notes.getText().toString().trim().isEmpty() ? "" : "\n" + notes.getText().toString().trim())});

        final String[] who = {t.assignee};
        final TextView whoTv = link(lay, who[0].isEmpty() ? T.t("\uD83D\uDC77 \u05E9\u05D9\u05D5\u05DA \u05DC\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA \u25BE") : "\uD83D\uDC77 " + who[0] + " \u25BE");
        whoTv.setOnClickListener(v -> Team.choose(this, who[0], name -> {
            who[0] = name;
            whoTv.setText(name.isEmpty() ? T.t("\uD83D\uDC77 \u05E9\u05D9\u05D5\u05DA \u05DC\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA \u25BE") : "\uD83D\uDC77 " + name + " \u25BE");
        }));

        ScrollView sv = new ScrollView(this);
        sv.addView(lay);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(t.id == 0 ? "\u2728 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4") : "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05DE\u05E9\u05D9\u05DE\u05D4"))
                .setView(sv)
                .setPositiveButton("\uD83D\uDCBE " + T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    t.title = title.getText().toString().trim();
                    if (t.title.isEmpty() && !work.isEmpty()) t.title = work.get(0).text;
                    if (t.title.isEmpty()) return;
                    t.notes = notes.getText().toString().trim();
                    // lines added while the editor was open (an e-mail / WhatsApp answer) are kept
                    if (t.id > 0) {
                        Tasks.Task now = Tasks.load(this, t.id);
                        if (now != null && !now.notes.equals(notesAtOpen) && now.notes.startsWith(notesAtOpen)) {
                            String added = now.notes.substring(notesAtOpen.length()).trim();
                            if (!added.isEmpty() && !t.notes.contains(added)) t.notes = (t.notes + "\n" + added).trim();
                        }
                    }
                    String pending = newItem.getText().toString().trim();
                    if (!pending.isEmpty()) work.add(new Tasks.Check(pending, false));
                    t.items.clear();
                    t.items.addAll(work);
                    t.dueAt = due[0];
                    t.remind = remind.isChecked();
                    t.priority = pr[0];
                    t.list = lst[0];
                    t.repeat = rpt[0];
                    t.nag = nag.isChecked();
                    if (!t.repeat.isEmpty() && t.dueAt == 0) t.dueAt = Tasks.nextDue(t.repeat, System.currentTimeMillis());
                    t.client = client.getText().toString().trim();
                    t.phone = cPhone.getText().toString().trim();
                    t.email = cMail.getText().toString().trim();
                    if (spots.isEmpty()) {
                        t.place = "";
                        t.lat = 0;
                        t.lng = 0;
                        t.places = "";
                    } else {
                        t.place = spots.get(0).name;
                        t.lat = spots.get(0).lat;
                        t.lng = spots.get(0).lng;
                        t.radius = spots.get(0).r;
                        t.places = Geo.json(spots.subList(1, spots.size()));
                    }
                    t.trig = trig[0];
                    t.placeOut = plOut[0];
                    boolean newAssignee = !who[0].isEmpty() && !who[0].equals(t.assignee);
                    t.assignee = who[0];
                    final boolean wasNewTask = t.id == 0;
                    Tasks.save(this, t);
                    if (t.hasPlace() && !Geo.backgroundGranted(this)) Geo.ensureBackground(this);
                    if (wasNewTask && !newAssignee) suggestNeed(t);
                    if (phPre.startsWith("kx")) { Media.rename(this, phPre, "k" + t.id); ExtraContacts.rename(this, phPre, "k" + t.id); }
                    Triggers.ensure(this);
                    refresh();
                    if (newAssignee) askSend(t);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (t.id > 0) b.setNeutralButton(T.t("\u05E2\u05D5\u05D3\u2026"), (d, w) -> more(t));
        b.setOnDismissListener(d -> {
            photoChanged = null;
            if (phPre.startsWith("kx")) { Media.deleteAll(this, phPre); ExtraContacts.deleteAll(this, phPre); }   // closed without saving
        });
        b.show();
    }

    /** The client typed in the editor (the EditText after the "client" hint). */
    private String client(ViewGroup lay) {
        for (int i = 0; i < lay.getChildCount(); i++) {
            View v = lay.getChildAt(i);
            if (v instanceof EditText && ((EditText) v).getHint() != null && String.valueOf(((EditText) v).getHint()).endsWith(T.t("\u05DC\u05E7\u05D5\u05D7 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"))) return ((EditText) v).getText().toString().trim();
            if (v instanceof ViewGroup) { String r = client((ViewGroup) v); if (!r.isEmpty()) return r; }
        }
        return "";
    }

    // ------------------------------------------------------------------ task contact: call / WhatsApp / e-mail

    private static final int REQ_CONTACT = 96;
    /** Refreshes the photo count in the open task editor after camera / gallery / scan. */
    private Runnable photoChanged;
    private EditText pendingName, pendingPhone, pendingMail;

    /** An e-mail address in the client's row (any cell that looks like one). */
    static String emailOf(ClientStore st, int r) {
        if (r < 0 || r >= st.rows.size()) return "";
        for (String v : st.rows.get(r)) if (v != null && v.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) return v.trim();
        return "";
    }

    /** First e-mail of a phone contact (by name or contact id), or "". */
    private String contactEmail(String name) {
        return contactEmail(android.provider.ContactsContract.CommonDataKinds.Email.DISPLAY_NAME + "=?", name);
    }

    private String contactEmail(String where, String arg) {
        if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return "";
        try (android.database.Cursor k = getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS}, where, new String[]{arg}, null)) {
            if (k != null && k.moveToFirst() && k.getString(0) != null) return k.getString(0).trim();
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }

    private void contactResult(Intent data) {
        if (data == null || data.getData() == null || pendingName == null) return;
        try (android.database.Cursor k = getContentResolver().query(data.getData(), new String[]{
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID}, null, null, null)) {
            if (k != null && k.moveToFirst()) {
                pendingName.setText(k.getString(0));
                if (pendingName instanceof android.widget.AutoCompleteTextView) ((android.widget.AutoCompleteTextView) pendingName).dismissDropDown();
                pendingPhone.setText(k.getString(1));
                String m = contactEmail(android.provider.ContactsContract.CommonDataKinds.Email.CONTACT_ID + "=?", String.valueOf(k.getLong(2)));
                if (!m.isEmpty()) pendingMail.setText(m);
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** 0 call, 1 WhatsApp, 2 e-mail, about this task. */
    private void contactAction(int which, String name, String phone, String mail, String title, String notes, String filesPrefix) {
        if (which == 2) {
            // e-mail: tag the subject so the reply is added to this task
            title = MailReplies.tag(title, filesPrefix);
            MailReplies.sent(this, filesPrefix, name, mail);
        }
        java.util.ArrayList<android.net.Uri> files = which == 0 ? new java.util.ArrayList<>() : TaskFiles.shareUris(this, filesPrefix);
        if (!files.isEmpty()) {
            sendWithFiles(which, name, phone, mail, title, notes, files);
            return;
        }
        try {
            if (which == 0) {
                if (phone.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF")); return; }
                startActivity(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + phone)));
            } else if (which == 1) {
                if (phone.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF")); return; }
                String text = (name.isEmpty() ? "" : T.t("\u05E9\u05DC\u05D5\u05DD ") + name + ",\n") + title + (notes.isEmpty() ? "" : "\n" + notes);
                if (filesPrefix != null && filesPrefix.matches("[tk]\\d+")) Ask.register(this, filesPrefix.charAt(0) + ":" + filesPrefix.substring(1), name, phone);
                startActivity(WaApp.view(android.net.Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone)
                        + "?text=" + android.net.Uri.encode(text))));
            } else {
                if (mail.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D9\u05D9\u05DC")); return; }
                Intent i = new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:" + mail))
                        .putExtra(Intent.EXTRA_SUBJECT, title)
                        .putExtra(Intent.EXTRA_TEXT, (name.isEmpty() ? "" : T.t("\u05E9\u05DC\u05D5\u05DD ") + name + ",\n\n") + title + (notes.isEmpty() ? "" : "\n" + notes));
                startActivity(i);
            }
        } catch (Exception e) {
            toast(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DE\u05EA\u05D0\u05D9\u05DE\u05D4"));
        }
    }

    /** WhatsApp / e-mail to the task's contact with the attached files. */
    private void sendWithFiles(int which, String name, String phone, String mail, String title, String notes,
                               java.util.ArrayList<android.net.Uri> files) {
        if (which == 1 && phone.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF")); return; }
        if (which == 2 && mail.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D9\u05D9\u05DC")); return; }
        String text = (name.isEmpty() ? "" : T.t("\u05E9\u05DC\u05D5\u05DD ") + name + (which == 2 ? ",\n\n" : ",\n")) + title + (notes.isEmpty() ? "" : "\n" + notes);
        Intent s;
        if (files.size() == 1) {
            s = new Intent(Intent.ACTION_SEND).setType(TaskFiles.mime(String.valueOf(files.get(0).getLastPathSegment())))
                    .putExtra(Intent.EXTRA_STREAM, files.get(0));
        } else {
            s = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, files);
        }
        s.putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (which == 1) {
            // WhatsApp opens the chat with this number (WhatsApp or WhatsApp Business \u2013 pick in the list).
            s.putExtra("jid", DetailActivity.whatsAppNumber(phone) + "@s.whatsapp.net");
        } else {
            s.putExtra(Intent.EXTRA_EMAIL, new String[]{mail}).putExtra(Intent.EXTRA_SUBJECT, title);
        }
        try {
            if (which == 1) { startActivity(WaApp.send(s)); return; }
            startActivity(Intent.createChooser(s, which == 1 ? T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E2\u05DD \u05E7\u05D1\u05E6\u05D9\u05DD") : T.t("\u2709\uFE0F \u05E9\u05DC\u05D7 \u05DE\u05D9\u05D9\u05DC \u05E2\u05DD \u05E7\u05D1\u05E6\u05D9\u05DD")));
        } catch (Exception e) {
            toast(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DE\u05EA\u05D0\u05D9\u05DE\u05D4"));
        }
    }

    /** WhatsApp the task's contact a link; the location he sends is saved in the task. */
    private void askLocation(Tasks.Task t) {
        String url = Sync.taskLocationLink(t.id, t.client, t.phone);
        if (url == null) { toast(T.t("\u05D3\u05D5\u05E8\u05E9 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF (\u2601\uFE0F \u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA)")); return; }
        String prev = T.begin(T.ofClient(this, t.client, t.phone));
        String msg;
        try {
            msg = (t.client.isEmpty() ? T.t("\u05E9\u05DC\u05D5\u05DD") : T.t("\u05E9\u05DC\u05D5\u05DD ") + t.client) + T.t(", \u05DB\u05D3\u05D9 \u05E9\u05E0\u05D2\u05D9\u05E2 \u05D0\u05DC\u05D9\u05DA \u05D1\u05D3\u05D9\u05D5\u05E7 \u2013 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC\u05E0\u05D5 \u05D0\u05EA \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05D7\u05EA:")
                    + "\n" + url + (t.title.isEmpty() ? "" : "\n(" + t.title + ")");
        } finally {
            T.end(prev);
        }
        try {
            if (!t.phone.isEmpty()) {
                if (t.id > 0) Ask.register(this, "k:" + t.id, t.client, t.phone);
                startActivity(WaApp.view(android.net.Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(t.phone) + "?text=" + android.net.Uri.encode(msg))));
            }
            else
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), T.t("\u05E9\u05DC\u05D9\u05D7\u05D4")));
        } catch (Exception e) {
            toast(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DE\u05EA\u05D0\u05D9\u05DE\u05D4"));
            return;
        }
        toast(T.t("\u05DB\u05E9\u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D9\u05D2\u05D9\u05E2 \u2013 \u05D4\u05D5\u05D0 \u05D9\u05D9\u05E9\u05DE\u05E8 \u05D1\u05DE\u05E9\u05D9\u05DE\u05D4 (\u05E0\u05D9\u05D5\u05D5\u05D8 \u05D5\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05D4\u05D2\u05E2\u05D4)"));
    }

    private void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void showPhotos(final Tasks.Task t) {
        final List<java.io.File> ph = Media.photos(this, "k" + t.id);
        if (ph.isEmpty()) {
            android.widget.Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D1\u05DE\u05E9\u05D9\u05DE\u05D4"), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout strip = new LinearLayout(this);
        strip.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        final AlertDialog[] dlg = new AlertDialog[1];
        for (final java.io.File f : ph) {
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(Media.thumb(f, 300));
            iv.setOnClickListener(v -> Media.view(this, f));
            iv.setOnLongClickListener(v -> {
                Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05EA\u05DE\u05D5\u05E0\u05D4"), () -> { f.delete(); if (dlg[0] != null) dlg[0].dismiss(); refresh(); });
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 120), Ui.dp(this, 120));
            lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
            strip.addView(iv, lp);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.addView(strip);
        dlg[0] = new AlertDialog.Builder(this).setTitle("\uD83D\uDCF7 " + t.title).setView(hs).setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    /** Snooze choices (from the reminder notification). */
    private void snooze(final Tasks.Task t) {
        String[] opts = {T.t("\u23F0 \u05E2\u05D5\u05D3 \u05E9\u05E2\u05D4"), T.t("\u23F0 \u05E2\u05D5\u05D3 3 \u05E9\u05E2\u05D5\u05EA"), T.t("\uD83C\uDF05 \u05DE\u05D7\u05E8 \u05D1-09:00"), T.t("\uD83D\uDCC5 \u05D1\u05D9\u05D5\u05DD \u05E8\u05D0\u05E9\u05D5\u05DF \u05D1-09:00"), T.t("\uD83D\uDCC6 \u05D1\u05D7\u05E8 \u05EA\u05D0\u05E8\u05D9\u05DA \u05D5\u05E9\u05E2\u05D4\u2026")};
        new AlertDialog.Builder(this).setTitle(T.t("\u05DC\u05D3\u05D7\u05D5\u05EA \u05D0\u05EA: ") + t.title).setItems(opts, (d, w) -> {
            Calendar c = Calendar.getInstance();
            c.set(Calendar.SECOND, 0);
            if (w == 0) c.add(Calendar.HOUR_OF_DAY, 1);
            else if (w == 1) c.add(Calendar.HOUR_OF_DAY, 3);
            else if (w == 2) { c.add(Calendar.DAY_OF_MONTH, 1); c.set(Calendar.HOUR_OF_DAY, 9); c.set(Calendar.MINUTE, 0); }
            else if (w == 3) {
                do { c.add(Calendar.DAY_OF_MONTH, 1); } while (c.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY);
                c.set(Calendar.HOUR_OF_DAY, 9);
                c.set(Calendar.MINUTE, 0);
            } else {
                final long[] due = {t.dueAt};
                TextView dummy = new TextView(this);
                pickDue(due, dummy);
                dummy.addTextChangedListener(new android.text.TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c2) { }
                    public void onTextChanged(CharSequence s, int a, int b, int c2) { }
                    public void afterTextChanged(android.text.Editable s) {
                        t.dueAt = due[0];
                        Tasks.save(TasksActivity.this, t);
                        refresh();
                    }
                });
                return;
            }
            t.dueAt = c.getTimeInMillis();
            Tasks.save(this, t);
            try { getSystemService(android.app.NotificationManager.class).cancel(800000 + (int) t.id); } catch (Exception ignored) { Err.log(ignored); }
            android.widget.Toast.makeText(this, T.t("\u05E0\u05D3\u05D7\u05D4 \u05DC-") + TicketDb.fmt(t.dueAt), android.widget.Toast.LENGTH_SHORT).show();
            refresh();
        }).show();
    }

    // ------------------------------------------------------------------ voice

    private static final int REQ_VOICE = 95;

    private void voice() {
        Intent i = ListenActivity.intent(this, T.t("\u05DC\u05DE\u05E9\u05DC: \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05E1\u05E4\u05E7 \u05DE\u05D7\u05E8 \u05D1\u05E2\u05E9\u05E8"));
        try {
            startActivityForResult(i, REQ_VOICE);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (Geo.onMapResult(this, req, res, data)) return;
        if (TaskFiles.onResult(this, req, res, data)) {
            if (photoChanged != null) photoChanged.run();
            if (ExtraContacts.pending != null) ExtraContacts.pending.run();
            return;
        }
        if (req == REQ_CONTACT) {
            if (res == RESULT_OK) contactResult(data);
            return;
        }
        if (req == REQ_VOICE && res == RESULT_OK && data != null) {
            java.util.ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (r == null || r.isEmpty()) return;
            if (ListVoice.route(this, r.get(0))) return;   // a list command -> the lists
            Tasks.Task t = new Tasks.Task();
            t.list = listFilter;
            HebrewWhen.Parsed p = HebrewWhen.parse(r.get(0));
            t.title = p.rest;
            t.dueAt = p.when;
            atPlace(t);
            // The client said first ("\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05D8\u05D5\u05E0\u05E8") or "Call Yossi ..." -> the clients and phone contacts;
            // nobody found -> the default client.
            VoiceContact.apply(this, p.rest, t, true, () -> edit(t));
            return;
        }
        if (Media.onResult(this, req, res, data)) {
            refresh();
            if (photoChanged != null) photoChanged.run();
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == Geo.REQ_FINE) {
            android.widget.Toast.makeText(this, Geo.fineGranted(this) ? T.t("\u05D4\u05D4\u05E8\u05E9\u05D0\u05D4 \u05D0\u05D5\u05E9\u05E8\u05D4 \u2013 \u05D1\u05D7\u05E8 \u05E9\u05D5\u05D1 \u05DE\u05E7\u05D5\u05DD") : T.t("\u05D1\u05DC\u05D9 \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \u05D0\u05D9\u05DF \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05E4\u05D9 \u05DE\u05E7\u05D5\u05DD"),
                    android.widget.Toast.LENGTH_LONG).show();
        } else if (req == Geo.REQ_BACKGROUND) {
            for (Tasks.Task t : Tasks.all(this)) Geo.sync(this, t);
        }
    }

    private TextView link(LinearLayout lay, String text) {
        TextView tv = Ui.text(this, text, 16, Ui.PRIMARY, false);
        tv.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        lay.addView(tv);
        return tv;
    }

    private void pickDue(final long[] due, final TextView tv) {
        final Calendar c = Calendar.getInstance();
        if (due[0] > 0) c.setTimeInMillis(due[0]);
        else { c.add(Calendar.DAY_OF_MONTH, 1); c.set(Calendar.HOUR_OF_DAY, 9); c.set(Calendar.MINUTE, 0); }
        String[] quick = {T.t("\u05D4\u05D9\u05D5\u05DD 17:00"), T.t("\u05DE\u05D7\u05E8 09:00"), T.t("\u05D1\u05E2\u05D5\u05D3 \u05E9\u05D1\u05D5\u05E2"), T.t("\uD83D\uDCC5 \u05D1\u05D7\u05E8 \u05EA\u05D0\u05E8\u05D9\u05DA \u05D5\u05E9\u05E2\u05D4\u2026"), T.t("\u2716 \u05DC\u05DC\u05D0 \u05EA\u05D0\u05E8\u05D9\u05DA")};
        new AlertDialog.Builder(this).setItems(quick, (d, w) -> {
            Calendar q = Calendar.getInstance();
            q.set(Calendar.SECOND, 0);
            if (w == 0) { q.set(Calendar.HOUR_OF_DAY, 17); q.set(Calendar.MINUTE, 0); }
            else if (w == 1) { q.add(Calendar.DAY_OF_MONTH, 1); q.set(Calendar.HOUR_OF_DAY, 9); q.set(Calendar.MINUTE, 0); }
            else if (w == 2) { q.add(Calendar.DAY_OF_MONTH, 7); q.set(Calendar.HOUR_OF_DAY, 9); q.set(Calendar.MINUTE, 0); }
            else if (w == 4) { due[0] = 0; tv.setText(T.t("\uD83D\uDCC5 \u05EA\u05D0\u05E8\u05D9\u05DA \u05D5\u05E9\u05E2\u05D4 \u25BE")); return; }
            else {
                new DatePickerDialog(this, (dp, y, m, day) -> new TimePickerDialog(this, (tp, h, min) -> {
                    Calendar x = Calendar.getInstance();
                    x.set(y, m, day, h, min, 0);
                    due[0] = x.getTimeInMillis();
                    tv.setText("\uD83D\uDCC5 " + TicketDb.fmt(due[0]) + " \u25BE");
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show(),
                        c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
                return;
            }
            due[0] = q.getTimeInMillis();
            tv.setText("\uD83D\uDCC5 " + TicketDb.fmt(due[0]) + " \u25BE");
        }).show();
    }

    private void more(final Tasks.Task t) {
        String[] opts = {t.isDone() ? T.t("\u21A9 \u05D4\u05D7\u05D6\u05E8 \u05DC\u05E4\u05EA\u05D5\u05D7\u05D4") : T.t("\u2714 \u05E1\u05DE\u05DF \u05DB\u05D1\u05D5\u05E6\u05E2\u05D4"), T.t("\uD83C\uDFAB \u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA \u05DE\u05D4\u05DE\u05E9\u05D9\u05DE\u05D4"),
                t.assignee.isEmpty() ? T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") : T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7 \u05DC") + t.assignee, T.t("\uD83D\uDDD1\uFE0F \u05DE\u05D7\u05E7"),
                t.phone.isEmpty() ? T.t("\uD83D\uDCDE \u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF") : T.t("\uD83D\uDCDE \u05D4\u05EA\u05E7\u05E9\u05E8 ") + t.phone,
                T.t("\uD83D\uDCF7 \u05E6\u05DC\u05DD \u05EA\u05DE\u05D5\u05E0\u05D4"), T.t("\uD83D\uDDBC\uFE0F \u05D4\u05D5\u05E1\u05E3 \u05DE\u05D4\u05D2\u05DC\u05E8\u05D9\u05D4"), T.t("\uD83D\uDDBC\uFE0F \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA (") + Media.photos(this, "k" + t.id).size() + ")",
                t.stage == 1 ? T.t("\uD83D\uDCCB \u05D4\u05D7\u05D6\u05E8 \u05DC'\u05DC\u05D1\u05D9\u05E6\u05D5\u05E2'") : T.t("\uD83D\uDD27 \u05E1\u05DE\u05DF '\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC'"),
                t.phone.isEmpty() ? T.t("\uD83D\uDCAC \u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") : T.t("\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC") + (t.client.isEmpty() ? t.phone : t.client),
                t.email.isEmpty() ? T.t("\u2709\uFE0F \u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D9\u05D9\u05DC") : T.t("\u2709\uFE0F \u05DE\u05D9\u05D9\u05DC \u05DC") + (t.client.isEmpty() ? t.email : t.client),
                T.t("\uD83D\uDCC4 \u05E1\u05E8\u05D5\u05E7 \u05DE\u05E1\u05DE\u05DA"),
                T.t("\uD83D\uDCCE \u05E7\u05D1\u05E6\u05D9\u05DD \u05DC\u05D0\u05D9\u05E9 \u05D4\u05E7\u05E9\u05E8") + " (" + TaskFiles.list(this, "k" + t.id).size() + ")",
                "\u2753 " + T.t("\u05E9\u05D0\u05DC\u05D4 \u05DC\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05E0\u05D5\u05E1\u05E3 (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"),
                "\uD83D\uDCCD " + T.t("\u05D1\u05E7\u05E9 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D0\u05D9\u05E9 \u05D4\u05E7\u05E9\u05E8 (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"),
                "\uD83D\uDD0D " + T.t("\u05D0\u05D9\u05E9 \u05DE\u05E7\u05E6\u05D5\u05E2 / \u05E8\u05DB\u05E9"),
                "\uD83D\uDCC5 " + T.t("\u05E7\u05D1\u05E2 \u05E4\u05D2\u05D9\u05E9\u05D4"),
                "\u23F0 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05DE\u05E9\u05D9\u05DE\u05D4"),
                "\uD83D\uDCDD " + T.t("\u05E8\u05E9\u05D9\u05DE\u05D5\u05EA \u05E9\u05DC \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4") + " (" + RemindersActivity.listsFor(this, "task", String.valueOf(t.id), Sync.cloudDoc("k", t.id)).size() + ")",
                t.phone.isEmpty() ? "\u2708\uFE0F " + T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D8\u05DC\u05D2\u05E8\u05DD") : "\u2708\uFE0F " + T.t("\u05D8\u05DC\u05D2\u05E8\u05DD \u05DC") + (t.client.isEmpty() ? t.phone : t.client), "\uD83D\uDDD3\uFE0F " + T.t("\u05D4\u05D5\u05E1\u05E3 \u05DC\u05DC\u05D5\"\u05D6"), "\uD83D\uDCDE " + T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u05DE\u05D5\u05E7\u05DC\u05D8\u05D5\u05EA \u05D5\u05E6\u05D9\u05E8\u05D5\u05E3 \u05EA\u05DE\u05DC\u05D5\u05DC"), "\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0 \u05D0\u05EA \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D1\u05E7\u05D5\u05DC")};
        final int speakAt = opts.length - 1;
        new AlertDialog.Builder(this).setItems(opts, (d, w) -> {
            if (w == speakAt) { Speak.say(this, Speak.task(t)); return; }
            if (w == 0) {
                Tasks.setDone(this, t.id, !t.isDone());
                refresh();
            } else if (w == 1) {
                if (t.ticketId > 0) {
                    startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.ticketId));
                    return;
                }
                TicketDb.Ticket k = new TicketDb.Ticket();
                k.title = t.title;
                k.description = t.notes;
                k.clientName = t.client;
                k.clientPhone = t.phone;
                k.assignee = t.assignee;
                k.followupAt = t.dueAt;
                TicketDb.get(this).save(k);
                TicketDb.get(this).addNote(k.id, T.t("\u05E0\u05E4\u05EA\u05D7\u05D4 \u05DE\u05DE\u05E9\u05D9\u05DE\u05D4"));
                t.ticketId = k.id;
                Tasks.save(this, t);
                startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, k.id));
            } else if (w == 2) {
                send(t);
            } else if (w == 5) {
                Media.takePhoto(this, "k" + t.id);
            } else if (w == 6) {
                Media.pickPhotos(this, "k" + t.id);
            } else if (w == 7) {
                showPhotos(t);
            } else if (w == 8) {
                t.stage = t.stage == 1 ? 0 : 1;
                Tasks.save(this, t);
                refresh();
            } else if (w == 21) {
                CallRecsActivity.open(this, t.client, t.phone, "task", String.valueOf(t.id), t.title);
            } else if (w == 20) {
                RouteDay.addDialog(this, RouteDay.taskStop(t));
            } else if (w == 19) {
                if (!t.phone.isEmpty()) { WaApp.telegramNext(); contactAction(1, t.client, t.phone, t.email, t.title, t.notes, "k" + t.id); }
            } else if (w == 18) {
                RemindersActivity.listFor(this, "task", "", t.id, Sync.cloudDoc("k", t.id), t.title, t.client);
            } else if (w == 17) {
                RemindersActivity.newFor(this, "task", t.id, Sync.cloudDoc("k", t.id), t.title, t.client, t.phone);
            } else if (w == 16) {
                MeetingsActivity.newFor(this, "task", "", String.valueOf(t.id), Sync.cloudDoc("k", t.id), t.title, t.client);
            } else if (w == 15) {
                Market.open(this, t.title + " " + t.notes, (biz, ph, kind) -> {
                    Tasks.Task cur = Tasks.load(this, t.id);
                    if (cur == null) return;
                    cur.notes = (cur.notes + "\n" + Market.note(biz, ph, kind)).trim();
                    Tasks.save(this, cur);
                    refresh();
                });
            } else if (w == 14) {
                askLocation(t);
            } else if (w == 13) {
                Ask.start(this, "k" + ":" + t.id, Ask.about("k:" + t.id, t.title));
            } else if (w == 12) {
                TaskFiles.manage(this, "k" + t.id, null);
            } else if (w == 11) {
                Media.scan(this, "k" + t.id);
            } else if (w == 9 || w == 10) {
                contactAction(w == 9 ? 1 : 2, t.client, t.phone, t.email, t.title, t.notes, "k" + t.id);
            } else if (w == 4) {
                if (!t.phone.isEmpty()) startActivity(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + t.phone)));
            } else {
                Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4"), () -> { Tasks.delete(this, t.id); ExtraContacts.deleteAll(this, "k" + t.id); refresh(); });
            }
        }).show();
    }

    private void askSend(final Tasks.Task t) {
        new AlertDialog.Builder(this)
                .setMessage(T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D0\u05EA \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DC") + t.assignee + T.t(" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4?"))
                .setPositiveButton(T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7"), (d, w) -> send(t))
                .setNegativeButton(T.t("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), null)
                .show();
    }

    private void send(Tasks.Task t) {
        StringBuilder sb = new StringBuilder(T.t("\u2705 \u05DE\u05E9\u05D9\u05DE\u05D4 #")).append(t.id).append(": ").append(t.title);
        if (!t.notes.isEmpty()) sb.append('\n').append(t.notes);
        for (Tasks.Check k : t.items) sb.append('\n').append(k.done ? "\u2611 " : "\u2610 ").append(k.text);
        if (!t.client.isEmpty()) sb.append(T.t("\n\u05DC\u05E7\u05D5\u05D7: ")).append(t.client);
        if (t.dueAt > 0) sb.append(T.t("\n\u05E2\u05D3: ")).append(TicketDb.fmt(t.dueAt));
        String num = "";
        Team.Member m = t.assignee.isEmpty() ? null : Team.byName(this, t.assignee);
        if (m != null) {
            num = DetailActivity.whatsAppNumber(m.phone);
            sb.append(T.t("\n\n\u05DB\u05E9\u05DE\u05E1\u05D9\u05D9\u05DE\u05D9\u05DD \u05D4\u05E9\u05D1 \"\u05D1\u05D5\u05E6\u05E2\" (\u05D0\u05D5 \"\u05DE\u05E9\u05D9\u05DE\u05D4 #")).append(t.id).append(T.t(" \u05D1\u05D5\u05E6\u05E2\")."));
            CallLogger.prefs(this).edit().putString("team_last_" + m.name, "k:" + t.id).apply();
        }
        try {
            startActivity(WaApp.view(android.net.Uri.parse("https://wa.me/" + num + "?text="
                    + android.net.Uri.encode(sb.toString()))));
        } catch (Exception e) {
            android.widget.Toast.makeText(this, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7"), android.widget.Toast.LENGTH_SHORT).show();
        }
    }
}
