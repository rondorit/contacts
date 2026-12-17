package com.clientcaller.app;

import android.icu.util.HebrewCalendar;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jewish holidays and Hebrew-calendar days in free text ("\u05E0\u05E8 \u05E8\u05D0\u05E9\u05D5\u05DF \u05E9\u05DC \u05D7\u05E0\u05D5\u05DB\u05D4", "\u05E2\u05E8\u05D1 \u05E4\u05E1\u05D7", "\u05D9\u05D5\u05DD \u05D4\u05E2\u05E6\u05DE\u05D0\u05D5\u05EA")
 * -> the next date they fall on (Israel; the official moves of Yom HaAtzmaut, Yom HaZikaron, Yom HaShoah,
 * Tisha BeAv and Ta'anit Esther are applied).
 */
final class JewishDates {
    private JewishDates() { }

    static final class Hit {
        long day;          // local midnight
        int hour = 9;      // default hour when the text gives none
        String label = "";
        String iso = "";   // yyyy-MM-dd
    }

    private static final int TISHRI = HebrewCalendar.TISHRI, KISLEV = HebrewCalendar.KISLEV, SHEVAT = HebrewCalendar.SHEVAT,
            ADAR = HebrewCalendar.ADAR, NISAN = HebrewCalendar.NISAN, IYAR = HebrewCalendar.IYAR, SIVAN = HebrewCalendar.SIVAN,
            TAMUZ = HebrewCalendar.TAMUZ, AV = HebrewCalendar.AV;

    // regex (on text without quote marks), month, day, days to add, hour, rule
    private static final Object[][] DAYS = {
            {"\u05E2\u05E8\u05D1 \u05E8\u05D0\u05E9 \u05D4\u05E9\u05E0\u05D4", TISHRI, 1, -1, 9, ""},
            {"\u05E8\u05D0\u05E9 \u05D4\u05E9\u05E0\u05D4", TISHRI, 1, 0, 9, ""},
            {"\u05E2\u05E8\u05D1 (?:\u05D9\u05D5\u05DD )?\u05DB\u05D9\u05E4\u05D5\u05E8|\u05E2\u05E8\u05D1 \u05D9\u05D5\u05DD \u05D4\u05DB\u05D9\u05E4\u05D5\u05E8\u05D9\u05DD", TISHRI, 10, -1, 9, ""},
            {"\u05D9\u05D5\u05DD \u05D4\u05DB\u05D9\u05E4\u05D5\u05E8\u05D9\u05DD|(?:\u05D9\u05D5\u05DD )?\u05DB\u05D9\u05E4\u05D5\u05E8", TISHRI, 10, 0, 9, ""},
            {"\u05E2\u05E8\u05D1 \u05E1\u05D5\u05DB\u05D5\u05EA", TISHRI, 15, -1, 9, ""},
            {"\u05D4\u05D5\u05E9\u05E2\u05E0\u05D0 \u05E8\u05D1\u05D4", TISHRI, 21, 0, 9, ""},
            {"\u05E9\u05DE\u05D7\u05EA \u05EA\u05D5\u05E8\u05D4|\u05E9\u05DE\u05D9\u05E0\u05D9 \u05E2\u05E6\u05E8\u05EA", TISHRI, 22, 0, 9, ""},
            {"\u05E1\u05D5\u05DB\u05D5\u05EA", TISHRI, 15, 0, 9, ""},
            {"\u05D7\u05E0\u05D5\u05DB\u05D4", KISLEV, 25, 0, 9, ""},
            {"\u05D8\u05D5 \u05D1\u05E9\u05D1\u05D8", SHEVAT, 15, 0, 9, ""},
            {"\u05EA\u05E2\u05E0\u05D9\u05EA \u05D0\u05E1\u05EA\u05E8", ADAR, 13, 0, 9, "esther"},
            {"\u05E9\u05D5\u05E9\u05DF \u05E4\u05D5\u05E8\u05D9\u05DD", ADAR, 15, 0, 9, ""},
            {"\u05E4\u05D5\u05E8\u05D9\u05DD", ADAR, 14, 0, 9, ""},
            {"\u05DC\u05D9\u05DC \u05D4\u05E1\u05D3\u05E8|\u05E1\u05D3\u05E8 \u05E4\u05E1\u05D7|\u05E2\u05E8\u05D1 \u05E4\u05E1\u05D7", NISAN, 14, 0, 19, ""},
            {"\u05E9\u05D1\u05D9\u05E2\u05D9 \u05E9\u05DC \u05E4\u05E1\u05D7", NISAN, 21, 0, 9, ""},
            {"\u05E4\u05E1\u05D7", NISAN, 15, 0, 9, ""},
            {"\u05D9\u05D5\u05DD \u05D4\u05E9\u05D5\u05D0\u05D4", NISAN, 27, 0, 9, "shoah"},
            {"\u05D9\u05D5\u05DD \u05D4\u05D6\u05D9\u05DB\u05E8\u05D5\u05DF|\u05D9\u05D5\u05DD \u05D4\u05D6\u05DB\u05E8\u05D5\u05DF", IYAR, 5, -1, 9, "atzmaut"},
            {"\u05D9\u05D5\u05DD \u05D4\u05E2\u05E6\u05DE\u05D0\u05D5\u05EA", IYAR, 5, 0, 9, "atzmaut"},
            {"\u05DC\u05D2 \u05D1\u05E2\u05D5\u05DE\u05E8", IYAR, 18, 0, 9, ""},
            {"\u05D9\u05D5\u05DD \u05D9\u05E8\u05D5\u05E9\u05DC\u05D9\u05DD", IYAR, 28, 0, 9, ""},
            {"\u05E2\u05E8\u05D1 \u05E9\u05D1\u05D5\u05E2\u05D5\u05EA", SIVAN, 6, -1, 9, ""},
            {"\u05E9\u05D1\u05D5\u05E2\u05D5\u05EA", SIVAN, 6, 0, 9, ""},
            {"\u05D9\u05D6 \u05D1\u05EA\u05DE\u05D5\u05D6", TAMUZ, 17, 0, 9, "fast"},
            {"\u05EA\u05E9\u05E2\u05D4 \u05D1\u05D0\u05D1|\u05D8 \u05D1\u05D0\u05D1", AV, 9, 0, 9, "fast"},
            {"\u05D8\u05D5 \u05D1\u05D0\u05D1", AV, 15, 0, 9, ""}};

    private static final String[] ORD = {"\u05E8\u05D0\u05E9\u05D5\u05DF", "\u05E9\u05E0\u05D9", "\u05E9\u05DC\u05D9\u05E9\u05D9", "\u05E8\u05D1\u05D9\u05E2\u05D9", "\u05D7\u05DE\u05D9\u05E9\u05D9", "\u05E9\u05D9\u05E9\u05D9", "\u05E9\u05D1\u05D9\u05E2\u05D9", "\u05E9\u05DE\u05D9\u05E0\u05D9"};

    static String norm(String s) {
        return " " + (s == null ? "" : s).replaceAll("[\"\u05F4'\u05F3`]", "") + " ";
    }

    /** The first holiday named in the text, on its next date (today included), or null. */
    /** Today's Hebrew date ("\u05D7\u05F3 \u05D1\u05DB\u05E1\u05DC\u05D5 \u05EA\u05E9\u05E4\u05F4\u05D6"). */
    static String hebrewToday() {
        try {
            android.icu.util.ULocale he = new android.icu.util.ULocale("he_IL@calendar=hebrew");
            return android.icu.text.DateFormat.getDateInstance(new HebrewCalendar(he), android.icu.text.DateFormat.LONG, he).format(new java.util.Date());
        } catch (Exception e) { return ""; }
    }

    /** Today's holiday or special day ("\u05D7\u05E0\u05D5\u05DB\u05D4 \u2013 \u05E0\u05E8 \u05E9\u05DC\u05D9\u05E9\u05D9", "\u05E4\u05E1\u05D7"\u2026), or "". */
    static String holidayToday() {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long today = k.getTimeInMillis();
        HebrewCalendar now = new HebrewCalendar();
        now.setTimeInMillis(today);
        int y = now.get(HebrewCalendar.EXTENDED_YEAR);
        try {
            for (int n = 0; n < 8; n++) if (date(y, KISLEV, 25, n, "") == today || date(y - 1, KISLEV, 25, n, "") == today)
                return "\u05D7\u05E0\u05D5\u05DB\u05D4 \u2013 \u05E0\u05E8 " + ORD[n];
            for (Object[] d : DAYS) {
                if (date(y, (Integer) d[1], (Integer) d[2], (Integer) d[3], (String) d[5]) != today) continue;
                return String.valueOf(d[0]).split("\\|")[0].replace("(?:", "").replace(")?", "").replace(")", "");
            }
            for (int n = 1; n < 6; n++) {   // the middle days of Sukkot and Pesach
                if (date(y, TISHRI, 15, n, "") == today) return "\u05D7\u05D5\u05DC \u05D4\u05DE\u05D5\u05E2\u05D3 \u05E1\u05D5\u05DB\u05D5\u05EA";
                if (date(y, NISAN, 15, n, "") == today) return "\u05D7\u05D5\u05DC \u05D4\u05DE\u05D5\u05E2\u05D3 \u05E4\u05E1\u05D7";
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return "";
    }

    static Hit find(String text) { return find(text, 0); }

    /** As find(text), on or after "from" (ms; 0 = today) \u2013 for yearly repeats. */
    static Hit find(String text, long from) {
        String s = norm(text);
        // "\u05E0\u05E8 \u05E8\u05D0\u05E9\u05D5\u05DF / \u05E9\u05E0\u05D9 ... \u05E9\u05DC \u05D7\u05E0\u05D5\u05DB\u05D4", "\u05E0\u05E8 3 \u05E9\u05DC \u05D7\u05E0\u05D5\u05DB\u05D4": candle n is lit on the evening of 24 Kislev + n - 1
        Matcher c = Pattern.compile("\u05E0\u05E8\\s+(\\S+)(?:\\s+\u05E9\u05DC)?\\s+\u05D7\u05E0\u05D5\u05DB\u05D4").matcher(s);
        if (c.find()) {
            int n = 0;
            String w = c.group(1);
            for (int i = 0; i < ORD.length; i++) if (w.equals(ORD[i]) || w.equals("\u05D4" + ORD[i])) n = i + 1;
            try { if (n == 0) n = Integer.parseInt(w); } catch (Exception ignored) { Err.log(ignored); }
            if (n >= 1 && n <= 8) return hit(KISLEV, 24, n - 1, 17, "", "\u05E0\u05E8 " + ORD[n - 1] + " \u05E9\u05DC \u05D7\u05E0\u05D5\u05DB\u05D4", from);
        }
        for (Object[] d : DAYS) {
            Matcher m = Pattern.compile("\\s(?:[\u05D1\u05DC\u05D5\u05D4]|\u05D1-|\u05DC-)?(?:" + d[0] + ")\\s").matcher(s);
            if (m.find()) return hit((Integer) d[1], (Integer) d[2], (Integer) d[3], (Integer) d[4], (String) d[5], m.group().trim(), from);
        }
        return null;
    }

    private static Hit hit(int month, int day, int add, int hour, String rule, String label, long from) {
        Calendar today = Calendar.getInstance();
        if (from > 0) today.setTimeInMillis(from);
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        HebrewCalendar now = new HebrewCalendar();
        now.setTimeInMillis(today.getTimeInMillis());
        int year = now.get(HebrewCalendar.EXTENDED_YEAR);
        for (int y = year - 1; y <= year + 2; y++) {
            long t = date(y, month, day, add, rule);
            if (t >= today.getTimeInMillis()) {
                Hit h = new Hit();
                h.day = t;
                h.hour = hour;
                h.label = label;
                Calendar g = Calendar.getInstance();
                g.setTimeInMillis(t);
                h.iso = String.format(java.util.Locale.US, "%04d-%02d-%02d", g.get(Calendar.YEAR), g.get(Calendar.MONTH) + 1, g.get(Calendar.DAY_OF_MONTH));
                return h;
            }
        }
        return null;
    }

    /** Local midnight of that Hebrew date + add days, with the official moves. */
    private static long date(int year, int month, int day, int add, String rule) {
        HebrewCalendar h = new HebrewCalendar();
        h.clear();
        h.set(HebrewCalendar.EXTENDED_YEAR, year);
        h.set(HebrewCalendar.MONTH, month);
        h.set(HebrewCalendar.DAY_OF_MONTH, day);
        Calendar g = Calendar.getInstance();
        g.setTimeInMillis(h.getTimeInMillis());
        g.set(Calendar.HOUR_OF_DAY, 0);
        g.set(Calendar.MINUTE, 0);
        g.set(Calendar.SECOND, 0);
        g.set(Calendar.MILLISECOND, 0);
        int dow = g.get(Calendar.DAY_OF_WEEK);
        switch (rule) {
            case "atzmaut":   // 5 Iyar: Fri -> Thu, Sat -> Thu, Mon -> Tue (Memorial day = the day before)
                if (dow == Calendar.FRIDAY) g.add(Calendar.DAY_OF_MONTH, -1);
                else if (dow == Calendar.SATURDAY) g.add(Calendar.DAY_OF_MONTH, -2);
                else if (dow == Calendar.MONDAY) g.add(Calendar.DAY_OF_MONTH, 1);
                break;
            case "shoah":     // 27 Nisan: Fri -> Thu, Sun -> Mon
                if (dow == Calendar.FRIDAY) g.add(Calendar.DAY_OF_MONTH, -1);
                else if (dow == Calendar.SUNDAY) g.add(Calendar.DAY_OF_MONTH, 1);
                break;
            case "fast":      // on Shabbat -> Sunday
                if (dow == Calendar.SATURDAY) g.add(Calendar.DAY_OF_MONTH, 1);
                break;
            case "esther":    // on Shabbat -> Thursday
                if (dow == Calendar.SATURDAY) g.add(Calendar.DAY_OF_MONTH, -2);
                break;
            default:
        }
        g.add(Calendar.DAY_OF_MONTH, add);
        return g.getTimeInMillis();
    }
}
