package com.clientcaller.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * The client table: reads Excel (.xlsx) or CSV, finds the phone and name columns,
 * and looks clients up by phone number. Plain Java, no Android dependencies.
 */
public class ClientStore {

    public final List<String> headers = new ArrayList<>();
    public final List<List<String>> rows = new ArrayList<>();
    public final List<Integer> phoneCols = new ArrayList<>();
    public int nameCol = 0;
    /**
     * \uD83D\uDCC7 Rows from this index on are the phone's contacts (not in the client file): shown and searched like clients,
     * never saved / exported / uploaded. -1 = none. Editing such a row makes it a real client (it moves before this index).
     */
    public int own = -1;
    public int ownRows() { return own < 0 ? rows.size() : Math.min(own, rows.size()); }
    public boolean isContact(int r) { return own >= 0 && r >= own && r < rows.size(); }
    private final Map<String, Integer> byPhone = new HashMap<>();
    /** Phone numbers found in any other column (e.g. "extra phone", "contact"), used when the phone columns have no match. */
    private final Map<String, Integer> byPhoneAny = new HashMap<>();

    private static final String[] PHONE_WORDS = {
            "phone", "tel", "mobile", "cell",
            "\u05D8\u05DC\u05E4\u05D5\u05DF", "\u05D8\u05DC.", "\u05D8\u05DC'", "\u05E0\u05D9\u05D9\u05D3", "\u05E4\u05DC\u05D0\u05E4\u05D5\u05DF", "\u05E1\u05DC\u05D5\u05DC\u05E8", "\u05E1\u05DC\u05D5\u05DC\u05D0\u05E8",
            "\u05E4\u05DC\u05E4\u05D5\u05DF", "\u05E0\u05D9\u05D9\u05D7"
    };
    private static final String[] NAME_WORDS = {
            "name", "\u05E9\u05DD", "client", "customer", "\u05DC\u05E7\u05D5\u05D7", "company", "\u05D7\u05D1\u05E8\u05D4", "\u05E2\u05E1\u05E7"
    };
    /** Titles that are the whole name, best first (lower case, "_" as a space). */
    private static final String[] FULL_NAMES = {
            "\u05E9\u05DD \u05DE\u05DC\u05D0", "full name", "fullname", "\u05E9\u05DD", "name", "\u05E9\u05DD \u05DC\u05E7\u05D5\u05D7", "\u05E9\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7", "client name", "customer name"
    };
    /** A part of a name, or not a person's name. */
    private static final java.util.regex.Pattern NAME_PART = java.util.regex.Pattern.compile(
            "first|last|sur|given|family|middle|user ?name|\u05E4\u05E8\u05D8\u05D9|\u05DE\u05E9\u05E4\u05D7\u05D4|\u05E9\u05DD \u05DE\u05E9\u05EA\u05DE\u05E9");
    private static String normHeader(String h) {
        return (h == null ? "" : h).toLowerCase(Locale.ROOT).replaceAll("[_\\s]+", " ").trim();
    }
    private static final String REL_NS =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    // ------------------------------------------------------------------ loading

    /** Builds the table from raw rows; the first non-empty row is the header row. */
    public void load(List<List<String>> table) {
        headers.clear();
        rows.clear();
        own = -1;
        int start = 0;
        while (start < table.size() && isBlank(table.get(start))) start++;
        if (start < table.size()) {
            int width = 0;
            for (List<String> r : table) width = Math.max(width, r.size());
            List<String> h = table.get(start);
            for (int c = 0; c < width; c++) {
                String v = c < h.size() ? h.get(c).trim() : "";
                headers.add(v.isEmpty() ? T.t("\u05E2\u05DE\u05D5\u05D3\u05D4 ") + (c + 1) : v);
            }
            for (int i = start + 1; i < table.size(); i++) {
                List<String> r = table.get(i);
                if (isBlank(r)) continue;
                List<String> row = new ArrayList<>();
                for (int c = 0; c < width; c++) row.add(c < r.size() ? r.get(c).trim() : "");
                rows.add(row);
            }
        }
        detectColumns();
        index();
    }

    private void detectColumns() {
        phoneCols.clear();
        for (int c = 0; c < headers.size(); c++) {
            String h = headers.get(c).toLowerCase(Locale.ROOT).trim();
            boolean match = h.equals("\u05D8\u05DC");
            for (String w : PHONE_WORDS) if (h.contains(w)) match = true;
            if (match) phoneCols.add(c);
        }
        if (phoneCols.isEmpty()) {
            // No header says "phone": pick columns whose values mostly look like phone numbers.
            for (int c = 0; c < headers.size(); c++) {
                int filled = 0, phoney = 0;
                for (List<String> r : rows) {
                    String v = r.get(c);
                    if (v.isEmpty()) continue;
                    filled++;
                    if (looksLikePhone(v)) phoney++;
                }
                if (filled > 0 && phoney * 10 >= filled * 6) phoneCols.add(c);
            }
        }
        nameCol = -1;
        // A column titled exactly "sp" holds the client name.
        for (int c = 0; c < headers.size(); c++) {
            if (!phoneCols.contains(c) && headers.get(c).trim().equalsIgnoreCase("sp")) { nameCol = c; break; }
        }
        if (nameCol >= 0) return;
        // The whole name before a part of it: a column titled "full name" / the Hebrew for "name" wins over "First Name" / "Surename".
        for (String w : FULL_NAMES) {
            for (int c = 0; c < headers.size(); c++) {
                if (!phoneCols.contains(c) && normHeader(headers.get(c)).equals(w)) { nameCol = c; return; }
            }
        }
        for (String w : NAME_WORDS) {
            for (int c = 0; c < headers.size(); c++) {
                if (phoneCols.contains(c)) continue;
                String h = normHeader(headers.get(c));
                if (!NAME_PART.matcher(h).find() && h.contains(w)) { nameCol = c; return; }
            }
        }
        outer:
        for (String w : NAME_WORDS) {
            for (int c = 0; c < headers.size(); c++) {
                if (phoneCols.contains(c)) continue;
                if (headers.get(c).toLowerCase(Locale.ROOT).contains(w)) {
                    nameCol = c;
                    break outer;
                }
            }
        }
        if (nameCol < 0) {
            for (int c = 0; c < headers.size(); c++) {
                if (!phoneCols.contains(c)) { nameCol = c; break; }
            }
        }
        if (nameCol < 0) nameCol = 0;
    }

    /** Rebuilds the phone lookup after rows were added from outside (the phone's contacts). */
    public void reindex() { index(); }

    private void index() {
        byPhone.clear();
        byPhoneAny.clear();
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            for (int c : phoneCols) {
                for (String part : phoneParts(row.get(c))) {
                    String k = key(part);
                    if (!byPhone.containsKey(k)) byPhone.put(k, r);
                }
            }
            for (int c = 0; c < row.size(); c++) {
                if (phoneCols.contains(c)) continue;
                for (String part : phoneParts(row.get(c))) {
                    if (!looksLikePhone(part)) continue;
                    String k = key(part);
                    if (!byPhoneAny.containsKey(k)) byPhoneAny.put(k, r);
                }
            }
        }
    }

    // ------------------------------------------------------------------ phone numbers

    /**
     * Comparison key for a phone number, so that "050-123-4567", "+972 50 1234567",
     * "00972501234567" and an Excel number cell 501234567 all match.
     */
    public static String key(String raw) {
        if (raw == null) return "";
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '0' && ch <= '9') d.append(ch);
        }
        String s = d.toString();
        if (s.startsWith("00")) s = s.substring(2);
        if (s.startsWith("972") && s.length() >= 11) s = s.substring(3);
        int i = 0;
        while (i < s.length() - 1 && s.charAt(i) == '0') i++;
        s = s.substring(i);
        if (s.length() > 9) s = s.substring(s.length() - 9);
        return s;
    }

    /** An Israeli number written the usual way ("054-344-3332", "04-820-2265"); other numbers as given. */
    public static String pretty(String raw) {
        if (raw == null) return "";
        String digits = raw.replaceAll("[^0-9]", "");
        boolean intl = raw.trim().startsWith("+") || digits.startsWith("00");
        if (intl && !digits.replaceFirst("^00", "").startsWith("972")) return raw.trim();
        String k = key(raw);
        if (!israeli(raw)) return raw.trim();
        if (k.length() == 9) return "0" + k.substring(0, 2) + "-" + k.substring(2, 5) + "-" + k.substring(5);
        return "0" + k.charAt(0) + "-" + k.substring(1, 4) + "-" + k.substring(4);
    }

    /** A complete Israeli number: mobile / 07x (9 digits) or a landline (8 digits), nothing extra. */
    public static boolean israeli(String raw) {
        if (raw == null) return false;
        String d = raw.replaceAll("[^0-9]", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("972")) d = d.substring(3);
        if (d.startsWith("0")) d = d.substring(1);
        if (d.length() == 9) return d.charAt(0) == '5' || d.charAt(0) == '7';
        if (d.length() == 8) return "23489".indexOf(d.charAt(0)) >= 0;
        return false;
    }

    /** An Israeli mobile number (05x), the kind WhatsApp works with. */
    public static boolean mobile(String raw) {
        return israeli(raw) && key(raw).length() == 9 && key(raw).charAt(0) == '5';
    }

    /** A cell may hold several numbers: "050-1234567 / 09-8765432". */
    public static List<String> phoneParts(String cell) {
        List<String> out = new ArrayList<>();
        if (cell == null) return out;
        for (String p : cell.split("[,;/|\\n]+")) {
            p = p.trim();
            if (key(p).length() >= 7) out.add(p);
        }
        return out;
    }

    private static boolean looksLikePhone(String v) {
        return v.matches("[+0-9()\\-\\s.]{7,}") && key(v).length() >= 8;
    }

    /** Row index of the client with this phone number, or -1. */
    /** Only the phone columns (no guessing from other columns). */
    public int findPrimary(String number) {
        String k = key(number);
        if (k.length() < 7) return -1;
        Integer r = byPhone.get(k);
        return r == null ? -1 : r;
    }

    /** Found only in a non-phone column (e.g. "contact person"): may be someone else's row. */
    public int findOther(String number) {
        String k = key(number);
        if (k.length() < 7) return -1;
        Integer r = byPhoneAny.get(k);
        return r == null ? -1 : r;
    }

    public int find(String number) {
        String k = key(number);
        if (k.length() < 7) return -1;
        Integer r = byPhone.get(k);
        if (r == null) r = byPhoneAny.get(k);
        return r == null ? -1 : r;
    }

    // ------------------------------------------------------------------ display helpers

    public String name(int r) {
        String v = rows.get(r).get(nameCol);
        if (!v.isEmpty()) return v;
        String p = firstPhone(r);
        return p.isEmpty() ? T.t("\u05DC\u05E7\u05D5\u05D7") : p;
    }

    /** Index of the column with this title; adds it (empty in all rows) if missing. */
    public int ensureColumn(String title) {
        for (int c = 0; c < headers.size(); c++) if (headers.get(c).trim().equals(title)) return c;
        headers.add(title);
        for (List<String> row : rows) while (row.size() < headers.size()) row.add("");
        return headers.size() - 1;
    }

    /** Sets one cell (tabs/new lines become spaces). */
    public void setCell(int r, int c, String v) {
        if (r < 0 || r >= rows.size() || c < 0) return;
        List<String> row = rows.get(r);
        while (row.size() <= c) row.add("");
        row.set(c, v == null ? "" : v.replace("\t", " ").replace("\r", "").replace("\n", " / ").trim());
    }

    /** Adds a new client (r < 0) or replaces row r. */
    public int setRow(int r, List<String> values) {
        List<String> row = new ArrayList<>();
        for (int c = 0; c < headers.size(); c++) {
            String v = c < values.size() && values.get(c) != null ? values.get(c).trim() : "";
            row.add(v.replace("\t", " ").replace("\n", " "));
        }
        if (r < 0 || r >= rows.size()) {
            if (own >= 0) { rows.add(own, row); r = own; own++; }   // a new client goes before the contacts
            else { rows.add(row); r = rows.size() - 1; }
        } else if (isContact(r)) {   // an edited contact becomes a client of the file
            rows.remove(r); rows.add(own, row); r = own; own++;
        } else {
            rows.set(r, row);
        }
        index();
        return r;
    }

    public void removeRow(int r) {
        if (r >= 0 && r < rows.size()) { rows.remove(r); if (own >= 0 && r < own) own--; }
        index();
    }

    /** Writes the whole client table as an Excel (.xlsx) file, right-to-left sheet. */
    public void writeXlsx(java.io.OutputStream out) throws IOException {
        writeXlsx(out, T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"));
    }

    public void writeXlsx(java.io.OutputStream out, String sheetName) throws IOException {
        java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(out);
        String head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
        String pkg = "http://schemas.openxmlformats.org/package/2006/";
        String off = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
        String main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
        put(z, "[Content_Types].xml", head + "<Types xmlns=\"" + pkg + "content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "</Types>");
        put(z, "_rels/.rels", head + "<Relationships xmlns=\"" + pkg + "relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + off + "/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>");
        put(z, "xl/workbook.xml", head + "<workbook xmlns=\"" + main + "\" xmlns:r=\"" + off + "\">"
                + "<sheets><sheet name=\"" + xml(sheetName) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        put(z, "xl/_rels/workbook.xml.rels", head + "<Relationships xmlns=\"" + pkg + "relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + off + "/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "</Relationships>");
        StringBuilder sb = new StringBuilder(head);
        sb.append("<worksheet xmlns=\"").append(main).append("\">")
                .append("<sheetViews><sheetView rightToLeft=\"1\" workbookViewId=\"0\"/></sheetViews><sheetData>");
        List<List<String>> all = new ArrayList<>();
        all.add(headers);
        all.addAll(rows.subList(0, ownRows()));   // not the phone's contacts
        for (int r = 0; r < all.size(); r++) {
            sb.append("<row r=\"").append(r + 1).append("\">");
            List<String> row = all.get(r);
            for (int c = 0; c < row.size(); c++) {
                String v = row.get(c);
                if (v == null || v.isEmpty()) continue;
                sb.append("<c r=\"").append(colName(c)).append(r + 1).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        .append(xml(v)).append("</t></is></c>");
            }
            sb.append("</row>");
        }
        sb.append("</sheetData></worksheet>");
        put(z, "xl/worksheets/sheet1.xml", sb.toString());
        z.finish();
        z.flush();
    }

    private static void put(java.util.zip.ZipOutputStream z, String name, String content) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static String colName(int c) {
        StringBuilder sb = new StringBuilder();
        c++;
        while (c > 0) {
            int m = (c - 1) % 26;
            sb.insert(0, (char) ('A' + m));
            c = (c - 1) / 26;
        }
        return sb.toString();
    }

    private static String xml(String v) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length(); i++) {
            char ch = v.charAt(i);
            if (ch == '&') sb.append("&amp;");
            else if (ch == '<') sb.append("&lt;");
            else if (ch == '>') sb.append("&gt;");
            else if (ch == '"') sb.append("&quot;");
            else if (ch < 0x20 && ch != '\t') sb.append(' ');
            else sb.append(ch);
        }
        return sb.toString();
    }

    /** Uses the given column as the client name (chosen by the user). */
    public void setNameColumn(int c) {
        if (c >= 0 && c < headers.size()) nameCol = c;
    }

    public void setPhoneColumns(List<Integer> cols) {
        phoneCols.clear();
        for (int c : cols) if (c >= 0 && c < headers.size()) phoneCols.add(c);
        if (phoneCols.contains(nameCol)) {
            for (int c = 0; c < headers.size(); c++) if (!phoneCols.contains(c)) { nameCol = c; break; }
        }
        index();
    }

    /** Comparison keys of all phone numbers of a client. */
    public List<String> keysForRow(int r) {
        List<String> out = new ArrayList<>();
        for (int c : phoneCols) {
            for (String p : phoneParts(rows.get(r).get(c))) out.add(key(p));
        }
        return out;
    }

    public String firstPhone(int r) {
        for (int c : phoneCols) {
            List<String> parts = phoneParts(rows.get(r).get(c));
            if (!parts.isEmpty()) return parts.get(0);
        }
        return "";
    }

    /** Headers of the mobile-number column ("\u05E1\u05DC\u05D5\u05DC\u05D0\u05E8" in the client Excel). */
    private static final String[] MOBILE_WORDS = {"\u05E1\u05DC\u05D5\u05DC\u05D0\u05E8", "\u05E1\u05DC\u05D5\u05DC\u05E8", "\u05E0\u05D9\u05D9\u05D3", "\u05E4\u05DC\u05D0\u05E4\u05D5\u05DF", "\u05E4\u05DC\u05E4\u05D5\u05DF", "mobile", "cell"};

    /**
     * The client's number for calling / WhatsApp: the "\u05E1\u05DC\u05D5\u05DC\u05D0\u05E8" column first, then any Israeli mobile number
     * in the row's phone columns, then the first phone (firstPhone takes the left-most column, often a landline).
     */
    public String mobilePhone(int r) {
        if (r < 0 || r >= rows.size()) return "";
        List<String> row = rows.get(r);
        for (int c = 0; c < headers.size(); c++) {
            String h = headers.get(c).toLowerCase(Locale.ROOT).trim();
            boolean mob = false;
            for (String w : MOBILE_WORDS) if (h.contains(w)) { mob = true; break; }
            if (!mob || c >= row.size()) continue;
            List<String> parts = phoneParts(row.get(c));
            if (!parts.isEmpty()) return parts.get(0);
        }
        for (int c : phoneCols) {
            if (c >= row.size()) continue;
            for (String p : phoneParts(row.get(c))) if (mobile(p)) return p;
        }
        return firstPhone(r);
    }

    /** All non-empty fields except the name, one "Header: value" per line. */
    public String details(int r) {
        StringBuilder sb = new StringBuilder();
        List<String> row = rows.get(r);
        for (int c = 0; c < headers.size(); c++) {
            if (c == nameCol || row.get(c).isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(headers.get(c)).append(": ").append(row.get(c));
        }
        return sb.toString();
    }

    /** Rows matching a name/text or phone-digits search. Empty query returns everything. */
    /**
     * A MAC address in the query, as its hex digits in capitals ("aa:bb:cc", "AA-BB-CC", "aabb.cc" -> "AABBCC"), or "" when the
     * query is not a (partial) MAC. MAC addresses match whatever the case and the separators (: - . space).
     */
    static String macQuery(String q) {
        String t = q == null ? "" : q.trim();
        String k = t.replaceAll("[:\\-. ]", "").toUpperCase(Locale.ROOT);
        if (k.length() < 4 || k.length() > 12 || !k.matches("[0-9A-F]+")) return "";
        // a plain number is a phone / an apartment, not a MAC: needs a hex letter or a MAC separator
        return k.matches(".*[A-F].*") || t.matches(".*[0-9A-Fa-f]{2}[:\\-.][0-9A-Fa-f]{2}.*") ? k : "";
    }
    /** The text without MAC separators, in capitals - for [macQuery]. */
    static String macText(String v) { return v == null ? "" : v.replaceAll("[:\\-. ]", "").toUpperCase(Locale.ROOT); }

    public List<Integer> search(String query) {
        List<Integer> out = new ArrayList<>();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String qd = digits(q);
        if (qd.startsWith("0")) qd = qd.substring(1);
        boolean byDigits = qd.length() >= 3 && qd.length() * 2 >= q.replace(" ", "").length();
        final String mq = macQuery(query);   // a MAC: any case, any separators
        for (int r = 0; r < rows.size(); r++) {
            if (q.isEmpty()) { out.add(r); continue; }
            boolean hit = false;
            for (String v : rows.get(r)) {
                if (v.toLowerCase(Locale.ROOT).contains(q) || (!mq.isEmpty() && macText(v).contains(mq))) { hit = true; break; }
            }
            if (!hit && byDigits) {
                for (int c : phoneCols) {
                    if (digits(rows.get(r).get(c)).contains(qd)) { hit = true; break; }
                }
            }
            if (hit) out.add(r);
        }
        return out;
    }

    private static String digits(String s) {
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '0' && ch <= '9') d.append(ch);
        }
        return d.toString();
    }

    private static boolean isBlank(List<String> r) {
        for (String v : r) if (v != null && !v.trim().isEmpty()) return false;
        return true;
    }

    // ------------------------------------------------------------------ saving

    public void saveFile(File f) throws IOException {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            writeLine(w, headers);
            for (List<String> r : rows.subList(0, ownRows())) writeLine(w, r);   // not the phone's contacts
        }
    }

    public void loadFile(File f) throws IOException {
        String text;
        try (InputStream in = new FileInputStream(f)) {
            text = new String(readAll(in), StandardCharsets.UTF_8);
        }
        List<List<String>> table = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (line.isEmpty()) continue;
            List<String> row = new ArrayList<>();
            for (String cell : line.split("\t", -1)) row.add(unescape(cell));
            table.add(row);
        }
        load(table);
    }

    private static void writeLine(Writer w, List<String> cells) throws IOException {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) w.write('\t');
            w.write(cells.get(i).replace("\\", "\\\\").replace("\t", "\\t")
                    .replace("\r", "").replace("\n", "\\n"));
        }
        w.write('\n');
    }

    private static String unescape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                sb.append(n == 't' ? '\t' : n == 'n' ? '\n' : n);
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ file reading

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    /** Reads an .xlsx or .csv file into raw rows. */
    public static List<List<String>> readTable(byte[] data) throws Exception {
        if (data.length >= 2 && data[0] == 'P' && data[1] == 'K') {
            return readXlsx(new ByteArrayInputStream(data));
        }
        if (data.length >= 4 && (data[0] & 0xFF) == 0xD0 && (data[1] & 0xFF) == 0xCF) {
            throw new IOException(T.t("\u05D6\u05D4\u05D5 \u05E7\u05D5\u05D1\u05E5 xls \u05D9\u05E9\u05DF. \u05D1\u05D0\u05E7\u05E1\u05DC \u05D1\u05D7\u05E8 \u05E9\u05DE\u05D9\u05E8\u05D4 \u05D1\u05E9\u05DD > \u05D7\u05D5\u05D1\u05E8\u05EA \u05E2\u05D1\u05D5\u05D3\u05D4 \u05E9\u05DC Excel (.xlsx) \u05D5\u05D9\u05D9\u05D1\u05D0 \u05D0\u05D5\u05EA\u05D5."));
        }
        return readCsv(data);
    }

    public static List<List<String>> readCsv(byte[] data) {
        String text = new String(data, StandardCharsets.UTF_8);
        if (text.indexOf('\uFFFD') >= 0 && Charset.isSupported("windows-1255")) {
            text = new String(data, Charset.forName("windows-1255")); // Hebrew Excel CSV
        }
        if (text.startsWith("\uFEFF")) text = text.substring(1);

        int nl = text.indexOf('\n');
        String first = nl < 0 ? text : text.substring(0, nl);
        char delim = ',';
        int best = count(first, ',');
        if (count(first, ';') > best) { delim = ';'; best = count(first, ';'); }
        if (count(first, '\t') > best) delim = '\t';

        List<List<String>> out = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder f = new StringBuilder();
        boolean quoted = false;
        int len = text.length();
        for (int i = 0; i < len; i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < len && text.charAt(i + 1) == '"') { f.append('"'); i++; }
                    else quoted = false;
                } else {
                    f.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == delim) {
                row.add(f.toString());
                f.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < len && text.charAt(i + 1) == '\n') i++;
                row.add(f.toString());
                f.setLength(0);
                out.add(row);
                row = new ArrayList<>();
            } else {
                f.append(ch);
            }
        }
        if (f.length() > 0 || !row.isEmpty()) {
            row.add(f.toString());
            out.add(row);
        }
        return out;
    }

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    /** Reads the first worksheet of an .xlsx file. */
    public static List<List<String>> readXlsx(InputStream in) throws Exception {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String n = e.getName().replace('\\', '/');
                if (n.startsWith("/")) n = n.substring(1);
                if (n.startsWith("xl/") && (n.endsWith(".xml") || n.endsWith(".rels"))) {
                    files.put(n, readAll(z));
                }
            }
        }

        List<String> shared = new ArrayList<>();
        byte[] ss = files.get("xl/sharedStrings.xml");
        if (ss != null) {
            Element sst = parse(ss).getDocumentElement();
            for (Element si : children(sst, "si")) shared.add(text(si));
        }

        String path = firstSheetPath(files);
        byte[] sheet = path == null ? null : files.get(path);
        if (sheet == null) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D2\u05D9\u05DC\u05D9\u05D5\u05DF \u05D1\u05E7\u05D5\u05D1\u05E5"));

        List<List<String>> out = new ArrayList<>();
        NodeList sd = parse(sheet).getElementsByTagNameNS("*", "sheetData");
        if (sd.getLength() == 0) return out;
        for (Element rowEl : children((Element) sd.item(0), "row")) {
            List<String> row = new ArrayList<>();
            int next = 0;
            for (Element c : children(rowEl, "c")) {
                String ref = c.getAttribute("r");
                int col = ref.isEmpty() ? next : colIndex(ref);
                String t = c.getAttribute("t");
                String v = childText(c, "v");
                String val;
                if ("s".equals(t)) {
                    try { val = shared.get(Integer.parseInt(v.trim())); } catch (Exception ex) { val = ""; }
                } else if ("inlineStr".equals(t)) {
                    List<Element> is = children(c, "is");
                    val = is.isEmpty() ? "" : text(is.get(0));
                } else if ("b".equals(t)) {
                    val = "1".equals(v.trim()) ? "TRUE" : "FALSE";
                } else if ("str".equals(t) || "e".equals(t)) {
                    val = v;
                } else {
                    val = cleanNumber(v);
                }
                while (row.size() < col) row.add("");
                if (row.size() == col) row.add(val); else row.set(col, val);
                next = col + 1;
            }
            out.add(row);
        }
        return out;
    }

    private static String firstSheetPath(Map<String, byte[]> files) throws Exception {
        byte[] wb = files.get("xl/workbook.xml");
        byte[] rels = files.get("xl/_rels/workbook.xml.rels");
        if (wb != null && rels != null) {
            NodeList sheets = parse(wb).getElementsByTagNameNS("*", "sheet");
            if (sheets.getLength() > 0) {
                String rid = ((Element) sheets.item(0)).getAttributeNS(REL_NS, "id");
                NodeList rl = parse(rels).getElementsByTagNameNS("*", "Relationship");
                for (int i = 0; i < rl.getLength(); i++) {
                    Element el = (Element) rl.item(i);
                    if (rid.equals(el.getAttribute("Id"))) {
                        String target = el.getAttribute("Target");
                        String p = target.startsWith("/") ? target.substring(1) : "xl/" + target;
                        if (files.containsKey(p)) return p;
                    }
                }
            }
        }
        List<String> names = new ArrayList<>();
        for (String n : files.keySet()) {
            if (n.startsWith("xl/worksheets/") && n.endsWith(".xml") && !n.contains("_rels")) names.add(n);
        }
        Collections.sort(names);
        return names.isEmpty() ? null : names.get(0);
    }

    private static Document parse(byte[] xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        try { f.setExpandEntityReferences(false); } catch (Exception ignored) { Err.log(ignored); }
        DocumentBuilder b = f.newDocumentBuilder();
        return b.parse(new ByteArrayInputStream(xml));
    }

    private static String localName(Node n) {
        String ln = n.getLocalName();
        if (ln == null) {
            ln = n.getNodeName();
            int i = ln.indexOf(':');
            if (i >= 0) ln = ln.substring(i + 1);
        }
        return ln;
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> out = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.ELEMENT_NODE && name.equals(localName(n))) out.add((Element) n);
        }
        return out;
    }

    private static String childText(Element parent, String name) {
        List<Element> c = children(parent, name);
        return c.isEmpty() ? "" : c.get(0).getTextContent();
    }

    /** Text of a shared/inline string: all <t> pieces, skipping phonetic hints. */
    private static String text(Element e) {
        StringBuilder sb = new StringBuilder();
        collectText(e, sb);
        return sb.toString();
    }

    private static void collectText(Element e, StringBuilder sb) {
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() != Node.ELEMENT_NODE) continue;
            String ln = localName(n);
            if ("t".equals(ln)) sb.append(n.getTextContent());
            else if (!"rPh".equals(ln)) collectText((Element) n, sb);
        }
    }

    private static int colIndex(String ref) {
        int col = 0;
        for (int i = 0; i < ref.length(); i++) {
            char ch = Character.toUpperCase(ref.charAt(i));
            if (ch < 'A' || ch > 'Z') break;
            col = col * 26 + (ch - 'A' + 1);
        }
        return Math.max(0, col - 1);
    }

    private static String cleanNumber(String v) {
        v = v.trim();
        if (v.isEmpty()) return v;
        try {
            if (v.matches("-?[0-9.]+([eE][-+]?[0-9]+)?")) {
                String plain = new BigDecimal(v).stripTrailingZeros().toPlainString();
                return plain;
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return v;
    }
}
