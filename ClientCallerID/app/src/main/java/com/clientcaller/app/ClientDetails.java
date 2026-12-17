package com.clientcaller.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The client's answer to a "please complete details" request: the details that belong in the client card
 * (ID number, address, e-mail, any column of the clients database) are written into the card.
 * An address is taken only as a written address \u2013 a shared location (where he is right now) is not an address.
 */
final class ClientDetails {
    private ClientDetails() { }

    private static final long OPEN_MS = 7L * 24 * 60 * 60 * 1000;
    static final String ID_COL = "\u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA", ADDR_COL = "\u05DB\u05EA\u05D5\u05D1\u05EA";

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("detail_req", Context.MODE_PRIVATE); }

    /** Remembers what was asked, in the order of the numbered list sent. */
    static void asked(Context c, long ticket, String phone, String name, List<String> items) {
        try {
            JSONObject o = new JSONObject().put("phone", phone == null ? "" : phone).put("name", name == null ? "" : name)
                    .put("items", new JSONArray(items)).put("done", new JSONArray()).put("at", System.currentTimeMillis());
            prefs(c).edit().putString("t" + ticket, o.toString()).apply();
        } catch (Exception ignored) { Err.log(ignored); }
    }

    // ------------------------------------------------------------------ what kind of detail

    private static final int ID = 1, ADDR = 2, MAIL = 3, PHONE = 4, OTHER = 5;

    private static int kind(String h) {
        String l = h.toLowerCase(Locale.ROOT);
        if (l.contains("\u05D6\u05D4\u05D5\u05EA") || l.contains("\u05EA.\u05D6") || l.contains("\u05EA\"\u05D6") || l.equals("\u05EA\u05D6") || l.contains("\u05D3\u05E8\u05DB\u05D5\u05DF")) return ID;
        if (l.contains("\u05DE\u05D9\u05D9\u05DC") || l.contains("mail") || l.contains("\u05D3\u05D5\u05D0")) return MAIL;
        if (l.contains("\u05DB\u05EA\u05D5\u05D1\u05EA") || l.contains("\u05DE\u05D2\u05D5\u05E8\u05D9\u05DD") || l.contains("\u05E8\u05D7\u05D5\u05D1") || l.contains("address")) return ADDR;
        if (l.contains("\u05D8\u05DC\u05E4\u05D5\u05DF") || l.contains("\u05E0\u05D9\u05D9\u05D3") || l.contains("\u05E4\u05DC\u05D0\u05E4\u05D5\u05DF") || l.contains("phone")) return PHONE;
        return OTHER;
    }

    /** The column in the clients database for an asked item, or -1 when it is not a card detail. */
    private static int column(ClientStore s, String item) {
        int c = s.headers.indexOf(item);
        if (c >= 0) return c;
        int k = kind(item);
        if (k == ID || k == ADDR) {   // asked as a general item: an existing column of that kind, or a new one
            for (int i = 0; i < s.headers.size(); i++) if (kind(s.headers.get(i)) == k && !s.headers.get(i).equals(Data.ID_COL)) return i;
            return s.ensureColumn(T.t(k == ID ? ID_COL : ADDR_COL));
        }
        return -1;
    }

    /** Israeli ID number with its check digit; 5\u20139 digits (leading zeros added). */
    static String israeliId(String v) {
        String d = v.replaceAll("[\\s\\-.]", "");
        if (!d.matches("\\d{5,9}")) return null;
        while (d.length() < 9) d = "0" + d;
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            int x = (d.charAt(i) - '0') * (i % 2 == 0 ? 1 : 2);
            sum += x > 9 ? x - 9 : x;
        }
        return sum % 10 == 0 ? d : null;
    }

    /** A shared location / map link / coordinates \u2013 where he is now, not where he lives. */
    static boolean location(String v) {
        String l = v.toLowerCase(Locale.ROOT);
        return l.contains("maps.") || l.contains("goo.gl") || l.contains("waze") || l.contains("\uD83D\uDCCD") || l.matches("(?s).*\\blocation\\b.*")
                || l.contains("\u05E9\u05D9\u05EA\u05D5\u05E3 \u05DE\u05D9\u05E7\u05D5\u05DD") || l.contains("\u05DE\u05D9\u05E7\u05D5\u05DD \u05E0\u05D5\u05DB\u05D7\u05D9") || l.contains("\u05DE\u05D9\u05E7\u05D5\u05DD \u05D7\u05D9") || l.trim().equals("\u05DE\u05D9\u05E7\u05D5\u05DD") || l.matches(".*-?\\d{1,2}\\.\\d{3,}\\s*,\\s*-?\\d{1,3}\\.\\d{3,}.*");
    }

    /** The value checked for its kind, or null (with why in err[0]). */
    private static String check(int k, String v, String[] err) {
        v = v.trim().replaceAll("^[\"'\u05F4]+|[\"'\u05F4.]+$", "").trim();
        if (v.isEmpty()) return null;
        switch (k) {
            case ID: {
                String id = israeliId(v);
                if (id == null) err[0] = T.t("\u05EA\"\u05D6 \u05DC\u05D0 \u05EA\u05E7\u05D9\u05E0\u05D4: ") + v;
                return id;
            }
            case ADDR:
                if (location(v)) { err[0] = T.t("\u05E0\u05E9\u05DC\u05D7 \u05DE\u05D9\u05E7\u05D5\u05DD \u05D5\u05DC\u05D0 \u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D2\u05D5\u05E8\u05D9\u05DD \u2013 \u05E0\u05E8\u05E9\u05DD \u05DB\u05DE\u05D9\u05E7\u05D5\u05DD \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4, \u05DC\u05D0 \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1"); return null; }
                if (!v.matches(".*[\\p{L}].*") || v.length() < 4) { err[0] = T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DC\u05D0 \u05D1\u05E8\u05D5\u05E8\u05D4: ") + v; return null; }
                return v;
            case MAIL: {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+").matcher(v);
                return m.find() ? m.group() : null;
            }
            case PHONE: {
                String d = v.replaceAll("[^0-9+]", "");
                return d.replace("+", "").length() >= 9 ? v : null;
            }
            default:
                return v.length() <= 120 ? v : null;
        }
    }

    // ------------------------------------------------------------------ the answer

    /** Called with each WhatsApp answer linked to a ticket. Writes the card details it finds; returns a line for the ticket, or null. */
    static String onReply(Context c, String target, String text) {
        if (target == null || !target.startsWith("t:") || text == null) return null;
        String raw = prefs(c).getString("t" + target.substring(2), null);
        if (raw == null) return null;
        try {
            JSONObject o = new JSONObject(raw);
            if (System.currentTimeMillis() - o.optLong("at") > OPEN_MS) { prefs(c).edit().remove("t" + target.substring(2)).apply(); return null; }
            JSONArray ia = o.optJSONArray("items"), da = o.optJSONArray("done");
            List<String> items = new ArrayList<>(), done = new ArrayList<>();
            for (int i = 0; ia != null && i < ia.length(); i++) items.add(ia.optString(i));
            for (int i = 0; da != null && i < da.length(); i++) done.add(da.optString(i));

            ClientStore s = Data.get(c);
            int row = -1;
            String phone = o.optString("phone");
            if (!phone.isEmpty()) row = s.find(phone);
            if (row < 0 && !o.optString("name").isEmpty())
                for (int r = 0; r < s.rows.size(); r++) if (s.name(r).equalsIgnoreCase(o.optString("name"))) { row = r; break; }

            // a shared location = where he is now, for a meeting / a visit: into the ticket, never into the card
            if (location(text)) {
                java.util.regex.Matcher u = java.util.regex.Pattern.compile("https?://\\S+").matcher(text);
                java.util.regex.Matcher g = java.util.regex.Pattern.compile("(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})").matcher(text);
                String where = u.find() ? u.group() : g.find() ? "https://maps.google.com/?q=" + g.group(1) + "," + g.group(2) : "";
                note(c, target, null, "\uD83D\uDCCD " + T.t("\u05DE\u05D9\u05E7\u05D5\u05DD \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4 / \u05DC\u05D4\u05D2\u05E2\u05D4 (\u05D6\u05DE\u05E0\u05D9 \u2013 \u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8 \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7)")
                        + (where.isEmpty() ? T.t(": \u05E0\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 \u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05E6'\u05D0\u05D8 \u05DC\u05E0\u05D9\u05D5\u05D5\u05D8") : ": " + where));
                if (!text.trim().contains("\n")) return null;
            }

            // which asked items are card details
            List<String> card = new ArrayList<>();
            for (String it : items) if (!done.contains(it) && (s.headers.contains(it) || kind(it) == ID || kind(it) == ADDR)) card.add(it);
            if (card.isEmpty()) return null;

            // match lines to items: "2. \u2026" by number, "\u05DB\u05EA\u05D5\u05D1\u05EA: \u2026" by label, the same number of lines \u2013 by order, an ID by its form
            String[] lines = text.trim().split("\\s*\\n+\\s*");
            java.util.LinkedHashMap<String, String> got = new java.util.LinkedHashMap<>();
            List<String> loose = new ArrayList<>();
            for (String ln : lines) {
                String l = ln.trim();
                if (l.isEmpty()) continue;
                java.util.regex.Matcher num = java.util.regex.Pattern.compile("^(\\d{1,2})\\s*[.)\\-:\u2013]\\s*(.+)$").matcher(l);
                if (num.find() && !l.replaceAll("[\\s\\-]", "").matches("\\d{5,}")) {
                    int n = Integer.parseInt(num.group(1));
                    if (n >= 1 && n <= items.size()) { got.put(items.get(n - 1), num.group(2)); continue; }
                }
                java.util.regex.Matcher lab = java.util.regex.Pattern.compile("^([^:]{2,30}?)\\s*[:]\\s*(.+)$").matcher(l);
                if (lab.find()) {
                    String label = lab.group(1).trim();
                    String it = byLabel(card, label);
                    if (it != null) { got.put(it, lab.group(2)); continue; }
                }
                loose.add(l);
            }
            if (!loose.isEmpty()) {
                List<String> open = new ArrayList<>();
                for (String it : items) if (!done.contains(it) && !got.containsKey(it)) open.add(it);
                if (loose.size() == open.size() && got.isEmpty()) for (int i = 0; i < open.size(); i++) got.put(open.get(i), loose.get(i));
                else for (String l : loose) {   // by their form: an ID number, an e-mail
                    for (String it : card) {
                        if (got.containsKey(it)) continue;
                        int k = kind(it);
                        if (k == ID && israeliId(l) != null) { got.put(it, l); break; }
                        if (k == MAIL && l.contains("@")) { got.put(it, l); break; }
                    }
                }
            }

            if (row < 0) {
                boolean any = false;
                for (String it : got.keySet()) if (card.contains(it)) any = true;
                return any ? note(c, target, null, T.t("\uD83D\uDDC2\uFE0F \u05D4\u05DC\u05E7\u05D5\u05D7 \u05E9\u05DC\u05D7 \u05E4\u05E8\u05D8\u05D9\u05DD, \u05D0\u05D1\u05DC \u05D4\u05D5\u05D0 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05DE\u05D0\u05D2\u05E8 \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u2013 \u05D4\u05E4\u05E8\u05D8\u05D9\u05DD \u05D1\u05D4\u05E2\u05E8\u05D4 \u05D4\u05E7\u05D5\u05D3\u05DE\u05EA")) : null;
            }
            StringBuilder ok = new StringBuilder(), bad = new StringBuilder();
            boolean changed = false;
            for (java.util.Map.Entry<String, String> e : got.entrySet()) {
                String it = e.getKey();
                if (!card.contains(it)) continue;
                int col = column(s, it);
                if (col < 0) continue;
                String[] err = {null};
                String v = check(kind(s.headers.get(col)) == OTHER ? kind(it) : kind(s.headers.get(col)), e.getValue(), err);
                if (v == null) { if (err[0] != null) bad.append(bad.length() > 0 ? " \u00B7 " : "").append(err[0]); continue; }
                while (s.rows.get(row).size() <= col) s.rows.get(row).add("");
                String old = s.rows.get(row).get(col).trim();
                if (old.equals(v)) { done.add(it); continue; }
                s.setCell(row, col, v);
                changed = true;
                done.add(it);
                ok.append(ok.length() > 0 ? " \u00B7 " : "").append(s.headers.get(col)).append(": ").append(v)
                        .append(old.isEmpty() ? "" : " (" + T.t("\u05D4\u05D9\u05D4: ") + old + ")");
            }
            if (changed) {
                Data.recordEdit(c, Data.identity(s, row));
                Data.saveEdits(c);
            }
            o.put("done", new JSONArray(done));
            boolean all = true;
            for (String it : card) if (!done.contains(it)) all = false;
            if (all) prefs(c).edit().remove("t" + target.substring(2)).apply(); else prefs(c).edit().putString("t" + target.substring(2), o.toString()).apply();
            String line = (ok.length() > 0 ? "\uD83D\uDDC2\uFE0F " + T.t("\u05E2\u05D5\u05D3\u05DB\u05DF \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7: ") + ok : "")
                    + (bad.length() > 0 ? (ok.length() > 0 ? "\n" : "") + "\u26A0\uFE0F " + bad : "");
            return line.isEmpty() ? null : note(c, target, row, line);
        } catch (Exception e) {
            return null;
        }
    }

    private static String byLabel(List<String> card, String label) {
        String l = label.replaceAll("[\"'\u05F4\u05F3.]", "").toLowerCase(Locale.ROOT);
        for (String it : card) {
            String i = it.replaceAll("[\"'\u05F4\u05F3.]", "").toLowerCase(Locale.ROOT);
            if (i.contains(l) || l.contains(i)) return it;
        }
        int k = kind(label);
        if (k != OTHER) for (String it : card) if (kind(it) == k) return it;
        return null;
    }

    private static String note(Context c, String target, Integer row, String line) {
        Ask.log(c, target, line);
        return line;
    }
}
