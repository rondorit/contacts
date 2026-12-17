package com.clientcaller.app;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Finds a person's e-mail by phone and name: phone contacts (incl. Google / Outlook accounts synced to the phone),
 *  addresses learned from shared mail, and the connected Outlook mailbox. Runs off the UI thread. */
final class EmailFind {
    private EmailFind() { }

    interface Done { void found(String email, String where); }

    static void find(final Context c0, final String name, final String phone, final Done done) {
        final Context c = c0.getApplicationContext();
        new Thread(() -> {
            String[] r = null;
            try { r = findNow(c, name == null ? "" : name.trim(), phone == null ? "" : phone.trim()); } catch (Exception ignored) { Err.log(ignored); }
            final String[] out = r;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> done.found(out == null ? "" : out[0], out == null ? "" : out[1]));
        }).start();
    }

    /** {email, where} or null. */
    static String[] findNow(Context c, String name, String phone) {
        boolean contacts = c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (contacts && digits(phone).length() >= 7) {
            String m = byPhone(c, phone);
            if (!m.isEmpty()) return new String[]{m, "\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"};
        }
        if (name.length() < 2) return null;
        if (contacts) {
            String m = byName(c, name);
            if (!m.isEmpty()) return new String[]{m, "\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"};
        }
        try {   // learned from shared e-mails: address -> client name
            org.json.JSONObject mm = new org.json.JSONObject(CallLogger.prefs(c).getString("mail_map", "{}"));
            String hit = null;
            for (java.util.Iterator<String> it = mm.keys(); it.hasNext(); ) {
                String a = it.next();
                if (a.startsWith("@")) continue;
                if (sameName(name, mm.getJSONObject(a).optString("n"))) { if (hit != null && !hit.equals(a)) { hit = null; break; } hit = a; }
            }
            if (hit != null) return new String[]{hit, "\u05DE\u05D9\u05D9\u05DC\u05D9\u05DD \u05E7\u05D5\u05D3\u05DE\u05D9\u05DD"};
        } catch (Exception ignored) { Err.log(ignored); }
        String[] o = OutlookMail.emailOfName(c, name);
        if (o != null) return new String[]{o[1], "Outlook"};
        return null;
    }

    private static String byPhone(Context c, String phone) {
        Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phone));
        Set<Long> ids = new LinkedHashSet<>();
        try (Cursor k = c.getContentResolver().query(u, new String[]{ContactsContract.PhoneLookup._ID}, null, null, null)) {
            while (k != null && k.moveToNext()) ids.add(k.getLong(0));
        } catch (Exception ignored) { Err.log(ignored); }
        if (ids.isEmpty()) {   // +972 vs 0 forms
            String d = digits(phone);
            String alt = d.startsWith("972") ? "0" + d.substring(3) : d.startsWith("0") ? "+972" + d.substring(1) : "";
            if (!alt.isEmpty()) try (Cursor k = c.getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(alt)),
                    new String[]{ContactsContract.PhoneLookup._ID}, null, null, null)) {
                while (k != null && k.moveToNext()) ids.add(k.getLong(0));
            } catch (Exception ignored) { Err.log(ignored); }
        }
        for (long id : ids) {
            try (Cursor k = c.getContentResolver().query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Email.ADDRESS},
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID + "=?", new String[]{String.valueOf(id)}, null)) {
                while (k != null && k.moveToNext()) { String a = k.getString(0); if (a != null && a.contains("@")) return a.trim(); }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        return "";
    }

    /** One contact whose name matches (in any order; extra words like a company are fine). Two different = no guess. */
    private static String byName(Context c, String name) {
        String hit = "";
        try (Cursor k = c.getContentResolver().query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Email.ADDRESS, ContactsContract.CommonDataKinds.Email.DISPLAY_NAME}, null, null, null)) {
            while (k != null && k.moveToNext()) {
                String a = k.getString(0), n = k.getString(1);
                if (a == null || !a.contains("@") || !sameName(name, n)) continue;
                if (!hit.isEmpty() && !hit.equalsIgnoreCase(a.trim())) return "";
                hit = a.trim();
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return hit;
    }

    /** "\u05DE\u05D0\u05D9\u05D4 \u05D4\u05D5\u05D8 \u05DE\u05D8\u05DC" ~ "\u05DE\u05D0\u05D9\u05D4": every word of one name is in the other. */
    static boolean sameName(String a, String b) {
        if (a == null || b == null) return false;
        String[] x = words(a), y = words(b);
        if (x.length == 0 || y.length == 0) return false;
        return contains(x, y) || contains(y, x);
    }

    private static boolean contains(String[] big, String[] small) {
        for (String s : small) {
            boolean in = false;
            for (String g : big) if (g.equals(s)) { in = true; break; }
            if (!in) return false;
        }
        return true;
    }

    private static String[] words(String s) {
        String t = s.toLowerCase(Locale.ROOT).replaceAll("[\"'\u05F3\u05F4.,()\\-]", " ").trim();
        return t.isEmpty() ? new String[0] : t.split("\\s+");
    }

    private static String digits(String s) { return s == null ? "" : s.replaceAll("[^0-9]", ""); }
}
