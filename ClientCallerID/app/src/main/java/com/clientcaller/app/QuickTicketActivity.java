package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A new ticket during / right after a call, in a few taps: the subject (TV / internet = technical, HOT / finance =
 * office), the mandatory details (chosen in management; what the client card already has is filled), and what
 * is missing the WhatsApp bot asks the client. Technical -> a follow-up for today (no hour); office -> the
 * matching message template is prepared for approval.
 */
public class QuickTicketActivity extends Activity {
    static final String EXTRA_NAME = "name", EXTRA_PHONE = "phone", EXTRA_ROW = "row", EXTRA_DESC = "qdesc";

    /** The subjects: label, category, technical? */
    private static final String[][] TOPICS = {
            {"\uD83D\uDCFA \u05D8\u05DC\u05D5\u05D5\u05D9\u05D6\u05D9\u05D4", "\u05E9\u05D9\u05E8\u05D5\u05EA\u05D9 \u05D8\u05DC\u05D5\u05D5\u05D9\u05D6\u05D9\u05D4", "1"},
            {"\uD83C\uDF10 \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8", "\u05E8\u05E9\u05EA", "1"},
            {"\uD83D\uDD25 \u05D4\u05D5\u05D8", "\u05D4\u05D5\u05D8 \u2013 \u05DE\u05E9\u05E8\u05D3\u05D9", "0"},
            {"\uD83D\uDCB0 \u05DB\u05E1\u05E4\u05D9\u05DD", "\u05DB\u05E1\u05E4\u05D9\u05DD", "0"},
            {"\uD83D\uDCDD \u05D0\u05D7\u05E8", "\u05D0\u05D7\u05E8", "1"}};

    // ------------------------------------------------------------------ the mandatory details (chosen in management)

    static final String[] FIELD_KEYS = {"site", "desc", "email", "avail", "sub", "equip"};
    static String[] fieldNames() {
        return new String[]{T.t("\u05DB\u05EA\u05D5\u05D1\u05EA / \u05DE\u05E1\u05E4\u05E8 \u05D0\u05EA\u05E8"), T.t("\u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05D1\u05E2\u05D9\u05D4"), T.t("\u05D0\u05D9\u05DE\u05D9\u05D9\u05DC"), T.t("\u05D6\u05DE\u05D9\u05E0\u05D5\u05EA \u05DC\u05D1\u05D9\u05E7\u05D5\u05E8"),
                T.t("\u05DE\u05E1\u05E4\u05E8 \u05DE\u05E0\u05D5\u05D9 / \u05DC\u05E7\u05D5\u05D7 \u05D0\u05E6\u05DC \u05D4\u05E1\u05E4\u05E7"), T.t("\u05E6\u05D9\u05D5\u05D3 (\u05DE\u05DE\u05D9\u05E8 / \u05E8\u05D0\u05D5\u05D8\u05E8 / \u05E1\u05D8\u05E8\u05D9\u05DE\u05E8)")};
    }

    static List<String> mandatory(Context c) {
        String s = CallLogger.prefs(c).getString("mand_fields", "site");
        List<String> out = new ArrayList<>();
        for (String k : s.split(",")) if (!k.trim().isEmpty()) out.add(k.trim());
        return out;
    }

    /** Every field the user can make mandatory: the fixed ones, MAC, each client-card column, and own fields ("custom:"). */
    static List<String[]> catalog(Context c) {
        List<String[]> out = new ArrayList<>();
        String[] nm = fieldNames();
        for (int i = 0; i < FIELD_KEYS.length; i++) out.add(new String[]{FIELD_KEYS[i], "\u2699\uFE0F On IT \u00B7 " + nm[i]});
        out.add(new String[]{"mac", "\u2699\uFE0F On IT \u00B7 " + T.t("\u05DB\u05EA\u05D5\u05D1\u05EA MAC")});
        try {
            ClientStore s = Data.get(c);
            for (String h : s.headers) if (!h.trim().isEmpty()) out.add(new String[]{"col:" + h, "\uD83D\uDDC4\uFE0F Access \u00B7 " + h});
        } catch (Exception ignored) { Err.log(ignored); }
        for (String k : mandatory(c)) if (k.startsWith("custom:")) out.add(new String[]{k, "\u270F\uFE0F " + T.t("\u05E9\u05DC\u05D9") + " \u00B7 " + k.substring(7)});
        return out;
    }

    static String labelOf(Context c, String key) {
        for (String[] x : catalog(c)) if (x[0].equals(key)) return x[1].replaceAll("^(\u2699\uFE0F On IT|\uD83D\uDDC4\uFE0F Access|\u270F\uFE0F [^\u00B7]+) \u00B7 ", "");
        return key.replaceAll("^(col|custom):", "");
    }

    static String summary(Context c) {
        StringBuilder b = new StringBuilder();
        for (String k : mandatory(c)) b.append(b.length() == 0 ? "" : ", ").append(labelOf(c, k));
        return b.length() == 0 ? T.t("\u05DC\u05DC\u05D0") : b.toString();
    }

    static void settings(final Activity a, final Runnable after) {
        final List<String[]> cat = catalog(a);
        final List<String> chosen = new ArrayList<>(mandatory(a));
        final String[] names = new String[cat.size() + 1];
        final boolean[] on = new boolean[cat.size() + 1];
        for (int i = 0; i < cat.size(); i++) { names[i] = cat.get(i)[1]; on[i] = chosen.contains(cat.get(i)[0]); }
        names[cat.size()] = "\u2795 " + T.t("\u05E9\u05D3\u05D4 \u05D7\u05D3\u05E9 \u05DE\u05E9\u05DC\u05D9\u2026");
        final AlertDialog[] dlg = new AlertDialog[1];
        dlg[0] = new AlertDialog.Builder(a).setTitle("\uD83D\uDCCB " + T.t("\u05E9\u05D3\u05D5\u05EA \u05D7\u05D5\u05D1\u05D4") + "  \u00B7  \u2699\uFE0F On IT  \u00B7  \uD83D\uDDC4\uFE0F Access  \u00B7  \u270F\uFE0F " + T.t("\u05E9\u05DC\u05D9"))
                .setMultiChoiceItems(names, on, (d, w, ch) -> {
                    if (w == cat.size()) {   // a new field of my own
                        dlg[0].getListView().setItemChecked(w, false);
                        final EditText e = new EditText(a);
                        e.setHint(T.t("\u05DC\u05DE\u05E9\u05DC: \u05DE\u05E1\u05E4\u05E8 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05D1\u05DE\u05DE\u05D9\u05E8"));
                        new AlertDialog.Builder(a).setTitle(T.t("\u05E9\u05D3\u05D4 \u05D7\u05D5\u05D1\u05D4 \u05D7\u05D3\u05E9")).setView(e)
                                .setPositiveButton(T.t("\u05D4\u05D5\u05E1\u05E3"), (d2, w2) -> {
                                    String n = e.getText().toString().trim().replace(",", " ");
                                    if (n.isEmpty()) return;
                                    List<String> m = new ArrayList<>();
                                    for (int i = 0; i < cat.size(); i++) if (on[i]) m.add(cat.get(i)[0]);
                                    if (!m.contains("custom:" + n)) m.add("custom:" + n);
                                    CallLogger.prefs(a).edit().putString("mand_fields", String.join(",", m)).apply();
                                    dlg[0].dismiss();
                                    settings(a, after);
                                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
                        return;
                    }
                    on[w] = ch;
                })
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    List<String> m = new ArrayList<>();
                    for (int i = 0; i < cat.size(); i++) if (on[i]) m.add(cat.get(i)[0]);
                    CallLogger.prefs(a).edit().putString("mand_fields", String.join(",", m)).apply();
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        dlg[0].show();
    }

    // ------------------------------------------------------------------ the screen

    private String name, phone;
    private int topic = -1;
    private final List<TextView> chips = new ArrayList<>();
    private EditText desc;
    private final Map<String, EditText> fields = new LinkedHashMap<>();
    private CheckBox askBot;
    /** \uD83D\uDC77 the team member the new ticket is assigned to (empty = none). */
    private String assignee = "";
    private TextView assignTv;
    private final List<TextView> pchips = new ArrayList<>();
    private final List<String> pnames = new ArrayList<>();
    private int prov = -1;
    private boolean provTouched;
    private TextView provHead;
    private View provList;
    private TextView status;
    private EditText eName, ePhone;
    private LinearLayout nameHits;
    private boolean picking;
    private ScrollView scroll;
    private View step2;
    private EditText voiceTarget;
    private static final int REQ_VOICE = 72, REQ_FULL = 73;

    private int dp(int v) { return Ui.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        name = String.valueOf(getIntent().getStringExtra(EXTRA_NAME) == null ? "" : getIntent().getStringExtra(EXTRA_NAME));
        phone = String.valueOf(getIntent().getStringExtra(EXTRA_PHONE) == null ? "" : getIntent().getStringExtra(EXTRA_PHONE));
        int row = getIntent().getIntExtra(EXTRA_ROW, -1);
        ClientStore s = null;
        try { s = Data.get(this); } catch (Exception ignored) { Err.log(ignored); }
        if (s != null && row < 0 && !phone.isEmpty()) row = s.find(phone);
        if (s != null && row >= 0) {
            if (name.isEmpty()) name = s.name(row);
            if (phone.isEmpty()) phone = s.firstPhone(row);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(T.dir());
        root.addView(Theme.header(this, "\uD83C\uDFAB " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4") + (name.isEmpty() ? "" : " \u00B7 " + name)));
        ScrollView sv = new ScrollView(this);
        scroll = sv;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(24));
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        if (!phone.isEmpty()) box.addView(Ui.text(this, "\uD83D\uDCDE " + phone, 14, Theme.TEXT_SECONDARY, false));
        if (name.isEmpty() && phone.isEmpty()) {   // opened without a call: who is the client
            box.addView(label(T.t("\u05D4\u05DC\u05E7\u05D5\u05D7")));
            eName = new EditText(this);
            eName.setHint(T.t("\u05E9\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7 (\u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05D0\u05D5 \u05D7\u05D3\u05E9)"));
            eName.setSingleLine(true);
            box.addView(withMic(eName, false));
            ePhone = new EditText(this);
            ePhone.setHint(T.t("\u05D8\u05DC\u05E4\u05D5\u05DF"));
            ePhone.setInputType(InputType.TYPE_CLASS_PHONE);
            box.addView(ePhone);
            nameHits = new LinearLayout(this);   // matching clients, right under the name: one tap fills name + phone
            nameHits.setOrientation(LinearLayout.VERTICAL);
            box.addView(nameHits, box.indexOfChild((View) eName.getParent()) + 1);
            eName.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence q, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence q, int a, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable e) { if (!picking) showNameHits(false); }
            });
        }
        box.addView(label("1. " + T.t("\u05D1\u05DE\u05D4 \u05DE\u05D3\u05D5\u05D1\u05E8?")));
        LinearLayout pair = null;
        for (int i = 0; i < TOPICS.length; i++) {   // big buttons, two per row (thumb size)
            final int k = i;
            if (i % 2 == 0) {
                pair = new LinearLayout(this);
                pair.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, -2);
                pl.bottomMargin = dp(10);
                box.addView(pair, pl);
            }
            TextView c = Ui.text(this, T.t(TOPICS[i][0]), 19, Theme.TEXT_PRIMARY, true);
            c.setGravity(android.view.Gravity.CENTER);
            c.setMinHeight(dp(64));
            chips.add(c);
            c.setOnClickListener(v -> { topic = k; autoProvider(); paint(); next(); });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
            cl.setMarginEnd(i % 2 == 0 ? dp(10) : 0);
            pair.addView(c, cl);
            if (i == TOPICS.length - 1 && i % 2 == 0) pair.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        paint();
        // the provider (optional; HOT is chosen by itself for the HOT subject)
        for (TicketDb.Provider p : TicketDb.get(this).providers()) pnames.add(p.name);
        if (!pnames.isEmpty()) {
            // a folding list: closed \u2013 one line with the choice; open \u2013 the providers in a larger font
            provHead = Ui.text(this, "", 16, Theme.MINT, true);
            provHead.setPadding(0, dp(14), 0, dp(6));
            final LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setVisibility(View.GONE);
            provList = list;
            provHead.setOnClickListener(v -> { list.setVisibility(list.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); paint(); });
            box.addView(provHead);
            for (int i = -1; i < pnames.size(); i++) {
                final int k = i;
                String txt = i < 0 ? T.t("\u05DC\u05DC\u05D0 \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA") : pnames.get(i);
                if (i >= 0) { List<String> own = Templates.ofProvider(this, pnames.get(i)); if (!own.isEmpty()) txt += "  \u00B7 \uD83D\uDCDD" + own.size(); }
                TextView c = Ui.text(this, txt, 18, Theme.TEXT_PRIMARY, i >= 0);
                c.setPadding(dp(14), dp(13), dp(14), dp(13));
                pchips.add(c);
                c.setOnClickListener(v -> { prov = k; provTouched = true; list.setVisibility(View.GONE); paint(); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.bottomMargin = dp(6);
                list.addView(c, lp);
            }
            box.addView(list, new LinearLayout.LayoutParams(-1, -2));
            paint();
        }
        box.addView(label("2. " + T.t("\u05DE\u05D4 \u05D4\u05D1\u05E7\u05E9\u05D4 / \u05D4\u05EA\u05E7\u05DC\u05D4")));
        step2 = box.getChildAt(box.getChildCount() - 1);
        desc = new EditText(this);
        if (getIntent().getStringExtra(EXTRA_DESC) != null) desc.setText(getIntent().getStringExtra(EXTRA_DESC));   // e.g. a new request from WhatsApp
        desc.setHint(T.t("\u05DC\u05DE\u05E9\u05DC: \u05D0\u05D9\u05DF \u05E9\u05D9\u05D3\u05D5\u05E8 \u05D1\u05E1\u05DC\u05D5\u05DF, \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05E1\u05D8\u05E8\u05D9\u05DE\u05E8, \u05D7\u05D9\u05D5\u05D1 \u05DB\u05E4\u05D5\u05DC\u2026"));
        desc.setMinLines(2);
        desc.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        box.addView(withMic(desc, true));
        // \uD83C\uDFA4 from the field home: the microphone opens right away \u2013 say the request
        if (getIntent().getBooleanExtra("voice", false)) desc.postDelayed(() -> dictate(desc), 450);

        List<String> mand = mandatory(this);
        boolean any = false;
        for (String k : mand) {
            if ("desc".equals(k)) continue;
            String lb = labelOf(this, k);
            if (!any) { box.addView(label("3. " + T.t("\u05E4\u05E8\u05D8\u05D9 \u05D7\u05D5\u05D1\u05D4 (\u05DE\u05D4 \u05E9\u05D7\u05E1\u05E8 \u2013 \u05D4\u05D1\u05D5\u05D8 \u05D9\u05E9\u05D0\u05DC \u05D0\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7)"))); any = true; }
            EditText e = new EditText(this);
            e.setHint(lb);
            e.setSingleLine(!"site".equals(k));
            if ("email".equals(k)) { e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS); e.setTextDirection(View.TEXT_DIRECTION_LTR); }
            if ("mac".equals(k)) e.setTextDirection(View.TEXT_DIRECTION_LTR);
            e.setText(prefill(s, row, k));
            box.addView(Ui.text(this, lb, 12, Ui.MUTED, false));
            box.addView(withMic(e, false));
            fields.put(k, e);
        }
        askBot = new CheckBox(this);
        askBot.setText(T.t("\u05DC\u05D1\u05E7\u05E9 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05D1\u05D5\u05D8) \u05D0\u05EA \u05DE\u05D4 \u05E9\u05D7\u05E1\u05E8"));
        askBot.setChecked(Sync.on() && (eName != null || ClientStore.mobile(phone)));
        askBot.setEnabled(Sync.on() && (eName != null || ClientStore.mobile(phone)));
        box.addView(askBot);
        // \uD83D\uDC77 assign to a team member right when opening (local team list + cloud members)
        assignTv = Ui.text(this, "", 17, Theme.MINT, true);
        assignTv.setPadding(0, dp(14), 0, dp(10));
        assignTv.setMinHeight(dp(48));
        assignTv.setOnClickListener(v -> Team.choose(this, assignee, n -> { assignee = n == null ? "" : n; paintAssignee(); }));
        box.addView(assignTv);
        paintAssignee();
        status = Ui.text(this, "", 13, Theme.TEXT_SECONDARY, false);
        box.addView(status);
        // the main action stays at the bottom of the screen, in thumb reach
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(12), dp(8), dp(12), dp(12));
        bar.setBackgroundColor(Ui.BG);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView go = Ui.text(this, "\u2705 " + T.t("\u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4"), 20, Theme.ON_MINT, true);
        go.setGravity(android.view.Gravity.CENTER);
        go.setMinHeight(dp(60));
        android.graphics.drawable.GradientDrawable gg = new android.graphics.drawable.GradientDrawable();
        gg.setColor(Theme.MINT);
        gg.setCornerRadius(dp(18));
        go.setBackground(gg);
        go.setOnClickListener(v -> create());
        TextView full = Ui.text(this, T.t("\u05D8\u05D5\u05E4\u05E1\n\u05DE\u05DC\u05D0"), 13, Theme.TEXT_SECONDARY, true);
        full.setGravity(android.view.Gravity.CENTER);
        full.setPadding(dp(12), 0, dp(12), 0);
        full.setOnClickListener(v -> {
            if (eName != null) { name = eName.getText().toString().trim(); phone = ePhone.getText().toString().trim(); }
            startActivityForResult(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_NAME, name).putExtra(TicketActivity.EXTRA_PHONE, phone)
                    .putExtra(TicketActivity.EXTRA_DESC, desc.getText().toString()).putExtra(TicketActivity.EXTRA_FROM_QUICK, true), REQ_FULL);
        });
        bar.addView(go, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(full, new LinearLayout.LayoutParams(-2, dp(60)));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Clients whose name has every word typed / spoken (any order: "\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF" = "\u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF \u05E8\u05D5\u05DF"). */
    static List<Integer> byName(ClientStore cs, String q) {
        List<Integer> out = new java.util.ArrayList<>();
        String[] w = q.trim().toLowerCase().split("\\s+");
        if (q.trim().length() < 2) return out;
        for (int r = 0; r < cs.rows.size(); r++) {
            String n = cs.name(r).toLowerCase();
            boolean all = true;
            for (String x : w) if (!n.contains(x)) { all = false; break; }
            if (all) out.add(r);
        }
        return out;
    }

    /** Under the name field: up to 6 matching clients; spoken name with a single match is picked at once. */
    private void showNameHits(boolean voice) {
        if (nameHits == null) return;
        nameHits.removeAllViews();
        ClientStore cs;
        try { cs = Data.get(this); } catch (Exception x) { return; }
        List<Integer> hits = byName(cs, eName.getText().toString());
        if (voice && hits.size() == 1) { pickClient(cs, hits.get(0)); return; }
        int n = 0;
        for (final int r : hits) {
            if (n++ >= 6) break;
            String ph = cs.firstPhone(r);
            TextView t = Ui.text(this, "\uD83D\uDC64 " + cs.name(r) + (ph.isEmpty() ? "" : "  \u00B7  " + ph), 17, Theme.TEXT_PRIMARY, false);
            t.setPadding(dp(14), dp(12), dp(14), dp(12));
            t.setMinHeight(dp(52));
            t.setBackground(Theme.shape(Theme.SURFACE_RAISED, 12, this));
            t.setOnClickListener(v -> pickClient(cs, r));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            nameHits.addView(t, lp);
        }
        if (hits.size() > 6) nameHits.addView(Ui.text(this, T.t("  \u05DE\u05EA\u05D5\u05DA ") + hits.size() + T.t(" \u2013 \u05D4\u05DE\u05E9\u05DA \u05DC\u05DB\u05EA\u05D5\u05D1 \u05DB\u05D3\u05D9 \u05DC\u05E6\u05DE\u05E6\u05DD"), 12, Ui.MUTED, false));
    }

    private void pickClient(ClientStore cs, int r) {
        picking = true;
        eName.setText(cs.name(r));
        eName.setSelection(eName.length());
        picking = false;
        ePhone.setText(cs.firstPhone(r));
        nameHits.removeAllViews();
        for (Map.Entry<String, EditText> f : fields.entrySet())   // mandatory fields already in the card
            if (f.getValue().getText().toString().trim().isEmpty()) f.getValue().setText(prefill(cs, r, f.getKey()));
    }

    /** A field with a big microphone next to it: one tap and speak (Hebrew). */
    private View withMic(final EditText e, boolean big) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.addView(e, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView mic = Ui.text(this, "\uD83C\uDFA4", big ? 26 : 22, Theme.TEXT_PRIMARY, false);
        mic.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(dp(30));
        g.setStroke(dp(1), Theme.HAIRLINE);
        mic.setBackground(g);
        mic.setOnClickListener(v -> dictate(e));
        int sz = dp(big ? 60 : 50);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(sz, sz);
        ml.setMarginStart(dp(8));
        r.addView(mic, ml);
        return r;
    }

    private void dictate(EditText target) {
        voiceTarget = target;
        try { startActivityForResult(ListenActivity.intent(this, T.t("\u05D3\u05D1\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5\u2026")), REQ_VOICE); }
        catch (Exception x) { Toast.makeText(this, T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), Toast.LENGTH_LONG).show(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FULL) {   // back from the full form: saved there -> done; "back to the quick screen" -> continue here
            if (res == RESULT_OK) { finish(); return; }
            if (data != null && data.hasExtra("desc")) desc.setText(data.getStringExtra("desc"));
            return;
        }
        if (req != REQ_VOICE || res != RESULT_OK || data == null || voiceTarget == null) return;
        java.util.ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        if (r == null || r.isEmpty()) return;
        String cur = voiceTarget.getText().toString().trim();
        voiceTarget.setText(cur.isEmpty() ? r.get(0) : cur + " " + r.get(0));
        if (voiceTarget == eName) { picking = false; showNameHits(true); }
        voiceTarget.setSelection(voiceTarget.getText().length());
    }

    /** After the subject: on to the request \u2013 scrolled into view, and the microphone opens right away when it is empty. */
    private void next() {
        if (scroll == null || step2 == null) return;
        scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, step2.getTop() - dp(8))));
        if (desc.getText().toString().trim().isEmpty()) scroll.postDelayed(() -> dictate(desc), 350);
    }

    private TextView label(String s) {
        TextView v = Ui.text(this, s, 15, Theme.MINT, true);
        v.setPadding(0, dp(14), 0, dp(6));
        return v;
    }

    /** The HOT subject -> the provider called HOT (unless one was chosen by hand). */
    private void autoProvider() {
        if (provTouched || topic < 0) return;
        prov = -1;
        if (TOPICS[topic][1].contains("\u05D4\u05D5\u05D8")) for (int i = 0; i < pnames.size(); i++) {
            String n = pnames.get(i).toLowerCase(java.util.Locale.ROOT);
            if (n.contains("\u05D4\u05D5\u05D8") || n.contains("hot")) { prov = i; break; }
        }
    }

    private void paint() {
        for (int i = 0; i < pchips.size(); i++) {   // index 0 is "no provider"
            boolean sel = i - 1 == prov;
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(sel ? Theme.MINT : Theme.SURFACE_RAISED);
            g.setCornerRadius(dp(14));
            g.setStroke(dp(1), Theme.HAIRLINE);
            pchips.get(i).setBackground(g);
            pchips.get(i).setTextColor(sel ? Theme.ON_MINT : Theme.TEXT_PRIMARY);
        }
        if (provHead != null) provHead.setText((provList != null && provList.getVisibility() == View.VISIBLE ? "\u25B4 " : "\u25BE ")
                + "\uD83E\uDD1D " + T.t("\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA: ") + (prov >= 0 ? pnames.get(prov) : T.t("\u05DC\u05DC\u05D0 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)")));
        for (int i = 0; i < chips.size(); i++) {
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(i == topic ? Theme.MINT : Theme.SURFACE_RAISED);
            g.setCornerRadius(dp(16));
            g.setStroke(dp(1), Theme.HAIRLINE);
            chips.get(i).setBackground(g);
            chips.get(i).setTextColor(i == topic ? Theme.ON_MINT : Theme.TEXT_PRIMARY);
        }
    }

    /** What the client card already has for this detail (by its column title). */
    private String prefill(ClientStore s, int row, String k) {
        if (s == null || row < 0 || row >= s.rows.size()) return "";
        if (k.startsWith("col:")) {
            int col = s.headers.indexOf(k.substring(4));
            List<String> r0 = s.rows.get(row);
            return col >= 0 && col < r0.size() ? r0.get(col).trim() : "";
        }
        String[] words;
        switch (k) {
            case "site": words = new String[]{"\u05DB\u05EA\u05D5\u05D1\u05EA", "\u05D0\u05EA\u05E8", "\u05D1\u05D9\u05EA", "\u05DE\u05D2\u05E8\u05E9", "\u05E9\u05DB\u05D5\u05E0\u05D4", "address"}; break;
            case "email": words = new String[]{"\u05DE\u05D9\u05D9\u05DC", "mail", "\u05D3\u05D5\u05D0"}; break;
            case "sub": words = new String[]{"\u05DE\u05E0\u05D5\u05D9", "\u05DE\u05E1' \u05DC\u05E7\u05D5\u05D7", "\u05DE\u05E1\u05E4\u05E8 \u05DC\u05E7\u05D5\u05D7", "subscriber"}; break;
            default: return "";
        }
        List<String> r = s.rows.get(row);
        for (int c = 0; c < s.headers.size() && c < r.size(); c++) {
            String h = s.headers.get(c).toLowerCase(java.util.Locale.ROOT);
            for (String w : words) if (h.contains(w) && !r.get(c).trim().isEmpty()) return r.get(c).trim();
        }
        return "";
    }

    private void create() {
        if (eName != null) {
            name = eName.getText().toString().trim();
            phone = ePhone.getText().toString().trim();
            if (name.isEmpty() && phone.isEmpty()) { Toast.makeText(this, T.t("\u05DE\u05D9 \u05D4\u05DC\u05E7\u05D5\u05D7?"), Toast.LENGTH_SHORT).show(); return; }
            try {
                ClientStore cs = Data.get(this);
                int r = phone.isEmpty() ? -1 : cs.find(phone);
                if (r < 0 && !name.isEmpty()) for (int i = 0; i < cs.rows.size(); i++) if (cs.name(i).equalsIgnoreCase(name)) { r = i; break; }
                if (r >= 0) { if (name.isEmpty()) name = cs.name(r); if (phone.isEmpty()) phone = cs.firstPhone(r); }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        if (topic < 0) { Toast.makeText(this, T.t("\u05D1\u05D7\u05E8 \u05D1\u05DE\u05D4 \u05DE\u05D3\u05D5\u05D1\u05E8"), Toast.LENGTH_SHORT).show(); return; }
        String d = desc.getText().toString().trim();
        List<String> mand = mandatory(this);
        String[] nm = fieldNames();
        if (d.isEmpty() && mand.contains("desc") && !askBot.isChecked()) { Toast.makeText(this, T.t("\u05DB\u05EA\u05D5\u05D1 \u05DE\u05D4 \u05D4\u05D1\u05E7\u05E9\u05D4"), Toast.LENGTH_SHORT).show(); return; }
        final List<String> missing = new ArrayList<>();
        if (d.isEmpty() && mand.contains("desc")) missing.add(nm[1]);
        StringBuilder lines = new StringBuilder();
        String email = "", equip = "";
        String mac = "";
        for (Map.Entry<String, EditText> f : fields.entrySet()) {
            String v = f.getValue().getText().toString().trim();
            String lb = labelOf(this, f.getKey());
            if (v.isEmpty()) { missing.add(lb); continue; }
            if ("email".equals(f.getKey())) email = v;
            else if ("equip".equals(f.getKey())) equip = v;
            else if ("mac".equals(f.getKey())) mac = v;
            else lines.append("\n").append("\u2022 ").append(lb).append(": ").append(v);
        }
        final String[] tp = TOPICS[topic];
        ensureCategory(tp[1]);
        final TicketDb.Ticket t = new TicketDb.Ticket();
        t.clientName = name;
        t.clientPhone = phone;
        String sub = T.t(tp[0]).replaceAll("^\\S+\\s", "");
        t.title = sub + (d.isEmpty() ? "" : " \u2013 " + (d.length() > 50 ? d.substring(0, 50) + "\u2026" : d));
        t.description = (d.isEmpty() ? sub : d) + lines;
        t.category = tp[1];
        t.equipment = equip;
        t.mac = mac;
        if (prov >= 0) t.provider = pnames.get(prov);
        t.assignee = assignee;
        final long id = TicketDb.get(this).save(t);
        if (!assignee.isEmpty()) TicketDb.get(this).addNote(id, T.t("\u05E9\u05D5\u05D9\u05DA \u05DC\u05D0\u05D9\u05E9 \u05D4\u05E6\u05D5\u05D5\u05EA ") + assignee);
        saveToCard();
        if (!email.isEmpty()) CallLogger.prefs(this).edit().putString("tmail_" + id, email).apply();
        TicketDb.get(this).addNote(id, "\uD83D\uDCDE " + T.t("\u05E0\u05E4\u05EA\u05D7\u05D4 \u05DE\u05E9\u05D9\u05D7\u05D4 \u2013 ") + T.t(tp[0]) + (missing.isEmpty() ? "" : "\n" + T.t("\u05D7\u05E1\u05E8: ") + String.join(", ", missing)));
        final boolean tech = "1".equals(tp[2]);
        if (tech) followupToday(this, t, id);
        if (!missing.isEmpty() && askBot.isChecked()) {
            if (ClientStore.mobile(phone)) askClient(getApplicationContext(), id, missing);
            else Toast.makeText(this, T.t("\u26A0\uFE0F \u05D0\u05D9\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7 \u05DE\u05E1\u05E4\u05E8 \u05E0\u05D9\u05D9\u05D3 \u2013 \u05D4\u05D1\u05E7\u05E9\u05D4 \u05DC\u05D4\u05E9\u05DC\u05DE\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD \u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7\u05D4"), Toast.LENGTH_LONG).show();
        }
        boolean provTpl = prov >= 0 && !Templates.ofProvider(this, pnames.get(prov)).isEmpty();
        if ((!tech || provTpl) && Sync.on()) {   // office: the template for the provider, prepared for approval
            status.setText("\u23F3 " + T.t("\u05DE\u05DB\u05D9\u05DF \u05D0\u05EA \u05D4\u05EA\u05D1\u05E0\u05D9\u05EA \u05D4\u05DE\u05EA\u05D0\u05D9\u05DE\u05D4\u2026"));
            TplSuggest.check(this, id, false, ok -> runOnUiThread(() -> openTicket(id)));
        } else openTicket(id);
    }

    private void paintAssignee() {
        if (assignTv == null) return;
        assignTv.setText("\uD83D\uDC77 " + (assignee.isEmpty() ? T.t("\u05E9\u05D9\u05D9\u05DA \u05DC\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)") : T.t("\u05D0\u05D7\u05E8\u05D0\u05D9: ") + assignee + "  \u270E"));
    }

    /**
     * Details of \uD83D\uDDC4\uFE0F Access columns typed here go into the client's card (the list from Access / Excel) \u2013 and from there
     * to Access with the usual "export to Access". A caller who is not in the list is added as a new client.
     */
    private void saveToCard() {
        try {
            ClientStore cs = Data.get(this);
            int r = phone.isEmpty() ? -1 : cs.find(phone);
            if (r < 0 && !name.isEmpty()) for (int i = 0; i < cs.rows.size(); i++) if (cs.name(i).equalsIgnoreCase(name)) { r = i; break; }
            java.util.Map<Integer, String> vals = new java.util.LinkedHashMap<>();
            for (Map.Entry<String, EditText> f : fields.entrySet()) {
                if (!f.getKey().startsWith("col:")) continue;
                int col = cs.headers.indexOf(f.getKey().substring(4));
                String v = f.getValue().getText().toString().trim();
                if (col >= 0 && !v.isEmpty()) vals.put(col, v);
            }
            if (r >= 0) {
                boolean changed = false;
                for (Map.Entry<Integer, String> e : vals.entrySet()) {
                    List<String> row = cs.rows.get(r);
                    String old = e.getKey() < row.size() ? row.get(e.getKey()) : "";
                    if (!e.getValue().equals(old)) { cs.setCell(r, e.getKey(), e.getValue()); changed = true; }
                }
                if (!changed) return;
                Data.recordEdit(this, Data.identity(cs, r));
            } else {
                if (name.isEmpty() || cs.headers.isEmpty()) return;
                List<String> nv = new ArrayList<>();
                for (int i = 0; i < cs.headers.size(); i++) nv.add("");
                nv.set(cs.nameCol, name);
                if (!phone.isEmpty() && !cs.phoneCols.isEmpty()) nv.set(cs.phoneCols.get(0), phone);
                for (Map.Entry<Integer, String> e : vals.entrySet()) nv.set(e.getKey(), e.getValue());
                int nr = cs.setRow(-1, nv);
                Data.recordEdit(this, Data.identity(cs, nr));
            }
            Data.saveEdits(this);
            Toast.makeText(this, "\uD83D\uDDC4\uFE0F " + (r >= 0 ? T.t("\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7 \u05E2\u05D5\u05D3\u05DB\u05DF") : T.t("\u05E0\u05D5\u05E1\u05E3 \u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9 \u05DC\u05E8\u05E9\u05D9\u05DE\u05D4")) + T.t(" \u2013 \u05D9\u05E2\u05D1\u05D5\u05E8 \u05DC-Access \u05D1\u05D9\u05D9\u05E6\u05D5\u05D0"), Toast.LENGTH_LONG).show();
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private void openTicket(long id) {
        if (isFinishing()) return;
        startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, id));
        finish();
    }

    private void ensureCategory(String cat) {
        List<String> cs = Categories.list(this);
        if (!cs.contains(cat)) { cs.add(Math.max(0, cs.size() - 1), cat); Categories.save(this, cs); }
    }

    /** A follow-up for today without an hour: a task linked to the ticket, without an alarm. */
    static void followupToday(Context c, TicketDb.Ticket t, long id) {
        Tasks.Task k = new Tasks.Task();
        k.title = "\uD83D\uDD14 " + T.t("\u05DE\u05E2\u05E7\u05D1: #") + id + " " + t.title;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 0);
        k.dueAt = cal.getTimeInMillis();
        k.remind = false;
        k.ticketId = id;
        k.client = t.clientName;
        k.phone = t.clientPhone;
        Tasks.save(c, k);
        TicketDb.get(c).addNote(id, "\uD83D\uDD14 " + T.t("\u05E0\u05D5\u05E1\u05E4\u05D4 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DE\u05E2\u05E7\u05D1 \u05DC\u05D4\u05D9\u05D5\u05DD (\u05D1\u05DC\u05D9 \u05E9\u05E2\u05D4)"));
    }

    /** The bot (business WhatsApp number) asks the client for what is missing; the answers come back to the ticket's notes. */
    static void askClient(final Context c, final long id, final List<String> missing) { askClient(c, id, missing, null); }

    /** The ticket screen showing this ticket refreshes (and offers my own WhatsApp) as soon as the result is known. */
    interface AskListener { void askResult(long id); }
    static volatile java.lang.ref.WeakReference<AskListener> askListener;
    static final String ASK_PENDING = "askpend_";

    /**
     * Asks the client in WhatsApp for the missing details. Through the bot when the ticket is in the cloud; the server's answer
     * (sent / why not) is checked and written on the ticket. When the bot cannot send (no bot, the client has not written in
     * 24 hours and the message template is not approved, a technician's own ticket...) the request is kept for the ticket:
     * the ticket screen offers to send it from my own WhatsApp at once, and a notification does the same when I am elsewhere
     * (sent by itself when automatic sending is on). Nothing fails silently, and nothing depends on the notification alone.
     */
    static void askClient(final Context c, final long id, final List<String> missing, final String intro) {
        final String text = AskClientText.request(intro, id, missing);
        TicketDb.get(c).addNote(id, "\u23F3 " + T.t("\u05E9\u05D5\u05DC\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05E9\u05D4 \u05DC\u05D4\u05E9\u05DC\u05DE\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD: ") + String.join(", ", missing));
        done(id);
        new Thread(() -> {
            String why;
            try {
                String doc = "";
                boolean cloud = Sync.on() && Cloud.user() != null;
                if (cloud) {
                    TicketDb.Ticket t = TicketDb.get(c).load(id);
                    if (t != null) try { Sync.ticketChanged(t); } catch (Throwable ignored) { Err.log(ignored); }   // make sure it is in the cloud
                    doc = Sync.cloudDoc("t", id);
                    if (AskClientText.waitForCloud(true, !doc.isEmpty(), Sync.admin()))
                        for (int i = 0; i < 40 && doc.isEmpty(); i++) { Thread.sleep(1500); doc = Sync.cloudDoc("t", id); }
                }
                if (doc.isEmpty()) why = AskClientText.reason(cloud ? "nocloud" : "offline");
                else {
                    Map<String, Object> m = new HashMap<>();
                    m.put("text", text);
                    m.put("by", Cloud.user().getUid());
                    m.put("byName", Sync.myName());
                    m.put("time", System.currentTimeMillis());
                    com.google.firebase.firestore.DocumentReference r = com.google.android.gms.tasks.Tasks.await(
                            Cloud.col("tickets").document(doc).collection("waOut").add(m), 1, java.util.concurrent.TimeUnit.MINUTES);
                    // the server writes back what happened
                    String st = "";
                    for (int i = 0; i < 30 && st.isEmpty(); i++) {
                        Thread.sleep(2000);
                        com.google.firebase.firestore.DocumentSnapshot d = com.google.android.gms.tasks.Tasks.await(r.get(com.google.firebase.firestore.Source.SERVER), 20, java.util.concurrent.TimeUnit.SECONDS);
                        st = d.getString("status") == null ? "" : d.getString("status");
                    }
                    if ("sent".equals(st)) {
                        TicketDb.get(c).addNote(id, "\uD83D\uDCE4 " + T.t("\u05E0\u05E9\u05DC\u05D7\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05E9\u05D4 \u05DC\u05D4\u05E9\u05DC\u05DE\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05D1\u05D5\u05D8): ") + String.join(", ", missing));
                        done(id);
                        return;
                    }
                    why = AskClientText.reason(st);
                }
            } catch (Exception e) {
                why = T.t("\u05E9\u05D2\u05D9\u05D0\u05D4") + ": " + e.getMessage();
            }
            TicketDb.Ticket t = TicketDb.get(c).load(id);
            String phone = t == null ? "" : t.clientPhone;
            boolean notif = false;
            try { notif = c.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled(); } catch (Exception ignored) { Err.log(ignored); }
            TicketDb.get(c).addNote(id, "\u26A0\uFE0F " + T.t("\u05D4\u05D1\u05E7\u05E9\u05D4 \u05DC\u05D4\u05E9\u05DC\u05DE\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD \u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7\u05D4 \u05D3\u05E8\u05DA \u05D4\u05D1\u05D5\u05D8: ") + why
                    + (phone.isEmpty() ? "" : "\n" + T.t("\u05DC\u05E9\u05DC\u05D9\u05D7\u05D4 \u05DE\u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E9\u05DC\u05DA: \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D4\u05D6\u05D5 (\u05E0\u05E4\u05EA\u05D7 \u05DE\u05D9\u05D3 \u05DB\u05E9\u05D4\u05D9\u05D0 \u05E4\u05EA\u05D5\u05D7\u05D4)")
                    + (notif ? T.t(" \u05D0\u05D5 \u05DE\u05D4\u05D4\u05EA\u05E8\u05D0\u05D4.") : T.t(". \u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05E9\u05DC \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DB\u05D1\u05D5\u05D9\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF."))));
            if (!phone.isEmpty()) {
                CallLogger.prefs(c).edit().putString(ASK_PENDING + id, AskClientText.pending(phone, text, why)).apply();
                ownWhatsApp(c, id, phone, text, why);
            }
            done(id);
        }).start();
    }

    /** Tells the ticket screen (if it is showing) that the request's result is known. */
    private static void done(final long id) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            java.lang.ref.WeakReference<AskListener> w = askListener;
            AskListener l = w == null ? null : w.get();
            if (l != null) l.askResult(id);
        });
    }

    /** The fallback: a notification that opens the client's chat in my WhatsApp with the request ready. */
    static void ownWhatsApp(Context c, long id, String phone, String text, String why) {
        try {
            android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
            nm.createNotificationChannel(new android.app.NotificationChannel("askclient", T.t("\u05D1\u05E7\u05E9\u05D5\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD \u05DE\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), android.app.NotificationManager.IMPORTANCE_HIGH));
            Intent wa = WaApp.view(android.net.Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + android.net.Uri.encode(text)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (WaSendService.enabled(c)) WaSendService.arm(text, false);
            int nid = 930000 + (int) (id % 60000);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, nid, wa, android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
            nm.notify(nid, new android.app.Notification.Builder(c, "askclient").setSmallIcon(android.R.drawable.ic_menu_send)
                    .setContentTitle(T.t("\uD83D\uDCE4 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05E9\u05D4 \u05DC\u05E4\u05E8\u05D8\u05D9\u05DD \u05DE\u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E9\u05DC\u05DA?") + " #" + id)
                    .setContentText(why)
                    .setStyle(new android.app.Notification.BigTextStyle().bigText(why + "\n\n" + text))
                    .setContentIntent(pi).setAutoCancel(true)
                    .addAction(0, T.t("\uD83D\uDCE4 \u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), pi).build());
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
