package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * "My list": the day's tickets, tasks, reminders and lists as one plain list. Say or type an item to add it, drag the
 * handle to reorder, tap a row to open the ticket / task itself, tick the box to close it. Built for one hand.
 */
public class MyListActivity extends Activity {
    static final String EXTRA_VOICE = "voice";
    private static final int REQ_VOICE = 91;

    private LinearLayout list;
    private ScrollView sv;
    private TextView head, undoBar;
    private EditText add;
    private View dragging;
    private Runnable undo;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable hideUndo = () -> { undo = null; if (undoBar != null) undoBar.setVisibility(View.GONE); };

    private int dp(int v) { return Ui.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.applyWindow(this);
        setTitle(T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E9\u05DC\u05D9"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.CANVAS);
        root.setPadding(dp(12), dp(12), dp(12), 0);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        head = Theme.title(this, "\uD83D\uDDD2\uFE0F " + T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E9\u05DC\u05D9"), Theme.TEXT_PRIMARY);
        top.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(pill("\u2795 " + T.t("\u05DE\u05D4\u05E4\u05EA\u05D5\u05D7\u05D9\u05DD"), v -> pick()));
        TextView more = pill("\u22EE", v -> menu());
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, -2);
        ml.setMarginStart(dp(6));
        top.addView(more, ml);
        root.addView(top);

        // the add line: type and Enter, or the microphone
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable lg = new GradientDrawable();
        lg.setColor(Theme.SURFACE_RAISED);
        lg.setCornerRadius(dp(24));
        lg.setStroke(dp(1), Theme.HAIRLINE);
        line.setBackground(lg);
        line.setPadding(dp(14), 0, dp(4), 0);
        add = new EditText(this);
        add.setHint(T.t("\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3: \u05DE\u05E9\u05D9\u05DE\u05D4, \"\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u2026\", \"\u05EA\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D9\u2026\""));
        add.setSingleLine(true);
        add.setBackground(null);
        add.setTextSize(16);
        add.setTextColor(Theme.TEXT_PRIMARY);
        add.setHintTextColor(Theme.TEXT_SECONDARY);
        add.setImeOptions(EditorInfo.IME_ACTION_DONE);
        add.setOnEditorActionListener((v, action, e) -> {
            if (action == EditorInfo.IME_ACTION_DONE || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN)) {
                String s = add.getText().toString().trim();
                if (!s.isEmpty()) { add.setText(""); said(s, false); }
                return true;
            }
            return false;
        });
        line.addView(add, new LinearLayout.LayoutParams(0, dp(52), 1f));
        TextView mic = Ui.text(this, "\uD83C\uDFA4", 24, Theme.ON_MINT, false);
        mic.setGravity(Gravity.CENTER);
        mic.setBackground(Theme.pressable(this, Ui.rounded(Theme.MINT, 22, this)));
        mic.setContentDescription(T.t("\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05D1\u05E7\u05D5\u05DC"));
        mic.setOnClickListener(v -> listen());
        line.addView(mic, new LinearLayout.LayoutParams(dp(56), dp(44)));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
        ll.topMargin = dp(10);
        root.addView(line, ll);

        FrameLayout frame = new FrameLayout(this);
        sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.setPadding(0, dp(8), 0, dp(90));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setOnDragListener(this::onDrag);
        sv.addView(list);
        frame.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        undoBar = Ui.text(this, "", 15, Theme.ON_MINT, true);
        undoBar.setGravity(Gravity.CENTER);
        undoBar.setBackground(Theme.pressable(this, Ui.rounded(Theme.MINT, 26, this)));
        undoBar.setPadding(dp(16), 0, dp(16), 0);
        undoBar.setVisibility(View.GONE);
        undoBar.setOnClickListener(v -> {
            Runnable u = undo;
            h.removeCallbacks(hideUndo);
            hideUndo.run();
            if (u != null) { u.run(); MyListWidget.updateAll(this); fill(); }
        });
        FrameLayout.LayoutParams ul = new FrameLayout.LayoutParams(-1, dp(52), Gravity.BOTTOM);
        ul.setMargins(dp(8), 0, dp(8), dp(18));
        frame.addView(undoBar, ul);
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        He.rtl(this);
        if (getIntent().getBooleanExtra(EXTRA_VOICE, false)) { getIntent().removeExtra(EXTRA_VOICE); h.postDelayed(this::listen, 250); }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra(EXTRA_VOICE, false)) h.postDelayed(this::listen, 250);
    }

    @Override
    protected void onResume() {
        super.onResume();
        fill();
        MyListWidget.updateAll(this);
    }

    private TextView pill(String s, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 14, Theme.TEXT_PRIMARY, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(44));
        t.setMinWidth(dp(44));
        t.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(dp(22));
        g.setStroke(dp(1), Theme.HAIRLINE);
        t.setBackground(Theme.pressable(this, g));
        t.setOnClickListener(l);
        return t;
    }

    // ------------------------------------------------------------------ the list

    private void fill() {
        list.removeAllViews();
        List<HubData.Item> items = MyList.items(this);
        int late = 0;
        for (HubData.Item it : items) if (it.late || it.urgent) late++;
        head.setText("\uD83D\uDDD2\uFE0F " + T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E9\u05DC\u05D9") + (items.isEmpty() ? "" : " \u00B7 " + items.size()) + (late > 0 ? " \u00B7 \u23F0" + late : ""));
        if (items.isEmpty()) {
            TextView e = Ui.text(this, T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E8\u05D9\u05E7\u05D4.\n\u05DC\u05D7\u05E5 \u05E2\u05DC \uD83C\uDFA4 \u05D5\u05D0\u05DE\u05D5\u05E8 \u05DE\u05D4 \u05D9\u05E9 \u05DC\u05DA \u05D4\u05D9\u05D5\u05DD, \u05DC\u05DE\u05E9\u05DC:\n\"\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05D4\u05DE\u05D3\u05E4\u05E1\u05EA \u05DC\u05D0 \u05DE\u05D3\u05E4\u05D9\u05E1\u05D4\"\n\"\u05EA\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D9 \u05D1\u05D0\u05E8\u05D1\u05E2 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05E1\u05E4\u05E7\"\n\"\u05DC\u05D4\u05D6\u05DE\u05D9\u05DF \u05DB\u05D1\u05DC\u05D9\u05DD\""), 15, Theme.TEXT_SECONDARY, false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(dp(16), dp(48), dp(16), dp(16));
            list.addView(e);
            return;
        }
        Map<String, String> stops = MyList.routeTimes(this);   // items that are stops on today's route
        for (HubData.Item it : items) list.addView(row(it, stops.get(MyList.key(it.kind, it.id))));
    }

    /** stop = the arrival time by today's route when the item is a stop there ("" = no time yet), null = not a stop. */
    private View row(final HubData.Item it, String stop) {
        final String key = MyList.key(it.kind, it.id);
        final LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setTag(key);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), it.late || it.urgent ? Theme.DANGER : Theme.HAIRLINE);
        c.setBackground(Theme.pressable(this, bg));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(3), 0, dp(3));
        c.setLayoutParams(lp);
        c.setMinimumHeight(dp(58));

        // the box: a tick closes the item
        final TextView box = Ui.text(this, "\u2610", 28, Theme.MINT, false);
        box.setGravity(Gravity.CENTER);
        box.setContentDescription(T.t("\u05E1\u05D2\u05D5\u05E8") + " " + it.title);
        box.setOnClickListener(v -> tick(it, c, box));
        c.addView(box, new LinearLayout.LayoutParams(dp(54), dp(54)));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(0, dp(8), 0, dp(8));
        TextView title = Ui.text(this, it.title, 16, Theme.TEXT_PRIMARY, false);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        txt.addView(title);
        final String under = it.sub + (stop == null ? "" : (it.sub.isEmpty() ? "" : " \u00B7 ") + "\uD83D\uDE97" + (stop.isEmpty() ? "" : " " + stop));
        if (!under.isEmpty()) {
            TextView sub = Ui.text(this, (it.late ? "\u23F0 " : "") + under, 12, it.late || it.urgent ? Theme.DANGER : Theme.TEXT_SECONDARY, false);
            sub.setMaxLines(1);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            txt.addView(sub);
        }
        c.addView(txt, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView handle = Ui.text(this, "\u2630", 22, Theme.TEXT_SECONDARY, false);
        handle.setGravity(Gravity.CENTER);
        handle.setContentDescription(T.t("\u05D2\u05E8\u05D5\u05E8 \u05DC\u05E9\u05D9\u05E0\u05D5\u05D9 \u05D4\u05E1\u05D3\u05E8"));
        handle.setOnTouchListener((v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) { startDrag(c); return true; }
            return false;
        });
        c.addView(handle, new LinearLayout.LayoutParams(dp(50), dp(54)));

        c.setOnClickListener(v -> {
            try { startActivity(HubData.open(this, it.kind, it.id)); } catch (Exception e) { Err.log(e); }
        });
        c.setOnLongClickListener(v -> { rowMenu(it, key); return true; });
        return c;
    }

    private void tick(final HubData.Item it, final View row, TextView box) {
        if (HubData.TICKET.equals(it.kind)) {
            // a ticket is closed by its own screen: open sub-tasks are asked about and the client gets the summary, as always
            try {
                startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, Long.parseLong(it.id)).putExtra(TicketActivity.EXTRA_CLOSE, true));
            } catch (Exception e) { Err.log(e); }
            return;
        }
        Runnable u = MyList.done(this, it.kind, it.id);
        if (u == null) { Toast.makeText(this, T.t("\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E1\u05D2\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D9\u05D8"), Toast.LENGTH_SHORT).show(); return; }
        box.setText("\u2611");
        row.setAlpha(0.45f);
        for (int i = 0; i < ((LinearLayout) row).getChildCount(); i++) {
            View ch = ((LinearLayout) row).getChildAt(i);
            if (ch instanceof LinearLayout && ((LinearLayout) ch).getChildCount() > 0 && ((LinearLayout) ch).getChildAt(0) instanceof TextView) {
                TextView t = (TextView) ((LinearLayout) ch).getChildAt(0);
                t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            }
        }
        undo = u;
        undoBar.setText("\u21A9 " + T.t("\u05D1\u05D8\u05DC \u05E1\u05D2\u05D9\u05E8\u05D4") + ": " + (it.title.length() > 26 ? it.title.substring(0, 26) + "\u2026" : it.title));
        undoBar.setVisibility(View.VISIBLE);
        h.removeCallbacks(hideUndo);
        h.postDelayed(hideUndo, 6000);
        MyListWidget.updateAll(this);
        h.postDelayed(this::fill, 600);
    }

    private void rowMenu(final HubData.Item it, final String key) {
        final List<String> names = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        names.add("\u23EB " + T.t("\u05DC\u05E8\u05D0\u05E9 \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4"));
        acts.add(() -> { MyList.add(this, key, 0); fill(); });
        names.add("\u23EC " + T.t("\u05DC\u05E1\u05D5\u05E3 \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4"));
        acts.add(() -> { MyList.add(this, key, -1); fill(); });
        names.add("\u2796 " + T.t("\u05D4\u05D5\u05E8\u05D3 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 (\u05E0\u05E9\u05D0\u05E8 \u05E4\u05EA\u05D5\u05D7)"));
        acts.add(() -> { MyList.remove(this, key); fill(); });
        new AlertDialog.Builder(this).setTitle(it.title)
                .setItems(names.toArray(new String[0]), (d, w) -> acts.get(w).run()).show();
    }

    /** Open items that are not on the list: choose which to add. */
    private void pick() {
        Map<String, HubData.Item> open = MyList.open(this);
        for (HubData.Item it : MyList.items(this)) open.remove(MyList.key(it.kind, it.id));
        if (open.isEmpty()) { Toast.makeText(this, T.t("\u05DB\u05DC \u05DE\u05D4 \u05E9\u05E4\u05EA\u05D5\u05D7 \u05DB\u05D1\u05E8 \u05D1\u05E8\u05E9\u05D9\u05DE\u05D4"), Toast.LENGTH_SHORT).show(); return; }
        final List<String> keys = new ArrayList<>(open.keySet());
        String[] names = new String[keys.size()];
        final boolean[] on = new boolean[keys.size()];
        for (int i = 0; i < names.length; i++) {
            HubData.Item it = open.get(keys.get(i));
            names[i] = it.title + (it.sub.isEmpty() ? "" : "\n" + it.sub);
        }
        new AlertDialog.Builder(this).setTitle("\u2795 " + T.t("\u05DE\u05D4 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DC\u05E8\u05E9\u05D9\u05DE\u05D4?"))
                .setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
                .setPositiveButton(T.t("\u05D4\u05D5\u05E1\u05E3"), (d, w) -> {
                    for (int i = 0; i < on.length; i++) if (on[i]) MyList.add(this, keys.get(i), -1);
                    fill();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void menu() {
        final boolean auto = MyList.auto(this);
        String[] items = {(auto ? "\u2611 " : "\u2610 ") + T.t("\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DC\u05D1\u05D3 \u05D0\u05EA \u05DE\u05D4 \u05E9\u05DE\u05EA\u05D5\u05D6\u05DE\u05DF \u05DC\u05D4\u05D9\u05D5\u05DD, \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8 \u05D0\u05D5 \u05D3\u05D7\u05D5\u05E3"),
                "\uD83E\uDDF9 " + T.t("\u05DC\u05E8\u05D5\u05E7\u05DF \u05D0\u05EA \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 (\u05D4\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05E0\u05E9\u05D0\u05E8\u05D9\u05DD \u05E4\u05EA\u05D5\u05D7\u05D9\u05DD)"),
                "\uD83D\uDCF1 " + T.t("\u05D0\u05D9\u05DA \u05E9\u05DE\u05D9\u05DD \u05D0\u05EA \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05DB\u05D5\u05D5\u05D9\u05D3\u05D2'\u05D8 \u05D1\u05DE\u05E1\u05DA \u05D4\u05D1\u05D9\u05EA")};
        new AlertDialog.Builder(this).setTitle("\uD83D\uDDD2\uFE0F " + T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E9\u05DC\u05D9")).setItems(items, (d, w) -> {
            if (w == 0) { CallLogger.prefs(this).edit().putBoolean(MyList.KEY_AUTO, !auto).apply(); fill(); MyListWidget.updateAll(this); }
            else if (w == 1) {
                new AlertDialog.Builder(this).setMessage(T.t("\u05DC\u05E8\u05D5\u05E7\u05DF \u05D0\u05EA \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4? \u05D4\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA, \u05D4\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D5\u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05E2\u05E6\u05DE\u05DF \u05DC\u05D0 \u05E0\u05DE\u05D7\u05E7\u05D5\u05EA \u05D5\u05DC\u05D0 \u05E0\u05E1\u05D2\u05E8\u05D5\u05EA."))
                        .setPositiveButton(T.t("\u05E8\u05D5\u05E7\u05DF"), (d2, w2) -> { for (HubData.Item it : MyList.items(this)) MyList.remove(this, MyList.key(it.kind, it.id)); fill(); })
                        .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
            } else MyListWidget.pin(this);
        }).show();
    }

    // ------------------------------------------------------------------ voice

    private void listen() {
        try {
            startActivityForResult(ListenActivity.intent(this, "\uD83D\uDDD2\uFE0F " + T.t("\u05DE\u05D4 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DC\u05E8\u05E9\u05D9\u05DE\u05D4? (\"\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u2026\", \"\u05EA\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D9\u2026\", \u05D0\u05D5 \u05DE\u05E9\u05D9\u05DE\u05D4)")), REQ_VOICE);
        } catch (Exception e) {
            Err.log(e);
            Toast.makeText(this, T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VOICE || res != RESULT_OK || data == null) return;
        ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (r == null || r.isEmpty() || r.get(0).trim().isEmpty()) return;
        said(r.get(0), true);
    }

    /** again = the microphone opens again for the next item (a silence or "back" ends it). */
    private void said(String s, boolean again) {
        String n = " " + s.trim().replaceAll("[.!?,]", "") + " ";
        if (again && n.matches("\\s(?:\u05D6\u05D4\u05D5|\u05E1\u05D9\u05D9\u05DE\u05EA\u05D9|\u05D6\u05D4 \u05D4\u05DB\u05DC|\u05D6\u05D4 \u05D4\u05DB\u05D5\u05DC|\u05DE\u05E1\u05E4\u05D9\u05E7|\u05EA\u05D5\u05D3\u05D4|stop|done)\\s")) return;
        List<String> made = MyList.say(this, s);
        fill();
        sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        if (made.isEmpty()) { Toast.makeText(this, T.t("\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3") + ": " + s, Toast.LENGTH_LONG).show(); return; }
        Toast.makeText(this, "\u2795 " + android.text.TextUtils.join("\n\u2795 ", made), Toast.LENGTH_SHORT).show();
        if (again) h.postDelayed(this::listen, 700);
    }

    // ------------------------------------------------------------------ drag to reorder

    private void startDrag(View v) {
        dragging = v;
        v.startDragAndDrop(ClipData.newPlainText("item", String.valueOf(v.getTag())), new View.DragShadowBuilder(v), v, 0);
        v.setAlpha(0.3f);
    }

    private boolean onDrag(View target, DragEvent e) {
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return true;
            case DragEvent.ACTION_DRAG_LOCATION: {
                if (dragging == null) return true;
                float y = e.getY();
                int to = list.getChildCount() - 1;
                for (int i = 0; i < list.getChildCount(); i++) {
                    View ch = list.getChildAt(i);
                    if (y < ch.getTop() + ch.getHeight() / 2f) { to = i; break; }
                }
                int from = list.indexOfChild(dragging);
                if (from >= 0 && to != from) {
                    list.removeView(dragging);
                    list.addView(dragging, Math.min(to, list.getChildCount()));
                }
                float onScreen = y - sv.getScrollY();   // near the edges: scroll
                if (onScreen < dp(70)) sv.smoothScrollBy(0, -dp(24));
                else if (onScreen > sv.getHeight() - dp(70)) sv.smoothScrollBy(0, dp(24));
                return true;
            }
            case DragEvent.ACTION_DROP:
            case DragEvent.ACTION_DRAG_ENDED: {
                if (dragging == null) return true;
                dragging.setAlpha(1f);
                dragging = null;
                List<String> keys = new ArrayList<>();
                for (int i = 0; i < list.getChildCount(); i++) {
                    Object tag = list.getChildAt(i).getTag();
                    if (tag != null) keys.add(String.valueOf(tag));
                }
                MyList.reorder(this, keys);
                return true;
            }
            default:
                return true;
        }
    }
}
