package com.clientcaller.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.EditText;

import java.util.Calendar;

/**
 * The opening and closing of a follow-up message: "\u05D1\u05D5\u05E7\u05E8 \u05D8\u05D5\u05D1 <name>," by the hour, and "\u05D4\u05DE\u05E9\u05DA \u05D9\u05D5\u05DD \u05D8\u05D5\u05D1" at the end \u2013
 * with the day's occasion (a holiday, Shabbat, a fast day, a day of national mourning). Only in the first message
 * to that person on that day; later messages that day go without them.
 */
final class Greet {
    private Greet() { }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("greet", Context.MODE_PRIVATE); }

    /** A phone number (its last 9 digits) or an e-mail address. */
    static String key(String phoneOrMail) {
        String s = phoneOrMail == null ? "" : phoneOrMail.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.contains("@")) return s;
        String d = s.replaceAll("[^0-9]", "");
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    private static String today() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
    }

    /** True when nothing was sent to this person yet today. */
    static boolean first(Context c, String phoneOrMail) {
        String k = key(phoneOrMail);
        return k.isEmpty() || !today().equals(prefs(c).getString(k, ""));
    }

    /** Remembers that this person got a message today. */
    static void mark(Context c, String phoneOrMail) {
        String k = key(phoneOrMail);
        if (!k.isEmpty()) prefs(c).edit().putString(k, today()).apply();
    }

    // ------------------------------------------------------------------ the day

    /** What today is: the opening word instead of the hour's greeting (null = by the hour), the closing, and whether it is a sad day. */
    static final class Day {
        String open;
        String close;
        boolean sad;
    }

    static Day day() {
        Calendar now = Calendar.getInstance();
        Day d = occasion(now);
        // days of fasting and mourning begin the evening before
        if (now.get(Calendar.HOUR_OF_DAY) >= 18) {
            Calendar tm = (Calendar) now.clone();
            tm.add(Calendar.DAY_OF_MONTH, 1);
            Day n = occasion(tm);
            if (n.sad) d = n;
        }
        return d;
    }

    /** The occasion of a civil day by the Hebrew calendar (Israel). */
    static Day occasion(Calendar when) {
        Day r = new Day();
        android.icu.util.HebrewCalendar h = new android.icu.util.HebrewCalendar();
        h.setTimeInMillis(when.getTimeInMillis());
        int m = h.get(android.icu.util.HebrewCalendar.MONTH), d = h.get(android.icu.util.HebrewCalendar.DAY_OF_MONTH);
        int dow = when.get(Calendar.DAY_OF_WEEK);   // 1 = Sunday \u2026 7 = Saturday
        final int TISHREI = android.icu.util.HebrewCalendar.TISHRI, KISLEV = android.icu.util.HebrewCalendar.KISLEV,
                TEVET = android.icu.util.HebrewCalendar.TEVET, SHEVAT = android.icu.util.HebrewCalendar.SHEVAT,
                ADAR = android.icu.util.HebrewCalendar.ADAR, NISAN = android.icu.util.HebrewCalendar.NISAN,
                IYAR = android.icu.util.HebrewCalendar.IYAR, SIVAN = android.icu.util.HebrewCalendar.SIVAN,
                TAMMUZ = android.icu.util.HebrewCalendar.TAMUZ, AV = android.icu.util.HebrewCalendar.AV,
                ELUL = android.icu.util.HebrewCalendar.ELUL;
        // sad days first: Tisha B'Av, Holocaust Remembrance Day, Memorial Day
        if (m == AV && ((d == 9 && dow != 7) || (d == 10 && dow == 1))) { r.open = "\u05E9\u05DC\u05D5\u05DD"; r.close = "\u05E6\u05D5\u05DD \u05DE\u05D5\u05E2\u05D9\u05DC"; r.sad = true; return r; }
        if (m == NISAN && ((d == 27 && dow != 6 && dow != 1) || (d == 26 && dow == 5) || (d == 28 && dow == 2))) {
            r.open = "\u05E9\u05DC\u05D5\u05DD"; r.close = "\u05D9\u05D4\u05D9 \u05D6\u05DB\u05E8\u05DD \u05D1\u05E8\u05D5\u05DA"; r.sad = true; return r;
        }
        if (m == IYAR && d <= 7) {
            int dow5 = ((dow - 1 + (5 - d)) % 7 + 7) % 7 + 1;   // the weekday of 5 Iyar
            int atz = dow5 == 6 ? 4 : dow5 == 7 ? 3 : dow5 == 2 ? 6 : 5;
            if (d == atz - 1) { r.open = "\u05E9\u05DC\u05D5\u05DD"; r.close = "\u05D9\u05D4\u05D9 \u05D6\u05DB\u05E8\u05DD \u05E9\u05DC \u05D4\u05E0\u05D5\u05E4\u05DC\u05D9\u05DD \u05D1\u05E8\u05D5\u05DA"; r.sad = true; return r; }
            if (d == atz) { r.close = "\u05D7\u05D2 \u05E2\u05E6\u05DE\u05D0\u05D5\u05EA \u05E9\u05DE\u05D7"; return r; }
        }
        // Yom Kippur and the Days of Awe
        if (m == TISHREI && d == 10) { r.open = "\u05E9\u05DC\u05D5\u05DD"; r.close = "\u05D2\u05DE\u05E8 \u05D7\u05EA\u05D9\u05DE\u05D4 \u05D8\u05D5\u05D1\u05D4"; r.sad = true; return r; }
        if (m == TISHREI && d == 9) { r.close = "\u05D2\u05DE\u05E8 \u05D7\u05EA\u05D9\u05DE\u05D4 \u05D8\u05D5\u05D1\u05D4 \u05D5\u05E6\u05D5\u05DD \u05E7\u05DC"; return r; }
        // the minor fasts
        if ((m == TISHREI && ((d == 3 && dow != 7) || (d == 4 && dow == 1)))
                || (m == TEVET && d == 10)
                || (m == TAMMUZ && ((d == 17 && dow != 7) || (d == 18 && dow == 1)))
                || (m == ADAR && ((d == 13 && dow != 7) || (d == 11 && dow == 5)))) {
            r.close = "\u05E6\u05D5\u05DD \u05E7\u05DC"; return r;
        }
        if ((m == ELUL && d == 29) || (m == TISHREI && d <= 2)) { r.close = "\u05E9\u05E0\u05D4 \u05D8\u05D5\u05D1\u05D4 \u05D5\u05D7\u05D2 \u05E9\u05DE\u05D7"; return r; }
        if (m == TISHREI && d <= 8) { r.close = "\u05D2\u05DE\u05E8 \u05D7\u05EA\u05D9\u05DE\u05D4 \u05D8\u05D5\u05D1\u05D4"; return r; }
        // the festivals (and their eves)
        if (m == TISHREI && (d == 14 || d == 15 || d == 21 || d == 22)) { r.close = "\u05D7\u05D2 \u05E9\u05DE\u05D7"; return r; }
        if (m == TISHREI && d >= 16 && d <= 20) { r.close = "\u05DE\u05D5\u05E2\u05D3\u05D9\u05DD \u05DC\u05E9\u05DE\u05D7\u05D4"; return r; }
        if (m == NISAN && (d == 14 || d == 15 || d == 20 || d == 21)) { r.close = "\u05D7\u05D2 \u05E9\u05DE\u05D7"; return r; }
        if (m == NISAN && d >= 16 && d <= 19) { r.close = "\u05DE\u05D5\u05E2\u05D3\u05D9\u05DD \u05DC\u05E9\u05DE\u05D7\u05D4"; return r; }
        if (m == SIVAN && (d == 5 || d == 6)) { r.close = "\u05D7\u05D2 \u05E9\u05DE\u05D7"; return r; }
        if (m == ADAR && (d == 14 || d == 15)) { r.close = "\u05E4\u05D5\u05E8\u05D9\u05DD \u05E9\u05DE\u05D7"; return r; }
        if (m == SHEVAT && d == 15) { r.close = "\u05D8\"\u05D5 \u05D1\u05E9\u05D1\u05D8 \u05E9\u05DE\u05D7"; return r; }
        if (m == IYAR && d == 28) { r.close = "\u05D9\u05D5\u05DD \u05D9\u05E8\u05D5\u05E9\u05DC\u05D9\u05DD \u05E9\u05DE\u05D7"; return r; }
        if (m == IYAR && d == 18) { r.close = "\u05DC\"\u05D2 \u05D1\u05E2\u05D5\u05DE\u05E8 \u05E9\u05DE\u05D7"; return r; }
        if (m == KISLEV && d >= 25) { r.close = "\u05D7\u05E0\u05D5\u05DB\u05D4 \u05E9\u05DE\u05D7"; return r; }
        if (m == TEVET) {
            android.icu.util.HebrewCalendar k = (android.icu.util.HebrewCalendar) h.clone();
            k.add(android.icu.util.HebrewCalendar.DAY_OF_MONTH, -d);   // the last day of Kislev
            int inTevet = 8 - (k.get(android.icu.util.HebrewCalendar.DAY_OF_MONTH) - 24);
            if (d <= inTevet) { r.close = "\u05D7\u05E0\u05D5\u05DB\u05D4 \u05E9\u05DE\u05D7"; return r; }
        }
        return r;
    }

    // ------------------------------------------------------------------ the words

    // ------------------------------------------------------------------ the name to greet

    /** Words that describe a role or a place, not the person: the name ends before them. */
    private static final String[] ROLE = {
            "\u05DE\u05E0\u05D4\u05DC", "\u05DE\u05E0\u05D4\u05DC\u05EA", "\u05DE\u05E0\u05D4\u05DC\u05D9", "\u05EA\u05D9\u05E7", "\u05EA\u05D9\u05E7\u05D9", "\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA", "\u05D0\u05D7\u05E8\u05D0\u05D9", "\u05D0\u05D7\u05E8\u05D0\u05D9\u05EA", "\u05E8\u05DB\u05D6", "\u05E8\u05DB\u05D6\u05EA", "\u05DE\u05D6\u05DB\u05D9\u05E8", "\u05DE\u05D6\u05DB\u05D9\u05E8\u05D4", "\u05DE\u05D6\u05DB\u05D9\u05E8\u05D5\u05EA",
            "\u05D4\u05E0\u05D4\u05DC\u05EA", "\u05D4\u05E0\u05D4\u05DC\u05D4", "\u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA", "\u05D7\u05E9\u05D1", "\u05D7\u05E9\u05D1\u05EA", "\u05D8\u05DB\u05E0\u05D0\u05D9", "\u05D8\u05DB\u05E0\u05D0\u05D9\u05EA", "\u05E1\u05E4\u05E7", "\u05DE\u05D7\u05DC\u05E7\u05EA", "\u05DE\u05D7\u05DC\u05E7\u05D4", "\u05DE\u05E9\u05E8\u05D3", "\u05DE\u05E9\u05E8\u05D3\u05D9", "\u05E6\u05D5\u05D5\u05EA",
            "\u05E9\u05D9\u05E8\u05D5\u05EA", "\u05DE\u05DB\u05D9\u05E8\u05D5\u05EA", "\u05E8\u05DB\u05E9", "\u05E8\u05D0\u05E9", "\u05E1\u05D2\u05DF", "\u05E1\u05D2\u05E0\u05D9\u05EA", "\u05D9\u05D5\"\u05E8", "\u05D9\u05D5\u05E8", "\u05DE\u05E0\u05DB\"\u05DC", "\u05DE\u05E0\u05DB\u05DC", "\u05E1\u05DE\u05E0\u05DB\"\u05DC", "\u05E7\u05D1\"\u05D8", "\u05D0\u05D1", "\u05DE\u05D7\u05E1\u05DF",
            "\u05D2\u05D6\u05D1\u05E8", "\u05D2\u05D6\u05D1\u05E8\u05D9\u05EA", "\u05D2\u05D6\u05D1\u05E8\u05D5\u05EA", "\u05E0\u05E6\u05D9\u05D2", "\u05E0\u05E6\u05D9\u05D2\u05EA", "\u05E0\u05E6\u05D9\u05D2\u05D4", "\u05DE\u05EA\u05D0\u05DD", "\u05DE\u05EA\u05D0\u05DE\u05EA", "\u05E2\u05D5\u05D1\u05D3", "\u05E2\u05D5\u05D1\u05D3\u05EA", "\u05D1\u05D9\u05EA", "\u05E7\u05D9\u05D1\u05D5\u05E5", "\u05DE\u05D5\u05E7\u05D3",
            "\u05DE\u05E8\u05DB\u05D6\u05D9\u05D4", "\u05DE\u05E8\u05DB\u05D6\u05D9\u05D9\u05D4", "\u05E7\u05D1\u05DC\u05D4", "\u05D3\u05DC\u05E4\u05E7", "\u05E4\u05E7\u05D9\u05D3", "\u05E4\u05E7\u05D9\u05D3\u05D4", "\u05D9\u05D5\u05E2\u05E5", "\u05D9\u05D5\u05E2\u05E6\u05EA", "\u05DE\u05D4\u05E0\u05D3\u05E1", "\u05DE\u05D4\u05E0\u05D3\u05E1\u05EA", "\u05D0\u05D3\u05E8\u05D9\u05DB\u05DC", "\u05D0\u05D3\u05E8\u05D9\u05DB\u05DC\u05D9\u05EA",
            "\u05D3\"\u05E8", "\u05E2\u05D5\"\u05D3", "\u05E8\u05D5\"\u05D7", "\u05E4\u05E8\u05D5\u05E4'", "\u05D2\u05D1'", "\u05DE\u05E8", "\u05D4\u05D2\u05D1'", "\u05E9\u05DC", "\u05DE-", "\u05D0\u05E6\u05DC", "\u05D1\u05E2\u05DC\u05D9\u05DD", "\u05E9\u05D5\u05EA\u05E3", "\u05E9\u05D5\u05EA\u05E4\u05D4", "\u05DE\u05E0\u05D4\u05DC\u05DF",
            "manager", "mgr", "ceo", "cto", "cfo", "it", "office", "admin", "accounts", "sales", "support", "dr", "mr", "mrs", "ms"};
    /** Words that say it is a company, not a person: no name in the greeting. */
    private static final int STRONG = 5;   // the first ones mark a company anywhere in the name; the others only as its first word
    private static final String[] COMPANY = {"\u05D1\u05E2\"\u05DE", "\u05D1\u05E2\u05DE", "ltd", "inc", "\u05D7\u05D1\u05E8\u05EA", "\u05DE\u05E2\u05E8\u05DB\u05D5\u05EA", "\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA", "\u05E9\u05D9\u05E8\u05D5\u05EA\u05D9", "\u05D8\u05DB\u05E0\u05D5\u05DC\u05D5\u05D2\u05D9\u05D5\u05EA", "\u05DE\u05D7\u05E9\u05D1\u05D9\u05DD",
            "\u05EA\u05E2\u05E9\u05D9\u05D5\u05EA", "ltd", "inc", "group", "systems", "solutions", "technologies"};
    /** Common first names \u2013 to tell "\u05DB\u05D4\u05DF \u05D9\u05D5\u05E1\u05D9" from "\u05D9\u05D5\u05E1\u05D9 \u05DB\u05D4\u05DF". */
    private static final java.util.Set<String> FIRST = new java.util.HashSet<>(java.util.Arrays.asList((
            "\u05D0\u05D1\u05D9 \u05D0\u05D1\u05E8\u05D4\u05DD \u05D0\u05D1\u05E0\u05E8 \u05D0\u05D1\u05D9\u05D1 \u05D0\u05D1\u05D9\u05D8\u05DC \u05D0\u05D1\u05D9\u05D2\u05D9\u05DC \u05D0\u05D1\u05D9\u05E9\u05D9 \u05D0\u05D1\u05D9\u05D4 \u05D0\u05D3\u05DD \u05D0\u05D3\u05E8 \u05D0\u05D4\u05D5\u05D3 \u05D0\u05D4\u05E8\u05D5\u05DF \u05D0\u05D5\u05D3\u05D9 \u05D0\u05D5\u05D3\u05DC\u05D9\u05D4 \u05D0\u05D5\u05D3\u05D9\u05D4 \u05D0\u05D5\u05E8 \u05D0\u05D5\u05E8\u05D9 \u05D0\u05D5\u05E8\u05D9\u05D4 \u05D0\u05D5\u05E8\u05D9\u05EA \u05D0\u05D5\u05E8\u05DF \u05D0\u05D5\u05E8\u05E0\u05D4 "
            + "\u05D0\u05D5\u05E9\u05E8\u05EA \u05D0\u05D7\u05D9\u05D4 \u05D0\u05D9\u05DC \u05D0\u05D9\u05D9\u05DC \u05D0\u05D9\u05D9\u05DC\u05EA \u05D0\u05D9\u05EA\u05D9 \u05D0\u05D9\u05EA\u05DF \u05D0\u05DC\u05D5\u05DF \u05D0\u05DC\u05D5\u05E0\u05D4 \u05D0\u05DC\u05D9 \u05D0\u05DC\u05D9\u05D4\u05D5 \u05D0\u05DC\u05D9\u05D4 \u05D0\u05DC\u05D9\u05E0\u05D5\u05E8 \u05D0\u05DC\u05D9\u05E2\u05D6\u05E8 \u05D0\u05DC\u05D9\u05E8\u05DF \u05D0\u05DC\u05E2\u05D3 \u05D0\u05DE\u05D9\u05E8 \u05D0\u05DE\u05E0\u05D5\u05DF \u05D0\u05E1\u05E0\u05EA \u05D0\u05E1\u05E3 \u05D0\u05E4\u05E8\u05EA \u05D0\u05E8\u05D6 "
            + "\u05D0\u05E8\u05D9\u05D0\u05DC \u05D0\u05E8\u05D9\u05D4 \u05D0\u05EA\u05D9 \u05D1\u05D5\u05E2\u05D6 \u05D1\u05DF \u05D1\u05E8\u05E7 \u05D1\u05EA\u05D9\u05D4 \u05D2\u05D0\u05D9\u05D4 \u05D2\u05D1\u05D9 \u05D2\u05D1\u05E8\u05D9\u05D0\u05DC \u05D2\u05D3\u05D9 \u05D2\u05D9\u05D0 \u05D2\u05D9\u05DC \u05D2\u05D9\u05DC\u05D4 \u05D2\u05DC\u05E2\u05D3 \u05D2\u05DC\u05D9\u05EA \u05D2\u05DC \u05D2\u05DC\u05D9\u05D4 \u05D3\u05D1 \u05D3\u05D1\u05D5\u05E8\u05D4 \u05D3\u05D1\u05D9 \u05D3\u05D5\u05D3 \u05D3\u05D5\u05D3\u05D9 \u05D3\u05D5\u05E8\u05D5\u05DF \u05D3\u05D5\u05E8\u05D9\u05EA "
            + "\u05D3\u05E0\u05D4 \u05D3\u05E0\u05D9 \u05D3\u05E0\u05D9\u05D0\u05DC \u05D3\u05E0\u05D9\u05D0\u05DC\u05D4 \u05D3\u05E0\u05D9\u05EA \u05D3\u05E4\u05E0\u05D4 \u05D3\u05E7\u05DC \u05D4\u05D3\u05E1 \u05D4\u05D3\u05E8 \u05D4\u05D9\u05DC\u05D4 \u05D4\u05DC\u05DC \u05D4\u05E8\u05D0\u05DC \u05D5\u05D9\u05E7\u05D9 \u05D6\u05D0\u05D1 \u05D6\u05D4\u05D1\u05D4 \u05D6\u05D9\u05D5 \u05D7\u05D2\u05D9\u05EA \u05D7\u05D5\u05D4 \u05D7\u05D9\u05D9\u05DD \u05D7\u05DF \u05D7\u05E0\u05D4 \u05D7\u05E0\u05D9 \u05D8\u05DC \u05D8\u05DC\u05D9 \u05D8\u05DC\u05D9\u05D4 \u05D8\u05D5\u05D1\u05D4 "
            + "\u05D9\u05D0\u05D9\u05E8 \u05D9\u05D2\u05D0\u05DC \u05D9\u05D4\u05D5\u05D3\u05D4 \u05D9\u05D4\u05D5\u05E0\u05EA\u05DF \u05D9\u05D5\u05D1\u05DC \u05D9\u05D5\u05D0\u05D1 \u05D9\u05D5\u05D0\u05DC \u05D9\u05D5\u05D2\u05D1 \u05D9\u05D5\u05E0\u05D9 \u05D9\u05D5\u05E0\u05EA\u05DF \u05D9\u05D5\u05E1\u05D9 \u05D9\u05D5\u05E1\u05E3 \u05D9\u05E2\u05DC \u05D9\u05E2\u05E7\u05D1 \u05D9\u05E4\u05D9\u05EA \u05D9\u05E6\u05D7\u05E7 \u05D9\u05E8\u05D3\u05DF \u05D9\u05E8\u05D5\u05DF \u05D9\u05E9\u05E8\u05D0\u05DC \u05DB\u05E0\u05E8\u05EA \u05DB\u05E8\u05DE\u05D9\u05EA \u05DB\u05E8\u05DE\u05DC \u05DC\u05D0\u05D4 "
            + "\u05DC\u05D9\u05D0\u05D5\u05E8 \u05DC\u05D9\u05D0\u05D5\u05E8\u05D4 \u05DC\u05D9\u05D0\u05EA \u05DC\u05D9 \u05DC\u05D9\u05DC\u05DA \u05DC\u05D9\u05DE\u05D5\u05E8 \u05DC\u05D9\u05E8\u05D5\u05DF \u05DE\u05D0\u05D9\u05E8 \u05DE\u05D0\u05D9\u05D4 \u05DE\u05D5\u05D8\u05D9 \u05DE\u05D5\u05E8 \u05DE\u05D5\u05E8\u05DF \u05DE\u05D5\u05E8\u05D9\u05EA \u05DE\u05D9\u05DB\u05D0\u05DC \u05DE\u05D9\u05DB\u05DC \u05DE\u05D9\u05E8\u05D1 \u05DE\u05D9\u05E8\u05D9 \u05DE\u05DC\u05DB\u05D4 \u05DE\u05E0\u05D7\u05DD \u05DE\u05E9\u05D4 \u05DE\u05EA\u05DF \u05E0\u05D2\u05D4 \u05E0\u05D3\u05D1 \u05E0\u05D5\u05D9 "
            + "\u05E0\u05D5\u05E2\u05D4 \u05E0\u05D5\u05E2\u05DD \u05E0\u05D7\u05D5\u05DD \u05E0\u05D8\u05E2 \u05E0\u05D9\u05E8 \u05E0\u05D9\u05E8\u05D9\u05EA \u05E0\u05E2\u05DE\u05D4 \u05E0\u05E2\u05DE\u05D9 \u05E0\u05EA\u05DF \u05E1\u05D9\u05D2\u05DC \u05E1\u05D9\u05D5\u05DF \u05E1\u05DE\u05D3\u05E8 \u05E1\u05E4\u05D9\u05E8 \u05E2\u05D3\u05D9 \u05E2\u05D3\u05DF \u05E2\u05D5\u05D3\u05D3 \u05E2\u05D5\u05D6 \u05E2\u05D5\u05DE\u05E8 \u05E2\u05D5\u05E4\u05E8 \u05E2\u05D5\u05E4\u05E8\u05D4 \u05E2\u05D6\u05E8\u05D0 \u05E2\u05D9\u05D3\u05D5 \u05E2\u05D9\u05D3\u05D9\u05EA \u05E2\u05D9\u05E0\u05D1 "
            + "\u05E2\u05D9\u05E0\u05EA \u05E2\u05DE\u05D9\u05EA \u05E2\u05DE\u05E8\u05D9 \u05E2\u05E0\u05D1\u05DC \u05E2\u05E0\u05EA \u05E2\u05E8\u05DF \u05E4\u05D6\u05D9\u05EA \u05E4\u05E0\u05D9\u05E0\u05D4 \u05E6\u05D1\u05D9\u05E7\u05D4 \u05E6\u05D1\u05D9 \u05E6\u05D9\u05E4\u05D9 \u05E6\u05D7\u05D9 \u05E7\u05D5\u05D1\u05D9 \u05E7\u05E8\u05DF \u05E8\u05D1\u05E7\u05D4 \u05E8\u05D5\u05E2\u05D9 \u05E8\u05D5\u05DF \u05E8\u05D5\u05E0\u05D4 \u05E8\u05D5\u05E0\u05D9 \u05E8\u05D5\u05E0\u05D9\u05EA \u05E8\u05D6 \u05E8\u05D7\u05DC \u05E8\u05D9\u05E0\u05D4 \u05E8\u05DE\u05D9 \u05E8\u05DF \u05E8\u05E0\u05D9 "
            + "\u05E8\u05E2\u05D5\u05EA \u05E8\u05E4\u05D0\u05DC \u05E8\u05E4\u05D9 \u05E9\u05D2\u05D9\u05D0 \u05E9\u05D7\u05E8 \u05E9\u05D9 \u05E9\u05D9\u05E8\u05D4 \u05E9\u05D9\u05E8\u05D9 \u05E9\u05DC\u05D5\u05DD \u05E9\u05DC\u05D5\u05DE\u05D9 \u05E9\u05DC\u05DE\u05D4 \u05E9\u05DE\u05D5\u05D0\u05DC \u05E9\u05DE\u05E2\u05D5\u05DF \u05E9\u05E0\u05D9 \u05E9\u05E7\u05D3 \u05E9\u05E8\u05D4 \u05E9\u05E8\u05D5\u05DF \u05E9\u05E8\u05D9\u05EA \u05EA\u05D0\u05D9\u05E8 \u05EA\u05D5\u05DD \u05EA\u05D5\u05DE\u05E8 \u05EA\u05DE\u05E8 \u05EA\u05DE\u05D9 "
            + "\u05E8\u05D5\u05E0\u05D9 \u05E8\u05D5\u05E0\u05DF \u05D0\u05E1\u05D9 \u05E9\u05D5\u05E7\u05D9 \u05DE\u05D5\u05E9\u05D9\u05E7 \u05D1\u05E0\u05D9 \u05E9\u05E9\u05D5\u05DF \u05E6\u05D9\u05D5\u05DF \u05D3\u05D5\u05E8\u05D9\u05DF \u05E0\u05D8\u05DC\u05D9 \u05D0\u05E0\u05D4 \u05DE\u05E8\u05D9\u05E0\u05D4 \u05D0\u05D5\u05DC\u05D2\u05D4 \u05E1\u05D1\u05D8\u05DC\u05E0\u05D4 \u05D5\u05DC\u05D3\u05D9 \u05D0\u05DC\u05DB\u05E1 \u05D3\u05D9\u05DE\u05D4 \u05E1\u05E8\u05D2\u05D9\u05D9 ").split(" ")));

    private static SharedPreferences names(Context c) { return c.getSharedPreferences("greet_names", Context.MODE_PRIVATE); }

    /** The name to put in the greeting: the one you corrected for this person before, or the first name found in the name field. */
    static String nameFor(Context c, String phoneOrMail, String raw) {
        String k = key(phoneOrMail);
        if (!k.isEmpty() && names(c).contains(k)) return names(c).getString(k, "");
        return firstName(raw);
    }

    /** "\u05D9\u05D5\u05E1\u05D9 \u05DE\u05E0\u05D4\u05DC \u05EA\u05D9\u05E7 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA" \u2192 "\u05D9\u05D5\u05E1\u05D9"; "\u05DB\u05D4\u05DF \u05D9\u05D5\u05E1\u05D9" \u2192 "\u05D9\u05D5\u05E1\u05D9"; "Yossi Cohen - CFO" \u2192 "Yossi"; a company or a number \u2192 "". */
    static String firstName(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty() || s.matches(".*\\d.*") || s.contains("@")) return "";
        String[] tok = s.toLowerCase(java.util.Locale.ROOT).split("[\\s,()]+");
        for (int i = 0; i < tok.length; i++)
            for (int j = 0; j < COMPANY.length; j++)
                if (tok[i].equals(COMPANY[j]) && (j < STRONG || i == 0)) return "";   // "\u2026 \u05D1\u05E2"\u05DE", or a name that starts "\u05D7\u05D1\u05E8\u05EA / \u05DE\u05E2\u05E8\u05DB\u05D5\u05EA \u2026"
        s = s.split("\\s[-\u2013\u2014|/]\\s|[(,;|/]|\\s[-\u2013\u2014]|[-\u2013\u2014]\\s")[0].trim();   // the name ends at a dash, bracket, comma\u2026
        String[] w = s.split("\\s+");
        java.util.List<String> name = new java.util.ArrayList<>();
        outer:
        for (String x : w) {
            String lx = x.toLowerCase(java.util.Locale.ROOT).replaceAll("[.:]$", "");
            for (String r : ROLE) if (lx.equals(r)) { if (name.isEmpty()) continue outer; break outer; }
            if (lx.startsWith("\u05D4") && lx.length() > 3) for (String r : ROLE) if (lx.equals("\u05D4" + r)) break outer;   // "\u05D4\u05DE\u05E0\u05D4\u05DC"
            name.add(x);
        }
        if (name.isEmpty()) return "";
        if (name.size() >= 2 && !FIRST.contains(name.get(0)) && FIRST.contains(name.get(1))) return name.get(1);   // family name first
        return name.get(0);
    }

    /** Remembers the name as you wrote it in the greeting (when you changed it), for the next times. */
    static void learn(Context c, String phoneOrMail, String raw, String sent) {
        String k = key(phoneOrMail);
        if (k.isEmpty() || sent == null) return;
        String line = sent.trim().split("\n", 2)[0].trim();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(\u05D1\u05D5\u05E7\u05E8 \u05D8\u05D5\u05D1|\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD \u05D8\u05D5\u05D1\u05D9\u05DD|\u05D0\u05D7\u05E8 \u05E6\u05D4\u05E8\u05D9\u05D9\u05DD \u05D8\u05D5\u05D1\u05D9\u05DD|\u05D0\u05D7\u05E8 \u05D4\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD \u05D8\u05D5\u05D1\u05D9\u05DD|\u05E2\u05E8\u05D1 \u05D8\u05D5\u05D1|\u05DC\u05D9\u05DC\u05D4 \u05D8\u05D5\u05D1|\u05E9\u05DC\u05D5\u05DD|\u05D4\u05D9\u05D9)\\s*([^,!.?]{0,30})(?:[,!].*)?$").matcher(line);
        if (!m.find()) return;
        String n = m.group(2).trim();
        if (n.split("\\s+").length > 3) return;
        if (n.equals(nameFor(c, phoneOrMail, raw))) return;
        if (n.equals(firstName(raw))) names(c).edit().remove(k).apply();
        else names(c).edit().putString(k, n).apply();
    }

    /** After sending: learns the name you used and remembers that this person got a message today. */
    static void sent(Context c, String phoneOrMail, String raw, String text) {
        learn(c, phoneOrMail, raw, text);
        mark(c, phoneOrMail);
    }

    /**
     * Text typed or dictated (keyboard microphone) after the closing greeting moves up into the body,
     * so the closing stays last. Waits until the keyboard commits the words.
     */
    private static final class KeepClosingLast implements android.text.TextWatcher {
        private final EditText ed;
        private boolean busy;
        KeepClosingLast(EditText ed) { this.ed = ed; }
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void afterTextChanged(android.text.Editable e) {
            if (busy) return;
            String[] g = APPLIED.get(ed);
            if (g == null || g[1].trim().isEmpty()) return;
            if (android.view.inputmethod.BaseInputConnection.getComposingSpanStart(e) >= 0) return;   // still being typed / spoken
            String s = e.toString(), bye = g[1].trim();
            int i = s.lastIndexOf(bye);
            if (i < 0) return;
            String extra = s.substring(i + bye.length());
            if (extra.trim().isEmpty()) return;
            String body = s.substring(0, i).replaceAll("\\s+$", "");
            String add = extra.trim();
            String sep = body.isEmpty() || body.endsWith(",") && body.indexOf('\n') < 0 ? "\n" : body.endsWith("\n") ? "" : " ";
            String out = body + sep + add + g[1];
            busy = true;
            try {
                ed.post(() -> {
                    try {
                        ed.setText(out);
                        ed.setSelection(Math.min(out.length(), body.length() + sep.length() + add.length()));
                    } finally { busy = false; }
                });
            } catch (Exception x) { busy = false; }
        }
    }

    /**
     * Puts dictated (or added) text in the body of the message: before the closing greeting, never after it.
     * Without a greeting \u2013 at the cursor, or at the end.
     */
    static void insert(EditText ed, String said) {
        if (said == null || said.trim().isEmpty()) return;
        said = said.trim();
        String s = ed.getText().toString();
        String[] g = APPLIED.get(ed);
        int at;
        if (g != null && !g[1].isEmpty() && s.endsWith(g[1])) at = s.length() - g[1].length();   // before the closing
        else {
            int c = ed.getSelectionEnd();
            at = c > 0 && c < s.length() ? c : s.length();
        }
        String before = s.substring(0, at), after = s.substring(at);
        String sep = before.isEmpty() || before.endsWith("\n") || before.endsWith(" ") ? "" : " ";
        String tail = after.isEmpty() || after.startsWith("\n") || after.startsWith(" ") ? "" : " ";
        ed.setText(before + sep + said + tail + after);
        ed.setSelection(Math.min(ed.getText().length(), before.length() + sep.length() + said.length()));
    }

    /** "\u05D1\u05D5\u05E7\u05E8 \u05D8\u05D5\u05D1 \u05D9\u05D5\u05E1\u05D9," \u2013 by the hour, or the day's word. */
    static String hello(String name) {
        Day dy = day();
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String g = dy.open != null ? dy.open
                : hr >= 5 && hr < 12 ? "\u05D1\u05D5\u05E7\u05E8 \u05D8\u05D5\u05D1" : hr < 16 && hr >= 12 ? "\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD \u05D8\u05D5\u05D1\u05D9\u05DD"
                : hr >= 16 && hr < 18 ? "\u05D0\u05D7\u05E8 \u05E6\u05D4\u05E8\u05D9\u05D9\u05DD \u05D8\u05D5\u05D1\u05D9\u05DD" : hr >= 18 && hr < 22 ? "\u05E2\u05E8\u05D1 \u05D8\u05D5\u05D1" : "\u05E9\u05DC\u05D5\u05DD";
        String n = name == null ? "" : name.trim();
        return g + (n.isEmpty() ? "" : " " + n) + ",";
    }

    /** "\u05D4\u05DE\u05E9\u05DA \u05D9\u05D5\u05DD \u05D8\u05D5\u05D1" \u2013 with the holiday, Shabbat or the right words on a sad day. */
    static String bye() {
        Day dy = day();
        Calendar now = Calendar.getInstance();
        int hr = now.get(Calendar.HOUR_OF_DAY), dow = now.get(Calendar.DAY_OF_WEEK);
        if (dy.sad) return dy.close;
        String base = hr >= 18 || hr < 5 ? "\u05E2\u05E8\u05D1 \u05D8\u05D5\u05D1" : "\u05D4\u05DE\u05E9\u05DA \u05D9\u05D5\u05DD \u05D8\u05D5\u05D1";
        if (dow == 6) base = "\u05E9\u05D1\u05EA \u05E9\u05DC\u05D5\u05DD";
        else if (dow == 7) base = hr >= 17 ? "\u05E9\u05D1\u05D5\u05E2 \u05D8\u05D5\u05D1" : "\u05E9\u05D1\u05EA \u05E9\u05DC\u05D5\u05DD";
        if (dy.close == null) return base;
        if (dy.close.startsWith("\u05D7\u05D2 \u05E9\u05DE\u05D7") || dy.close.startsWith("\u05DE\u05D5\u05E2\u05D3\u05D9\u05DD") || dy.close.startsWith("\u05E9\u05E0\u05D4 \u05D8\u05D5\u05D1\u05D4"))
            return dow == 6 || dow == 7 ? "\u05E9\u05D1\u05EA \u05E9\u05DC\u05D5\u05DD \u05D5" + dy.close : dy.close;
        return base + " \u05D5" + dy.close;
    }

    /** The message with the opening and closing when it is the first one to this person today. */
    static String wrap(Context c, String phoneOrMail, String name, String body) {
        if (!first(c, phoneOrMail)) return body;
        return hello(nameFor(c, phoneOrMail, name)) + "\n" + body.trim() + "\n\n" + bye();
    }

    /**
     * Puts the opening and closing in an editor for this person (taking out those put there for someone else before).
     * The body is what the editor holds without them.
     */
    private static final java.util.Map<EditText, String[]> APPLIED = new java.util.WeakHashMap<>();

    static void apply(Context c, EditText ed, String phoneOrMail, String name) {
        String s = ed.getText().toString();
        Object tag = APPLIED.get(ed);
        if (tag instanceof String[]) {
            String[] old = (String[]) tag;
            if (!old[0].isEmpty() && s.startsWith(old[0])) s = s.substring(old[0].length());
            if (!old[1].isEmpty() && s.endsWith(old[1])) s = s.substring(0, s.length() - old[1].length());
        }
        String h = "", b = "";
        if (first(c, phoneOrMail)) { h = hello(nameFor(c, phoneOrMail, name)) + "\n"; b = "\n\n" + bye(); }
        String body = s.replaceAll("\\s+$", "");
        boolean watched = APPLIED.containsKey(ed);
        ed.setText(h + body + b);
        APPLIED.put(ed, new String[]{h, b});
        if (!watched) ed.addTextChangedListener(new KeepClosingLast(ed));
        ed.setSelection(Math.min(ed.getText().length(), h.length() + body.length()));
    }
}
