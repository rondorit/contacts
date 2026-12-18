package com.clientcaller.app;

import android.content.Context;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads a ticket's subject + description and suggests: category, urgency, outsourcing provider.
 * Sources: built-in words for the default categories, the category / provider names themselves,
 * and what the user saved before (learned word \u2192 category / provider).
 */
final class Classify {
    private Classify() { }

    static final class Guess {
        String category;   // null = no match
        String priority;   // "Urgent" / "Low" / null
        String newCategory; // a known kind of ticket with no category in the list yet (e.g. "\u05DB\u05E1\u05E4\u05D9\u05DD")
        String provider;   // null = none
    }

    private static final String K_CAT = "cls_cat", K_PROV = "cls_prov";

    /** Built-in words for the default categories (he / en / ru). */
    private static final String[][] WORDS = {
            {"\u05D7\u05D5\u05DE\u05E8\u05D4", "~\u05DE\u05D7\u05E9\u05D1", "~\u05DE\u05D7\u05E9\u05D1\u05D9\u05DD", "\u05DE\u05E1\u05DA", "\u05DE\u05E1\u05DB\u05D9\u05DD", "\u05DE\u05E7\u05DC\u05D3\u05EA", "\u05E2\u05DB\u05D1\u05E8", "\u05D3\u05D9\u05E1\u05E7", "\u05D6\u05D9\u05DB\u05E8\u05D5\u05DF", "\u05DC\u05D0 \u05E0\u05D3\u05DC\u05E7", "\u05E0\u05D3\u05DC\u05E7", "\u05DE\u05D0\u05D5\u05D5\u05E8\u05E8", "\u05E1\u05D5\u05DC\u05DC\u05D4", "\u05DE\u05D8\u05E2\u05DF", "\u05DC\u05E4\u05D8\u05D5\u05E4", "~\u05E0\u05D9\u05D9\u05D3",
                    "laptop", "hardware", "monitor", "keyboard", "mouse", "\u043A\u043E\u043C\u043F\u044C\u044E\u0442\u0435\u0440", "\u043C\u043E\u043D\u0438\u0442\u043E\u0440", "\u043A\u043B\u0430\u0432\u0438\u0430\u0442\u0443\u0440\u0430"},
            {"\u05EA\u05D5\u05DB\u05E0\u05D4", "\u05D0\u05E7\u05E1\u05DC", "excel", "\u05D5\u05D5\u05E8\u05D3", "word", "\u05D0\u05D5\u05E4\u05D9\u05E1", "office", "\u05D4\u05EA\u05E7\u05E0\u05D4", "\u05DC\u05D4\u05EA\u05E7\u05D9\u05DF", "\u05E8\u05D9\u05E9\u05D9\u05D5\u05DF", "\u05E8\u05D9\u05E9\u05D9\u05D5\u05E0\u05D5\u05EA", "\u05E8\u05E9\u05D9\u05D5\u05DF", "~\u05E2\u05D3\u05DB\u05D5\u05DF", "windows", "\u05D5\u05D5\u05D9\u05E0\u05D3\u05D5\u05E1",
                    "\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4", "\u05E7\u05D5\u05E4\u05D9\u05D9\u05DC\u05D5\u05D8", "copilot", "teams", "\u05D8\u05D9\u05DE\u05E1", "software", "license", "\u043F\u0440\u043E\u0433\u0440\u0430\u043C\u043C\u0430", "\u043B\u0438\u0446\u0435\u043D\u0437\u0438\u044F"},
            {"\u05E8\u05E9\u05EA", "\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8", "wifi", "\u05D5\u05D5\u05D9\u05E4\u05D9", "\u05D5\u05D9\u05D9 \u05E4\u05D9\u05D9", "\u05E8\u05D0\u05D5\u05D8\u05E8", "\u05E0\u05EA\u05D1", "\u05DE\u05EA\u05D2", "\u05E1\u05D5\u05D5\u05D9\u05E5", "switch", "router", "\u05D0\u05D9\u05DF \u05D7\u05D9\u05D1\u05D5\u05E8", "\u05DC\u05D0 \u05DE\u05EA\u05D7\u05D1\u05E8", "vpn", "\u05DB\u05D1\u05DC \u05E8\u05E9\u05EA",
                    "network", "internet", "\u0438\u043D\u0442\u0435\u0440\u043D\u0435\u0442", "\u0441\u0435\u0442\u044C", "\u0440\u043E\u0443\u0442\u0435\u0440"},
            {"\u05DE\u05D3\u05E4\u05E1\u05EA", "\u05DE\u05D3\u05E4\u05E1\u05D5\u05EA", "\u05DE\u05D3\u05E4\u05D9\u05E1", "\u05D4\u05D3\u05E4\u05E1\u05D4", "\u05DC\u05D4\u05D3\u05E4\u05D9\u05E1", "\u05D8\u05D5\u05E0\u05E8", "\u05E1\u05D5\u05E8\u05E7", "\u05E1\u05E8\u05D9\u05E7\u05D4", "printer", "toner", "scanner", "\u043F\u0440\u0438\u043D\u0442\u0435\u0440", "\u043A\u0430\u0440\u0442\u0440\u0438\u0434\u0436"},
            {"\u05D3\u05D5\u05D0\u05E8 \u05D0\u05DC\u05E7\u05D8\u05E8\u05D5\u05E0\u05D9", "\u05DE\u05D9\u05D9\u05DC", "\u05DE\u05D9\u05D9\u05DC\u05D9\u05DD", "\u05D0\u05D9\u05DE\u05D9\u05D9\u05DC", "\u05D0\u05D0\u05D5\u05D8\u05DC\u05D5\u05E7", "outlook", "gmail", "email", "mail", "\u05EA\u05D9\u05D1\u05EA \u05D3\u05D5\u05D0\u05E8", "\u05D3\u05D5\u05D0\u05E8", "\u043F\u043E\u0447\u0442\u0430"},
            {"\u05D2\u05D9\u05D1\u05D5\u05D9", "\u05D2\u05D9\u05D1\u05D5\u05D9\u05D9\u05DD", "\u05DC\u05D2\u05D1\u05D5\u05EA", "\u05E9\u05D7\u05D6\u05D5\u05E8", "backup", "restore"},
            {"\u05D0\u05D1\u05D8\u05D7\u05D4", "\u05D5\u05D9\u05E8\u05D5\u05E1", "\u05E0\u05D5\u05D6\u05E7\u05D4", "\u05E4\u05D9\u05E9\u05D9\u05E0\u05D2", "\u05E4\u05E8\u05D9\u05E6\u05D4", "\u05E1\u05D9\u05E1\u05DE\u05D4", "\u05E1\u05D9\u05E1\u05DE\u05D0", "\u05E0\u05E2\u05D5\u05DC", "\u05D7\u05E1\u05D5\u05DD", "virus", "password", "phishing", "hacked", "\u0432\u0438\u0440\u0443\u0441", "\u043F\u0430\u0440\u043E\u043B\u044C"},
            {"\u05DB\u05E1\u05E4\u05D9\u05DD", "\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA", "\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA", "\u05E0\u05D9\u05D4\u05D5\u05DC \u05D7\u05E9\u05D1\u05D5\u05DF", "\u05D7\u05E9\u05D1\u05D5\u05DF", "\u05E7\u05D1\u05DC\u05D4", "\u05E7\u05D1\u05DC\u05D5\u05EA", "\u05EA\u05E9\u05DC\u05D5\u05DD", "\u05EA\u05E9\u05DC\u05D5\u05DE\u05D9\u05DD", "\u05D6\u05D9\u05DB\u05D5\u05D9", "\u05D7\u05D9\u05D5\u05D1", "\u05D4\u05D5\u05E8\u05D0\u05EA \u05E7\u05D1\u05E2",
                    "\u05D4\u05E2\u05D1\u05E8\u05D4 \u05D1\u05E0\u05E7\u05D0\u05D9\u05EA", "\u05D4\u05E0\u05D4\u05DC\u05EA \u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA", "\u05D4\u05E0\u05D4\"\u05D7", "invoice", "payment", "billing", "receipt", "\u0441\u0447\u0435\u0442", "\u043E\u043F\u043B\u0430\u0442\u0430"},
            {"\u05E9\u05D9\u05E8\u05D5\u05EA\u05D9 \u05D8\u05DC\u05D5\u05D5\u05D9\u05D6\u05D9\u05D4", "\u05D8\u05DC\u05D5\u05D5\u05D9\u05D6\u05D9\u05D4", "\u05DE\u05DE\u05D9\u05E8", "\u05E2\u05E8\u05D5\u05E5", "\u05E2\u05E8\u05D5\u05E6\u05D9\u05DD", "\u05E9\u05DC\u05D8", "tv", "yes", "\u0442\u0435\u043B\u0435\u0432\u0438\u0437\u043E\u0440"},
    };

    private static final java.util.regex.Pattern LOW = java.util.regex.Pattern.compile(
            "(\u05DC\u05D0 \u05D3\u05D7\u05D5\u05E3|\u05DC\u05D0 \u05D1\u05D5\u05E2\u05E8|\u05DB\u05E9\u05D9\u05EA\u05D0\u05E4\u05E9\u05E8|\u05DB\u05E9\u05D9\u05E9 \u05D6\u05DE\u05DF|\u05D1\u05D4\u05D6\u05D3\u05DE\u05E0\u05D5\u05EA|no rush|not urgent|\u043D\u0435 \u0441\u0440\u043E\u0447\u043D\u043E)", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    private static final java.util.regex.Pattern URGENT = java.util.regex.Pattern.compile(
            "(\u05D3\u05D7\u05D5\u05E3|\u05D3\u05D7\u05D5\u05E4\u05D4|\u05D1\u05D3\u05D7\u05D9\u05E4\u05D5\u05EA|\u05DE\u05D9\u05D9\u05D3\u05D9|\u05DE\u05D9\u05D9\u05D3\u05D9\u05EA|\u05E7\u05E8\u05D9\u05D8\u05D9|\u05D4\u05E9\u05E8\u05EA \u05E0\u05E4\u05DC|\u05D4\u05DB\u05DC \u05E0\u05E4\u05DC|\u05DC\u05D0 \u05E2\u05D5\u05D1\u05D3 \u05D1\u05DB\u05DC\u05DC|\u05D0\u05E3 \u05D0\u05D7\u05D3 \u05DC\u05D0|\u05DB\u05DC \u05D4\u05DE\u05E9\u05E8\u05D3|\u05D0\u05D9\u05DF \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8|\u05E2\u05E6\u05E8\u05D4 \u05E2\u05D1\u05D5\u05D3\u05D4|urgent|asap|critical|\u0441\u0440\u043E\u0447\u043D\u043E|\u043D\u0435 \u0440\u0430\u0431\u043E\u0442\u0430\u0435\u0442 \u0441\u043E\u0432\u0441\u0435\u043C)",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    private static final Set<String> STOP = new LinkedHashSet<>(java.util.Arrays.asList(
            "\u05E9\u05DC", "\u05D0\u05EA", "\u05E2\u05DD", "\u05E2\u05DC", "\u05DC\u05D0", "\u05D9\u05E9", "\u05D0\u05D9\u05DF", "\u05D6\u05D4", "\u05D2\u05DD", "\u05DB\u05DC", "\u05D0\u05D5", "\u05D0\u05E0\u05D9", "\u05D4\u05D5\u05D0", "\u05D4\u05D9\u05D0", "\u05E9\u05DC\u05D9", "\u05E9\u05DC\u05D5", "\u05DC\u05D9", "\u05DC\u05D5", "\u05DE\u05D4", "\u05D0\u05D9\u05DA", "\u05DB\u05D9", "\u05D0\u05DD",
            "\u05E8\u05E7", "\u05E2\u05D5\u05D3", "\u05DB\u05D1\u05E8", "\u05E6\u05E8\u05D9\u05DA", "\u05D1\u05D1\u05E7\u05E9\u05D4", "\u05EA\u05D5\u05D3\u05D4", "\u05D4\u05D9\u05D9", "\u05E9\u05DC\u05D5\u05DD", "the", "and", "for", "with", "not", "please", "the"));

    static String norm(String s) {
        return " " + (s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[\"'\u05F3\u05F4.,:;!?()\\[\\]{}/\\\\\\-\u2013_]", " ").replaceAll("\\s+", " ").trim()) + " ";
    }

    /** Words of the text, with and without a leading Hebrew prefix letter (\u05D4 \u05D1 \u05DC \u05D5 \u05DE \u05E9 \u05DB). */
    static List<String> tokens(String text) {
        List<String> out = new ArrayList<>();
        for (String w : norm(text).trim().split(" ")) {
            if (w.length() < 2 || STOP.contains(w)) continue;
            out.add(w);
            String x = w;
            for (int i = 0; i < 2 && x.length() > 3 && "\u05D4\u05D1\u05DC\u05D5\u05DE\u05E9\u05DB".indexOf(x.charAt(0)) >= 0; i++) {
                x = x.substring(1);
                out.add(x);
            }
        }
        return out;
    }

    private static boolean has(String normText, List<String> toks, String kw) {
        String k = kw.toLowerCase(Locale.ROOT).trim();
        if (k.contains(" ")) return normText.contains(" " + k + " ");
        for (String t : toks) if (t.equals(k) || (k.length() >= 4 && t.startsWith(k))) return true;
        return false;
    }

    static Guess guess(Context c, String text) {
        Guess g = new Guess();
        if (text == null || text.trim().length() < 3) return g;
        String nt = norm(text);
        List<String> toks = tokens(text);

        // ---- urgency
        if (LOW.matcher(text).find()) g.priority = "Low";
        else if (URGENT.matcher(text).find()) g.priority = "Urgent";

        // ---- category
        List<String> cats = Categories.list(c);
        Map<String, Double> score = new HashMap<>();
        for (String cat : cats) {
            if (cat.equals("\u05D0\u05D7\u05E8") || cat.equals(T.t("\u05D0\u05D7\u05E8"))) continue;
            double s = 0;
            if (has(nt, toks, cat)) s += 4;                                   // the category's own name
            for (String[] row : WORDS) {
                if (!row[0].equals(cat)) continue;
                // "~word" = a general word (weak hint)
                for (int i = 1; i < row.length; i++) {
                    boolean weak = row[i].startsWith("~");
                    if (has(nt, toks, weak ? row[i].substring(1) : row[i])) s += weak ? 1 : 3;
                }
            }
            if (s > 0) score.put(cat, s);
        }
        addLearned(c, K_CAT, toks, score, cats);
        g.category = best(score, 2.0);
        if (g.category == null) {
            // A built-in kind that is not in the user's list: offer it as a new category.
            Map<String, Double> tpl = new HashMap<>();
            for (String[] row : WORDS) {
                if (cats.contains(row[0])) continue;
                double s = 0;
                for (int i = 1; i < row.length; i++) {
                    boolean weak = row[i].startsWith("~");
                    if (has(nt, toks, weak ? row[i].substring(1) : row[i])) s += weak ? 1 : 3;
                }
                if (s > 0) tpl.put(row[0], s);
            }
            g.newCategory = best(tpl, 3.0);
        }

        // ---- outsourcing provider: its name in the text, or learned words
        Map<String, Double> ps = new HashMap<>();
        List<String> provs = new ArrayList<>();
        for (TicketDb.Provider p : TicketDb.get(c).providers()) {
            provs.add(p.name);
            String n = norm(p.name).trim();
            if (n.isEmpty()) continue;
            if (nt.contains(" " + n + " ")) { ps.put(p.name, 10.0); continue; }
            String first = n.split(" ")[0];
            if (first.length() >= 3 && has(nt, toks, first)) ps.put(p.name, 6.0);
        }
        addLearned(c, K_PROV, toks, ps, provs);
        g.provider = best(ps, 3.0);
        return g;
    }

    private static void addLearned(Context c, String key, List<String> toks, Map<String, Double> score, List<String> allowed) {
        try {
            JSONObject all = new JSONObject(CallLogger.prefs(c).getString(key, "{}"));
            for (String t : new LinkedHashSet<>(toks)) {
                JSONObject m = all.optJSONObject(t);
                if (m == null) continue;
                int total = 0;
                for (Iterator<String> it = m.keys(); it.hasNext(); ) total += m.optInt(it.next());
                for (Iterator<String> it = m.keys(); it.hasNext(); ) {
                    String name = it.next();
                    if (!allowed.contains(name)) continue;
                    int n = m.optInt(name);
                    // A word seen with one category several times counts more; a word spread over many counts less.
                    double w = Math.min(n, 4) * ((double) n / total);
                    score.put(name, score.getOrDefault(name, 0.0) + w);
                }
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static String best(Map<String, Double> score, double min) {
        String b = null;
        double bs = 0, second = 0;
        for (Map.Entry<String, Double> e : score.entrySet()) {
            if (e.getValue() > bs) { second = bs; bs = e.getValue(); b = e.getKey(); }
            else if (e.getValue() > second) second = e.getValue();
        }
        return bs >= min && bs > second ? b : null;
    }

    /** Remembers the words of a saved ticket with its category / provider. */
    static void learn(Context c, String text, String category, String provider) {
        List<String> toks = tokens(text);
        if (toks.isEmpty()) return;
        if (category != null && !category.isEmpty() && !category.equals("\u05D0\u05D7\u05E8") && !category.equals(T.t("\u05D0\u05D7\u05E8"))) bump(c, K_CAT, toks, category);
        if (provider != null && !provider.isEmpty()) bump(c, K_PROV, toks, provider);
    }

    private static void bump(Context c, String key, List<String> toks, String name) {
        try {
            JSONObject all = new JSONObject(CallLogger.prefs(c).getString(key, "{}"));
            for (String t : new LinkedHashSet<>(toks)) {
                if (t.length() < 3) continue;
                JSONObject m = all.optJSONObject(t);
                if (m == null) m = new JSONObject();
                m.put(name, Math.min(m.optInt(name) + 1, 50));
                all.put(t, m);
            }
            // Keep the store small.
            if (all.length() > 3000) {
                List<String> ks = new ArrayList<>();
                for (Iterator<String> it = all.keys(); it.hasNext(); ) ks.add(it.next());
                for (int i = 0; i < ks.size() - 2500; i++) all.remove(ks.get(i));
            }
            CallLogger.prefs(c).edit().putString(key, all.toString()).apply();
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
