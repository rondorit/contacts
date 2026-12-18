package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pick a client: from the client list (search by name, phone or any field) or from the phone's contacts;
 * the search starts with a hint (e.g. the sender's name).
 */
final class ClientPick {
    private ClientPick() { }

    interface Cb { void on(String name, String phone); }

    private static final class Contact { String name, phone; }

    static void show(final Activity a, String hint, final Cb cb) {
        final ClientStore s = Data.get(a);
        int p = Ui.dp(a, 16);
        LinearLayout lay = new LinearLayout(a);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(p, p / 2, p, 0);
        // the source: the client list / the phone's contacts
        LinearLayout tabs = new LinearLayout(a);
        final TextView tC = tab(a, "\uD83D\uDC65 " + T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA")), tP = tab(a, "\uD83D\uDCC7 " + T.t("\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8"));
        tabs.addView(tC, new LinearLayout.LayoutParams(0, -2, 1f));
        tabs.addView(tP, new LinearLayout.LayoutParams(0, -2, 1f));
        lay.addView(tabs);
        final EditText search = new EditText(a);
        search.setHint(T.t("\uD83D\uDD0D \u05D7\u05D9\u05E4\u05D5\u05E9 \u05DC\u05E4\u05D9 \u05E9\u05DD, \u05D8\u05DC\u05E4\u05D5\u05DF \u05D0\u05D5 \u05DB\u05DC \u05E9\u05D3\u05D4"));
        search.setSingleLine(true);
        lay.addView(search);
        final ListView lv = new ListView(a);
        final List<String[]> shown = new ArrayList<>();   // {name, phone}
        final ArrayAdapter<String> ad = new ArrayAdapter<>(a, android.R.layout.simple_list_item_1, new ArrayList<>());
        lv.setAdapter(ad);
        lay.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 360)));
        final boolean[] contacts = {false};
        final List<Contact> book = new ArrayList<>();
        final Runnable filter = () -> {
            shown.clear();
            ad.clear();
            String q = search.getText().toString().trim();
            if (contacts[0]) {
                String lq = q.toLowerCase(Locale.ROOT), dq = q.replaceAll("\\D", "");
                String first = lq.contains(" ") ? lq.substring(0, lq.indexOf(' ')) : lq;
                for (int pass = 0; pass < 2 && shown.isEmpty(); pass++) {
                    String w = pass == 0 ? lq : first;
                    for (Contact c : book) {
                        if (shown.size() >= 200) break;
                        boolean hit = w.isEmpty() || c.name.toLowerCase(Locale.ROOT).contains(w) || (dq.length() >= 3 && c.phone.replaceAll("\\D", "").contains(dq));
                        if (hit) { shown.add(new String[]{c.name, c.phone}); ad.add(c.name + "   " + c.phone); }
                    }
                    if (w.equals(first)) break;
                }
                if (book.isEmpty()) ad.add(T.t("\u05D0\u05D9\u05DF \u05D2\u05D9\u05E9\u05D4 \u05DC\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 / \u05D0\u05D9\u05DF \u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8"));
                return;
            }
            List<Integer> rows = s.search(q);
            // nothing for the whole hint ("\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u2013 \u05D7\u05D1\u05E8\u05EA X"): try its first word
            if (rows.isEmpty() && q.contains(" ")) rows = s.search(q.substring(0, q.indexOf(' ')));
            for (int r : rows) {
                if (shown.size() >= 200) break;
                shown.add(new String[]{s.name(r), s.firstPhone(r)});
                ad.add(s.name(r) + "   " + s.firstPhone(r));
            }
        };
        final Runnable paint = () -> {
            tC.setTextColor(contacts[0] ? Theme.TEXT_SECONDARY : Theme.MINT);
            tP.setTextColor(contacts[0] ? Theme.MINT : Theme.TEXT_SECONDARY);
            tC.setBackgroundColor(contacts[0] ? 0 : 0x223FB68B);
            tP.setBackgroundColor(contacts[0] ? 0x223FB68B : 0);
            filter.run();
        };
        tC.setOnClickListener(v -> { contacts[0] = false; paint.run(); });
        tP.setOnClickListener(v -> {
            if (a.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 61);
                return;
            }
            if (book.isEmpty()) book.addAll(load(a));
            contacts[0] = true;
            paint.run();
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int i, int b, int c) { }
            @Override public void onTextChanged(CharSequence x, int i, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { filter.run(); }
        });
        if (hint != null) search.setText(hint.trim());
        paint.run();
        final AlertDialog dlg = new AlertDialog.Builder(a).setTitle("\uD83D\uDC64 " + T.t("\u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7")).setView(lay)
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).create();
        lv.setOnItemClickListener((parent, view, pos, id) -> {
            if (pos >= shown.size()) return;
            String[] x = shown.get(pos);
            dlg.dismiss();
            cb.on(x[0], x[1]);
        });
        dlg.show();
    }

    private static TextView tab(Activity a, String text) {
        TextView t = Ui.text(a, text, 15, Theme.TEXT_SECONDARY, true);
        t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
        return t;
    }

    /** The phone's contacts with a number (one row per number). */
    private static List<Contact> load(Context c) {
        List<Contact> l = new ArrayList<>();
        try (Cursor k = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC")) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            while (k != null && k.moveToNext()) {
                Contact x = new Contact();
                x.name = k.getString(0) == null ? "" : k.getString(0).trim();
                x.phone = k.getString(1) == null ? "" : k.getString(1).trim();
                String d = x.phone.replaceAll("\\D", "");
                String key = x.name + "|" + (d.length() > 9 ? d.substring(d.length() - 9) : d);
                if (x.name.isEmpty() || !seen.add(key)) continue;
                l.add(x);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return l;
    }

    /** The e-mail of a phone contact (by its number, else its name); "" if none. */
    static String contactEmail(Context c, String name, String phone) {
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "";
        long id = -1;
        try {
            if (phone != null && !phone.isEmpty()) {
                try (Cursor k = c.getContentResolver().query(android.net.Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, android.net.Uri.encode(phone)),
                        new String[]{ContactsContract.PhoneLookup._ID}, null, null, null)) {
                    if (k != null && k.moveToFirst()) id = k.getLong(0);
                }
            }
            if (id < 0 && name != null && !name.isEmpty()) {
                try (Cursor k = c.getContentResolver().query(ContactsContract.Contacts.CONTENT_URI, new String[]{ContactsContract.Contacts._ID},
                        ContactsContract.Contacts.DISPLAY_NAME + " = ?", new String[]{name}, null)) {
                    if (k != null && k.moveToFirst()) id = k.getLong(0);
                }
            }
            if (id < 0) return "";
            try (Cursor k = c.getContentResolver().query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Email.ADDRESS}, ContactsContract.CommonDataKinds.Email.CONTACT_ID + " = ?",
                    new String[]{String.valueOf(id)}, null)) {
                if (k != null && k.moveToFirst() && k.getString(0) != null) return k.getString(0).trim();
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }
}
