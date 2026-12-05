package com.clientcaller.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a dictated sentence ("2 \u05D7\u05DC\u05D5\u05E0\u05D5\u05EA 120 \u05E2\u05DC 100 \u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD, \u05D0\u05E8\u05D5\u05DF \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA 42U \u05D5-10 \u05E0\u05E7\u05D5\u05D3\u05D5\u05EA \u05E8\u05E9\u05EA")
 * into candidate quote items: quantity, measurements, material / color, matched price-list item.
 * Plain Java (no Android) so it can be tested off the phone.
 */
final class QuoteSpeech {
    static final int NONE = 0, AREA = 1, LENGTH = 2, RACK = 3;

    /** A price-list entry as the parser sees it. */
    static final class Ref {
        long id;
        String name = "", unit = "", category = "";
        double price;

        Ref() { }

        Ref(long id, String name, double price, String unit, String category) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.price = price;
            this.unit = unit == null ? "" : unit;
            this.category = category == null ? "" : category;
        }
    }

    /** One dictated item, editable before it goes into the quote. */
    static final class Cand {
        String text = "";          // what was said (cleaned)
        String name = "";          // name typed by the user (overrides text / price-list name)
        boolean checked = true;
        int kind = NONE;
        double count = 1;          // how many units
        double width, height;      // cm
        double length;             // m
        double depth;              // cm
        int sizeU;
        String material = "", profile = "", color = "", glass = "", opening = "", side = "", notes = "";
        Ref ref;                   // matched price-list item (or null)
        double price;              // unit price before VAT (per unit / per m2 / per m)

        boolean missing() {
            switch (kind) {
                case AREA: return width <= 0 || height <= 0;
                case LENGTH: return length <= 0;
                case RACK: return sizeU <= 0;
                default: return false;
            }
        }

        String unit() {
            return ref == null ? "" : ref.unit;
        }

        /** m2 of one unit (0 if no dims). */
        double area() {
            return width > 0 && height > 0 ? width * height / 10000.0 : 0;
        }

        /** Quantity on the quote line: units, or m2 / meters when the price is per m2 / per meter. */
        double lineQty() {
            if (isAreaUnit(unit()) && area() > 0) return round2(count * area());
            if (isMeterUnit(unit()) && length > 0) return round2(count * length);
            return count;
        }

        String baseName() {
            if (!name.isEmpty()) return name;
            return ref != null ? ref.name : text;
        }

        String details() {
            List<String> d = new ArrayList<>();
            String base = baseName();
            if (width > 0 && height > 0) d.add(num(width) + "\u00D7" + num(height) + " \u05E1\"\u05DE");
            else if (width > 0) d.add("\u05E8\u05D5\u05D7\u05D1 " + num(width) + " \u05E1\"\u05DE");
            else if (height > 0) d.add("\u05D2\u05D5\u05D1\u05D4 " + num(height) + " \u05E1\"\u05DE");
            if (length > 0) d.add("\u05D0\u05D5\u05E8\u05DA " + num(length) + " \u05DE'");
            if (sizeU > 0) d.add(sizeU + "U");
            if (depth > 0) d.add("\u05E2\u05D5\u05DE\u05E7 " + num(depth) + " \u05E1\"\u05DE");
            if (!material.isEmpty() && !base.contains(material)) d.add(material);
            if (!profile.isEmpty()) d.add(profile);
            if (!color.isEmpty() && !base.contains(color)) d.add("\u05E6\u05D1\u05E2 " + color);
            if (!glass.isEmpty()) d.add("\u05D6\u05DB\u05D5\u05DB\u05D9\u05EA " + glass);
            if (!opening.isEmpty()) d.add("\u05E4\u05EA\u05D9\u05D7\u05D4 " + opening);
            if (!side.isEmpty()) d.add("\u05DB\u05D9\u05D5\u05D5\u05DF " + side);
            if (!notes.isEmpty()) d.add(notes);
            if (isAreaUnit(unit()) && area() > 0) {
                d.add(num(round2(area())) + " \u05DE\"\u05E8 \u05DC\u05D9\u05D7'" + (count != 1 ? " \u00D7 " + num(count) + " \u05D9\u05D7'" : ""));
            } else if (isMeterUnit(unit()) && length > 0 && count != 1) {
                d.add(num(count) + " \u00D7 " + num(length) + " \u05DE'");
            }
            return String.join(", ", d);
        }

        String lineName() {
            String det = details();
            return det.isEmpty() ? baseName() : baseName() + " \u2013 " + det;
        }

        /** Short line for the checklist. */
        String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append(num(count)).append(" \u05D9\u05D7'");
            String det = details();
            if (!det.isEmpty()) sb.append("  \u2022  ").append(det);
            if (ref != null) sb.append("\n\uD83D\uDCCB \u05DE\u05D4\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF: ").append(ref.name);
            if (price > 0) sb.append("  \u2022  \u20AA").append(num(price)).append(unit().isEmpty() ? "" : " / " + unit());
            else sb.append("\n\u05DC\u05DC\u05D0 \u05DE\u05D7\u05D9\u05E8 \u2013 \u05D9\u05E9 \u05DC\u05D4\u05E9\u05DC\u05D9\u05DD");
            if (missing()) sb.append("\n\u26A0\uFE0F ").append(missingText(kind));
            return sb.toString();
        }
    }

    static String missingText(int kind) {
        switch (kind) {
            case AREA: return "\u05D7\u05E1\u05E8\u05D5\u05EA \u05DE\u05D9\u05D3\u05D5\u05EA (\u05E8\u05D5\u05D7\u05D1 \u00D7 \u05D2\u05D5\u05D1\u05D4)";
            case LENGTH: return "\u05D7\u05E1\u05E8 \u05D0\u05D5\u05E8\u05DA";
            case RACK: return "\u05D7\u05E1\u05E8 \u05D2\u05D5\u05D3\u05DC \u05D0\u05E8\u05D5\u05DF (U)";
            default: return "";
        }
    }

    private QuoteSpeech() { }

    // ------------------------------------------------------------------ vocabulary

    static final String[] MATERIALS = {"\u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD", "PVC", "\u05E2\u05E5", "\u05E4\u05DC\u05D3\u05D4", "\u05E0\u05D9\u05E8\u05D5\u05E1\u05D8\u05D4", "\u05D1\u05E8\u05D6\u05DC", "\u05D6\u05DB\u05D5\u05DB\u05D9\u05EA", "\u05E4\u05D7", "\u05E4\u05DC\u05E1\u05D8\u05D9\u05E7"};
    static final String[] COLORS = {"\u05DC\u05D1\u05DF", "\u05E9\u05D7\u05D5\u05E8", "\u05D0\u05E4\u05D5\u05E8", "\u05D7\u05D5\u05DD", "\u05D1\u05E8\u05D5\u05E0\u05D6\u05D4", "\u05DB\u05E1\u05E3", "\u05D0\u05E0\u05EA\u05E8\u05E6\u05D9\u05D8", "\u05E9\u05DE\u05E0\u05EA", "\u05D1\u05D6'", "\u05DB\u05E1\u05D5\u05E3", "\u05D6\u05D4\u05D1"};
    static final String[] GLASS = {"\u05E9\u05E7\u05D5\u05E4\u05D4", "\u05D1\u05D9\u05D3\u05D5\u05D3\u05D9\u05EA (\u05D3\u05D5-\u05E9\u05DB\u05D1\u05EA\u05D9\u05EA)", "\u05DE\u05D7\u05D5\u05E1\u05DE\u05EA", "\u05D8\u05E8\u05D9\u05E4\u05DC\u05E7\u05E1 (\u05D1\u05D8\u05D9\u05D7\u05D5\u05EA\u05D9\u05EA)", "\u05D7\u05DC\u05D1\u05D9\u05EA / \u05DE\u05D8", "\u05E8\u05E4\u05DC\u05E7\u05D8\u05D9\u05D1\u05D9\u05EA"};
    static final String[] OPENING = {"\u05D4\u05D6\u05D6\u05D4", "\u05E6\u05D9\u05E8", "\u05E7\u05D9\u05E4", "\u05E0\u05D8\u05D5\u05D9-\u05E0\u05E4\u05EA\u05D7 (\u05D3\u05E8\u05D9\u05D9 \u05E7\u05D9\u05E4)", "\u05E7\u05D1\u05D5\u05E2", "\u05DB\u05E0\u05E3 \u05E2\u05DC \u05DB\u05E0\u05E3", "\u05D4\u05E8\u05DE\u05D4-\u05D4\u05D6\u05D6\u05D4", "\u05DE\u05EA\u05E7\u05E4\u05DC\u05EA"};
    static final String[] SIDES = {"\u05D9\u05DE\u05D9\u05DF", "\u05E9\u05DE\u05D0\u05DC"};

    private static final String[] AREA_WORDS = {"\u05D7\u05DC\u05D5\u05DF", "\u05D7\u05DC\u05D5\u05E0\u05D5\u05EA", "\u05D7\u05DC\u05D5\u05E0\u05D9\u05EA", "\u05D3\u05DC\u05EA", "\u05D3\u05DC\u05EA\u05D5\u05EA", "\u05DE\u05E9\u05E7\u05D5\u05E3", "\u05DE\u05E9\u05E7\u05D5\u05E4\u05D9\u05DD", "\u05DE\u05E1\u05D2\u05E8\u05EA", "\u05DE\u05E1\u05D2\u05E8\u05D5\u05EA",
            "\u05EA\u05E8\u05D9\u05E1", "\u05EA\u05E8\u05D9\u05E1\u05D9\u05DD", "\u05D5\u05D9\u05D8\u05E8\u05D9\u05E0\u05D4", "\u05D5\u05D9\u05D8\u05E8\u05D9\u05E0\u05D5\u05EA", "\u05D6\u05DB\u05D5\u05DB\u05D9\u05EA", "\u05D6\u05DB\u05D5\u05DB\u05D9\u05D5\u05EA", "\u05DE\u05E8\u05D0\u05D4", "\u05E4\u05E8\u05D2\u05D5\u05DC\u05D4", "\u05DE\u05E7\u05DC\u05D7\u05D5\u05DF", "\u05DE\u05E2\u05D8\u05E4\u05EA", "\u05EA\u05E8\u05D9\u05E1\u05D5\u05DC", "\u05DE\u05DE\u05D3"};
    private static final String[] LENGTH_WORDS = {"\u05DB\u05D1\u05DC", "\u05DB\u05D1\u05DC\u05D9\u05DD", "\u05EA\u05E2\u05DC\u05D4", "\u05EA\u05E2\u05DC\u05D5\u05EA", "\u05E6\u05D9\u05E0\u05D5\u05E8", "\u05E6\u05D9\u05E0\u05D5\u05E8\u05D5\u05EA", "\u05E6\u05E0\u05E8\u05EA", "\u05DE\u05E2\u05E7\u05D4", "\u05DE\u05E2\u05E7\u05D5\u05EA",
            "\u05E4\u05E8\u05D5\u05E4\u05D9\u05DC", "\u05E4\u05E8\u05D5\u05E4\u05D9\u05DC\u05D9\u05DD", "\u05E1\u05D9\u05D1", "\u05E1\u05D9\u05D1\u05D9\u05DD", "\u05DE\u05E8\u05D6\u05D1", "\u05DE\u05E8\u05D6\u05D1\u05D9\u05DD", "\u05E4\u05E0\u05DC"};
    private static final String[] UNIT_AFTER_NUMBER = {"\u05E4\u05D5\u05E8\u05D8", "\u05E4\u05D5\u05E8\u05D8\u05D9\u05DD", "\u05DE\u05D8\u05E8", "\u05DE\u05D8\u05E8\u05D9\u05DD", "\u05DE'", "\u05E1\"\u05DE", "\u05E1\u05DE", "\u05DE\"\u05DE", "\u05D0\u05D9\u05E0\u05E5'", "\u05D0\u05D9\u05E0\u05E5",
            "u", "\u05D9\u05D5", "\u05D5\u05D5\u05D0\u05D8", "\u05D5\u05D5\u05DC\u05D8", "\u05D0\u05DE\u05E4\u05E8", "\u05DE\u05D2\u05D4", "\u05D2'\u05D9\u05D2\u05D4", "\u05D2\u05D9\u05D2\u05D4", "\u05D8\u05E8\u05D4", "\u05E7\u05D9\u05DC\u05D5", "\u05DC\u05D9\u05D8\u05E8", "\u05E7\u05D5\u05DE\u05D5\u05EA", "\u05E2\u05DC", "%", "\u05D0\u05D7\u05D5\u05D6"};
    private static final String[] FILLERS = {"\u05D0\u05E0\u05D9 \u05E6\u05E8\u05D9\u05DA", "\u05D0\u05E0\u05D9 \u05E8\u05D5\u05E6\u05D4", "\u05E6\u05E8\u05D9\u05DA", "\u05E6\u05E8\u05D9\u05DB\u05D9\u05DD", "\u05EA\u05D5\u05E1\u05D9\u05E3", "\u05EA\u05D5\u05E1\u05D9\u05E4\u05D9", "\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3", "\u05D4\u05D5\u05E1\u05E3", "\u05D2\u05DD", "\u05D1\u05E0\u05D5\u05E1\u05E3", "\u05DB\u05DE\u05D5 \u05DB\u05DF", "\u05E2\u05D5\u05D3", "\u05D1\u05D1\u05E7\u05E9\u05D4", "\u05D1\u05D2\u05D5\u05D3\u05DC", "\u05D1\u05DE\u05D9\u05D3\u05D5\u05EA", "\u05D1\u05DE\u05D9\u05D3\u05D4", "\u05D1\u05E2\u05E8\u05DA", "\u05DE\u05D9\u05D3\u05D5\u05EA"};

    private static final Map<String, Double> NUM_WORDS = new HashMap<>();

    static {
        put(1, "\u05D0\u05D7\u05D3", "\u05D0\u05D7\u05EA");
        put(2, "\u05E9\u05E0\u05D9\u05D9\u05DD", "\u05E9\u05EA\u05D9\u05D9\u05DD", "\u05E9\u05E0\u05D9", "\u05E9\u05EA\u05D9", "\u05E9\u05E0\u05D9\u05DD", "\u05D6\u05D5\u05D2");
        put(3, "\u05E9\u05DC\u05D5\u05E9", "\u05E9\u05DC\u05D5\u05E9\u05D4", "\u05E9\u05DC\u05D5\u05E9\u05EA");
        put(4, "\u05D0\u05E8\u05D1\u05E2", "\u05D0\u05E8\u05D1\u05E2\u05D4", "\u05D0\u05E8\u05D1\u05E2\u05EA");
        put(5, "\u05D7\u05DE\u05E9", "\u05D7\u05DE\u05D9\u05E9\u05D4", "\u05D7\u05DE\u05E9\u05EA");
        put(6, "\u05E9\u05E9", "\u05E9\u05D9\u05E9\u05D4", "\u05E9\u05E9\u05EA");
        put(7, "\u05E9\u05D1\u05E2", "\u05E9\u05D1\u05E2\u05D4", "\u05E9\u05D1\u05E2\u05EA");
        put(8, "\u05E9\u05DE\u05D5\u05E0\u05D4", "\u05E9\u05DE\u05D5\u05E0\u05EA");
        put(9, "\u05EA\u05E9\u05E2", "\u05EA\u05E9\u05E2\u05D4", "\u05EA\u05E9\u05E2\u05EA");
        put(10, "\u05E2\u05E9\u05E8", "\u05E2\u05E9\u05E8\u05D4", "\u05E2\u05E9\u05E8\u05EA");
        put(12, "\u05EA\u05E8\u05D9\u05E1\u05E8");
        put(20, "\u05E2\u05E9\u05E8\u05D9\u05DD");
        put(30, "\u05E9\u05DC\u05D5\u05E9\u05D9\u05DD");
        put(40, "\u05D0\u05E8\u05D1\u05E2\u05D9\u05DD");
        put(50, "\u05D7\u05DE\u05D9\u05E9\u05D9\u05DD");
        put(100, "\u05DE\u05D0\u05D4");
    }

    private static void put(double v, String... words) {
        for (String w : words) NUM_WORDS.put(w, v);
    }

    // ------------------------------------------------------------------ public API

    static List<Cand> parse(String said, String category, List<Ref> catalog) {
        List<Cand> out = new ArrayList<>();
        if (said == null) return out;
        Set<String> starters = starters(catalog);
        for (String seg : segments(normalize(said), starters)) {
            Cand c = parseSegment(seg, category == null ? "" : category, catalog);
            if (c != null) out.add(c);
        }
        return out;
    }

    static boolean isAreaUnit(String u) {
        if (u == null) return false;
        String s = u.toLowerCase(Locale.ROOT).replace("\u05F4", "\"").replace(" ", "");
        return s.contains("\u05DE\"\u05E8") || s.contains("\u05DE\u05D8\u05E8\u05E8\u05D1\u05D5\u05E2") || s.equals("\u05DE\u05E8") || s.contains("m2") || s.contains("m\u00B2") || s.contains("sqm");
    }

    static boolean isMeterUnit(String u) {
        if (u == null || isAreaUnit(u)) return false;
        String s = u.toLowerCase(Locale.ROOT).replace("\u05F4", "\"").replace("\u05F3", "'").trim();
        return s.contains("\u05DE\u05D8\u05E8") || s.equals("\u05DE'") || s.equals("\u05DE") || s.contains("\u05DE\"\u05D0") || s.equals("m") || s.equals("meter");
    }

    static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.US, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    /** Fills price/kind from a price-list item (null = free item). */
    static void attach(Cand c, Ref r) {
        c.ref = r;
        if (r == null) return;
        c.price = r.price;
        if (c.kind == NONE) {
            if (isAreaUnit(r.unit)) c.kind = AREA;
            else if (isMeterUnit(r.unit)) c.kind = LENGTH;
        }
    }

    // ------------------------------------------------------------------ splitting

    static String normalize(String s) {
        String t = " " + s.replace('\u05F4', '"').replace('\u201D', '"').replace('\u201C', '"').replace('\u05F3', '\'')
                .replace('\u2019', '\'').replace("\u00D7", " \u05E2\u05DC ") + " ";
        t = t.replaceAll("(?<=\\d)\\s*[xX*]\\s*(?=\\d)", " \u05E2\u05DC ");
        t = t.replaceAll("(?<=\\d),(?=\\d{3}\\b)", "");          // 1,200 -> 1200
        t = t.replaceAll("(?<=\\d)\\s*(?=[\u05D0-\u05EA])", " ");  // 10\u05E0\u05E7\u05D5\u05D3\u05D5\u05EA -> 10 \u05E0\u05E7\u05D5\u05D3\u05D5\u05EA
        t = t.replaceAll("(?<=\\s)\u05D5-(?=\\S)", "\u05D5");              // \u05D5-10 -> \u05D510
        return t.replaceAll("\\s+", " ").trim();
    }

    private static Set<String> starters(List<Ref> catalog) {
        Set<String> s = new HashSet<>();
        for (String w : AREA_WORDS) s.add(stem(w));
        for (String w : LENGTH_WORDS) s.add(stem(w));
        s.add(stem("\u05D0\u05E8\u05D5\u05DF"));
        s.add(stem("\u05E0\u05E7\u05D5\u05D3\u05D4"));
        s.add(stem("\u05E8\u05E9\u05EA"));
        s.add(stem("\u05DE\u05EA\u05D2"));
        s.add(stem("\u05E0\u05E7\u05D5\u05D3\u05D5\u05EA"));
        if (catalog != null) for (Ref r : catalog) {
            String[] w = r.name.trim().split("\\s+");
            if (w.length > 0 && w[0].length() >= 3) s.add(stem(w[0]));
        }
        return s;
    }

    static List<String> segments(String t, Set<String> starters) {
        List<String> out = new ArrayList<>();
        for (String part : t.split("[,;\\n]+|\\.(?!\\d)|\\s(?:\u05D5\u05D2\u05DD|\u05D5\u05E2\u05D5\u05D3|\u05D5\u05DB\u05DF|\u05D5\u05D1\u05E0\u05D5\u05E1\u05E3|\u05E4\u05DC\u05D5\u05E1|\u05D0\u05D7\u05E8 \u05DB\u05DA|\u05D5\u05D0\u05D7\u05E8 \u05DB\u05DA)\\s")) {
            List<String> cur = new ArrayList<>();
            for (String tk : part.trim().split("\\s+")) {
                if (tk.isEmpty()) continue;
                if (!cur.isEmpty() && tk.length() >= 2 && tk.charAt(0) == '\u05D5') {
                    String rest = tk.substring(1);
                    if (isNumber(rest) || NUM_WORDS.containsKey(rest) || starters.contains(stem(rest))) {
                        if (!lastIsDimWord(cur)) {
                            out.add(String.join(" ", cur));
                            cur = new ArrayList<>();
                            cur.add(rest);
                            continue;
                        }
                    }
                }
                cur.add(tk);
            }
            if (!cur.isEmpty()) out.add(String.join(" ", cur));
        }
        List<String> clean = new ArrayList<>();
        for (String s : out) if (!s.trim().isEmpty()) clean.add(s.trim());
        return clean;
    }

    private static boolean lastIsDimWord(List<String> cur) {
        String l = cur.get(cur.size() - 1);
        return l.equals("\u05E2\u05DC") || l.equals("\u05E8\u05D5\u05D7\u05D1") || l.equals("\u05D2\u05D5\u05D1\u05D4") || l.equals("\u05D0\u05D5\u05E8\u05DA");
    }

    // ------------------------------------------------------------------ one item

    private static final String CM = "(\u05E1\"\u05DE|\u05E1\u05DE|\u05E1\u05E0\u05D8\u05D9\u05DE\u05D8\u05E8|\u05E1\u05E0\u05D8\u05D9\u05DE\u05D8\u05E8\u05D9\u05DD|\u05DE\"\u05DE|\u05DE\u05DE|\u05DE\u05D9\u05DC\u05D9\u05DE\u05D8\u05E8|\u05DE\u05D8\u05E8|\u05DE\u05D8\u05E8\u05D9\u05DD|\u05DE')";
    private static final String N = "(\\d+(?:\\.\\d+)?)";
    private static final Pattern DIMS = Pattern.compile(N + "\\s*" + CM + "?\\s+\u05E2\u05DC\\s+" + N + "\\s*" + CM + "?");
    private static final Pattern WIDTH = Pattern.compile("(?:\u05D1?\u05E8\u05D5\u05D7\u05D1)\\s*(?:\u05E9\u05DC\\s*)?" + N + "\\s*" + CM + "?");
    private static final Pattern HEIGHT = Pattern.compile("(?:\u05D1?\u05D2\u05D5\u05D1\u05D4)\\s*(?:\u05E9\u05DC\\s*)?" + N + "\\s*" + CM + "?");
    private static final Pattern DEPTH = Pattern.compile("(?:\u05D1?\u05E2\u05D5\u05DE\u05E7)\\s*(?:\u05E9\u05DC\\s*)?" + N + "\\s*" + CM + "?");
    private static final Pattern LEN_WORD = Pattern.compile("(?:\u05D1?\u05D0\u05D5\u05E8\u05DA)\\s*(?:\u05E9\u05DC\\s*)?" + N + "\\s*" + CM + "?");
    private static final Pattern METERS = Pattern.compile(N + "\\s*(\u05DE\u05D8\u05E8|\u05DE\u05D8\u05E8\u05D9\u05DD|\u05DE'|\u05DE\"\u05D0)(?:\\s*\u05D0\u05D5\u05E8\u05DA)?(?=\\s|$)");
    private static final Pattern U = Pattern.compile("(?i)" + N + "\\s*(u|\u05D9\u05D5)(?=\\s|$)");
    private static final Pattern COUNT_AFTER = Pattern.compile(N + "\\s*(\u05D9\u05D7\u05D9\u05D3\u05D5\u05EA|\u05D9\u05D7\u05D9\u05D3\u05D4|\u05D9\u05D7'|\u05D9\u05D7|\u05D7\u05EA\u05D9\u05DB\u05D5\u05EA|\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD)(?=\\s|$)");

    static Cand parseSegment(String seg, String category, List<Ref> catalog) {
        String t = " " + seg.trim() + " ";
        for (String f : FILLERS) t = t.replace(" " + f + " ", " ");
        t = t.replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return null;
        Cand c = new Cand();
        String low = t.toLowerCase(Locale.ROOT);

        // kind
        boolean alu = category.contains("\u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD") || category.contains("\u05D7\u05DC\u05D5\u05E0") || category.contains("\u05DE\u05E1\u05D2\u05E8");
        boolean net = category.contains("\u05E8\u05E9\u05EA") || category.contains("\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA");
        for (String w : t.split("\\s+")) {
            String s = stem(w);
            if (c.kind == NONE && inStems(s, AREA_WORDS)) c.kind = AREA;
            else if (c.kind == NONE && inStems(s, LENGTH_WORDS)) c.kind = LENGTH;
            else if (c.kind == NONE && s.equals(stem("\u05D0\u05E8\u05D5\u05DF")) && !alu && (net || low.contains("\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA") || U.matcher(t).find())) c.kind = RACK;
            else if (c.kind == NONE && (s.equals(stem("\u05E8\u05E9\u05EA")) || s.equals(stem("\u05E8\u05E9\u05EA\u05D5\u05EA"))) && (alu || low.contains("\u05D9\u05EA\u05D5\u05E9"))) c.kind = AREA;
        }

        // measurements
        Matcher m = DIMS.matcher(t);
        if (m.find()) {
            double a = Double.parseDouble(m.group(1)), b = Double.parseDouble(m.group(3));
            String ua = m.group(2) != null ? m.group(2) : m.group(4), ub = m.group(4) != null ? m.group(4) : m.group(2);
            boolean small = a <= 10 && b <= 10;
            c.width = toCm(a, ua, small);
            c.height = toCm(b, ub, small);
            if (c.kind == NONE) c.kind = AREA;
            t = cut(t, m);
        }
        m = WIDTH.matcher(t);
        if (m.find()) { c.width = toCm(Double.parseDouble(m.group(1)), m.group(2), false); t = cut(t, m); if (c.kind == NONE) c.kind = AREA; }
        m = HEIGHT.matcher(t);
        if (m.find()) { c.height = toCm(Double.parseDouble(m.group(1)), m.group(2), false); t = cut(t, m); if (c.kind == NONE) c.kind = AREA; }
        m = DEPTH.matcher(t);
        if (m.find()) { c.depth = toCm(Double.parseDouble(m.group(1)), m.group(2), false); t = cut(t, m); }
        m = LEN_WORD.matcher(t);
        if (m.find()) {
            double v = Double.parseDouble(m.group(1));
            String u = m.group(2);
            c.length = u == null || u.startsWith("\u05DE'") || u.startsWith("\u05DE\u05D8\u05E8") ? v : toCm(v, u, false) / 100.0;
            t = cut(t, m);
            if (c.kind == NONE) c.kind = LENGTH;
        }
        m = METERS.matcher(t);
        if (c.length == 0 && m.find()) {
            c.length = Double.parseDouble(m.group(1));
            t = cut(t, m);
            if (c.kind == NONE) c.kind = LENGTH;
        }
        m = U.matcher(t);
        if (m.find() && (c.kind == RACK || c.kind == NONE)) {
            c.sizeU = (int) Double.parseDouble(m.group(1));
            if (c.kind == NONE) c.kind = RACK;
            t = cut(t, m);
        }

        // quantity
        m = COUNT_AFTER.matcher(t);
        if (m.find()) {
            c.count = Double.parseDouble(m.group(1));
            t = cut(t, m);
        } else {
            String[] w = t.split("\\s+");
            Double lead = number(w[0]);
            if (lead != null && w.length > 1 && !isUnitWord(w[1])) {
                c.count = lead;
                t = t.substring(w[0].length()).trim();
            } else if (w.length > 1) {
                Double tail = NUM_WORDS.get(w[w.length - 1]);
                if (tail != null) {
                    c.count = tail;
                    t = t.substring(0, t.length() - w[w.length - 1].length()).trim();
                }
            }
        }
        if (c.count <= 0) c.count = 1;

        // material / color
        for (String mat : MATERIALS) if (containsWord(t, mat)) { c.material = mat; break; }
        if (c.material.isEmpty() && (low.contains("\u05E4\u05D9 \u05D5\u05D9 \u05E1\u05D9") || low.contains("\u05E4\u05D9\u05D5\u05D9\u05E1\u05D9"))) c.material = "PVC";
        if (c.material.isEmpty() && alu && c.kind == AREA) c.material = "\u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD";
        for (String col : COLORS) if (containsWord(t, col)) { c.color = col; break; }

        t = t.replaceAll("\\s+", " ").replaceAll("^(\u05E9\u05DC|\u05E2\u05DD|\u05D1)\\s+", "").trim();
        if (t.isEmpty()) return null;
        c.text = t;
        attach(c, match(t, category, catalog));
        return c;
    }

    private static boolean containsWord(String t, String w) {
        return (" " + t + " ").contains(" " + w + " ") || (" " + t + " ").contains(" \u05D4" + w + " ") || (" " + t + " ").contains(" \u05D1" + w + " ");
    }

    private static double toCm(double v, String unit, boolean assumeMeters) {
        if (unit == null) return assumeMeters ? v * 100 : v;
        if (unit.startsWith("\u05DE\"\u05DE") || unit.startsWith("\u05DE\u05DE") || unit.startsWith("\u05DE\u05D9\u05DC\u05D9")) return v / 10.0;
        if (unit.startsWith("\u05DE\u05D8\u05E8") || unit.equals("\u05DE'")) return v * 100;
        return v;
    }

    private static String cut(String t, Matcher m) {
        return (t.substring(0, m.start()) + " " + t.substring(m.end())).replaceAll("\\s+", " ").trim();
    }

    private static boolean isNumber(String s) {
        return s.matches("\\d+(?:\\.\\d+)?");
    }

    private static Double number(String s) {
        if (isNumber(s)) return Double.parseDouble(s);
        return NUM_WORDS.get(s);
    }

    private static boolean isUnitWord(String s) {
        String l = s.toLowerCase(Locale.ROOT);
        for (String u : UNIT_AFTER_NUMBER) if (l.equals(u)) return true;
        return false;
    }

    // ------------------------------------------------------------------ matching

    /** Rough Hebrew stem: final letters, one leading \u05D4/\u05D5, plural \u05D9\u05DD/\u05D5\u05EA. */
    static String stem(String w) {
        String s = w.toLowerCase(Locale.ROOT).replaceAll("[\"'\u05F3\u05F4()\\-]", "")
                .replace('\u05DA', '\u05DB').replace('\u05DD', '\u05DE').replace('\u05DF', '\u05E0')
                .replace('\u05E3', '\u05E4').replace('\u05E5', '\u05E6');
        if (s.length() > 3 && (s.charAt(0) == '\u05D5')) s = s.substring(1);
        if (s.length() > 3 && (s.charAt(0) == '\u05D4')) s = s.substring(1);
        if (s.length() > 4 && (s.endsWith("\u05D9\u05DE") || s.endsWith("\u05D5\u05EA"))) s = s.substring(0, s.length() - 2);
        if (s.length() > 3 && s.endsWith("\u05D4")) s = s.substring(0, s.length() - 1);
        if (s.length() > 3 && s.endsWith("\u05EA") && !s.endsWith("\u05D9\u05EA")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static boolean same(String a, String b) {
        if (a.equals(b)) return true;
        String s = a.length() <= b.length() ? a : b, l = a.length() <= b.length() ? b : a;
        return s.length() >= 3 && l.startsWith(s) && l.length() - s.length() <= 2;
    }

    private static boolean inStems(String s, String[] words) {
        for (String w : words) if (same(s, stem(w))) return true;
        return false;
    }

    private static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        for (String w : s.split("[\\s,/\\-()]+")) {
            if (w.isEmpty()) continue;
            String st = stem(w);
            if (st.length() >= 2 || isNumber(st)) out.add(st);
        }
        return out;
    }

    static Ref match(String text, String category, List<Ref> catalog) {
        if (catalog == null || catalog.isEmpty()) return null;
        List<String> said = tokens(text);
        Ref best = null;
        double bestScore = 0;
        int bestHits = 0;
        for (Ref r : catalog) {
            List<String> name = tokens(r.name);
            if (name.isEmpty()) continue;
            int hits = 0;
            boolean strong = false;
            for (String n : name) {
                for (String s : said) {
                    if (same(n, s)) {
                        hits++;
                        if (n.length() >= 3 && !isNumber(n)) strong = true;
                        break;
                    }
                }
            }
            if (!strong) continue;
            double score = (double) hits / name.size() * 0.7 + (double) hits / Math.max(1, said.size()) * 0.3;
            if (!category.isEmpty() && r.category.equalsIgnoreCase(category)) score += 0.1;
            for (String s : said) if (same(name.get(0), s)) { score += 0.15; break; }   // the main noun matches
            if (score > bestScore || (score == bestScore && hits > bestHits)) {
                bestScore = score;
                bestHits = hits;
                best = r;
            }
        }
        return bestScore >= 0.5 ? best : null;
    }

    /** Default fields of quotes, plus the price-list categories (no duplicates, in order). */
    static List<String> categories(List<Ref> catalog, List<String> custom) {
        List<String> out = new ArrayList<>(Arrays.asList("\u05E8\u05E9\u05EA", "\u05EA\u05E7\u05E9\u05D5\u05E8\u05EA", "\u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD", "\u05D7\u05E9\u05DE\u05DC", "\u05DE\u05E6\u05DC\u05DE\u05D5\u05EA \u05D5\u05D0\u05D1\u05D8\u05D7\u05D4", "\u05DE\u05D7\u05E9\u05D1\u05D9\u05DD"));
        if (custom != null) for (String s : custom) if (!s.trim().isEmpty() && !out.contains(s.trim())) out.add(s.trim());
        if (catalog != null) for (Ref r : catalog) {
            String s = r.category.trim();
            if (!s.isEmpty() && !out.contains(s)) out.add(s);
        }
        return out;
    }
}
