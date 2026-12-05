package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Dictating quote items: choose the field (network, communication, aluminum...), speak, a list fills in,
 * tick what is needed, and items that need measurements (window / door / frame, cable, rack) ask for them.
 */
final class QuoteDictation {
    interface Done { void add(List<QuoteDb.Line> lines); }

    static final int REQ_VOICE = 7731;
    private static final String PREFS = "quote_dictation";
    private static final String[] KINDS = {T.t("\u05DC\u05DC\u05D0 \u05DE\u05D9\u05D3\u05D5\u05EA"), T.t("\u05E8\u05D5\u05D7\u05D1 \u00D7 \u05D2\u05D5\u05D1\u05D4 (\u05D7\u05DC\u05D5\u05DF, \u05D3\u05DC\u05EA, \u05DE\u05E1\u05D2\u05E8\u05EA, \u05EA\u05E8\u05D9\u05E1)"), T.t("\u05D0\u05D5\u05E8\u05DA (\u05DB\u05D1\u05DC, \u05EA\u05E2\u05DC\u05D4, \u05DE\u05E2\u05E7\u05D4)"), T.t("\u05D0\u05E8\u05D5\u05DF (\u05D2\u05D5\u05D3\u05DC U)")};

    private final Activity a;
    private final QuoteDb db;
    private final Done done;
    private final List<QuoteSpeech.Cand> items = new ArrayList<>();
    private List<QuoteSpeech.Ref> refs = new ArrayList<>();
    private String category = "";
    private String lastSaid = "";
    private LinearLayout listBox;
    private TextView catText, saidText;
    private AlertDialog listDlg;

    QuoteDictation(Activity a, QuoteDb db, Done done) {
        this.a = a;
        this.db = db;
        this.done = done;
    }

    /** The button: first time choose a field, afterwards go back to the open list. */
    void open() {
        loadRefs();
        if (category.isEmpty() || items.isEmpty()) chooseCategory(true);
        else showList();
    }

    private void loadRefs() {
        refs = new ArrayList<>();
        for (QuoteDb.Item it : db.catalog()) refs.add(new QuoteSpeech.Ref(it.id, it.name, it.price, it.unit, it.category));
    }

    private SharedPreferences prefs() {
        return a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    private List<String> customCats() {
        String s = prefs().getString("cats", "");
        List<String> out = new ArrayList<>();
        for (String x : s.split("\n")) if (!x.trim().isEmpty()) out.add(x.trim());
        return out;
    }

    // ------------------------------------------------------------------ 1. field

    private void chooseCategory(final boolean thenListen) {
        final List<String> cats = QuoteSpeech.categories(refs, customCats());
        String last = prefs().getString("last", "");
        List<String> names = new ArrayList<>();
        for (String c : cats) names.add((c.equals(last) ? "\u2B50 " : "") + c);
        names.add(T.t("\u2795 \u05EA\u05D7\u05D5\u05DD \u05D7\u05D3\u05E9\u2026"));
        new AlertDialog.Builder(a)
                .setTitle(T.t("\uD83C\uDFA4 \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D1\u05D4\u05DB\u05EA\u05D1\u05D4 \u2013 \u05D1\u05D7\u05E8 \u05EA\u05D7\u05D5\u05DD"))
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    if (w == cats.size()) newCategory(thenListen);
                    else setCategory(cats.get(w), thenListen);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private void newCategory(final boolean thenListen) {
        final EditText e = new EditText(a);
        e.setHint(T.t("\u05DC\u05DE\u05E9\u05DC: \u05D2\u05D1\u05E1, \u05D0\u05D9\u05E0\u05E1\u05D8\u05DC\u05E6\u05D9\u05D4, \u05DE\u05D9\u05D6\u05D5\u05D2"));
        LinearLayout lay = pad(new LinearLayout(a));
        lay.addView(e);
        new AlertDialog.Builder(a).setTitle(T.t("\u05EA\u05D7\u05D5\u05DD \u05D7\u05D3\u05E9")).setView(lay)
                .setPositiveButton(T.t("\u05D4\u05DE\u05E9\u05DA"), (d, w) -> {
                    String c = e.getText().toString().trim();
                    if (c.isEmpty()) return;
                    List<String> cs = customCats();
                    if (!cs.contains(c)) cs.add(c);
                    prefs().edit().putString("cats", String.join("\n", cs)).apply();
                    setCategory(c, thenListen);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void setCategory(String c, boolean thenListen) {
        category = c;
        prefs().edit().putString("last", c).apply();
        if (catText != null) catText.setText(catLabel());
        if (thenListen) listen();
    }

    private String catLabel() {
        return T.t("\uD83C\uDFF7\uFE0F \u05EA\u05D7\u05D5\u05DD: ") + category + T.t("   (\u05D4\u05D7\u05DC\u05E3 \u25BE)");
    }

    // ------------------------------------------------------------------ 2. dictation

    private void listen() {
        String example = category.contains("\u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD") ? T.t("\u05DC\u05DE\u05E9\u05DC: 2 \u05D7\u05DC\u05D5\u05E0\u05D5\u05EA 120 \u05E2\u05DC 100 \u05DC\u05D1\u05DF, \u05D3\u05DC\u05EA 90 \u05E2\u05DC 210, \u05E8\u05E9\u05EA \u05E0\u05D2\u05D3 \u05D9\u05EA\u05D5\u05E9\u05D9\u05DD")
                : category.contains("\u05E8\u05E9\u05EA") || category.contains("\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA") ? T.t("\u05DC\u05DE\u05E9\u05DC: 10 \u05E0\u05E7\u05D5\u05D3\u05D5\u05EA \u05E8\u05E9\u05EA, \u05DE\u05EA\u05D2 24 \u05E4\u05D5\u05E8\u05D8, \u05D0\u05E8\u05D5\u05DF \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA 42U, \u05DB\u05D1\u05DC 300 \u05DE\u05D8\u05E8")
                : T.t("\u05D0\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD, \u05DE\u05D5\u05E4\u05E8\u05D3\u05D9\u05DD \u05D1\u05E4\u05E1\u05D9\u05E7 \u05D0\u05D5 \u05D1\"\u05D5\u05D2\u05DD\"");
        try {
            a.startActivityForResult(ListenActivity.intent(a, category + " \u2013 " + example), REQ_VOICE);
        } catch (Exception e) {
            toast(String.valueOf(e.getMessage()));
        }
    }

    /** QuoteActivity.onActivityResult -> here. @return true if it was ours. */
    boolean onResult(int req, int res, android.content.Intent data) {
        if (req != REQ_VOICE) return false;
        java.util.ArrayList<String> r = res == Activity.RESULT_OK && data != null
                ? data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS) : null;
        if (r == null || r.isEmpty() || r.get(0) == null || r.get(0).trim().isEmpty()) {
            if (!items.isEmpty()) showList();
            return true;
        }
        String text = r.get(0).trim();
        lastSaid = text;
        List<QuoteSpeech.Cand> got = QuoteSpeech.parse(text, category, refs);
        items.addAll(got);
        if (got.isEmpty()) toast(T.t("\u05DC\u05D0 \u05D6\u05D5\u05D4\u05D5 \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1"));
        showList();
        return true;
    }

    // ------------------------------------------------------------------ 3. list

    private void showList() {
        if (listDlg != null && listDlg.isShowing()) {
            render();
            return;
        }
        LinearLayout root = pad(new LinearLayout(a));
        catText = Ui.text(a, catLabel(), 15, Ui.PRIMARY, true);
        catText.setPadding(0, dp(4), 0, dp(4));
        catText.setOnClickListener(v -> chooseCategory(false));
        root.addView(catText);
        saidText = Ui.text(a, "", 13, Ui.MUTED, false);
        root.addView(saidText);

        listBox = new LinearLayout(a);
        listBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(a);
        sv.addView(listBox);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340)));

        LinearLayout row = new LinearLayout(a);
        button(row, T.t("\uD83C\uDFA4 \u05D4\u05DB\u05EA\u05D1 \u05E2\u05D5\u05D3"), v -> listen());
        button(row, T.t("+ \u05D9\u05D3\u05E0\u05D9"), v -> {
            QuoteSpeech.Cand c = new QuoteSpeech.Cand();
            editItem(c, T.t("\u05E4\u05E8\u05D9\u05D8 \u05D7\u05D3\u05E9"), () -> {
                if (!c.baseName().isEmpty()) items.add(c);
                render();
            }, null);
        });
        button(row, T.t("\u2611\uFE0F \u05D4\u05DB\u05DC / \u05DB\u05DC\u05D5\u05DD"), v -> {
            boolean all = true;
            for (QuoteSpeech.Cand c : items) all &= c.checked;
            for (QuoteSpeech.Cand c : items) c.checked = !all;
            render();
        });
        root.addView(row);

        listDlg = new AlertDialog.Builder(a)
                .setTitle(T.t("\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05DC\u05D4\u05E6\u05E2\u05D4"))
                .setView(root)
                .setPositiveButton(T.t("\u05D4\u05D5\u05E1\u05E3 \u05DC\u05D4\u05E6\u05E2\u05D4"), null)
                .setNeutralButton(T.t("\u05E0\u05E7\u05D4 \u05E8\u05E9\u05D9\u05DE\u05D4"), (d, w) -> {
                    items.clear();
                    lastSaid = "";
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .create();
        listDlg.setOnShowListener(d -> listDlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> addChecked()));
        listDlg.show();
        render();
    }

    private void render() {
        if (listBox == null) return;
        listBox.removeAllViews();
        saidText.setText(lastSaid.isEmpty() ? "" : T.t("\u201E\u05E0\u05D0\u05DE\u05E8: ") + lastSaid + "\u201C");
        saidText.setVisibility(lastSaid.isEmpty() ? View.GONE : View.VISIBLE);
        int n = 0;
        for (int i = 0; i < items.size(); i++) {
            final QuoteSpeech.Cand c = items.get(i);
            if (c.checked) n++;
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(8), dp(6), dp(8), dp(6));
            card.setBackground(Theme.raisedBg(a));
            CheckBox cb = new CheckBox(a);
            cb.setText((i + 1) + ". " + c.baseName());
            cb.setTextSize(16);
            cb.setChecked(c.checked);
            cb.setOnCheckedChangeListener((b, on) -> {
                c.checked = on;
                updateAddButton();
            });
            card.addView(cb);
            TextView sub = Ui.text(a, c.summary(), 13, c.missing() ? Ui.ORANGE : Ui.MUTED, false);
            sub.setPadding(dp(32), 0, 0, 0);
            card.addView(sub);
            LinearLayout acts = new LinearLayout(a);
            acts.setPadding(dp(24), 0, 0, 0);
            String editLabel = c.kind != QuoteSpeech.NONE ? T.t("\uD83D\uDCD0 \u05DE\u05D9\u05D3\u05D5\u05EA \u05D5\u05E4\u05E8\u05D8\u05D9\u05DD") : T.t("\u270F\uFE0F \u05E2\u05E8\u05D5\u05DA");
            smallButton(acts, editLabel, v -> editItem(c, c.baseName(), this::render, null));
            smallButton(acts, "\uD83D\uDDD1\uFE0F", v -> {
                items.remove(c);
                render();
            });
            card.addView(acts);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            listBox.addView(card, lp);
        }
        if (items.isEmpty()) listBox.addView(Ui.text(a, T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E8\u05D9\u05E7\u05D4 \u2013 \u05DC\u05D7\u05E5 \"\uD83C\uDFA4 \u05D4\u05DB\u05EA\u05D1 \u05E2\u05D5\u05D3\""), 14, Ui.MUTED, false));
        updateAddButton();
    }

    private void updateAddButton() {
        if (listDlg == null) return;
        Button b = listDlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (b == null) return;
        int n = 0;
        for (QuoteSpeech.Cand c : items) if (c.checked) n++;
        b.setText(T.t("\u05D4\u05D5\u05E1\u05E3 \u05DC\u05D4\u05E6\u05E2\u05D4 (") + n + ")");
        b.setEnabled(n > 0);
    }

    // ------------------------------------------------------------------ 4. measurements, then add

    private void addChecked() {
        final List<QuoteSpeech.Cand> sel = new ArrayList<>();
        final List<QuoteSpeech.Cand> need = new ArrayList<>();
        for (QuoteSpeech.Cand c : items) if (c.checked) {
            sel.add(c);
            if (c.missing()) need.add(c);
        }
        if (sel.isEmpty()) return;
        if (listDlg != null) listDlg.dismiss();
        askMeasurements(need, 0, () -> commit(sel));
    }

    private void askMeasurements(final List<QuoteSpeech.Cand> need, final int i, final Runnable then) {
        if (i >= need.size()) {
            then.run();
            return;
        }
        QuoteSpeech.Cand c = need.get(i);
        String title = "\uD83D\uDCD0 " + c.baseName() + (need.size() > 1 ? "  (" + (i + 1) + "/" + need.size() + ")" : "");
        editItem(c, title, () -> askMeasurements(need, i + 1, then), () -> askMeasurements(need, i + 1, then));
    }

    private void commit(List<QuoteSpeech.Cand> sel) {
        List<QuoteDb.Line> lines = new ArrayList<>();
        for (QuoteSpeech.Cand c : sel) {
            QuoteDb.Line l = new QuoteDb.Line();
            l.name = c.lineName();
            l.qty = c.lineQty();
            l.price = c.price;
            lines.add(l);
        }
        items.removeAll(sel);
        done.add(lines);
        int noPrice = 0;
        for (QuoteDb.Line l : lines) if (l.price <= 0) noPrice++;
        toast(T.t("\u05E0\u05D5\u05E1\u05E4\u05D5 ") + lines.size() + T.t(" \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05DC\u05D4\u05E6\u05E2\u05D4") + (noPrice > 0 ? " \u2013 " + noPrice + T.t(" \u05DC\u05DC\u05D0 \u05DE\u05D7\u05D9\u05E8, \u05D9\u05E9 \u05DC\u05D4\u05E9\u05DC\u05D9\u05DD") : ""));
    }

    // ------------------------------------------------------------------ item editor

    /** Edits name, quantity, price and the measurements for the item's kind. skip != null adds a "skip" button. */
    private void editItem(final QuoteSpeech.Cand c, String title, final Runnable after, final Runnable skip) {
        LinearLayout lay = pad(new LinearLayout(a));
        final EditText name = field(lay, T.t("\u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05E4\u05E8\u05D9\u05D8"), c.baseName(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        final TextView refText = Ui.text(a, "", 13, Ui.MUTED, false);
        lay.addView(refText);
        final EditText count = field(lay, T.t("\u05DB\u05DE\u05D5\u05EA (\u05D9\u05D7\u05D9\u05D3\u05D5\u05EA)"), QuoteSpeech.num(c.count), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final TextView priceLabel = label(lay, "");
        final EditText price = new EditText(a);
        price.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        price.setText(c.price > 0 ? QuoteSpeech.num(c.price) : "");
        lay.addView(price);
        final QuoteSpeech.Ref[] ref = {c.ref};
        final Runnable showRef = () -> {
            refText.setText(ref[0] == null ? T.t("\u05E4\u05E8\u05D9\u05D8 \u05D7\u05D5\u05E4\u05E9\u05D9 (\u05DC\u05D0 \u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF)") : T.t("\uD83D\uDCCB \u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF: ") + ref[0].name + "  \u2022  \u20AA" + QuoteSpeech.num(ref[0].price)
                    + (ref[0].unit.isEmpty() ? "" : " / " + ref[0].unit));
            String u = ref[0] == null ? "" : ref[0].unit;
            priceLabel.setText(T.t("\u05DE\u05D7\u05D9\u05E8 \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE (\u20AA)") + (QuoteSpeech.isAreaUnit(u) ? T.t(" \u05DC\u05DE\"\u05E8") : QuoteSpeech.isMeterUnit(u) ? T.t(" \u05DC\u05DE\u05D8\u05E8") : u.isEmpty() ? T.t(" \u05DC\u05D9\u05D7\u05D9\u05D3\u05D4") : T.t(" \u05DC") + u));
        };
        showRef.run();
        Button pickRef = new Button(a);
        pickRef.setAllCaps(false);
        pickRef.setText(T.t("\uD83D\uDCCB \u05D1\u05D7\u05E8 / \u05D4\u05D7\u05DC\u05E3 \u05E4\u05E8\u05D9\u05D8 \u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF"));
        pickRef.setOnClickListener(v -> pickRef(r -> {
            ref[0] = r;
            if (r != null) {
                name.setText(r.name);
                price.setText(QuoteSpeech.num(r.price));
            }
            showRef.run();
        }));
        lay.addView(pickRef);

        label(lay, T.t("\u05E1\u05D5\u05D2 \u05DE\u05D9\u05D3\u05D5\u05EA"));
        final Spinner kind = new Spinner(a);
        ArrayAdapter<String> ka = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, KINDS);
        ka.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        kind.setAdapter(ka);
        kind.setSelection(c.kind);
        lay.addView(kind);
        final LinearLayout dims = new LinearLayout(a);
        dims.setOrientation(LinearLayout.VERTICAL);
        lay.addView(dims);
        final Fields f = new Fields();
        kind.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { buildDims(dims, f, c, pos); }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        buildDims(dims, f, c, c.kind);
        final EditText notes = field(lay, T.t("\u05D4\u05E2\u05E8\u05D5\u05EA \u05DC\u05E4\u05E8\u05D9\u05D8"), c.notes, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        ScrollView sv = new ScrollView(a);
        sv.addView(lay);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(title).setView(sv)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    String nm = name.getText().toString().trim();
                    QuoteSpeech.Ref r = ref[0];
                    c.ref = null;
                    if (r != null) QuoteSpeech.attach(c, r);
                    c.name = r != null && nm.equals(r.name) ? "" : nm;
                    if (c.text.isEmpty()) c.text = nm;
                    c.count = Math.max(0.01, QuoteActivity.parse(count.getText().toString(), 1));
                    c.price = QuoteActivity.parse(price.getText().toString(), 0);
                    c.kind = kind.getSelectedItemPosition();
                    if (c.kind != QuoteSpeech.AREA) {
                        c.width = c.height = 0;
                        c.profile = c.glass = c.opening = c.side = "";
                    }
                    if (c.kind != QuoteSpeech.LENGTH) c.length = 0;
                    if (c.kind != QuoteSpeech.RACK) { c.sizeU = 0; c.depth = 0; }
                    f.read(c);
                    c.notes = notes.getText().toString().trim();
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), skip == null ? null : (d, w) -> showListAgain());
        if (skip != null) b.setNeutralButton(T.t("\u05D3\u05DC\u05D2"), (d, w) -> skip.run());
        AlertDialog dlg = b.create();
        if (skip != null) dlg.setCancelable(false);
        dlg.show();
    }

    private void showListAgain() {
        listDlg = null;
        showList();
    }

    /** The measurement fields of the current kind. */
    private final class Fields {
        EditText width, height, length, depth, sizeU, profile, color, lenType;
        Spinner material, glass, opening, side;

        void read(QuoteSpeech.Cand c) {
            if (width != null) c.width = QuoteActivity.parse(width.getText().toString(), 0);
            if (height != null) c.height = QuoteActivity.parse(height.getText().toString(), 0);
            if (length != null) c.length = QuoteActivity.parse(length.getText().toString(), 0);
            if (depth != null) c.depth = QuoteActivity.parse(depth.getText().toString(), 0);
            if (sizeU != null) c.sizeU = (int) QuoteActivity.parse(sizeU.getText().toString(), 0);
            if (profile != null) c.profile = profile.getText().toString().trim();
            if (color != null) c.color = color.getText().toString().trim();
            if (material != null) c.material = value(material, QuoteSpeech.MATERIALS);
            if (lenType != null) c.material = lenType.getText().toString().trim();
            if (glass != null) c.glass = value(glass, QuoteSpeech.GLASS);
            if (opening != null) c.opening = value(opening, QuoteSpeech.OPENING);
            if (side != null) c.side = value(side, QuoteSpeech.SIDES);
        }
    }

    private void buildDims(LinearLayout box, Fields f, QuoteSpeech.Cand c, int kind) {
        box.removeAllViews();
        f.width = f.height = f.length = f.depth = f.sizeU = f.profile = f.color = f.lenType = null;
        f.material = f.glass = f.opening = f.side = null;
        int num = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        if (kind == QuoteSpeech.AREA) {
            LinearLayout wh = new LinearLayout(a);
            LinearLayout cw = col(wh), ch = col(wh);
            f.width = field(cw, T.t("\u05E8\u05D5\u05D7\u05D1 (\u05E1\"\u05DE)"), c.width > 0 ? QuoteSpeech.num(c.width) : "", num);
            f.height = field(ch, T.t("\u05D2\u05D5\u05D1\u05D4 (\u05E1\"\u05DE)"), c.height > 0 ? QuoteSpeech.num(c.height) : "", num);
            box.addView(wh);
            f.material = spinner(box, T.t("\u05E1\u05D5\u05D2 \u05D4\u05D7\u05D5\u05DE\u05E8"), QuoteSpeech.MATERIALS, c.material);
            f.profile = field(box, T.t("\u05E4\u05E8\u05D5\u05E4\u05D9\u05DC / \u05E1\u05D3\u05E8\u05D4 (\u05DC\u05DE\u05E9\u05DC \u05E7\u05DC\u05D9\u05DC 4500)"), c.profile, InputType.TYPE_CLASS_TEXT);
            f.color = field(box, T.t("\u05E6\u05D1\u05E2"), c.color, InputType.TYPE_CLASS_TEXT);
            f.glass = spinner(box, T.t("\u05E1\u05D5\u05D2 \u05D6\u05DB\u05D5\u05DB\u05D9\u05EA"), QuoteSpeech.GLASS, c.glass);
            f.opening = spinner(box, T.t("\u05E1\u05D5\u05D2 \u05E4\u05EA\u05D9\u05D7\u05D4"), QuoteSpeech.OPENING, c.opening);
            f.side = spinner(box, T.t("\u05DB\u05D9\u05D5\u05D5\u05DF \u05E4\u05EA\u05D9\u05D7\u05D4"), QuoteSpeech.SIDES, c.side);
            if (f.width.getText().length() == 0) f.width.requestFocus();
        } else if (kind == QuoteSpeech.LENGTH) {
            f.length = field(box, T.t("\u05D0\u05D5\u05E8\u05DA (\u05DE\u05D8\u05E8)"), c.length > 0 ? QuoteSpeech.num(c.length) : "", num);
            f.lenType = field(box, T.t("\u05E1\u05D5\u05D2 / \u05D7\u05D5\u05DE\u05E8 (\u05DC\u05DE\u05E9\u05DC CAT6, PVC 40\u00D725)"), c.material, InputType.TYPE_CLASS_TEXT);
            if (f.length.getText().length() == 0) f.length.requestFocus();
        } else if (kind == QuoteSpeech.RACK) {
            LinearLayout ud = new LinearLayout(a);
            LinearLayout cu = col(ud), cd = col(ud);
            f.sizeU = field(cu, T.t("\u05D2\u05D5\u05D3\u05DC (U)"), c.sizeU > 0 ? String.valueOf(c.sizeU) : "", InputType.TYPE_CLASS_NUMBER);
            f.depth = field(cd, T.t("\u05E2\u05D5\u05DE\u05E7 (\u05E1\"\u05DE)"), c.depth > 0 ? QuoteSpeech.num(c.depth) : "", num);
            box.addView(ud);
            if (f.sizeU.getText().length() == 0) f.sizeU.requestFocus();
        }
    }

    // ------------------------------------------------------------------ price list picker

    private interface RefCb { void on(QuoteSpeech.Ref r); }

    private void pickRef(final RefCb cb) {
        LinearLayout lay = pad(new LinearLayout(a));
        final EditText search = new EditText(a);
        search.setHint(T.t("\uD83D\uDD0D \u05D7\u05D9\u05E4\u05D5\u05E9 \u05D1\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF"));
        lay.addView(search);
        final ListView lv = new ListView(a);
        final List<QuoteSpeech.Ref> shown = new ArrayList<>();
        final ArrayAdapter<String> ad = new ArrayAdapter<>(a, android.R.layout.simple_list_item_1, new ArrayList<>());
        lv.setAdapter(ad);
        lay.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(320)));
        final Runnable filter = () -> {
            String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            shown.clear();
            ad.clear();
            List<QuoteSpeech.Ref> first = new ArrayList<>(), rest = new ArrayList<>();
            for (QuoteSpeech.Ref r : refs) {
                if (!q.isEmpty() && !(r.name + " " + r.category).toLowerCase(Locale.ROOT).contains(q)) continue;
                (r.category.equalsIgnoreCase(category) ? first : rest).add(r);
            }
            shown.addAll(first);
            shown.addAll(rest);
            for (QuoteSpeech.Ref r : shown) ad.add(r.name + "   \u20AA" + QuoteSpeech.num(r.price) + (r.unit.isEmpty() ? "" : " / " + r.unit)
                    + (r.category.isEmpty() ? "" : "  \u2022  " + r.category));
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int s, int b, int n) { }
            @Override public void onTextChanged(CharSequence x, int s, int b, int n) { }
            @Override public void afterTextChanged(Editable e) { filter.run(); }
        });
        filter.run();
        final AlertDialog dlg = new AlertDialog.Builder(a).setTitle(T.t("\u05D1\u05D7\u05E8 \u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF")).setView(lay)
                .setNeutralButton(T.t("\u05E4\u05E8\u05D9\u05D8 \u05D7\u05D5\u05E4\u05E9\u05D9"), (d, w) -> cb.on(null))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        lv.setOnItemClickListener((p, v, pos, id) -> {
            cb.on(shown.get(pos));
            dlg.dismiss();
        });
        dlg.show();
    }

    // ------------------------------------------------------------------ helpers

    private static String value(Spinner s, String[] opts) {
        int p = s.getSelectedItemPosition();
        return p <= 0 || p > opts.length ? "" : opts[p - 1];
    }

    private Spinner spinner(LinearLayout box, String lbl, String[] opts, String current) {
        label(box, lbl);
        List<String> all = new ArrayList<>();
        all.add("\u2014");
        all.addAll(Arrays.asList(opts));
        Spinner s = new Spinner(a);
        ArrayAdapter<String> ad = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, all);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(ad);
        int i = Arrays.asList(opts).indexOf(current);
        s.setSelection(i < 0 ? 0 : i + 1);
        box.addView(s);
        return s;
    }

    private LinearLayout col(LinearLayout row) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(2), 0, dp(2), 0);
        row.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return c;
    }

    private TextView label(LinearLayout box, String text) {
        TextView l = Theme.label(a, text, Theme.TEXT_SECONDARY);
        l.setPadding(0, dp(10), 0, 0);
        box.addView(l);
        return l;
    }

    private EditText field(LinearLayout box, String lbl, String value, int type) {
        label(box, lbl);
        EditText e = new EditText(a);
        e.setInputType(type);
        e.setText(value);
        box.addView(e);
        return e;
    }

    private void button(LinearLayout row, String text, View.OnClickListener l) {
        Button b = new Button(a);
        b.setAllCaps(false);
        b.setText(text);
        b.setOnClickListener(l);
        row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private void smallButton(LinearLayout row, String text, View.OnClickListener l) {
        TextView t = Ui.text(a, text, 14, Ui.PRIMARY, true);
        t.setPadding(dp(8), dp(6), dp(12), dp(6));
        t.setOnClickListener(l);
        row.addView(t);
    }

    private LinearLayout pad(LinearLayout l) {
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(8), dp(16), 0);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return l;
    }

    private void toast(String s) {
        Toast.makeText(a, s, Toast.LENGTH_LONG).show();
    }

    private int dp(int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density);
    }
}
