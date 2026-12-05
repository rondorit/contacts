package com.clientcaller.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Create / edit a price quote: recipient, lines from the price list or free, discount, 18% VAT, send. */
public class QuoteActivity extends Activity {
    static final String EXTRA_QUOTE = "quote";
    static final String EXTRA_TICKET = "ticket";
    static final String EXTRA_MAKE_TICKET = "make_ticket";

    private QuoteDb db;
    private QuoteDb.Quote q;
    private String oldStatus;
    private EditText eTitle, eName, ePhone, eEmail, eDiscount, eValid, eNotes;
    private Spinner sStatus;
    private LinearLayout linesBox;
    private TextView totals, tFollow;
    private QuoteDictation dictation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Modules.gate(this, Modules.QUOTES)) return;
        db = QuoteDb.get(this);
        long id = getIntent().getLongExtra(EXTRA_QUOTE, 0);
        q = id > 0 ? db.load(id) : null;
        if (q == null) {
            q = new QuoteDb.Quote();
            q.issuer = Issuer.defaultId(this);
            ClientStore s = Data.get(this);
            int row = getIntent().getIntExtra(DetailActivity.EXTRA_ROW, -1);
            long ticketId = getIntent().getLongExtra(EXTRA_TICKET, 0);
            if (ticketId > 0) {
                TicketDb.Ticket t = TicketDb.get(this).load(ticketId);
                if (t != null) {
                    q.ticketId = t.id;
                    q.clientName = t.clientName;
                    q.clientPhone = t.clientPhone;
                    q.title = t.title;
                    row = t.clientPhone.isEmpty() ? -1 : s.find(t.clientPhone);
                }
            }
            if (row >= 0 && row < s.rows.size()) fillFromRow(s, row);
        }
        oldStatus = q.status;
        setTitle(q.id > 0 ? T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id : T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D7\u05D3\u05E9\u05D4"));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        box.setPadding(p, p, p, p);

        TextView head = Theme.text(this, q.id > 0 ? T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DE\u05E1' ") + q.id + "  \u2022  " + TicketDb.fmt(q.created).substring(0, 10)
                : T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D7\u05D3\u05E9\u05D4"), Theme.TITLE, Theme.TEXT_PRIMARY, 2);
        box.addView(head);
        if (q.ticketId > 0) box.addView(Ui.text(this, T.t("\u05DE\u05E7\u05D5\u05E9\u05E8\u05EA \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 #") + q.ticketId, 13, Ui.MUTED, false));
        addReplyCard(box);

        eTitle = field(box, T.t("\u05E0\u05D5\u05E9\u05D0 \u05D4\u05D4\u05E6\u05E2\u05D4"), q.title, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        label(box, T.t("\u05DC\u05DB\u05D1\u05D5\u05D3"));
        Button pick = new Button(this);
        pick.setAllCaps(false);
        pick.setText(T.t("\uD83D\uDC65 \u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4"));
        pick.setOnClickListener(v -> pickClient());
        box.addView(pick);
        eName = field(box, T.t("\u05E9\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7 / \u05D4\u05D2\u05D5\u05E3"), q.clientName, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        ePhone = field(box, T.t("\u05D8\u05DC\u05E4\u05D5\u05DF"), q.clientPhone, InputType.TYPE_CLASS_PHONE);
        eEmail = field(box, T.t("\u05DE\u05D9\u05D9\u05DC"), q.clientEmail, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);

        label(box, T.t("\u05DE\u05D0\u05EA (\u05E4\u05E8\u05D8\u05D9 \u05D4\u05DE\u05E6\u05D9\u05E2)"));
        LinearLayout issRow = new LinearLayout(this);
        tIssuer = Ui.text(this, "", 16, Ui.TEXT, false);
        issRow.addView(tIssuer, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        rowButton(issRow, T.t("\u05D1\u05D7\u05E8 \u05DE\u05E6\u05D9\u05E2"), v -> Issuer.choose(this, q.issuer.isEmpty() ? Issuer.defaultId(this) : q.issuer, pid -> {
            q.issuer = pid;
            showIssuer();
        }));
        box.addView(issRow);
        showIssuer();

        label(box, "\uD83E\uDD1D " + T.t("\u05D4\u05E4\u05E0\u05D9\u05D4 \u05DE (\u05DE\u05D3\u05E8\u05D2 \u05D5\u05DB\u05D3' \u2013 \u05E2\u05DE\u05DC\u05D4)"));
        LinearLayout refRow = new LinearLayout(this);
        tRef = Ui.text(this, "", 15, Ui.TEXT, false);
        refRow.addView(tRef, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        rowButton(refRow, T.t("\u05D1\u05D7\u05E8 \u05DE\u05E7\u05D5\u05E8"), v -> Referrals.choose(this, q.referrer, q.refPct, q.refVat, (n, pc, vat) -> {
            q.referrer = n;
            q.refPct = pc;
            q.refVat = vat;
            showRef();
            showTotals();
        }));
        box.addView(refRow);
        if (q.id == 0 && q.referrer.isEmpty()) prefillRef();
        showRef();
        LinearLayout langRow = new LinearLayout(this);
        tLang = Ui.text(this, "", 16, Ui.TEXT, false);
        langRow.addView(tLang, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        rowButton(langRow, T.t("\u05E9\u05E4\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7"), v -> T.chooseForClient(this, eName.getText().toString().trim(),
                ePhone.getText().toString().trim(), this::showLang));
        box.addView(langRow);
        showLang();

        box.addView(Ui.sectionTitle(this, T.t("\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD")));
        linesBox = new LinearLayout(this);
        linesBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(linesBox);
        LinearLayout addRow = new LinearLayout(this);
        rowButton(addRow, T.t("+ \u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF"), v -> pickFromCatalog());
        rowButton(addRow, T.t("+ \u05E4\u05E8\u05D9\u05D8 \u05D7\u05D5\u05E4\u05E9\u05D9"), v -> editLine(-1));
        box.addView(addRow);
        Button dictate = new Button(this);
        dictate.setAllCaps(false);
        dictate.setText("\uD83C\uDFA4 " + T.t("\u05D4\u05DB\u05EA\u05D1\u05EA \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05DC\u05E4\u05D9 \u05EA\u05D7\u05D5\u05DD"));
        dictate.setOnClickListener(v -> {
            if (dictation == null) dictation = new QuoteDictation(this, db, lines -> {
                q.lines.addAll(lines);
                showLines();
            });
            dictation.open();
        });
        box.addView(dictate);
        Button compareBtn = new Button(this);
        compareBtn.setAllCaps(false);
        compareBtn.setText("\uD83E\uDD16 " + T.t("\u05D4\u05E9\u05D5\u05D5\u05D0\u05EA \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05D1-AI (\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF, \u05E9\u05D5\u05E7, \u05DE\u05D3\u05E8\u05D2)"));
        compareBtn.setOnClickListener(v -> comparePrices());
        box.addView(compareBtn);

        eDiscount = field(box, T.t("\u05D4\u05E0\u05D7\u05D4 (%)"), q.discountPct > 0 ? QuoteDb.qty(q.discountPct) : "",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        eDiscount.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { showTotals(); }
        });
        totals = new TextView(this);
        totals.setTextSize(Theme.BODY);
        totals.setTextColor(Theme.TEXT_SECONDARY);
        totals.setLineSpacing(dp(4), 1f);
        totals.setPadding(dp(16), dp(16), dp(16), dp(16));
        totals.setBackground(Theme.raisedBg(this));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(12);
        box.addView(totals, tlp);

        eValid = field(box, T.t("\u05EA\u05D5\u05E7\u05E3 \u05D4\u05D4\u05E6\u05E2\u05D4 (\u05D9\u05DE\u05D9\u05DD)"), String.valueOf(q.validDays), InputType.TYPE_CLASS_NUMBER);
        eNotes = field(box, T.t("\u05D4\u05E2\u05E8\u05D5\u05EA / \u05EA\u05E0\u05D0\u05D9\u05DD"), q.notes,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        eNotes.setMinLines(2);

        label(box, T.t("\u05E1\u05D8\u05D8\u05D5\u05E1"));
        sStatus = new Spinner(this);
        ArrayAdapter<String> sa = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, QuoteDb.STATUS_HE);
        sa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sStatus.setAdapter(sa);
        sStatus.setSelection(Math.max(0, java.util.Arrays.asList(QuoteDb.STATUSES).indexOf(q.status)));
        box.addView(sStatus);

        label(box, T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05D1\u05D3\u05D5\u05E7 \u05D0\u05D9\u05E9\u05D5\u05E8"));
        tFollow = new TextView(this);
        tFollow.setTextSize(16);
        box.addView(tFollow);
        LinearLayout fRow = new LinearLayout(this);
        rowButton(fRow, T.t("\u05D1\u05E2\u05D5\u05D3 3 \u05D9\u05DE\u05D9\u05DD"), v -> followIn(3));
        rowButton(fRow, T.t("\u05D1\u05E2\u05D5\u05D3 \u05E9\u05D1\u05D5\u05E2"), v -> followIn(7));
        rowButton(fRow, T.t("\u05DC\u05DC\u05D0"), v -> {
            q.followupAt = 0;
            showFollow();
        });
        box.addView(fRow);
        showFollow();

        Button save = new Button(this);
        save.setAllCaps(false);
        save.setTextSize(18);
        save.setText(T.t("\u05E9\u05DE\u05D5\u05E8 \u05D4\u05E6\u05E2\u05D4"));
        save.setOnClickListener(v -> {
            if (persist()) {
                toast(T.t("\u05D4\u05D4\u05E6\u05E2\u05D4 \u05E0\u05E9\u05DE\u05E8\u05D4"));
                finish();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(16);
        box.addView(save, slp);

        if (q.id > 0) {
            box.addView(Ui.sectionTitle(this, T.t("\u05D1\u05D9\u05E6\u05D5\u05E2")));
            LinearLayout w = new LinearLayout(this);
            rowButton(w, T.t("\uD83D\uDEE0\uFE0F \u05E6\u05D5\u05E8 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05E9\u05D9\u05E8\u05D5\u05EA \u05DE\u05D4\u05D4\u05E6\u05E2\u05D4"), v -> makeTicket());
            if (q.ticketId > 0) rowButton(w, T.t("\uD83C\uDFAB \u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + q.ticketId, v -> openTicket(q.ticketId));
            box.addView(w);
        }
        box.addView(Ui.sectionTitle(this, T.t("\u05E9\u05DC\u05D9\u05D7\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7")));
        LinearLayout s1 = new LinearLayout(this);
        rowButton(s1, T.t("\uD83D\uDCC4 PDF \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), v -> send(true, true));
        rowButton(s1, T.t("\uD83D\uDCC4 PDF \u05D1\u05DE\u05D9\u05D9\u05DC"), v -> send(true, false));
        box.addView(s1);
        LinearLayout s2 = new LinearLayout(this);
        rowButton(s2, T.t("\uD83D\uDCAC \u05D8\u05E7\u05E1\u05D8 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), v -> send(false, true));
        rowButton(s2, T.t("\u2709\uFE0F \u05D8\u05E7\u05E1\u05D8 \u05D1\u05DE\u05D9\u05D9\u05DC"), v -> send(false, false));
        box.addView(s2);
        LinearLayout s4 = new LinearLayout(this);
        rowButton(s4, T.t("\uD83D\uDD17 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), v -> approvalLink(true));
        rowButton(s4, T.t("\uD83D\uDD17 \u05D4\u05E2\u05EA\u05E7 \u05E7\u05D9\u05E9\u05D5\u05E8"), v -> approvalLink(false));
        box.addView(s4);
        LinearLayout s5 = new LinearLayout(this);
        rowButton(s5, "\u2708\uFE0F " + T.t("PDF \u05D1\u05D8\u05DC\u05D2\u05E8\u05DD"), v -> { WaApp.telegramNext(); send(true, true); });
        rowButton(s5, "\u2708\uFE0F " + T.t("\u05D8\u05E7\u05E1\u05D8 \u05D1\u05D8\u05DC\u05D2\u05E8\u05DD"), v -> { WaApp.telegramNext(); send(false, true); });
        rowButton(s5, "\u2708\uFE0F " + T.t("\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8"), v -> { WaApp.telegramNext(); approvalLink(true); });
        box.addView(s5);
        LinearLayout s3 = new LinearLayout(this);
        rowButton(s3, T.t("\uD83D\uDC41\uFE0F \u05EA\u05E6\u05D5\u05D2\u05EA PDF"), v -> previewPdf());
        if (q.id > 0) rowButton(s3, T.t("\uD83D\uDDD1\uFE0F \u05DE\u05D7\u05E7 \u05D4\u05E6\u05E2\u05D4"), v -> new AlertDialog.Builder(this)
                .setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05E6\u05E2\u05EA \u05D4\u05DE\u05D7\u05D9\u05E8 ") + q.id + "?")
                .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d, w) -> Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id, () -> {
                    cancelReminder(this, q.id);
                    db.delete(q.id);
                    finish();
                }))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show());
        box.addView(s3);

        ScrollView sv = new ScrollView(this);
        sv.addView(Ui.wrapCard(this, box));
        setContentView(sv);
        He.rtl(this);
        showLines();
        if (getIntent().getBooleanExtra(EXTRA_MAKE_TICKET, false) && q.id > 0) {
            getIntent().removeExtra(EXTRA_MAKE_TICKET);
            makeTicket();
        }
    }

    // ------------------------------------------------------------------ client reply / service ticket

    /** Shows the client's approval/decline reply (WhatsApp or email) with a shortcut back to the conversation. */
    private void addReplyCard(LinearLayout box) {
        if (q.id == 0) return;
        org.json.JSONObject r = QuoteApprovals.reply(this, q.id);
        if (r == null) return;
        String status = r.optString("status");
        String said = r.optString("said");
        boolean ok = "Approved".equals(status);
        boolean mail = (said.startsWith("\u05D1\u05DE\u05D9\u05D9\u05DC") || said.startsWith(T.t("\u05D1\u05DE\u05D9\u05D9\u05DC: ").trim()));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(8), dp(12), dp(8));
        card.setBackground(Theme.shape(ok ? Theme.MINT_CONTAINER : Theme.SURFACE_RAISED, Theme.R_FIELD, this));
        android.graphics.drawable.GradientDrawable replyBg = (android.graphics.drawable.GradientDrawable) card.getBackground();
        if (!ok) replyBg.setStroke(dp(1), Theme.DANGER);
        card.addView(Theme.text(this, (ok ? T.t("\u2705 \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D0\u05D9\u05E9\u05E8") : T.t("\u274C \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D3\u05D7\u05D4")) + (mail ? T.t(" \u05D1\u05DE\u05D9\u05D9\u05DC") : T.t(" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"))
                + "  \u2022  " + TicketDb.fmt(r.optLong("t")), Theme.BODY, Theme.TEXT_PRIMARY, 2));
        String words = said.replaceFirst("^(\u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4|\u05D1\u05DE\u05D9\u05D9\u05DC|On WhatsApp|By email):\\s*", "");
        card.addView(Theme.body(this, "\u201E" + words + "\u201C", Theme.TEXT_PRIMARY));
        Button open = new Button(this);
        open.setAllCaps(false);
        open.setText(mail ? T.t("\u2709\uFE0F \u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05DE\u05D9\u05D9\u05DC") : T.t("\uD83D\uDCAC \u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05E9\u05D9\u05D7\u05D4 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
        open.setOnClickListener(v -> openReply(mail));
        card.addView(open);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        box.addView(card, lp);
    }

    private void openReply(boolean mail) {
        try {
            if (mail) {
                String subj = T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id;
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://mail.google.com/mail/u/0/#search/"
                        + Uri.encode("subject:\"" + subj + "\"")));
                i.setPackage("com.google.android.gm");
                try {
                    startActivity(i);
                } catch (Exception e) {
                    Intent g = getPackageManager().getLaunchIntentForPackage("com.google.android.gm");
                    if (g == null) throw e;
                    startActivity(g);
                    toast(T.t("\u05D7\u05E4\u05E9 \u05D1-Gmail: ") + subj);
                }
            } else {
                String ph = ePhone.getText().toString().trim();
                if (ph.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF \u05D1\u05D4\u05E6\u05E2\u05D4")); return; }
                startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(ph))));
            }
        } catch (Exception e) {
            toast(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E4\u05EA\u05D5\u05D7: ") + e.getMessage());
        }
    }

    private void openTicket(long id) {
        startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, id));
    }

    /** Builds a service ticket from the quote (client, title, items, total) and links them. */
    private void makeTicket() {
        if (!"Approved".equals(QuoteDb.STATUSES[sStatus.getSelectedItemPosition()])) {
            new AlertDialog.Builder(this)
                    .setMessage(T.t("\u05D4\u05D4\u05E6\u05E2\u05D4 \u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0 \u05E1\u05D5\u05DE\u05E0\u05D4 \u05DB\u05DE\u05D0\u05D5\u05E9\u05E8\u05EA. \u05DC\u05E1\u05DE\u05DF \u05D0\u05D5\u05EA\u05D4 \u05DB\"\u05D0\u05D5\u05E9\u05E8\u05D4\" \u05D5\u05DC\u05D9\u05E6\u05D5\u05E8 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05E9\u05D9\u05E8\u05D5\u05EA?"))
                    .setPositiveButton(T.t("\u05E1\u05DE\u05DF \u05D5\u05E6\u05D5\u05E8"), (d, w) -> {
                        sStatus.setSelection(java.util.Arrays.asList(QuoteDb.STATUSES).indexOf("Approved"));
                        makeTicketNow();
                    })
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .show();
            return;
        }
        if (q.ticketId > 0) {
            new AlertDialog.Builder(this)
                    .setMessage(T.t("\u05D4\u05D4\u05E6\u05E2\u05D4 \u05DB\u05D1\u05E8 \u05DE\u05E7\u05D5\u05E9\u05E8\u05EA \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 #") + q.ticketId + ".")
                    .setPositiveButton(T.t("\u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4"), (d, w) -> openTicket(q.ticketId))
                    .setNeutralButton(T.t("\u05E6\u05D5\u05E8 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05D7\u05D3\u05E9"), (d, w) -> makeTicketNow())
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .show();
            return;
        }
        makeTicketNow();
    }

    private void makeTicketNow() {
        if (!persist()) return;
        TicketDb tdb = TicketDb.get(this);
        TicketDb.Ticket t = new TicketDb.Ticket();
        t.clientName = q.clientName;
        t.clientPhone = q.clientPhone;
        t.title = T.t("\u05D1\u05D9\u05E6\u05D5\u05E2 \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id + (q.title.isEmpty() ? "" : " - " + q.title);
        StringBuilder d = new StringBuilder();
        d.append(T.t("\u05DC\u05E4\u05D9 \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ")).append(q.id).append(T.t(" \u05E9\u05D0\u05D5\u05E9\u05E8\u05D4"));
        org.json.JSONObject r = QuoteApprovals.reply(this, q.id);
        if (r != null && "Approved".equals(r.optString("status"))) d.append(" (").append(TicketDb.fmt(r.optLong("t"))).append(")");
        d.append(T.t(".\n\n\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05DC\u05D1\u05D9\u05E6\u05D5\u05E2:\n"));
        for (QuoteDb.Line l : q.lines) {
            d.append("\u2022 ").append(l.name);
            if (l.qty != 1) d.append(" \u00D7 ").append(QuoteDb.qty(l.qty));
            d.append('\n');
        }
        d.append(T.t("\n\u05E1\u05D4\"\u05DB \u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\"\u05DE: ")).append(QuoteDb.money(q.total()));
        if (!q.notes.isEmpty()) d.append(T.t("\n\n\u05D4\u05E2\u05E8\u05D5\u05EA: ")).append(q.notes);
        t.description = d.toString();
        long oldTicket = q.ticketId;
        tdb.save(t);
        tdb.addNote(t.id, T.t("\u05E0\u05E4\u05EA\u05D7 \u05DE\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id + " (" + QuoteDb.money(q.total()) + ")");
        if (oldTicket > 0) tdb.addNote(oldTicket, T.t("\u05E0\u05E4\u05EA\u05D7 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05D1\u05D9\u05E6\u05D5\u05E2 #") + t.id + T.t(" \u05DC\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id);
        q.ticketId = t.id;
        db.save(q);
        toast(T.t("\u05E0\u05E4\u05EA\u05D7 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05E9\u05D9\u05E8\u05D5\u05EA #") + t.id);
        openTicket(t.id);
        finish();
    }

    private TextView tIssuer, tLang, tRef;

    private void showRef() {
        if (tRef == null) return;
        tRef.setText(q.referrer.isEmpty() ? "\u2014 " + T.t("\u05DC\u05DC\u05D0 \u05D4\u05E4\u05E0\u05D9\u05D4") : "\uD83E\uDD1D " + q.referrer + "  \u00B7  " + QuoteDb.qty(q.refPct) + "%"
                + (q.refVat ? " " + T.t("\u05DB\u05D5\u05DC\u05DC \u05DE\u05E2\"\u05DE") : "") + (q.refPaid > 0 ? "  \u00B7  \u2713 " + T.t("\u05E9\u05D5\u05DC\u05DD") : ""));
    }

    /** A new quote for a client who came from a source before: the same source and its default %. */
    private void prefillRef() {
        String src = Referrals.forClient(this, q.clientName, q.clientPhone);
        if (src.isEmpty()) return;
        Referrals.Src s = Referrals.find(this, src);
        q.referrer = src;
        q.refPct = s == null ? 0 : s.pct;
        q.refVat = s != null && s.vat;
    }

    /** Language of the PDF and messages for this client. */
    private void showLang() {
        String l = T.ofClient(this, eName.getText().toString().trim(), ePhone.getText().toString().trim());
        tLang.setText("\uD83C\uDF10 " + T.label(l));
    }

    private void showIssuer() {
        Issuer.Profile p = Issuer.forQuote(this, q);
        tIssuer.setText("\uD83E\uDDFE " + p.label());
    }

    private void fillFromRow(ClientStore s, int row) {
        q.clientName = s.name(row);
        q.clientPhone = s.firstPhone(row);
        for (String v : s.rows.get(row)) {
            if (v.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) { q.clientEmail = v.trim(); break; }
        }
    }

    // ------------------------------------------------------------------ recipient

    private void pickClient() {
        final ClientStore s = Data.get(this);
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(dp(16), dp(8), dp(16), 0);
        final EditText search = new EditText(this);
        search.setHint(T.t("\uD83D\uDD0D \u05D7\u05D9\u05E4\u05D5\u05E9"));
        lay.addView(search);
        final ListView lv = new ListView(this);
        final List<Integer> shown = new ArrayList<>();
        final ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        lv.setAdapter(ad);
        lay.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360)));
        final Runnable filter = () -> {
            shown.clear();
            ad.clear();
            for (int r : s.search(search.getText().toString())) {
                if (shown.size() >= 200) break;
                shown.add(r);
                ad.add(s.name(r) + "   " + s.firstPhone(r));
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence x, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { filter.run(); }
        });
        filter.run();
        final AlertDialog dlg = new AlertDialog.Builder(this).setTitle(T.t("\u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7")).setView(lay)
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        lv.setOnItemClickListener((parent, view, pos, id) -> {
            fillFromRow(s, shown.get(pos));
            eName.setText(q.clientName);
            if (tLang != null) showLang();
            ePhone.setText(q.clientPhone);
            eEmail.setText(q.clientEmail);
            if (q.referrer.isEmpty()) { prefillRef(); showRef(); showTotals(); }
            dlg.dismiss();
        });
        dlg.show();
    }

    // ------------------------------------------------------------------ lines

    private void showLines() {
        linesBox.removeAllViews();
        for (int i = 0; i < q.lines.size(); i++) {
            final int idx = i;
            QuoteDb.Line l = q.lines.get(i);
            LinearLayout card = Ui.rowCard(this, (i + 1) + ". " + l.name,
                    QuoteDb.qty(l.qty) + " \u00D7 " + QuoteDb.money(l.price) + " = " + QuoteDb.money(l.total()),
                    "", 0, v -> editLine(idx));
            card.setBackground(Theme.raisedBg(this));
            card.setElevation(0);
            linesBox.addView(card, Ui.cardParams(this));
        }
        if (q.lines.isEmpty()) linesBox.addView(Ui.text(this, T.t("  \u05E2\u05D3\u05D9\u05D9\u05DF \u05D0\u05D9\u05DF \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD"), 14, Ui.MUTED, false));
        showTotals();
    }

    private double discountValue() {
        try {
            return Math.max(0, Math.min(100, Double.parseDouble(eDiscount.getText().toString().trim())));
        } catch (Exception e) {
            return 0;
        }
    }

    private void showTotals() {
        if (totals == null) return;
        q.discountPct = discountValue();
        StringBuilder sb = new StringBuilder();
        sb.append(T.t("\u05E1\u05DB\u05D5\u05DD \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE: ")).append(QuoteDb.money(q.subtotal()));
        if (q.discountPct > 0) sb.append(T.t("\n\u05D4\u05E0\u05D7\u05D4 ")).append(QuoteDb.qty(q.discountPct)).append("%: -").append(QuoteDb.money(q.discount()));
        sb.append(T.t("\n\u05DE\u05E2\"\u05DE 18%: ")).append(QuoteDb.money(q.vat()));
        if (!q.referrer.isEmpty() && q.refPct > 0)
            sb.append("\n\uD83E\uDD1D ").append(T.t("\u05E2\u05DE\u05DC\u05D4 \u05DC")).append(q.referrer).append(" (").append(QuoteDb.qty(q.refPct)).append("%): ").append(QuoteDb.money(q.commission()))
                    .append(T.t(" \u00B7 \u05E0\u05D8\u05D5 \u05DC\u05DA: ")).append(QuoteDb.money(QuoteDb.round(q.net() - q.commission())));
        String breakdown = sb.toString();
        String hero = T.t("\u05E1\u05D4\"\u05DB \u05DC\u05EA\u05E9\u05DC\u05D5\u05DD: ") + QuoteDb.money(q.total());
        android.text.SpannableStringBuilder sp = new android.text.SpannableStringBuilder(breakdown + "\n\n" + hero);
        int start = breakdown.length() + 2;
        sp.setSpan(new android.text.style.RelativeSizeSpan(1.87f), start, sp.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, sp.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new android.text.style.ForegroundColorSpan(Theme.MINT), start, sp.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        totals.setText(sp);
    }

    private void editLine(final int idx) {
        final QuoteDb.Line l = idx >= 0 ? q.lines.get(idx) : new QuoteDb.Line();
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(dp(16), dp(8), dp(16), 0);
        final EditText name = field(lay, T.t("\u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05E4\u05E8\u05D9\u05D8 / \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA"), l.name, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        final EditText qty = field(lay, T.t("\u05DB\u05DE\u05D5\u05EA"), QuoteDb.qty(l.qty), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText price = field(lay, T.t("\u05DE\u05D7\u05D9\u05E8 \u05DC\u05D9\u05D7\u05D9\u05D3\u05D4 \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE (\u20AA)"), l.price == 0 ? "" : QuoteDb.qty(l.price),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        lay.setLayoutDirection(T.dir());
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(idx >= 0 ? T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05E4\u05E8\u05D9\u05D8") : T.t("\u05E4\u05E8\u05D9\u05D8 \u05D7\u05D3\u05E9"))
                .setView(lay)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    l.name = name.getText().toString().trim();
                    l.qty = parse(qty.getText().toString(), 1);
                    l.price = parse(price.getText().toString(), 0);
                    if (l.name.isEmpty()) {
                        toast(T.t("\u05D7\u05E1\u05E8 \u05EA\u05D9\u05D0\u05D5\u05E8"));
                        return;
                    }
                    if (idx < 0) q.lines.add(l);
                    showLines();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (idx >= 0) b.setNeutralButton(T.t("\u05D4\u05E1\u05E8"), (d, w) -> {
            q.lines.remove(idx);
            showLines();
        });
        b.show();
    }

    private static final int REQ_COMPARE = 7741;

    /** The quote's lines to the project AI in compare mode: your price, the market and Midrag per line; the chosen prices come back. */
    private void comparePrices() {
        if (q.lines.isEmpty()) {
            toast(T.t("\u05D4\u05D5\u05E1\u05E3 \u05E7\u05D5\u05D3\u05DD \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05DC\u05D4\u05E6\u05E2\u05D4 (\u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF, \u05D7\u05D5\u05E4\u05E9\u05D9 \u05D0\u05D5 \u05D1\u05D4\u05DB\u05EA\u05D1\u05D4)"));
            return;
        }
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            for (QuoteDb.Line l : q.lines) a.put(new org.json.JSONObject().put("name", l.name).put("qty", l.qty).put("price", l.price));
        } catch (Exception ignored) { }
        try {
            startActivityForResult(new Intent(this, ProjectQuoteActivity.class)
                    .putExtra(ProjectQuoteActivity.EXTRA_LINES, a.toString())
                    .putExtra(ProjectQuoteActivity.EXTRA_TITLE, eTitle.getText().toString().trim())
                    .putExtra(ProjectQuoteActivity.EXTRA_CLIENT, eName.getText().toString().trim()), REQ_COMPARE);
        } catch (Exception e) {
            toast(String.valueOf(e.getMessage()));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_COMPARE) {
            if (res != RESULT_OK || data == null) return;
            int n = 0;
            try {
                org.json.JSONArray a = new org.json.JSONArray(data.getStringExtra(ProjectQuoteActivity.EXTRA_RESULT));
                for (int i = 0; i < a.length(); i++) {
                    org.json.JSONObject o = a.getJSONObject(i);
                    int idx = o.optInt("i", -1);
                    double price = o.optDouble("price", 0);
                    if (idx >= 0 && idx < q.lines.size()) {
                        if (price > 0 && Math.abs(q.lines.get(idx).price - price) >= 0.005) { q.lines.get(idx).price = price; n++; }
                    }
                }
            } catch (Exception ignored) { }
            showLines();
            toast(n == 0 ? T.t("\u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DC\u05D0 \u05D4\u05E9\u05EA\u05E0\u05D5") : n + T.t(" \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05E2\u05D5\u05D3\u05DB\u05E0\u05D5 \u05D1\u05D4\u05E6\u05E2\u05D4"));
            return;
        }
        if (dictation != null) dictation.onResult(req, res, data);
    }

    static double parse(String s, double def) {
        try {
            return Double.parseDouble(s.replace("\u20AA", "").replace(",", "").trim());
        } catch (Exception e) {
            return def;
        }
    }

    private void pickFromCatalog() {
        final List<QuoteDb.Item> items = db.catalog();
        if (items.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setMessage(T.t("\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF \u05E8\u05D9\u05E7. \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05DC\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF?"))
                    .setPositiveButton(T.t("\u05E4\u05EA\u05D7 \u05DE\u05D7\u05D9\u05E8\u05D5\u05DF"), (d, w) -> startActivity(new Intent(this, CatalogActivity.class)))
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .show();
            return;
        }
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(dp(16), dp(8), dp(16), 0);
        final EditText search = new EditText(this);
        search.setHint(T.t("\uD83D\uDD0D \u05D7\u05D9\u05E4\u05D5\u05E9 \u05D1\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF"));
        lay.addView(search);
        final ListView lv = new ListView(this);
        final List<QuoteDb.Item> shown = new ArrayList<>();
        final ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        lv.setAdapter(ad);
        lay.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360)));
        final Runnable filter = () -> {
            String f = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            shown.clear();
            ad.clear();
            for (QuoteDb.Item it : items) {
                if (!f.isEmpty() && !(it.name + " " + it.category).toLowerCase(Locale.ROOT).contains(f)) continue;
                shown.add(it);
                ad.add(it.name + "   " + QuoteDb.money(it.price) + (it.unit.isEmpty() ? "" : " / " + it.unit));
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence x, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { filter.run(); }
        });
        filter.run();
        final AlertDialog dlg = new AlertDialog.Builder(this).setTitle(T.t("\u05D1\u05D7\u05E8 \u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF")).setView(lay)
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).create();
        lv.setOnItemClickListener((parent, view, pos, id) -> {
            QuoteDb.Item it = shown.get(pos);
            QuoteDb.Line l = new QuoteDb.Line();
            l.name = it.name + (it.unit.isEmpty() ? "" : " (" + it.unit + ")");
            l.price = it.price;
            l.qty = 1;
            q.lines.add(l);
            showLines();
            toast(T.t("\u05E0\u05D5\u05E1\u05E3: ") + it.name);
        });
        dlg.show();
    }

    // ------------------------------------------------------------------ follow-up

    private void followIn(int days) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, days);
        c.set(Calendar.HOUR_OF_DAY, 9);
        c.set(Calendar.MINUTE, 0);
        q.followupAt = c.getTimeInMillis();
        showFollow();
    }

    private void showFollow() {
        tFollow.setText(q.followupAt == 0 ? T.t("\u05DC\u05DC\u05D0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA") : TicketDb.fmt(q.followupAt));
    }

    static void scheduleReminder(Context c, QuoteDb.Quote q) {
        try {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            PendingIntent pi = reminderIntent(c, q.id);
            am.cancel(pi);
            if (q.isOpen() && q.followupAt > System.currentTimeMillis()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, q.followupAt, pi);
            }
        } catch (Exception ignored) { }
    }

    static void cancelReminder(Context c, long id) {
        try {
            c.getSystemService(AlarmManager.class).cancel(reminderIntent(c, id));
        } catch (Exception ignored) { }
    }

    private static PendingIntent reminderIntent(Context c, long id) {
        Intent i = new Intent(c, FollowupReceiver.class).setAction(FollowupReceiver.ACTION_QUOTE).putExtra(EXTRA_QUOTE, id);
        return PendingIntent.getBroadcast(c, 200000 + (int) id, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // ------------------------------------------------------------------ save / send

    private boolean persist() {
        q.title = eTitle.getText().toString().trim();
        q.clientName = eName.getText().toString().trim();
        q.clientPhone = ePhone.getText().toString().trim();
        q.clientEmail = eEmail.getText().toString().trim();
        q.discountPct = discountValue();
        q.validDays = (int) parse(eValid.getText().toString(), 30);
        q.notes = eNotes.getText().toString().trim();
        q.status = QuoteDb.STATUSES[sStatus.getSelectedItemPosition()];
        if (q.clientName.isEmpty()) {
            toast(T.t("\u05D7\u05E1\u05E8 \u05E9\u05DD \u05DC\u05E7\u05D5\u05D7"));
            return false;
        }
        boolean isNew = q.id == 0;
        db.save(q);
        Referrals.remember(this, q.clientName, q.clientPhone, q.referrer);
        if (q.ticketId > 0 && (isNew || !q.status.equals(oldStatus))) {
            TicketDb.get(this).addNote(q.ticketId, T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id + ": " + QuoteDb.statusHe(q.status)
                    + " (" + QuoteDb.money(q.total()) + ")");
        }
        oldStatus = q.status;
        scheduleReminder(this, q);
        return true;
    }

    private void previewPdf() {
        if (!persist()) return;
        QuoteTr.ensure(this, q, this::previewPdfNow);
    }

    private void previewPdfNow() {
        try {
            File f;
            String prevLang = T.begin(T.ofClient(this, q.clientName, q.clientPhone));
            try { f = QuotePdf.build(this, QuoteTr.apply(this, q)); } finally { T.end(prevLang); }
            Uri u = FilesProvider.uriFor(f);
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Exception e) {
            toast(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05D4\u05E6\u05D9\u05D2: ") + e.getMessage());
        }
    }

    private void send(boolean pdf, boolean whatsapp) {
        if (!persist()) return;
        if (q.lines.isEmpty()) {
            toast(T.t("\u05D0\u05D9\u05DF \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05D1\u05D4\u05E6\u05E2\u05D4"));
            return;
        }
        String phone = q.clientPhone;
        String email = q.clientEmail;
        if (whatsapp && phone.isEmpty()) {
            toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7"));
            return;
        }
        if (!whatsapp && email.isEmpty()) {
            toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05D9\u05D9\u05DC \u05DC\u05DC\u05E7\u05D5\u05D7"));
            return;
        }
        if ("Draft".equals(q.status)) {
            q.status = "Sent";
            sStatus.setSelection(1);
            if (q.followupAt == 0) {
                followIn(7);
            }
            persist();
        }
        QuoteTr.ensure(this, q, () -> sendNow(pdf, whatsapp, phone, email));
    }

    private void sendNow(boolean pdf, boolean whatsapp, String phone, String email) {
        String prevLang = T.begin(T.ofClient(this, q.clientName, q.clientPhone));
        QuoteDb.Quote q = QuoteTr.apply(this, this.q);   // the content in the client's language, when translated
        String subject = T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id + (q.title.isEmpty() ? "" : " - " + q.title);
        String body = QuoteDb.text(this, q);
        try {
            if (pdf) {
                File f = QuotePdf.build(this, q);
                Uri u = FilesProvider.uriFor(f);
                String caption = T.t("\u05E9\u05DC\u05D5\u05DD ") + q.clientName + T.t(", \u05DE\u05E6\u05D5\u05E8\u05E4\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id
                        + T.t(". \u05E1\u05D4\"\u05DB \u05DC\u05EA\u05E9\u05DC\u05D5\u05DD: ") + QuoteDb.money(q.total())
                        + T.t(".\n\u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 \u05D4\u05D4\u05E6\u05E2\u05D4 \u05D0\u05E4\u05E9\u05E8 \u05E4\u05E9\u05D5\u05D8 \u05DC\u05D4\u05E9\u05D9\u05D1: \"\u05DE\u05D0\u05E9\u05E8/\u05EA\".");
                Intent i = new Intent(Intent.ACTION_SEND).setType("application/pdf")
                        .putExtra(Intent.EXTRA_STREAM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri("", u));
                if (whatsapp) {
                    i.putExtra(Intent.EXTRA_TEXT, caption);
                    i.putExtra("jid", DetailActivity.whatsAppNumber(phone) + "@s.whatsapp.net");
                    boolean sent;
                    try { startActivity(WaApp.send(new Intent(i))); sent = true; } catch (Exception e) { sent = false; }
                    if (!sent) {
                        startActivity(Intent.createChooser(i, T.t("\u05E9\u05DC\u05D9\u05D7\u05EA \u05D4\u05E6\u05E2\u05EA \u05D4\u05DE\u05D7\u05D9\u05E8")));
                    }
                } else {
                    i.putExtra(Intent.EXTRA_EMAIL, new String[]{email})
                            .putExtra(Intent.EXTRA_SUBJECT, subject)
                            .putExtra(Intent.EXTRA_TEXT, caption + "\n\n" + Issuer.signature(Issuer.of(this, q)));
                    // A mailto selector together with an attachment fails on some phones ("No apps can perform this action"),
                    // so open an email app directly, and fall back to the regular share sheet.
                    if (!startWith(i, "com.google.android.gm") && !startWith(i, "com.samsung.android.email.provider")
                            && !startWith(i, "com.microsoft.office.outlook")) {
                        startActivity(Intent.createChooser(i, T.t("\u05E9\u05DC\u05D9\u05D7\u05EA \u05D4\u05E6\u05E2\u05EA \u05D4\u05DE\u05D7\u05D9\u05E8")));
                    }
                }
            } else if (whatsapp) {
                startActivity(WaApp.view(Uri.parse("https://wa.me/"
                        + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(body))));
            } else {
                TicketActivity.openEmail(this, email, "", subject, body);
            }
            T.end(prevLang);
            if (q.ticketId > 0) TicketDb.get(this).addNote(q.ticketId, T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 ") + q.id + T.t(" \u05E0\u05E9\u05DC\u05D7\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7")
                    + (whatsapp ? T.t(" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") : T.t(" \u05D1\u05DE\u05D9\u05D9\u05DC")) + (pdf ? " (PDF)" : ""));
        } catch (Exception e) {
            toast(T.t("\u05D4\u05E9\u05DC\u05D9\u05D7\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage());
        } finally {
            T.end(prevLang);
        }
    }

    private boolean startWith(Intent i, String pkg) {
        try {
            Intent x = new Intent(i).setPackage(pkg);
            startActivity(x);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ helpers

    private void label(LinearLayout box, String text) {
        TextView l = Theme.label(this, text, Theme.TEXT_SECONDARY);
        l.setPadding(0, dp(12), 0, 0);
        box.addView(l);
    }

    private EditText field(LinearLayout box, String label, String value, int type) {
        label(box, label);
        EditText e = new EditText(this);
        e.setInputType(type);
        e.setText(value);
        box.addView(e);
        return e;
    }

    /** Online approval: the client opens the link and taps "approve" / "decline"; the status updates here. */
    private void approvalLink(boolean whatsapp) {
        if (!persist()) return;
        if (q.lines.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05D1\u05D4\u05E6\u05E2\u05D4")); return; }
        if (!Sync.on()) { toast(T.t("\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 \u05D3\u05D5\u05E8\u05E9 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF (\u2601\uFE0F \u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA)")); return; }
        if ("Draft".equals(q.status)) {
            q.status = "Sent";
            sStatus.setSelection(1);
            if (q.followupAt == 0) followIn(7);
            persist();
        }
        QuoteTr.ensure(this, q, () -> approvalLinkNow(whatsapp));
    }

    private void approvalLinkNow(boolean whatsapp) {
        String prevLang = T.begin(T.ofClient(this, this.q.clientName, this.q.clientPhone));
        QuoteDb.Quote q = QuoteTr.apply(this, this.q);
        String url = Sync.quoteLink(this, q);
        String msg;
        try {
        msg = T.t("\u05E9\u05DC\u05D5\u05DD ") + q.clientName + T.t(",\n\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 #") + q.id + (q.title.isEmpty() ? "" : " \u2013 " + q.title)
                + T.t("\n\u05E1\u05D4\"\u05DB ") + QuoteDb.money(q.total()) + T.t("\n\u05DC\u05E6\u05E4\u05D9\u05D9\u05D4 \u05D5\u05DC\u05D0\u05D9\u05E9\u05D5\u05E8: ") + url;
        } finally {
            T.end(prevLang);
        }
        if (whatsapp && !q.clientPhone.isEmpty()) {
            startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(q.clientPhone) + "?text=" + Uri.encode(msg))));
        } else {
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("quote", msg));
            toast(T.t("\u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05D4\u05D5\u05E2\u05EA\u05E7"));
        }
    }

    private void rowButton(LinearLayout row, String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setOnClickListener(l);
        row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
