package com.onit.lite;

import android.content.Intent;
import android.graphics.Paint;
import android.os.Bundle;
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

import java.util.ArrayList;
import java.util.List;

/** One list (shopping, equipment, things to take\u2026): add lines fast, tick them, share the list. */
public class ListActivity extends Base {
    private JSONObject list;
    private LinearLayout box;
    private TextView titleTv, whoTv;
    private EditText add;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        list = Store.find(this, Store.LISTS, getIntent().getIntExtra("id", 0));
        if (list == null) { finish(); return; }
        if (list.optJSONArray("items") == null) Store.put(list, "items", new JSONArray());
        build();
        render();
    }

    private JSONArray items() { return list.optJSONArray("items"); }

    private void build() {
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(this, 12);
        root.setPadding(p, p, p, 0);

        LinearLayout head = Ui.row(this);
        TextView back = Ui.text(this, "\u2192", 22, Ui.TEXT);
        back.setPadding(0, 0, Ui.dp(this, 12), 0);
        back.setOnClickListener(v -> finish());
        head.addView(back);
        titleTv = Ui.bold(this, "", 18, Ui.TEXT);
        titleTv.setOnClickListener(v -> rename());
        head.addView(titleTv, Ui.lp(0, -2, 1));
        TextView share = Ui.text(this, "\uD83D\uDCE4", 20, Ui.TEXT);
        share.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        share.setOnClickListener(v -> share());
        head.addView(share);
        TextView menu = Ui.text(this, "\u22EE", 24, Ui.TEXT);
        menu.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 4), 0);
        menu.setOnClickListener(v -> menu());
        head.addView(menu);
        root.addView(head);

        whoTv = Ui.chip(this, "", false);
        whoTv.setOnClickListener(v -> {
            String ph = list.optString("ph");
            if (!Contacts.digits(ph).isEmpty()) Contacts.actions(this, list.optString("who"), ph, text());
            else pickWho();
        });
        whoTv.setOnLongClickListener(v -> { pickWho(); return true; });
        root.addView(whoTv, Ui.margins(Ui.fill(), this, 0, 8, 0, 0));

        LinearLayout addRow = Ui.row(this);
        add = Ui.field(this, "\u05E4\u05E8\u05D9\u05D8 \u05D7\u05D3\u05E9\u2026 (Enter \u05DC\u05D4\u05D5\u05E1\u05E4\u05D4)", "");
        add.setSingleLine(true);
        add.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        add.setOnEditorActionListener((v, id, ev) -> { addItem(); return true; });
        addRow.addView(add, Ui.lp(0, -2, 1));
        TextView plus = Ui.chip(this, "+", true);
        plus.setTextSize(20);
        plus.setPadding(0, 0, 0, 0);
        plus.setOnClickListener(v -> addItem());
        addRow.addView(plus, Ui.margins(Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44), 0), this, 6, 0, 0, 0));
        root.addView(addRow, Ui.margins(Ui.fill(), this, 0, 8, 0, 0));

        ScrollView sv = new ScrollView(this);
        box = Ui.col(this);
        box.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 16));
        sv.addView(box);
        root.addView(sv, Ui.lp(-1, 0, 1));
        setContentView(root);
    }

    private void touch() {
        Store.put(list, "upd", System.currentTimeMillis());
        Store.save(this);
    }

    private void render() {
        titleTv.setText("\uD83D\uDCDD " + list.optString("title"));
        String who = list.optString("who"), ph = list.optString("ph");
        whoTv.setText(who.isEmpty() && ph.isEmpty() ? "\uD83D\uDC64 \u05E9\u05D9\u05D5\u05DA \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)" : "\uD83D\uDC64 " + Contacts.label(who, ph) + "   (\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05E9\u05D9\u05E0\u05D5\u05D9)");
        box.removeAllViews();
        List<JSONObject> open = new ArrayList<>(), done = new ArrayList<>();
        JSONArray a = items();
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null) (x.optBoolean("d") ? done : open).add(x);
        }
        for (JSONObject x : open) box.addView(row(x), Ui.margins(Ui.fill(), this, 0, 0, 0, 5));
        if (!done.isEmpty()) {
            TextView h = Ui.text(this, "\u05E1\u05D5\u05DE\u05E0\u05D5 (" + done.size() + ")", 12, Ui.DIM);
            h.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 5));
            box.addView(h);
            for (JSONObject x : done) box.addView(row(x), Ui.margins(Ui.fill(), this, 0, 0, 0, 5));
        }
        if (a.length() == 0) {
            TextView e = Ui.text(this, "\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E8\u05D9\u05E7\u05D4 \u2013 \u05DB\u05D5\u05EA\u05D1\u05D9\u05DD \u05E4\u05E8\u05D9\u05D8 \u05D5\u05DC\u05D5\u05D7\u05E6\u05D9\u05DD Enter", 14, Ui.DIM);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, Ui.dp(this, 40), 0, 0);
            box.addView(e, Ui.fill());
        }
    }

    private View row(final JSONObject x) {
        final boolean d = x.optBoolean("d");
        LinearLayout r = Ui.row(this);
        r.setBackground(Ui.round(this, Ui.CARD, 0, 10));
        r.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        TextView chk = Ui.text(this, d ? "\u2713" : "", 16, Ui.DARK);
        chk.setGravity(Gravity.CENTER);
        chk.setBackground(Ui.round(this, d ? Ui.ACCENT : Ui.FIELD, d ? 0 : Ui.ACCENT, 7));
        r.addView(chk, Ui.margins(Ui.lp(Ui.dp(this, 26), Ui.dp(this, 26), 0), this, 0, 0, 10, 0));
        TextView t = Ui.text(this, x.optString("t"), 15, d ? Ui.DIM : Ui.TEXT);
        if (d) t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        r.addView(t, Ui.lp(0, -2, 1));
        r.setOnClickListener(v -> { Store.put(x, "d", !d); touch(); render(); });
        r.setOnLongClickListener(v -> { itemMenu(x); return true; });
        return r;
    }

    private void addItem() {
        String t = add.getText().toString().trim();
        if (t.isEmpty()) return;
        JSONObject x = new JSONObject();
        Store.put(x, "t", t);
        Store.put(x, "d", false);
        items().put(x);
        touch();
        add.setText("");
        render();
    }

    private void itemMenu(final JSONObject x) {
        Ui.dialog(this).setTitle(x.optString("t")).setItems(new String[]{"\u270F\uFE0F \u05E2\u05E8\u05D9\u05DB\u05D4", "\uD83D\uDDD1 \u05DE\u05D7\u05D9\u05E7\u05D4"}, (d, w) -> {
            if (w == 0) {
                final EditText e = Ui.field(this, "", x.optString("t"));
                LinearLayout f = Ui.form(this);
                f.addView(e, Ui.fill());
                Ui.dialog(this).setTitle("\u270F\uFE0F \u05E2\u05E8\u05D9\u05DB\u05EA \u05E4\u05E8\u05D9\u05D8").setView(f)
                        .setPositiveButton("\u05E9\u05DE\u05D9\u05E8\u05D4", (d2, w2) -> {
                            String t = e.getText().toString().trim();
                            if (t.isEmpty()) return;
                            Store.put(x, "t", t);
                            touch();
                            render();
                        }).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
            } else {
                removeWhere(x, false);
            }
        }).show();
    }

    /** Removes one item (x) or, with x == null, all the ticked ones. */
    private void removeWhere(JSONObject x, boolean ticked) {
        JSONArray a = items();
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject y = a.optJSONObject(i);
            if (y == null || (x != null ? y == x : ticked && y.optBoolean("d"))) a.remove(i);
        }
        touch();
        render();
    }

    private void menu() {
        String[] opts = {"\uD83E\uDDF9 \u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05E9\u05E1\u05D5\u05DE\u05E0\u05D5", "\u21A9\uFE0F \u05D1\u05D9\u05D8\u05D5\u05DC \u05DB\u05DC \u05D4\u05E1\u05D9\u05DE\u05D5\u05E0\u05D9\u05DD", "\u270F\uFE0F \u05E9\u05D9\u05E0\u05D5\u05D9 \u05E9\u05DD", "\uD83D\uDC64 \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8", "\uD83D\uDCCB \u05E9\u05DB\u05E4\u05D5\u05DC \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4", "\uD83D\uDDD1 \u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4"};
        Ui.dialog(this).setItems(opts, (d, w) -> {
            switch (w) {
                case 0: removeWhere(null, true); break;
                case 1:
                    JSONArray a = items();
                    for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) Store.put(a.optJSONObject(i), "d", false);
                    touch();
                    render();
                    break;
                case 2: rename(); break;
                case 3: pickWho(); break;
                case 4: duplicate(); break;
                default:
                    Ui.dialog(this).setTitle("\uD83D\uDDD1 \u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4?").setMessage(list.optString("title"))
                            .setPositiveButton("\u05DE\u05D7\u05D9\u05E7\u05D4", (d2, w2) -> { Store.remove(this, Store.LISTS, list); finish(); })
                            .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
            }
        }).show();
    }

    private void duplicate() {
        JSONObject n = Store.obj(list.toString());
        Store.put(n, "id", Store.nextId(this));
        Store.put(n, "title", list.optString("title") + " (\u05E2\u05D5\u05EA\u05E7)");
        Store.put(n, "created", System.currentTimeMillis());
        Store.put(n, "upd", System.currentTimeMillis());
        JSONArray a = n.optJSONArray("items");
        if (a != null) for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) Store.put(a.optJSONObject(i), "d", false);
        Store.arr(this, Store.LISTS).put(n);
        Store.save(this);
        startActivity(new Intent(this, ListActivity.class).putExtra("id", n.optInt("id")));
        finish();
    }

    private void rename() {
        final EditText e = Ui.field(this, "\u05E9\u05DD \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4", list.optString("title"));
        LinearLayout f = Ui.form(this);
        f.addView(e, Ui.fill());
        Ui.dialog(this).setTitle("\u270F\uFE0F \u05E9\u05DD \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4").setView(f)
                .setPositiveButton("\u05E9\u05DE\u05D9\u05E8\u05D4", (d, w) -> {
                    String t = e.getText().toString().trim();
                    if (t.isEmpty()) return;
                    Store.put(list, "title", t);
                    touch();
                    render();
                }).setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
    }

    private void pickWho() {
        Contacts.Cb set = (n, x) -> {
            Store.put(list, "who", n);
            Store.put(list, "ph", x);
            touch();
            render();
        };
        if (list.optString("who").isEmpty() && list.optString("ph").isEmpty()) { Contacts.choose(this, set); return; }
        Ui.dialog(this).setTitle("\uD83D\uDC64 " + Contacts.label(list.optString("who"), list.optString("ph")))
                .setItems(new String[]{"\uD83D\uDD04 \u05D4\u05D7\u05DC\u05E4\u05EA \u05D0\u05D9\u05E9 \u05D4\u05E7\u05E9\u05E8", "\u2716 \u05D4\u05E1\u05E8\u05EA \u05D4\u05E9\u05D9\u05D5\u05DA"}, (d, w) -> {
                    if (w == 0) Contacts.choose(this, set);
                    else set.on("", "");
                }).show();
    }

    private String text() {
        StringBuilder s = new StringBuilder("\uD83D\uDCDD " + list.optString("title"));
        JSONArray a = items();
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null) s.append('\n').append(x.optBoolean("d") ? "\u2705 " : "\u25FB\uFE0F ").append(x.optString("t"));
        }
        return s.toString();
    }

    private void share() {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text());
        startActivity(Intent.createChooser(i, "\u05E9\u05D9\u05EA\u05D5\u05E3 \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4"));
    }
}
