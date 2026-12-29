package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/** Create or edit one service ticket. */
public class TicketActivity extends Activity implements ExtraContacts.Prep {
    static final String EXTRA_TICKET = "ticket";
    static final String EXTRA_NAME = "client_name";
    static final String EXTRA_PHONE = "client_phone";
    static final String EXTRA_DESC = "description";
    static final String EXTRA_TITLE_NEW = "new_title";
    static final String EXTRA_SUMMARY = "send_summary";
    static final String EXTRA_EQUIP = "equipment";
    static final String EXTRA_MAC = "mac";
    static final String EXTRA_FROM_QUICK = "from_quick";
    static final String EXTRA_CLOSE = "close_now";   // from "My list": tick = close this ticket, by the usual way

    private TicketDb db;
    private TicketDb.Ticket t;
    private String oldStatus;
    private EditText eClient, ePhone, eTitle, eDesc, eEquip, eMac, eOutsource, eNote;
    private LinearLayout monBox;   // the monitoring of the ticket's client / MAC

    /** The monitoring section follows what is typed now (the client and the MAC may have just been chosen). */
    private void monRefresh() {
        if (monBox == null || eClient == null) return;
        MonClient.showForTicket(this, monBox, eClient.getText().toString().trim(), ePhone == null ? "" : ePhone.getText().toString().trim(),
                eMac == null ? "" : eMac.getText().toString().trim());
    }

    /** Straight into the monitoring, searched for the ticket's MAC (else its client). */
    private void monOpen() {
        String find = MonLogic.ticketFind(eMac == null ? "" : eMac.getText().toString(), eClient == null ? "" : eClient.getText().toString());
        if (find.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05E7\u05D5\u05D7 \u05D0\u05D5 MAC \u05DC\u05D7\u05E4\u05E9 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8")); return; }
        startActivity(MonitorActivity.search(this, find));
    }
    // the form's landmarks for the jump bar, and the folded "more actions"
    private View jHistory, jPhotos, jWork, jActions;
    private ScrollView formScroll;
    private EditText eEmail;
    private Spinner sStatus, sPriority, sCategory;
    private TextView tFollow;
    private LinearLayout history;
    private Spinner sProvider;
    private TextView tAssignee;
    private Spinner sOutStatus;
    private final java.util.List<String> providerNames = new java.util.ArrayList<>();
    /** More providers in the ticket and "update by WhatsApp" to a group / each person. */
    private TicketPeople people;
    private long followupAt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Modules.gate(this, Modules.TICKETS)) return;
        db = TicketDb.get(this);
        long id = getIntent().getLongExtra(EXTRA_TICKET, 0);
        t = id > 0 ? db.load(id) : null;
        if (t == null) {
            t = new TicketDb.Ticket();
            int row = getIntent().getIntExtra(DetailActivity.EXTRA_ROW, -1);
            ClientStore s = Data.get(this);
            if (row >= 0 && row < s.rows.size()) {
                t.clientName = s.name(row);
                t.clientPhone = s.firstPhone(row);
                java.util.List<String> m = excelMacs(t.clientName, t.clientPhone);
                if (m.size() == 1) t.mac = m.get(0);
            } else {
                String n = getIntent().getStringExtra(EXTRA_NAME);
                String ph = getIntent().getStringExtra(EXTRA_PHONE);
                if (n != null) t.clientName = n;
                if (ph != null) t.clientPhone = ph;
                // A name only (e.g. a shared WhatsApp chat): take the client's row from the Excel list.
                if (n != null && !n.isEmpty()) {
                    int r = CallPopup.findClientRow(this, n);
                    if (r >= 0 && r < s.rows.size()) {
                        t.clientName = s.name(r);
                        if (t.clientPhone == null || t.clientPhone.isEmpty()) t.clientPhone = s.firstPhone(r);
                    }
                }
            }
        }
        if (t.id == 0 && getIntent().getStringExtra(EXTRA_EQUIP) != null) t.equipment = getIntent().getStringExtra(EXTRA_EQUIP);
        if (t.id == 0 && getIntent().getStringExtra(EXTRA_MAC) != null) t.mac = getIntent().getStringExtra(EXTRA_MAC);
        if (t.id == 0 && getIntent().getStringExtra(EXTRA_TITLE_NEW) != null) t.title = getIntent().getStringExtra(EXTRA_TITLE_NEW);
        if (t.id == 0 && getIntent().getStringExtra(EXTRA_DESC) != null) {
            t.description = getIntent().getStringExtra(EXTRA_DESC);
        }
        oldStatus = t.status;
        followupAt = t.followupAt;
        setTitle(t.id > 0 ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id : T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        box.setPadding(p, p, p, p);

        if (getIntent().getBooleanExtra(EXTRA_FROM_QUICK, false)) {   // opened from the quick screen: the way back
            TextView back = Ui.text(this, "\u26A1 \u21A9 \u05D7\u05D6\u05E8\u05D4 \u05DC\u05E4\u05EA\u05D9\u05D7\u05D4 \u05D4\u05DE\u05D4\u05D9\u05E8\u05D4", 16, Theme.MINT, true);
            back.setPadding(0, dp(4), 0, dp(10));
            back.setOnClickListener(v -> {
                Intent r = new Intent().putExtra("desc", eDesc == null ? "" : eDesc.getText().toString());
                setResult(RESULT_CANCELED, r);
                super.finish();
            });
            box.addView(back);
        }
        TextView head = Theme.title(this, "\uD83D\uDEE0\uFE0F " + (t.id > 0 ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + T.t("  \u00B7  \u05E0\u05E4\u05EA\u05D7\u05D4 ") + TicketDb.fmt(t.created) : T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4")), Theme.TEXT_PRIMARY);
        box.addView(head);
        final Flow jumps = new Flow(this, dp(8), dp(8));
        jumps.setPadding(0, dp(4), 0, dp(2));
        toolsHead = Ui.text(this, "", 15, Theme.MINT, true);
        toolsHead.setPadding(0, dp(10), 0, dp(4));
        toolsBody = jumps;
        toolsHead.setOnClickListener(v -> { CallLogger.prefs(this).edit().putBoolean("t_tools_open", jumps.getVisibility() != View.VISIBLE).apply(); toolsState(); });
        box.addView(toolsHead);
        box.addView(jumps, new LinearLayout.LayoutParams(-1, -2));

        final int stClient = box.getChildCount();
        eClient = field(box, "\uD83D\uDC64 " + T.t("\u05DC\u05E7\u05D5\u05D7 (\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05D1\u05D7\u05D9\u05E8\u05D4 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4)"), t.clientName, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        eClient.setOnLongClickListener(v -> {
            pickClient();
            return true;
        });
        ePhone = field(box, "\uD83D\uDCDE " + T.t("\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05DC\u05E7\u05D5\u05D7"), t.clientPhone, InputType.TYPE_CLASS_PHONE);
        eEmail = field(box, "\u2709\uFE0F " + T.t("\u05D0\u05D9\u05DE\u05D9\u05D9\u05DC"), ticketEmail(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        eEmail.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout clRow = row(box);
        rowButton(clRow, "\uD83D\uDCCB " + T.t("\u05D1\u05D7\u05E8 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4"), v -> pickClient());
        rowButton(clRow, "\u270F\uFE0F " + T.t("\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7"), v -> openClientForEdit());
        // 10.459: the client's equipment in the monitoring, right under the client - its state now, and one tap into the monitoring
        monBox = new LinearLayout(this);
        monBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(monBox);
        if (Sync.on()) rowButton(row(box), "\uD83D\uDCAC " + T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7 (\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"), v -> botMessage());

        okButton(box, 0);
        final int stDesc = box.getChildCount();
        descBox(box);
        LinearLayout vdRow = row(box);
        rowButton(vdRow, T.t("\uD83C\uDFA4 \u05D4\u05DB\u05EA\u05D1\u05D4"), v -> { descOpen(true); dictate(eDesc); });
        rowButton(vdRow, "\u2328\uFE0F " + T.t("\u05D4\u05E7\u05DC\u05D3\u05D4"), v -> {
            descOpen(true);
            eDesc.requestFocus();
            try { ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(eDesc, 0); } catch (Exception ignored) { Err.log(ignored); }
        });
        eTitle = field(box, "\uD83D\uDCCC " + T.t("\u05E0\u05D5\u05E9\u05D0 (\u05E7\u05E6\u05E8) \u2013 AI \u05DE\u05DE\u05DC\u05D0 \u05DE\u05D4\u05EA\u05D9\u05D0\u05D5\u05E8"), t.title, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        // ---- auto-detect category / urgency / provider from the text
        sugTv = Ui.text(this, "", 13, Theme.MINT, true);
        sugTv.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));
        sugTv.setVisibility(View.GONE);
        sugTv.setOnClickListener(v -> classifyNow(true));
        box.addView(sugTv);
        newCatTv = Ui.text(this, "\u2795 " + T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 \u05DE\u05EA\u05D0\u05D9\u05DE\u05D4 \u2013 \u05E4\u05EA\u05D7 \u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 \u05D7\u05D3\u05E9\u05D4"), 13, Theme.TEXT_SECONDARY, false);
        newCatTv.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 4));
        newCatTv.setVisibility(View.GONE);
        newCatTv.setOnClickListener(v -> newCategory());
        box.addView(newCatTv);
        okButton(box, 1);
        final int stClass = box.getChildCount();
        autoOn = t.id == 0;
        android.text.TextWatcher tw = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            public void onTextChanged(CharSequence x, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable e) {
                sugTv.removeCallbacks(classifyRun);
                sugTv.postDelayed(classifyRun, 600);
            }
        };
        eTitle.addTextChangedListener(tw);
        eDesc.addTextChangedListener(tw);
        LinearLayout spRow = new LinearLayout(this);
        LinearLayout spA = new LinearLayout(this), spB = new LinearLayout(this);
        spA.setOrientation(LinearLayout.VERTICAL);
        spB.setOrientation(LinearLayout.VERTICAL);
        spRow.addView(spA, new LinearLayout.LayoutParams(0, -2, 1.2f));
        spRow.addView(spB, new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(spRow);
        sStatus = spinner(spA, "\uD83D\uDEA6 " + T.t("\u05E1\u05D8\u05D8\u05D5\u05E1"), TicketDb.STATUSES, He.STATUS, t.status);
        sPriority = spinner(spB, "\u26A1 " + T.t("\u05D3\u05D7\u05D9\u05E4\u05D5\u05EA"), TicketDb.PRIORITIES, He.PRIORITY, t.priority);
        label(box, "\uD83C\uDFF7\uFE0F " + T.t("\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4"));
        LinearLayout cRow = row(box);
        sCategory = new Spinner(this);
        cRow.addView(sCategory, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        rowButton(cRow, "\u2699\uFE0F " + T.t("\u05E0\u05D9\u05D4\u05D5\u05DC"), v -> startActivity(new Intent(this, CategoriesActivity.class)));
        rowButton(cRow, "\uD83D\uDC41\uFE0F " + T.t("\u05E9\u05D3\u05D5\u05EA"), v -> editFields());
        loadCategories(He.category(t.category));
        sCategory.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) { applyFields(); }
            public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        okButton(box, 2);
        int m0 = box.getChildCount();
        eEquip = field(box, T.t("\u05E6\u05D9\u05D5\u05D3 (\u05E9\u05DD \u05DE\u05D7\u05E9\u05D1, \u05D3\u05D2\u05DD, \u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9)"), t.equipment,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        label(box, "\uD83D\uDD0C " + T.t("\u05DB\u05EA\u05D5\u05D1\u05EA MAC \u05E9\u05DC \u05D4\u05E6\u05D9\u05D5\u05D3"));
        LinearLayout mRow = row(box);
        eMac = new EditText(this);
        eMac.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        eMac.setHint("AA:BB:CC:DD:EE:FF");
        eMac.setText(t.mac);
        eMac.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        eMac.setOnFocusChangeListener((v, has) -> {
            if (!has) eMac.setText(TicketDb.formatMac(eMac.getText().toString()));
        });
        mRow.addView(eMac, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        rowButton(mRow, "\uD83D\uDD0D " + T.t("\u05D1\u05D7\u05E8"), v -> chooseMac());
        rowButton(mRow, "\uD83D\uDCF7", v -> Scanner.scan(this, code -> eMac.setText(TicketDb.formatMac(code))));
        LinearLayout eqScan = row(box);
        rowButton(eqScan, T.t("\uD83D\uDCF7 \u05E1\u05E8\u05D5\u05E7 \u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9"), v -> Scanner.scan(this, code -> {
            String cur = eEquip.getText().toString().trim();
            eEquip.setText(cur.isEmpty() ? "S/N " + code : cur + " S/N " + code);
        }));
        rowButton(eqScan, "\uD83C\uDFF7\uFE0F " + T.t("\u05DE\u05EA\u05DE\u05D5\u05E0\u05D4 (S/N / MAC)"), v -> labelFromPhoto());
        rowButton(eqScan, "\uD83D\uDD17 " + T.t("\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D9\u05E1\u05E8\u05D5\u05E7 (S/N / MAC)"), v -> {
            readForm();
            if (persist()) ScanRequest.send(this, t.id, t.clientName, t.clientPhone, t.equipment);
        });
        sec("equip", box, m0);
        int m1 = box.getChildCount();
        label(box, T.t("\uD83D\uDC77 \u05D0\u05D7\u05E8\u05D0\u05D9 \u05D1\u05D9\u05E6\u05D5\u05E2 (\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA)"));
        // the name on its own line (tap = choose), the buttons in a row of their own: in one row with the text
        // the buttons were aligned to its baseline and squashed to empty strips
        tAssignee = new TextView(this);
        tAssignee.setTextSize(Theme.SUBTITLE);
        tAssignee.setTextColor(Theme.TEXT_PRIMARY);
        tAssignee.setPadding(0, dp(4), 0, dp(6));
        tAssignee.setOnClickListener(v -> assign());
        box.addView(tAssignee);
        LinearLayout asRow = row(box);
        asRow.setBaselineAligned(false);
        rowButton(asRow, "\uD83D\uDC77 " + T.t("\u05E9\u05D9\u05D9\u05DA"), v -> assign());
        rowButton(asRow, T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7 \u05DC\u05D5"), v -> {
            if (t.assignee.isEmpty()) { assign(); return; }
            readForm();
            if (persist()) Team.send(this, t);
        });
        showAssignee();
        okButton(box, 3);
        sec("assign", box, m1);
        int m2 = box.getChildCount();
        label(box, "\uD83E\uDD1D " + T.t("\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA (\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5)"));
        LinearLayout pRow = row(box);
        sProvider = new Spinner(this);
        pRow.addView(sProvider, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        rowButton(pRow, "\u2699\uFE0F " + T.t("\u05E0\u05D9\u05D4\u05D5\u05DC"), v -> startActivity(new Intent(this, ProvidersActivity.class)));
        loadProviders(t.provider);
        label(box, "\uD83D\uDCE6 " + T.t("\u05E1\u05D8\u05D8\u05D5\u05E1 \u05D0\u05E6\u05DC \u05DE\u05D9\u05E7\u05D5\u05E8 \u05D4\u05D7\u05D5\u05E5"));
        sOutStatus = new Spinner(this);
        ArrayAdapter<String> osa = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, Outsource.LABELS);
        osa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sOutStatus.setAdapter(osa);
        sOutStatus.setSelection(Math.max(0, java.util.Arrays.asList(Outsource.KEYS).indexOf(t.outStatus)));
        box.addView(sOutStatus);
        eOutsource = field(box, T.t("\u05E4\u05E8\u05D8\u05D9\u05DD \u05DC\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5 (\u05DE\u05E1\u05E4\u05E8 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D0\u05E6\u05DC\u05DD, \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8)"), t.outsource,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        LinearLayout sendRow = row(box);
        if (Sync.on() && t.id > 0) rowButton(row(box), "\uD83D\uDCDD " + T.t("\u05D4\u05DB\u05DF \u05D1\u05E7\u05E9\u05D4 \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA (AI \u05DC\u05E4\u05D9 \u05D4\u05EA\u05D1\u05E0\u05D9\u05EA)"), v -> prepareRequest());
        rowButton(sendRow, "\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), v -> sendToProvider(true));
        rowButton(sendRow, "\u2709\uFE0F " + T.t("\u05E9\u05DC\u05D7 \u05D1\u05DE\u05D9\u05D9\u05DC"), v -> sendToProvider(false));
        LinearLayout askProvRow = row(box);
        rowButton(askProvRow, "\uD83D\uDD01 " + T.t("\u05D4\u05DE\u05E9\u05DA \u05DE\u05D5\u05DC \u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA (\u05E9\u05D0\u05DC\u05D4, \u05EA\u05E9\u05D5\u05D1\u05D4, \u05DE\u05E2\u05E7\u05D1)"), v -> providerThread());

        // ---- more handlers (outsourcing) besides the main one, and an update to everyone by WhatsApp
        label(box, "\u2795 " + T.t("\u05D2\u05D5\u05E8\u05DE\u05D9\u05DD \u05DE\u05D8\u05E4\u05DC\u05D9\u05DD \u05E0\u05D5\u05E1\u05E4\u05D9\u05DD"));
        LinearLayout morePeople = new LinearLayout(this);
        morePeople.setOrientation(LinearLayout.VERTICAL);
        box.addView(morePeople);
        people = new TicketPeople(this, new TicketPeople.Host() {
            @Override public TicketDb.Ticket ensure() { readForm(); return persist() ? t : null; }
            @Override public void changed() { showHistory(); }
        }, morePeople);
        people.refresh(t);
        LinearLayout moreRow = row(box);
        rowButton(moreRow, "\u2795 " + T.t("\u05D2\u05D5\u05E8\u05DD \u05DE\u05D8\u05E4\u05DC \u05E0\u05D5\u05E1\u05E3"), v -> people.add());
        rowButton(moreRow, "\uD83D\uDCE4 " + T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05E7\u05D1\u05D5\u05E6\u05D4 / \u05DB\u05DC \u05D0\u05D7\u05D3)"), v -> people.update());

        sec("out", box, m2);
        // ---- tasks inside the ticket, each with its own handler (team, outsourcing, department...)
        int mT = box.getChildCount();
        label(box, "\uD83D\uDCCB " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D5\u05DE\u05D8\u05E4\u05DC\u05D9\u05DD"));
        jTasks = box.getChildAt(box.getChildCount() - 1);
        TextView ttHead = Ui.text(this, "", 13, Ui.MUTED, false);
        box.addView(ttHead);
        LinearLayout ttList = new LinearLayout(this);
        ttList.setOrientation(LinearLayout.VERTICAL);
        box.addView(ttList);
        ticketTasks = new TicketTasks.Section(this, new TicketTasks.Host() {
            @Override public TicketDb.Ticket ensure() { readForm(); return persist() ? t : null; }
            @Override public void changed() { showHistory(); }
        }, ttList, ttHead);
        ticketTasks.ticketId = t.id;
        ticketTasks.refresh();
        LinearLayout ttRow = row(box);
        final EditText ttNew = new EditText(this);
        ttNew.setHint(T.t("\u2795 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4 (\u05DC\u05DE\u05E9\u05DC: \u05DC\u05D4\u05D6\u05DE\u05D9\u05DF \u05E1\u05E4\u05E7 \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8)"));
        ttNew.setSingleLine(true);
        ttNew.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        ttNew.setOnEditorActionListener((tv0, act0, ev0) -> { ticketTasks.add(ttNew.getText().toString()); ttNew.setText(""); return true; });
        ttRow.addView(ttNew, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3f));
        rowButton(ttRow, T.t("\u2795 \u05D4\u05D5\u05E1\u05E3"), v -> { ticketTasks.add(ttNew.getText().toString()); ttNew.setText(""); });
        rowButton(row(box), "\uD83C\uDF99\uFE0F " + T.t("\u05D4\u05DB\u05EA\u05D1\u05EA \u05DE\u05E9\u05D9\u05DE\u05D4"), v -> dictate(ttNew));
        sec("tasks", box, mT);
        int m3 = box.getChildCount();
        label(box, "\uD83D\uDD14 " + T.t("\u05DE\u05E2\u05E7\u05D1"));
        tFollow = new TextView(this);
        tFollow.setTextSize(Theme.SUBTITLE);
        tFollow.setTextColor(Theme.TEXT_PRIMARY);
        box.addView(tFollow);
        LinearLayout fRow = row(box);
        rowButton(fRow, "\uD83D\uDCC5 " + T.t("\u05D1\u05D7\u05E8 \u05EA\u05D0\u05E8\u05D9\u05DA \u05D5\u05E9\u05E2\u05D4"), v -> pickFollowup());
        rowButton(fRow, "\uD83C\uDF05 " + T.t("\u05DE\u05D7\u05E8 9:00"), v -> {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_MONTH, 1);
            c.set(Calendar.HOUR_OF_DAY, 9);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            setFollowup(c.getTimeInMillis());
        });
        LinearLayout fRow2 = row(box);
        rowButton(fRow2, "\uD83D\uDDD3\uFE0F " + T.t("\u05D1\u05E2\u05D5\u05D3 \u05E9\u05D1\u05D5\u05E2"), v -> {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_MONTH, 7);
            c.set(Calendar.SECOND, 0);
            setFollowup(c.getTimeInMillis());
        });
        rowButton(fRow2, "\uD83D\uDD15 " + T.t("\u05DC\u05DC\u05D0 \u05DE\u05E2\u05E7\u05D1"), v -> setFollowup(0));
        showFollowup();
        okButton(box, 4);

        sec("follow", box, m3);
        final int stHist = box.getChildCount();
        label(box, "\uD83D\uDDD2\uFE0F " + T.t("\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D9\u05EA \u05D4\u05E2\u05E8\u05D5\u05EA"));
        jHistory = box.getChildAt(box.getChildCount() - 1);
        history = new LinearLayout(this);
        history.setOrientation(LinearLayout.VERTICAL);
        showHistory();
        box.addView(history);
        // ---- photos
        int m4 = box.getChildCount();
        label(box, T.t("\uD83D\uDCF7 \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA"));
        jPhotos = box.getChildAt(box.getChildCount() - 1);
        android.widget.HorizontalScrollView phScroll = new android.widget.HorizontalScrollView(this);
        photoStrip = new LinearLayout(this);
        phScroll.addView(photoStrip);
        box.addView(phScroll);
        LinearLayout phRow = row(box);
        rowButton(phRow, T.t("\uD83D\uDCF7 \u05E6\u05DC\u05DD"), v -> { readForm(); if (persist()) Media.takePhoto(this, t.id); });
        rowButton(phRow, T.t("\uD83D\uDDBC\uFE0F \u05DE\u05D4\u05D2\u05DC\u05E8\u05D9\u05D4"), v -> { readForm(); if (persist()) Media.pickPhotos(this, t.id); });
        rowButton(phRow, T.t("\uD83D\uDCC4 \u05E1\u05E8\u05D5\u05E7"), v -> { readForm(); if (persist()) Media.scan(this, t.id); });
        showPhotos();
        LinearLayout ptRow = row(box);
        rowButton(ptRow, T.t("\uD83D\uDD17 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE\u05E2\u05E7\u05D1 \u05DC\u05DC\u05E7\u05D5\u05D7"), v -> portal(false));
        rowButton(ptRow, "\uD83D\uDD33 QR", v -> portal(true));
        rowButton(ptRow, "\uD83C\uDF10", v -> { readForm(); T.chooseForClient(this, t.clientName, t.clientPhone,
                () -> toast(T.t("\u05E9\u05E4\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7") + ": " + T.label(T.ofClient(this, t.clientName, t.clientPhone)))); });

        sec("photos", box, m4);
        // ---- work time & materials
        int m5 = box.getChildCount();
        label(box, T.t("\u23F1\uFE0F \u05E9\u05E2\u05D5\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4 \u05D5\u05D7\u05D5\u05DE\u05E8\u05D9\u05DD"));
        jWork = box.getChildAt(box.getChildCount() - 1);
        itemsBox = new LinearLayout(this);
        itemsBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(itemsBox);
        LinearLayout itRow = row(box);
        timerBtn = rowButton(itRow, "", v -> toggleTimer());
        rowButton(itRow, T.t("\u2795 \u05E9\u05E2\u05D5\u05EA"), v -> addTime(0));
        rowButton(itRow, T.t("\u2795 \u05D7\u05D5\u05DE\u05E8"), v -> addPart());
        LinearLayout itRow2 = row(box);
        rowButton(itRow2, T.t("\uD83E\uDDFE \u05D4\u05E4\u05E7 \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 / \u05D7\u05E9\u05D1\u05D5\u05DF"), v -> itemsToQuote());
        showItems();

        sec("work", box, m5);
        // ---- signature & work report
        int m6 = box.getChildCount();
        label(box, T.t("\u270D\uFE0F \u05E1\u05D9\u05D5\u05DD \u05E2\u05D1\u05D5\u05D3\u05D4"));
        tSigned = Ui.text(this, "", 14, Ui.MUTED, false);
        box.addView(tSigned);
        LinearLayout tkRow = row(box);
        rowButton(tkRow, T.t("\u2705 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"), v -> {
            readForm();
            if (!persist()) return;
            startActivity(new Intent(this, TasksActivity.class).putExtra("new", true)
                    .putExtra(EXTRA_TICKET, t.id).putExtra(EXTRA_NAME, t.clientName).putExtra(EXTRA_PHONE, t.clientPhone)
                    .putExtra("title", ""));
        });
        LinearLayout sgRow = row(box);
        rowButton(sgRow, T.t("\u270D\uFE0F \u05D7\u05EA\u05D9\u05DE\u05EA \u05DC\u05E7\u05D5\u05D7"), v -> { readForm(); if (persist()) Media.sign(this, t, who -> { showSigned(); showHistory(); askSendReport(); }); });
        rowButton(sgRow, T.t("\uD83D\uDCC4 \u05D3\u05D5\u05D7 \u05E2\u05D1\u05D5\u05D3\u05D4"), v -> { readForm(); if (persist()) sendReport(); });
        showSigned();

        sec("sign", box, m6);
        // the note field is in the bar at the bottom of the screen (always at hand)
        eNote = new EditText(this);
        // More contacts on this ticket + files to send them.
        int m7 = box.getChildCount();
        ExtraContacts.section(this, box, t.id > 0 ? "t" + t.id : null,
                () -> { readForm(); return persist() ? "t" + t.id : null; },
                () -> new String[]{T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + (t.title.isEmpty() ? "" : " \u2013 " + t.title),
                        providerText()});   // the relevant details + AI summary, no internal log
        final int actFrom = box.getChildCount();
        LinearLayout askRow = row(box);
        rowButton(askRow, "\u2753 " + T.t("\u05E9\u05D0\u05DC\u05D4 \u05DC\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA / \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"), v -> {
            readForm();
            if (persist()) Ask.start(this, "t:" + t.id, Ask.about("t:" + t.id, t.title), t.provider);
        });
        LinearLayout mkRow = row(box);
        rowButton(mkRow, "\uD83D\uDD0D " + T.t("\u05D0\u05D9\u05E9 \u05DE\u05E7\u05E6\u05D5\u05E2 / \u05E8\u05DB\u05E9"), v -> {
            readForm();
            Market.open(this, t.title + " " + t.description, (biz, ph, kind) -> {
                if ("pick".equals(kind) || !"quote".equals(kind)) {
                    String plain = biz.replace(" (AI)", "");
                    if ("pick".equals(kind)) { loadProviders(plain); t.provider = plain; }
                    else loadProviders(t.provider == null ? "" : t.provider);
                }
                if (persist()) TicketDb.get(this).addNote(t.id, Market.note(biz, ph, kind));
            });
        });
        if (Modules.on(this, Modules.CALENDAR)) {
            LinearLayout calRow = row(box);
            rowButton(calRow, "\uD83D\uDCC5 " + T.t("\u05E7\u05D1\u05E2 \u05E4\u05D2\u05D9\u05E9\u05D4"), v -> {
                readForm();
                if (persist()) MeetingsActivity.newFor(this, "ticket", "", String.valueOf(t.id), Sync.cloudDoc("t", t.id), "#" + t.id + " " + t.title, t.clientName);
            });
        }
        LinearLayout crRow = row(box);
        rowButton(crRow, "\uD83D\uDCDE " + T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u05DE\u05D5\u05E7\u05DC\u05D8\u05D5\u05EA \u2013 \u05DC\u05E7\u05D5\u05D7"), v -> {
            readForm();
            if (persist()) CallRecsActivity.open(this, t.clientName, t.clientPhone, "ticket", String.valueOf(t.id), "#" + t.id + " " + t.title);
        });
        if (!t.provider.isEmpty()) rowButton(crRow, "\uD83D\uDCDE " + T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u2013 \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA"), v -> {
            readForm();
            String pp = "";
            for (TicketDb.Provider pv : TicketDb.get(this).providers()) if (pv.name.equals(t.provider)) pp = pv.phone;
            if (persist()) CallRecsActivity.open(this, t.provider, pp, "ticket", String.valueOf(t.id), "#" + t.id + " " + t.title);
        });
        rowButton(row(box), "\uD83D\uDD0D " + T.t("\u05E6\u05E8\u05E3 \u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8"), v -> {
            readForm();
            if (persist()) QuoteCheckActivity.pickFor(this, t.id, () -> { if (!isFinishing() && history != null) showHistory(); });
        });
        LinearLayout schRow = row(box);
        rowButton(schRow, "\uD83D\uDDD3\uFE0F " + T.t("\u05D4\u05D5\u05E1\u05E3 \u05DC\u05DC\u05D5\"\u05D6"), v -> {
            readForm();
            if (!persist()) return;
            RouteDay.addDialog(this, RouteDay.stop("ticket", String.valueOf(t.id), "#" + t.id + " " + t.title, t.clientName, t.clientPhone, Car.addressOf(this, t.clientName, t.clientPhone)));
        });
        LinearLayout pasteRow = row(box);
        rowButton(pasteRow, T.t("\uD83D\uDCCB \u05D4\u05D3\u05D1\u05E7 \u05D8\u05E7\u05E1\u05D8 \u05E9\u05D4\u05D5\u05E2\u05EA\u05E7 (\u05EA\u05DE\u05DC\u05D5\u05DC / \u05D4\u05D5\u05D3\u05E2\u05D4)"), v -> {
            android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
            if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) {
                toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05E7\u05E1\u05D8 \u05DE\u05D5\u05E2\u05EA\u05E7"));
                return;
            }
            CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (clip == null || clip.toString().trim().isEmpty()) {
                toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05E7\u05E1\u05D8 \u05DE\u05D5\u05E2\u05EA\u05E7"));
                return;
            }
            String cur = eNote.getText().toString();
            eNote.setText(cur.isEmpty() ? clip.toString().trim() : cur + "\n" + clip.toString().trim());
            eNote.setSelection(eNote.getText().length());
        });

        sec("contacts", box, m7);
        // "Show all fields" link (quick mode / fields hidden for this category)
        moreTv = Ui.text(this, "", 14, Theme.MINT, true);
        moreTv.setPadding(0, dp(10), 0, dp(4));
        moreTv.setOnClickListener(v -> { showAll = !showAll; applyFields(); });
        final int actTo = box.getChildCount();
        box.addView(moreTv);

        Button save = new Button(this);
        save.setAllCaps(false);
        save.setText("\uD83D\uDCBE " + T.t("\u05E9\u05DE\u05D5\u05E8 \u05E7\u05E8\u05D9\u05D0\u05D4"));
        save.setTextSize(18);
        save.setOnClickListener(v -> save());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        // (saving is in the bottom bar)
        final int act2From = box.getChildCount();

        LinearLayout aRow = row(box);
        rowButton(aRow, "\uD83D\uDCDE " + T.t("\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7"), v -> {
            String ph = ePhone.getText().toString().trim();
            if (ph.isEmpty()) toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF"));
            else open(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(ph))));
        });
        rowButton(aRow, "\uD83D\uDCE4 " + T.t("\u05E9\u05EA\u05E3 / \u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5"), v -> share());
        LinearLayout cvRow = row(box);
        rowButton(cvRow, "\uD83D\uDD01 " + T.t("\u05D4\u05E4\u05D5\u05DA \u05DC\u05DE\u05E9\u05D9\u05DE\u05D4"), v -> toTask());
        LinearLayout quoteRow = row(box);
        rowButton(quoteRow, T.t("\uD83D\uDCB0 \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"), v -> {
            readForm();
            if (!persist()) return;
            startActivity(new Intent(this, QuoteActivity.class).putExtra(QuoteActivity.EXTRA_TICKET, t.id));
        });
        if (Acct.available(this)) rowButton(quoteRow, "\uD83E\uDDFE " + T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"), v -> {
            readForm();
            if (!persist()) return;
            Acct.fromTicket(this, t);
        });
        LinearLayout sumRow = row(box);
        rowButton(sumRow, T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7 \u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), v -> {
            readForm();
            if (!persist()) return;
            sendClientSummary();
            showHistory();
        });
        if (t.id > 0) {
            LinearLayout dRow = row(box);
            rowButton(dRow, "\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05E7 \u05E7\u05E8\u05D9\u05D0\u05D4"), v -> deleteTicket());
        }

        foldActions(box, actFrom, actTo, act2From);
        arrange(box, new int[]{stClient, stDesc, stClass, m0, m2, stHist}, new int[]{m4, m5, m6, m7, actFrom});
        ScrollView sv = new ScrollView(this);
        formScroll = sv;
        jumpChips(jumps);
        sv.addView(Ui.wrapCard(this, box));
        sv.setClipToPadding(false);
        sv.setPadding(0, 0, 0, dp(150));   // room for the bottom bar (note + buttons)
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.addView(sv, new android.widget.FrameLayout.LayoutParams(-1, -1));
        frame.addView(floatingBar(), new android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM));
        setContentView(frame);
        // A new ticket that came with text (WhatsApp, share, voice): detect right away.
        if (t.id > 0) learnedKey = t.category + "|" + t.provider;
        if (!ticketText().trim().isEmpty()) sugTv.post(classifyRun);
        // A new ticket opens in quick mode: only what is needed to open it.
        quick = false;   // the steps replace the old "quick mode"
        applyFields();
        He.rtl(this);
        if (getIntent().getBooleanExtra(EXTRA_SUMMARY, false) && t.id > 0) {
            getIntent().removeExtra(EXTRA_SUMMARY);
            sendClientSummary();
        }
        if (getIntent().getBooleanExtra(EXTRA_CLOSE, false) && t.id > 0 && t.isOpen()) {
            getIntent().removeExtra(EXTRA_CLOSE);
            sStatus.post(this::closeTicket);
        }
    }

    /** Floating bar at the bottom of the ticket: \u2705 close the ticket / \uD83D\uDCBE save, always in reach. */
    private View floatingBar() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        outer.setPadding(dp(10), dp(14), dp(10), dp(14));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{Theme.CANVAS, Theme.CANVAS, Theme.CANVAS, 0x00000000});
        outer.setBackground(bg);
        // ---- a note: always here \u2013 type or dictate, \u2795 adds it to the history at once
        LinearLayout nb = new LinearLayout(this);
        nb.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable nbg = new android.graphics.drawable.GradientDrawable();
        nbg.setColor(Theme.SURFACE_RAISED);
        nbg.setCornerRadius(dp(22));
        nbg.setStroke(dp(1), Theme.HAIRLINE);
        nb.setBackground(nbg);
        nb.setPadding(dp(6), 0, dp(4), 0);
        eNote.setHint(T.t("\u05D4\u05D5\u05E1\u05E3 \u05D4\u05E2\u05E8\u05D4 (\u05DE\u05D4 \u05D1\u05D5\u05E6\u05E2, \u05DE\u05D4 \u05D4\u05DC\u05D0\u05D4)\u2026"));
        eNote.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        eNote.setMaxLines(4);
        eNote.setTextSize(15);
        eNote.setBackground(null);
        eNote.setPadding(dp(10), dp(10), dp(6), dp(10));
        TextView mic = Ui.text(this, "\uD83C\uDFA4", 20, Theme.TEXT_PRIMARY, false);
        mic.setPadding(dp(8), dp(8), dp(8), dp(8));
        mic.setOnClickListener(v -> dictate(eNote));
        TextView add = Ui.text(this, "\u2795", 18, Theme.MINT, true);
        add.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.GradientDrawable ag = new android.graphics.drawable.GradientDrawable();
        ag.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ag.setColor(0x223FB68B);
        add.setBackground(ag);
        add.setOnClickListener(v -> addNoteNow());
        nb.addView(eNote, new LinearLayout.LayoutParams(0, -2, 1f));
        nb.addView(mic);
        nb.addView(add, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
        nlp.bottomMargin = dp(8);
        outer.addView(nb, nlp);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBaselineAligned(false);   // a two-line label must not push its button down and out of the screen
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        outer.addView(bar);
        bar.addView(floatBtn("\u2705 " + T.t("\u05E1\u05D2\u05D5\u05E8 \u05E7\u05E8\u05D9\u05D0\u05D4"), Theme.MINT, Theme.ON_MINT, v -> closeTicket()),
                new LinearLayout.LayoutParams(0, dp(52), 1.3f));
        View gap = new View(this);
        bar.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
        bar.addView(floatBtn("\uD83D\uDCBE " + T.t("\u05E9\u05DE\u05D5\u05E8"), Theme.SURFACE_RAISED, Theme.TEXT_PRIMARY, v -> save()),
                new LinearLayout.LayoutParams(0, dp(52), 1f));
        View gap2 = new View(this);
        bar.addView(gap2, new LinearLayout.LayoutParams(dp(8), 1));
        View del = floatBtn("\uD83D\uDDD1\uFE0F", Theme.SURFACE_RAISED, Theme.TEXT_PRIMARY, v -> deleteTicket());
        del.setContentDescription(T.t("\u05DE\u05D7\u05E7 \u05E7\u05E8\u05D9\u05D0\u05D4"));
        bar.addView(del, new LinearLayout.LayoutParams(dp(52), dp(52)));
        // \uD83D\uDCAC WhatsApp, always at hand: tap \u2013 to the client; long press \u2013 to whom, with a photo, logged in the ticket
        View gap4 = new View(this);
        bar.addView(gap4, new LinearLayout.LayoutParams(dp(8), 1));
        View spk = floatBtn("\uD83D\uDD0A", 0xFF1F6FEB, 0xFFFFFFFF, v -> speakMenu());   // read aloud: tap \u2013 what to read; long \u2013 the last note
        spk.setOnLongClickListener(v -> {
            java.util.List<TicketDb.Note> ns = t.id > 0 ? db.notes(t.id) : new java.util.ArrayList<>();
            Speak.say(this, ns.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05D4\u05E2\u05E8\u05D5\u05EA") : ns.get(ns.size() - 1).text);
            return true;
        });
        spk.setContentDescription(T.t("\u05D4\u05E7\u05E8\u05D0 \u05D1\u05E7\u05D5\u05DC \u2013 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4: \u05D4\u05D4\u05E2\u05E8\u05D4 \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"));
        bar.addView(spk, new LinearLayout.LayoutParams(dp(52), dp(52)));
        View gap3 = new View(this);
        bar.addView(gap3, new LinearLayout.LayoutParams(dp(8), 1));
        View wa = floatBtn("\uD83D\uDCAC", 0xFF25D366, 0xFFFFFFFF, v -> waQuick());
        wa.setOnLongClickListener(v -> { waMenu(); return true; });
        wa.setContentDescription(T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4: \u05DC\u05DE\u05D9 \u05DC\u05E9\u05DC\u05D5\u05D7, \u05E2\u05DD \u05EA\u05DE\u05D5\u05E0\u05D4"));
        bar.addView(wa, new LinearLayout.LayoutParams(dp(52), dp(52)));
        return outer;
    }

    /** \uD83D\uDDD1\uFE0F Quick delete from the bottom bar: a new (unsaved) ticket is discarded, a saved one is deleted. */
    private void deleteTicket() {
        if (t.id == 0) {
            boolean empty = (eDesc == null || eDesc.getText().toString().trim().isEmpty())
                    && (eClient == null || eClient.getText().toString().trim().isEmpty())
                    && (eNote == null || eNote.getText().toString().trim().isEmpty());
            if (empty) { finish(); return; }
            new AlertDialog.Builder(this)
                    .setMessage(T.t("\u05DC\u05D1\u05D8\u05DC \u05D0\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D4\u05D7\u05D3\u05E9\u05D4? \u05DE\u05D4 \u05E9\u05D4\u05D5\u05E7\u05DC\u05D3 \u05DC\u05D0 \u05D9\u05D9\u05E9\u05DE\u05E8."))
                    .setPositiveButton("\uD83D\uDDD1\uFE0F " + T.t("\u05D1\u05D8\u05DC \u05E7\u05E8\u05D9\u05D0\u05D4"), (d, w) -> finish())
                    .setNegativeButton(T.t("\u05D4\u05DE\u05E9\u05DA \u05DC\u05E2\u05E8\u05D5\u05DA"), null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                    .setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + "?")
                    .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d, w) -> Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id, () -> {
                        Followups.cancel(this, t.id);
                        Followups.removeEvent(this, t);
                        db.delete(t.id);
                        finish();
                    }))
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .show();
    }

    /** \u2795 in the note bar: the note goes into the history now (a new ticket is saved first); the screen stays open. */
    private void addNoteNow() {
        if (eNote.getText().toString().trim().isEmpty()) { eNote.requestFocus(); return; }
        readForm();
        if (!persist()) return;
        setTitle(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id);
        showHistory();
        try { ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(eNote.getWindowToken(), 0); } catch (Exception ignored) { Err.log(ignored); }
        toast("\u2713 " + T.t("\u05D4\u05D4\u05E2\u05E8\u05D4 \u05E0\u05D5\u05E1\u05E4\u05D4"));
        if (jHistory != null) scrollToView(jHistory);
    }

    // ------------------------------------------------------------------ a shorter form: jump bar + folded actions

    // ------------------------------------------------------------------ the form in steps + a separate tools bar

    private final LinearLayout[] stepBody = new LinearLayout[5];
    private final LinearLayout[] stepCard = new LinearLayout[5];
    private final TextView[] stepHead = new TextView[5], stepSum = new TextView[5];
    private final String[] STEP_T = {"\uD83D\uDC64 " + "\u05DC\u05E7\u05D5\u05D7", "\uD83D\uDCDD " + "\u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05EA\u05E7\u05DC\u05D4", "\uD83D\uDEA6 " + "\u05E1\u05D8\u05D8\u05D5\u05E1, \u05D3\u05D7\u05D9\u05E4\u05D5\u05EA \u05D5\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4", "\uD83D\uDDA5\uFE0F " + "\u05E6\u05D9\u05D5\u05D3 \u05D5\u05D0\u05D7\u05E8\u05D0\u05D9 \u05D1\u05D9\u05E6\u05D5\u05E2", "\uD83E\uDD1D " + "\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA \u05D5\u05DE\u05E2\u05E7\u05D1"};
    private LinearLayout[] tools;          // photos, work, sign/report, contacts
    private boolean aiBusy;

    /** "\u2713 \u05D0\u05D9\u05E9\u05D5\u05E8" at the end of a step: closes it and opens the next one. */
    private void okButton(LinearLayout box, final int step) {
        TextView ok = Ui.text(this, "\u2713 " + T.t(step == 4 ? "\u05E1\u05D9\u05D5\u05DD" : "\u05D0\u05D9\u05E9\u05D5\u05E8 \u2013 \u05DC\u05E9\u05DC\u05D1 \u05D4\u05D1\u05D0"), 15, Theme.ON_MINT, true);
        ok.setGravity(android.view.Gravity.CENTER);
        ok.setPadding(dp(14), dp(10), dp(14), dp(10));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Theme.MINT);
        g.setCornerRadius(dp(Theme.R_BUTTON));
        ok.setBackground(g);
        ok.setOnClickListener(v -> confirmStep(step));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(4);
        box.addView(ok, lp);
    }

    private void confirmStep(int step) {
        if (step == 0 && eClient.getText().toString().trim().isEmpty()) { toast(T.t("\u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7 (\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u05E2\u05DC \u05D4\u05E9\u05D3\u05D4 \u05D0\u05D5 \"\u05D1\u05D7\u05E8 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4\")")); return; }
        if (step == 1) {
            if (eDesc.getText().toString().trim().isEmpty() && eTitle.getText().toString().trim().isEmpty()) { toast(T.t("\u05EA\u05D0\u05E8 \u05D0\u05EA \u05D4\u05EA\u05E7\u05DC\u05D4 \u2013 \uD83C\uDFA4 \u05D0\u05D5 \u2328\uFE0F")); return; }
            aiTicket(() -> { descOpen(false); openStep(2, false); openStep(1, false); openStep(3, true); });
            return;
        }
        openStep(step, false);
        if (step + 1 < 5 && stepCard[step + 1] != null && stepCard[step + 1].getVisibility() == View.VISIBLE) openStep(step + 1, true);
    }

    private void openStep(int i, boolean open) {
        if (stepBody[i] == null) return;
        stepBody[i].setVisibility(open ? View.VISIBLE : View.GONE);
        stepHead[i].setText((open ? "\u25B4  " : "\u25BE  ") + STEP_T[i].substring(0, STEP_T[i].indexOf(' ') + 1) + T.t(STEP_T[i].substring(STEP_T[i].indexOf(' ') + 1)));
        String sum = open ? "" : summary(i);
        stepSum[i].setText(sum);
        stepSum[i].setVisibility(sum.isEmpty() ? View.GONE : View.VISIBLE);
        if (open && i == 1 && descArrow != null && !eDesc.getText().toString().trim().isEmpty()) descOpen(true);   // opening the step shows the whole description
        if (open && formScroll != null) stepCard[i].post(() -> scrollToView(stepCard[i]));
    }

    private String summary(int i) {
        switch (i) {
            case 0: {
                String n = eClient.getText().toString().trim(), ph = ePhone.getText().toString().trim(), em = eEmail.getText().toString().trim();
                return n.isEmpty() ? T.t("\u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7") : n + (ph.isEmpty() ? "" : "  \u00B7  " + ph) + (em.isEmpty() ? "" : "  \u00B7  " + em);
            }
            case 1: {
                String ti = eTitle.getText().toString().trim(), d = eDesc.getText().toString().trim().replace('\n', ' ');
                if (aiBusy) return "\u23F3 " + T.t("AI \u05DE\u05E1\u05DB\u05DD \u05D0\u05EA \u05D4\u05EA\u05E7\u05DC\u05D4\u2026");
                return ti.isEmpty() && d.isEmpty() ? T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05EA\u05D5\u05D0\u05E8\u05D4") : (ti.isEmpty() ? "" : "\uD83D\uDCCC " + ti) + (d.isEmpty() ? "" : (ti.isEmpty() ? "" : "\n") + (d.length() > 300 ? d.substring(0, 300) + "\u2026" : d) + (d.length() > 300 || d.split("\n").length > 4 ? "\n\u25BE \u05D4\u05E7\u05E9 \u05DC\u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05DE\u05DC\u05D0" : ""));
            }
            case 2:
                return He.status(TicketDb.STATUSES[sStatus.getSelectedItemPosition()]) + "  \u00B7  " + He.priority(TicketDb.PRIORITIES[sPriority.getSelectedItemPosition()])
                        + "  \u00B7  \uD83C\uDFF7\uFE0F " + sCategory.getSelectedItem();
            case 3: {
                String e = eEquip.getText().toString().trim(), mac = eMac.getText().toString().trim();
                String a = t.assignee == null || t.assignee.isEmpty() ? "" : "\uD83D\uDC77 " + tAssignee.getText();
                String r = (e.isEmpty() ? "" : e) + (mac.isEmpty() ? "" : (e.isEmpty() ? "" : "  \u00B7  ") + "MAC " + mac) + (a.isEmpty() ? "" : ((e + mac).isEmpty() ? "" : "  \u00B7  ") + a);
                return r.isEmpty() ? T.t("\u05DC\u05D0 \u05DE\u05D5\u05DC\u05D0") : r;
            }
            default: {
                int pi = sProvider.getSelectedItemPosition();
                String pr = pi <= 0 || pi > providerNames.size() ? "" : "\uD83E\uDD1D " + providerNames.get(pi - 1) + "  \u00B7  " + sOutStatus.getSelectedItem();
                String f = followupAt > 0 ? "\uD83D\uDD14 " + TicketDb.fmt(followupAt) : "";
                String r = pr + (f.isEmpty() ? "" : (pr.isEmpty() ? "" : "  \u00B7  ") + f);
                return r.isEmpty() ? T.t("\u05DC\u05DC\u05D0 \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA \u05D5\u05DC\u05DC\u05D0 \u05DE\u05E2\u05E7\u05D1") : r;
            }
        }
    }

    /** Groups the form: five steps (cards with a header and a one-line summary), the history, and the tools bar's sections. */
    private void arrange(LinearLayout box, int[] st, int[] tl) {
        // tools sections (photos, work, sign / report, contacts) \u2013 from the last, so the indexes stay right
        tools = new LinearLayout[tl.length - 1];
        for (int k = tl.length - 2; k >= 0; k--) {
            LinearLayout c = wrap(box, tl[k], tl[k + 1]);
            c.setVisibility(View.GONE);
            tools[k] = c;
        }
        for (int k = 4; k >= 0; k--) {
            final int i = k;
            LinearLayout body = wrap(box, st[k], st[k + 1]);
            int at = box.indexOfChild(body);
            box.removeView(body);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(Theme.SURFACE_RAISED);
            g.setCornerRadius(dp(14));
            g.setStroke(dp(1), Theme.HAIRLINE);
            card.setBackground(g);
            card.setPadding(dp(12), dp(4), dp(12), dp(8));
            TextView h = Ui.text(this, "", 16, Theme.TEXT_PRIMARY, true);
            h.setPadding(0, dp(10), 0, dp(2));
            TextView sm = Ui.text(this, "", 13, Theme.TEXT_SECONDARY, false);
            sm.setPadding(0, 0, 0, dp(4));
            View.OnClickListener tg = v -> openStep(i, stepBody[i].getVisibility() != View.VISIBLE);
            h.setOnClickListener(tg);
            sm.setOnClickListener(tg);
            card.addView(h);
            card.addView(sm);
            if (i == 0) {
                LinearLayout qa = new LinearLayout(this);
                qa.setPadding(0, dp(2), 0, dp(6));
                TextView wa = quick("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DC\u05E7\u05D5\u05D7"), v -> waClient());
                TextView cl = quick("\uD83D\uDCDE " + T.t("\u05D4\u05EA\u05E7\u05E9\u05E8"), v -> {
                    String ph = ePhone.getText().toString().trim();
                    if (ph.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF")); return; }
                    open(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + ph)));
                });
                LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(0, -2, 1f);
                ql.setMarginEnd(dp(8));
                TextView rq = quick("\uD83D\uDCDD " + T.t("\u05D1\u05E7\u05E9\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD"), v -> requestDetails());
                qa.addView(wa, ql);
                LinearLayout.LayoutParams ql2 = new LinearLayout.LayoutParams(0, -2, 1f);
                ql2.setMarginEnd(dp(8));
                qa.addView(rq, ql2);
                qa.addView(cl, new LinearLayout.LayoutParams(0, -2, 1f));
                card.addView(qa);
            }
            card.addView(body);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(10);
            box.addView(card, at, lp);
            stepBody[i] = body;
            stepCard[i] = card;
            stepHead[i] = h;
            stepSum[i] = sm;
        }
        // which step is open: a new ticket goes step by step, an existing one shows the summaries
        int first = -1;
        if (t.id == 0) first = eClient.getText().toString().trim().isEmpty() ? 0 : (eDesc.getText().toString().trim().isEmpty() && eTitle.getText().toString().trim().isEmpty()) ? 1 : -1;
        for (int k = 0; k < 5; k++) openStep(k, k == first);
        if (t.id == 0 && first < 0) openStep(1, true);
    }

    private TextView quick(String text, View.OnClickListener l) {
        TextView b = Ui.text(this, text, 14, Theme.MINT, true);
        b.setGravity(android.view.Gravity.CENTER);
        b.setPadding(dp(8), dp(9), dp(8), dp(9));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0x1A3FB68B);
        g.setCornerRadius(dp(10));
        g.setStroke(dp(1), 0x553FB68B);
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    /** Moves box's children [from, to) into a new vertical container placed where they were. */
    private LinearLayout wrap(LinearLayout box, int from, int to) {
        java.util.List<View> vs = new java.util.ArrayList<>();
        for (int i = from; i < to && i < box.getChildCount(); i++) vs.add(box.getChildAt(i));
        for (View v : vs) box.removeView(v);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        for (View v : vs) c.addView(v);
        box.addView(c, Math.min(from, box.getChildCount()));
        return c;
    }

    /** The tools bar: the sections outside the steps open from here; the note field stays in the bottom bar. */
    private TextView toolsHead;
    private View toolsBody;
    private boolean toolsReady;

    /** The tools bar folded to one line (its header) or open (the chips, wrapping). */
    private void toolsState() {
        if (toolsHead == null) return;
        boolean open = CallLogger.prefs(this).getBoolean("t_tools_open", false);
        toolsBody.setVisibility(open ? View.VISIBLE : View.GONE);
        toolsHead.setText((open ? "\u25B4 " : "\u25BE ") + "\uD83E\uDDF0 \u05E1\u05E8\u05D2\u05DC \u05DB\u05DC\u05D9\u05DD"
                + (toolsReady && !open ? "  \u00B7  \uD83D\uDCDD \u05D1\u05E7\u05E9\u05D4 \u05DE\u05D5\u05DB\u05E0\u05D4 \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA" : ""));
    }

    private void jumpChips(ViewGroup jumps) {
        jumps.removeAllViews();
        boolean ready = t != null && t.id > 0 && TplSuggest.get(this, t.id) != null;
        toolsReady = ready;
        Object[][] js0 = {
                {"\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DC\u05E7\u05D5\u05D7"), -4},
                {"\u2708\uFE0F " + T.t("\u05D8\u05DC\u05D2\u05E8\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7"), -6},
                {"\uD83D\uDCCB " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), -10},
                {"\uD83D\uDCF7 " + T.t("\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA"), 0},
                {"\u23F1\uFE0F " + T.t("\u05E9\u05E2\u05D5\u05EA \u05D5\u05D7\u05D5\u05DE\u05E8\u05D9\u05DD"), 1},
                {"\u270D\uFE0F " + T.t("\u05E1\u05D9\u05D5\u05DD \u05D5\u05D3\u05D5\u05D7 \u05E2\u05D1\u05D5\u05D3\u05D4"), 2},
                {"\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0"), -9},
                {"\u23F0 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA"), -3},
                {"\uD83D\uDCDD" + " " + T.t("\u05E8\u05E9\u05D9\u05DE\u05D4"), -5},
                {"\uD83D\uDCB0 " + T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8"), -2},
                {"\uD83D\uDC65 " + T.t("\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8"), 3},
                {"\uD83D\uDEF0\uFE0F " + T.t("\u05E0\u05D9\u05D8\u05D5\u05E8 \u05D4\u05E6\u05D9\u05D5\u05D3"), -11},
                {"\u2699\uFE0F " + T.t("\u05E4\u05E2\u05D5\u05DC\u05D5\u05EA"), -1}};
        java.util.List<Object[]> jl = new java.util.ArrayList<>(java.util.Arrays.asList(js0));
        if (!MonClient.on() || !Modules.on(this, Modules.MONITOR)) for (int i = jl.size() - 1; i >= 0; i--) if (((Integer) jl.get(i)[1]) == -11) jl.remove(i);
        if (ready) jl.add(0, new Object[]{"\uD83D\uDCDD \u05D1\u05E7\u05E9\u05D4 \u05DE\u05D5\u05DB\u05E0\u05D4 \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA", -7});
        else if (Sync.on() && t != null && t.id > 0) jl.add(jl.size() - 1, new Object[]{"\uD83D\uDCDD \u05D1\u05E7\u05E9\u05D4 \u05DC\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA (AI)", -8});
        Object[][] js = jl.toArray(new Object[0][]);
        for (Object[] j : js) {
            final int k = (Integer) j[1];
            final TextView c = Ui.text(this, (String) j[0], 13, Theme.TEXT_PRIMARY, true);
            c.setPadding(dp(12), dp(7), dp(12), dp(7));
            final android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(Theme.SURFACE_RAISED);
            g.setCornerRadius(dp(16));
            g.setStroke(dp(k == -7 ? 2 : 1), k == -7 ? Theme.MINT : Theme.HAIRLINE);
            c.setBackground(g);
            c.setOnClickListener(v -> {
                if (k == -7 || k == -8) { prepareRequest(); return; }
                if (k == -9) { speakMenu(); return; }
                if (k == -11) { monOpen(); return; }
                if (k == -10) { if (jTasks != null) { if (jTasks.getVisibility() != View.VISIBLE) { showAll = true; applyFields(); } scrollToView(jTasks); } return; }
                if (k == -4) { WaApp.clearNext(); waClient(); return; }
                if (k == -6) { WaApp.telegramNext(); waClient(); return; }
                if (k == -3) {   // a reminder linked to this ticket
                    readForm();
                    if (!persist()) return;
                    RemindersActivity.newFor(this, "ticket", t.id, Sync.cloudDoc("t", t.id), "#" + t.id + " " + t.title, t.clientName, t.clientPhone);
                    return;
                }
                if (k == -5) {   // the ticket's lists (equipment / purchases): choose or a new one attached
                    readForm();
                    if (!persist()) return;
                    RemindersActivity.listFor(this, "ticket", "", t.id, Sync.cloudDoc("t", t.id), "#" + t.id + " " + t.title, t.clientName);
                    return;
                }
                if (k == -2) {   // a quote only when asked for
                    readForm();
                    if (!persist()) return;
                    startActivity(new Intent(this, QuoteActivity.class).putExtra(QuoteActivity.EXTRA_TICKET, t.id));
                    return;
                }
                View sec = k == -1 ? actionsBody : tools[k];
                if (sec == null) return;
                boolean open = sec.getVisibility() != View.VISIBLE;
                if (k == -1) { toggleActions(); open = actionsBody.getVisibility() == View.VISIBLE; }
                else sec.setVisibility(open ? View.VISIBLE : View.GONE);
                if (open) { showAll = true; applyFields(); }
                g.setStroke(dp(open ? 2 : 1), open ? Theme.MINT : Theme.HAIRLINE);
                final View target = k == -1 ? actionsBody : sec;
                if (open) target.post(() -> scrollToView(target));
            });
            jumps.addView(c, new ViewGroup.MarginLayoutParams(-2, -2));
        }
        toolsState();
    }

    // ------------------------------------------------------------------ client: pick from the list, e-mail

    private void pickClient() {
        ClientPick.show(this, eClient.getText().toString().trim(), (n, ph) -> {
            eClient.setText(n);
            if (ph != null && !ph.isEmpty()) ePhone.setText(ph);
            String em = clientEmail(n, ph);
            if (em.isEmpty()) em = ClientPick.contactEmail(this, n, ph);   // picked from the phone's contacts
            if (!em.isEmpty()) eEmail.setText(em);
            if (stepSum[0] != null) openStep(0, true);
        });
    }

    private String clientEmail(String name, String phone) {
        try {
            ClientStore st = Data.get(this);
            int row = phone == null || phone.isEmpty() ? -1 : st.find(phone);
            if (row < 0) for (int r = 0; r < st.rows.size(); r++) if (st.name(r).equalsIgnoreCase(name)) { row = r; break; }
            return row < 0 ? "" : TasksActivity.emailOf(st, row);
        } catch (Exception e) { return ""; }
    }

    private String ticketEmail() {
        String e = t.id > 0 ? CallLogger.prefs(this).getString("tmail_" + t.id, "") : "";
        return e.isEmpty() && !t.clientName.isEmpty() ? clientEmail(t.clientName, t.clientPhone) : e;
    }

    // ------------------------------------------------------------------ AI: the subject, category and urgency from the description

    private void aiTicket(final Runnable then) {
        final String d = eDesc.getText().toString().trim();
        if (d.isEmpty() || !Sync.on() || Cloud.user() == null) {
            if (eTitle.getText().toString().trim().isEmpty() && !d.isEmpty()) eTitle.setText(localTitle(d));
            classifyNow(true);
            then.run();
            return;
        }
        aiBusy = true;
        stepSum[1].setText(summary(1));
        then.run();
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("kind", "ticket");
        m.put("text", d.length() > 900 ? d.substring(0, 900) : d);
        m.put("items", String.join(" | ", Categories.list(this)));
        m.put("lang", T.lang());
        m.put("by", Cloud.user().getUid());
        m.put("at", System.currentTimeMillis());
        final String titleBefore = eTitle.getText().toString().trim();
        Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
            final com.google.firebase.firestore.ListenerRegistration[] l = new com.google.firebase.firestore.ListenerRegistration[1];
            l[0] = ref.addSnapshotListener((doc, e) -> {
                if (doc == null || doc.getString("status") == null) return;
                if (l[0] != null) l[0].remove();
                aiBusy = false;
                Object o = doc.get("ticket");
                if (o instanceof java.util.Map) {
                    java.util.Map<?, ?> r = (java.util.Map<?, ?>) o;
                    String ti = String.valueOf(r.get("title") == null ? "" : r.get("title")).trim();
                    String cat = String.valueOf(r.get("category") == null ? "" : r.get("category")).trim();
                    String pr = String.valueOf(r.get("priority") == null ? "" : r.get("priority"));
                    String eq = String.valueOf(r.get("equipment") == null ? "" : r.get("equipment")).trim();
                    // the subject: unless typed by hand meanwhile
                    if (!ti.isEmpty() && eTitle.getText().toString().trim().equals(titleBefore) && (titleBefore.isEmpty() || t.id == 0)) eTitle.setText(ti);
                    if (!cat.isEmpty()) {
                        if (Categories.list(this).contains(cat)) { loadCategories(cat); autoCat = cat; }
                        else {
                            suggestedCat = cat;
                            newCatTv.setText("\u2795 " + T.t("AI \u05DE\u05E6\u05D9\u05E2 \u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 \u05D7\u05D3\u05E9\u05D4: ") + cat + " \u2013 " + T.t("\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DC\u05E8\u05E9\u05D9\u05DE\u05D4?"));
                            newCatTv.setVisibility(View.VISIBLE);
                            openStep(2, true);
                        }
                    }
                    int pi = java.util.Arrays.asList(TicketDb.PRIORITIES).indexOf(pr);
                    if (pi >= 0 && sPriority.getSelectedItemPosition() == java.util.Arrays.asList(TicketDb.PRIORITIES).indexOf("Normal")) sPriority.setSelection(pi);
                    if (!eq.isEmpty() && eEquip.getText().toString().trim().isEmpty()) eEquip.setText(eq);
                } else {
                    if (eTitle.getText().toString().trim().isEmpty()) eTitle.setText(localTitle(d));
                    classifyNow(true);
                }
                for (int k = 1; k <= 3; k++) if (stepBody[k] != null && stepBody[k].getVisibility() != View.VISIBLE) openStep(k, false);
            });
        }).addOnFailureListener(e -> {
            aiBusy = false;
            if (eTitle.getText().toString().trim().isEmpty()) eTitle.setText(localTitle(d));
            classifyNow(true);
            openStep(1, false);
        });
    }

    /** Without AI: the first words of the description. */
    private static String localTitle(String d) {
        String one = d.replace('\n', ' ').trim().split("[.!?\u060C;]")[0].trim();
        String[] w = one.split("\\s+");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.length && i < 6; i++) b.append(i == 0 ? "" : " ").append(w[i]);
        return b.toString();
    }

    private void scrollToView(View v) {
        if (formScroll == null || v == null) return;
        int y = 0;
        View p = v;
        while (p != null && p != formScroll) { y += p.getTop(); p = p.getParent() instanceof View ? (View) p.getParent() : null; }
        formScroll.smoothScrollTo(0, Math.max(0, y - dp(10)));
    }

    private LinearLayout actionsBody;
    private TextView actionsHead;

    /** The many action buttons (ask, scan, suppliers, meeting, paste, call, share, task, quote, summary, delete): folded under one header. */
    private void foldActions(LinearLayout box, int from, int to, int from2) {
        java.util.List<View> vs = new java.util.ArrayList<>();
        for (int i = from2; i < box.getChildCount(); i++) vs.add(0, box.getChildAt(i));   // call / share / task / quote / summary first
        java.util.List<View> first = new java.util.ArrayList<>();
        for (int i = from; i < to; i++) first.add(box.getChildAt(i));
        java.util.List<View> all = new java.util.ArrayList<>();
        for (int i = vs.size() - 1; i >= 0; i--) all.add(vs.get(i));
        all.addAll(first);
        for (View v : all) box.removeView(v);
        actionsHead = Ui.text(this, "", 15, Theme.MINT, true);
        actionsHead.setPadding(0, dp(18), 0, dp(6));
        actionsHead.setOnClickListener(v -> toggleActions());
        actionsBody = new LinearLayout(this);
        actionsBody.setOrientation(LinearLayout.VERTICAL);
        Flow chips = new Flow(this, dp(8), dp(8));
        chips.setPadding(0, dp(4), 0, dp(4));
        for (View v : all) {
            // a row of buttons -> its buttons become compact chips that wrap (no long list, nothing off the screen)
            if (v instanceof LinearLayout && ((LinearLayout) v).getOrientation() == LinearLayout.HORIZONTAL && allButtons((LinearLayout) v)) {
                LinearLayout r = (LinearLayout) v;
                java.util.List<View> bs = new java.util.ArrayList<>();
                for (int i = 0; i < r.getChildCount(); i++) bs.add(r.getChildAt(i));
                r.removeAllViews();
                for (View b : bs) { chipStyle((Button) b); chips.addView(b, new ViewGroup.MarginLayoutParams(-2, -2)); }
            } else actionsBody.addView(v);
        }
        actionsBody.addView(chips, 0, new LinearLayout.LayoutParams(-1, -2));
        int at = Math.min(from, box.getChildCount());
        box.addView(actionsHead, at);
        box.addView(actionsBody, at + 1);
        jActions = actionsHead;
        actionsHead.setVisibility(View.VISIBLE);
        boolean open = CallLogger.prefs(this).getBoolean("t_actions_open", false);
        actionsBody.setVisibility(open ? View.VISIBLE : View.GONE);
        actionsHead.setText((open ? "\u25B4 " : "\u25BE ") + "\u2699\uFE0F " + T.t("\u05E4\u05E2\u05D5\u05DC\u05D5\u05EA: \u05D4\u05EA\u05E7\u05E9\u05E8, \u05E9\u05EA\u05E3, \u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7, \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8, \u05DE\u05E9\u05D9\u05DE\u05D4, \u05E1\u05E4\u05E7\u05D9\u05DD, \u05E4\u05D2\u05D9\u05E9\u05D4\u2026"));
    }

    private static boolean allButtons(LinearLayout r) {
        if (r.getChildCount() == 0) return false;
        for (int i = 0; i < r.getChildCount(); i++) if (!(r.getChildAt(i) instanceof Button)) return false;
        return true;
    }

    private void chipStyle(Button b) {
        b.setTextSize(13);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setStateListAnimator(null);
        b.setTextColor(Theme.TEXT_PRIMARY);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(1), Theme.HAIRLINE);
        b.setBackground(g);
    }

    private void toggleActions() {
        boolean open = actionsBody.getVisibility() != View.VISIBLE;
        actionsBody.setVisibility(open ? View.VISIBLE : View.GONE);
        CallLogger.prefs(this).edit().putBoolean("t_actions_open", open).apply();
        actionsHead.setText((open ? "\u25B4 " : "\u25BE ") + "\u2699\uFE0F " + T.t("\u05E4\u05E2\u05D5\u05DC\u05D5\u05EA: \u05D4\u05EA\u05E7\u05E9\u05E8, \u05E9\u05EA\u05E3, \u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7, \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8, \u05DE\u05E9\u05D9\u05DE\u05D4, \u05E1\u05E4\u05E7\u05D9\u05DD, \u05E4\u05D2\u05D9\u05E9\u05D4\u2026"));
    }

    private TextView floatBtn(String label, int bgc, int fg, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(fg);
        b.setTextSize(17);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(android.view.Gravity.CENTER);
        b.setMaxLines(1);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setIncludeFontPadding(false);
        // shrink the label to fit on one line (large system font / narrow phone) instead of wrapping and being cut
        b.setAutoSizeTextTypeUniformWithConfiguration(10, 17, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(bgc);
        g.setCornerRadius(dp(Theme.R_BUTTON));
        g.setStroke(dp(1), Theme.HAIRLINE);
        b.setBackground(g);
        b.setElevation(dp(6));
        b.setOnClickListener(l);
        return b;
    }

    /** \u2705 from the floating bar: status Closed and save (then the usual "send a summary?" question). */
    private void closeTicket() {
        int i = java.util.Arrays.asList(TicketDb.STATUSES).indexOf("Closed");
        if (i >= 0) sStatus.setSelection(i);
        save();
    }

    private void readForm() {
        t.clientName = eClient.getText().toString().trim();
        t.clientPhone = ePhone.getText().toString().trim();
        t.title = eTitle.getText().toString().trim();
        t.description = eDesc.getText().toString().trim();
        t.status = TicketDb.STATUSES[sStatus.getSelectedItemPosition()];
        t.priority = TicketDb.PRIORITIES[sPriority.getSelectedItemPosition()];
        t.category = String.valueOf(sCategory.getSelectedItem());
        t.equipment = eEquip.getText().toString().trim();
        t.mac = TicketDb.formatMac(eMac.getText().toString());
        t.outsource = eOutsource.getText().toString().trim();
        int pi = sProvider.getSelectedItemPosition();
        t.provider = pi <= 0 || pi > providerNames.size() ? "" : providerNames.get(pi - 1);
        t.followupAt = followupAt;
        if (sOutStatus != null) t.outStatus = Outsource.KEYS[sOutStatus.getSelectedItemPosition()];
    }

    @Override
    protected void onResume() {
        super.onResume();
        // its updates are seen here: no pop-up, and the one waiting in the status bar is cleared
        monRefresh();
        if (t != null && t.id > 0) {
            TicketAlert.onScreen = t.id;
            try { getSystemService(android.app.NotificationManager.class).cancel(770000 + (int) (t.id % 100000)); } catch (Exception ignored) { Err.log(ignored); }
        }
        if (!sugShown && t != null && t.id > 0 && TplSuggest.get(this, t.id) != null) {
            sugShown = true;
            getIntent().removeExtra(TplSuggest.EXTRA);
            if (history != null) history.post(this::approveSuggestion);
        }
        if (ticketTasks != null && t != null) { ticketTasks.ticketId = t.id; ticketTasks.refresh(); }
        if (people != null && t != null) { people.refresh(t); people.resume(t); }
        if (t != null && t.id > 0) Sync.refreshNotes(t.id, () -> { if (isFinishing() || history == null) return; showHistory(); showPhotos(); });
        // \uD83D\uDCF7 live: a picture / message from the client appears here while the ticket is open
        TicketAlert.screenRefresh = new java.lang.ref.WeakReference<>(liveRefresh);
        if (notesWatch != null) notesWatch.remove();
        notesWatch = t != null && t.id > 0 ? Sync.watchNotes(t.id) : null;
        QuickTicketActivity.askListener = new java.lang.ref.WeakReference<>(askL);
        if (history != null) history.post(this::askPending);
        if (sProvider != null) {
            int pi = sProvider.getSelectedItemPosition();
            loadProviders(pi <= 0 || pi > providerNames.size() ? "" : providerNames.get(pi - 1));
            loadCategories(String.valueOf(sCategory.getSelectedItem()));
        }
    }

    /** MAC addresses from the client's Excel row, column "Optimac" (or any column with "mac" in its title). */
    private java.util.List<String> excelMacs(String name, String phone) {
        java.util.List<String> out = new java.util.ArrayList<>();
        ClientStore s = Data.get(this);
        int row = phone.isEmpty() ? -1 : s.find(phone);
        if (row < 0 && !name.isEmpty()) {
            for (int r = 0; r < s.rows.size(); r++) if (s.name(r).equalsIgnoreCase(name)) { row = r; break; }
        }
        if (row < 0) return out;
        java.util.List<Integer> cols = new java.util.ArrayList<>();
        for (int c = 0; c < s.headers.size(); c++) {
            if (s.headers.get(c).toLowerCase(java.util.Locale.ROOT).contains("optimac")) cols.add(c);
        }
        if (cols.isEmpty()) {
            for (int c = 0; c < s.headers.size(); c++) {
                if (s.headers.get(c).toLowerCase(java.util.Locale.ROOT).contains("mac")) cols.add(c);
            }
        }
        for (int c : cols) {
            for (String part : s.rows.get(row).get(c).split("[,;/|\\s]+")) {
                String m = TicketDb.formatMac(part);
                if (TicketDb.isValidMac(m) && !out.contains(m)) out.add(m);
            }
        }
        return out;
    }

    /** Pick a MAC address already used in this client's earlier tickets. */
    private void chooseMac() {
        final java.util.List<String[]> macs = new java.util.ArrayList<>();
        for (String m : excelMacs(eClient.getText().toString().trim(), ePhone.getText().toString().trim())) {
            macs.add(new String[]{m, T.t("\u05DE\u05D4\u05D0\u05E7\u05E1\u05DC (Optimac)")});
        }
        for (String[] m : db.macsForClient(eClient.getText().toString().trim(), ePhone.getText().toString().trim())) {
            boolean dup = false;
            for (String[] x : macs) if (x[0].equals(m[0])) dup = true;
            if (!dup) macs.add(m);
        }
        if (macs.isEmpty()) {
            toast(T.t("\u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA MAC \u05E7\u05D5\u05D3\u05DE\u05D5\u05EA \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D6\u05D4 - \u05D4\u05E7\u05DC\u05D3 \u05D9\u05D3\u05E0\u05D9\u05EA"));
            return;
        }
        String[] labels = new String[macs.size()];
        for (int i = 0; i < macs.size(); i++) {
            String eq = macs.get(i)[1];
            labels[i] = macs.get(i)[0] + (eq.isEmpty() ? "" : "\n" + eq);
        }
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05DB\u05EA\u05D5\u05D1\u05D5\u05EA MAC \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7"))
                .setItems(labels, (d, w) -> {
                    eMac.setText(macs.get(w)[0]);
                    if (eEquip.getText().toString().trim().isEmpty()) eEquip.setText(macs.get(w)[1]);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** Long press on the client name: open that client's card for editing. */
    private void openClientForEdit() {
        ClientStore s = Data.get(this);
        String name = eClient.getText().toString().trim();
        String phone = ePhone.getText().toString().trim();
        int row = phone.isEmpty() ? -1 : s.find(phone);
        if (row < 0 && !name.isEmpty()) {
            for (int r = 0; r < s.rows.size(); r++) if (s.name(r).equalsIgnoreCase(name)) { row = r; break; }
        }
        if (row < 0) {
            new AlertDialog.Builder(this)
                    .setMessage(T.t("\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA. \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9?"))
                    .setPositiveButton(T.t("\u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9"), (d, w) -> startActivity(new Intent(this, ClientEditActivity.class)))
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .show();
            return;
        }
        startActivity(new Intent(this, ClientEditActivity.class).putExtra(DetailActivity.EXTRA_ROW, row));
    }

    private void loadCategories(String selected) {
        java.util.List<String> items = Categories.list(this);
        if (selected != null && !selected.isEmpty() && !items.contains(selected)) items.add(selected);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sCategory.setAdapter(a);
        int i = items.indexOf(selected);
        if (i < 0) i = items.indexOf("\u05D0\u05D7\u05E8");
        if (i < 0) i = items.indexOf(T.t("\u05D0\u05D7\u05E8"));
        sCategory.setSelection(Math.max(i, 0));
    }

    private void loadProviders(String selected) {
        providerNames.clear();
        for (TicketDb.Provider p : db.providers()) providerNames.add(p.name);
        if (!selected.isEmpty() && !providerNames.contains(selected)) providerNames.add(selected);
        java.util.List<String> items = new java.util.ArrayList<>();
        items.add(T.t("\u05DC\u05DC\u05D0"));
        items.addAll(providerNames);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sProvider.setAdapter(a);
        sProvider.setSelection(selected.isEmpty() ? 0 : providerNames.indexOf(selected) + 1);
    }

    /** Notes history; tap a note to delete it. */
    private final NoteSum.State histState = new NoteSum.State();

    private void showHistory() {
        history.removeAllViews();
        java.util.List<TicketDb.Note> notes = t.id > 0 ? db.notes(t.id) : new java.util.ArrayList<>();
        // Linked tasks / meetings / reminders / files show in the history too, by their time (tap = open).
        java.util.List<Related.Item> rel = Related.forTicket(this, t);
        final java.util.List<Object> merged = new java.util.ArrayList<>();
        if (!rel.isEmpty()) {
            history.addView(Theme.body(this, "\uD83D\uDD17 " + T.t("\u05DE\u05E7\u05D5\u05E9\u05E8 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4: ") + rel.size(), Theme.TEXT_SECONDARY));
            java.util.Collections.reverse(rel);
            int ni = 0;
            for (Related.Item it : rel) {
                while (ni < notes.size() && notes.get(ni).time <= it.at) merged.add(notes.get(ni++));
                merged.add(it);
            }
            while (ni < notes.size()) merged.add(notes.get(ni++));
        } else merged.addAll(notes);
        if (merged.isEmpty()) {
            history.addView(Theme.body(this, T.t("\u05D0\u05D9\u05DF \u05D4\u05E2\u05E8\u05D5\u05EA \u05E2\u05D3\u05D9\u05D9\u05DF."), Theme.TEXT_SECONDARY));
            return;
        }
        TextView rd = Ui.text(this, "\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0 \u05D4\u05E2\u05E8\u05D5\u05EA / \u05E1\u05D9\u05DB\u05D5\u05DD \u05D1\u05E7\u05D5\u05DC"), 14, 0xFF58A6FF, true);   // read aloud, right on the history
        rd.setPadding(0, dp(4), 0, dp(6));
        rd.setOnClickListener(v -> speakMenu());
        history.addView(rd);
        java.util.List<String> texts = new java.util.ArrayList<>();
        for (Object o : merged) {
            if (o instanceof Related.Item) { Related.Item it = (Related.Item) o; texts.add(NoteSum.SHOWN_ONLY + TicketDb.fmt(it.at) + "  " + it.icon + " " + it.text + (it.sub.isEmpty() ? "" : " \u00B7 " + it.sub)); }
            else { TicketDb.Note n = (TicketDb.Note) o; texts.add(TicketDb.fmt(n.time) + "  " + n.text); }
        }
        String ctx = T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA: ") + t.title + " \u00B7 " + T.t("\u05DC\u05E7\u05D5\u05D7: ") + t.clientName + " \u00B7 " + T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ") + t.status
                + (t.provider.isEmpty() ? "" : " \u00B7 " + T.t("\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA: ") + t.provider)
                + (t.description.isEmpty() ? "" : " \u00B7 " + (t.description.length() > 300 ? t.description.substring(0, 300) : t.description));
        NoteSum.render(this, history, "t" + t.id, ctx, texts, false, histState, (into, i) -> {
            Object o = merged.get(i);
            if (o instanceof Related.Item) {
                into.addView(Related.row(this, (Related.Item) o));
                android.view.View line = new android.view.View(this);
                line.setBackgroundColor(Theme.HAIRLINE);
                into.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2 + 1)));
            } else noteRow(into, (TicketDb.Note) o);
        }, this::showHistory);
    }

    private void noteRow(LinearLayout into, final TicketDb.Note n) {
        {
            TextView tv = new TextView(this);
            tv.setText(TicketDb.fmt(n.time) + "\n" + n.text);
            tv.setTextSize(Theme.BODY);
            tv.setTextColor(Theme.TEXT_PRIMARY);
            tv.setTypeface(Theme.typeface(0));
            tv.setLetterSpacing(0f);
            tv.setLineSpacing(dp(4), 1f);
            tv.setPadding(0, dp(8), 0, dp(8));
            if (n.text.startsWith("\uD83D\uDCDD") && TplSuggest.get(this, t.id) != null) { tv.setOnClickListener(v -> approveSuggestion()); } else
            tv.setOnClickListener(v -> noteActions(n));
            tv.setOnLongClickListener(v -> { noteActions(n); return true; });
            into.addView(tv);
            android.view.View line = new android.view.View(this);
            line.setBackgroundColor(Theme.HAIRLINE);
            into.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2 + 1)));
        }
    }

    /** A note of the ticket: copy it, make it a reminder / task, send it by WhatsApp, or delete it. */
    /** \uD83D\uDD0A Read the ticket aloud: all of it, the description, the last note, or notes I pick. */
    private void speakMenu() {
        readForm();
        if (Speak.speaking()) { Speak.stop(); return; }
        final List<TicketDb.Note> notes = t.id > 0 ? db.notes(t.id) : new java.util.ArrayList<>();
        String[] opts = {"\uD83D\uDCCB " + T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DB\u05D5\u05DC\u05D4 (\u05E2\u05DD 3 \u05D4\u05E2\u05E8\u05D5\u05EA \u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA)"), "\uD83D\uDCDD " + T.t("\u05D4\u05EA\u05D9\u05D0\u05D5\u05E8"),
                "\uD83D\uDCAC " + T.t("\u05D4\u05D4\u05E2\u05E8\u05D4 / \u05D4\u05EA\u05D2\u05D5\u05D1\u05D4 \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"), "\u2611\uFE0F " + T.t("\u05D1\u05D7\u05E8 \u05D4\u05E2\u05E8\u05D5\u05EA \u05DC\u05D4\u05E7\u05E8\u05D0\u05D4\u2026"), "\u23F9 " + T.t("\u05E2\u05E6\u05D5\u05E8"),
                "\uD83C\uDF99\uFE0F " + T.t("\u05D4\u05E7\u05E8\u05D0 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05D5\u05D4\u05E9\u05D1 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05D5\u05DC"), "\uD83E\uDD16 " + T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D4-AI \u05E9\u05DC \u05D4\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D4")};
        new AlertDialog.Builder(this).setTitle("\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0\u05D4 \u05D1\u05E7\u05D5\u05DC")).setItems(opts, (d, w) -> {
            if (w == 0) Speak.say(this, Speak.ticket(t, notes, 3));
            else if (w == 1) Speak.say(this, t.description.trim().isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05EA\u05D9\u05D0\u05D5\u05E8") : t.description);
            else if (w == 2) Speak.say(this, notes.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05D4\u05E2\u05E8\u05D5\u05EA") : notes.get(notes.size() - 1).text);
            else if (w == 3) {
                if (notes.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05D4\u05E2\u05E8\u05D5\u05EA")); return; }
                final String[] items = new String[notes.size()];
                final boolean[] on = new boolean[notes.size()];
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ROOT);
                for (int i = 0; i < notes.size(); i++) {
                    String x = notes.get(i).text.replace('\n', ' ');
                    items[i] = f.format(new java.util.Date(notes.get(i).time)) + "  " + (x.length() > 90 ? x.substring(0, 90) + "\u2026" : x);
                }
                new AlertDialog.Builder(this).setTitle("\u2611\uFE0F " + T.t("\u05D0\u05D9\u05DC\u05D5 \u05D4\u05E2\u05E8\u05D5\u05EA \u05DC\u05D4\u05E7\u05E8\u05D9\u05D0?"))
                        .setMultiChoiceItems(items, on, (q, i, c) -> on[i] = c)
                        .setPositiveButton("\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0"), (q, z) -> {
                            StringBuilder sb = new StringBuilder();
                            for (int i = 0; i < on.length; i++) if (on[i]) sb.append(notes.get(i).text.trim()).append(". ");
                            Speak.say(this, sb.length() == 0 ? T.t("\u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8\u05D5 \u05D4\u05E2\u05E8\u05D5\u05EA") : sb.toString());
                        }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
            } else if (w == 6) {
                NoteSum.Sum s = NoteSum.cached(this, "t" + t.id, new java.util.ArrayList<>());
                if (s == null || s.lines == null || s.lines.length == 0) { Speak.say(this, T.t("\u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05E1\u05D9\u05DB\u05D5\u05DD. \u05D4\u05E1\u05D9\u05DB\u05D5\u05DD \u05E0\u05D5\u05E6\u05E8 \u05DB\u05E9\u05D9\u05E9 \u05D4\u05E8\u05D1\u05D4 \u05D4\u05E2\u05E8\u05D5\u05EA.")); return; }
                StringBuilder sb = new StringBuilder(T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05E7\u05E8\u05D9\u05D0\u05D4 ") + t.id + ". ");
                for (String l : s.lines) sb.append(l).append(". ");
                Speak.say(this, sb.toString());
            } else if (w == 5) {
                if (t.clientPhone.trim().isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7")); return; }
                if (!persist()) return;
                startActivity(new Intent(this, VoiceReplyActivity.class).putExtra("target", "t:" + t.id)
                        .putExtra("who", t.clientName.isEmpty() ? t.clientPhone : t.clientName).putExtra("phone", t.clientPhone)
                        .putExtra("text", notes.isEmpty() ? t.title : notes.get(notes.size() - 1).text));
            } else Speak.stop();
        }).show();
    }

    private void noteActions(final TicketDb.Note n) {
        final String text = n.text.trim();
        final String phone = t.clientPhone == null ? "" : t.clientPhone.trim();
        final java.util.List<String> items = new java.util.ArrayList<>();
        final java.util.List<Runnable> acts = new java.util.ArrayList<>();
        items.add("\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0 \u05D1\u05E7\u05D5\u05DC"));
        acts.add(() -> Speak.say(this, text));
        items.add("\uD83D\uDCCB " + T.t("\u05D4\u05E2\u05EA\u05E7"));
        acts.add(() -> {
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("note", text));
            toast(T.t("\u05D4\u05D4\u05E2\u05E8\u05D4 \u05D4\u05D5\u05E2\u05EA\u05E7\u05D4"));
        });
        items.add("\uD83D\uDD14 " + T.t("\u05D4\u05E4\u05D5\u05DA \u05DC\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA"));
        acts.add(() -> {
            if (!persist()) return;
            RemindersActivity.newFor(this, "ticket", t.id, Sync.cloudDoc("t", t.id), "#" + t.id + " " + t.title, t.clientName, t.clientPhone, text);
        });
        items.add("\u2705 " + T.t("\u05D4\u05E4\u05D5\u05DA \u05DC\u05DE\u05E9\u05D9\u05DE\u05D4"));
        acts.add(() -> {
            readForm();
            if (!persist()) return;
            Tasks.Task k = new Tasks.Task();
            String first = text.split("\n", 2)[0].trim();
            k.title = first.length() > 80 ? first.substring(0, 80) + "\u2026" : first;
            k.notes = text + "\n\n\uD83C\uDFAB " + T.t("\u05DE\u05E7\u05E8\u05D9\u05D0\u05D4") + " #" + t.id + " " + t.title;
            k.client = t.clientName;
            k.phone = t.clientPhone;
            k.ticketId = t.id;
            Tasks.save(this, k);
            db.addNote(t.id, T.t("\u2705 \u05E0\u05E4\u05EA\u05D7\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D4\u05E2\u05E8\u05D4: ") + k.title);
            toast(T.t("\u05E0\u05D5\u05E6\u05E8\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4: ") + k.title);
            startActivity(new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, k.id));
        });
        if (!phone.isEmpty()) {
            items.add("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DC\u05E7\u05D5\u05D7") + " (" + (t.clientName.isEmpty() ? phone : t.clientName) + ")");
            acts.add(() -> open(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(text)))));
        }
        items.add("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 \u05DC\u05D1\u05D7\u05D9\u05E8\u05EA \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8"));
        acts.add(() -> open(WaApp.view(Uri.parse("https://wa.me/?text=" + Uri.encode(text)))));
        items.add("\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05E7 \u05DE\u05D4\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D4"));
        acts.add(() -> new AlertDialog.Builder(this)
                .setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05E9\u05D5\u05E8\u05D4 \u05D4\u05D6\u05D0\u05EA \u05DE\u05D4\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D4?\n\n") + n.text)
                .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d, w) -> Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05E2\u05E8\u05D4"), () -> {
                    db.deleteNote(n.id);
                    showHistory();
                }))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show());
        new AlertDialog.Builder(this)
                .setTitle(text.length() > 120 ? text.substring(0, 120) + "\u2026" : text)
                .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .show();
    }

    // ------------------------------------------------------------------ \uD83D\uDCAC quick WhatsApp from the ticket

    private static final int REQ_WA_CONTACT = 74;
    private String[] waTo;          // {name, international number}
    private String waText = "";
    private boolean waAwaitPhoto;

    /** Tap: WhatsApp to the client (no phone \u2013 the menu). */
    private void waQuick() {
        readForm();
        String ph = t.clientPhone == null ? "" : t.clientPhone.trim();
        if (ph.isEmpty()) { waMenu(); return; }
        waCompose(new String[]{t.clientName.isEmpty() ? ph : t.clientName, DetailActivity.whatsAppNumber(ph)});
    }

    /** Long press: to whom \u2013 the client, the technician, the provider, a team member, a contact, another number. */
    private void waMenu() {
        readForm();
        if (!persist()) return;
        final List<String> names = new java.util.ArrayList<>();
        final List<String[]> to = new java.util.ArrayList<>();
        if (!t.clientPhone.trim().isEmpty()) {
            names.add("\uD83D\uDC64 " + T.t("\u05D4\u05DC\u05E7\u05D5\u05D7") + " \u2013 " + (t.clientName.isEmpty() ? t.clientPhone : t.clientName));
            to.add(new String[]{t.clientName.isEmpty() ? t.clientPhone : t.clientName, DetailActivity.whatsAppNumber(t.clientPhone)});
        }
        Team.Member tech = t.assignee.isEmpty() ? null : Team.byName(this, t.assignee);
        if (tech != null && !tech.phone.trim().isEmpty()) {
            names.add("\uD83D\uDC77 " + T.t("\u05D4\u05D0\u05D9\u05E9 \u05D4\u05DE\u05D8\u05E4\u05DC") + " \u2013 " + tech.name);
            to.add(new String[]{tech.name, DetailActivity.whatsAppNumber(tech.phone)});
        }
        if (t.provider != null && !t.provider.isEmpty()) for (TicketDb.Provider p : db.providers())
            if (p.name.equals(t.provider) && !p.phone.trim().isEmpty()) {
                names.add("\uD83C\uDFED " + T.t("\u05D4\u05E1\u05E4\u05E7") + " \u2013 " + p.name);
                to.add(new String[]{p.name, DetailActivity.whatsAppNumber(p.phone)});
            }
        for (Team.Member m : Team.list(this)) {
            if (m.phone.trim().isEmpty() || (tech != null && m.name.equals(tech.name))) continue;
            names.add("\uD83D\uDC65 " + m.name);
            to.add(new String[]{m.name, DetailActivity.whatsAppNumber(m.phone)});
        }
        names.add("\uD83D\uDCC7 " + T.t("\u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8\u2026"));
        to.add(null);
        names.add("\u270D\uFE0F " + T.t("\u05DE\u05E1\u05E4\u05E8 \u05D0\u05D7\u05E8\u2026"));
        to.add(new String[]{"", ""});
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 \u05DC\u05DE\u05D9 \u05DC\u05E9\u05DC\u05D5\u05D7?"))
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    String[] x = to.get(w);
                    if (x == null) {
                        try {
                            startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_WA_CONTACT);
                        } catch (Exception e) { toast(T.t("\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7\u05D5")); }
                    } else if (x[1].isEmpty()) {
                        final EditText e = new EditText(this);
                        e.setInputType(InputType.TYPE_CLASS_PHONE);
                        e.setHint("05X-XXXXXXX");
                        new AlertDialog.Builder(this).setTitle(T.t("\u05DE\u05E1\u05E4\u05E8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")).setView(e)
                                .setPositiveButton(T.t("\u05D4\u05DE\u05E9\u05DA"), (q, z) -> {
                                    String n = e.getText().toString().trim();
                                    if (!n.isEmpty()) waCompose(new String[]{n, DetailActivity.whatsAppNumber(n)});
                                })
                                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
                    } else waCompose(x);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    /** The message: text (ready), then send as is / take a photo and send it / a photo of the ticket. */
    private void waCompose(final String[] to) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(18), dp(6), dp(18), 0);
        f.addView(Ui.text(this, T.t("\u05D0\u05DC: ") + to[0], 14, Theme.TEXT_SECONDARY, true));
        final EditText e = new EditText(this);
        e.setMinLines(3);
        e.setText(T.t("\u05D1\u05E7\u05E9\u05E8 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + " \u2013 " + t.title + "\n");
        Greet.apply(this, e, to[1], to[0]);
        f.addView(e);
        final AlertDialog[] dlg = new AlertDialog[1];
        Button txt = Theme.primaryButton(this, "\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7 \u05D4\u05D5\u05D3\u05E2\u05D4"));
        txt.setOnClickListener(v -> { dlg[0].dismiss(); waTo = to; waText = e.getText().toString().trim(); waSend(null); });
        f.addView(txt);
        Button cam = Theme.secondaryButton(this, "\uD83D\uDCF7 " + T.t("\u05E6\u05DC\u05DD, \u05E6\u05E8\u05E3 \u05D5\u05E9\u05DC\u05D7"));
        cam.setOnClickListener(v -> {
            dlg[0].dismiss();
            waTo = to; waText = e.getText().toString().trim(); waAwaitPhoto = true;
            Media.takePhoto(this, t.id);
        });
        f.addView(cam);
        final List<java.io.File> ph = Media.photos(this, t.id);
        if (!ph.isEmpty()) {
            Button old = Theme.secondaryButton(this, "\uD83D\uDDBC\uFE0F " + T.t("\u05EA\u05DE\u05D5\u05E0\u05D4 \u05DE\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 (") + ph.size() + ")");
            old.setOnClickListener(v -> {
                String[] items = new String[ph.size()];
                for (int i = 0; i < ph.size(); i++) items[i] = "\uD83D\uDCF7 " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ROOT).format(new java.util.Date(ph.get(i).lastModified()));
                new AlertDialog.Builder(this).setTitle(T.t("\u05D0\u05D9\u05D6\u05D5 \u05EA\u05DE\u05D5\u05E0\u05D4?"))
                        .setItems(items, (q, w) -> { dlg[0].dismiss(); waTo = to; waText = e.getText().toString().trim(); waSend(ph.get(w)); }).show();
            });
            f.addView(old);
        }
        dlg[0] = new AlertDialog.Builder(this).setTitle("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"))
                .setView(f).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    /** Opens WhatsApp on that chat with the text (and the photo), and logs it in the ticket. */
    private void waSend(java.io.File img) {
        if (waTo == null) return;
        String num = waTo[1].replaceAll("[^0-9]", "");
        try {
            if (img == null) {
                open(WaApp.view(Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(waText))));
            } else {
                java.io.File dir = new java.io.File(getCacheDir(), "share");
                dir.mkdirs();
                java.io.File copy = new java.io.File(dir, "wa_t" + t.id + "_" + System.currentTimeMillis() + ".jpg");
                try (java.io.InputStream in = new java.io.FileInputStream(img); java.io.OutputStream out = new java.io.FileOutputStream(copy)) {
                    byte[] b = new byte[64 * 1024]; int n;
                    while ((n = in.read(b)) > 0) out.write(b, 0, n);
                }
                Intent s = new Intent(Intent.ACTION_SEND).setType("image/jpeg")
                        .putExtra(Intent.EXTRA_STREAM, FilesProvider.uriFor(copy))
                        .putExtra(Intent.EXTRA_TEXT, waText)
                        .putExtra("jid", num + "@s.whatsapp.net")      // straight to this chat (WhatsApp / Business)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(WaApp.send(s));
            }
            Greet.sent(this, waTo[1], waTo[0], waText);
            ChatCommit.check(this, waText, waTo[0], waTo[1], "t:" + t.id, true);
            db.addNote(t.id, "\uD83D\uDCAC " + T.t("\u05E0\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC") + waTo[0] + ": " + waText + (img != null ? "\n\uD83D\uDCF7 " + T.t("\u05E6\u05D5\u05E8\u05E4\u05D4 \u05EA\u05DE\u05D5\u05E0\u05D4") : ""));
            showHistory();
        } catch (Exception e) {
            toast(T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7: ") + e.getMessage());
        }
        waTo = null;
    }

    /** Sends the ticket to the chosen outsourcing provider by WhatsApp or email. */
    private void sendToProvider(boolean whatsapp) {
        readForm();
        if (t.provider.isEmpty()) {
            toast(T.t("\u05D1\u05D7\u05E8 \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA"));
            return;
        }
        TicketDb.Provider p = db.providerByName(t.provider);
        String phone = p == null ? "" : p.phone.trim();
        String email = p == null ? "" : p.email.trim();
        if (whatsapp && phone.isEmpty()) {
            toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA - \u05D4\u05D5\u05E1\u05E3 \u05D0\u05D5\u05EA\u05D5 \u05D1'\u05E0\u05D9\u05D4\u05D5\u05DC'"));
            return;
        }
        if (!whatsapp && email.isEmpty()) {
            toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05D9\u05D9\u05DC \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA - \u05D4\u05D5\u05E1\u05E3 \u05D0\u05D5\u05EA\u05D5 \u05D1'\u05E0\u05D9\u05D4\u05D5\u05DC'"));
            return;
        }
        chooseTemplate(tpl -> askProviderFollowup(() -> doSend(whatsapp, phone, email, tpl)));
    }

    /** Further messages with the outsourced provider: a question, an answer to his question, asking for an update, or free text;
     *  to the provider or a person there, by WhatsApp or e-mail. Logged in the notes; his reply comes back into the notes. */
    private void providerThread() {
        readForm();
        if (t.provider.isEmpty()) { toast(T.t("\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D3\u05DD \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA")); return; }
        if (!persist()) return;
        final TicketDb.Provider pv = db.providerByName(t.provider);
        final java.util.List<String[]> to = new java.util.ArrayList<>();   // name, phone, email
        to.add(new String[]{t.provider, pv == null ? "" : pv.phone.trim(), pv == null ? "" : pv.email.trim()});
        for (String[] pp : Ask.providerPeople(this, t.provider)) to.add(new String[]{pp[0], pp[1], ""});
        final String[] kinds = {"\u2753 " + T.t("\u05E9\u05D0\u05DC\u05D4 \u05E0\u05D5\u05E1\u05E4\u05EA"), "\u21A9\uFE0F " + T.t("\u05EA\u05E9\u05D5\u05D1\u05D4 \u05DC\u05E9\u05D0\u05DC\u05D4 \u05E9\u05DC\u05D5"),
                "\uD83D\uDD14 " + T.t("\u05D1\u05E7\u05E9\u05EA \u05E2\u05D3\u05DB\u05D5\u05DF / \u05DE\u05E2\u05E7\u05D1"), "\u270F\uFE0F " + T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D7\u05D5\u05E4\u05E9\u05D9\u05EA")};
        new AlertDialog.Builder(this).setTitle("\uD83D\uDD01 " + t.provider).setItems(kinds, (d0, k) -> {
            String ref = T.t("\u05DC\u05D2\u05D1\u05D9 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + (t.title.isEmpty() ? "" : " \u2013 " + t.title)
                    + (t.outsource.trim().isEmpty() ? "" : "\n" + T.t("\u05D0\u05E6\u05DC\u05DB\u05DD:") + " " + t.outsource.trim().split("\n")[0]) + "\n";
            String body = k == 0 ? T.t("\u05E9\u05D0\u05DC\u05D4:") + " " : k == 1 ? T.t("\u05D1\u05D4\u05DE\u05E9\u05DA \u05DC\u05E9\u05D0\u05DC\u05EA\u05DA:") + " " : k == 2 ? T.t("\u05D0\u05E4\u05E9\u05E8 \u05DC\u05E7\u05D1\u05DC \u05E2\u05D3\u05DB\u05D5\u05DF \u05DE\u05D4 \u05D4\u05DE\u05E6\u05D1 \u05D5\u05DE\u05EA\u05D9 \u05E6\u05E4\u05D5\u05D9 \u05E4\u05EA\u05E8\u05D5\u05DF? \u05EA\u05D5\u05D3\u05D4") : "";
            LinearLayout f = new LinearLayout(this);
            f.setOrientation(LinearLayout.VERTICAL);
            f.setPadding(dp(18), dp(6), dp(18), 0);
            f.addView(Ui.text(this, "\uD83D\uDC64 " + T.t("\u05DC\u05DE\u05D9:"), 13, Ui.MUTED, true));
            final Spinner sp = new Spinner(this);
            java.util.List<String> names = new java.util.ArrayList<>();
            for (String[] x : to) names.add(x[0] + (x[1].isEmpty() ? "" : " \u00B7 " + x[1]) + (x[2].isEmpty() ? "" : " \u00B7 \u2709\uFE0F"));
            names.add(T.t("\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05D0\u05D7\u05E8\u2026"));
            ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
            ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            sp.setAdapter(ad);
            f.addView(sp);
            final EditText ed = new EditText(this);
            ed.setText(ref + body);
            ed.setMinLines(4);
            sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {   // the greeting follows the recipient
                @Override public void onItemSelected(android.widget.AdapterView<?> a, View v, int pos, long id) {
                    String[] r = pos < to.size() ? to.get(pos) : new String[]{"", "", ""};
                    Greet.apply(TicketActivity.this, ed, r[1].isEmpty() ? r[2] : r[1], r[0]);
                }
                @Override public void onNothingSelected(android.widget.AdapterView<?> a) { }
            });
            ed.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
            f.addView(ed, new LinearLayout.LayoutParams(-1, -2));
            final String kindName = kinds[k].substring(kinds[k].indexOf(' ') + 1);
            final AlertDialog dlg = new AlertDialog.Builder(this).setTitle(kinds[k] + " \u00B7 " + t.provider).setView(f)
                    .setPositiveButton("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), null)
                    .setNeutralButton("\u2709\uFE0F " + T.t("\u05DE\u05D9\u05D9\u05DC"), null)
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
            dlg.setOnShowListener(x -> {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> threadSend(dlg, sp, to, ed, kindName, k, true));
                dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> threadSend(dlg, sp, to, ed, kindName, k, false));
            });
            dlg.show();
        }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void threadSend(AlertDialog dlg, Spinner sp, java.util.List<String[]> to, EditText ed, String kindName, int kind, boolean wa) {
        int i = sp.getSelectedItemPosition();
        final String msg = ed.getText().toString().trim();
        if (msg.isEmpty()) return;
        if (i >= to.size()) {   // someone else: the general question form, with this text
            dlg.dismiss();
            Ask.start(this, "t:" + t.id, msg, t.provider);
            return;
        }
        final String[] r = to.get(i);
        if (wa && r[1].isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u2013 \u05D4\u05D5\u05E1\u05E3 \u05D1\u05E0\u05D5\u05EA\u05E0\u05D9 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05D0\u05D5 \u05D1\u05D7\u05E8 \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05D0\u05D7\u05E8")); return; }
        if (!wa && r[2].isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05D9\u05D9\u05DC \u2013 \u05D4\u05D5\u05E1\u05E3 \u05D1\u05E0\u05D5\u05EA\u05E0\u05D9 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA, \u05D0\u05D5 \u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")); return; }
        dlg.dismiss();
        Runnable go = () -> {
            Greet.sent(this, r[1], r[0], msg);
            ChatCommit.check(this, msg, r[0], r[1], "t:" + t.id, true);
            Greet.sent(this, r[2], r[0], msg);
            db.addNote(t.id, "\uD83D\uDD01 " + kindName + " \u2192 " + r[0] + (wa ? T.t(" (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)") : T.t(" (\u05DE\u05D9\u05D9\u05DC)")) + ": " + msg);
            if (wa) {
                Ask.register(this, "t:" + t.id, r[0], r[1]);
                open(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(r[1]) + "?text=" + Uri.encode(msg))));
            } else {
                String subject = MailReplies.tag(T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA #") + t.id + " - " + t.title, "t:" + t.id);
                MailReplies.sent(this, "t:" + t.id, t.clientName, r[2]);
                Intent m = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(r[2])))
                        .putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, msg);
                open(m);
            }
            showHistory();
        };
        if (kind == 0 || kind == 2) askProviderFollowup(go); else go.run();
    }

    private interface TplChoice {
        void chosen(Templates.Tpl tpl);
    }

    /** Lets the user pick a message template (or the standard summary). */
    private void chooseTemplate(final TplChoice next) {
        final java.util.List<Templates.Tpl> tpls = Templates.list(this);
        if (tpls.isEmpty()) {
            next.chosen(null);
            return;
        }
        String[] names = new String[tpls.size() + 1];
        names[0] = T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05E7\u05E8\u05D9\u05D0\u05D4 \u05E8\u05D2\u05D9\u05DC (\u05D1\u05DC\u05D9 \u05EA\u05D1\u05E0\u05D9\u05EA)");
        for (int i = 0; i < tpls.size(); i++) names[i + 1] = tpls.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D0\u05D9\u05D6\u05D5 \u05EA\u05D1\u05E0\u05D9\u05EA \u05DC\u05E9\u05DC\u05D5\u05D7?"))
                .setItems(names, (d, w) -> next.chosen(w == 0 ? null : tpls.get(w - 1)))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** Asks when to check back with the provider; sets the ticket's follow-up. */
    private void askProviderFollowup(final Runnable next) {
        String[] opts = {T.t("\u05DE\u05D7\u05E8 9:00"), T.t("\u05D1\u05E2\u05D5\u05D3 \u05D9\u05D5\u05DE\u05D9\u05D9\u05DD 9:00"), T.t("\u05D1\u05E2\u05D5\u05D3 \u05E9\u05D1\u05D5\u05E2 9:00"), T.t("\u05D1\u05D7\u05E8 \u05EA\u05D0\u05E8\u05D9\u05DA \u05D5\u05E9\u05E2\u05D4"), T.t("\u05D1\u05DC\u05D9 \u05DC\u05E9\u05E0\u05D5\u05EA \u05DE\u05E2\u05E7\u05D1")};
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05DE\u05EA\u05D9 \u05DC\u05D1\u05D3\u05D5\u05E7 \u05DE\u05D5\u05DC ") + t.provider + "?")
                .setItems(opts, (d, w) -> {
                    if (w <= 2) {
                        Calendar c = Calendar.getInstance();
                        c.add(Calendar.DAY_OF_MONTH, w == 0 ? 1 : (w == 1 ? 2 : 7));
                        c.set(Calendar.HOUR_OF_DAY, 9);
                        c.set(Calendar.MINUTE, 0);
                        c.set(Calendar.SECOND, 0);
                        setFollowup(c.getTimeInMillis());
                        next.run();
                    } else if (w == 3) {
                        pickFollowup(next);
                    } else {
                        next.run();
                    }
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private void doSend(boolean whatsapp, String phone, String email, Templates.Tpl tpl) {
        if (Sim.on(this)) {   // simulation: the provider's message goes to the test phone's WhatsApp
            db.addNote(t.id, "\uD83E\uDDEA " + T.t("\u05D4\u05D3\u05DE\u05D9\u05D4: \u05D1\u05DE\u05E7\u05D5\u05DD ") + t.provider + (whatsapp ? "" : T.t(" (\u05DE\u05D9\u05D9\u05DC: ") + email + ")")
                    + T.t(" \u2013 \u05E0\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DE\u05E1\u05E4\u05E8 \u05D4\u05D1\u05D3\u05D9\u05E7\u05D4 ") + Sim.phone(this));
            phone = Sim.phone(this);
            whatsapp = true;
        }
        readForm();
        if (!"Closed".equals(t.status) && !"Waiting for outsourcing".equals(t.status)) {
            t.status = "Waiting for outsourcing";
            sStatus.setSelection(java.util.Arrays.asList(TicketDb.STATUSES).indexOf(t.status));
        }
        if (!persist()) return;
        final String follow = t.followupAt > 0 ? T.t(" | \u05DE\u05E2\u05E7\u05D1 \u05DE\u05D5\u05DC\u05D5: ") + TicketDb.fmt(t.followupAt) : "";
        if (whatsapp) {
            db.addNote(t.id, T.t("\u05E0\u05E9\u05DC\u05D7 \u05DC") + t.provider + T.t(" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") + follow);
            showHistory();
        }
        if (whatsapp && (t.outStatus.isEmpty())) {
            t.outStatus = "Sent";
            sOutStatus.setSelection(1);
            db.save(t);
        }
        final boolean wa0 = whatsapp;
        final String ph0 = phone, em0 = email;
        if (tpl == null) OutSum.ready(this, t, body -> finishSend(wa0, ph0, em0, null, follow, body));   // short summary for outside
        else finishSend(whatsapp, phone, email, tpl, follow, Templates.fill(this, t, tpl.body));
    }

    private void finishSend(final boolean whatsapp, final String phone, final String email, final Templates.Tpl tpl, final String follow, final String body) {
        final String text = body + (whatsapp ? Outsource.footer(t) : "");
        String subject = tpl == null || tpl.subject.trim().isEmpty()
                ? T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA #") + t.id + " - " + t.title : Templates.fill(this, t, tpl.subject);
        if (whatsapp) {
            Ask.register(this, "t:" + t.id, "", phone);
            open(WaApp.view(Uri.parse("https://wa.me/"
                    + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(text))));
        } else {
            final String clientMail = clientEmail();
            if (clientMail.isEmpty()) {
                sendEmail(email, "", subject, text, follow);
            } else if (tpl != null) {   // a template request: the client always gets a copy
                sendEmail(email, clientMail, subject, text, follow);
            } else {
                new AlertDialog.Builder(this)
                        .setTitle(T.t("\u05D4\u05E2\u05EA\u05E7 \u05DC\u05DC\u05E7\u05D5\u05D7?"))
                        .setMessage(T.t("\u05DC\u05DC\u05E7\u05D5\u05D7 \u05D9\u05E9 \u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D9\u05D9\u05DC:\n") + clientMail + T.t("\n\n\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05D0\u05D5\u05EA\u05D5 \u05D1\u05D4\u05E2\u05EA\u05E7 (CC) \u05DC\u05DE\u05D9\u05D9\u05DC \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA?"))
                        .setPositiveButton(T.t("\u05DB\u05DF, \u05E2\u05DD \u05D4\u05E2\u05EA\u05E7"), (d, w) -> sendEmail(email, clientMail, subject, text, follow))
                        .setNegativeButton(T.t("\u05D1\u05DC\u05D9 \u05D4\u05E2\u05EA\u05E7"), (d, w) -> sendEmail(email, "", subject, text, follow))
                        .show();
            }
        }
    }

    /** Opens the email app, and records the email in the ticket and in the client's card. */
    private void sendEmail(String to, String cc, String subject, String text, String follow) {
        subject = MailReplies.tag(subject, "t:" + t.id);
        MailReplies.sent(this, "t:" + t.id, t.clientName, to);
        db.addNote(t.id, T.t("\u05E0\u05E9\u05DC\u05D7 \u05DC") + t.provider + T.t(" \u05D1\u05DE\u05D9\u05D9\u05DC") + (cc.isEmpty() ? "" : T.t(" (\u05D4\u05E2\u05EA\u05E7 \u05DC\u05DC\u05E7\u05D5\u05D7: ") + cc + ")") + follow);
        showHistory();
        TicketDb.Sent m = new TicketDb.Sent();
        m.ticketId = t.id;
        m.clientName = t.clientName;
        m.clientPhone = t.clientPhone;
        m.to = to;
        m.cc = cc;
        m.subject = subject;
        m.body = text;
        db.addSent(m);
        openEmail(this, to, cc, subject, text);
    }

    static void openEmail(Activity a, String to, String cc, String subject, String text) {
        Intent send = new Intent(Intent.ACTION_SEND)
                .putExtra(Intent.EXTRA_EMAIL, new String[]{to})
                .putExtra(Intent.EXTRA_SUBJECT, subject)
                .putExtra(Intent.EXTRA_TEXT, text);
        if (cc != null && !cc.isEmpty()) send.putExtra(Intent.EXTRA_CC, new String[]{cc});
        send.setSelector(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")));
        try {
            a.startActivity(Intent.createChooser(send, T.t("\u05E9\u05DC\u05D9\u05D7\u05EA \u05DE\u05D9\u05D9\u05DC")));
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05DE\u05D9\u05D9\u05DC"), Toast.LENGTH_SHORT).show();
        }
    }

    /** The client's email from the Excel row (any cell that looks like an email address). */
    private String clientEmail() {
        ClientStore s = Data.get(this);
        int row = t.clientPhone.isEmpty() ? -1 : s.find(t.clientPhone);
        if (row < 0 && !t.clientName.isEmpty()) {
            for (int r = 0; r < s.rows.size(); r++) if (s.name(r).equalsIgnoreCase(t.clientName)) { row = r; break; }
        }
        if (row < 0) return "";
        for (String v : s.rows.get(row)) {
            if (v.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) return v.trim();
        }
        return "";
    }

    // ------------------------------------------------------------------ photos

    private LinearLayout photoStrip, itemsBox;
    private TicketTasks.Section ticketTasks;
    private View jTasks;
    private TextView tSigned;
    private Button timerBtn;

    private void showPhotos() {
        photoStrip.removeAllViews();
        java.util.List<java.io.File> list = t.id > 0 ? Media.photos(this, t.id) : new java.util.ArrayList<>();
        if (list.isEmpty()) {
            photoStrip.addView(Ui.text(this, T.t("\u05D0\u05D9\u05DF \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA"), 13, Ui.MUTED, false));
            return;
        }
        for (final java.io.File f : list) {
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(Media.thumb(f, 240));
            iv.setOnClickListener(v -> Media.view(this, f));
            iv.setOnLongClickListener(v -> {
                Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05EA\u05DE\u05D5\u05E0\u05D4"), () -> { f.delete(); showPhotos(); });
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(96), dp(96));
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            photoStrip.addView(iv, lp);
        }
    }

    // ------------------------------------------------------------------ work time & materials

    private static final String KEY_RATE = "hour_rate";

    private void showItems() {
        itemsBox.removeAllViews();
        java.util.List<TicketDb.Item> items = t.id > 0 ? db.items(t.id) : new java.util.ArrayList<>();
        double sum = 0;
        for (final TicketDb.Item it : items) {
            TextView tv = Ui.text(this, ("time".equals(it.kind) ? "\u23F1\uFE0F " : "\uD83D\uDD29 ") + it.name + "  \u00D7" + QuoteDb.qty(it.qty)
                    + (it.price > 0 ? "  =  " + QuoteDb.money(it.total()) : ""), 15, Ui.TEXT, false);
            tv.setPadding(0, dp(6), 0, dp(6));
            tv.setOnClickListener(v -> editItem(it));
            itemsBox.addView(tv);
            sum += it.total();
        }
        if (items.isEmpty()) itemsBox.addView(Ui.text(this, T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05E8\u05E9\u05DE\u05D5 \u05E9\u05E2\u05D5\u05EA \u05D0\u05D5 \u05D7\u05D5\u05DE\u05E8\u05D9\u05DD"), 13, Ui.MUTED, false));
        else itemsBox.addView(Ui.text(this, T.t("\u05E1\u05D4\"\u05DB \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE: ") + QuoteDb.money(sum), 15, Ui.TEXT, true));
        long start = CallLogger.prefs(this).getLong("timer_t" + t.id, 0);
        timerBtn.setText(start > 0 ? T.t("\u23F9\uFE0F \u05E2\u05E6\u05D5\u05E8 \u05D8\u05D9\u05D9\u05DE\u05E8 (") + ((System.currentTimeMillis() - start) / 60000) + T.t(" \u05D3')") : T.t("\u25B6\uFE0F \u05D4\u05EA\u05D7\u05DC \u05D8\u05D9\u05D9\u05DE\u05E8"));
    }

    private void toggleTimer() {
        readForm();
        if (!persist()) return;
        String key = "timer_t" + t.id;
        long start = CallLogger.prefs(this).getLong(key, 0);
        if (start == 0) {
            CallLogger.prefs(this).edit().putLong(key, System.currentTimeMillis()).apply();
            toast(T.t("\u05D4\u05D8\u05D9\u05D9\u05DE\u05E8 \u05D4\u05EA\u05D7\u05D9\u05DC"));
        } else {
            CallLogger.prefs(this).edit().remove(key).apply();
            double hours = Math.max(0.25, Math.ceil((System.currentTimeMillis() - start) / 900000.0) / 4.0);
            addTime(hours);
        }
        showItems();
    }

    private void addTime(double hours) {
        readForm();
        if (!persist()) return;
        TicketDb.Item it = new TicketDb.Item();
        it.ticketId = t.id;
        it.kind = "time";
        it.name = T.t("\u05E9\u05E2\u05D5\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4");
        it.qty = hours > 0 ? hours : 1;
        it.price = Double.parseDouble(CallLogger.prefs(this).getString(KEY_RATE, "250"));
        editItem(it);
    }

    private void addPart() {
        readForm();
        if (!persist()) return;
        final java.util.List<QuoteDb.Item> cat = QuoteDb.get(this).catalog();
        String[] names = new String[cat.size() + 1];
        names[0] = T.t("\u270F\uFE0F \u05D4\u05E7\u05DC\u05D3\u05D4 \u05D7\u05D5\u05E4\u05E9\u05D9\u05EA");
        for (int k = 0; k < cat.size(); k++) names[k + 1] = cat.get(k).name + "  \u2022  " + QuoteDb.money(cat.get(k).price);
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D7\u05D5\u05DE\u05E8 / \u05D7\u05DC\u05E7"))
                .setItems(names, (d, w) -> {
                    TicketDb.Item it = new TicketDb.Item();
                    it.ticketId = t.id;
                    it.kind = "part";
                    if (w > 0) {
                        it.name = cat.get(w - 1).name;
                        it.price = cat.get(w - 1).price;
                    }
                    editItem(it);
                })
                .show();
    }

    private void editItem(final TicketDb.Item it) {
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(dp(16), dp(8), dp(16), 0);
        lay.setLayoutDirection(T.dir());
        final EditText n = new EditText(this);
        n.setHint(T.t("\u05EA\u05D9\u05D0\u05D5\u05E8"));
        n.setText(it.name);
        lay.addView(n);
        final EditText q = new EditText(this);
        q.setHint("time".equals(it.kind) ? T.t("\u05E9\u05E2\u05D5\u05EA") : T.t("\u05DB\u05DE\u05D5\u05EA"));
        q.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        q.setText(QuoteDb.qty(it.qty));
        lay.addView(q);
        final EditText pr = new EditText(this);
        pr.setHint("time".equals(it.kind) ? T.t("\u05EA\u05E2\u05E8\u05D9\u05E3 \u05DC\u05E9\u05E2\u05D4 (\u20AA, \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE)") : T.t("\u05DE\u05D7\u05D9\u05E8 \u05DC\u05D9\u05D7\u05D9\u05D3\u05D4 (\u20AA, \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\"\u05DE)"));
        pr.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (it.price > 0) pr.setText(QuoteDb.qty(it.price));
        lay.addView(pr);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("time".equals(it.kind) ? T.t("\u23F1\uFE0F \u05E9\u05E2\u05D5\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4") : T.t("\uD83D\uDD29 \u05D7\u05D5\u05DE\u05E8 / \u05D7\u05DC\u05E7"))
                .setView(lay)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    it.name = n.getText().toString().trim();
                    if (it.name.isEmpty()) it.name = "time".equals(it.kind) ? T.t("\u05E9\u05E2\u05D5\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4") : T.t("\u05D7\u05D5\u05DE\u05E8");
                    try { it.qty = Double.parseDouble(q.getText().toString().trim()); } catch (Exception e) { it.qty = 1; }
                    try { it.price = Double.parseDouble(pr.getText().toString().trim()); } catch (Exception e) { it.price = 0; }
                    if ("time".equals(it.kind) && it.price > 0)
                        CallLogger.prefs(this).edit().putString(KEY_RATE, QuoteDb.qty(it.price)).apply();
                    db.saveItem(it);
                    showItems();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (it.id > 0) b.setNeutralButton(T.t("\u05DE\u05D7\u05E7"), (d, w) -> { db.deleteItem(it.id); showItems(); });
        b.show();
    }

    /** Creates a quote from the recorded time and materials, linked to this ticket. */
    private void itemsToQuote() {
        readForm();
        if (!persist()) return;
        java.util.List<TicketDb.Item> items = db.items(t.id);
        if (items.isEmpty()) {
            toast(T.t("\u05E7\u05D5\u05D3\u05DD \u05E8\u05E9\u05D5\u05DD \u05E9\u05E2\u05D5\u05EA \u05D0\u05D5 \u05D7\u05D5\u05DE\u05E8\u05D9\u05DD"));
            return;
        }
        QuoteDb.Quote q = new QuoteDb.Quote();
        q.clientName = t.clientName;
        q.clientPhone = t.clientPhone;
        q.ticketId = t.id;
        q.title = T.t("\u05E2\u05D1\u05D5\u05D3\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + " - " + t.title;
        q.issuer = Issuer.defaultId(this);
        for (TicketDb.Item it : items) {
            QuoteDb.Line l = new QuoteDb.Line();
            l.name = it.name;
            l.qty = it.qty;
            l.price = it.price;
            q.lines.add(l);
        }
        QuoteDb.get(this).save(q);
        db.addNote(t.id, T.t("\uD83E\uDDFE \u05E0\u05D5\u05E6\u05E8\u05D4 \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 / \u05D7\u05E9\u05D1\u05D5\u05DF ") + q.id + T.t(" \u05DE\u05E9\u05E2\u05D5\u05EA \u05D5\u05D7\u05D5\u05DE\u05E8\u05D9\u05DD"));
        startActivity(new Intent(this, QuoteActivity.class).putExtra(QuoteActivity.EXTRA_QUOTE, q.id));
    }

    // ------------------------------------------------------------------ signature & work report

    private void showSigned() {
        java.io.File sig = Media.signature(this, t.id);
        if (t.id > 0 && sig.exists()) {
            String who = CallLogger.prefs(this).getString("signer_t" + t.id, "");
            long when = CallLogger.prefs(this).getLong("signed_t" + t.id, sig.lastModified());
            tSigned.setText(T.t("\u2705 \u05E0\u05D7\u05EA\u05DD") + (who.isEmpty() ? "" : T.t(" \u05E2\"\u05D9 ") + who) + " \u2022 " + TicketDb.fmt(when));
        } else {
            tSigned.setText(T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05D7\u05EA\u05DD"));
        }
    }

    private void askSendReport() {
        new AlertDialog.Builder(this)
                .setMessage(T.t("\u05D4\u05D7\u05EA\u05D9\u05DE\u05D4 \u05E0\u05E9\u05DE\u05E8\u05D4. \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D3\u05D5\u05D7 \u05E2\u05D1\u05D5\u05D3\u05D4 \u05D1-PDF?"))
                .setPositiveButton(T.t("\uD83D\uDCC4 \u05E9\u05DC\u05D7"), (d, w) -> sendReport())
                .setNegativeButton(T.t("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), null)
                .show();
    }

    private void sendReport() {
        java.io.File f;
        final String cl = T.ofClient(this, t.clientName, t.clientPhone);
        String prevLang = T.begin(cl);
        final String reportText;
        try {
            f = WorkReport.build(this, t);
            reportText = T.t("\u05D3\u05D5\u05D7 \u05E2\u05D1\u05D5\u05D3\u05D4 \u2013 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + " (" + t.title + ")";
        } catch (Exception e) {
            T.end(prevLang);
            toast(T.t("\u05D9\u05E6\u05D9\u05E8\u05EA \u05D4\u05D3\u05D5\u05D7 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage());
            return;
        }
        T.end(prevLang);
        final android.net.Uri u = FilesProvider.uriFor(f);
        String[] opts = {T.t("\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DC\u05E7\u05D5\u05D7"), T.t("\u2709\uFE0F \u05DE\u05D9\u05D9\u05DC / \u05E9\u05D9\u05EA\u05D5\u05E3"), T.t("\uD83D\uDC40 \u05EA\u05E6\u05D5\u05D2\u05D4")};
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D3\u05D5\u05D7 \u05E2\u05D1\u05D5\u05D3\u05D4 \u2013 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id)
                .setItems(opts, (d, w) -> {
                    try {
                        if (w == 2) {
                            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                            return;
                        }
                        Intent i = new Intent(Intent.ACTION_SEND).setType("application/pdf")
                                .putExtra(Intent.EXTRA_STREAM, u)
                                .putExtra(Intent.EXTRA_TEXT, reportText)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        i.setClipData(android.content.ClipData.newRawUri("report", u));
                        if (w == 0 && !t.clientPhone.isEmpty()) {
                            i.putExtra("jid", DetailActivity.whatsAppNumber(t.clientPhone) + "@s.whatsapp.net");
                            try {
                                startActivity(WaApp.send(new Intent(i)));
                            } catch (Exception e) {
                                i.setPackage(null);
                                startActivity(Intent.createChooser(i, T.t("\u05E9\u05DC\u05D9\u05D7\u05EA \u05D4\u05D3\u05D5\u05D7")));
                            }
                        } else {
                            startActivity(Intent.createChooser(i, T.t("\u05E9\u05DC\u05D9\u05D7\u05EA \u05D4\u05D3\u05D5\u05D7")));
                        }
                        db.addNote(t.id, T.t("\uD83D\uDCC4 \u05E0\u05E9\u05DC\u05D7 \u05D3\u05D5\u05D7 \u05E2\u05D1\u05D5\u05D3\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7"));
                        showHistory();
                    } catch (Exception e) {
                        toast(T.t("\u05D4\u05E9\u05DC\u05D9\u05D7\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage());
                    }
                })
                .show();
    }

    // ------------------------------------------------------------------ voice dictation

    private static final int REQ_VOICE = 71;
    private EditText voiceTarget;

    private void dictate(EditText target) {
        voiceTarget = target;
        Intent i = ListenActivity.intent(this, T.t("\u05D3\u05D1\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5\u2026"));
        try {
            startActivityForResult(i, REQ_VOICE);
        } catch (Exception e) {
            toast(T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05E9\u05EA\u05DE\u05E9 \u05D1\u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF \u05E9\u05D1\u05DE\u05E7\u05DC\u05D3\u05EA."));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (TaskFiles.onResult(this, requestCode, resultCode, data)) {
            if (ExtraContacts.pending != null) ExtraContacts.pending.run();
            return;
        }
        if (requestCode == REQ_VOICE && resultCode == RESULT_OK && data != null && voiceTarget != null) {
            java.util.ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (r == null || r.isEmpty()) return;
            if (voiceTarget == eDesc || voiceTarget == eNote) {   // the ticket's own fields: at the end, as before
                String cur = voiceTarget.getText().toString().trim();
                voiceTarget.setText(cur.isEmpty() ? r.get(0) : cur + " " + r.get(0));
                voiceTarget.setSelection(voiceTarget.getText().length());
            } else Greet.insert(voiceTarget, r.get(0));   // a message: into its body, before the closing greeting
            return;
        }
        if (requestCode == REQ_WA_CONTACT) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            try (android.database.Cursor q = getContentResolver().query(data.getData(), new String[]{
                    android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME}, null, null, null)) {
                if (q != null && q.moveToFirst()) {
                    String n = q.getString(0), nm = q.getString(1);
                    waCompose(new String[]{nm == null || nm.isEmpty() ? n : nm, DetailActivity.whatsAppNumber(n)});
                }
            } catch (Exception e) { toast(T.t("\u05D0\u05D9\u05E9 \u05D4\u05E7\u05E9\u05E8 \u05DC\u05D0 \u05E0\u05E7\u05E8\u05D0")); }
            return;
        }
        boolean wasCam = requestCode == Media.REQ_CAMERA;
        if (Media.onResult(this, requestCode, resultCode, data)) {
            showPhotos();
            showHistory();
            if (waAwaitPhoto && wasCam) {
                waAwaitPhoto = false;
                if (resultCode != RESULT_OK) { waTo = null; return; }
                java.io.File newest = null;
                for (java.io.File p : Media.photos(this, t.id)) if (newest == null || p.lastModified() > newest.lastModified()) newest = p;
                waSend(newest);
            }
        }
    }

    /** "From a photo": the label photo (camera / gallery / a photo already in the ticket) fills the MAC and the equipment line. */
    private void labelFromPhoto() {
        LabelPhotoActivity.start(this, t.id > 0 ? Media.photos(this, t.id) : null, t.id > 0 ? "t" + t.id : null, f -> {
            if (isFinishing()) return;
            if (f.empty()) { toast(LabelReader.nothing()); return; }
            if (!f.mac.isEmpty()) eMac.setText(f.mac);
            String eq = eEquip.getText().toString().trim();
            if (!f.model.isEmpty() && !eq.toLowerCase(java.util.Locale.ROOT).contains(f.model.toLowerCase(java.util.Locale.ROOT)))
                eq = eq.isEmpty() ? f.model : f.model + " " + eq;
            if (!f.serial.isEmpty() && !eq.contains(f.serial)) eq = eq.isEmpty() ? "S/N " + f.serial : eq + " S/N " + f.serial;
            eEquip.setText(eq);
            showPhotos();
            showHistory();
            toast("\uD83C\uDFF7\uFE0F " + LabelReader.describe(f));
        });
    }

    private void showAssignee() {
        tAssignee.setText(t.assignee.isEmpty() ? T.t("\u05DC\u05DC\u05D0 \u05E9\u05D9\u05D5\u05DA") : "\uD83D\uDC77 " + t.assignee);
    }

    private void assign() {
        Team.choose(this, t.assignee, name -> {
            readForm();
            String prev = t.assignee;
            t.assignee = name;
            if (!persist()) { t.assignee = prev; return; }
            if (!name.equals(prev)) db.addNote(t.id, name.isEmpty() ? T.t("\u05D4\u05E9\u05D9\u05D5\u05DA \u05DC\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA \u05D1\u05D5\u05D8\u05DC") : T.t("\u05E9\u05D5\u05D9\u05DA \u05DC\u05D0\u05D9\u05E9 \u05D4\u05E6\u05D5\u05D5\u05EA ") + name);
            showAssignee();
            showHistory();
            if (name.isEmpty()) return;
            new AlertDialog.Builder(this)
                    .setMessage(T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D0\u05EA \u05E4\u05E8\u05D8\u05D9 \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC") + name + T.t(" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4?"))
                    .setPositiveButton(T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7"), (d, w) -> Team.send(this, t))
                    .setNegativeButton(T.t("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), null)
                    .show();
        });
    }

    /** Saves the form; returns false if the ticket has no subject yet. */
    @Override
    protected void onPause() {
        super.onPause();
        TicketAlert.onScreen = 0;
        if (notesWatch != null) { notesWatch.remove(); notesWatch = null; }
        java.lang.ref.WeakReference<Runnable> sr = TicketAlert.screenRefresh;
        if (sr != null && sr.get() == liveRefresh) TicketAlert.screenRefresh = null;
        java.lang.ref.WeakReference<QuickTicketActivity.AskListener> w = QuickTicketActivity.askListener;
        if (w != null && w.get() == askL) QuickTicketActivity.askListener = null;
        TicketsWidget.updateAll(this);
    }

    private com.google.firebase.firestore.ListenerRegistration notesWatch;
    private final Runnable liveRefresh = () -> {
        if (isFinishing() || t == null || history == null) return;
        showHistory();
        showPhotos();
    };

    // ------------------------------------------------------------------ a details request the bot could not send

    private final QuickTicketActivity.AskListener askL = id -> {
        if (isFinishing() || t == null || t.id != id || history == null) return;
        showHistory();
        askPending();
    };

    /** The bot could not send the request to complete details: offer it here, from my own WhatsApp, right away. */
    private void askPending() {
        if (t == null || t.id <= 0 || isFinishing()) return;
        final String key = QuickTicketActivity.ASK_PENDING + t.id;
        final String[] p = AskClientText.readPending(CallLogger.prefs(this).getString(key, ""));
        if (p == null) return;
        CallLogger.prefs(this).edit().remove(key).apply();
        try { getSystemService(android.app.NotificationManager.class).cancel(930000 + (int) (t.id % 60000)); } catch (Exception ignored) { Err.log(ignored); }
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCE4 " + T.t("\u05D4\u05D1\u05E7\u05E9\u05D4 \u05DC\u05D4\u05E9\u05DC\u05DE\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD \u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7\u05D4 \u05D3\u05E8\u05DA \u05D4\u05D1\u05D5\u05D8"))
                .setMessage(p[2] + "\n\n" + T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D0\u05D5\u05EA\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05DE\u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E9\u05DC\u05DA?") + "\n\n" + p[1])
                .setPositiveButton("\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7 \u05DE\u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E9\u05DC\u05D9"), (d, w) -> {
                    if (WaSendService.enabled(this)) WaSendService.arm(p[1], false);
                    db.addNote(t.id, "\uD83D\uDCE4 " + T.t("\u05E0\u05E4\u05EA\u05D7 \u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E9\u05DC\u05DA \u05DC\u05E9\u05DC\u05D9\u05D7\u05EA \u05D4\u05D1\u05E7\u05E9\u05D4 \u05DC\u05D4\u05E9\u05DC\u05DE\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7"));
                    open(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(p[0]) + "?text=" + Uri.encode(p[1]))));
                    showHistory();
                })
                .setNegativeButton(T.t("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), null).show();
    }

    // ------------------------------------------------------------------ fields by category / quick mode
    private final java.util.Map<String, java.util.List<View>> secs = new java.util.LinkedHashMap<>();
    private TextView moreTv;
    private boolean quick, showAll;

    private void sec(String key, LinearLayout box, int from) {
        java.util.List<View> vs = new java.util.ArrayList<>();
        for (int i = from; i < box.getChildCount(); i++) vs.add(box.getChildAt(i));
        secs.put(key, vs);
    }

    /** Shows / hides the sections: quick mode (new ticket) and the fields chosen for the category. */
    private void applyFields() {
        if (moreTv == null || sCategory == null) return;
        String cat = String.valueOf(sCategory.getSelectedItem());
        java.util.Set<String> hidden = TicketFields.hidden(this, cat);
        int nHidden = 0;
        for (java.util.Map.Entry<String, java.util.List<View>> e : secs.entrySet()) {
            boolean show = showAll || (!quick && !hidden.contains(e.getKey()));
            if (!show) nHidden++;
            for (View v : e.getValue()) v.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        if (stepCard[3] != null) {
            boolean eq = showAll || !(hidden.contains("equip") && hidden.contains("assign"));
            boolean ou = showAll || !(hidden.contains("out") && hidden.contains("follow"));
            stepCard[3].setVisibility(eq ? View.VISIBLE : View.GONE);
            stepCard[4].setVisibility(ou ? View.VISIBLE : View.GONE);
        }
        if (nHidden == 0 && !showAll) {
            moreTv.setVisibility(View.GONE);
        } else {
            moreTv.setVisibility(View.VISIBLE);
            moreTv.setText(showAll ? "\u25B4 " + T.t("\u05D4\u05E1\u05EA\u05E8 \u05E9\u05D3\u05D5\u05EA \u05DC\u05D0 \u05E8\u05DC\u05D5\u05D5\u05E0\u05D8\u05D9\u05D9\u05DD")
                    : "\u25BE " + (quick ? T.t("\u05E2\u05D5\u05D3 \u05E9\u05D3\u05D5\u05EA (\u05E4\u05EA\u05D9\u05D7\u05D4 \u05DE\u05D4\u05D9\u05E8\u05D4)") : T.t("\u05E9\u05D3\u05D5\u05EA \u05E0\u05D5\u05E1\u05E4\u05D9\u05DD (\u05DE\u05D5\u05E1\u05EA\u05E8\u05D9\u05DD \u05DC\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 \u05D4\u05D6\u05D5)")) + " \u00B7 " + nHidden);
        }
    }

    private void editFields() {
        final String cat = String.valueOf(sCategory.getSelectedItem());
        final java.util.Set<String> hidden = TicketFields.hidden(this, cat);
        final String[] keys = TicketFields.KEYS;
        String[] names = TicketFields.names();
        final boolean[] on = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) on[i] = !hidden.contains(keys[i]);
        new AlertDialog.Builder(this)
                .setTitle("\uD83D\uDC41\uFE0F " + T.t("\u05E9\u05D3\u05D5\u05EA \u05DC\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4: ") + cat)
                .setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    java.util.Set<String> h = new java.util.LinkedHashSet<>();
                    for (int i = 0; i < keys.length; i++) if (!on[i]) h.add(keys[i]);
                    TicketFields.save(this, cat, h);
                    quick = false;
                    showAll = false;
                    applyFields();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** Ticket \u2192 task: same subject, description, client, contacts, files and photos; the ticket can be closed. */
    private void toTask() {
        readForm();
        if (!persist()) return;
        new AlertDialog.Builder(this)
                .setTitle("\uD83D\uDD01 " + T.t("\u05DC\u05D4\u05E4\u05D5\u05DA \u05D0\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05DE\u05E9\u05D9\u05DE\u05D4?"))
                .setItems(new String[]{T.t("\u2705 \u05E6\u05D5\u05E8 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05D5\u05E1\u05D2\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4"), T.t("\u2705 \u05E6\u05D5\u05E8 \u05DE\u05E9\u05D9\u05DE\u05D4, \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E0\u05E9\u05D0\u05E8\u05EA \u05E4\u05EA\u05D5\u05D7\u05D4")}, (d, w) -> {
                    Tasks.Task k = new Tasks.Task();
                    k.title = t.title;
                    k.notes = t.description;
                    k.client = t.clientName;
                    k.phone = t.clientPhone;
                    k.assignee = t.assignee;
                    k.dueAt = t.followupAt;
                    k.priority = "Urgent".equals(t.priority) ? "High" : "Low".equals(t.priority) ? "Low" : "Normal";
                    k.ticketId = w == 1 ? t.id : 0;
                    Tasks.save(this, k);
                    copyFiles("t" + t.id, "k" + k.id);
                    if (w == 0) {
                        t.status = "Closed";
                        db.addNote(t.id, T.t("\uD83D\uDD01 \u05D4\u05D5\u05E2\u05D1\u05E8\u05D4 \u05DC\u05DE\u05E9\u05D9\u05DE\u05D4: ") + k.title);
                        persist();
                    } else {
                        db.addNote(t.id, T.t("\u2705 \u05E0\u05E4\u05EA\u05D7\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4: ") + k.title);
                    }
                    toast(T.t("\u05E0\u05D5\u05E6\u05E8\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4: ") + k.title);
                    startActivity(new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, k.id));
                    if (w == 0) finish();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** Copies photos, attached files and extra contacts from one prefix to another. */
    private void copyFiles(String from, String to) {
        try {
            for (java.io.File f : Media.photos(this, from)) copy(f, new java.io.File(f.getParentFile(), to + f.getName().substring(from.length())));
            for (java.io.File f : TaskFiles.list(this, from)) copy(f, new java.io.File(f.getParentFile(), to + f.getName().substring(from.length())));
            java.util.List<ExtraContacts.P> ps = ExtraContacts.list(this, from);
            if (!ps.isEmpty()) ExtraContacts.save(this, to, ps);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static void copy(java.io.File a, java.io.File b) throws java.io.IOException {
        try (java.io.InputStream in = new java.io.FileInputStream(a); java.io.OutputStream os = new java.io.FileOutputStream(b)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        }
    }

    // ------------------------------------------------------------------ auto-detect (Classify)
    private TextView sugTv, newCatTv;
    private boolean autoOn;
    private String suggestedCat = "";
    private String autoCat = "", autoPrio = "", autoProv = "", learnedKey = "";
    private final Runnable classifyRun = () -> classifyNow(false);

    private String ticketText() {
        return eTitle.getText().toString() + " \n" + eDesc.getText().toString();
    }

    /** Detects from the text; on a new ticket fills fields the user has not changed, otherwise only suggests. */
    private void classifyNow(boolean force) {
        if (sCategory == null || sPriority == null) return;
        String text = ticketText().trim();
        Classify.Guess g = Classify.guess(this, text);
        String curCat = String.valueOf(sCategory.getSelectedItem());
        boolean catFree = curCat.equals("\u05D0\u05D7\u05E8") || curCat.equals(T.t("\u05D0\u05D7\u05E8")) || curCat.equals(autoCat);
        String curPrio = TicketDb.PRIORITIES[sPriority.getSelectedItemPosition()];
        boolean prioFree = curPrio.equals("Normal") || curPrio.equals(autoPrio);
        int pi = sProvider == null ? 0 : sProvider.getSelectedItemPosition();
        String curProv = pi <= 0 || pi > providerNames.size() ? "" : providerNames.get(pi - 1);
        boolean provFree = curProv.isEmpty() || curProv.equals(autoProv);

        java.util.List<String> parts = new java.util.ArrayList<>();
        boolean differs = false;
        if (g.category != null) {
            parts.add("\uD83C\uDFF7\uFE0F " + g.category);
            if (!g.category.equals(curCat)) differs = true;
            if ((autoOn && catFree) || force) { loadCategories(g.category); autoCat = g.category; }
        }
        if (g.priority != null) {
            parts.add("\u26A1 " + He.priority(g.priority));
            if (!g.priority.equals(curPrio)) differs = true;
            if ((autoOn && prioFree) || force) {
                sPriority.setSelection(java.util.Arrays.asList(TicketDb.PRIORITIES).indexOf(g.priority));
                autoPrio = g.priority;
            }
        }
        if (g.provider != null && sProvider != null) {
            parts.add("\uD83E\uDD1D " + g.provider);
            if (!g.provider.equals(curProv)) differs = true;
            if ((autoOn && provFree) || force) { loadProviders(g.provider); autoProv = g.provider; }
        }
        if (parts.isEmpty() || (!autoOn && !differs && !force)) {
            sugTv.setVisibility(View.GONE);
        } else {
            sugTv.setText("\uD83D\uDCA1 " + (autoOn || force ? T.t("\u05D6\u05D5\u05D4\u05D4 \u05DE\u05D4\u05EA\u05D9\u05D0\u05D5\u05E8: ") : T.t("\u05D4\u05E6\u05E2\u05D4 (\u05D4\u05E7\u05E9 \u05DC\u05D4\u05D7\u05DC\u05D4): ")) + String.join("  \u00B7  ", parts));
            sugTv.setVisibility(View.VISIBLE);
        }
        suggestedCat = g.newCategory == null ? "" : g.newCategory;
        newCatTv.setText("\u2795 " + (suggestedCat.isEmpty() ? T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 \u05DE\u05EA\u05D0\u05D9\u05DE\u05D4 \u2013 \u05E4\u05EA\u05D7 \u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 \u05D7\u05D3\u05E9\u05D4")
                : T.t("\u05E4\u05EA\u05D7 \u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 \u05D7\u05D3\u05E9\u05D4: ") + suggestedCat));
        newCatTv.setVisibility(g.category == null && text.length() >= 12 ? View.VISIBLE : View.GONE);
    }

    /** A new category, learned from this ticket's words so the next similar ticket gets it. */
    private void newCategory() {
        final EditText name = new EditText(this);
        name.setHint(T.t("\u05E9\u05DD \u05D4\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 (\u05DC\u05DE\u05E9\u05DC: \u05DE\u05E6\u05DC\u05DE\u05D5\u05EA, \u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05D4, \u05D1\u05E7\u05E8\u05EA \u05DB\u05E0\u05D9\u05E1\u05D4)"));
        name.setSingleLine(true);
        name.setText(suggestedCat);
        LinearLayout lay = new LinearLayout(this);
        lay.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), 0);
        lay.addView(name, new LinearLayout.LayoutParams(-1, -2));
        new android.app.AlertDialog.Builder(this)
                .setTitle("\uD83C\uDFF7\uFE0F " + T.t("\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 \u05D7\u05D3\u05E9\u05D4"))
                .setView(lay)
                .setPositiveButton(T.t("\u05D4\u05D5\u05E1\u05E3"), (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) return;
                    java.util.List<String> cats = Categories.list(this);
                    if (!cats.contains(n)) {
                        int other = cats.indexOf("\u05D0\u05D7\u05E8");
                        if (other >= 0) cats.add(other, n); else cats.add(n);
                        Categories.save(this, cats);
                    }
                    Classify.learn(this, ticketText(), n, null);
                    loadCategories(n);
                    autoCat = n;
                    newCatTv.setVisibility(View.GONE);
                    toast(T.t("\u05E0\u05D5\u05E1\u05E4\u05D4 \u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4: ") + n);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private boolean persist() {
        if (!t.mac.isEmpty() && !TicketDb.isValidMac(t.mac)) {
            toast(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA MAC \u05DC\u05D0 \u05EA\u05E7\u05D9\u05E0\u05D4 - \u05E6\u05E8\u05D9\u05DB\u05D9\u05DD \u05DC\u05D4\u05D9\u05D5\u05EA 12 \u05EA\u05D5\u05D5\u05D9\u05DD (0-9, A-F)"));
            return false;
        }
        if (t.title.isEmpty()) {
            if (t.description.isEmpty()) {
                toast(T.t("\u05DB\u05EA\u05D5\u05D1 \u05E0\u05D5\u05E9\u05D0 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"));
                return false;
            }
            t.title = t.description.length() > 40 ? t.description.substring(0, 40) + "\u2026" : t.description;
        }
        boolean isNew = t.id == 0;
        db.save(t);
        if (isNew) db.addNote(t.id, T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E0\u05E4\u05EA\u05D7\u05D4 (") + He.status(t.status) + ")");
        else if (!t.status.equals(oldStatus)) db.addNote(t.id, T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ") + He.status(oldStatus) + " \u2190 " + He.status(t.status));
        oldStatus = t.status;
        String note = eNote.getText().toString().trim();
        if (!note.isEmpty()) db.addNote(t.id, note);
        if (eEmail != null) CallLogger.prefs(this).edit().putString("tmail_" + t.id, eEmail.getText().toString().trim()).apply();
        eNote.setText("");
        Followups.schedule(this, t);
        Followups.syncCalendar(this, t);
        db.save(t);
        // Learn this ticket's words once per category / provider choice.
        String lk = t.category + "|" + t.provider;
        if (!lk.equals(learnedKey)) {
            Classify.learn(this, t.title + " \n" + t.description, t.category, t.provider);
            learnedKey = lk;
        }
        if (getIntent().getBooleanExtra(EXTRA_FROM_QUICK, false)) setResult(RESULT_OK);   // saved: the quick screen closes too
        return true;
    }

    private boolean closeAnyway;

    private void save() {
        readForm();
        boolean closing = "Closed".equals(t.status) && !"Closed".equals(oldStatus);
        if (closing && !closeAnyway && t.id > 0) {
            int left = TicketTasks.open(this, t.id);
            if (left > 0) {
                new AlertDialog.Builder(this).setTitle("\uD83D\uDCCB " + left + T.t(" \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E2\u05D3\u05D9\u05D9\u05DF \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"))
                        .setMessage(TicketTasks.summary(this, t.id) + "\n\n" + T.t("\u05DC\u05E1\u05D2\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05DB\u05DC \u05D6\u05D0\u05EA?"))
                        .setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8 \u05D1\u05DB\u05DC \u05D6\u05D0\u05EA"), (d, w) -> { closeAnyway = true; save(); })
                        .setNegativeButton(T.t("\u05D7\u05D6\u05E8\u05D4 \u05DC\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), (d, w) -> { if (jTasks != null) scrollToView(jTasks); })
                        .show();
                return;
            }
        }
        final boolean wasNew = t.id == 0;
        if (!persist()) return;
        if (wasNew && !closing && Market.need(t.title + " " + t.description) != null && !"off".equals(Market.mode(this))) {
            toast(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + T.t(" \u05E0\u05E9\u05DE\u05E8\u05D4"));
            final long id = t.id;
            Market.suggest(this, t.title + " " + t.description, (biz, ph, kind) -> TicketDb.get(this).addNote(id, Market.note(biz, ph, kind)), this::finish);
            return;
        }
        toast(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + T.t(" \u05E0\u05E9\u05DE\u05E8\u05D4"));
        String closeSum = CallLogger.prefs(this).getString("close_summary", "auto");   // \u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E1\u05D2\u05D9\u05E8\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4
        if ("off".equals(closeSum)) closing = false;
        if (closing && "auto".equals(closeSum) && botSummary()) { finish(); return; }
        if (closing && !t.clientPhone.trim().isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E0\u05E1\u05D2\u05E8\u05D4"))
                    .setMessage(T.t("\u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC") + (t.clientName.isEmpty() ? T.t("\u05DC\u05E7\u05D5\u05D7") : t.clientName)
                            + T.t(" \u05E1\u05D9\u05DB\u05D5\u05DD \u05E7\u05E6\u05E8 \u05E9\u05DC \u05D4\u05D8\u05D9\u05E4\u05D5\u05DC \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4?"))
                    .setPositiveButton(T.t("\uD83D\uDCAC \u05E9\u05DC\u05D7 \u05E1\u05D9\u05DB\u05D5\u05DD"), (d, w) -> {
                        sendClientSummary();
                        finish();
                    })
                    .setNegativeButton(T.t("\u05DC\u05D0"), (d, w) -> finish())
                    .setOnCancelListener(d -> finish())
                    .show();
            return;
        }
        finish();
    }

    /** Closing: a short summary to the client through the WhatsApp bot (with the bot's link for new requests). */
    private boolean botSummary() {
        if (!TicketQuick.botSend(t, summaryText(this, t))) return false;
        toast("\uD83D\uDCAC " + T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05E0\u05E9\u05DC\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05D1\u05D5\u05D8)"));
        return true;
    }

    /** The closing summary the bot sends: the summary template in the client's language + the bot's link for new requests. */
    static String summaryText(android.content.Context c, TicketDb.Ticket t) {
        String text;
        String prevLang = T.begin(T.ofClient(c, t.clientName, t.clientPhone));
        try { text = Templates.fill(c, t, Templates.summaryTemplate(c).body); } finally { T.end(prevLang); }
        if (text.length() > 1100) text = text.substring(0, 1100) + "\u2026";
        return text + "\n\n" + T.t("\u05DC\u05E4\u05E0\u05D9\u05D9\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D0\u05D5 \u05E9\u05D0\u05DC\u05D4 \u2013 \u05DB\u05EA\u05D1\u05D5 \u05DC\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA: ") + "https://wa.me/" + WaBot.botIntl(c);
    }

    /** WhatsApp to the client with a short summary of the ticket (from the editable template). */
    private void sendClientSummary() {
        String phone = t.clientPhone.trim();
        if (phone.isEmpty()) {
            toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7"));
            return;
        }
        String text;
        String prevLang = T.begin(T.ofClient(this, t.clientName, t.clientPhone));
        try {
            text = Templates.fill(this, t, Templates.summaryTemplate(this).body)
                    + (CallLogger.prefs(this).getBoolean("survey_on", true) ? Survey.line() : "");
        } finally {
            T.end(prevLang);
        }
        if (CallLogger.prefs(this).getBoolean("survey_on", true)) Survey.asked(this, t);
        db.addNote(t.id, T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05E0\u05E9\u05DC\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
        Ask.register(this, "t:" + t.id, t.clientName, phone);
        open(WaApp.view(Uri.parse("https://wa.me/"
                + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(text))));
    }

    /** A WhatsApp message to the client: a ready line or free text; noted in the history, the reply comes back to the ticket. */
    private void waClient() {
        readForm();
        final String phone = ePhone.getText().toString().trim();
        if (phone.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7 \u2013 \u05D4\u05D5\u05E1\u05E3 \u05D1\u05E9\u05DC\u05D1 1")); return; }
        if (!persist()) return;
        final String[] opts = {
                "\uD83D\uDE97 " + T.t("\u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA \u05D0\u05DC\u05D9\u05DA"),
                "\uD83D\uDCCD " + T.t("\u05D4\u05D2\u05E2\u05EA\u05D9"),
                "\uD83D\uDD27 " + T.t("\u05D4\u05EA\u05D7\u05DC\u05EA\u05D9 \u05DC\u05D8\u05E4\u05DC \u05D1\u05EA\u05E7\u05DC\u05D4"),
                "\u2753 " + T.t("\u05E6\u05E8\u05D9\u05DA \u05E2\u05D5\u05D3 \u05E4\u05E8\u05D8\u05D9\u05DD \u05E2\u05DC \u05D4\u05EA\u05E7\u05DC\u05D4"),
                "\uD83D\uDCC5 " + T.t("\u05DE\u05EA\u05D9 \u05E0\u05D5\u05D7 \u05DC\u05DA \u05E9\u05D0\u05D2\u05D9\u05E2?"),
                "\u23F3 " + T.t("\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D7\u05DC\u05E7 / \u05DC\u05E1\u05E4\u05E7 \u2013 \u05D0\u05E2\u05D3\u05DB\u05DF"),
                "\u2705 " + T.t("\u05D4\u05EA\u05E7\u05DC\u05D4 \u05D8\u05D5\u05E4\u05DC\u05D4 \u2013 \u05D4\u05DB\u05D5\u05DC \u05EA\u05E7\u05D9\u05DF \u05D0\u05E6\u05DC\u05DA?"),
                "\u270F\uFE0F " + T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D7\u05D5\u05E4\u05E9\u05D9\u05EA\u2026")};
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC") + (t.clientName.isEmpty() ? phone : t.clientName))
                .setItems(opts, (d, w) -> {
                    String prev = T.begin(T.ofClient(this, t.clientName, phone));
                    String body;
                    try {
                        switch (w) {
                            case 0: body = T.t("\u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA \u05D0\u05DC\u05D9\u05DA, \u05D0\u05D2\u05D9\u05E2 \u05D1\u05E7\u05E8\u05D5\u05D1."); break;
                            case 1: body = T.t("\u05D4\u05D2\u05E2\u05EA\u05D9."); AttendGuard.arrived(this, t); break;
                            case 2: body = T.t("\u05D4\u05EA\u05D7\u05DC\u05EA\u05D9 \u05DC\u05D8\u05E4\u05DC \u05D1\u05EA\u05E7\u05DC\u05D4, \u05D0\u05E2\u05D3\u05DB\u05DF."); break;
                            case 3: T.end(prev); prev = null; requestDetails(); return;
                            case 4: body = T.t("\u05DE\u05EA\u05D9 \u05E0\u05D5\u05D7 \u05DC\u05DA \u05E9\u05D0\u05D2\u05D9\u05E2?"); break;
                            case 5: body = T.t("\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D7\u05DC\u05E7 / \u05DC\u05E1\u05E4\u05E7 \u2013 \u05D0\u05E2\u05D3\u05DB\u05DF \u05D1\u05E8\u05D2\u05E2 \u05E9\u05D9\u05D4\u05D9\u05D4 \u05D7\u05D3\u05E9."); break;
                            case 6: body = T.t("\u05D4\u05EA\u05E7\u05DC\u05D4 \u05D8\u05D5\u05E4\u05DC\u05D4. \u05D0\u05E9\u05DE\u05D7 \u05DC\u05E9\u05DE\u05D5\u05E2 \u05E9\u05D4\u05DB\u05D5\u05DC \u05EA\u05E7\u05D9\u05DF \u05D0\u05E6\u05DC\u05DA."); break;
                            default: body = ""; break;
                        }
                    } finally { if (prev != null) T.end(prev); }
                    final String text0 = body;
                    final EditText ed = new EditText(this);
                    ed.setText(text0);
                    ed.setMinLines(3);
                    Greet.apply(this, ed, phone, t.clientName);
                    int pd = dp(18);
                    LinearLayout wrap = new LinearLayout(this);
                    wrap.setPadding(pd, pd / 2, pd, 0);
                    wrap.addView(ed, new LinearLayout.LayoutParams(-1, -2));
                    new AlertDialog.Builder(this).setTitle("\uD83D\uDCAC " + T.t("\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4"))
                            .setView(wrap)
                            .setPositiveButton(T.t("\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), (x, y) -> {
                                String msg = ed.getText().toString().trim();
                                if (msg.isEmpty()) return;
                                Greet.sent(this, phone, t.clientName, msg);
                                ChatCommit.check(this, msg, t.clientName, phone, "t:" + t.id, true);
                                db.addNote(t.id, "\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DC\u05E7\u05D5\u05D7: ") + msg.replace('\n', ' '));
                                Ask.register(this, "t:" + t.id, t.clientName, phone);
                                open(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(msg))));
                                showHistory();
                            })
                            .setNeutralButton("\uD83C\uDFA4", (x, y) -> { })
                            .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                            .show()
                            .getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> dictate(ed));
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    // ------------------------------------------------------------------ asking the client to complete details

    private static final String[] DETAIL_FIELDS = {
            "\u05E9\u05DD \u05DE\u05DC\u05D0 \u05E9\u05DC \u05D4\u05E4\u05D5\u05E0\u05D4", "\u05D8\u05DC\u05E4\u05D5\u05DF \u05E0\u05D5\u05E1\u05E3 \u05DC\u05D7\u05D6\u05E8\u05D4", "\u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D9\u05D9\u05DC", "\u05DE\u05D9\u05E7\u05D5\u05DD \u05E0\u05D5\u05DB\u05D7\u05D9 \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4 / \u05DC\u05D4\u05D2\u05E2\u05D4 (\u05E9\u05D9\u05EA\u05D5\u05E3 \u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)",
            "\u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D3\u05D5\u05D9\u05E7 (\u05DE\u05D1\u05E0\u05D4 / \u05E7\u05D5\u05DE\u05D4 / \u05D7\u05D3\u05E8)",
            "\u05EA\u05D9\u05D0\u05D5\u05E8 \u05DE\u05E4\u05D5\u05E8\u05D8 \u05E9\u05DC \u05D4\u05EA\u05E7\u05DC\u05D4", "\u05DE\u05EA\u05D9 \u05D4\u05EA\u05D7\u05D9\u05DC\u05D4 \u05D4\u05EA\u05E7\u05DC\u05D4 \u05D5\u05DE\u05D4 \u05E7\u05E8\u05D4 \u05DC\u05E4\u05E0\u05D9", "\u05D4\u05D5\u05D3\u05E2\u05EA \u05D4\u05E9\u05D2\u05D9\u05D0\u05D4 \u05D4\u05DE\u05D3\u05D5\u05D9\u05E7\u05EA / \u05E6\u05D9\u05DC\u05D5\u05DD \u05DE\u05E1\u05DA",
            "\u05EA\u05DE\u05D5\u05E0\u05D4 \u05E9\u05DC \u05D4\u05E6\u05D9\u05D5\u05D3 \u05D0\u05D5 \u05E9\u05DC \u05D4\u05EA\u05E7\u05DC\u05D4", "\u05D9\u05E6\u05E8\u05DF \u05D5\u05D3\u05D2\u05DD \u05D4\u05E6\u05D9\u05D5\u05D3", "\u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9 / \u05DE\u05D3\u05D1\u05E7\u05EA \u05D4\u05E6\u05D9\u05D5\u05D3", "\u05E9\u05DD \u05D4\u05DE\u05D7\u05E9\u05D1 / \u05E9\u05DD \u05D4\u05DE\u05E9\u05EA\u05DE\u05E9",
            "\u05DE\u05E1\u05E4\u05E8 \u05DC\u05E7\u05D5\u05D7 / \u05DE\u05E0\u05D5\u05D9 \u05D0\u05E6\u05DC \u05D4\u05E1\u05E4\u05E7", "\u05DE\u05D5\u05E2\u05D3 \u05E0\u05D5\u05D7 \u05DC\u05D4\u05D2\u05E2\u05D4 \u05D0\u05D5 \u05DC\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DE\u05E8\u05D7\u05D5\u05E7", "\u05D0\u05D9\u05E9\u05D5\u05E8 \u05D5\u05E7\u05D5\u05D3 \u05DC\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DE\u05E8\u05D7\u05D5\u05E7 (AnyDesk / TeamViewer)",
            "\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05D1\u05E9\u05D8\u05D7 \u05D5\u05D8\u05DC\u05E4\u05D5\u05DF \u05E9\u05DC\u05D5"};

    /** A request to the client to complete details: pick the fields (and free items), then send by WhatsApp or e-mail. */
    private void requestDetails() {
        readForm();
        if (!persist()) return;
        final String phone = t.clientPhone.trim(), mail = clientEmail();
        if (phone.isEmpty() && mail.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D8\u05DC\u05E4\u05D5\u05DF \u05D0\u05D5 \u05DE\u05D9\u05D9\u05DC \u2013 \u05D4\u05D5\u05E1\u05E3 \u05D1\u05E9\u05DC\u05D1 1")); return; }
        detailPicker(new java.util.ArrayList<>(), new java.util.ArrayList<>(), phone, mail);
    }

    /** The client's row in the clients database, or -1. */
    private int clientRow() {
        ClientStore s = Data.get(this);
        int row = t.clientPhone.isEmpty() ? -1 : s.find(t.clientPhone);
        if (row < 0 && !t.clientName.isEmpty())
            for (int r = 0; r < s.rows.size(); r++) if (s.name(r).equalsIgnoreCase(t.clientName)) { row = r; break; }
        return row;
    }

    private void detailPicker(final List<String> chosen, final List<String> free, final String phone, final String mail) {
        final List<String> all = new java.util.ArrayList<>(), label = new java.util.ArrayList<>();
        // the columns of the clients database \u2013 the ones empty for this client first
        ClientStore cs = Data.get(this);
        int row = clientRow();
        List<String> empty = new java.util.ArrayList<>(), full = new java.util.ArrayList<>();
        boolean hasId = false, hasAddr = false;
        for (int c = 0; c < cs.headers.size(); c++) {
            String h = cs.headers.get(c).trim();
            if (h.isEmpty() || h.equalsIgnoreCase("sp") || h.equals(Data.ID_COL) || Data.hiddenColumns(this).contains(h) || h.matches(".*\\d+$") && h.startsWith(T.t("\u05E2\u05DE\u05D5\u05D3\u05D4")) || all.contains(h)) continue;
            String v = row < 0 || c >= cs.rows.get(row).size() ? "" : cs.rows.get(row).get(c).trim();
            String lh = h.toLowerCase(java.util.Locale.ROOT);
            if (lh.contains("\u05D6\u05D4\u05D5\u05EA") || lh.contains("\u05EA.\u05D6") || lh.contains("\u05EA\"\u05D6") || lh.equals("\u05EA\u05D6") || lh.equals("id")) hasId = true;
            if (lh.contains("\u05DB\u05EA\u05D5\u05D1\u05EA") && !lh.contains("\u05DE\u05D9\u05D9\u05DC") && !lh.contains("mail")) hasAddr = true;
            (v.isEmpty() ? empty : full).add(h);
        }
        for (String h : empty) { all.add(h); label.add("\uD83D\uDDC2\uFE0F " + h + " \u00B7 \u26A0\uFE0F " + T.t("\u05D7\u05E1\u05E8")); }
        for (String h : full) { all.add(h); label.add("\uD83D\uDDC2\uFE0F " + h + " \u00B7 " + T.t("\u05DC\u05D0\u05D9\u05DE\u05D5\u05EA")); }
        if (!hasId) { all.add(T.t("\u05DE\u05E1\u05E4\u05E8 \u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA")); label.add("\uD83D\uDDC2\uFE0F " + T.t("\u05DE\u05E1\u05E4\u05E8 \u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA")); }
        if (!hasAddr) { all.add(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D2\u05D5\u05E8\u05D9\u05DD \u05E7\u05D1\u05D5\u05E2\u05D4")); label.add("\uD83D\uDDC2\uFE0F " + T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D2\u05D5\u05E8\u05D9\u05DD \u05E7\u05D1\u05D5\u05E2\u05D4")); }
        for (String x : DETAIL_FIELDS) if (!all.contains(T.t(x))) { all.add(T.t(x)); label.add(T.t(x)); }
        for (String x : free) if (!all.contains(x)) { all.add(x); label.add("\u270F\uFE0F " + x); }
        final boolean[] on = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) on[i] = chosen.contains(all.get(i));
        final Runnable keep = () -> { chosen.clear(); for (int i = 0; i < on.length; i++) if (on[i]) chosen.add(all.get(i)); };
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCDD " + T.t("\u05DE\u05D4 \u05D4\u05DC\u05E7\u05D5\u05D7 \u05E6\u05E8\u05D9\u05DA \u05DC\u05D4\u05E9\u05DC\u05D9\u05DD?"))
                .setMultiChoiceItems(label.toArray(new String[0]), on, (d, w, c) -> on[w] = c)
                .setNeutralButton("\u270F\uFE0F " + T.t("\u05E4\u05E8\u05D9\u05D8 \u05D7\u05D5\u05E4\u05E9\u05D9\u2026"), (d, w) -> {
                    keep.run();
                    final EditText e = new EditText(this);
                    e.setHint(T.t("\u05DC\u05D3\u05D5\u05D2\u05DE\u05D4: \u05DE\u05E1\u05E4\u05E8 \u05D4\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA"));
                    new AlertDialog.Builder(this).setTitle("\u270F\uFE0F " + T.t("\u05E4\u05E8\u05D9\u05D8 \u05D7\u05D5\u05E4\u05E9\u05D9")).setView(e)
                            .setPositiveButton(T.t("\u05D4\u05D5\u05E1\u05E3"), (q, z) -> {
                                String s = e.getText().toString().trim();
                                if (!s.isEmpty()) { free.add(s); chosen.add(s); }
                                detailPicker(chosen, free, phone, mail);
                            })
                            .setNegativeButton(T.t("\u05D7\u05D6\u05E8\u05D4"), (q, z) -> detailPicker(chosen, free, phone, mail)).show();
                })
                .setPositiveButton(T.t("\u05D4\u05DE\u05E9\u05DA"), (d, w) -> {
                    keep.run();
                    if (chosen.isEmpty()) { toast(T.t("\u05D1\u05D7\u05E8 \u05DC\u05E4\u05D7\u05D5\u05EA \u05E4\u05E8\u05D9\u05D8 \u05D0\u05D7\u05D3")); detailPicker(chosen, free, phone, mail); return; }
                    detailCompose(chosen, phone, mail);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void detailCompose(final List<String> items, final String phone, final String mail) {
        StringBuilder sb = new StringBuilder();
        sb.append(T.t("\u05D1\u05D4\u05DE\u05E9\u05DA \u05DC\u05E4\u05E0\u05D9\u05D9\u05EA\u05DA")).append(" (").append(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #")).append(t.id)
                .append(t.title.isEmpty() ? "" : " \u2013 " + t.title).append("), ")
                .append(T.t("\u05DB\u05D3\u05D9 \u05E9\u05E0\u05D5\u05DB\u05DC \u05DC\u05D4\u05DE\u05E9\u05D9\u05DA \u05D1\u05D8\u05D9\u05E4\u05D5\u05DC \u05E0\u05D1\u05E7\u05E9 \u05DC\u05D4\u05E9\u05DC\u05D9\u05DD \u05D0\u05EA \u05D4\u05E4\u05E8\u05D8\u05D9\u05DD \u05D4\u05D1\u05D0\u05D9\u05DD:")).append("\n");
        for (int i = 0; i < items.size(); i++) {
            String it = items.get(i), l = it.toLowerCase(java.util.Locale.ROOT);
            boolean home = (l.contains("\u05DB\u05EA\u05D5\u05D1\u05EA") || l.contains("address")) && !l.contains("\u05DE\u05D9\u05D9\u05DC") && !l.contains("mail") && !l.contains("\u05DE\u05D2\u05D5\u05E8\u05D9\u05DD");
            sb.append(i + 1).append(". ").append(it).append(home ? " (" + T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D2\u05D5\u05E8\u05D9\u05DD \u05E7\u05D1\u05D5\u05E2\u05D4") + ")" : "").append("\n");
        }
        sb.append("\n").append(T.t("\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05E9\u05D9\u05D1 \u05DC\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D4\u05D6\u05D5 (\u05D2\u05DD \u05E2\u05DD \u05EA\u05DE\u05D5\u05E0\u05D4). \u05EA\u05D5\u05D3\u05D4!"));
        final EditText ed = new EditText(this);
        ed.setText(sb.toString());
        ed.setMinLines(6);
        ed.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        Greet.apply(this, ed, phone.isEmpty() ? mail : phone, t.clientName);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(18), dp(6), dp(18), 0);
        wrap.addView(Ui.text(this, T.t("\u05D0\u05DC: ") + (t.clientName.isEmpty() ? phone : t.clientName)
                + (phone.isEmpty() ? "" : " \u00B7 " + phone) + (mail.isEmpty() ? "" : " \u00B7 " + mail), 13, Theme.TEXT_SECONDARY, false));
        wrap.addView(ed, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("\uD83D\uDCDD " + T.t("\u05D1\u05E7\u05E9\u05D4 \u05DC\u05D4\u05E9\u05DC\u05DE\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD")).setView(wrap)
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (!phone.isEmpty()) b.setPositiveButton("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), (d, w) -> detailSend(ed.getText().toString().trim(), items, phone, mail, true));
        if (!mail.isEmpty()) b.setNeutralButton("\u2709\uFE0F " + T.t("\u05DE\u05D9\u05D9\u05DC"), (d, w) -> detailSend(ed.getText().toString().trim(), items, phone, mail, false));
        b.show();
    }

    private void detailSend(String msg, List<String> items, String phone, String mail, boolean wa) {
        if (msg.isEmpty()) return;
        Greet.sent(this, phone, t.clientName, msg);
        Greet.sent(this, mail, t.clientName, msg);
        ClientDetails.asked(this, t.id, phone, t.clientName, items);
        db.addNote(t.id, "\uD83D\uDCDD " + T.t("\u05E0\u05E9\u05DC\u05D7\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05E9\u05D4 \u05DC\u05D4\u05E9\u05DC\u05DE\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD") + (wa ? T.t(" (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)") : T.t(" (\u05DE\u05D9\u05D9\u05DC)")) + ": "
                + android.text.TextUtils.join(" \u00B7 ", items));
        if (!"Closed".equals(t.status) && !"Waiting for client".equals(t.status)) {
            t.status = "Waiting for client";
            sStatus.setSelection(java.util.Arrays.asList(TicketDb.STATUSES).indexOf(t.status));
            persist();
        }
        if (wa) {
            Ask.register(this, "t:" + t.id, t.clientName, phone);
            open(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(msg))));
        } else {
            MailReplies.sent(this, "t:" + t.id, t.clientName, mail);
            openEmail(this, mail, "", MailReplies.tag(T.t("\u05D4\u05E9\u05DC\u05DE\u05EA \u05E4\u05E8\u05D8\u05D9\u05DD \u2013 \u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA #") + t.id + (t.title.isEmpty() ? "" : " - " + t.title), "t:" + t.id), msg);
        }
        toast("\u23F3 " + T.t("\u05D4\u05E1\u05D8\u05D8\u05D5\u05E1: \u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7 \u00B7 \u05D4\u05EA\u05E9\u05D5\u05D1\u05D4 \u05EA\u05D9\u05DB\u05E0\u05E1 \u05DC\u05D4\u05E2\u05E8\u05D5\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4"));
        showHistory();
    }

    private void share() {
        readForm();
        if (t.id == 0) {
            toast(T.t("\u05E9\u05DE\u05D5\u05E8 \u05E7\u05D5\u05D3\u05DD \u05D0\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4"));
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA #") + t.id + " - " + t.title)
                .putExtra(Intent.EXTRA_TEXT, "");
        OutSum.ready(this, t, txt -> open(Intent.createChooser(i.putExtra(Intent.EXTRA_TEXT, txt), T.t("\u05E9\u05D9\u05EA\u05D5\u05E3 \u05E7\u05E8\u05D9\u05D0\u05D4"))));
    }

    private void pickFollowup() {
        pickFollowup(null);
    }

    private void pickFollowup(final Runnable after) {
        final Calendar c = Calendar.getInstance();
        if (followupAt > 0) c.setTimeInMillis(followupAt);
        new DatePickerDialog(this, (view, y, m, d) -> new TimePickerDialog(this, (tp, h, min) -> {
            Calendar r = Calendar.getInstance();
            r.set(y, m, d, h, min, 0);
            setFollowup(r.getTimeInMillis());
            if (after != null) after.run();
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show(),
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void setFollowup(long when) {
        followupAt = when;
        showFollowup();
    }

    private void showFollowup() {
        if (followupAt == 0) {
            tFollow.setText(T.t("\u05D0\u05D9\u05DF"));
        } else {
            boolean late = followupAt < System.currentTimeMillis();
            tFollow.setText(TicketDb.fmt(followupAt) + (late ? T.t("   (\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8)") : ""));
        }
    }

    // ------------------------------------------------------------------ small UI helpers

    // ------------------------------------------------------------------ the description: closed by default, \u25BE opens it
    private TextView descPreview, descArrow;

    private void descBox(LinearLayout box) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(16), 0, dp(2));
        TextView l = Theme.label(this, "\uD83D\uDCDD " + T.t("\u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05EA\u05E7\u05DC\u05D4"), Theme.TEXT_SECONDARY);
        head.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        descArrow = Ui.text(this, "", 14, Theme.MINT, true);
        descArrow.setPadding(dp(10), dp(4), dp(4), dp(4));
        head.addView(descArrow);
        box.addView(head);
        descPreview = Ui.text(this, "", 14, Theme.TEXT_PRIMARY, false);
        descPreview.setMaxLines(2);
        descPreview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        descPreview.setPadding(dp(4), dp(6), dp(4), dp(8));
        box.addView(descPreview);
        eDesc = new EditText(this);
        eDesc.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        eDesc.setText(t.description);
        eDesc.setMinLines(3);
        box.addView(eDesc);
        head.setOnClickListener(v -> descOpen(eDesc.getVisibility() != View.VISIBLE));
        descPreview.setOnClickListener(v -> descOpen(true));
        // a new / empty description is open for typing; a written one starts closed
        descOpen(t.description == null || t.description.trim().isEmpty());
    }

    private void descOpen(boolean open) {
        String d = eDesc.getText().toString().trim();
        int lines = d.isEmpty() ? 0 : d.split("\n").length;
        eDesc.setVisibility(open ? View.VISIBLE : View.GONE);
        descPreview.setVisibility(open || d.isEmpty() ? View.GONE : View.VISIBLE);
        descPreview.setText(d);
        descArrow.setText(open ? "\u25B4 " + T.t("\u05E1\u05D2\u05D5\u05E8") : d.isEmpty() ? "\u25BE " + T.t("\u05DB\u05EA\u05D5\u05D1") : "\u25BE " + T.t("\u05D4\u05E6\u05D2 \u05D4\u05DB\u05DC") + (lines > 2 ? " (" + lines + ")" : ""));
    }

    private void label(LinearLayout box, String text) {
        TextView l = Theme.label(this, text, Theme.TEXT_SECONDARY);
        l.setPadding(0, dp(16), 0, 0);
        box.addView(l);
    }

    private EditText field(LinearLayout box, String label, String value, int inputType) {
        label(box, label);
        EditText e = new EditText(this);
        e.setInputType(inputType);
        e.setText(value);
        box.addView(e);
        return e;
    }

    private Spinner spinner(LinearLayout box, String label, String[] keys, String[] items, String value) {
        label(box, label);
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        List<String> list = Arrays.asList(keys);
        int i = list.indexOf(value);
        s.setSelection(i < 0 ? 0 : i);
        box.addView(s);
        return s;
    }

    private LinearLayout row(LinearLayout box) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        box.addView(r);
        return r;
    }

    /** Client follows the ticket status online (cloud). */
    private void portal(boolean qr) {
        readForm();
        if (!persist()) return;
        String url = Sync.portalLink(t.id);
        if (url == null) {
            Toast.makeText(this, Sync.on() ? T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E2\u05DC\u05EA\u05D4 \u05DC\u05E2\u05E0\u05DF \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1 \u05D1\u05E2\u05D5\u05D3 \u05E8\u05D2\u05E2") : T.t("\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE\u05E2\u05E7\u05D1 \u05D3\u05D5\u05E8\u05E9 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF (\u2601\uFE0F \u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA)"), Toast.LENGTH_LONG).show();
            return;
        }
        if (qr) { open(new Intent(Intent.ACTION_VIEW, Uri.parse(url + "&qr=1"))); return; }
        String prevLang = T.begin(T.ofClient(this, t.clientName, t.clientPhone));
        String msg;
        try {
            msg = T.t("\u05E9\u05DC\u05D5\u05DD ") + t.clientName + T.t(", \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E2\u05E7\u05D5\u05D1 \u05D0\u05D7\u05E8\u05D9 \u05E7\u05E8\u05D9\u05D0\u05EA \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05E9\u05DC\u05DA \u05DB\u05D0\u05DF:\n") + url;
        } finally {
            T.end(prevLang);
        }
        if (!t.clientPhone.isEmpty()) {
            Ask.register(this, "t:" + t.id, t.clientName, t.clientPhone);
            open(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(t.clientPhone) + "?text=" + Uri.encode(msg))));
        }
        else open(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), T.t("\u05E9\u05DC\u05D9\u05D7\u05D4")));
    }

    private Button rowButton(LinearLayout r, String text, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setOnClickListener(l);
        r.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return b;
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (Exception e) {
            toast(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DC\u05E4\u05E2\u05D5\u05DC\u05D4 \u05D6\u05D5"));
        }
    }

    // ------------------------------------------------------------------ a message to the client through the WhatsApp bot

    /** Sends a message to the client from the bot's number; the server writes it (and the answers) into the notes. */
    private void botMessage() {
        readForm();
        if (!persist()) return;
        final String doc = Sync.cloudDoc("t", t.id);
        if (doc.isEmpty()) { toast(T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E1\u05D5\u05E0\u05DB\u05E8\u05E0\u05D4 \u05DC\u05E2\u05E0\u05DF \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1 \u05D1\u05E2\u05D5\u05D3 \u05E8\u05D2\u05E2")); return; }
        if (t.clientPhone == null || t.clientPhone.replaceAll("\\D", "").length() < 9) { toast(T.t("\u05D0\u05D9\u05DF \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D8\u05DC\u05E4\u05D5\u05DF \u05E0\u05D9\u05D9\u05D3 \u05E9\u05DC \u05DC\u05E7\u05D5\u05D7")); return; }
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        lay.setPadding(pad, Ui.dp(this, 8), pad, 0);
        final EditText e = new EditText(this);
        e.setHint(T.t("\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7\u2026"));
        e.setMinLines(3);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        final String[] quick = {
                "\uD83D\uDE97 " + T.t("\u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA \u05D0\u05DC\u05D9\u05DA, \u05D0\u05D2\u05D9\u05E2 \u05D1\u05E2\u05D5\u05D3 \u05DB-20 \u05D3\u05E7\u05D5\u05EA."),
                "\uD83D\uDCDE " + T.t("\u05D0\u05EA\u05E7\u05E9\u05E8 \u05D0\u05DC\u05D9\u05DA \u05D1\u05E7\u05E8\u05D5\u05D1."),
                "\uD83D\uDCF7 " + T.t("\u05D0\u05E4\u05E9\u05E8 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC\u05D9 \u05DB\u05D0\u05DF \u05EA\u05DE\u05D5\u05E0\u05D4 \u05E9\u05DC \u05D4\u05EA\u05E7\u05DC\u05D4?"),
                "\u2705 " + T.t("\u05D4\u05EA\u05E7\u05DC\u05D4 \u05D8\u05D5\u05E4\u05DC\u05D4. \u05D0\u05DD \u05DE\u05E9\u05D4\u05D5 \u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0 \u05EA\u05E7\u05D9\u05DF \u2013 \u05DB\u05EA\u05D1\u05D5 \u05DC\u05D9 \u05DB\u05D0\u05DF.")};
        for (final String q : quick) {
            TextView c = Ui.text(this, q, 14, Theme.TEXT_PRIMARY, false);
            c.setPadding(Ui.dp(this, 10), Ui.dp(this, 7), Ui.dp(this, 10), Ui.dp(this, 7));
            c.setBackground(Theme.shape(Theme.SURFACE_RAISED, 14, this));
            c.setOnClickListener(v -> { e.setText(q); e.setSelection(q.length()); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 6);
            lay.addView(c, lp);
        }
        lay.addView(e);
        TextView note = Ui.text(this, T.t("\u05E0\u05E9\u05DC\u05D7 \u05DE\u05D4\u05DE\u05E1\u05E4\u05E8 \u05E9\u05DC \u05D4\u05D1\u05D5\u05D8. \u05D4\u05EA\u05E9\u05D5\u05D1\u05D5\u05EA \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D9\u05D9\u05DB\u05E0\u05E1\u05D5 \u05DC\u05D4\u05E2\u05E8\u05D5\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4."), 12, Ui.MUTED, false);
        lay.addView(note);
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCAC " + (t.clientName == null || t.clientName.isEmpty() ? t.clientPhone : t.clientName)).setView(lay)
                .setPositiveButton(T.t("\u05E9\u05DC\u05D7"), (d, w) -> {
                    final String msg = e.getText().toString().trim();
                    if (msg.isEmpty()) return;
                    java.util.Map<String, Object> m = new java.util.HashMap<>();
                    m.put("text", msg.length() > 1500 ? msg.substring(0, 1500) : msg);
                    m.put("by", Cloud.user() == null ? "" : Cloud.user().getUid());
                    m.put("byName", Sync.myName());
                    m.put("time", System.currentTimeMillis());
                    toast(T.t("\u05E9\u05D5\u05DC\u05D7\u2026"));
                    Cloud.col("tickets").document(doc).collection("waOut").add(m).addOnSuccessListener(ref -> {
                        final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
                        reg[0] = ref.addSnapshotListener((snap, err) -> {
                            if (snap == null || !snap.exists() || snap.getString("status") == null) return;
                            if (reg[0] != null) reg[0].remove();
                            if (isFinishing()) return;
                            String st = snap.getString("status");
                            if ("sent".equals(st)) {
                                toast("\u2713 " + T.t("\u05E0\u05E9\u05DC\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7"));
                                Sync.refreshNotes(t.id, () -> { if (!isFinishing() && history != null) showHistory(); });
                            } else if ("window".equals(st)) {
                                new AlertDialog.Builder(this).setTitle(T.t("\u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7 \u05DE\u05D4\u05D1\u05D5\u05D8"))
                                        .setMessage(T.t("\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05D0 \u05DB\u05EA\u05D1 \u05DC\u05D1\u05D5\u05D8 \u05D1-24 \u05D4\u05E9\u05E2\u05D5\u05EA \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA, \u05D5\u05EA\u05D1\u05E0\u05D9\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D0\u05D5\u05E9\u05E8\u05D4 \u05D1-Meta. \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DE\u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D4\u05E8\u05D2\u05D9\u05DC?"))
                                        .setPositiveButton(T.t("\u05E4\u05EA\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), (d2, w2) -> {
                                            String ph = t.clientPhone.replaceAll("\\D", "");
                                            if (ph.startsWith("0")) ph = "972" + ph.substring(1);
                                            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + ph + "?text=" + Uri.encode(msg)))); } catch (Exception ignored) { Err.log(ignored); }
                                        })
                                        .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
                            } else if ("nobot".equals(st)) toast(T.t("\u05D0\u05D9\u05DF \u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF"));
                            else if ("nophone".equals(st)) toast(T.t("\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D0\u05D9\u05E0\u05D5 \u05E0\u05D9\u05D9\u05D3"));
                            else toast(T.t("\u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7: ") + st);
                        });
                    }).addOnFailureListener(x -> toast(T.t("\u05DC\u05D0 \u05E0\u05E9\u05DC\u05D7: ") + x.getMessage()));
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    // ------------------------------------------------------------------ a request prepared by the AI from a template

    /** The prepared request if there is one, else asks the AI to prepare it now. */
    private boolean sugShown;

    private void prepareRequest() {
        readForm();
        if (!persist()) return;
        if (TplSuggest.get(this, t.id) != null) { approveSuggestion(); return; }
        toast(T.t("\u05D4-AI \u05DE\u05D7\u05E4\u05E9 \u05EA\u05D1\u05E0\u05D9\u05EA \u05DE\u05EA\u05D0\u05D9\u05DE\u05D4\u2026"));
        TplSuggest.check(this, t.id, false, ok -> runOnUiThread(() -> {
            if (isFinishing()) return;
            if (ok) { showHistory(); approveSuggestion(); }
            else toast(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05EA\u05D1\u05E0\u05D9\u05EA \u05E9\u05DE\u05EA\u05D0\u05D9\u05DE\u05D4 \u05DC\u05D1\u05E7\u05E9\u05D4") + (TplSuggest.lastNo(this).isEmpty() ? "" : ": " + TplSuggest.lastNo(this)));
        }));
    }

    /** Shows the prepared request (editable), the provider, and sends it by WhatsApp / e-mail after approval. */
    private void approveSuggestion() {
        final org.json.JSONObject r = TplSuggest.get(this, t.id);
        if (r == null) return;
        readForm();
        final java.util.List<TicketDb.Provider> ps = db.providers();
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(18), dp(6), dp(18), 0);
        if (!r.optString("why").isEmpty()) f.addView(Ui.text(this, "\uD83D\uDCA1 " + r.optString("why"), 13, Ui.MUTED, false));
        String miss = TplSuggest.missing(r);
        if (!miss.isEmpty()) f.addView(Ui.text(this, "\u26A0\uFE0F " + miss, 13, Theme.WARNING, false));
        org.json.JSONArray ask = r.optJSONArray("ask");
        TextView again = null;
        if (ask != null && ask.length() > 0) {
            StringBuilder ab = new StringBuilder();
            for (int i = 0; i < ask.length(); i++) ab.append(i == 0 ? "" : ", ").append(ask.optString(i));
            f.addView(Ui.text(this, "{ } " + T.t("\u05E9\u05D3\u05D5\u05EA \u05E8\u05D9\u05E7\u05D9\u05DD \u05D1\u05EA\u05D1\u05E0\u05D9\u05EA: ") + ab + (r.optBoolean("asked") ? "\n\uD83E\uDD16 " + T.t("\u05D4\u05D1\u05D5\u05D8 \u05D1\u05D9\u05E7\u05E9 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05D4\u05E9\u05DC\u05D9\u05DD") : ""), 13, Theme.WARNING, false));
            again = Ui.text(this, "\uD83D\uDD04 " + T.t("\u05E2\u05D3\u05DB\u05DF \u05D0\u05EA \u05D4\u05D1\u05E7\u05E9\u05D4 \u05DE\u05EA\u05E9\u05D5\u05D1\u05D5\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7"), 14, Theme.MINT, true);
            again.setPadding(0, dp(6), 0, dp(6));
            f.addView(again);
        }
        f.addView(Ui.text(this, T.t("\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA"), 13, Ui.MUTED, true));
        final Spinner sp = new Spinner(this);
        // No guessing: when neither the ticket, the AI nor the template's default names a provider,
        // the list starts on "choose" and sending waits until a provider is picked.
        String want = (t.provider.isEmpty() ? r.optString("provider") : t.provider).trim();
        if (want.isEmpty()) want = Templates.providerOf(this, r.optString("name")).trim();   // template assigned to a provider later
        int found = -1;
        for (int i = 0; i < ps.size() && found < 0; i++) if (ps.get(i).name.trim().equals(want)) found = i;
        for (int i = 0; i < ps.size() && found < 0 && want.length() > 1; i++) {   // loose: "HOT" vs "\u05D4\u05D5\u05D8 HOT"
            String n = ps.get(i).name.trim().toLowerCase(), w = want.toLowerCase();
            if (!n.isEmpty() && (n.contains(w) || w.contains(n))) found = i;
        }
        final boolean pick = found < 0;
        final int off = pick ? 1 : 0;
        String[] names = new String[ps.size() + off];
        if (pick) names[0] = T.t("\u2014 \u05D1\u05D7\u05E8 \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA \u2014");
        for (int i = 0; i < ps.size(); i++) names[i + off] = ps.get(i).name;
        int sel = pick ? 0 : found;
        sp.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
        if (names.length > 0) sp.setSelection(sel);
        f.addView(sp);
        final EditText subj = new EditText(this);
        subj.setText(Templates.fill(this, t, r.optString("subject")));
        f.addView(subj);
        final EditText ed = new EditText(this);
        ed.setText(Templates.fill(this, t, r.optString("body")));
        ed.setMinLines(6);
        ed.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        f.addView(ed, new LinearLayout.LayoutParams(-1, -2));
        final TextView drop = Ui.text(this, "\uD83D\uDDD1\uFE0F " + T.t("\u05D4\u05E1\u05E8 \u05D0\u05EA \u05D4\u05EA\u05D1\u05E0\u05D9\u05EA \u2013 \u05DC\u05D0 \u05E8\u05DC\u05D5\u05D5\u05E0\u05D8\u05D9\u05EA \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"), 15, Theme.DANGER, true);
        drop.setPadding(0, dp(14), 0, dp(14));
        drop.setMinHeight(dp(48));
        f.addView(drop);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(f);
        final AlertDialog dlg = new AlertDialog.Builder(this).setTitle("\uD83D\uDCDD " + r.optString("name")).setView(sv)
                .setPositiveButton("\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), null)
                .setNeutralButton("\u2709\uFE0F " + T.t("\u05DE\u05D9\u05D9\u05DC"), null)
                .setNegativeButton(T.t("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), null).create();
        drop.setOnClickListener(v -> {   // not relevant: remove the prepared request from this ticket
            dlg.dismiss();
            TplSuggest.clear(this, t.id);
            TplSuggest.keepDropped(this, t.id);
            db.addNote(t.id, "\uD83D\uDDD1\uFE0F " + T.t("\u05D4\u05EA\u05D1\u05E0\u05D9\u05EA \"") + r.optString("name") + T.t("\" \u05D4\u05D5\u05E1\u05E8\u05D4 \u05DE\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 (\u05DC\u05D0 \u05E8\u05DC\u05D5\u05D5\u05E0\u05D8\u05D9\u05EA)"));
            toolsState();
            showHistory();
            toast(T.t("\u05D4\u05EA\u05D1\u05E0\u05D9\u05EA \u05D4\u05D5\u05E1\u05E8\u05D4 \u05DE\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4"));
        });
        if (again != null) again.setOnClickListener(v -> {
            dlg.dismiss();
            TplSuggest.clear(this, t.id);
            toast(T.t("\u05DE\u05E2\u05D3\u05DB\u05DF \u05DE\u05EA\u05E9\u05D5\u05D1\u05D5\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u2026"));
            TplSuggest.check(this, t.id, false, ok -> runOnUiThread(() -> { if (!isFinishing()) { showHistory(); if (ok) approveSuggestion(); } }));
        });
        dlg.setOnShowListener(x -> {
            for (final boolean wa : new boolean[]{true, false}) {
                dlg.getButton(wa ? AlertDialog.BUTTON_POSITIVE : AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                    if (ps.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA \u2013 \u05D4\u05D5\u05E1\u05E3 \u05D1'\u05E0\u05D9\u05D4\u05D5\u05DC'")); return; }
                    int at = sp.getSelectedItemPosition() - off;
                    if (at < 0) { toast(T.t("\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D3\u05DD \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA")); sp.performClick(); return; }
                    TicketDb.Provider p = ps.get(at);
                    if (wa && p.phone.trim().isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u2013 \u05D4\u05D5\u05E1\u05E3 \u05D1'\u05E0\u05D9\u05D4\u05D5\u05DC' \u05D0\u05D5 \u05E9\u05DC\u05D7 \u05D1\u05DE\u05D9\u05D9\u05DC")); return; }
                    if (!wa && p.email.trim().isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05D9\u05D9\u05DC \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u2013 \u05D4\u05D5\u05E1\u05E3 \u05D1'\u05E0\u05D9\u05D4\u05D5\u05DC' \u05D0\u05D5 \u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")); return; }
                    t.provider = p.name;
                    loadProviders(p.name);   // the form's provider too (doSend reads the form)
                    Templates.Tpl tpl = new Templates.Tpl();
                    tpl.name = r.optString("name");
                    tpl.subject = subj.getText().toString();
                    tpl.body = ed.getText().toString();
                    dlg.dismiss();
                    TplSuggest.clear(this, t.id);
                    final String phone = p.phone.trim(), email = p.email.trim();
                    askProviderFollowup(() -> doSend(wa, phone, email, tpl));
                });
            }
            dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnLongClickListener(v -> { TplSuggest.clear(this, t.id); dlg.dismiss(); toast(T.t("\u05D4\u05D4\u05E6\u05E2\u05D4 \u05E0\u05DE\u05D7\u05E7\u05D4")); return true; });
        });
        dlg.show();
    }

    /** What goes out (provider, share, extra contact): see OutSum. */
    private String providerText() { return OutSum.text(this, t); }

    @Override public void prepOut(Runnable go) {
        if (t == null || t.id <= 0) { go.run(); return; }
        OutSum.ready(this, t, x -> go.run());
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
