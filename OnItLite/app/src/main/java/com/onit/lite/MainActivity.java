package com.onit.lite;

import android.Manifest;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The one main screen: tasks / reminders / lists tabs, search, quick add, and the items. */
public class MainActivity extends Base {
    private static final int REQ_BACKUP = 21, REQ_RESTORE = 22;
    private static MainActivity live;

    private String tab = Store.TASKS, query = "";
    private boolean showDone;
    private LinearLayout box;
    private final TextView[] tabs = new TextView[3];
    private static final String[] TAB_KEYS = {Store.TASKS, Store.REMS, Store.LISTS};
    private static final String[] TAB_NAMES = {"\u2705 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA", "\uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA", "\uD83D\uDCDD \u05E8\u05E9\u05D9\u05DE\u05D5\u05EA"};
    private EditText quick;

    static void refresh() {
        if (live != null) live.runOnUiThread(live::render);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().hasExtra("tab")) tab = getIntent().getStringExtra("tab");
        build();
        AlarmReceiver.channel(this);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        Alarms.all(this);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (i.hasExtra("tab")) tab = i.getStringExtra("tab");
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        live = this;
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (live == this) live = null;
    }

    // ------------------------------------------------------------------ layout

    private void build() {
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(this, 12);
        root.setPadding(p, p, p, 0);

        LinearLayout head = Ui.row(this);
        TextView title = Ui.bold(this, "On IT Lite", 19, Ui.TEXT);
        head.addView(title, Ui.lp(0, -2, 1));
        TextView menu = Ui.text(this, "\u22EE", 24, Ui.TEXT);
        menu.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        menu.setOnClickListener(v -> menu());
        head.addView(menu);
        root.addView(head);

        EditText search = Ui.field(this, "\uD83D\uDD0D \u05D7\u05D9\u05E4\u05D5\u05E9: \u05DB\u05D5\u05EA\u05E8\u05EA, \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8, \u05D8\u05DC\u05E4\u05D5\u05DF, \u05E4\u05E8\u05D9\u05D8\u2026", "");
        search.setSingleLine(true);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { query = e.toString().trim().toLowerCase(Locale.ROOT); render(); }
        });
        root.addView(search, Ui.margins(Ui.fill(), this, 0, 8, 0, 0));

        LinearLayout tabRow = Ui.row(this);
        for (int i = 0; i < 3; i++) {
            final String k = TAB_KEYS[i];
            tabs[i] = Ui.chip(this, TAB_NAMES[i], false);
            tabs[i].setOnClickListener(v -> { tab = k; render(); });
            tabRow.addView(tabs[i], Ui.margins(Ui.lp(0, -2, 1), this, i == 0 ? 0 : 3, 0, i == 2 ? 0 : 3, 0));
        }
        root.addView(tabRow, Ui.margins(Ui.fill(), this, 0, 8, 0, 0));

        LinearLayout addRow = Ui.row(this);
        quick = Ui.field(this, "", "");
        quick.setSingleLine(true);
        quick.setImeOptions(EditorInfo.IME_ACTION_DONE);
        quick.setOnEditorActionListener((v, id, ev) -> { quickAdd(); return true; });
        addRow.addView(quick, Ui.lp(0, -2, 1));
        TextView plus = Ui.chip(this, "+", true);
        plus.setTextSize(20);
        plus.setPadding(0, 0, 0, 0);
        plus.setOnClickListener(v -> quickAdd());
        addRow.addView(plus, Ui.margins(Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44), 0), this, 6, 0, 0, 0));
        root.addView(addRow, Ui.margins(Ui.fill(), this, 0, 8, 0, 0));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        box = Ui.col(this);
        box.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 16));
        sv.addView(box);
        root.addView(sv, Ui.lp(-1, 0, 1));
        setContentView(root);
    }

    // ------------------------------------------------------------------ list

    private List<JSONObject> items(String kind) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = Store.arr(this, kind);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (!query.isEmpty()) {
                if (!hay(o).contains(query)) continue;
            } else if (!showDone && o.optBoolean("done")) continue;
            out.add(o);
        }
        final long now = System.currentTimeMillis();
        Collections.sort(out, (x, y) -> {
            int d = Boolean.compare(x.optBoolean("done"), y.optBoolean("done"));
            if (d != 0) return d;
            if (Store.LISTS.equals(kind)) return Long.compare(y.optLong("upd"), x.optLong("upd"));
            long tx = Store.TASKS.equals(kind) ? x.optLong("due") : x.optLong("at");
            long ty = Store.TASKS.equals(kind) ? y.optLong("due") : y.optLong("at");
            if (Store.TASKS.equals(kind)) {
                int pr = Integer.compare(y.optInt("prio", 1), x.optInt("prio", 1));
                if ((tx == 0) != (ty == 0)) return tx == 0 ? 1 : -1;
                if (tx != ty) return Long.compare(tx, ty);
                if (pr != 0) return pr;
                return Long.compare(y.optLong("created"), x.optLong("created"));
            }
            return Long.compare(tx, ty);
        });
        return out;
    }

    private static String hay(JSONObject o) {
        StringBuilder s = new StringBuilder();
        s.append(o.optString("title")).append(' ').append(o.optString("notes")).append(' ')
                .append(o.optString("who")).append(' ').append(o.optString("ph")).append(' ')
                .append(Contacts.digits(o.optString("ph")));
        JSONArray it = o.optJSONArray("items");
        if (it != null) for (int i = 0; i < it.length(); i++) {
            JSONObject x = it.optJSONObject(i);
            if (x != null) s.append(' ').append(x.optString("t"));
        }
        return s.toString().toLowerCase(Locale.ROOT);
    }

    private int openCount(String kind) {
        int n = 0;
        JSONArray a = Store.arr(this, kind);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optBoolean("done")) n++;
        }
        return n;
    }

    void render() {
        if (box == null) return;
        for (int i = 0; i < 3; i++) {
            tabs[i].setText(TAB_NAMES[i] + " " + openCount(TAB_KEYS[i]));
            Ui.setChip(this, tabs[i], TAB_KEYS[i].equals(tab));
        }
        quick.setHint(Store.TASKS.equals(tab) ? "\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4\u2026 (Enter \u05DC\u05E9\u05DE\u05D9\u05E8\u05D4)" : Store.REMS.equals(tab) ? "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D7\u05D3\u05E9\u05D4\u2026" : "\u05E8\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4\u2026");
        box.removeAllViews();
        List<JSONObject> list = items(tab);
        for (JSONObject o : list) box.addView(row(o), Ui.margins(Ui.fill(), this, 0, 0, 0, 6));
        if (list.isEmpty()) {
            TextView e = Ui.text(this, query.isEmpty() ? "\u05D0\u05D9\u05DF \u05DB\u05D0\u05DF \u05DB\u05DC\u05D5\u05DD \u05E2\u05D3\u05D9\u05D9\u05DF \uD83D\uDE42\n\u05DB\u05D5\u05EA\u05D1\u05D9\u05DD \u05DC\u05DE\u05E2\u05DC\u05D4 \u05D5\u05DC\u05D5\u05D7\u05E6\u05D9\u05DD +" : "\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0", 14, Ui.DIM);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, Ui.dp(this, 40), 0, 0);
            box.addView(e, Ui.fill());
        }
    }

    private View row(final JSONObject o) {
        final String kind = tab;
        final boolean done = o.optBoolean("done");
        LinearLayout r = Ui.row(this);
        r.setBackground(Ui.round(this, Ui.CARD, 0, 10));
        r.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));

        if (!Store.LISTS.equals(kind)) {
            TextView chk = Ui.text(this, done ? "\u2713" : "", 16, Ui.DARK);
            chk.setGravity(Gravity.CENTER);
            chk.setBackground(Ui.round(this, done ? Ui.ACCENT : Ui.FIELD, done ? 0 : Ui.ACCENT, 7));
            chk.setOnClickListener(v -> toggleDone(kind, o));
            r.addView(chk, Ui.margins(Ui.lp(Ui.dp(this, 28), Ui.dp(this, 28), 0), this, 0, 0, 10, 0));
        } else {
            TextView ic = Ui.text(this, "\uD83D\uDCDD", 18, Ui.TEXT);
            r.addView(ic, Ui.margins(Ui.wrap(), this, 0, 0, 10, 0));
        }

        LinearLayout txt = Ui.col(this);
        String t = o.optString("title");
        if (Store.TASKS.equals(kind) && o.optInt("prio", 1) == 2) t = "\uD83D\uDD34 " + t;
        TextView title = Ui.text(this, t, 15, done ? Ui.DIM : Ui.TEXT);
        title.setMaxLines(2);
        if (done) title.setPaintFlags(title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        txt.addView(title);
        String sub = sub(kind, o);
        if (!sub.isEmpty()) {
            long when = Alarms.timeOf(kind, o);
            if (Store.TASKS.equals(kind)) when = o.optLong("due");
            boolean late = !done && when > 0 && when < System.currentTimeMillis();
            TextView s = Ui.text(this, sub, 12, late ? Ui.RED : Ui.DIM);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            txt.addView(s);
        }
        r.addView(txt, Ui.lp(0, -2, 1));

        final String ph = o.optString("ph");
        if (!Contacts.digits(ph).isEmpty()) {
            TextView call = Ui.text(this, "\uD83D\uDCDE", 17, Ui.TEXT);
            call.setGravity(Gravity.CENTER);
            call.setBackground(Ui.round(this, Ui.FIELD, Ui.LINE, 8));
            call.setOnClickListener(v -> Contacts.actions(this, o.optString("who"), ph, null));
            r.addView(call, Ui.margins(Ui.lp(Ui.dp(this, 38), Ui.dp(this, 34), 0), this, 8, 0, 0, 0));
        }
        r.setOnClickListener(v -> open(kind, o));
        r.setOnLongClickListener(v -> { askDelete(kind, o); return true; });
        return r;
    }

    private static String sub(String kind, JSONObject o) {
        StringBuilder s = new StringBuilder();
        if (Store.TASKS.equals(kind)) {
            if (o.optLong("due") > 0) s.append(o.optBoolean("alarm", true) ? "\u23F0 " : "\uD83D\uDCC5 ").append(Ui.when(o.optLong("due")));
        } else if (Store.REMS.equals(kind)) {
            s.append("\uD83D\uDD14 ").append(Ui.when(o.optLong("at")));
            if (!o.optString("rep").isEmpty()) s.append("  \uD83D\uDD01 ").append(Alarms.repeatName(o.optString("rep")));
        } else {
            JSONArray it = o.optJSONArray("items");
            int n = it == null ? 0 : it.length(), d = 0;
            for (int i = 0; i < n; i++) if (it.optJSONObject(i) != null && it.optJSONObject(i).optBoolean("d")) d++;
            s.append(n == 0 ? "\u05E8\u05D9\u05E7\u05D4" : d + "/" + n + " \u05E1\u05D5\u05DE\u05E0\u05D5");
        }
        String who = o.optString("who"), ph = o.optString("ph");
        if (!who.isEmpty() || !ph.isEmpty()) s.append(s.length() > 0 ? "  \u00B7  " : "").append("\uD83D\uDC64 ").append(who.isEmpty() ? ph : who);
        if (!Store.LISTS.equals(kind) && !o.optString("notes").isEmpty() && s.length() == 0) s.append(o.optString("notes").replace('\n', ' '));
        return s.toString();
    }

    // ------------------------------------------------------------------ actions

    private void quickAdd() {
        String t = quick.getText().toString().trim();
        if (Store.TASKS.equals(tab)) {
            if (t.isEmpty()) { edit(tab, null, ""); return; }
            JSONObject o = newItem(Store.TASKS, t);
            Store.put(o, "prio", 1);
            Store.put(o, "alarm", true);
            Store.save(this);
            quick.setText("");
            render();
            Toast.makeText(this, "\u2705 \u05E0\u05D5\u05E1\u05E4\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4", Toast.LENGTH_SHORT).show();
        } else if (Store.REMS.equals(tab)) {
            quick.setText("");
            edit(tab, null, t);
        } else {
            if (t.isEmpty()) { edit(tab, null, ""); return; }
            JSONObject o = newItem(Store.LISTS, t);
            Store.put(o, "items", new JSONArray());
            Store.save(this);
            quick.setText("");
            openList(o);
        }
    }

    private JSONObject newItem(String kind, String title) {
        JSONObject o = new JSONObject();
        Store.put(o, "id", Store.nextId(this));
        Store.put(o, "title", title);
        Store.put(o, "created", System.currentTimeMillis());
        Store.put(o, "upd", System.currentTimeMillis());
        Store.arr(this, kind).put(o);
        return o;
    }

    private void toggleDone(String kind, JSONObject o) {
        boolean d = !o.optBoolean("done");
        Store.put(o, "done", d);
        Store.put(o, "doneAt", d ? System.currentTimeMillis() : 0);
        Store.save(this);
        Alarms.set(this, kind, o);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(Alarms.code(kind, o.optInt("id")));
        render();
    }

    private void open(String kind, JSONObject o) {
        if (Store.LISTS.equals(kind)) openList(o);
        else edit(kind, o, null);
    }

    private void openList(JSONObject o) {
        startActivity(new Intent(this, ListActivity.class).putExtra("id", o.optInt("id")));
    }

    private void askDelete(final String kind, final JSONObject o) {
        Ui.dialog(this).setTitle("\uD83D\uDDD1 \u05DC\u05DE\u05D7\u05D5\u05E7?").setMessage(o.optString("title"))
                .setPositiveButton("\u05DE\u05D7\u05D9\u05E7\u05D4", (d, w) -> delete(kind, o))
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
    }

    private void delete(String kind, JSONObject o) {
        Alarms.cancel(this, kind, o.optInt("id"));
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(Alarms.code(kind, o.optInt("id")));
        Store.remove(this, kind, o);
        render();
    }

    // ------------------------------------------------------------------ editor

    /** New (o == null) or existing task / reminder / list details. */
    private void edit(final String kind, final JSONObject o, String preTitle) {
        final boolean task = Store.TASKS.equals(kind), rem = Store.REMS.equals(kind), isNew = o == null;
        LinearLayout f = Ui.form(this);

        f.addView(Ui.label(this, task ? "\u05DE\u05E9\u05D9\u05DE\u05D4" : rem ? "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA" : "\u05E9\u05DD \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4"));
        final EditText title = Ui.field(this, task ? "\u05DE\u05D4 \u05E6\u05E8\u05D9\u05DA \u05DC\u05E2\u05E9\u05D5\u05EA?" : rem ? "\u05E2\u05DC \u05DE\u05D4 \u05DC\u05D4\u05D6\u05DB\u05D9\u05E8?" : "\u05DC\u05DE\u05E9\u05DC: \u05E7\u05E0\u05D9\u05D5\u05EA", isNew ? preTitle : o.optString("title"));
        f.addView(title, Ui.fill());

        final EditText notes = Ui.field(this, "\u05D4\u05E2\u05E8\u05D5\u05EA (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)", isNew ? "" : o.optString("notes"));
        notes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        notes.setMinLines(2);
        notes.setGravity(Gravity.TOP | Gravity.START);
        if (!Store.LISTS.equals(kind)) f.addView(notes, Ui.margins(Ui.fill(), this, 0, 8, 0, 0));

        // ---- time
        final long[] time = {isNew ? (rem ? Ui.inMinutes(60) : 0) : (task ? o.optLong("due") : o.optLong("at"))};
        final boolean[] alarm = {isNew || o.optBoolean("alarm", true)};
        final TextView timeBtn = Ui.chip(this, "", false);
        final Runnable showTime = () -> timeBtn.setText(time[0] > 0 ? "\uD83D\uDCC5 " + Ui.when(time[0]) : "\uD83D\uDCC5 \u05DC\u05DC\u05D0 \u05DE\u05D5\u05E2\u05D3 \u2013 \u05D1\u05D7\u05D9\u05E8\u05EA \u05EA\u05D0\u05E8\u05D9\u05DA \u05D5\u05E9\u05E2\u05D4");
        if (task || rem) {
            f.addView(Ui.label(this, task ? "\u05DE\u05D5\u05E2\u05D3 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)" : "\u05DE\u05EA\u05D9 \u05DC\u05D4\u05D6\u05DB\u05D9\u05E8"));
            showTime.run();
            timeBtn.setOnClickListener(v -> Ui.pickDateTime(this, time[0] > 0 ? time[0] : Ui.inMinutes(60), t -> { time[0] = t; showTime.run(); }));
            f.addView(timeBtn, Ui.fill());
            LinearLayout q = Ui.row(this);
            String[] qn = {"\u05D1\u05E2\u05D5\u05D3 \u05E9\u05E2\u05D4", "\u05D4\u05E2\u05E8\u05D1 20:00", "\u05DE\u05D7\u05E8 08:00", task ? "\u05DC\u05DC\u05D0" : "\u05D1\u05E2\u05D5\u05D3 3 \u05E9\u05E2\u05D5\u05EA"};
            for (int i = 0; i < qn.length; i++) {
                final int k = i;
                TextView c = Ui.chip(this, qn[i], false);
                c.setTextSize(12);
                c.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
                c.setOnClickListener(v -> {
                    if (k == 0) time[0] = Ui.inMinutes(60);
                    else if (k == 1) time[0] = Ui.at(System.currentTimeMillis() < Ui.at(0, 20) ? 0 : 1, 20);
                    else if (k == 2) time[0] = Ui.at(1, 8);
                    else time[0] = task ? 0 : Ui.inMinutes(180);
                    showTime.run();
                });
                q.addView(c, Ui.margins(Ui.lp(0, -2, 1), this, i == 0 ? 0 : 2, 6, i == qn.length - 1 ? 0 : 2, 0));
            }
            f.addView(q, Ui.fill());
        }

        // ---- task: priority + alarm on/off
        final int[] prio = {isNew ? 1 : o.optInt("prio", 1)};
        final TextView alarmChip = Ui.chip(this, "", false);
        if (task) {
            f.addView(Ui.label(this, "\u05E2\u05D3\u05D9\u05E4\u05D5\u05EA"));
            LinearLayout pr = Ui.row(this);
            final TextView[] pc = new TextView[3];
            String[] pn = {"\u05E0\u05DE\u05D5\u05DB\u05D4", "\u05E8\u05D2\u05D9\u05DC\u05D4", "\uD83D\uDD34 \u05D2\u05D1\u05D5\u05D4\u05D4"};
            for (int i = 0; i < 3; i++) {
                final int k = i;
                pc[i] = Ui.chip(this, pn[i], prio[0] == i);
                pc[i].setOnClickListener(v -> { prio[0] = k; for (int j = 0; j < 3; j++) Ui.setChip(this, pc[j], j == k); });
                pr.addView(pc[i], Ui.margins(Ui.lp(0, -2, 1), this, i == 0 ? 0 : 3, 0, i == 2 ? 0 : 3, 0));
            }
            f.addView(pr, Ui.fill());
            final Runnable showAlarm = () -> { alarmChip.setText(alarm[0] ? "\uD83D\uDD14 \u05D4\u05EA\u05E8\u05D0\u05D4 \u05D1\u05DE\u05D5\u05E2\u05D3: \u05DB\u05DF" : "\uD83D\uDD15 \u05D4\u05EA\u05E8\u05D0\u05D4 \u05D1\u05DE\u05D5\u05E2\u05D3: \u05DC\u05D0"); Ui.setChip(this, alarmChip, alarm[0]); };
            showAlarm.run();
            alarmChip.setOnClickListener(v -> { alarm[0] = !alarm[0]; showAlarm.run(); });
            f.addView(alarmChip, Ui.margins(Ui.fill(), this, 0, 8, 0, 0));
        }

        // ---- reminder: repeat
        final String[] rep = {isNew ? "" : o.optString("rep")};
        if (rem) {
            f.addView(Ui.label(this, "\u05D7\u05D6\u05E8\u05D4"));
            final TextView repBtn = Ui.chip(this, "\uD83D\uDD01 " + Alarms.repeatName(rep[0]), false);
            repBtn.setOnClickListener(v -> Ui.dialog(this).setTitle("\u05D7\u05D6\u05E8\u05D4").setItems(Alarms.REPEAT_HE, (d, w) -> {
                rep[0] = Alarms.REPEATS[w];
                repBtn.setText("\uD83D\uDD01 " + Alarms.REPEAT_HE[w]);
            }).show());
            f.addView(repBtn, Ui.fill());
        }

        // ---- contact
        final String[] who = {isNew ? "" : o.optString("who"), isNew ? "" : o.optString("ph")};
        f.addView(Ui.label(this, "\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"));
        LinearLayout cr = Ui.row(this);
        final TextView whoTv = Ui.chip(this, "", false);
        final TextView clear = Ui.chip(this, "\u2716", false);
        final Runnable showWho = () -> {
            boolean has = !who[0].isEmpty() || !who[1].isEmpty();
            whoTv.setText(has ? "\uD83D\uDC64 " + Contacts.label(who[0], who[1]) : "\uD83D\uDC64 \u05D1\u05D7\u05D9\u05E8\u05D4 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 / \u05D4\u05D5\u05E1\u05E4\u05D4 \u05D9\u05D3\u05E0\u05D9\u05EA");
            clear.setVisibility(has ? View.VISIBLE : View.GONE);
        };
        showWho.run();
        whoTv.setOnClickListener(v -> Contacts.choose(this, (n, x) -> { who[0] = n; who[1] = x; showWho.run(); }));
        clear.setOnClickListener(v -> { who[0] = ""; who[1] = ""; showWho.run(); });
        cr.addView(whoTv, Ui.lp(0, -2, 1));
        cr.addView(clear, Ui.margins(Ui.wrap(), this, 6, 0, 0, 0));
        f.addView(cr, Ui.fill());

        ScrollView sv = new ScrollView(this);
        sv.addView(f);
        AlertDialog.Builder b = Ui.dialog(this)
                .setTitle(isNew ? (task ? "\u2705 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4" : rem ? "\uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D7\u05D3\u05E9\u05D4" : "\uD83D\uDCDD \u05E8\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4") : "\u270F\uFE0F \u05E2\u05E8\u05D9\u05DB\u05D4")
                .setView(sv)
                .setPositiveButton("\u05E9\u05DE\u05D9\u05E8\u05D4", (d, w) -> {
                    String t = title.getText().toString().trim();
                    if (t.isEmpty() && !who[0].isEmpty()) t = (rem ? "\u05DC\u05D7\u05D6\u05D5\u05E8 \u05DC" : "") + who[0];
                    if (t.isEmpty()) { Toast.makeText(this, "\u05E6\u05E8\u05D9\u05DA \u05DC\u05DB\u05EA\u05D5\u05D1 \u05DB\u05D5\u05EA\u05E8\u05EA", Toast.LENGTH_SHORT).show(); return; }
                    JSONObject x = isNew ? newItem(kind, t) : o;
                    Store.put(x, "title", t);
                    Store.put(x, "notes", notes.getText().toString().trim());
                    Store.put(x, "who", who[0]);
                    Store.put(x, "ph", who[1]);
                    Store.put(x, "upd", System.currentTimeMillis());
                    if (task) {
                        Store.put(x, "due", time[0]);
                        Store.put(x, "prio", prio[0]);
                        Store.put(x, "alarm", alarm[0]);
                    } else if (rem) {
                        Store.put(x, "at", time[0] > 0 ? time[0] : Ui.inMinutes(60));
                        Store.put(x, "rep", rep[0]);
                        if (time[0] > System.currentTimeMillis()) Store.put(x, "done", false);
                    } else if (x.optJSONArray("items") == null) Store.put(x, "items", new JSONArray());
                    Store.save(this);
                    Alarms.set(this, kind, x);
                    render();
                    if (Store.LISTS.equals(kind) && isNew) openList(x);
                })
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null);
        if (!isNew) b.setNeutralButton("\uD83D\uDDD1 \u05DE\u05D7\u05D9\u05E7\u05D4", (d, w) -> askDelete(kind, o));
        AlertDialog dlg = b.create();
        dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dlg.show();
    }

    // ------------------------------------------------------------------ menu, backup

    private void menu() {
        String[] opts = {
                showDone ? "\uD83D\uDE48 \u05D4\u05E1\u05EA\u05E8\u05EA \u05DE\u05D4 \u05E9\u05D1\u05D5\u05E6\u05E2" : "\uD83D\uDC41 \u05D4\u05E6\u05D2\u05EA \u05DE\u05D4 \u05E9\u05D1\u05D5\u05E6\u05E2",
                "\uD83D\uDC65 \u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05E9\u05DC\u05D9",
                "\uD83E\uDDF9 \u05E0\u05D9\u05E7\u05D5\u05D9 \u05DE\u05D4 \u05E9\u05D1\u05D5\u05E6\u05E2 (\u05D1\u05DC\u05E9\u05D5\u05E0\u05D9\u05EA \u05D4\u05D6\u05D5)",
                "\uD83D\uDCBE \u05D2\u05D9\u05D1\u05D5\u05D9 \u05DC\u05E7\u05D5\u05D1\u05E5",
                "\u267B\uFE0F \u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D2\u05D9\u05D1\u05D5\u05D9",
                "\u2139\uFE0F \u05D0\u05D5\u05D3\u05D5\u05EA"};
        Ui.dialog(this).setItems(opts, (d, w) -> {
            switch (w) {
                case 0: showDone = !showDone; render(); break;
                case 1: Contacts.manage(this); break;
                case 2: clearDone(); break;
                case 3: backup(); break;
                case 4: restore(); break;
                default: about();
            }
        }).show();
    }

    private void clearDone() {
        if (Store.LISTS.equals(tab)) { Toast.makeText(this, "\u05D1\u05E8\u05E9\u05D9\u05DE\u05D5\u05EA: \u05DE\u05E0\u05E7\u05D9\u05DD \u05DE\u05EA\u05D5\u05DA \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E2\u05E6\u05DE\u05D4", Toast.LENGTH_LONG).show(); return; }
        final JSONArray a = Store.arr(this, tab);
        int n = 0;
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null && a.optJSONObject(i).optBoolean("done")) n++;
        if (n == 0) { Toast.makeText(this, "\u05D0\u05D9\u05DF \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05E9\u05D1\u05D5\u05E6\u05E2\u05D5", Toast.LENGTH_SHORT).show(); return; }
        Ui.dialog(this).setTitle("\uD83E\uDDF9 \u05DC\u05DE\u05D7\u05D5\u05E7 " + n + " \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05E9\u05D1\u05D5\u05E6\u05E2\u05D5?")
                .setPositiveButton("\u05DE\u05D7\u05D9\u05E7\u05D4", (d, w) -> {
                    for (int i = a.length() - 1; i >= 0; i--) if (a.optJSONObject(i) != null && a.optJSONObject(i).optBoolean("done")) a.remove(i);
                    Store.save(this);
                    render();
                })
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
    }

    private void backup() {
        String name = "onit-lite-backup-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date()) + ".json";
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, name);
        try { startActivityForResult(i, REQ_BACKUP); } catch (Exception e) { Toast.makeText(this, "\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E9\u05DE\u05D5\u05E8 \u05E7\u05D5\u05D1\u05E5", Toast.LENGTH_LONG).show(); }
    }

    private void restore() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { startActivityForResult(i, REQ_RESTORE); } catch (Exception e) { Toast.makeText(this, "\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E4\u05EA\u05D5\u05D7 \u05E7\u05D5\u05D1\u05E5", Toast.LENGTH_LONG).show(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req == REQ_BACKUP) {
            try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                out.write(Store.db(this).toString(1).getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "\uD83D\uDCBE \u05D4\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05E9\u05DE\u05E8", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "\u05D4\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05DB\u05E9\u05DC", Toast.LENGTH_LONG).show();
            }
        } else if (req == REQ_RESTORE) {
            final String json;
            try {
                json = Store.read(getContentResolver().openInputStream(data.getData()));
            } catch (Exception e) {
                Toast.makeText(this, "\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5", Toast.LENGTH_LONG).show();
                return;
            }
            Ui.dialog(this).setTitle("\u267B\uFE0F \u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D2\u05D9\u05D1\u05D5\u05D9")
                    .setMessage("\u05DB\u05DC \u05DE\u05D4 \u05E9\u05D9\u05E9 \u05E2\u05DB\u05E9\u05D9\u05D5 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D9\u05D5\u05D7\u05DC\u05E3 \u05D1\u05EA\u05D5\u05DB\u05DF \u05D4\u05D2\u05D9\u05D1\u05D5\u05D9. \u05DC\u05D4\u05DE\u05E9\u05D9\u05DA?")
                    .setPositiveButton("\u05E9\u05D7\u05D6\u05D5\u05E8", (d, w) -> {
                        JSONArray[] old = {Store.arr(this, Store.TASKS), Store.arr(this, Store.REMS)};
                        for (int k = 0; k < 2; k++) for (int i = 0; i < old[k].length(); i++) {
                            JSONObject x = old[k].optJSONObject(i);
                            if (x != null) Alarms.cancel(this, k == 0 ? Store.TASKS : Store.REMS, x.optInt("id"));
                        }
                        if (Store.replaceAll(this, json)) {
                            Alarms.all(this);
                            render();
                            Toast.makeText(this, "\u267B\uFE0F \u05E9\u05D5\u05D7\u05D6\u05E8", Toast.LENGTH_LONG).show();
                        } else Toast.makeText(this, "\u05D6\u05D4 \u05DC\u05D0 \u05E7\u05D5\u05D1\u05E5 \u05D2\u05D9\u05D1\u05D5\u05D9 \u05E9\u05DC On IT Lite", Toast.LENGTH_LONG).show();
                    })
                    .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
        }
    }

    private void about() {
        String v = "";
        try { v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        Ui.dialog(this).setTitle("On IT Lite " + v)
                .setMessage("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA, \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E8\u05E9\u05D9\u05DE\u05D5\u05EA \u2013 \u05D4\u05DB\u05D5\u05DC \u05E0\u05E9\u05DE\u05E8 \u05E8\u05E7 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4, \u05D1\u05DC\u05D9 \u05E2\u05E0\u05DF \u05D5\u05D1\u05DC\u05D9 \u05D7\u05E9\u05D1\u05D5\u05DF.\n\n"
                        + "\u2022 \u05D4\u05D5\u05E1\u05E4\u05D4 \u05DE\u05D4\u05D9\u05E8\u05D4: \u05DB\u05D5\u05EA\u05D1\u05D9\u05DD \u05D1\u05E9\u05D5\u05E8\u05D4 \u05DC\u05DE\u05E2\u05DC\u05D4 \u05D5\u05DC\u05D5\u05D7\u05E6\u05D9\u05DD +\n"
                        + "\u2022 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05E2\u05DC \u05E4\u05E8\u05D9\u05D8 \u2013 \u05E2\u05E8\u05D9\u05DB\u05D4; \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05DE\u05D7\u05D9\u05E7\u05D4\n"
                        + "\u2022 \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8: \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D0\u05D5 \u05D4\u05D5\u05E1\u05E4\u05D4 \u05D9\u05D3\u05E0\u05D9\u05EA; \uD83D\uDCDE \u05DC\u05D7\u05D9\u05D5\u05D2 / \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 / SMS\n"
                        + "\u2022 \u05DB\u05D3\u05D0\u05D9 \u05DC\u05E9\u05DE\u05D5\u05E8 \u05D2\u05D9\u05D1\u05D5\u05D9 \u05DC\u05E7\u05D5\u05D1\u05E5 \u05DE\u05D3\u05D9 \u05E4\u05E2\u05DD (\u22EE \u2190 \u05D2\u05D9\u05D1\u05D5\u05D9)")
                .setPositiveButton("\u05E1\u05D2\u05D9\u05E8\u05D4", null).show();
    }
}
