package com.clientcaller.app;

import android.content.Context;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Which parts of the ticket form a category needs. Set per category (\uD83D\uDC41\uFE0F fields);
 * defaults: technical categories show everything, finance-like ones hide the technical parts,
 * other new categories hide equipment / MAC.
 */
final class TicketFields {
    private TicketFields() { }

    static final String[] KEYS = {"equip", "assign", "out", "tasks", "follow", "photos", "work", "sign", "contacts"};

    static String[] names() {
        return new String[]{
                "\uD83D\uDDA5\uFE0F " + T.t("\u05E6\u05D9\u05D5\u05D3, MAC \u05D5\u05E1\u05E8\u05D9\u05E7\u05EA \u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9"),
                "\uD83D\uDC77 " + T.t("\u05D0\u05D7\u05E8\u05D0\u05D9 \u05D1\u05D9\u05E6\u05D5\u05E2 (\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA)"),
                "\uD83E\uDD1D " + T.t("\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5"),
                "\uD83D\uDCCB " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D5\u05DE\u05D8\u05E4\u05DC\u05D9\u05DD"),
                "\uD83D\uDD14 " + T.t("\u05DE\u05E2\u05E7\u05D1"),
                "\uD83D\uDCF7 " + T.t("\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D5\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7"),
                "\u23F1\uFE0F " + T.t("\u05E9\u05E2\u05D5\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4 \u05D5\u05D7\u05D5\u05DE\u05E8\u05D9\u05DD"),
                "\u270D\uFE0F " + T.t("\u05E1\u05D9\u05D5\u05DD \u05E2\u05D1\u05D5\u05D3\u05D4, \u05D7\u05EA\u05D9\u05DE\u05D4 \u05D5\u05D3\u05D5\u05D7"),
                "\uD83D\uDC65 " + T.t("\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8 \u05E0\u05D5\u05E1\u05E4\u05D9\u05DD, \u05E7\u05D1\u05E6\u05D9\u05DD \u05D5\u05E9\u05D0\u05DC\u05D5\u05EA")};
    }

    private static final Set<String> TECH = new LinkedHashSet<>(Arrays.asList(
            "\u05D7\u05D5\u05DE\u05E8\u05D4", "\u05EA\u05D5\u05DB\u05E0\u05D4", "\u05E8\u05E9\u05EA", "\u05DE\u05D3\u05E4\u05E1\u05EA", "\u05D3\u05D5\u05D0\u05E8 \u05D0\u05DC\u05E7\u05D8\u05E8\u05D5\u05E0\u05D9", "\u05D2\u05D9\u05D1\u05D5\u05D9", "\u05D0\u05D1\u05D8\u05D7\u05D4", "\u05E9\u05D9\u05E8\u05D5\u05EA\u05D9 \u05D8\u05DC\u05D5\u05D5\u05D9\u05D6\u05D9\u05D4", "\u05D0\u05D7\u05E8"));
    private static final java.util.regex.Pattern FINANCE = java.util.regex.Pattern.compile(
            "(\u05DB\u05E1\u05E4|\u05D7\u05E9\u05D1\u05D5\u05DF|\u05D7\u05E9\u05D1\u05D5\u05E0|\u05EA\u05E9\u05DC\u05D5\u05DD|\u05EA\u05E9\u05DC\u05D5\u05DE\u05D9\u05DD|\u05D2\u05D1\u05D9\u05D9\u05D4|\u05D2\u05D1\u05D9\u05D4|\u05D4\u05E0\u05D4\"\u05D7|\u05D4\u05E0\u05D4\u05DC\u05EA|\u05E4\u05D9\u05E0\u05E0\u05E1|\u05E9\u05DB\u05E8|\u05D7\u05D9\u05D5\u05D1|finance|billing|invoice|payment|\u0431\u0443\u0445\u0433\u0430\u043B\u0442|\u043E\u043F\u043B\u0430\u0442|\u0441\u0447\u0435\u0442)",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    static Set<String> hidden(Context c, String category) {
        String saved = CallLogger.prefs(c).getString("tf_" + category, null);
        Set<String> out = new LinkedHashSet<>();
        if (saved != null) {
            for (String k : saved.split(",")) if (!k.trim().isEmpty()) out.add(k.trim());
            return out;
        }
        if (category == null || TECH.contains(category) || category.equals(T.t("\u05D0\u05D7\u05E8"))) return out;
        if (FINANCE.matcher(category).find()) {
            out.addAll(Arrays.asList("equip", "out", "work", "sign"));
        } else {
            out.add("equip");
        }
        return out;
    }

    static void save(Context c, String category, Set<String> hidden) {
        CallLogger.prefs(c).edit().putString("tf_" + category, String.join(",", hidden)).apply();
    }
}
