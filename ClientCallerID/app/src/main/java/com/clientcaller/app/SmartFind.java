package com.clientcaller.app;

import android.content.Context;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Smart search over the app's settings and actions: a whole sentence ("\u05DC\u05D0 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E1\u05D2\u05D9\u05E8\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4") finds the
 * right tile. Hebrew is normalised (final letters, prefixes \u05D5/\u05D4/\u05D1/\u05DC/\u05DE/\u05E9/\u05DB, plural endings), filler words are dropped,
 * word families and synonyms meet in one stem, and not every word has to match - the best fits come first.
 * The \u2699\uFE0F manage tiles are kept as an index (written each time the manage page is built) for the general search.
 */
final class SmartFind {
    private SmartFind() { }

    private static final Set<String> STOP = new HashSet<>();
    private static final Map<String, String> CANON = new HashMap<>();

    static {
        for (String s : ("\u05DC\u05D0 \u05D0\u05DC \u05D0\u05E0\u05D9 \u05D0\u05E0\u05D7\u05E0\u05D5 \u05E8\u05D5\u05E6\u05D4 \u05E8\u05D5\u05E6\u05D9\u05DD \u05E8\u05E6\u05D9\u05EA\u05D9 \u05D0\u05D9\u05DA \u05DE\u05D4 \u05D0\u05D9\u05E4\u05D4 \u05D4\u05D9\u05DB\u05DF \u05D0\u05EA \u05E9\u05DC \u05E2\u05DC \u05E2\u05DD \u05D6\u05D4 \u05D6\u05D5 \u05D6\u05D0\u05EA \u05E9\u05DC\u05D0 \u05D9\u05D5\u05EA\u05E8 \u05E4\u05D7\u05D5\u05EA \u05DB\u05DC \u05D2\u05DD \u05D0\u05DD \u05D0\u05D5 \u05DB\u05D3\u05D9 \u05E6\u05E8\u05D9\u05DA \u05E6\u05E8\u05D9\u05DB\u05D4"
                + " \u05D0\u05E4\u05E9\u05E8 \u05D0\u05E4\u05E9\u05E8\u05D5\u05EA \u05E8\u05E7 \u05D4\u05D5\u05D0 \u05D4\u05D9\u05D0 \u05D4\u05DD \u05DC\u05D9 \u05DC\u05D5 \u05DC\u05D4 \u05E9\u05DC\u05D9 \u05D0\u05D5\u05EA\u05D5 \u05D0\u05D5\u05EA\u05D4 \u05DE\u05EA\u05D9 \u05DC\u05DE\u05D4 \u05DB\u05E9 \u05D1\u05D1\u05E7\u05E9\u05D4 \u05EA\u05E2\u05E9\u05D4 \u05DC\u05E2\u05E9\u05D5\u05EA \u05E9\u05D9\u05D4\u05D9\u05D4 \u05D9\u05D4\u05D9\u05D4 \u05D9\u05E9 \u05D0\u05D9\u05DF \u05DB\u05D1\u05E8 \u05E2\u05D5\u05D3 \u05D0\u05D7\u05E8\u05D9 \u05DC\u05E4\u05E0\u05D9"
                + " \u05DE\u05DE\u05E0\u05D5 \u05D1\u05EA\u05D5\u05DA \u05D3\u05E8\u05DA \u05D0\u05E6\u05DC\u05D9 \u05E9\u05DD \u05E4\u05D4 \u05DB\u05D0\u05DF \u05D4\u05D6\u05D4 \u05D4\u05D6\u05D0\u05EA \u05D4\u05D0\u05DC\u05D4 \u05D4 \u05D5 \u05D1 \u05DC \u05DE \u05E9 \u05DB the a an to of for in on and or not no do dont i my me how where is it").split(" "))
            STOP.add(fin(s));
        // word families / synonyms -> one stem
        group("\u05E9\u05DC\u05D7", "\u05E9\u05DC\u05D7 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9\u05D7\u05D4 \u05E9\u05D5\u05DC\u05D7 \u05E0\u05E9\u05DC\u05D7 \u05E0\u05E9\u05DC\u05D7\u05EA \u05EA\u05E9\u05DC\u05D7 \u05E9\u05DC\u05D7\u05D5 \u05D9\u05E9\u05DC\u05D7 \u05E9\u05D5\u05DC\u05D7\u05D9\u05DD");
        group("\u05E1\u05DB\u05DD", "\u05E1\u05D9\u05DB\u05D5\u05DD \u05E1\u05D9\u05DB\u05D5\u05DE\u05D9\u05DD \u05DC\u05E1\u05DB\u05DD \u05DE\u05E1\u05DB\u05DD \u05E1\u05DB\u05DD \u05EA\u05E7\u05E6\u05D9\u05E8 summary");
        group("\u05E1\u05D2\u05E8", "\u05E1\u05D2\u05D9\u05E8\u05D4 \u05E1\u05D2\u05D9\u05E8\u05EA \u05DC\u05E1\u05D2\u05D5\u05E8 \u05E1\u05D5\u05D2\u05E8 \u05E1\u05D5\u05D2\u05E8\u05D9\u05DD \u05E0\u05E1\u05D2\u05E8\u05EA \u05E0\u05E1\u05D2\u05E8\u05D4 \u05E1\u05D2\u05D5\u05E8 \u05E1\u05D2\u05D5\u05E8\u05D4 \u05E1\u05D9\u05D5\u05DD \u05E1\u05D9\u05D9\u05DD \u05DC\u05E1\u05D9\u05D9\u05DD \u05E1\u05D5\u05E3 \u05D1\u05E1\u05D5\u05E3 \u05DE\u05E1\u05D9\u05D9\u05DD close");
        group("\u05E7\u05E8\u05D0", "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E7\u05E8\u05D9\u05D0\u05EA \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05EA\u05E7\u05DC\u05D4 \u05EA\u05E7\u05DC\u05D5\u05EA \u05DB\u05E8\u05D8\u05D9\u05E1 \u05D8\u05D9\u05E7\u05D8 ticket \u05E4\u05E0\u05D9\u05D9\u05D4 \u05E4\u05E0\u05D9\u05D4 \u05E4\u05E0\u05D9\u05D5\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA");
        group("\u05DC\u05E7\u05D7", "\u05DC\u05E7\u05D5\u05D7 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D4\u05DC\u05E7\u05D5\u05D7 client customer \u05DE\u05E0\u05D5\u05D9");
        group("wa", "\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D5\u05D5\u05D8\u05E1\u05D0\u05E4 \u05D5\u05D5\u05D0\u05E6\u05D0\u05E4 \u05D5\u05D5\u05E6\u05D0\u05E4 \u05D5\u05D8\u05E1\u05D0\u05E4 whatsapp wa");
        group("\u05D4\u05D3\u05E2", "\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05DE\u05E1\u05E8\u05D5\u05DF \u05DE\u05E1\u05E8\u05D5\u05E0\u05D9\u05DD sms message \u05D4\u05D5\u05D3\u05E2\u05EA");
        group("\u05D4\u05EA\u05E8", "\u05D4\u05EA\u05E8\u05D0\u05D4 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05E0\u05D5\u05D8\u05D9\u05E4\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E0\u05D5\u05D8\u05D9\u05E4\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA \u05E6\u05DC\u05E6\u05D5\u05DC \u05E4\u05D5\u05E9 push notification");
        group("\u05D1\u05D5\u05D8", "\u05D1\u05D5\u05D8 \u05D4\u05D1\u05D5\u05D8 bot");
        group("\u05D2\u05D1\u05D4", "\u05D2\u05D9\u05D1\u05D5\u05D9 \u05DC\u05D2\u05D1\u05D5\u05EA \u05D2\u05D1\u05D5\u05D9 backup");
        group("\u05E9\u05D7\u05D6\u05E8", "\u05E9\u05D7\u05D6\u05D5\u05E8 \u05DC\u05E9\u05D7\u05D6\u05E8 restore");
        group("\u05DE\u05D7\u05E7", "\u05DE\u05D7\u05D9\u05E7\u05D4 \u05DC\u05DE\u05D7\u05D5\u05E7 \u05DE\u05D7\u05E7 \u05E0\u05DE\u05D7\u05E7 delete");
        group("\u05E9\u05E4\u05D4", "\u05E9\u05E4\u05D4 \u05E9\u05E4\u05D5\u05EA language \u05D0\u05E0\u05D2\u05DC\u05D9\u05EA english \u05E2\u05D1\u05E8\u05D9\u05EA");
        group("\u05E0\u05E2\u05DC", "\u05E0\u05E2\u05D9\u05DC\u05D4 \u05DC\u05E0\u05E2\u05D5\u05DC \u05E0\u05E2\u05D5\u05DC \u05E1\u05D9\u05E1\u05DE\u05D4 \u05E1\u05D9\u05E1\u05DE\u05D0 \u05E7\u05D5\u05D3 lock pin \u05D8\u05D1\u05D9\u05E2\u05EA");
        group("\u05D9\u05D5\u05DE\u05DF", "\u05D9\u05D5\u05DE\u05DF \u05D9\u05D5\u05DE\u05E0\u05D9\u05DD calendar \u05DC\u05D5\u05D7 \u05E9\u05E0\u05D4");
        group("\u05E9\u05D9\u05D7\u05D4", "\u05E9\u05D9\u05D7\u05D4 \u05E9\u05D9\u05D7\u05D5\u05EA call calls \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DE\u05EA\u05E7\u05E9\u05E8 \u05E6\u05DC\u05E6\u05DC");
        group("\u05D4\u05E7\u05DC\u05D8", "\u05D4\u05E7\u05DC\u05D8\u05D4 \u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05DC\u05D4\u05E7\u05DC\u05D9\u05D8 \u05DE\u05E7\u05DC\u05D9\u05D8 record \u05EA\u05DE\u05DC\u05D5\u05DC \u05DC\u05EA\u05DE\u05DC\u05DC \u05EA\u05DE\u05DC\u05D9\u05DC transcribe");
        group("\u05DE\u05E9\u05D9\u05DE\u05D4", "\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA task tasks");
        group("\u05EA\u05D6\u05DB\u05E8", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DC\u05D4\u05D6\u05DB\u05D9\u05E8 \u05D4\u05D6\u05DB\u05E8 reminder");
        group("\u05E4\u05D2\u05E9", "\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA meeting");
        group("\u05DE\u05D7\u05D9\u05E8", "\u05D4\u05E6\u05E2\u05D4 \u05D4\u05E6\u05E2\u05EA \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DE\u05D7\u05D9\u05E8\u05D5\u05DF quote price");
        group("\u05D7\u05E9\u05D1\u05E0", "\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA \u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05E7\u05D1\u05DC\u05D4 \u05E7\u05D1\u05DC\u05D5\u05EA invoice \u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2 morning");
        group("\u05E2\u05D3\u05DB\u05DF", "\u05E2\u05D3\u05DB\u05D5\u05DF \u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD \u05DC\u05E2\u05D3\u05DB\u05DF \u05D2\u05E8\u05E1\u05D4 \u05D2\u05D9\u05E8\u05E1\u05D4 \u05D2\u05E8\u05E1\u05D0 version update");
        group("\u05D4\u05E8\u05E9\u05D0", "\u05D4\u05E8\u05E9\u05D0\u05D4 \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA permission permissions \u05DE\u05D5\u05D3\u05D5\u05DC \u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD");
        group("\u05D0\u05D5\u05D8\u05D5", "\u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05D9\u05DD \u05D0\u05D5\u05D8\u05D5 auto automatic");
        group("\u05E9\u05D0\u05DC", "\u05DC\u05E9\u05D0\u05D5\u05DC \u05E9\u05D0\u05DC \u05E9\u05D5\u05D0\u05DC \u05E9\u05D0\u05DC\u05D4 \u05EA\u05E9\u05D0\u05DC \u05D0\u05D9\u05E9\u05D5\u05E8 \u05DC\u05D0\u05E9\u05E8 ask");
        group("\u05DB\u05D1\u05D4", "\u05DC\u05DB\u05D1\u05D5\u05EA \u05DB\u05D1\u05D4 \u05DB\u05D9\u05D1\u05D5\u05D9 \u05DB\u05D1\u05D5\u05D9 \u05D1\u05D8\u05DC \u05DC\u05D1\u05D8\u05DC \u05D1\u05D9\u05D8\u05D5\u05DC \u05D4\u05E4\u05E1\u05E7 \u05DC\u05D4\u05E4\u05E1\u05D9\u05E7 off disable");
        group("\u05D4\u05E4\u05E2\u05DC", "\u05DC\u05D4\u05E4\u05E2\u05D9\u05DC \u05D4\u05E4\u05E2\u05DC \u05D4\u05E4\u05E2\u05DC\u05D4 \u05E4\u05E2\u05D9\u05DC on enable");
        group("\u05E1\u05E7\u05E8", "\u05E1\u05E7\u05E8 \u05E9\u05D1\u05D9\u05E2\u05D5\u05EA \u05E8\u05E6\u05D5\u05DF \u05D3\u05D9\u05E8\u05D5\u05D2 \u05D3\u05E8\u05D5\u05D2 \u05DB\u05D5\u05DB\u05D1\u05D9\u05DD survey");
        group("\u05EA\u05D1\u05E0\u05D9\u05EA", "\u05EA\u05D1\u05E0\u05D9\u05EA \u05EA\u05D1\u05E0\u05D9\u05D5\u05EA \u05E0\u05D5\u05E1\u05D7 template");
        group("\u05E6\u05D5\u05EA", "\u05E6\u05D5\u05D5\u05EA \u05D8\u05DB\u05E0\u05D0\u05D9 \u05D8\u05DB\u05E0\u05D0\u05D9\u05DD \u05E2\u05D5\u05D1\u05D3 \u05E2\u05D5\u05D1\u05D3\u05D9\u05DD team");
        group("\u05E2\u05E0\u05DF", "\u05E2\u05E0\u05DF cloud \u05E1\u05E0\u05DB\u05E8\u05D5\u05DF \u05E1\u05D9\u05E0\u05DB\u05E8\u05D5\u05DF sync");
        group("\u05DE\u05E1\u05DA", "\u05DE\u05E1\u05DA \u05DE\u05E1\u05DB\u05D9\u05DD screen \u05D1\u05D9\u05EA \u05E4\u05EA\u05D9\u05D7\u05D4 home");
        group("\u05E8\u05DB\u05D1", "\u05E8\u05DB\u05D1 \u05E0\u05D4\u05D9\u05D2\u05D4 car android auto \u05D0\u05D5\u05D8\u05D5");
        group("\u05D9\u05D9\u05E6\u05D0", "\u05D9\u05D9\u05E6\u05D5\u05D0 \u05DC\u05D9\u05D9\u05E6\u05D0 \u05D9\u05E6\u05D5\u05D0 export \u05D0\u05E7\u05E1\u05DC excel");
        group("\u05D9\u05D9\u05D1\u05D0", "\u05D9\u05D9\u05D1\u05D5\u05D0 \u05DC\u05D9\u05D9\u05D1\u05D0 \u05D9\u05D1\u05D5\u05D0 import");
        group("\u05DE\u05D9\u05DC", "\u05DE\u05D9\u05D9\u05DC \u05DE\u05D9\u05D9\u05DC\u05D9\u05DD \u05D0\u05D9\u05DE\u05D9\u05D9\u05DC email mail outlook");
    }

    private static void group(String stem, String words) {
        for (String w : words.split(" ")) CANON.put(fin(w.toLowerCase(Locale.ROOT)), stem);
    }

    /** Final letters as regular ones, no niqqud / punctuation. */
    static String fin(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if (c >= '\u0591' && c <= '\u05C7') continue;   // niqqud / cantillation
            switch (c) {
                case '\u05DA': b.append('\u05DB'); break;
                case '\u05DD': b.append('\u05DE'); break;
                case '\u05DF': b.append('\u05E0'); break;
                case '\u05E3': b.append('\u05E4'); break;
                case '\u05E5': b.append('\u05E6'); break;
                default: b.append(Character.isLetterOrDigit(c) ? c : ' ');
            }
        }
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    private static final String[] PREFIX = {"\u05D5\u05DB\u05E9", "\u05D5\u05E9\u05D4", "\u05D5\u05DB\u05E9\u05D4", "\u05DB\u05E9\u05D4", "\u05E9\u05D1\u05D4", "\u05E9\u05DC\u05D4", "\u05D5\u05DE\u05D4", "\u05D5\u05D1\u05D4", "\u05D5\u05DC\u05D4", "\u05D5\u05D4", "\u05D5\u05D1", "\u05D5\u05DC", "\u05D5\u05DE", "\u05D5\u05E9", "\u05E9\u05D4", "\u05DB\u05E9", "\u05DC\u05D4", "\u05DE\u05D4", "\u05D1\u05D4", "\u05E9\u05D1", "\u05E9\u05DC", "\u05D4", "\u05D1", "\u05DC", "\u05DE", "\u05E9", "\u05D5", "\u05DB"};
    private static final String[] SUFFIX = {"\u05D9\u05D5\u05EA", "\u05D9\u05DE", "\u05D5\u05EA", "\u05D9\u05EA", "\u05D4", "\u05EA"};

    /** One word -> its stem (synonym family first; else without prefixes and plural / feminine endings). */
    static String stem(String w) {
        w = fin(w);
        if (CANON.containsKey(w)) return CANON.get(w);
        for (String p : PREFIX) {
            if (w.startsWith(p) && w.length() - p.length() >= 3) {
                String r = w.substring(p.length());
                if (CANON.containsKey(r)) return CANON.get(r);
            }
        }
        String r = w;
        for (int k = 0; k < 2; k++) for (String p : PREFIX) if (r.startsWith(p) && r.length() - p.length() >= 3 && isHeb(r) && !CANON.containsKey(r)) { r = r.substring(p.length()); break; }
        for (String s : SUFFIX) if (r.endsWith(s) && r.length() - s.length() >= 3 && isHeb(r)) { r = r.substring(0, r.length() - s.length()); break; }
        return CANON.containsKey(r) ? CANON.get(r) : r;
    }

    private static boolean isHeb(String s) {
        return !s.isEmpty() && s.charAt(0) >= '\u05D0' && s.charAt(0) <= '\u05EA';
    }

    /** The meaningful words of a query, as stems (filler words dropped). */
    static List<String> terms(String q) {
        List<String> out = new ArrayList<>();
        for (String w : fin(q).split(" ")) {
            if (w.isEmpty() || STOP.contains(w)) continue;
            String s = stem(w);
            if (s.length() < 2 || STOP.contains(s) || out.contains(s)) continue;
            out.add(s);
        }
        return out;
    }

    private static Set<String> stems(String text) {
        Set<String> s = new HashSet<>();
        for (String w : fin(text).split(" ")) if (!w.isEmpty()) { s.add(stem(w)); s.add(w); }
        return s;
    }

    private static boolean near(String a, String b) {
        if (a.equals(b)) return true;
        if (a.length() >= 3 && b.length() >= 3 && (a.startsWith(b) || b.startsWith(a))) return true;
        if (a.length() >= 4 && b.length() >= 4 && Math.abs(a.length() - b.length()) <= 1) return edits(a, b) <= 1;   // a typo
        return false;
    }

    private static int edits(String a, String b) {
        int[] p = new int[b.length() + 1], c = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            c[0] = i;
            for (int j = 1; j <= b.length(); j++)
                c[j] = Math.min(Math.min(c[j - 1] + 1, p[j] + 1), p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            int[] t = p; p = c; c = t;
        }
        return p[b.length()];
    }

    private static boolean has(Set<String> set, String term) {
        if (set.contains(term)) return true;
        for (String s : set) if (near(s, term)) return true;
        return false;
    }

    /**
     * How well an item fits the query: 0 = not at all. Title words count most, then the extra keywords, then the rest
     * (the tile's status line). Not all words have to match: at least half of them (two, for a longer sentence).
     */
    static int score(List<String> terms, String title, String keys, String body) {
        if (terms.isEmpty()) return 0;
        Set<String> t = stems(title), k = stems(keys), b = stems(body);
        int sc = 0, hit = 0;
        for (String w : terms) {
            int s = has(t, w) ? 6 : has(k, w) ? 4 : has(b, w) ? 2 : 0;
            if (s > 0) hit++;
            sc += s;
        }
        int need = terms.size() <= 2 ? 1 : Math.max(2, (terms.size() + 1) / 2);
        if (hit < need) return 0;
        return sc * 10 + hit * 100 / terms.size();
    }

    // ------------------------------------------------------------------ the index of manage tiles (for the general search)

    /** Kept each time \u2699\uFE0F manage is built: [title, keys, status]. */
    static void saveIndex(Context c, List<String[]> items) {
        JSONArray a = new JSONArray();
        for (String[] it : items) a.put(new JSONArray().put(it[0]).put(it[1]).put(it[2]));
        CallLogger.prefs(c).edit().putString("manage_index", a.toString()).apply();
    }

    static List<String[]> index(Context c) {
        List<String[]> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString("manage_index", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONArray x = a.getJSONArray(i);
                out.add(new String[]{x.optString(0), x.optString(1), x.optString(2)});
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    /** The best manage tiles for the query (title, status), best first. */
    static List<String[]> find(Context c, String q, int max) {
        final List<String> terms = terms(q);
        List<String[]> all = index(c);
        final Map<String[], Integer> sc = new HashMap<>();
        List<String[]> out = new ArrayList<>();
        for (String[] it : all) {
            int s = score(terms, it[0], it[1], it[2]);
            if (s > 0) { sc.put(it, s); out.add(it); }
        }
        java.util.Collections.sort(out, (a, b) -> sc.get(b) - sc.get(a));
        return out.size() > max ? out.subList(0, max) : out;
    }

    /** For the AI fallback: the tiles as "i|title|keys" lines (short enough for one request). */
    static String forAi(Context c) {
        StringBuilder b = new StringBuilder();
        List<String[]> all = index(c);
        for (int i = 0; i < all.size(); i++) {
            String k = all.get(i)[1];
            if (k.length() > 50) k = k.substring(0, 50);
            String line = i + "|" + all.get(i)[0] + "|" + k + "\n";
            if (b.length() + line.length() > 8800) break;
            b.append(line);
        }
        return b.toString();
    }
}
