package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Outsourcing service providers: name, phone (WhatsApp) and email. */
public class ProvidersActivity extends Activity {
    private ArrayAdapter<String> adapter;
    private List<TicketDb.Provider> list = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(T.t("\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA - \u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(12);
        root.setPadding(p, p, p, p);
        root.addView(Theme.header(this, T.t("\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA - \u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5")));

        TextView hint = Theme.body(this, "", Theme.TEXT_SECONDARY);
        hint.setText(T.t("\u05DC\u05D7\u05E5 \u05E2\u05DC \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA \u05DB\u05D3\u05D9 \u05DC\u05E2\u05D3\u05DB\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF (\u05DC\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4) \u05D5\u05DE\u05D9\u05D9\u05DC."));
        root.addView(hint);

        Button add = new Button(this);
        add.setAllCaps(false);
        add.setTextSize(18);
        add.setText(T.t("+ \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA \u05D7\u05D3\u05E9"));
        add.setOnClickListener(v -> edit(new TicketDb.Provider()));
        root.addView(add);

        // From the phone's contacts: name, phone and e-mail filled in, then the usual form.
        Button fromContacts = new Button(this);
        fromContacts.setAllCaps(false);
        fromContacts.setTextSize(15);
        fromContacts.setText("\uD83D\uDCC7 " + T.t("\u05D4\u05D5\u05E1\u05E3 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"));
        fromContacts.setOnClickListener(v -> { pName = null; pickContact(); });
        root.addView(fromContacts);

        ListView lv = new ListView(this);
        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @Override
            public android.view.View getView(int position, android.view.View convertView, ViewGroup parent) {
                android.view.View v = super.getView(position, convertView, parent);
                v.setPadding(dp(16), dp(16), dp(16), dp(16));
                v.setBackground(Theme.cardBg(getContext()));
                v.setTextAlignment(android.view.View.TEXT_ALIGNMENT_VIEW_START);
                TextView rowText = (TextView) v;
                rowText.setTextColor(Theme.TEXT_PRIMARY);
                rowText.setTextSize(Theme.BODY);
                rowText.setTypeface(Theme.typeface(0));
                rowText.setLetterSpacing(0f);
                rowText.setLineSpacing(dp(4), 1f);
                return v;
            }
        };
        lv.setDivider(new android.graphics.drawable.ColorDrawable(0x00000000));
        lv.setDividerHeight(dp(8));
        lv.setPadding(0, dp(8), 0, dp(8));
        lv.setClipToPadding(false);
        lv.setAdapter(adapter);
        lv.setOnItemClickListener((parent, view, pos, id) -> edit(list.get(pos)));
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        He.rtl(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        list = TicketDb.get(this).providers();
        List<String> items = new ArrayList<>();
        for (TicketDb.Provider pr : list) {
            StringBuilder sb = new StringBuilder(pr.name);
            sb.append("\n").append(pr.phone.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF") : T.t("\u05D8\u05DC\u05E4\u05D5\u05DF: ") + pr.phone);
            sb.append("\n").append(pr.email.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05DE\u05D9\u05D9\u05DC") : T.t("\u05DE\u05D9\u05D9\u05DC: ") + pr.email);
            items.add(sb.toString());
        }
        adapter.clear();
        adapter.addAll(items);
    }

    private void edit(final TicketDb.Provider pr) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        box.setPadding(p, p, p, 0);
        final EditText name = field(box, T.t("\u05E9\u05DD"), pr.name, InputType.TYPE_CLASS_TEXT);
        final EditText phone = field(box, T.t("\u05D8\u05DC\u05E4\u05D5\u05DF (\u05DC\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"), pr.phone, InputType.TYPE_CLASS_PHONE);
        final EditText email = field(box, T.t("\u05DE\u05D9\u05D9\u05DC"), pr.email,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        Button fill = new Button(this);
        fill.setAllCaps(false);
        fill.setTextSize(14);
        fill.setText("\uD83D\uDCC7 " + T.t("\u05DE\u05DC\u05D0 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"));
        fill.setOnClickListener(v -> { pName = name; pPhone = phone; pMail = email; pickContact(); });
        box.addView(fill);
        if (pr.id > 0) {
            Button calls = new Button(this);
            calls.setAllCaps(false);
            calls.setTextSize(14);
            calls.setText("\uD83D\uDCDE " + T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u05DE\u05D5\u05E7\u05DC\u05D8\u05D5\u05EA \u05D5\u05EA\u05DE\u05DC\u05D5\u05DC"));
            calls.setOnClickListener(v -> CallRecsActivity.open(this, pr.name, pr.phone, null, null, null));
            box.addView(calls);
        }
        final java.util.List<String> chosen = Templates.ofProvider(this, pr.name);
        final Button tpls = new Button(this);
        tpls.setAllCaps(false);
        tpls.setTextSize(14);
        final Runnable tplLabel = () -> tpls.setText("\uD83D\uDCDD " + T.t("\u05EA\u05D1\u05E0\u05D9\u05D5\u05EA \u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC: ") + (chosen.isEmpty() ? T.t("\u05D0\u05D9\u05DF") : String.join(", ", chosen)));
        tplLabel.run();
        tpls.setOnClickListener(v -> {
            java.util.List<String> names = new java.util.ArrayList<>();
            for (Templates.Tpl x : Templates.list(this)) if (!Templates.SUMMARY_TEMPLATE.equals(x.name)) names.add(x.name);
            if (names.isEmpty()) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05EA\u05D1\u05E0\u05D9\u05D5\u05EA \u2013 \u05D4\u05D5\u05E1\u05E3 \u05D1\u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u05EA\u05D1\u05E0\u05D9\u05D5\u05EA"), Toast.LENGTH_LONG).show(); return; }
            final String[] arr = names.toArray(new String[0]);
            final boolean[] on = new boolean[arr.length];
            for (int i = 0; i < arr.length; i++) on[i] = chosen.contains(arr[i]);
            new AlertDialog.Builder(this).setTitle("\uD83D\uDCDD " + T.t("\u05EA\u05D1\u05E0\u05D9\u05D5\u05EA \u05E9\u05DC \u05E0\u05D5\u05EA\u05DF \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA"))
                    .setMultiChoiceItems(arr, on, (d, w, ch) -> on[w] = ch)
                    .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), (d, w) -> { chosen.clear(); for (int i = 0; i < arr.length; i++) if (on[i]) chosen.add(arr[i]); tplLabel.run(); })
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
        });
        box.addView(tpls);
        box.setLayoutDirection(T.dir());

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(pr.id == 0 ? T.t("\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA \u05D7\u05D3\u05E9") : T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA"))
                .setView(box)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) {
                        Toast.makeText(this, T.t("\u05D7\u05E1\u05E8 \u05E9\u05DD"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!pr.name.isEmpty() && !pr.name.equals(n)) Templates.setOfProvider(this, pr.name, new java.util.ArrayList<>());
                    Templates.setOfProvider(this, n, chosen);
                    pr.name = n;
                    pr.phone = phone.getText().toString().trim();
                    pr.email = email.getText().toString().trim();
                    TicketDb.get(this).saveProvider(pr);
                    refresh();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (pr.id > 0) {
            b.setNeutralButton(T.t("\u05DE\u05D7\u05E7"), (d, w) -> new AlertDialog.Builder(this)
                    .setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA ") + pr.name + "?")
                    .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d2, w2) -> Auth.confirm(this, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA ") + pr.name, () -> {
                        TicketDb.get(this).deleteProvider(pr.id);
                        refresh();
                    }))
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .show());
        }
        b.show();
    }

    private static final int REQ_CONTACT = 95;
    /** Fields of the open form to fill, or null to open a new form from the contact. */
    private EditText pName, pPhone, pMail;

    private void pickContact() {
        try {
            startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_PICK,
                    android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_CONTACT);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8"), android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_CONTACT || res != RESULT_OK || data == null || data.getData() == null) return;
        String nm = "", ph = "", mail = "";
        try (android.database.Cursor k = getContentResolver().query(data.getData(), new String[]{
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID}, null, null, null)) {
            if (k != null && k.moveToFirst()) {
                nm = k.getString(0) == null ? "" : k.getString(0);
                ph = k.getString(1) == null ? "" : k.getString(1);
                mail = contactEmail(k.getLong(2));
            }
        } catch (Exception ignored) { Err.log(ignored); }
        if (nm.isEmpty() && ph.isEmpty()) return;
        if (pName != null) {
            pName.setText(nm);
            pPhone.setText(ph);
            if (!mail.isEmpty()) pMail.setText(mail);
            return;
        }
        for (TicketDb.Provider ex : TicketDb.get(this).providers()) {
            if (ex.name.equalsIgnoreCase(nm.trim())) {
                android.widget.Toast.makeText(this, T.t("\u05DB\u05D1\u05E8 \u05E7\u05D9\u05D9\u05DD \u2013 \u05E4\u05D5\u05EA\u05D7 \u05DC\u05E2\u05E8\u05D9\u05DB\u05D4: ") + ex.name, android.widget.Toast.LENGTH_SHORT).show();
                if (ex.phone.isEmpty()) ex.phone = ph;
                if (ex.email.isEmpty()) ex.email = mail;
                edit(ex);
                return;
            }
        }
        TicketDb.Provider pr = new TicketDb.Provider();
        pr.name = nm.trim();
        pr.phone = ph.trim();
        pr.email = mail;
        edit(pr);
    }

    private String contactEmail(long contactId) {
        if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return "";
        try (android.database.Cursor k = getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS},
                android.provider.ContactsContract.CommonDataKinds.Email.CONTACT_ID + "=?", new String[]{String.valueOf(contactId)}, null)) {
            if (k != null && k.moveToFirst() && k.getString(0) != null) return k.getString(0).trim();
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }

    private EditText field(LinearLayout box, String label, String value, int type) {
        TextView l = Theme.label(this, label, Theme.TEXT_SECONDARY);
        box.addView(l);
        EditText e = new EditText(this);
        e.setInputType(type);
        e.setText(value);
        box.addView(e);
        return e;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
