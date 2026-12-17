package com.clientcaller.app;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The client of a shared e-mail: by the sender's address, the address's company domain, the sender's name or a phone number in the text. */
final class MailClient {
    private MailClient() { }

    static final class Hit {
        String name = "", phone = "", how = "", subject = "";
        String addr = "", sender = "";   // the sender as found in the text (for learning / the picker's search)
    }

    // ------------------------------------------------------------------ learned: this address = this client

    /** The client chosen for a sender's address \u2013 the next e-mail from it gets that client at once. */
    static void learn(Context c, String addr, String name, String phone) {
        if (addr == null || addr.isEmpty() || name == null || name.isEmpty()) return;
        try {
            org.json.JSONObject m = new org.json.JSONObject(CallLogger.prefs(c).getString("mail_map", "{}"));
            m.put(addr.toLowerCase(Locale.ROOT), new org.json.JSONObject().put("n", name).put("p", phone == null ? "" : phone));
            String d = addr.substring(addr.indexOf('@') + 1).toLowerCase(Locale.ROOT);
            if (!d.matches("(?i)(" + FREE + ")")) m.put("@" + d, new org.json.JSONObject().put("n", name).put("p", phone == null ? "" : phone));
            CallLogger.prefs(c).edit().putString("mail_map", m.toString()).apply();
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static org.json.JSONObject learned(Context c, String addr) {
        try {
            org.json.JSONObject m = new org.json.JSONObject(CallLogger.prefs(c).getString("mail_map", "{}"));
            org.json.JSONObject x = m.optJSONObject(addr);
            if (x == null) x = m.optJSONObject("@" + addr.substring(addr.indexOf('@') + 1));
            return x;
        } catch (Exception e) { return null; }
    }

    /** Find by a sender known from elsewhere (the Outlook mailbox): name + address. */
    static Hit bySender(Context c, String name, String addr) {
        String t = "From: " + (name == null ? "" : name) + (addr == null || addr.isEmpty() ? "" : " <" + addr + ">");
        Hit h = find(c, t, "");
        if (h.addr.isEmpty() && addr != null) h.addr = addr.toLowerCase(Locale.ROOT);
        if (h.sender.isEmpty() && name != null) h.sender = name;
        return h;
    }

    private static final Pattern ADDR = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern FROM = Pattern.compile("(?im)^\\s*(?:from|von|de|\u043E\u0442|\u05DE\u05D0\u05EA|\u05DE)\\s*:\\s*\"?([^\"<\\n]*?)\"?\\s*(?:<([^>\\s]+@[^>\\s]+)>|\\(([^)\\s]+@[^)\\s]+)\\)|([^\\s]+@[^\\s]+))?\\s*$");
    private static final Pattern SUBJ = Pattern.compile("(?im)^\\s*(?:subject|betreff|objet|\u0442\u0435\u043C\u0430|\u05E0\u05D5\u05E9\u05D0)\\s*:\\s*(.+)$");
    private static final Pattern PHONE = Pattern.compile("(?:\\+972[-\\s]?|0)(?:5\\d|[2-489]|7\\d)[-\\s]?\\d{3}[-\\s]?\\d{4}");
    private static final String FREE = "gmail.com|googlemail.com|walla.co.il|walla.com|hotmail.com|outlook.com|live.com|msn.com|yahoo.com|icloud.com|me.com"
            + "|012.net.il|013net.net|zahav.net.il|bezeqint.net|netvision.net.il|inter.net.il|smile.net.il|yandex.ru|mail.ru|aol.com|proton.me|protonmail.com";

    /** Is the text an e-mail? (an address with a From/\u05DE\u05D0\u05EA line, or the share came with a subject) */
    static boolean looksLikeMail(String text, String subject) {
        return (subject != null && !subject.trim().isEmpty() && ADDR.matcher(text).find()) || FROM.matcher(text).find();
    }

    static Hit find(Context c, String text, String subject) {
        Hit h = new Hit();
        if (text == null) return h;
        String me = Cloud.email();
        // subject: from the share, else a "Subject:" / "\u05E0\u05D5\u05E9\u05D0:" line
        if (subject != null && !subject.trim().isEmpty()) h.subject = subject.trim();
        else { Matcher s = SUBJ.matcher(text); if (s.find()) h.subject = s.group(1).trim(); }
        h.subject = h.subject.replaceAll("^(?i)(re|fw|fwd|\u05D4\u05E9\u05D1|\u05D4\u05D5\u05E2\u05D1\u05E8|\u05EA\u05E9\u05D5\u05D1\u05D4)\\s*:\\s*", "").replaceAll("\\s*\\[#[TK]\\d+\\]", "").trim();

        // the senders: From lines first (the latest one is the first in the text), then any address in the text
        List<String> names = new ArrayList<>();
        List<String> addrs = new ArrayList<>();
        Matcher f = FROM.matcher(text);
        while (f.find()) {
            String n = f.group(1) == null ? "" : f.group(1).trim();
            String a = f.group(2) != null ? f.group(2) : f.group(3) != null ? f.group(3) : f.group(4);
            if (a != null) {
                a = a.toLowerCase(Locale.ROOT).replaceAll("^mailto:", "");
                if (a.equals(me) || a.matches("(?i)(no-?reply|noreply|mailer-daemon|postmaster|notifications?)@.*")) continue;
                if (!addrs.contains(a)) addrs.add(a);
            }
            if (!n.isEmpty() && !n.contains("@") && !names.contains(n)) names.add(n);
        }
        Matcher m = ADDR.matcher(text);
        while (m.find()) {
            String a = m.group().toLowerCase(Locale.ROOT);
            if (a.equals(me) || a.matches("(?i)(no-?reply|noreply|mailer-daemon|postmaster|notifications?)@.*")) continue;
            if (!addrs.contains(a)) addrs.add(a);
        }

        if (!addrs.isEmpty()) h.addr = addrs.get(0);
        if (!names.isEmpty()) h.sender = names.get(0);
        // 0. learned: the client chosen before for this address / company domain
        for (String a : addrs) {
            org.json.JSONObject x = learned(c, a);
            if (x != null) { h.name = x.optString("n"); h.phone = x.optString("p"); h.how = T.t("\u05DC\u05E4\u05D9 \u05D1\u05D7\u05D9\u05E8\u05D4 \u05E7\u05D5\u05D3\u05DE\u05EA \u05DC\u05E9\u05D5\u05DC\u05D7 \u05D4\u05D6\u05D4"); return h; }
        }
        ClientStore st;
        try { st = Data.get(c); } catch (Exception e) { st = null; }
        if (st != null) {
            // 1. the exact address in a client's row
            for (String a : addrs) for (int r = 0; r < st.rows.size(); r++) {
                for (String v : st.rows.get(r)) if (v != null && v.trim().equalsIgnoreCase(a)) return fill(h, st, r, T.t("\u05DC\u05E4\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05DE\u05D9\u05D9\u05DC"));
            }
            // 2. the sender's name
            for (String n : names) {
                int r = CallPopup.findClientRow(c, n);
                if (r >= 0) return fill(h, st, r, T.t("\u05DC\u05E4\u05D9 \u05E9\u05DD \u05D4\u05E9\u05D5\u05DC\u05D7"));
            }
        }
        // 3. a phone contact with that address
        for (String a : addrs) {
            String n = contactByEmail(c, a);
            if (n.isEmpty()) continue;
            int r = st == null ? -1 : CallPopup.findClientRow(c, n);
            if (r >= 0) return fill(h, st, r, T.t("\u05DC\u05E4\u05D9 \u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"));
            h.name = n;
            try { List<String> ns = PhoneContacts.numbersForName(c, n); if (!ns.isEmpty()) h.phone = ns.get(0); } catch (Exception ignored) { Err.log(ignored); }
            h.how = T.t("\u05DC\u05E4\u05D9 \u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF");
            return h;
        }
        if (st != null) {
            // 4. the company domain (not gmail / walla \u2026) in a client's row
            for (String a : addrs) {
                String d = a.substring(a.indexOf('@') + 1);
                if (d.matches("(?i)(" + FREE + ")")) continue;
                for (int r = 0; r < st.rows.size(); r++) {
                    for (String v : st.rows.get(r)) if (v != null && v.trim().toLowerCase(Locale.ROOT).endsWith("@" + d)) return fill(h, st, r, T.t("\u05DC\u05E4\u05D9 \u05D4\u05D3\u05D5\u05DE\u05D9\u05D9\u05DF ") + d);
                }
            }
            // 5. a phone number in the text (signature)
            Matcher p = PHONE.matcher(text);
            while (p.find()) {
                int r = st.find(p.group().replaceAll("[^+0-9]", ""));
                if (r >= 0) return fill(h, st, r, T.t("\u05DC\u05E4\u05D9 \u05DE\u05E1\u05E4\u05E8 \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05D1\u05DE\u05D9\u05D9\u05DC"));
            }
            // 6. a client's full name written in the text (signature, greeting)
            String low = " " + text.toLowerCase(Locale.ROOT).replaceAll("[\\s,.;:()\"'\\-]+", " ") + " ";
            int best = -1, bl = 0;
            for (int r = 0; r < st.rows.size(); r++) {
                String n = st.name(r);
                if (n == null) continue;
                String k = n.toLowerCase(Locale.ROOT).replaceAll("[\\s,.;:()\"'\\-]+", " ").trim();
                if (k.length() < 5 || !k.contains(" ") || k.length() <= bl) continue;
                if (low.contains(" " + k + " ")) { best = r; bl = k.length(); }
            }
            if (best >= 0) return fill(h, st, best, T.t("\u05DC\u05E4\u05D9 \u05D4\u05E9\u05DD \u05E9\u05DE\u05D5\u05E4\u05D9\u05E2 \u05D1\u05DE\u05D9\u05D9\u05DC"));
        }
        // nothing in the list: the sender's name as written
        if (!names.isEmpty()) { h.name = names.get(0); h.how = T.t("\u05E9\u05DD \u05D4\u05E9\u05D5\u05DC\u05D7 (\u05DC\u05D0 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA)"); }
        return h;
    }

    private static Hit fill(Hit h, ClientStore st, int r, String how) {
        h.name = st.name(r);
        h.phone = st.firstPhone(r);
        h.how = how;
        return h;
    }

    private static String contactByEmail(Context c, String addr) {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return "";
        try (android.database.Cursor k = c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Email.DISPLAY_NAME},
                android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS + " = ? COLLATE NOCASE", new String[]{addr}, null)) {
            if (k != null && k.moveToFirst() && k.getString(0) != null) return k.getString(0).trim();
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }
}
