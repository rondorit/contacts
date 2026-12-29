package com.clientcaller.app;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A street address in a short shared text (a WhatsApp message): "\u05E8\u05D7\u05D5\u05D1 \u05D4\u05E8\u05E6\u05DC 5, \u05EA\u05DC \u05D0\u05D1\u05D9\u05D1", "\u05DB\u05EA\u05D5\u05D1\u05EA: ...",
 *  "\u05E0\u05E4\u05D2\u05E9\u05D9\u05DD \u05D1\u05E9\u05D3\u05E8\u05D5\u05EA \u05E8\u05D5\u05D8\u05E9\u05D9\u05DC\u05D3 12 \u05EA\u05DC \u05D0\u05D1\u05D9\u05D1", "\u05D4\u05E8\u05E6\u05DC 5, \u05D7\u05D5\u05DC\u05D5\u05DF". Pure Java (unit-tested). */
final class AddrText {
    private AddrText() {}

    private static final String KW = "(?:\u05E8\u05D7\u05D5\u05D1|\u05E8\u05D7['\u05F3\"]|\u05E8\u05D7\\.|\u05E9\u05D3\u05E8\u05D5\u05EA|\u05E9\u05D3['\u05F3\"]|\u05E9\u05D3\\.|\u05D3\u05E8\u05DA|\u05E1\u05DE\u05D8\u05EA|\u05E1\u05DE['\u05F3]|\u05DB\u05D9\u05DB\u05E8|\u05DB\u05DB\u05E8|\u05DE\u05E9\u05E2\u05D5\u05DC|\u05E9\u05DB\u05D5\u05E0\u05EA)";
    /** keyword (optionally glued to \u05D1/\u05DC/\u05DE/\u05D4/\u05D5) + street name + house number, then the city after a comma or at the end. */
    private static final Pattern STREET = Pattern.compile("(?:^|[\\s,(:])[\u05D5\u05D1\u05DC\u05DE\u05D4]{0,2}(" + KW + "\\s+[^\\d\\n,.!?:;]{2,30}?\\s*\\d{1,4}(?:\\s?[\u05D0-\u05EA](?=[\\s,.]|$))?)"
            + "(?:\\s*,\\s*([^\\d\\n,.!?:;]{2,30})|\\s+([^\\d\\n,.!?:;\\s]+(?:\\s[^\\d\\n,.!?:;\\s]+){0,2})\\s*$)?", Pattern.MULTILINE);
    /** the whole message is "<street> <number>, <city>" without a keyword. */
    private static final Pattern BARE = Pattern.compile("^([\\p{L}'\u05F3\"\\- ]{2,30}?\\s\\d{1,4}[\u05D0-\u05EAa-zA-Z]?)\\s*,\\s*([\\p{L}'\u05F3\"\\- ]{2,30})$");
    /** English: "12 Main Street, Springfield". */
    private static final Pattern EN = Pattern.compile("(?i)\\b(\\d{1,5}\\s+[a-z][a-z .']{1,30}\\s(?:street|st|road|rd|avenue|ave|blvd|lane|ln|drive|dr)\\b\\.?)(?:\\s*,\\s*([a-z][a-z .'-]{1,30}))?");
    /** words after the number that are not a city ("... 5 \u05DE\u05D7\u05E8 \u05D1\u05E2\u05E9\u05E8"). */
    private static final Pattern TIME = Pattern.compile("(?:^|\\s)[\u05D5\u05D1\u05DC]?(?:\u05DE\u05D7\u05E8|\u05D4\u05D9\u05D5\u05DD|\u05E2\u05DB\u05E9\u05D9\u05D5|\u05D1\u05E9\u05E2\u05D4|\u05E9\u05E2\u05D4|\u05D1\u05D1\u05D5\u05E7\u05E8|\u05D1\u05E2\u05E8\u05D1|\u05D1\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD|\u05D0\u05D7\u05D4\"\u05E6|\u05D1\u05D9\u05D5\u05DD|\u05D3\u05E7\u05D5\u05EA|\u05D0\u05D7\u05E8\u05D9|\u05DC\u05E4\u05E0\u05D9|\u05E2\u05D5\u05D3)(?:\\s|$)");
    private static final Pattern LABEL = Pattern.compile("(?i)^\\s*(?:\uD83D\uDCCD\\s*)?(?:\u05DB\u05EA\u05D5\u05D1\u05EA|\u05D4\u05DB\u05EA\u05D5\u05D1\u05EA|address)\\s*[:\\-]\\s*(.{4,120})$", Pattern.MULTILINE);

    /** The address in the text, cleaned for geocoding / the meeting's address field; null when there is none. */
    static String find(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty() || t.length() > 300 || t.toLowerCase(Locale.ROOT).contains("http")) return null;
        if (t.split("\n").length > 6) return null;
        Matcher m = LABEL.matcher(t);
        if (m.find()) return clean(m.group(1));
        m = STREET.matcher(t);
        if (m.find()) {
            String city = m.group(2) != null ? m.group(2) : m.group(3) != null && !TIME.matcher(m.group(3)).find() ? m.group(3) : null;
            return clean(m.group(1) + (city == null || city.trim().isEmpty() ? "" : ", " + city));
        }
        String one = t.replace('\n', ' ').trim();
        m = BARE.matcher(one);
        if (m.matches() && one.length() <= 60) return clean(m.group(1) + ", " + m.group(2));
        m = EN.matcher(t);
        if (m.find()) return clean(m.group(1) + (m.group(2) == null ? "" : ", " + m.group(2)));
        return null;
    }

    private static String clean(String s) {
        return s.replaceAll("\\s+", " ").replaceAll("\\s*,\\s*", ", ").replaceAll("[\\s,.]+$", "").trim();
    }
}
