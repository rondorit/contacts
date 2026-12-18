package com.clientcaller.app;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Keeps the imported client list in memory and on the phone's private storage. */
final class Data {
    static final String FILE = "clients.tsv";
    static final String KEY_PHONE_COLS = "phone_cols";  // header names, tab separated
    static final String KEY_NAME_COL = "name_col";      // header name
    private static ClientStore cache;

    private Data() { }

    static synchronized ClientStore get(Context ctx) {
        if (cache == null) {
            cache = new ClientStore();
            File f = new File(ctx.getApplicationContext().getFilesDir(), FILE);
            if (f.exists()) {
                try { cache.loadFile(f); } catch (Exception ignored) { Err.log(ignored); }
            }
            applyPhoneColumns(ctx, cache);
            mergeContacts(ctx, cache);
        }
        return cache;
    }

    static final String KEY_EDITED = "clients_edited";  // changed in the app since last import/export

    /** Saves the client list after adding/editing/deleting in the app. */
    static synchronized void saveEdits(Context ctx) throws java.io.IOException {
        ClientStore s = get(ctx);
        s.saveFile(new File(ctx.getApplicationContext().getFilesDir(), FILE));
        ClientCloud.soon(ctx);
        CallLogger.prefs(ctx).edit().putBoolean(KEY_EDITED, true).apply();
    }

    static final String KEY_HIDDEN = "hidden_cols";   // column titles not shown in the client card

    static java.util.List<String> hiddenColumns(Context ctx) {
        String saved = CallLogger.prefs(ctx).getString(KEY_HIDDEN, T.t("\u05DE\u05D6\u05D4\u05D4"));
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String x : saved.split("\t")) if (!x.trim().isEmpty()) out.add(x.trim());
        return out;
    }

    static void saveHiddenColumns(Context ctx, java.util.List<String> names) {
        CallLogger.prefs(ctx).edit().putString(KEY_HIDDEN, String.join("\t", names)).apply();
    }

    static final String KEY_ACC_TABLE = "access_table";
    static final String KEY_ACC_URI = "access_uri";
    static final String KEY_ACC_EDITS = "acc_edits";
    static final String KEY_ACC_DELETES = "acc_deletes";
    static final String ACCESS_COPY = "source.accdb";
    static final String ID_COL = "\u05DE\u05D6\u05D4\u05D4";

    /** "i:<id>" when the client has an ID (\u05DE\u05D6\u05D4\u05D4), otherwise "n:<name>". */
    static String identity(ClientStore s, int r) {
        int ic = s.headers.indexOf(ID_COL);
        String id = ic >= 0 ? s.rows.get(r).get(ic).trim() : "";
        return id.isEmpty() ? "n:" + s.name(r) : "i:" + AccessExport.norm(id);
    }

    static java.util.List<String> list(Context ctx, String key) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String x : CallLogger.prefs(ctx).getString(key, "").split("\t")) if (!x.isEmpty()) out.add(x);
        return out;
    }

    private static void putList(Context ctx, String key, java.util.List<String> l) {
        CallLogger.prefs(ctx).edit().putString(key, String.join("\t", l)).apply();
    }

    static boolean fromAccess(Context ctx) {
        return !CallLogger.prefs(ctx).getString(KEY_ACC_TABLE, "").isEmpty();
    }

    static void recordEdit(Context ctx, String ident) {
        if (!fromAccess(ctx)) return;
        java.util.List<String> l = list(ctx, KEY_ACC_EDITS);
        if (!l.contains(ident)) l.add(ident);
        putList(ctx, KEY_ACC_EDITS, l);
    }

    static void recordDelete(Context ctx, String ident) {
        if (!fromAccess(ctx)) return;
        java.util.List<String> e = list(ctx, KEY_ACC_EDITS);
        e.remove(ident);
        putList(ctx, KEY_ACC_EDITS, e);
        if (ident.startsWith("n:")) return;   // never saved to Access (no ID yet)
        java.util.List<String> d = list(ctx, KEY_ACC_DELETES);
        if (!d.contains(ident)) d.add(ident);
        putList(ctx, KEY_ACC_DELETES, d);
    }

    static void clearAccessChanges(Context ctx) {
        CallLogger.prefs(ctx).edit().remove(KEY_ACC_EDITS).remove(KEY_ACC_DELETES).apply();
    }

    // ------------------------------------------------------------------ \uD83D\uDCC7 the phone's contacts as clients
    static final String KEY_CONTACTS_AS_CLIENTS = "contacts_as_clients";

    static boolean contactsAsClients(Context c) {
        return CallLogger.prefs(c).getBoolean(KEY_CONTACTS_AS_CLIENTS, true) && PhoneContacts.enabled(c);
    }

    /**
     * Adds the phone's contacts that the client file does not have (by any phone number) after its rows: name, phones
     * (a second phone column gets the second number), e-mail when there is an e-mail column. They are not saved to the file.
     */
    static void mergeContacts(Context ctx, ClientStore s) {
        if (s.own >= 0) { while (s.rows.size() > s.own) s.rows.remove(s.rows.size() - 1); s.own = -1; }
        if (!contactsAsClients(ctx)) { s.reindex(); return; }
        java.util.LinkedHashMap<Long, String> names = new java.util.LinkedHashMap<>();
        java.util.HashMap<Long, java.util.List<String>> phones = new java.util.HashMap<>(), mails = new java.util.HashMap<>();
        android.content.ContentResolver cr = ctx.getContentResolver();
        try (android.database.Cursor cur = cr.query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID, android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null,
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC")) {
            while (cur != null && cur.moveToNext()) {
                long id = cur.getLong(0); String n = cur.getString(1), num = cur.getString(2);
                if (n == null || n.trim().isEmpty() || num == null || num.trim().isEmpty()) continue;
                names.put(id, n.trim());
                java.util.List<String> l = phones.get(id); if (l == null) { l = new ArrayList<>(); phones.put(id, l); }
                String k = ClientStore.key(num); boolean dup = false;
                for (String x : l) if (ClientStore.key(x).equals(k)) { dup = true; break; }
                if (!dup) l.add(num.trim());
            }
        } catch (Exception e) { s.reindex(); return; }
        if (names.isEmpty()) { s.reindex(); return; }
        if (s.headers.isEmpty()) { s.headers.add("\u05E9\u05DD"); s.headers.add("\u05D8\u05DC\u05E4\u05D5\u05DF"); s.nameCol = 0; s.phoneCols.clear(); s.phoneCols.add(1); }
        int mailCol = -1;
        for (int c = 0; c < s.headers.size(); c++) { String h = s.headers.get(c).toLowerCase(java.util.Locale.ROOT); if (h.contains("mail") || h.contains("\u05DE\u05D9\u05D9\u05DC") || h.contains("\u05D3\u05D5\u05D0")) { mailCol = c; break; } }
        if (mailCol >= 0) {
            try (android.database.Cursor cur = cr.query(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    new String[]{android.provider.ContactsContract.CommonDataKinds.Email.CONTACT_ID, android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS}, null, null, null)) {
                while (cur != null && cur.moveToNext()) {
                    long id = cur.getLong(0); String m = cur.getString(1);
                    if (m == null || m.trim().isEmpty() || !names.containsKey(id)) continue;
                    java.util.List<String> l = mails.get(id); if (l == null) { l = new ArrayList<>(); mails.put(id, l); }
                    l.add(m.trim());
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        s.reindex();
        int start = s.rows.size(); java.util.HashSet<String> taken = new java.util.HashSet<>();
        for (java.util.Map.Entry<Long, String> e : names.entrySet()) {
            java.util.List<String> nums = phones.get(e.getKey());
            boolean known = false;
            for (String n : nums) { String k = ClientStore.key(n); if (s.find(n) >= 0 || !taken.add(k)) { known = true; break; } }
            if (known) continue;   // already a client of the file (or another contact with the same number)
            java.util.List<String> row = new ArrayList<>();
            for (int c = 0; c < s.headers.size(); c++) row.add("");
            row.set(s.nameCol, e.getValue());
            for (int i = 0; i < s.phoneCols.size() && i < nums.size(); i++) row.set(s.phoneCols.get(i), nums.get(i));
            if (s.phoneCols.size() == 1 && nums.size() > 1) row.set(s.phoneCols.get(0), String.join(" / ", nums));
            java.util.List<String> ms = mails.get(e.getKey());
            if (mailCol >= 0 && ms != null && !ms.isEmpty() && mailCol != s.nameCol && !s.phoneCols.contains(mailCol)) row.set(mailCol, ms.get(0));
            s.rows.add(row);
        }
        if (s.rows.size() > start) s.own = start;
        s.reindex();
    }

    static synchronized void reset() {
        cache = null;
    }

    static synchronized void set(Context ctx, ClientStore s) {
        applyPhoneColumns(ctx, s);
        mergeContacts(ctx, s);
        cache = s;
        ClientCloud.soon(ctx);
    }

    /** If the user chose the phone columns by hand, use those (matched by column title). */
    static void applyPhoneColumns(Context ctx, ClientStore s) {
        String nameCol = CallLogger.prefs(ctx).getString(KEY_NAME_COL, "");
        if (!nameCol.isEmpty() && s.headers.indexOf(nameCol) >= 0) s.setNameColumn(s.headers.indexOf(nameCol));
        String saved = CallLogger.prefs(ctx).getString(KEY_PHONE_COLS, "");
        if (saved.isEmpty()) return;
        List<Integer> cols = new ArrayList<>();
        for (String name : saved.split("\t")) {
            int i = s.headers.indexOf(name);
            if (i >= 0) cols.add(i);
        }
        if (!cols.isEmpty()) s.setPhoneColumns(cols);
        if (!nameCol.isEmpty() && s.headers.indexOf(nameCol) >= 0) s.setNameColumn(s.headers.indexOf(nameCol));
    }

    static synchronized void saveNameColumn(Context ctx, String name) {
        CallLogger.prefs(ctx).edit().putString(KEY_NAME_COL, name).apply();
        if (cache != null) applyPhoneColumns(ctx, cache);
    }

    static synchronized void savePhoneColumns(Context ctx, List<String> names) {
        CallLogger.prefs(ctx).edit().putString(KEY_PHONE_COLS, String.join("\t", names)).apply();
        if (cache != null) {
            // Reload so automatic detection doesn't mix with the new choice.
            ClientStore s = new ClientStore();
            File f = new File(ctx.getApplicationContext().getFilesDir(), FILE);
            try { if (f.exists()) s.loadFile(f); } catch (Exception ignored) { Err.log(ignored); }
            applyPhoneColumns(ctx, s);
            mergeContacts(ctx, s);
            cache = s;
        }
    }
}
