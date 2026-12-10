package com.clientcaller.app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text \u2192 spoken Hebrew before it is read aloud: times ("10:30" \u2192 "\u05E2\u05E9\u05E8 \u05D5\u05D7\u05E6\u05D9"), dates, phone numbers digit by digit,
 * sums of money, percents, and numbers in words with the right gender ("3 \u05DE\u05D7\u05E9\u05D1\u05D9\u05DD" \u2192 "\u05E9\u05DC\u05D5\u05E9\u05D4 \u05DE\u05D7\u05E9\u05D1\u05D9\u05DD", "3 \u05E0\u05E7\u05D5\u05D3\u05D5\u05EA" \u2192 "\u05E9\u05DC\u05D5\u05E9 \u05E0\u05E7\u05D5\u05D3\u05D5\u05EA").
 */
final class HebrewSpeech {
    private HebrewSpeech() { }

    private static final String[] F = {"\u05D0\u05E4\u05E1", "\u05D0\u05D7\u05EA", "\u05E9\u05EA\u05D9\u05D9\u05DD", "\u05E9\u05DC\u05D5\u05E9", "\u05D0\u05E8\u05D1\u05E2", "\u05D7\u05DE\u05E9", "\u05E9\u05E9", "\u05E9\u05D1\u05E2", "\u05E9\u05DE\u05D5\u05E0\u05D4", "\u05EA\u05E9\u05E2", "\u05E2\u05E9\u05E8",
            "\u05D0\u05D7\u05EA \u05E2\u05E9\u05E8\u05D4", "\u05E9\u05EA\u05D9\u05DD \u05E2\u05E9\u05E8\u05D4", "\u05E9\u05DC\u05D5\u05E9 \u05E2\u05E9\u05E8\u05D4", "\u05D0\u05E8\u05D1\u05E2 \u05E2\u05E9\u05E8\u05D4", "\u05D7\u05DE\u05E9 \u05E2\u05E9\u05E8\u05D4", "\u05E9\u05E9 \u05E2\u05E9\u05E8\u05D4", "\u05E9\u05D1\u05E2 \u05E2\u05E9\u05E8\u05D4", "\u05E9\u05DE\u05D5\u05E0\u05D4 \u05E2\u05E9\u05E8\u05D4", "\u05EA\u05E9\u05E2 \u05E2\u05E9\u05E8\u05D4"};
    private static final String[] M = {"\u05D0\u05E4\u05E1", "\u05D0\u05D7\u05D3", "\u05E9\u05E0\u05D9\u05D9\u05DD", "\u05E9\u05DC\u05D5\u05E9\u05D4", "\u05D0\u05E8\u05D1\u05E2\u05D4", "\u05D7\u05DE\u05D9\u05E9\u05D4", "\u05E9\u05D9\u05E9\u05D4", "\u05E9\u05D1\u05E2\u05D4", "\u05E9\u05DE\u05D5\u05E0\u05D4", "\u05EA\u05E9\u05E2\u05D4", "\u05E2\u05E9\u05E8\u05D4",
            "\u05D0\u05D7\u05D3 \u05E2\u05E9\u05E8", "\u05E9\u05E0\u05D9\u05DD \u05E2\u05E9\u05E8", "\u05E9\u05DC\u05D5\u05E9\u05D4 \u05E2\u05E9\u05E8", "\u05D0\u05E8\u05D1\u05E2\u05D4 \u05E2\u05E9\u05E8", "\u05D7\u05DE\u05D9\u05E9\u05D4 \u05E2\u05E9\u05E8", "\u05E9\u05D9\u05E9\u05D4 \u05E2\u05E9\u05E8", "\u05E9\u05D1\u05E2\u05D4 \u05E2\u05E9\u05E8", "\u05E9\u05DE\u05D5\u05E0\u05D4 \u05E2\u05E9\u05E8", "\u05EA\u05E9\u05E2\u05D4 \u05E2\u05E9\u05E8"};
    private static final String[] TENS = {"", "", "\u05E2\u05E9\u05E8\u05D9\u05DD", "\u05E9\u05DC\u05D5\u05E9\u05D9\u05DD", "\u05D0\u05E8\u05D1\u05E2\u05D9\u05DD", "\u05D7\u05DE\u05D9\u05E9\u05D9\u05DD", "\u05E9\u05D9\u05E9\u05D9\u05DD", "\u05E9\u05D1\u05E2\u05D9\u05DD", "\u05E9\u05DE\u05D5\u05E0\u05D9\u05DD", "\u05EA\u05E9\u05E2\u05D9\u05DD"};
    private static final String[] HUND = {"", "\u05DE\u05D0\u05D4", "\u05DE\u05D0\u05EA\u05D9\u05D9\u05DD", "\u05E9\u05DC\u05D5\u05E9 \u05DE\u05D0\u05D5\u05EA", "\u05D0\u05E8\u05D1\u05E2 \u05DE\u05D0\u05D5\u05EA", "\u05D7\u05DE\u05E9 \u05DE\u05D0\u05D5\u05EA", "\u05E9\u05E9 \u05DE\u05D0\u05D5\u05EA", "\u05E9\u05D1\u05E2 \u05DE\u05D0\u05D5\u05EA", "\u05E9\u05DE\u05D5\u05E0\u05D4 \u05DE\u05D0\u05D5\u05EA", "\u05EA\u05E9\u05E2 \u05DE\u05D0\u05D5\u05EA"};
    private static final String[] THOUS = {"", "\u05D0\u05DC\u05E3", "\u05D0\u05DC\u05E4\u05D9\u05D9\u05DD", "\u05E9\u05DC\u05D5\u05E9\u05EA \u05D0\u05DC\u05E4\u05D9\u05DD", "\u05D0\u05E8\u05D1\u05E2\u05EA \u05D0\u05DC\u05E4\u05D9\u05DD", "\u05D7\u05DE\u05E9\u05EA \u05D0\u05DC\u05E4\u05D9\u05DD", "\u05E9\u05E9\u05EA \u05D0\u05DC\u05E4\u05D9\u05DD", "\u05E9\u05D1\u05E2\u05EA \u05D0\u05DC\u05E4\u05D9\u05DD",
            "\u05E9\u05DE\u05D5\u05E0\u05EA \u05D0\u05DC\u05E4\u05D9\u05DD", "\u05EA\u05E9\u05E2\u05EA \u05D0\u05DC\u05E4\u05D9\u05DD", "\u05E2\u05E9\u05E8\u05EA \u05D0\u05DC\u05E4\u05D9\u05DD"};
    private static final String[] MONTHS = {"", "\u05D1\u05D9\u05E0\u05D5\u05D0\u05E8", "\u05D1\u05E4\u05D1\u05E8\u05D5\u05D0\u05E8", "\u05D1\u05DE\u05E8\u05E5", "\u05D1\u05D0\u05E4\u05E8\u05D9\u05DC", "\u05D1\u05DE\u05D0\u05D9", "\u05D1\u05D9\u05D5\u05E0\u05D9", "\u05D1\u05D9\u05D5\u05DC\u05D9", "\u05D1\u05D0\u05D5\u05D2\u05D5\u05E1\u05D8", "\u05D1\u05E1\u05E4\u05D8\u05DE\u05D1\u05E8",
            "\u05D1\u05D0\u05D5\u05E7\u05D8\u05D5\u05D1\u05E8", "\u05D1\u05E0\u05D5\u05D1\u05DE\u05D1\u05E8", "\u05D1\u05D3\u05E6\u05DE\u05D1\u05E8"};

    /** Nouns that are masculine (numbers before them are read in the masculine). */
    private static final java.util.Set<String> MASC = new java.util.HashSet<>(java.util.Arrays.asList((
            "\u05E9\u05E7\u05DC \u05E9\u05E7\u05DC\u05D9\u05DD \u05D0\u05D7\u05D5\u05D6 \u05D0\u05D7\u05D5\u05D6\u05D9\u05DD \u05DE\u05D8\u05E8 \u05DE\u05D8\u05E8\u05D9\u05DD \u05E7\u05D9\u05DC\u05D5\u05DE\u05D8\u05E8 \u05E7\u05D9\u05DC\u05D5\u05DE\u05D8\u05E8\u05D9\u05DD \u05E1\u05E0\u05D8\u05D9\u05DE\u05D8\u05E8 \u05DE\u05D9\u05DC\u05D9\u05DE\u05D8\u05E8 \u05D9\u05D5\u05DD \u05D9\u05DE\u05D9\u05DD \u05D7\u05D5\u05D3\u05E9 \u05D7\u05D5\u05D3\u05E9\u05D9\u05DD \u05E9\u05D1\u05D5\u05E2 \u05E9\u05D1\u05D5\u05E2\u05D5\u05EA \u05E8\u05D2\u05E2 \u05E8\u05D2\u05E2\u05D9\u05DD "
            + "\u05D7\u05D3\u05E8 \u05D7\u05D3\u05E8\u05D9\u05DD \u05DE\u05D7\u05E9\u05D1 \u05DE\u05D7\u05E9\u05D1\u05D9\u05DD \u05DE\u05E1\u05DA \u05DE\u05E1\u05DB\u05D9\u05DD \u05DB\u05D1\u05DC \u05DB\u05D1\u05DC\u05D9\u05DD \u05D8\u05DC\u05E4\u05D5\u05DF \u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05DD \u05E9\u05E8\u05EA \u05E9\u05E8\u05EA\u05D9\u05DD \u05E0\u05EA\u05D1 \u05E0\u05EA\u05D1\u05D9\u05DD \u05E1\u05D5\u05D5\u05D9\u05E5' \u05E1\u05D5\u05D5\u05D9\u05E6'\u05D9\u05DD \u05E4\u05D5\u05E8\u05D8 \u05E4\u05D5\u05E8\u05D8\u05D9\u05DD \u05D0\u05E8\u05D5\u05DF \u05D0\u05E8\u05D5\u05E0\u05D5\u05EA "
            + "\u05DE\u05E9\u05EA\u05DE\u05E9 \u05DE\u05E9\u05EA\u05DE\u05E9\u05D9\u05DD \u05DC\u05E7\u05D5\u05D7 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D0\u05D9\u05E9 \u05D0\u05E0\u05E9\u05D9\u05DD \u05D9\u05DC\u05D3 \u05D9\u05DC\u05D3\u05D9\u05DD \u05E7\u05D5 \u05E7\u05D5\u05D5\u05D9\u05DD \u05DE\u05DB\u05E9\u05D9\u05E8 \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E4\u05E8\u05D9\u05D8 \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05D3\u05D5\u05DC\u05E8 \u05D3\u05D5\u05DC\u05E8\u05D9\u05DD \u05D9\u05D5\u05E8\u05D5 \u05E7\u05D9\u05DC\u05D5 \u05D2\u05E8\u05DD \u05DC\u05D9\u05D8\u05E8 \u05DC\u05D9\u05D8\u05E8\u05D9\u05DD "
            + "\u05EA\u05D0 \u05EA\u05D0\u05D9\u05DD \u05E9\u05DC\u05D1 \u05E9\u05DC\u05D1\u05D9\u05DD \u05D3\u05E3 \u05D3\u05E4\u05D9\u05DD \u05E7\u05D5\u05D1\u05E5 \u05E7\u05D1\u05E6\u05D9\u05DD \u05DE\u05E0\u05D5\u05D9 \u05DE\u05E0\u05D5\u05D9\u05D9\u05DD \u05E8\u05D9\u05E9\u05D9\u05D5\u05DF \u05E8\u05D9\u05E9\u05D9\u05D5\u05E0\u05D5\u05EA \u05D8\u05DB\u05E0\u05D0\u05D9 \u05D8\u05DB\u05E0\u05D0\u05D9\u05DD \u05E2\u05D5\u05D1\u05D3 \u05E2\u05D5\u05D1\u05D3\u05D9\u05DD \u05DE\u05D8\u05E8\u05D9\u05DD \u05D2'\u05D9\u05D2\u05D4 \u05DE\u05D2\u05D4 \u05D8\u05E8\u05D4 \u05D5\u05D5\u05D0\u05D8 \u05D0\u05DE\u05E4\u05E8 "
            + "\u05D5\u05D5\u05DC\u05D8 \u05D0\u05D9\u05E0\u05E5' \u05DE\u05E7\u05E8\u05DF \u05DE\u05E7\u05E8\u05E0\u05D9\u05DD \u05E9\u05E7\u05E2 \u05E9\u05E7\u05E2\u05D9\u05DD \u05E4\u05D0\u05E0\u05DC \u05E4\u05D0\u05E0\u05DC\u05D9\u05DD \u05D7\u05D9\u05D1\u05D5\u05E8 \u05D7\u05D9\u05D1\u05D5\u05E8\u05D9\u05DD \u05E4\u05E2\u05DE\u05D9\u05DD \u05D6\u05D5\u05D2\u05D5\u05EA \u05D6\u05D5\u05D2 \u05E1\u05D8 \u05E1\u05D8\u05D9\u05DD \u05DE\u05E4\u05EA\u05D7 \u05DE\u05E4\u05EA\u05D7\u05D9\u05DD \u05DB\u05E8\u05D8\u05D9\u05E1 \u05DB\u05E8\u05D8\u05D9\u05E1\u05D9\u05DD "
            + "\u05D3\u05D9\u05E1\u05E7 \u05D3\u05D9\u05E1\u05E7\u05D9\u05DD \u05DE\u05E7\u05DC\u05D3\u05EA \u05E2\u05DB\u05D1\u05E8 \u05E2\u05DB\u05D1\u05E8\u05D9\u05DD \u05E8\u05DE\u05E7\u05D5\u05DC \u05E8\u05DE\u05E7\u05D5\u05DC\u05D9\u05DD \u05D1\u05EA\u05D9\u05DD \u05D1\u05D9\u05EA \u05D0\u05EA\u05E8 \u05D0\u05EA\u05E8\u05D9\u05DD \u05D7\u05E9\u05D1\u05D5\u05DF \u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA").split(" ")));

    /** A number in words; masc for a masculine noun. */
    static String words(long n, boolean masc) {
        if (n < 0) return "\u05DE\u05D9\u05E0\u05D5\u05E1 " + words(-n, masc);
        if (n == 0) return "\u05D0\u05E4\u05E1";
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (n >= 1_000_000_000L) { long b = n / 1_000_000_000L; parts.add(b == 1 ? "\u05DE\u05D9\u05DC\u05D9\u05D0\u05E8\u05D3" : words(b, true) + " \u05DE\u05D9\u05DC\u05D9\u05D0\u05E8\u05D3"); n %= 1_000_000_000L; }
        if (n >= 1_000_000) { long m = n / 1_000_000; parts.add(m == 1 ? "\u05DE\u05D9\u05DC\u05D9\u05D5\u05DF" : words(m, true) + " \u05DE\u05D9\u05DC\u05D9\u05D5\u05DF"); n %= 1_000_000; }
        if (n >= 1000) { long t = n / 1000; parts.add(t <= 10 ? THOUS[(int) t] : words(t, true) + " \u05D0\u05DC\u05E3"); n %= 1000; }
        if (n >= 100) { parts.add(HUND[(int) (n / 100)]); n %= 100; }
        if (n > 0) {
            if (n < 20) parts.add((masc ? M : F)[(int) n]);
            else { parts.add(TENS[(int) (n / 10)]); if (n % 10 > 0) parts.add((masc ? M : F)[(int) (n % 10)]); }
        }
        if (parts.size() > 1) parts.set(parts.size() - 1, "\u05D5" + parts.get(parts.size() - 1));
        return String.join(" ", parts);
    }

    /** Digit by digit ("052" \u2192 "\u05D0\u05E4\u05E1 \u05D7\u05DE\u05E9 \u05E9\u05EA\u05D9\u05D9\u05DD"). */
    static String digits(String d) {
        StringBuilder b = new StringBuilder();
        for (char ch : d.toCharArray()) if (Character.isDigit(ch)) b.append(b.length() > 0 ? " " : "").append(F[ch - '0']);
        return b.toString();
    }

    /** "10:30" \u2192 "\u05E2\u05E9\u05E8 \u05D5\u05D7\u05E6\u05D9"; "14:45" \u2192 "\u05E8\u05D1\u05E2 \u05DC\u05E9\u05DC\u05D5\u05E9 \u05D0\u05D7\u05E8 \u05D4\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD". */
    static String time(int h, int m) {
        int hh = h, mm = m;
        String head;
        if (mm == 45) { hh = (h + 1) % 24; head = "\u05E8\u05D1\u05E2 \u05DC" + hour(hh); }
        else head = hour(hh) + (mm == 0 ? "" : mm == 15 ? " \u05D5\u05E8\u05D1\u05E2" : mm == 30 ? " \u05D5\u05D7\u05E6\u05D9" : mm < 10 ? " \u05D5" + F[mm] + " \u05D3\u05E7\u05D5\u05EA" : " " + words(mm, false).replaceFirst("^(\\S+) \u05D5", "$1 \u05D5"));
        if (mm != 0 && mm != 15 && mm != 30 && mm != 45 && mm >= 10 && !head.contains(" \u05D5")) head = hour(hh) + " \u05D5" + words(mm, false);
        String part = hh == 0 || hh >= 21 || hh < 5 ? " \u05D1\u05DC\u05D9\u05DC\u05D4" : hh == 12 ? " \u05D1\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD" : hh >= 13 && hh <= 16 ? " \u05D0\u05D7\u05E8 \u05D4\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD" : hh >= 17 ? " \u05D1\u05E2\u05E8\u05D1" : "";
        return head + part;
    }

    private static String hour(int h) {
        int x = h % 12;
        return x == 0 ? "\u05E9\u05EA\u05D9\u05DD \u05E2\u05E9\u05E8\u05D4" : F[x];
    }

    private static String num(String s) { return s.replace(",", ""); }

    private static final Pattern PHONE = Pattern.compile("(?<![\\d])(?:\\+?972[-\\s]?|0)(\\d{1,2})[-\\s]?(\\d{3})[-\\s]?(\\d{4})(?!\\d)");
    private static final Pattern LONG = Pattern.compile("(?<![\\d.,])\\d{7,}(?![\\d]|[.,]\\d)");
    private static final Pattern MONEY1 = Pattern.compile("\u20AA\\s*(\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.(\\d{1,2}))?");
    private static final Pattern MONEY2 = Pattern.compile("(\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.(\\d{1,2}))?\\s*(?:\u20AA|\u05E9[\"\u05F4]\u05D7|\u05E9\u05E7\u05DC\u05D9\u05DD|\u05E9\u05E7\u05DC)");
    private static final Pattern PCT = Pattern.compile("(\\d+)(?:\\.(\\d+))?\\s*%");
    private static final Pattern TIME = Pattern.compile("(?<![\\d:])([\u05D1\u05DC\u05DE]?)-?([01]?\\d|2[0-3]):([0-5]\\d)(?![\\d:])");
    private static final Pattern DATE = Pattern.compile("(?<![\\d/.])([\u05D1\u05DC\u05DE]?)-?(\\d{1,2})(?:/(\\d{1,2})(?:/(\\d{2}|\\d{4}))?|\\.(\\d{1,2})\\.(\\d{2}|\\d{4}))(?![\\d/]|\\.\\d)");
    private static final Pattern RANGE = Pattern.compile("(?<![\\d.,:/])(\\d{1,3})\\s?[-\u2013]\\s?(\\d{1,3})(?![\\d:/]|[.,]\\d)");
    private static final Pattern DEC = Pattern.compile("(?<![\\d.,])(\\d+)\\.(\\d+)(?![\\d.])");
    private static final Pattern NUM = Pattern.compile("(?<![\\p{L}\\d])([\u05D1\u05DC\u05DE\u05D4\u05D5\u05DB\u05E9]{0,2})-?(\\d{1,3}(?:,\\d{3})+|\\d{1,9})(?![\\d])(\\s+[\\p{L}\"'\u05F3\u05F4]{2,})?");

    private static String year(String y) {
        int v = Integer.parseInt(y);
        if (y.length() == 2) v += 2000;
        return words(v, false);
    }

    private interface Fn { String f(Matcher m); }

    private static String each(String s, Pattern p, Fn fn) {
        Matcher m = p.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String r = fn.f(m);
            m.appendReplacement(b, Matcher.quoteReplacement(r == null ? m.group() : r));
        }
        m.appendTail(b);
        return b.toString();
    }

    static String normalize(String s) {
        if (s == null || s.isEmpty()) return "";
        s = s.replaceAll("#\\s?(\\d+)", "\u05DE\u05E1\u05E4\u05E8 $1")
                .replaceAll("\u05EA[\"\u05F4]\u05D6", "\u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA").replaceAll("\u05D1\u05E2[\"\u05F4]\u05DE", "\u05D1\u05E2\u05DE").replaceAll("\u05DE\u05E2[\"\u05F4]\u05DE", "\u05DE\u05E2\u05DE")
                .replaceAll("(\\d)\\s*\u05E7[\"\u05F4]\u05DE", "$1 \u05E7\u05D9\u05DC\u05D5\u05DE\u05D8\u05E8").replaceAll("(\\d)\\s*\u05DE['\u05F3](?![\\p{L}])", "$1 \u05DE\u05D8\u05E8")
                .replaceAll("(\\d)\\s*\u05D3\u05E7['\u05F3]", "$1 \u05D3\u05E7\u05D5\u05EA").replaceAll("(\\d)\\s*\u05E9\u05E2['\u05F3]", "$1 \u05E9\u05E2\u05D5\u05EA")
                .replaceAll("(\\d)\\s*\u05E1[\"\u05F4]\u05DE", "$1 \u05E1\u05E0\u05D8\u05D9\u05DE\u05D8\u05E8").replaceAll("(\\d)\\s*\u05E7[\"\u05F4]\u05D2", "$1 \u05E7\u05D9\u05DC\u05D5");
        s = each(s, Pattern.compile("(\u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA|\u05DE\u05E1\u05E4\u05E8 \u05D6\u05D4\u05D5\u05EA|\u05EA\\.\u05D6\\.?)\\s*:?\\s*(\\d{5,9})"), m -> m.group(1) + " " + digits(m.group(2)));
        s = s.replaceAll("\u05D1\u05D9\u05DF\\s+(\\d{1,3})\\s?[-\u2013]\\s?(\\d{1,3})(?![\\d:/]|[.,]\\d)", "\u05D1\u05D9\u05DF $1 \u05DC-$2");
        s = each(s, PHONE, m -> digits("0" + m.group(1)) + ", " + digits(m.group(2)) + ", " + digits(m.group(3)));
        s = each(s, LONG, m -> digits(m.group()));
        Fn money = m -> {
            long v = Long.parseLong(num(m.group(1)));
            String ag = m.group(2);
            String w = v == 1 ? "\u05E9\u05E7\u05DC \u05D0\u05D7\u05D3" : words(v, true) + " \u05E9\u05E7\u05DC\u05D9\u05DD";
            if (ag != null && Integer.parseInt(ag) > 0) w += " \u05D5" + words(Integer.parseInt(ag.length() == 1 ? ag + "0" : ag), false) + " \u05D0\u05D2\u05D5\u05E8\u05D5\u05EA";
            return w;
        };
        s = each(s, MONEY1, money);
        s = each(s, MONEY2, money);
        s = each(s, PCT, m -> words(Long.parseLong(m.group(1)), true) + (m.group(2) == null ? "" : " \u05E0\u05E7\u05D5\u05D3\u05D4 " + digits(m.group(2))) + " \u05D0\u05D7\u05D5\u05D6");
        s = each(s, TIME, m -> m.group(1) + time(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))));
        s = each(s, DATE, m -> {
            int d = Integer.parseInt(m.group(2));
            String mo = m.group(3) != null ? m.group(3) : m.group(5), y = m.group(3) != null ? m.group(4) : m.group(6);
            int mon = Integer.parseInt(mo);
            if (d < 1 || d > 31 || mon < 1 || mon > 12) return null;
            return m.group(1) + words(d, true) + " " + MONTHS[mon] + (y == null ? "" : " " + year(y));
        });
        s = each(s, RANGE, m -> words(Long.parseLong(m.group(1)), false) + " \u05E2\u05D3 " + words(Long.parseLong(m.group(2)), false));
        s = each(s, DEC, m -> words(Long.parseLong(m.group(1)), false) + " \u05E0\u05E7\u05D5\u05D3\u05D4 " + digits(m.group(2)));
        s = each(s, NUM, m -> {
            String pre = m.group(1) == null ? "" : m.group(1);
            long v = Long.parseLong(num(m.group(2)));
            String nounRaw = m.group(3) == null ? "" : m.group(3);
            String noun = nounRaw.trim();
            String bare = noun.replaceAll("^[\u05D5\u05DC\u05D1\u05D4\u05DE\u05DB\u05E9]{1,2}(?=\\p{L}{3,})", "");
            boolean masc = MASC.contains(noun) || MASC.contains(bare);
            boolean isNoun = !noun.isEmpty() && noun.matches("[\\p{IsHebrew}'\u05F3\"\u05F4]+");
            if (isNoun && v == 1) return pre + noun + " " + (masc ? "\u05D0\u05D7\u05D3" : "\u05D0\u05D7\u05EA");
            if (isNoun && v == 2) return pre + (masc ? "\u05E9\u05E0\u05D9" : "\u05E9\u05EA\u05D9") + " " + noun;
            return pre + words(v, masc) + nounRaw;
        });
        return s;
    }
}
