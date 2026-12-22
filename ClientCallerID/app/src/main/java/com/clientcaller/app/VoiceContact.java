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
        /** From the client list (Excel); false = the phone's contacts. */
        boolean client;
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
            h.phone = st.mobilePhone(r);
            if (h.phone == null) h.phone = "";
            h.email = TasksActivity.emailOf(st, r);
            if (h.email == null) h.email = "";
            h.client = true;
            people.put(h.name, h);
        }
        for (String[] cp : Loans.phoneContacts(c)) {
            if (people.containsKey(cp[0])) continue;
            Hit h = new Hit();
            h.name = cp[0];
            h.phone = cp[1] == null ? "" : cp[1];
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

    /** Words said before the client's name that are not part of it. */
    private static final String[] LEAD_SKIP = {"\u05DC\u05E7\u05D5\u05D7", "\u05D4\u05DC\u05E7\u05D5\u05D7", "\u05D0\u05E6\u05DC", "\u05E9\u05DC", "\u05E2\u05D1\u05D5\u05E8", "\u05D1\u05E9\u05D1\u05D9\u05DC", "\u05DC",
            "client", "customer", "for", "at", "\u043A\u043B\u0438\u0435\u043D\u0442", "\u0434\u043B\u044F", "\u0443"};

    /** The client named at the start of the text: who matches, and the text after the name. */
    static final class Lead {
        List<Hit> hits = new ArrayList<>();
        String rest = "";
        /** One clear match (a single one, or the only exact full name). */
        Hit sure() {
            if (hits.size() == 1) return hits.get(0);
            // a client card wins over the phone's contacts: the only client among the matches
            Hit card = null;
            int cards = 0;
            for (Hit h : hits) if (h.client) { cards++; card = h; }
            if (cards == 1) return card;
            if (hits.size() > 1 && hits.get(0).exact && !hits.get(1).exact) return hits.get(0);
            return null;
        }
    }

    /**
     * The name said first ("\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05D4\u05DE\u05D3\u05E4\u05E1\u05EA \u05DC\u05D0 \u05DE\u05D3\u05E4\u05D9\u05E1\u05D4", "\u05D3\u05E0\u05D9 \u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05D8\u05D5\u05E0\u05E8"), looked up in the client list (Excel)
     * and the phone's contacts. Whole words only, longest first (3, 2, then 1 word); empty when nothing matches.
     */
    static Lead leading(Context c, String text) {
        Lead out = new Lead();
        if (text == null) return out;
        String[] raw = text.trim().split("\\s+");
        int from = 0;
        while (from < raw.length && isLeadSkip(norm(raw[from]))) from++;
        if (from >= raw.length) return out;
        Map<String, Hit> people = people(c);
        for (int k = Math.min(3, raw.length - from); k >= 1; k--) {
            String[] said = new String[k];
            boolean ok = true;
            for (int i = 0; i < k; i++) {
                said[i] = norm(raw[from + i]);
                if (said[i].isEmpty() || said[i].contains(" ")) ok = false;
            }
            if (!ok) continue;
            if (k == 1 && said[0].length() < 2) continue;
            List<String[]> variants = new ArrayList<>();
            variants.add(said);
            if (said[0].length() > 2 && said[0].startsWith("\u05DC")) {   // "\u05DC\u05D3\u05E0\u05D9" -> "\u05D3\u05E0\u05D9"
                String[] v = said.clone();
                v[0] = v[0].substring(1);
                variants.add(v);
            }
            List<Hit> exact = new ArrayList<>(), partial = new ArrayList<>();
            for (Hit h : people.values()) {
                String nn = norm(h.name);
                if (nn.isEmpty()) continue;
                String[] nw = nn.split(" ");
                for (String[] v : variants) {
                    if (nn.equals(String.join(" ", v))) { h.exact = true; if (!exact.contains(h)) exact.add(h); break; }
                    if (wholeWords(v, nw)) { if (!partial.contains(h)) partial.add(h); break; }
                }
            }
            if (exact.isEmpty() && partial.isEmpty()) continue;
            for (Hit h : exact) out.hits.add(h);
            for (Hit h : partial) if (!out.hits.contains(h)) out.hits.add(h);
            if (out.hits.size() > 8) out.hits = new ArrayList<>(out.hits.subList(0, 8));
            StringBuilder r = new StringBuilder();
            for (int i = from + k; i < raw.length; i++) r.append(r.length() == 0 ? "" : " ").append(raw[i]);
            out.rest = r.toString().replaceAll("^[\\s,\\-\u2013:]+", "").trim();
            return out;
        }
        return out;
    }

    /** Letters glued to the front of a name: "\u05DC\u05DE\u05D9\u05E0\u05D9\u05DE\u05E8\u05E7\u05D8", "\u05D1\u05DE\u05D9\u05E0\u05D9\u05DE\u05E8\u05E7\u05D8", "\u05D4\u05DE\u05D9\u05E0\u05D9\u05DE\u05E8\u05E7\u05D8". */
    private static final String[] GLUED = {"", "\u05DC", "\u05D1", "\u05DE", "\u05E9", "\u05D5", "\u05D4", "\u05DC\u05D4", "\u05D1\u05D4", "\u05DE\u05D4", "\u05E9\u05DC"};

    private static boolean glued(String said, String nameWord) {
        for (String g : GLUED) if (said.equals(g + nameWord)) return true;
        return false;
    }

    /**
     * A word as it sounds: the vowel letters (\u05D0 \u05D4 \u05D5 \u05D9) do not count, so a dictated spelling still meets the saved one
     * ("\u05D0\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF" = "\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF"). Short skeletons (under 2 letters) are not compared - they would meet too much.
     */
    static String sound(String w) { return w == null ? "" : w.replaceAll("[\u05D0\u05D4\u05D5\u05D9]", ""); }

    /** The said word is this name word as it sounds, also with a particle glued in front ("\u05DE\u05D0\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF" = \u05DE + "\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF"). */
    static boolean soundsLike(String said, String nameWord) {
        String n = sound(nameWord);
        if (said == null || n.length() < 2) return false;
        for (String g : GLUED) if (said.length() > g.length() && said.startsWith(g) && sound(said.substring(g.length())).equals(n)) return true;
        return false;
    }

    /** Several people answer the first name: those whose other name word is the next said word as it sounds (else all of them). */
    static List<Hit> narrow(List<Hit> hits, String[] said) {
        if (hits.size() < 2 || said == null || said.length < 2) return hits;
        List<Hit> near = new ArrayList<>();
        for (Hit h : hits) {
            boolean ok = false;
            for (String nw : norm(h.name).split(" ")) if (soundsLike(said[1], nw)) { ok = true; break; }
            if (ok) near.add(h);
        }
        return near.isEmpty() ? hits : near;
    }

    /** The text has a "call / talk to / send to" phrase with a name after it. */
    static boolean hasVerb(String text) { return nameWords(text) != null; }

    /**
     * A reminder like "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05E6\u05D7\u05D9 \u05DE\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF": the person after the verb, from the client list and the phone's contacts -
     * a first name alone is enough here (the verb says a person follows). The text is kept as is (rest = text).
     */
    static Lead afterVerb(Context c, String text) {
        Lead out = new Lead();
        out.rest = text == null ? "" : text.trim();
        String[] w = nameWords(text);
        if (w == null) return out;
        out.hits.addAll(narrow(find(c, w), w));
        return out;
    }

    /**
     * A client from the list (Excel) named anywhere in the text ("\u05DC\u05D4\u05EA\u05E7\u05D9\u05DF \u05DC\u05DE\u05D9\u05E0\u05D9\u05DE\u05E8\u05E7\u05D8 \u05D8\u05E8\u05DE\u05D9\u05E0\u05DC \u05E1\u05E8\u05D1\u05E8"), also with
     * \u05DC/\u05D1/\u05DE/\u05E9/\u05D5/\u05D4 glued to it: the full name first (longest wins), else a word (4+ letters) that is in exactly one
     * client's name. Phone contacts count only with a full name of 2+ words. The text is kept as is (rest = text).
     */
    static Lead anywhere(Context c, String text) {
        Lead out = new Lead();
        if (text == null) return out;
        String[] tok = norm(text).split(" ");
        out.rest = text.trim();
        Map<String, Hit> people = people(c);
        ClientStore st = Data.get(c);
        java.util.Set<String> excel = new java.util.HashSet<>();
        for (int r = 0; r < st.rows.size(); r++) { String n = st.name(r); if (n != null && !n.trim().isEmpty()) excel.add(n.trim()); }
        int bestLen = 0;
        List<Hit> best = new ArrayList<>();
        for (Hit h : people.values()) {
            String nn = norm(h.name);
            if (nn.isEmpty()) continue;
            String[] nw = nn.split(" ");
            boolean isClient = excel.contains(h.name);
            if (!isClient && nw.length < 2) continue;
            if (nw.length == 1 && nw[0].length() < 3) continue;
            boolean found = false;
            for (int i = 0; i + nw.length <= tok.length && !found; i++) {
                if (!glued(tok[i], nw[0])) continue;
                boolean all = true;
                for (int k = 1; k < nw.length; k++) if (!tok[i + k].equals(nw[k])) { all = false; break; }
                found = all;
            }
            // dictation split one word in two: "\u05DE\u05D9\u05E0\u05D9 \u05DE\u05E8\u05E7\u05D8" = "\u05DE\u05D9\u05E0\u05D9\u05DE\u05E8\u05E7\u05D8"
            if (!found && isClient && nw.length == 1 && nw[0].length() >= 5)
                for (int i = 0; i + 1 < tok.length && !found; i++) found = glued(tok[i] + tok[i + 1], nw[0]);
            if (!found) continue;
            int len = nn.length() + (isClient ? 1000 : 0);   // the client list before phone contacts, then the longer name
            if (len > bestLen) { bestLen = len; best.clear(); }
            if (len == bestLen) best.add(h);
        }
        if (!best.isEmpty()) {
            for (Hit h : best) h.exact = best.size() == 1;
            out.hits.addAll(best.size() > 8 ? best.subList(0, 8) : best);
            return out;
        }
        // one distinctive word of a client's name ("\u05DC\u05DE\u05D9\u05E0\u05D9\u05DE\u05E8\u05E7\u05D8" -> "\u05DE\u05D9\u05E0\u05D9\u05DE\u05E8\u05E7\u05D8 \u05DE\u05E6\u05E8")
        java.util.LinkedHashSet<Hit> one = new java.util.LinkedHashSet<>();
        for (String t : tok) {
            if (t.length() < 4) continue;
            List<Hit> has = new ArrayList<>();
            for (Hit h : people.values()) {
                if (!excel.contains(h.name)) continue;
                for (String w : norm(h.name).split(" ")) if (w.length() >= 4 && glued(t, w)) { has.add(h); break; }
            }
            if (has.size() == 1) one.add(has.get(0));
        }
        for (Hit h : one) h.exact = one.size() == 1;
        out.hits.addAll(one);
        return out;
    }

    private static boolean isLeadSkip(String x) {
        for (String s : LEAD_SKIP) if (s.equals(x)) return true;
        return false;
    }

    /** Every spoken word is one of the name's words (whole words, any order). */
    private static boolean wholeWords(String[] spoken, String[] nameWords) {
        for (String s : spoken) {
            boolean ok = false;
            for (String n : nameWords) if (n.equals(s)) { ok = true; break; }
            if (!ok) return false;
        }
        return true;
    }

    /** Clients (Excel) and phone contacts by name; the client list wins on the same name. */
    static Map<String, Hit> people(Context c) {
        Map<String, Hit> people = new LinkedHashMap<>();
        ClientStore st = Data.get(c);
        for (int r = 0; r < st.rows.size(); r++) {
            String n = st.name(r);
            if (n == null || n.trim().isEmpty() || people.containsKey(n.trim())) continue;
            Hit h = new Hit();
            h.name = n.trim();
            h.phone = st.mobilePhone(r);
            if (h.phone == null) h.phone = "";
            h.email = TasksActivity.emailOf(st, r);
            if (h.email == null) h.email = "";
            h.client = true;
            people.put(h.name, h);
        }
        for (String[] cp : Loans.phoneContacts(c)) {
            if (cp == null || cp.length < 2 || cp[0] == null || people.containsKey(cp[0])) continue;
            Hit h = new Hit();
            h.name = cp[0];
            h.phone = cp[1] == null ? "" : cp[1];
            people.put(h.name, h);
        }
        return people;
    }

    /** The default client (Manage \u2192 voice default client, "\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF"), with its phone and e-mail from the client list. */
    static Hit defaultHit(Context c) {
        Hit h = new Hit();
        h.name = VoiceActivity.defaultClient(c);
        try {
            ClientStore st = Data.get(c);
            int r = CallPopup.findClientRow(c, h.name);
            if (r >= 0 && r < st.rows.size()) {
                h.name = st.name(r).trim();
                String ph = st.mobilePhone(r);
                h.phone = ph == null ? "" : ph;
                String em = TasksActivity.emailOf(st, r);
                h.email = em == null ? "" : em;
            }
        } catch (Exception ignored) { Err.log(ignored); }
        if (h.phone.isEmpty()) {
            for (Hit p : people(c).values()) if (norm(p.name).equals(norm(h.name))) { h.phone = p.phone; break; }
        }
        return h;
    }

    /** Several people match: asks which one ("none of them" -> null). */
    static void choose(Activity a, List<Hit> hits, java.util.function.Consumer<Hit> then) {
        String[] items = new String[hits.size() + 1];
        for (int i = 0; i < hits.size(); i++) {
            Hit h = hits.get(i);
            items[i] = h.name + (h.phone.isEmpty() ? "" : "  \u2022  " + h.phone);
        }
        items[hits.size()] = T.t("\u2716 \u05D0\u05E3 \u05D0\u05D7\u05D3 \u05DE\u05D4\u05DD");
        final boolean[] done = {false};
        new AlertDialog.Builder(a)
                .setTitle(T.t("\u05DC\u05DE\u05D9 \u05D4\u05DB\u05D5\u05D5\u05E0\u05D4?"))
                .setItems(items, (d, which) -> {
                    if (done[0]) return;
                    done[0] = true;
                    then.accept(which < hits.size() ? hits.get(which) : null);
                })
                .setOnCancelListener(d -> { if (!done[0]) { done[0] = true; then.accept(null); } })
                .show();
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
     * Fills the task's contact from the text: first the name said at the start ("\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05D8\u05D5\u05E0\u05E8" ->
     * client \u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF, title "\u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05D8\u05D5\u05E0\u05E8"), then a "call ..." phrase; asks which one when several match.
     * With {@code useDefault} (voice) a task with no client found gets the default client. Then runs {@code then}.
     */
    static void apply(final Activity a, String spoken, final Tasks.Task t, final boolean useDefault, final Runnable then) {
        final Runnable fallback = () -> {
            if (useDefault && t.client.isEmpty()) {
                fill(a, t, defaultHit(a));
                android.widget.Toast.makeText(a, "\uD83D\uDC64 " + t.client + " " + T.t("(\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC)"), android.widget.Toast.LENGTH_SHORT).show();
            }
            then.run();
        };
        final Lead lead = leading(a, spoken);
        if (!lead.hits.isEmpty()) {
            final Runnable named = () -> {
                if (!lead.rest.isEmpty() && t.title != null && t.title.trim().equals(spoken == null ? "" : spoken.trim())) t.title = cap(lead.rest);
                then.run();
            };
            Hit one = lead.sure();
            if (one != null) { fill(a, t, one); named.run(); return; }
            choose(a, lead.hits, h -> {
                if (h != null) { fill(a, t, h); named.run(); }
                else verb(a, spoken, t, fallback);
            });
            return;
        }
        verb(a, spoken, t, fallback);
    }

    static void apply(final Activity a, String spoken, final Tasks.Task t, final Runnable then) {
        apply(a, spoken, t, false, then);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    /** A client named in the middle of the text ("\u05DC\u05D4\u05EA\u05E7\u05D9\u05DF \u05DC\u05DE\u05D9\u05E0\u05D9\u05DE\u05E8\u05E7\u05D8 \u05D8\u05E8\u05DE\u05D9\u05E0\u05DC \u05E1\u05E8\u05D1\u05E8"). */
    private static void inText(final Activity a, String spoken, final Tasks.Task t, final Runnable then) {
        Lead l = anywhere(a, spoken);
        Hit one = l.sure();
        if (one != null) { fill(a, t, one); then.run(); return; }
        if (l.hits.isEmpty()) { then.run(); return; }
        choose(a, l.hits, h -> {
            if (h != null) fill(a, t, h);
            then.run();
        });
    }

    /** "Call Yossi ..." -> the person after the verb. */
    private static void verb(final Activity a, final String spoken, final Tasks.Task t, final Runnable then) {
        String[] w = nameWords(spoken);
        if (w == null) { inText(a, spoken, t, then); return; }
        final List<Hit> hits = find(a, w);
        if (hits.isEmpty()) {
            android.widget.Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8 \u05D1\u05E9\u05DD ") + String.join(" ", w), android.widget.Toast.LENGTH_LONG).show();
            inText(a, spoken, t, then);
            return;
        }
        if (hits.size() == 1 || (hits.get(0).exact && (hits.size() == 1 || !hits.get(1).exact))) {
            fill(a, t, hits.get(0));
            then.run();
            return;
        }
        choose(a, hits, h -> {
            if (h != null) fill(a, t, h);
            then.run();
        });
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
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }
}
