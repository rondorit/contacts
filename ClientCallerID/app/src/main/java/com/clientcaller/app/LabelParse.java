package com.clientcaller.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads an equipment label from a photo: the barcodes found in it and its printed text (OCR) become the
 * serial number, the MAC address and the model. Pure logic, no Android (LabelParseTest).
 * A barcode is exact and the printed text may be misread, so a serial read from the text is replaced by a
 * barcode that is (almost) the same.
 */
final class LabelParse {
    private LabelParse() { }

    static final class Fields {
        String serial = "", mac = "", model = "";

        boolean empty() {
            return serial.isEmpty() && mac.isEmpty() && model.isEmpty();
        }
    }

    // "S/N: X", "SN X", "Serial No.: X", "SER. NO X", Hebrew "\u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9" (in a QR code). A separator is required (no "SNMP").
    private static final Pattern SERIAL = Pattern.compile(
            "(?i)(?:(?<![A-Z0-9])S\\s?/\\s?N|(?<![A-Z0-9])S\\.N\\.?|(?<![A-Z0-9])SN|(?<![A-Z0-9])SER(?:IAL)?\\.?(?:\\s*(?:NO|NUM|NUMBER|#)\\.?)?"
                    + "|\u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9|\u05DE\u05E1'? \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9)"
                    + "(?:\\s*[:#.=]\\s*|\\s+)([A-Z0-9][A-Z0-9\\-/]{3,39})");
    // "MAC: 00:1A:..", "MAC ID 001A..", "MAC Address 00-1A-..": the letter O read for a zero is fixed.
    private static final Pattern MAC_LABEL = Pattern.compile(
            "(?i)(?<![A-Z0-9])(?:[LW]AN\\s*)?MAC(?:\\s*(?:ADDR(?:ESS)?|ID|NO)\\.?)?(?:\\s*[:#.=]\\s*|\\s+)([0-9A-FO](?:[0-9A-FO]|[:\\-. ](?=[0-9A-FO])){11,16})");
    // A MAC written with separators anywhere: 00:1A:2B:3C:4D:5E, 00-1A-.., 001a.2b3c.4d5e
    private static final Pattern MAC_SEP = Pattern.compile(
            "(?i)(?<![0-9A-F:\\-.])((?:[0-9A-F]{2}([:\\-])){5}[0-9A-F]{2}|(?:[0-9A-F]{4}\\.){2}[0-9A-F]{4})(?![0-9A-F])");
    // "Model: X", "Model No. X", "MOD: X" - the rest of the line
    private static final Pattern MODEL = Pattern.compile(
            "(?im)(?<![A-Z0-9])(?:MODEL(?:\\s*(?:NO|NAME|NUMBER|NUM)\\.?)?|MOD\\.?)(?:\\s*[:#.=]\\s*|\\s+)([A-Z0-9][^\\n;|]{0,39})");
    // Lines whose number is not the serial: part number, product code, IMEI, password / Wi-Fi key
    private static final Pattern OTHER = Pattern.compile(
            "(?i)(?<![A-Z0-9])(?:P\\s?/\\s?N|PN|PART|EAN|UPC|GTIN|IMEI|ICCID|PIN|WPS|KEY|PASS(?:WORD)?|PWD|SSID|WIFI|WLAN|FCC\\s*ID|IC)(?:\\s*[:#.=]\\s*|\\s+)([A-Z0-9][A-Z0-9\\-/]{3,39})");
    private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9\\-/]{3,39}");

    static Fields parse(List<String> codes, String text) {
        Fields f = new Fields();
        List<String> cs = new ArrayList<>();
        if (codes != null) for (String c : codes) if (c != null && !c.trim().isEmpty() && !cs.contains(c.trim())) cs.add(c.trim());
        String tx = text == null ? "" : text;

        // 1. labelled values inside a barcode (a QR code "SN:..;MAC:..") - exact
        for (String c : cs) {
            if (f.serial.isEmpty()) f.serial = labelled(SERIAL, c);
            if (f.mac.isEmpty()) f.mac = labelledMac(c);
            if (f.model.isEmpty()) f.model = model(c);
        }
        boolean serialFromCode = !f.serial.isEmpty();
        // 2. labelled values in the printed text
        if (f.serial.isEmpty()) f.serial = labelled(SERIAL, tx);
        if (f.mac.isEmpty()) f.mac = labelledMac(tx);
        if (f.model.isEmpty()) f.model = model(tx);

        // 3. a barcode that is a MAC by itself
        if (f.mac.isEmpty()) {
            for (String c : cs) {
                String m = bareMac(c);
                if (!m.isEmpty()) { f.mac = m; break; }
            }
        }
        // 4. a MAC with separators in the text
        if (f.mac.isEmpty()) {
            Matcher m = MAC_SEP.matcher(tx);
            if (m.find()) f.mac = normMac(m.group(1));
        }

        // 5. the serial from the plain barcodes (not the MAC, not a product code, not a part number / key)
        List<String> others = new ArrayList<>();
        Matcher om = OTHER.matcher(tx);
        while (om.find()) others.add(om.group(1).toUpperCase(Locale.ROOT));
        List<String> cand = new ArrayList<>();
        String macHex = f.mac.replace(":", "");
        for (String c : cs) {
            String v = c.replaceFirst("(?i)^(?:S\\s?/\\s?N|SN|SERIAL)\\s*[:#.=]?\\s*", "");
            if (!PLAIN.matcher(v).matches()) continue;
            String up = v.toUpperCase(Locale.ROOT);
            if (!bareMac(v).isEmpty() || (!macHex.isEmpty() && up.replaceAll("[^0-9A-F]", "").equals(macHex))) continue;
            if (up.matches("\\d{8}|\\d{12,14}")) continue;          // EAN / UPC / GTIN product code
            if (others.contains(up)) continue;
            if (!f.model.isEmpty() && up.equalsIgnoreCase(f.model.replace(" ", ""))) continue;
            cand.add(v);
        }
        if (!f.serial.isEmpty() && !serialFromCode) {
            for (String c : cand) {
                if (c.equalsIgnoreCase(f.serial) || (c.length() >= 5 && dist(c.toUpperCase(Locale.ROOT), f.serial.toUpperCase(Locale.ROOT)) <= 2)) {
                    f.serial = c;
                    break;
                }
            }
        } else if (f.serial.isEmpty() && !cand.isEmpty()) {
            f.serial = cand.get(0);
        }
        return f;
    }

    private static String labelled(Pattern p, String s) {
        Matcher m = p.matcher(s);
        while (m.find()) {
            String v = m.group(1).replaceAll("[\\-/]+$", "");
            if (v.matches(".*\\d.*")) return v;                     // "S/N: Number" is a heading, not a value
        }
        return "";
    }

    private static String labelledMac(String s) {
        Matcher m = MAC_LABEL.matcher(s);
        while (m.find()) {
            String hex = m.group(1).toUpperCase(Locale.ROOT).replace('O', '0').replaceAll("[^0-9A-F]", "");
            if (hex.length() >= 12) {
                String v = normMac(hex.substring(0, 12));
                if (!v.isEmpty()) return v;
            }
        }
        return "";
    }

    private static String model(String s) {
        Matcher m = MODEL.matcher(s);
        while (m.find()) {
            String v = m.group(1).trim().replaceAll("\\s{2,}.*$", "");
            if (v.length() > 30) v = v.substring(0, 30).trim();
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    /** A barcode that holds only a MAC: with separators, or 12 hex characters (not all digits - that is a UPC code). */
    static String bareMac(String c) {
        String v = c == null ? "" : c.trim().replaceFirst("(?i)^MAC\\s*[:#.=]?\\s*", "");
        if (MAC_SEP.matcher(v).matches()) return normMac(v);
        if (v.matches("(?i)[0-9A-F]{12}") && !v.matches("\\d{12}")) return normMac(v);
        return "";
    }

    static String normMac(String s) {
        String h = s == null ? "" : s.replaceAll("[^0-9A-Fa-f]", "").toUpperCase(Locale.ROOT);
        if (h.length() != 12 || h.equals("000000000000") || h.equals("FFFFFFFFFFFF")) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 12; i += 2) b.append(i == 0 ? "" : ":").append(h, i, i + 2);
        return b.toString();
    }

    /** Edit distance (small strings). */
    static int dist(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++)
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }
}
