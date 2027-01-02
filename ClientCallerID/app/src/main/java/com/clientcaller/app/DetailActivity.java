package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Full client card with Call and WhatsApp buttons. */
public class DetailActivity extends Activity {
    static final String EXTRA_ROW = "row";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ClientStore s = Data.get(this);
        int r = getIntent().getIntExtra(EXTRA_ROW, -1);
        if (r < 0 || r >= s.rows.size()) {
            finish();
            return;
        }
        List<String> row = s.rows.get(r);
        setTitle(s.name(r));
        final int clientRow = r;
        this.row = clientRow;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(12), dp(12), dp(24));

        // Header card
        final String phone1 = s.firstPhone(r);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackground(Theme.raisedBg(this));
        head.setPadding(dp(20), dp(16), dp(20), dp(16));
        TextView name = Theme.text(this, s.name(r), 24, Theme.TEXT_PRIMARY, 2);
        name.setTextIsSelectable(true);
        head.addView(name);
        int pc = plotColumn(s);
        String plotVal = pc >= 0 ? row.get(pc).trim() : "";
        String sub = (phone1.isEmpty() ? "" : "\uD83D\uDCDE " + phone1) + (plotVal.isEmpty() ? "" : T.t("    \uD83C\uDFD8\uFE0F \u05D7\u05DC\u05E7\u05D4 ") + plotVal);
        if (!sub.isEmpty()) head.addView(Theme.body(this, sub, Theme.TEXT_SECONDARY));
        // \uD83D\uDCC7 a contact of the phone, not in the client file: editing it adds it to the file
        if (s.isContact(r)) head.addView(Theme.body(this, "\uD83D\uDCC7 " + T.t("\u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05E9\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u2013 \u05E2\u05E8\u05D9\u05DB\u05D4 \u05EA\u05D5\u05E1\u05D9\u05E3 \u05D0\u05D5\u05EA\u05D5 \u05DC\u05E7\u05D5\u05D1\u05E5 \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), Theme.MINT));
        box.addView(head, Ui.cardParams(this));

        // Action tiles
        String mail = "";
        for (String v : row) {
            if (v.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) { mail = v.trim(); break; }
        }
        final String email1 = mail;
        int same = pc >= 0 ? samePlot(s, r, pc).size() : 0;
        List<View> acts = new java.util.ArrayList<>();
        acts.add(dim(Ui.tile(this, "\uD83D\uDCDE", T.t("\u05D4\u05EA\u05E7\u05E9\u05E8"), "", 0,
                v -> open(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone1))))), phone1.isEmpty()));
        acts.add(dim(Ui.tile(this, "\uD83D\uDCAC", T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), "", 0,
                v -> open(WaApp.view(Uri.parse("https://wa.me/" + whatsAppNumber(phone1))))), phone1.isEmpty()));
        acts.add(dim(Ui.tile(this, "\u2708\uFE0F", T.t("\u05D8\u05DC\u05D2\u05E8\u05DD"), "", 0,
                v -> { WaApp.telegramNext(); open(WaApp.view(Uri.parse("https://wa.me/" + whatsAppNumber(phone1)))); }), phone1.isEmpty()));
        acts.add(dim(Ui.tile(this, "\u2709\uFE0F", T.t("\u05DE\u05D9\u05D9\u05DC"), email1.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA") : "", Ui.MUTED,
                v -> open(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + email1)))), email1.isEmpty()));
        acts.add(Ui.tile(this, "\uD83D\uDCDD", T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"), "", 0, v -> startActivity(new Intent(this, TicketActivity.class)
                .putExtra(EXTRA_ROW, clientRow))));
        acts.add(Ui.tile(this, "\uD83C\uDFD8\uFE0F", T.t("\u05D1\u05D0\u05D5\u05EA\u05D4 \u05D7\u05DC\u05E7\u05D4"), pc < 0 ? "" : plotVal.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05D7\u05DC\u05E7\u05D4") : same + T.t(" \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"),
                Ui.MUTED, v -> showSamePlot(clientRow)));
        final String navAddr = Nav.address(this, s, r);
        final boolean navColSet = Nav.column(this, s) >= 0;
        LinearLayout navTile = Ui.tile(this, "\uD83E\uDDED", T.t("\u05E0\u05D9\u05D5\u05D5\u05D8"),
                !navColSet ? T.t("\u05D1\u05D7\u05E8 \u05E2\u05DE\u05D5\u05D3\u05EA \u05DB\u05EA\u05D5\u05D1\u05EA") : navAddr.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA") : T.t("\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4: \u05E9\u05D9\u05E0\u05D5\u05D9"), Ui.MUTED, v -> {
                    if (!navColSet) Nav.chooseColumn(this, this::recreate);
                    else Nav.choose(this, navAddr);
                });
        navTile.setOnLongClickListener(v -> {
            Nav.chooseColumn(this, this::recreate);
            return true;
        });
        acts.add(navTile);
        acts.add(Ui.tile(this, "\uD83D\uDCB0", T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8"), "", 0, v -> startActivity(new Intent(this, QuoteActivity.class)
                .putExtra(EXTRA_ROW, clientRow))));
        final String aluClient = s.name(r);
        if (Modules.on(this, Modules.ALU)) acts.add(Ui.tile(this, "\uD83D\uDCCF", T.t("\u05E1\u05E7\u05D9\u05E6\u05D4"), "", 0, v -> startActivity(new Intent(Intent.ACTION_VIEW,
                android.net.Uri.parse("https://rondorit.github.io/contacts/alu.html?client=" + android.net.Uri.encode(aluClient))))));
        if (Modules.on(this, Modules.FLOW)) acts.add(Ui.tile(this, "\uD83E\uDDED", T.t("\u05EA\u05E8\u05E9\u05D9\u05DD"), "", 0, v -> startActivity(new Intent(Intent.ACTION_VIEW,
                android.net.Uri.parse("https://rondorit.github.io/contacts/flow.html?client=" + android.net.Uri.encode(aluClient))))));
        acts.add(Ui.tile(this, "\u270F\uFE0F", T.t("\u05E2\u05E8\u05D9\u05DB\u05D4"), "", 0, v -> {
            startActivity(new Intent(this, ClientEditActivity.class).putExtra(EXTRA_ROW, clientRow));
            finish();
        }));
        final String qrName = s.name(r), qrPhone = phone1;
        acts.add(Ui.tile(this, "\uD83D\uDD33", T.t("QR \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"), T.t("\u05DE\u05D3\u05D1\u05E7\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7"), Ui.MUTED, v -> {
            String url = Sync.clientLink(qrName, qrPhone);
            if (url == null) { Toast.makeText(this, T.t("\u05D3\u05D5\u05E8\u05E9 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF (\u2601\uFE0F \u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA)"), Toast.LENGTH_LONG).show(); return; }
            open(new Intent(Intent.ACTION_VIEW, Uri.parse(url + "&qr=1")));
        }));
        acts.add(Ui.tile(this, "\uD83D\uDCCD", T.t("\u05D1\u05E7\u05E9 \u05DE\u05D9\u05E7\u05D5\u05DD"), T.t("\u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), Ui.MUTED, v -> Place.ask(this, qrName)));
        final String cLang = T.ofRow(this, r);
        acts.add(Ui.tile(this, "\uD83C\uDF10", T.t("\u05E9\u05E4\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7"),
                cLang == null ? T.t("\u05DB\u05DE\u05D5 \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4") : T.NAMES[java.util.Arrays.asList(T.CODES).indexOf(cLang)],
                Ui.MUTED, v -> T.chooseForClient(this, clientRow, this::recreate)));
        final String ref = Referrals.of(this, r);
        acts.add(Ui.tile(this, "\uD83E\uDD1D", T.t("\u05D4\u05D5\u05E4\u05E0\u05D4 \u05E2\"\u05D9"),
                ref.isEmpty() ? T.t("\u05DC\u05DC\u05D0") : ref + (Referrals.dateOf(this, r).isEmpty() ? "" : " \u00B7 " + Referrals.dateOf(this, r)),
                ref.isEmpty() ? Ui.MUTED : Theme.MINT, v -> Referrals.choose(this, clientRow, this::recreate)));
        Ui.grid(this, box, acts, 3);
        if (getIntent().getBooleanExtra("askRef", false) && ref.isEmpty()) {
            getIntent().removeExtra("askRef");
            box.post(() -> Referrals.choose(this, clientRow, this::recreate));
        }

        placeBox = new LinearLayout(this);
        placeBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(placeBox);
        Place.show(this, placeBox, s.name(r));

        // Tickets
        ticketBox = new LinearLayout(this);
        ticketBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(ticketBox);

        relBox = new LinearLayout(this);
        relBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(relBox);

        monBox = new LinearLayout(this);
        monBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(monBox);
        equipBox = new LinearLayout(this);
        equipBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(equipBox);
        loanBox = new LinearLayout(this);
        loanBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(loanBox);

        // Details
        box.addView(Ui.sectionTitle(this, T.t("\u05E4\u05E8\u05D8\u05D9 \u05D4\u05DC\u05E7\u05D5\u05D7")));
        LinearLayout details = Ui.card(this);
        boolean first = true;
        List<String> hidden = Data.hiddenColumns(this);
        for (int c = 0; c < s.headers.size(); c++) {
            String value = row.get(c);
            if (c == s.nameCol || value.trim().isEmpty() || value.trim().matches("0+([.,]0+)?")
                    || hidden.contains(s.headers.get(c).trim())) continue;
            if (!first) {
                View line = new View(this);
                line.setBackgroundColor(Theme.HAIRLINE);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
                llp.setMargins(0, dp(8), 0, dp(8));
                details.addView(line, llp);
            }
            first = false;
            details.addView(Ui.text(this, s.headers.get(c), 12, Ui.MUTED, false));
            TextView val = Ui.text(this, value, 17, Ui.TEXT, false);
            val.setTextIsSelectable(true);
            details.addView(val);
            if (c == Nav.column(this, s)) {
                final String addr = Nav.address(this, s, r);
                LinearLayout navLine = new LinearLayout(this);
                Button wz = new Button(this);
                wz.setAllCaps(false);
                wz.setText("\uD83D\uDE97 Waze");
                wz.setOnClickListener(v -> Nav.waze(this, addr));
                Button gm = new Button(this);
                gm.setAllCaps(false);
                gm.setText(T.t("\uD83D\uDDFA\uFE0F \u05DE\u05E4\u05D5\u05EA"));
                gm.setOnClickListener(v -> Nav.maps(this, addr));
                navLine.addView(wz, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                navLine.addView(gm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                details.addView(navLine);
            }
            if (s.phoneCols.contains(c)) {
                for (final String number : ClientStore.phoneParts(value)) {
                    LinearLayout line = new LinearLayout(this);
                    Button call = new Button(this);
                    call.setAllCaps(false);
                    call.setText("\uD83D\uDCDE " + number);
                    call.setOnClickListener(v -> open(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))));
                    Button wa = new Button(this);
                    wa.setAllCaps(false);
                    wa.setText(T.t("\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
                    wa.setOnClickListener(v -> open(WaApp.view(Uri.parse("https://wa.me/" + whatsAppNumber(number)))));
                    line.addView(call, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3f));
                    line.addView(wa, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
                    Button tg = new Button(this);
                    tg.setAllCaps(false);
                    tg.setText("\u2708\uFE0F");
                    tg.setOnClickListener(v -> { WaApp.telegramNext(); open(WaApp.view(Uri.parse("https://wa.me/" + whatsAppNumber(number)))); });
                    line.addView(tg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    details.addView(line);
                }
            }
        }
        box.addView(details, Ui.cardParams(this));

        sentBox = new LinearLayout(this);
        sentBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(sentBox);

        calBox = new LinearLayout(this);
        calBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(calBox);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        setContentView(sv);
        He.rtl(this);
    }

    private static View dim(View v, boolean disabled) {
        if (disabled) {
            v.setAlpha(0.4f);
            v.setEnabled(false);
            v.setClickable(false);
        }
        return v;
    }

    /** Israeli local numbers get the 972 country code; others are used as written. */
    static String whatsAppNumber(String number) {
        String k = ClientStore.key(number);
        String plain = number.replaceAll("[^0-9]", "");
        if (number.trim().startsWith("+") || plain.startsWith("00")) {
            return plain.startsWith("00") ? plain.substring(2) : plain;
        }
        return (k.length() == 8 || k.length() == 9) ? "972" + k : plain;
    }

    private static final String KEY_PLOT_COL = "plot_col";

    /** The plot column: chosen by the user, or a column whose title contains T.t("\u05D7\u05DC\u05E7\u05D4"). */
    private int plotColumn(ClientStore s) {
        String saved = CallLogger.prefs(this).getString(KEY_PLOT_COL, "");
        if (!saved.isEmpty() && s.headers.indexOf(saved) >= 0) return s.headers.indexOf(saved);
        for (int c = 0; c < s.headers.size(); c++) {
            if (s.headers.get(c).contains("\u05D7\u05DC\u05E7\u05D4")) return c;
        }
        return -1;
    }

    private List<Integer> samePlot(ClientStore s, int r, int col) {
        List<Integer> out = new java.util.ArrayList<>();
        String val = s.rows.get(r).get(col).trim();
        if (val.isEmpty()) return out;
        for (int i = 0; i < s.rows.size(); i++) {
            if (i != r && s.rows.get(i).get(col).trim().equalsIgnoreCase(val)) out.add(i);
        }
        return out;
    }

    private void showSamePlot(final int r) {
        final ClientStore s = Data.get(this);
        int col = plotColumn(s);
        if (col < 0) {
            choosePlotColumn(s, r);
            return;
        }
        String val = s.rows.get(r).get(col).trim();
        if (val.isEmpty()) {
            Toast.makeText(this, T.t("\u05DC\u05DC\u05E7\u05D5\u05D7 \u05D6\u05D4 \u05D0\u05D9\u05DF \u05E2\u05E8\u05DA \u05D1\u05E2\u05DE\u05D5\u05D3\u05D4 ") + s.headers.get(col), Toast.LENGTH_LONG).show();
            return;
        }
        final List<Integer> list = samePlot(s, r, col);
        if (list.isEmpty()) {
            Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05E0\u05D5\u05E1\u05E4\u05D9\u05DD \u05D1\u05D7\u05DC\u05E7\u05D4 ") + val, Toast.LENGTH_LONG).show();
            return;
        }
        String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            String ph = s.firstPhone(list.get(i));
            names[i] = s.name(list.get(i)) + (ph.isEmpty() ? "" : "   " + ph);
        }
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05D7\u05DC\u05E7\u05D4 ") + val + " (" + list.size() + ")")
                .setItems(names, (d, w) -> startActivity(new Intent(this, DetailActivity.class)
                        .putExtra(EXTRA_ROW, list.get(w))))
                .setNeutralButton(T.t("\u05E9\u05E0\u05D4 \u05E2\u05DE\u05D5\u05D3\u05EA \u05D7\u05DC\u05E7\u05D4"), (d, w) -> choosePlotColumn(s, r))
                .setPositiveButton(T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DB\u05DC \u05D4\u05D7\u05DC\u05E7\u05D4"), (d, w) -> {
                    int[] arr = new int[list.size() + 1];
                    arr[0] = r;
                    for (int i = 0; i < list.size(); i++) arr[i + 1] = list.get(i);
                    startActivity(new Intent(this, GroupSendActivity.class)
                            .putExtra(GroupSendActivity.EXTRA_ROWS, arr)
                            .putExtra(GroupSendActivity.EXTRA_TITLE, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D7\u05DC\u05E7\u05D4 ") + val));
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .show();
    }

    private void choosePlotColumn(final ClientStore s, final int r) {
        final String[] headers = s.headers.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D1\u05D0\u05D9\u05D6\u05D5 \u05E2\u05DE\u05D5\u05D3\u05D4 \u05D1\u05D0\u05E7\u05E1\u05DC \u05E0\u05DE\u05E6\u05D0\u05EA \u05D4\u05D7\u05DC\u05E7\u05D4?"))
                .setItems(headers, (d, w) -> {
                    CallLogger.prefs(this).edit().putString(KEY_PLOT_COL, headers[w]).apply();
                    showSamePlot(r);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private LinearLayout ticketBox, calBox, sentBox;
    private LinearLayout relBox;
    private int row = -1;
    private LinearLayout equipBox, loanBox, placeBox, monBox;
    private long shownAt;

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (Loans.onResult(this, req, res, data)) return;
        Place.onResult(this, req, res, data);
        if (Media.onResult(this, req, res, data) && row >= 0) {
            ClientStore st = Data.get(this);
            if (loanBox != null) Loans.show(this, loanBox, st.name(row), st.firstPhone(row));
            if (placeBox != null) Place.show(this, placeBox, st.name(row));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        long changed = CallLogger.prefs(this).getLong("place_changed", 0);
        if (shownAt > 0 && changed > shownAt) { shownAt = System.currentTimeMillis(); recreate(); return; }
        shownAt = System.currentTimeMillis();
        refreshTickets();
        refreshSent();
        refreshCalendar();
        if (relBox != null && row >= 0 && row < Data.get(this).rows.size())
            Related.section(this, relBox, "\uD83D\uDDC2\uFE0F " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA, \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D5\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"), Related.forClient(this, Data.get(this).name(row), false), 6);
        if (equipBox != null && row >= 0) {
            ClientStore st = Data.get(this);
            String ph = "";
            for (int pc : st.phoneCols) {
                java.util.List<String> rr = st.rows.get(row);
                String v = pc < rr.size() ? rr.get(pc) : "";
                if (v != null && !v.trim().isEmpty()) { ph = v.trim(); break; }
            }
            MonClient.show(this, monBox, st.name(row), ph);   // the client's monitored devices + quick actions
            if (Modules.on(this, Modules.MAINT)) {
                Equipment.show(this, equipBox, st.name(row), ph);
                Loans.show(this, loanBox, st.name(row), ph);
            }
        }
    }

    /** This client's calendar events (call log, follow-ups); tap one to delete it. */
    private void refreshCalendar() {
        if (calBox == null || row < 0) return;
        calBox.removeAllViews();
        ClientStore s = Data.get(this);
        if (row >= s.rows.size()) return;
        List<Followups.CalEvent> events = Followups.eventsFor(this, s.name(row));
        if (events.isEmpty()) return;
        calBox.addView(Ui.sectionTitle(this, T.t("\uD83D\uDCC5 \u05D0\u05D9\u05E8\u05D5\u05E2\u05D9\u05DD \u05D1\u05D9\u05D5\u05DE\u05DF (") + events.size() + T.t(") - \u05DC\u05D7\u05E5 \u05DC\u05DE\u05D7\u05D9\u05E7\u05D4")));
        for (final Followups.CalEvent e : events) {
            LinearLayout card = Ui.rowCard(this, e.title, TicketDb.fmt(e.start), "", 0, v -> new AlertDialog.Builder(this)
                    .setTitle(e.title)
                    .setMessage(TicketDb.fmt(e.start) + (e.description.isEmpty() ? "" : "\n\n" + e.description))
                    .setPositiveButton(T.t("\u05DE\u05D7\u05E7 \u05DE\u05D4\u05D9\u05D5\u05DE\u05DF"), (d, w) -> Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05D0\u05D9\u05E8\u05D5\u05E2 \u05DE\u05D4\u05D9\u05D5\u05DE\u05DF"), () -> {
                        if (Followups.deleteEvent(this, e.id)) {
                            Toast.makeText(this, T.t("\u05D4\u05D0\u05D9\u05E8\u05D5\u05E2 \u05E0\u05DE\u05D7\u05E7 \u05DE\u05D4\u05D9\u05D5\u05DE\u05DF"), Toast.LENGTH_SHORT).show();
                        }
                        refreshCalendar();
                    }))
                    .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                    .show());
            calBox.addView(card, Ui.cardParams(this));
        }
    }

    /** Emails sent to service providers about this client: view and send again. */
    private void refreshSent() {
        if (sentBox == null || row < 0) return;
        sentBox.removeAllViews();
        ClientStore s = Data.get(this);
        if (row >= s.rows.size()) return;
        List<TicketDb.Sent> list = TicketDb.get(this).sentForClient(s.name(row), s.keysForRow(row));
        if (list.isEmpty()) return;
        sentBox.addView(Ui.sectionTitle(this, T.t("\uD83D\uDCE8 \u05DE\u05D9\u05D9\u05DC\u05D9\u05DD \u05E9\u05E0\u05E9\u05DC\u05D7\u05D5 (") + list.size() + ")"));
        for (final TicketDb.Sent m : list) {
            String sub = TicketDb.fmt(m.time) + T.t("  \u2022  \u05D0\u05DC: ") + m.to + (m.cc.isEmpty() ? "" : T.t("\n\u05D4\u05E2\u05EA\u05E7 \u05DC\u05DC\u05E7\u05D5\u05D7: ") + m.cc);
            sentBox.addView(Ui.rowCard(this, m.subject, sub, m.cc.isEmpty() ? "" : T.t("\u05D4\u05E2\u05EA\u05E7 \u05DC\u05DC\u05E7\u05D5\u05D7"), Ui.GREEN,
                    v -> showSent(m)), Ui.cardParams(this));
        }
    }

    private void showSent(final TicketDb.Sent m) {
        new AlertDialog.Builder(this)
                .setTitle(m.subject)
                .setMessage(T.t("\u05E0\u05E9\u05DC\u05D7: ") + TicketDb.fmt(m.time) + T.t("\n\u05D0\u05DC: ") + m.to
                        + (m.cc.isEmpty() ? "" : T.t("\n\u05D4\u05E2\u05EA\u05E7: ") + m.cc)
                        + (m.ticketId > 0 ? T.t("\n\u05E7\u05E8\u05D9\u05D0\u05D4 #") + m.ticketId : "") + "\n\n" + m.body)
                .setPositiveButton(T.t("\u05E9\u05DC\u05D7 \u05E9\u05D5\u05D1 / \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4\u2026"), (d, w) -> sentActions(m))
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .show();
    }

    private void sentActions(final TicketDb.Sent m) {
        TicketDb db = TicketDb.get(this);
        TicketDb.Ticket t = m.ticketId > 0 ? db.load(m.ticketId) : null;
        TicketDb.Provider pr = t == null || t.provider.isEmpty() ? null : db.providerByName(t.provider);
        final String provName = t == null ? "" : t.provider;
        final String provPhone = pr == null ? "" : pr.phone.trim();
        final String clientPhone = m.clientPhone.trim();
        final String text = m.subject + "\n\n" + m.body;
        final String[] opts = {
                T.t("\uD83D\uDCE7 \u05E9\u05DC\u05D7 \u05E9\u05D5\u05D1 \u05D1\u05DE\u05D9\u05D9\u05DC"),
                T.t("\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA") + (provName.isEmpty() ? "" : " (" + provName + ")"),
                T.t("\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05DC\u05E7\u05D5\u05D7") + (m.clientName.isEmpty() ? "" : " (" + m.clientName + ")"),
                T.t("\uD83D\uDDD1\uFE0F \u05DE\u05D7\u05E7 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4")};
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05DE\u05D4 \u05DC\u05E2\u05E9\u05D5\u05EA \u05E2\u05DD \u05D4\u05DE\u05D9\u05D9\u05DC?"))
                .setItems(opts, (d, w) -> {
                    if (w == 0) {
                        TicketDb.Sent again = new TicketDb.Sent();
                        again.ticketId = m.ticketId;
                        again.clientName = m.clientName;
                        again.clientPhone = m.clientPhone;
                        again.to = m.to;
                        again.cc = m.cc;
                        again.subject = m.subject;
                        again.body = m.body;
                        db.addSent(again);
                        if (m.ticketId > 0) db.addNote(m.ticketId, T.t("\u05DE\u05D9\u05D9\u05DC \u05E0\u05E9\u05DC\u05D7 \u05E9\u05D5\u05D1 \u05D0\u05DC ") + m.to
                                + (m.cc.isEmpty() ? "" : T.t(" (\u05D4\u05E2\u05EA\u05E7: ") + m.cc + ")"));
                        TicketActivity.openEmail(this, m.to, m.cc, m.subject, m.body);
                    } else if (w == 1 || w == 2) {
                        String phone = w == 1 ? provPhone : clientPhone;
                        if (phone.isEmpty()) {
                            Toast.makeText(this, w == 1 ? T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA - \u05D4\u05D5\u05E1\u05E3 \u05D0\u05D5\u05EA\u05D5 \u05D1'\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA'")
                                    : T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05DC\u05E7\u05D5\u05D7"), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (m.ticketId > 0) db.addNote(m.ticketId, T.t("\u05EA\u05D5\u05DB\u05DF \u05D4\u05DE\u05D9\u05D9\u05DC \u05E0\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC")
                                + (w == 1 ? provName : (m.clientName.isEmpty() ? T.t("\u05DC\u05E7\u05D5\u05D7") : m.clientName)));
                        open(WaApp.view(Uri.parse("https://wa.me/"
                                + whatsAppNumber(phone) + "?text=" + Uri.encode(text))));
                    } else {
                        Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA \u05DE\u05D9\u05D9\u05DC \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4"), () -> {
                            db.deleteSent(m.id);
                            refreshSent();
                        });
                    }
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private void refreshTickets() {
        if (ticketBox == null || row < 0) return;
        ticketBox.removeAllViews();
        ClientStore s = Data.get(this);
        if (row >= s.rows.size()) return;
        final String cName = s.name(row), cPhone = s.firstPhone(row);
        TextView cr = Ui.text(this, "\uD83D\uDCDE " + T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u05DE\u05D5\u05E7\u05DC\u05D8\u05D5\u05EA \u05E2\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D5\u05EA\u05DE\u05DC\u05D5\u05DC \u203A"), 14, Theme.CALL_FG, true);
        cr.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        cr.setOnClickListener(v -> CallRecsActivity.open(this, cName, cPhone, null, null, null));
        ticketBox.addView(cr);
        List<TicketDb.Ticket> list = TicketDb.get(this).forClient(s.name(row), s.keysForRow(row));
        if (list.isEmpty()) return;
        ticketBox.addView(Ui.sectionTitle(this, T.t("\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA (") + list.size() + ")"));
        for (final TicketDb.Ticket t : list) {
            String badge;
            int color;
            if (t.isOverdue()) { badge = T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"); color = Ui.RED; }
            else if (!t.isOpen()) { badge = T.t("\u05E1\u05D2\u05D5\u05E8\u05D4"); color = Ui.MUTED; }
            else { badge = He.status(t.status); color = Ui.PRIMARY; }
            String sub = "#" + t.id + "  \u2022  " + TicketDb.fmt(t.created)
                    + (t.followupAt > 0 && t.isOpen() ? T.t("\n\u05DE\u05E2\u05E7\u05D1: ") + TicketDb.fmt(t.followupAt) : "");
            ticketBox.addView(Ui.rowCard(this, t.title, sub, badge, color, v -> startActivity(
                    new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id))), Ui.cardParams(this));
        }
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DC\u05E4\u05E2\u05D5\u05DC\u05D4 \u05D6\u05D5"), Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
