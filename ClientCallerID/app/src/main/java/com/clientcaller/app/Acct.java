package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * \uD83E\uDDFE Invoices & basic bookkeeping. The documents are issued by Morning (Green Invoice) - software registered with the
 * Tax Authority that also asks for the allocation number (\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05D9\u05E9\u05E8\u05D0\u05DC). The phone never holds the API key: it writes a
 * request to orgs/{org}/invReq and the server (functions: invReq) answers on the same document.
 */
final class Acct {
    private Acct() { }

    static final int T_INVOICE = 305, T_INV_RECEIPT = 320, T_DEAL = 300, T_RECEIPT = 400, T_CREDIT = 330;
    /** The types offered for a new document (a receipt / credit are made from an existing document). */
    static final int[] NEW_TYPES = {T_INV_RECEIPT, T_INVOICE, T_DEAL};
    static final int[] PAY = {4, 1, 3, 2, 10, 11};
    static final String[] PAY_HE = {"\uD83C\uDFE6 \u05D4\u05E2\u05D1\u05E8\u05D4 \u05D1\u05E0\u05E7\u05D0\u05D9\u05EA", "\uD83D\uDCB5 \u05DE\u05D6\u05D5\u05DE\u05DF", "\uD83D\uDCB3 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05D0\u05E9\u05E8\u05D0\u05D9", "\uD83E\uDDFE \u05E6'\u05E7", "\uD83D\uDCF1 \u05D1\u05D9\u05D8 / \u05E4\u05D9\u05D9\u05D1\u05D5\u05E7\u05E1", "\u05D0\u05D7\u05E8"};

    static String typeName(long t) {
        if (t == T_INVOICE) return T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA \u05DE\u05E1");
        if (t == T_INV_RECEIPT) return T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA \u05DE\u05E1 / \u05E7\u05D1\u05DC\u05D4");
        if (t == T_DEAL) return T.t("\u05D7\u05E9\u05D1\u05D5\u05DF \u05E2\u05E1\u05E7\u05D4");
        if (t == T_RECEIPT) return T.t("\u05E7\u05D1\u05DC\u05D4");
        if (t == T_CREDIT) return T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA \u05D6\u05D9\u05DB\u05D5\u05D9");
        return String.valueOf(t);
    }

    static String typeIcon(long t) {
        if (t == T_RECEIPT) return "\uD83D\uDCB5";
        if (t == T_CREDIT) return "\u21A9\uFE0F";
        if (t == T_DEAL) return "\uD83D\uDCC4";
        return "\uD83E\uDDFE";
    }

    /** The module is open for this user and the team cloud is on (the documents go through the server). */
    static boolean available(Context c) {
        return Sync.on() && Modules.on(c, Modules.ACCT);
    }

    static boolean manager() {
        return Cloud.isOwner() || Sync.admin();
    }

    static String errHe(String e) {
        String s = String.valueOf(e);
        if (s.contains("permission")) return T.t("\u05D0\u05D9\u05DF \u05DC\u05DA \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05DE\u05D5\u05D3\u05D5\u05DC \u05D4\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA (\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05DE\u05E0\u05D4\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA)");
        if (s.contains("not_connected")) return T.t("\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2 \u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 \u2013 \u2699\uFE0F \u05D7\u05D9\u05D1\u05D5\u05E8 \u05D1\u05DE\u05E1\u05DA \u05D4\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA");
        if (s.startsWith("auth")) return T.t("\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2 \u05D3\u05D7\u05D4 \u05D0\u05EA \u05D4\u05DE\u05E4\u05EA\u05D7 \u2013 \u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05DE\u05E4\u05EA\u05D7 \u05D4-API \u05D5\u05D0\u05EA \u05D4\u05E1\u05D1\u05D9\u05D1\u05D4 (\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA / \u05D0\u05DE\u05D9\u05EA\u05D9)");
        if (s.contains("no_client")) return T.t("\u05D7\u05E1\u05E8 \u05E9\u05DD \u05DC\u05E7\u05D5\u05D7");
        if (s.contains("no_lines")) return T.t("\u05D0\u05D9\u05DF \u05E9\u05D5\u05E8\u05D5\u05EA \u05E2\u05DD \u05DE\u05D7\u05D9\u05E8");
        if (s.contains("no_amount")) return T.t("\u05D7\u05E1\u05E8 \u05E1\u05DB\u05D5\u05DD");
        if (s.contains("missing_key")) return T.t("\u05D7\u05E1\u05E8 \u05DE\u05D6\u05D4\u05D4 \u05D0\u05D5 \u05E1\u05D5\u05D3 \u05E9\u05DC \u05D4\u05DE\u05E4\u05EA\u05D7");
        if (s.contains("timeout")) return T.t("\u05D4\u05E9\u05E8\u05EA \u05DC\u05D0 \u05E2\u05E0\u05D4 \u05D1\u05D6\u05DE\u05DF \u2013 \u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05D4\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8 \u05D5\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1");
        if (s.contains("ai_not_configured")) return T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E7\u05D1\u05DC\u05D5\u05EA \u05D1-AI \u05DC\u05D0 \u05DE\u05D5\u05D2\u05D3\u05E8\u05EA \u05D1\u05E9\u05E8\u05EA");
        if (s.startsWith("morning")) return T.t("\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2 \u05D4\u05D7\u05D6\u05D9\u05E8 \u05E9\u05D2\u05D9\u05D0\u05D4: ") + s.substring(s.indexOf(':') + 1).trim();
        return s;
    }

    interface Done {
        void ok(DocumentSnapshot d);
        void err(String e);
    }

    /** Sends a request to the server and waits for its answer (up to 90 seconds). */
    static void request(String op, Map<String, Object> m, final Done cb) {
        if (Cloud.user() == null) { cb.err("permission"); return; }
        m.put("op", op);
        m.put("by", Cloud.user().getUid());
        m.put("at", System.currentTimeMillis());
        final DocumentReference ref = Cloud.col("invReq").document();
        final ListenerRegistration[] reg = new ListenerRegistration[1];
        final boolean[] fin = {false};
        final Handler h = new Handler(Looper.getMainLooper());
        final Runnable timeout = () -> {
            if (fin[0]) return;
            fin[0] = true;
            if (reg[0] != null) reg[0].remove();
            cb.err("timeout");
        };
        ref.set(m).addOnSuccessListener(x -> {
            reg[0] = ref.addSnapshotListener((d, e) -> {
                if (fin[0] || d == null || !d.exists() || d.getString("status") == null) return;
                fin[0] = true;
                h.removeCallbacks(timeout);
                if (reg[0] != null) reg[0].remove();
                if ("done".equals(d.getString("status"))) cb.ok(d); else cb.err(String.valueOf(d.getString("error")));
                ref.delete();
            });
            h.postDelayed(timeout, 90000);
        }).addOnFailureListener(e -> { fin[0] = true; cb.err(String.valueOf(e.getMessage())); });
    }

    // ------------------------------------------------------------------ issuing

    /** What a new document starts from (a quote, a ticket, an open invoice, or nothing). */
    static final class Draft {
        String name = "", phone = "", email = "", taxId = "", title = "", remarks = "", srcKind = "", srcId = "", linked = "";
        double discountPct, amount;
        /** 0 = the user chooses (invoice-receipt / invoice / deal account); else a fixed type (receipt / credit). */
        int fixedType;
        final List<QuoteDb.Line> lines = new ArrayList<>();

        static Draft of(QuoteDb.Quote q) {
            Draft d = new Draft();
            d.name = q.clientName;
            d.phone = q.clientPhone;
            d.email = q.clientEmail;
            d.title = q.title;
            d.discountPct = q.discountPct;
            d.srcKind = "quote";
            d.srcId = String.valueOf(q.id);
            d.lines.addAll(q.lines);
            return d;
        }
    }

    private static EditText field(Activity a, LinearLayout box, String label, String value, int type) {
        box.addView(Ui.text(a, label, 13, Theme.TEXT_SECONDARY, false));
        EditText e = new EditText(a);
        e.setText(value == null ? "" : value);
        e.setInputType(type);
        Ui.styleField(e);
        box.addView(e);
        return e;
    }

    private static double num(EditText e) {
        try { return Double.parseDouble(e.getText().toString().replace(",", "").replace("\u20AA", "").trim()); } catch (Exception x) { return 0; }
    }

    /** The issue form: type, payment, client (and tax id for the allocation number), lines / amount, remarks. */
    static void issue(final Activity a, final Draft dr, final Runnable after) {
        if (!available(a)) {
            Toast.makeText(a, Sync.on() ? T.t("\u05DE\u05D5\u05D3\u05D5\u05DC \u05D4\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05DC\u05D0 \u05E4\u05EA\u05D5\u05D7 \u05E2\u05D1\u05D5\u05E8\u05DA") : T.t("\u05D4\u05E4\u05E7\u05EA \u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05D3\u05D5\u05E8\u05E9\u05EA \u05D0\u05EA \u05E2\u05E0\u05DF \u05D4\u05E6\u05D5\u05D5\u05EA"), Toast.LENGTH_LONG).show();
            return;
        }
        final int p = Ui.dp(a, 16);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p / 2, p, 0);

        final int[] types = dr.fixedType != 0 ? new int[]{dr.fixedType} : NEW_TYPES;
        final Spinner type = new Spinner(a);
        String[] tn = new String[types.length];
        for (int i = 0; i < types.length; i++) tn[i] = typeIcon(types[i]) + " " + typeName(types[i]);
        type.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, tn));
        Ui.styleSpinner(type);
        box.addView(Ui.text(a, T.t("\u05E1\u05D5\u05D2 \u05D4\u05DE\u05E1\u05DE\u05DA"), 13, Theme.TEXT_SECONDARY, false));
        box.addView(type);

        final TextView payL = Ui.text(a, T.t("\u05D0\u05DE\u05E6\u05E2\u05D9 \u05EA\u05E9\u05DC\u05D5\u05DD"), 13, Theme.TEXT_SECONDARY, false);
        final Spinner pay = new Spinner(a);
        String[] pn = new String[PAY_HE.length];
        for (int i = 0; i < PAY_HE.length; i++) pn[i] = T.t(PAY_HE[i]);
        pay.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, pn));
        Ui.styleSpinner(pay);
        box.addView(payL);
        box.addView(pay);

        final EditText name = field(a, box, T.t("\u05DC\u05E7\u05D5\u05D7"), dr.name, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText phone = field(a, box, T.t("\u05D8\u05DC\u05E4\u05D5\u05DF"), dr.phone, InputType.TYPE_CLASS_PHONE);
        String mail = dr.email;
        if ((mail == null || mail.isEmpty()) && dr.name != null && !dr.name.isEmpty()) {
            try { mail = ClientPick.contactEmail(a, dr.name, dr.phone); } catch (Exception ignored) { Err.log(ignored); }
        }
        final EditText email = field(a, box, T.t("\u05DE\u05D9\u05D9\u05DC (\u05DC\u05E9\u05DC\u05D9\u05D7\u05EA \u05D4\u05DE\u05E1\u05DE\u05DA)"), mail, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        final EditText tax = field(a, box, T.t("\u05D7.\u05E4. / \u05E2.\u05DE. \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 (\u05DC\u05E2\u05E1\u05E7 \u2013 \u05E0\u05D3\u05E8\u05E9 \u05DC\u05DE\u05E1\u05E4\u05E8 \u05D4\u05E7\u05E6\u05D0\u05D4)"), dr.taxId, InputType.TYPE_CLASS_NUMBER);

        final boolean hasLines = !dr.lines.isEmpty();
        final EditText title = field(a, box, T.t("\u05EA\u05D9\u05D0\u05D5\u05E8"), dr.title, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        final EditText amount;
        final CheckBox incl = new CheckBox(a);
        final TextView sum = Ui.text(a, "", 15, Theme.TEXT_PRIMARY, true);
        if (hasLines) {
            StringBuilder sb = new StringBuilder();
            for (QuoteDb.Line l : dr.lines) sb.append("\u2022 ").append(l.name).append("  ").append(QuoteDb.qty(l.qty)).append(" \u00D7 ").append(QuoteDb.money(l.price)).append('\n');
            box.addView(Ui.text(a, sb.toString().trim(), 13, Theme.TEXT_SECONDARY, false));
            amount = null;
        } else {
            amount = field(a, box, dr.fixedType == T_RECEIPT ? T.t("\u05E1\u05DB\u05D5\u05DD \u05E9\u05D4\u05EA\u05E7\u05D1\u05DC (\u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\"\u05DE)") : T.t("\u05E1\u05DB\u05D5\u05DD"), dr.amount > 0 ? QuoteDb.qty(dr.amount) : "",
                    InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        }
        incl.setText(T.t("\u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DB\u05D5\u05DC\u05DC\u05D9\u05DD \u05DE\u05E2\"\u05DE"));
        if (dr.fixedType != T_RECEIPT) box.addView(incl);
        box.addView(sum);
        final EditText remarks = field(a, box, T.t("\u05D4\u05E2\u05E8\u05D5\u05EA \u05D1\u05DE\u05E1\u05DE\u05DA"), dr.remarks, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);

        final Runnable calc = () -> {
            int t = types[type.getSelectedItemPosition()];
            boolean payment = t == T_INV_RECEIPT || t == T_RECEIPT;
            payL.setVisibility(payment ? View.VISIBLE : View.GONE);
            pay.setVisibility(payment ? View.VISIBLE : View.GONE);
            if (t == T_RECEIPT) { sum.setText(T.t("\u05E1\u05D4\"\u05DB \u05E7\u05D1\u05DC\u05D4: ") + QuoteDb.money(amount == null ? dr.amount : num(amount))); return; }
            double gross = 0;
            if (hasLines) for (QuoteDb.Line l : dr.lines) gross += l.total();
            else gross = num(amount);
            gross = gross * (1 - dr.discountPct / 100.0);
            double net = incl.isChecked() ? gross / (1 + QuoteDb.VAT) : gross;
            net = QuoteDb.round(net);
            double vat = QuoteDb.round(net * QuoteDb.VAT);
            sum.setText(T.t("\u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE ") + QuoteDb.money(net) + (dr.discountPct > 0 ? T.t(" (\u05D0\u05D7\u05E8\u05D9 \u05D4\u05E0\u05D7\u05D4 ") + QuoteDb.qty(dr.discountPct) + "%)" : "")
                    + "\n" + T.t("\u05DE\u05E2\"\u05DE ") + QuoteDb.money(vat) + "   \u00B7   " + T.t("\u05E1\u05D4\"\u05DB ") + QuoteDb.money(net + vat));
        };
        type.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) { calc.run(); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        incl.setOnCheckedChangeListener((b, on) -> calc.run());
        if (amount != null) amount.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { calc.run(); }
        });
        calc.run();

        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        Theme.applyRtl(sv);
        final AlertDialog dlg = new AlertDialog.Builder(a).setTitle("\uD83E\uDDFE " + (dr.fixedType != 0 ? typeName(dr.fixedType) : T.t("\u05D4\u05E4\u05E7\u05EA \u05DE\u05E1\u05DE\u05DA")))
                .setView(sv)
                .setPositiveButton(T.t("\u05D4\u05E4\u05E7"), null)
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final int t = types[type.getSelectedItemPosition()];
            String n = name.getText().toString().trim();
            if (n.isEmpty()) { name.setError(T.t("\u05D7\u05E1\u05E8 \u05E9\u05DD \u05DC\u05E7\u05D5\u05D7")); return; }
            String taxId = tax.getText().toString().replaceAll("\\D", "");
            if (!taxId.isEmpty() && taxId.length() != 9) { tax.setError(T.t("9 \u05E1\u05E4\u05E8\u05D5\u05EA")); return; }
            final Map<String, Object> m = new HashMap<>();
            m.put("type", t);
            Map<String, Object> c = new HashMap<>();
            c.put("name", n);
            c.put("phone", phone.getText().toString().trim());
            c.put("email", email.getText().toString().trim());
            c.put("taxId", taxId);
            m.put("client", c);
            m.put("title", title.getText().toString().trim());
            m.put("remarks", remarks.getText().toString().trim());
            m.put("vatIncluded", incl.isChecked());
            m.put("discountPct", dr.discountPct);
            m.put("payType", PAY[pay.getSelectedItemPosition()]);
            m.put("lang", "en".equals(T.lang()) ? "en" : "he");
            if (!dr.linked.isEmpty()) m.put("linked", dr.linked);
            if (!dr.srcKind.isEmpty()) {
                Map<String, Object> src = new HashMap<>();
                src.put("kind", dr.srcKind);
                src.put("id", dr.srcId);
                m.put("src", src);
            }
            List<Map<String, Object>> lines = new ArrayList<>();
            if (hasLines) {
                for (QuoteDb.Line l : dr.lines) {
                    Map<String, Object> lm = new HashMap<>();
                    lm.put("name", l.name);
                    lm.put("qty", l.qty);
                    lm.put("price", l.price);
                    lines.add(lm);
                }
            } else {
                double am = num(amount);
                if (am <= 0) { amount.setError(T.t("\u05D7\u05E1\u05E8 \u05E1\u05DB\u05D5\u05DD")); return; }
                if (t == T_RECEIPT) m.put("amount", am);
                else {
                    Map<String, Object> lm = new HashMap<>();
                    String desc = title.getText().toString().trim();
                    lm.put("name", desc.isEmpty() ? T.t("\u05E9\u05D9\u05E8\u05D5\u05EA") : desc);
                    lm.put("qty", 1);
                    lm.put("price", am);
                    lines.add(lm);
                }
            }
            m.put("lines", lines);
            dlg.dismiss();
            String what = typeName(t) + T.t(" \u05DC\u05DC\u05E7\u05D5\u05D7 ") + n + "\n" + sum.getText();
            new AlertDialog.Builder(a).setTitle(T.t("\u05DC\u05D4\u05E4\u05D9\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5?"))
                    .setMessage(what + "\n\n" + T.t("\u05DE\u05E1\u05DE\u05DA \u05E9\u05D4\u05D5\u05E4\u05E7 \u05DC\u05D0 \u05E0\u05DE\u05D7\u05E7 \u2013 \u05EA\u05D9\u05E7\u05D5\u05DF \u05E0\u05E2\u05E9\u05D4 \u05D1\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA \u05D6\u05D9\u05DB\u05D5\u05D9."))
                    .setPositiveButton(T.t("\uD83E\uDDFE \u05D4\u05E4\u05E7"), (d2, w2) -> send(a, m, after))
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
        }));
        dlg.show();
    }

    private static void send(final Activity a, Map<String, Object> m, final Runnable after) {
        final ProgressDialog pd = ProgressDialog.show(a, null, T.t("\u05DE\u05E4\u05D9\u05E7 \u05D1\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2\u2026"), true, false);
        request("issue", m, new Done() {
            @Override public void ok(DocumentSnapshot d) {
                if (a.isFinishing()) return;
                pd.dismiss();
                @SuppressWarnings("unchecked") Map<String, Object> inv = (Map<String, Object>) d.get("inv");
                if (after != null) after.run();
                if (inv != null) done(a, inv);
            }
            @Override public void err(String e) {
                if (a.isFinishing()) return;
                pd.dismiss();
                new AlertDialog.Builder(a).setTitle(T.t("\u05D4\u05D4\u05E4\u05E7\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4")).setMessage(errHe(e)).setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
            }
        });
    }

    static String s(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        return v == null ? "" : String.valueOf(v);
    }

    static double d(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        return v instanceof Number ? ((Number) v).doubleValue() : 0;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> client(Map<String, Object> inv) {
        Object c = inv.get("client");
        return c instanceof Map ? (Map<String, Object>) c : new HashMap<>();
    }

    /** After issuing: number, total and how to send it. */
    static void done(final Activity a, final Map<String, Object> inv) {
        long t = (long) d(inv, "type");
        String msg = typeName(t) + " " + s(inv, "num") + "\n" + T.t("\u05DC\u05E7\u05D5\u05D7: ") + s(client(inv), "name") + "\n" + T.t("\u05E1\u05D4\"\u05DB: ") + QuoteDb.money(Math.abs(d(inv, "total")))
                + (s(inv, "alloc").isEmpty() ? "" : "\n" + T.t("\u05DE\u05E1\u05E4\u05E8 \u05D4\u05E7\u05E6\u05D0\u05D4: ") + s(inv, "alloc"))
                + ("sandbox".equals(s(inv, "env")) ? "\n\n" + T.t("\u26A0\uFE0F \u05E1\u05D1\u05D9\u05D1\u05EA \u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u2013 \u05D4\u05DE\u05E1\u05DE\u05DA \u05D0\u05D9\u05E0\u05D5 \u05D0\u05DE\u05D9\u05EA\u05D9") : "");
        new AlertDialog.Builder(a).setTitle("\u2705 " + T.t("\u05D4\u05D5\u05E4\u05E7"))
                .setMessage(msg)
                .setItems(new String[]{T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), T.t("\u2709\uFE0F \u05E9\u05DC\u05D7 \u05D1\u05DE\u05D9\u05D9\u05DC"), T.t("\uD83D\uDCC4 \u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05DE\u05E1\u05DE\u05DA")}, (dd, w) -> {
                    if (w == 0) whatsapp(a, inv, false);
                    else if (w == 1) email(a, inv);
                    else open(a, inv);
                })
                .setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    static void open(Activity a, Map<String, Object> inv) {
        String u = s(inv, "url");
        if (u.isEmpty()) { Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05DE\u05E1\u05DE\u05DA \u2013 \u05E4\u05EA\u05D7 \u05D0\u05D5\u05EA\u05D5 \u05D1\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2"), Toast.LENGTH_LONG).show(); return; }
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { Toast.makeText(a, String.valueOf(e.getMessage()), Toast.LENGTH_SHORT).show(); }
    }

    static String text(Map<String, Object> inv, boolean remind) {
        long t = (long) d(inv, "type");
        String head = remind
                ? T.t("\u05E9\u05DC\u05D5\u05DD, \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D9\u05D3\u05D9\u05D3\u05D5\u05EA\u05D9\u05EA: ") + typeName(t) + " " + s(inv, "num") + T.t(" \u05E2\u05DC \u05E1\u05DA ") + QuoteDb.money(Math.abs(d(inv, "total"))) + T.t(" \u05E2\u05D3\u05D9\u05D9\u05DF \u05E4\u05EA\u05D5\u05D7\u05D4 \u05DC\u05EA\u05E9\u05DC\u05D5\u05DD.")
                : T.t("\u05E9\u05DC\u05D5\u05DD, \u05DE\u05E6\u05D5\u05E8\u05E4\u05EA ") + typeName(t) + " " + s(inv, "num") + T.t(" \u05E2\u05DC \u05E1\u05DA ") + QuoteDb.money(Math.abs(d(inv, "total"))) + ".";
        String u = s(inv, "url");
        return head + (u.isEmpty() ? "" : "\n" + u) + "\n" + T.t("\u05EA\u05D5\u05D3\u05D4!");
    }

    static void whatsapp(Activity a, Map<String, Object> inv, boolean remind) {
        String ph = s(client(inv), "phone");
        String txt = text(inv, remind);
        try {
            Uri u = Uri.parse("https://wa.me/" + (ph.isEmpty() ? "" : DetailActivity.whatsAppNumber(ph)) + "?text=" + Uri.encode(txt));
            a.startActivity(WaApp.view(u));
            mark(inv, "whatsapp");
        } catch (Exception e) { Toast.makeText(a, String.valueOf(e.getMessage()), Toast.LENGTH_SHORT).show(); }
    }

    static void email(Activity a, Map<String, Object> inv) {
        String to = s(client(inv), "email");
        Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(to)))
                .putExtra(Intent.EXTRA_SUBJECT, typeName((long) d(inv, "type")) + " " + s(inv, "num"))
                .putExtra(Intent.EXTRA_TEXT, text(inv, false));
        try { a.startActivity(i); mark(inv, "email"); } catch (Exception e) { Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05DE\u05D9\u05D9\u05DC"), Toast.LENGTH_SHORT).show(); }
    }

    private static void mark(Map<String, Object> inv, String how) {
        String id = s(inv, "mid");
        if (id.isEmpty() || !manager()) return;
        Map<String, Object> u = new HashMap<>();
        u.put("sentAt", System.currentTimeMillis());
        u.put("sentTo", how);
        Cloud.col("invoices").document(id).update(u);
    }

    /** From a service ticket: one line (the ticket title), the amount is typed in the form. */
    static void fromTicket(Activity a, TicketDb.Ticket t) {
        Draft d = new Draft();
        d.name = t.clientName;
        d.phone = t.clientPhone;
        d.title = t.title;
        d.srcKind = "ticket";
        d.srcId = String.valueOf(t.id);
        issue(a, d, null);
    }
}
