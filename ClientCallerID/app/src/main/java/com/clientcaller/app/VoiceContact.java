package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A voice task like "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05D9\u05D5\u05E1\u05D9 \u05DB\u05D4\u05DF \u05DE\u05D7\u05E8 \u05D1\u05E2\u05E9\u05E8": finds the person in the client list (Excel)
 * and in the phone's contacts, and fills the task's contact (name, phone, e-mail).
 */
final class VoiceContact {
    private VoiceContact() { }

    /** Words that mean "contact someone"; the name comes right after them. */
    private static final String[] VERBS = {
            "\u05DC\u05D4\u05D7\u05D6\u05D9\u05E8 \u05E9\u05D9\u05D7\u05D4", "\u05DC\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC", "\u05DC\u05D7\u05D6\u05D5\u05E8 \u05DC", "\u05DC\u05D3\u05D1\u05E8 \u05E2\u05DD", "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D4\u05D5\u05D3\u05E2\u05D4", "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D5\u05D5\u05D8\u05E1\u05D0\u05E4", "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05DE\u05D9\u05D9\u05DC",
            "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05DE\u05E1\u05E8\u05D5\u05DF", "\u05DC\u05E9\u05DC\u05D5\u05D7", "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8", "\u05EA\u05EA\u05E7\u05E9\u05E8", "\u05D4\u05EA\u05E7\u05E9\u05E8", "\u05DC\u05D7\u05D9\u05D9\u05D2", "\u05D7\u05D9\u05D9\u05D2", "\u05DC\u05E6\u05DC\u05E6\u05DC", "\u05DC\u05DB\u05EA\u05D5\u05D1", "\u05DC\u05EA\u05D0\u05DD \u05E2\u05DD", "\u05DC\u05D3\u05D1\u05E8", "\u05DC\u05D1\u05D3\u05D5\u05E7 \u05E2\u05DD",
            "call back", "call", "phone", "ring", "text", "email", "e-mail", "message", "talk to", "speak to", "contact",
            "\u043F\u0435\u0440\u0435\u0437\u0432\u043E\u043D\u0438\u0442\u044C", "\u043F\u043E\u0437\u0432\u043E\u043D\u0438\u0442\u044C", "\u043F\u043E\u0437\u0432\u043E\u043D\u0438", "\u043D\u0430\u0431\u0440\u0430\u0442\u044C", "\u043D\u0430\u043F\u0438\u0441\u0430\u0442\u044C", "\u0441\u0432\u044F\u0437\u0430\u0442\u044C\u0441\u044F \u0441"};
    /** Small words between the verb and the name. */
    private static final String[] SKIP = {"\u05D1\u05D7\u05D6\u05E8\u05D4", "\u05E9\u05D5\u05D1", "\u05DE\u05D7\u05D3\u05E9", "\u05D0\u05DC", "\u05E2\u05DD", "\u05D0\u05EA", "\u05DC", "\u05DC-", "to", "with", "back", "again", "the", "\u043C\u043D\u0435", "\u0441", "\u043A"};

    static final class Hit {
        String name = "", phone = "", email = "";
        boolean exact;
    }

    /** The words after a "call / talk to / send to" verb, or null if the text has no such verb. */
    static String[] nameWords(String text) {
        String low = " " + norm(text) + " ";
        int at = -1, len = 0;
        for (String v : VERBS) {
            int i = low.indexOf(" " + v + " ");
            if (i >= 0 && (at < 0 || i < at || (i == at && v.length() > len))) { at = i; len = v.length(); }
        }
        if (at < 0) {
            // A verb glued to the name: "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05D3\u05E0\u05D9" is split already; "\u05DC\u05D7\u05D6\u05D5\u05E8 \u05DC\u05D3\u05E0\u05D9" -> "\u05DC\u05D7\u05D6\u05D5\u05E8 \u05DC" + "\u05D3\u05E0\u05D9"
            for (String v : VERBS) {
                if (!v.endsWith(" \u05DC")) continue;
                int i = low.indexOf(" " + v);
                if (i >= 0) { at = i; len = v.length(); break; }
            }
            if (at < 0) return null;
        }
        String after = low.substring(at + 1 + len).trim();
        List<String> w = new ArrayList<>();
        for (String x : after.split("\\s+")) {
            if (x.isEmpty()) continue;
            if (w.isEmpty() && isSkip(x)) continue;
            w.add(x);
            if (w.size() == 3) break;
        }
        return w.isEmpty() ? null : w.toArray(new String[0]);
    }

    private static boolean isSkip(String x) {
        for (String s : SKIP) if (s.equals(x)) return true;
        return false;
    }

    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[\"'\u05F3\u05F4.,:;!?()\\-]", " ").replaceAll("\\s+", " ").trim();
    }

    /** People matching the words (best matches first, at most 8). */
    static List<Hit> find(Context c, String[] words) {
        Map<String, Hit> people = new LinkedHashMap<>();
        ClientStore st = Data.get(c);
        for (int r = 0; r < st.rows.size(); r++) {
            String n = st.name(r);
            if (n == null || n.trim().isEmpty() || people.containsKey(n.trim())) continue;
            Hit h = new Hit();
            h.name = n.trim();
            h.phone = st.firstPhone(r);
            h.email = TasksActivity.emailOf(st, r);
            people.put(h.name, h);
        }
        for (String[] cp : Loans.phoneContacts(c)) {
            if (people.containsKey(cp[0])) continue;
            Hit h = new Hit();
            h.name = cp[0];
            h.phone = cp[1];
            people.put(h.name, h);
        }
        // Try the longest phrase first (first + last name), then shorter; also without a Hebrew "\u05DC" glued to the name.
        for (int k = Math.min(3, words.length); k >= 1; k--) {
            List<String[]> variants = new ArrayList<>();
            String[] base = java.util.Arrays.copyOf(words, k);
            variants.add(base);
            if (base[0].length() > 2 && (base[0].startsWith("\u05DC") || base[0].startsWith("\u05E9"))) {
                String[] v = base.clone();
                v[0] = v[0].substring(1);
                variants.add(v);
            }
            List<Hit> exact = new ArrayList<>(), partial = new ArrayList<>();
            for (Hit h : people.values()) {
                String nn = norm(h.name);
                String[] nw = nn.split(" ");
                for (String[] v : variants) {
                    if (nn.equals(String.join(" ", v))) { h.exact = true; if (!exact.contains(h)) exact.add(h); break; }
                    if (allMatch(v, nw)) { if (!partial.contains(h)) partial.add(h); break; }
                }
            }
            if (!exact.isEmpty() || !partial.isEmpty()) {
                List<Hit> out = new ArrayList<>(exact);
                for (Hit h : partial) if (!out.contains(h)) out.add(h);
                return out.size() > 8 ? out.subList(0, 8) : out;
            }
        }
        return new ArrayList<>();
    }

    /** Every spoken word is a name word, or the start of one (at least 2 letters). */
    private static boolean allMatch(String[] spoken, String[] nameWords) {
        for (String s : spoken) {
            boolean ok = false;
            for (String n : nameWords) {
                if (n.equals(s) || (s.length() >= 2 && n.startsWith(s))) { ok = true; break; }
            }
            if (!ok) return false;
        }
        return true;
    }

    /**
     * Fills the task's contact from the spoken text, asking which one when several match,
     * then runs {@code then}. Without a "call ..." phrase it just runs {@code then}.
     */
    static void apply(final Activity a, String spoken, final Tasks.Task t, final Runnable then) {
        String[] w = nameWords(spoken);
        if (w == null) { then.run(); return; }
        final List<Hit> hits = find(a, w);
        if (hits.isEmpty()) {
            android.widget.Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05D1\u05E9\u05DD ") + String.join(" ", w), android.widget.Toast.LENGTH_LONG).show();
            then.run();
            return;
        }
        if (hits.size() == 1 || (hits.get(0).exact && (hits.size() == 1 || !hits.get(1).exact))) {
            fill(a, t, hits.get(0));
            then.run();
            return;
        }
        String[] items = new String[hits.size() + 1];
        for (int i = 0; i < hits.size(); i++) {
            Hit h = hits.get(i);
            items[i] = h.name + (h.phone.isEmpty() ? "" : "  \u2022  " + h.phone);
        }
        items[hits.size()] = T.t("\u2716 \u05D0\u05E3 \u05D0\u05D7\u05D3 \u05DE\u05D4\u05DD");
        new AlertDialog.Builder(a)
                .setTitle(T.t("\u05DC\u05DE\u05D9 \u05D4\u05DB\u05D5\u05D5\u05E0\u05D4?"))
                .setItems(items, (d, which) -> {
                    if (which < hits.size()) fill(a, t, hits.get(which));
                    then.run();
                })
                .setOnCancelListener(d -> then.run())
                .show();
    }

    private static void fill(Context c, Tasks.Task t, Hit h) {
        t.client = h.name;
        if (!h.phone.isEmpty()) t.phone = h.phone;
        String mail = h.email;
        if (mail.isEmpty()) mail = phoneEmail(c, h.name);
        if (!mail.isEmpty()) t.email = mail;
    }

    private static String phoneEmail(Context c, String name) {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return "";
        try (android.database.Cursor k = c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS},
                android.provider.ContactsContract.CommonDataKinds.Email.DISPLAY_NAME + "=?", new String[]{name}, null)) {
            if (k != null && k.moveToFirst() && k.getString(0) != null) return k.getString(0).trim();
        } catch (Exception ignored) { }
        return "";
    }
}
