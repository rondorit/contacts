package com.clientcaller.app;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A WhatsApp "Export chat" text: removes WhatsApp's own lines (encryption notice, "is a contact",
 * attachments, deleted / media omitted), keeps the last day of the conversation, and finds the chat
 * name (the client) and a subject (the first line of the latest message from the other side).
 */
final class WaExport {
    private WaExport() { }

    static final class Parsed {
        String chatName = "", title = "", body = "";
        /** Only the latest message (from the other side) / the whole cleaned chat. */
        String last = "", all = "";
    }

    // "16/11/2026, 08:20 - Name: text"   /   "[16/11/2026, 08:20:11] Name: text"   (also 12h with AM/PM)
    private static final Pattern LINE = Pattern.compile(
            "^\\[?(\\d{1,2}[./]\\d{1,2}[./]\\d{2,4}),?\\s+(\\d{1,2}:\\d{2})(?::\\d{2})?(?:\\s?[APap]\\.?[Mm]\\.?)?\\]?\\s*(?:-\\s+)?(.*)$");
    private static final Pattern HEADER = Pattern.compile("^(?:WhatsApp Chat with|\u05E9\u05D9\u05D7\u05EA WhatsApp \u05E2\u05DD|\u0427\u0430\u0442 WhatsApp \u0441)\\s+(.+)$");
    private static final Pattern SYSTEM = Pattern.compile(
            "(end-to-end encrypted|Messages and calls are|is a contact|\u05DE\u05D5\u05E6\u05E4\u05E0\u05D5\u05EA \u05DE\u05E7\u05E6\u05D4 \u05DC\u05E7\u05E6\u05D4|\u05D4\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D5\u05D4\u05E9\u05D9\u05D7\u05D5\u05EA|\u05D4\u05D5\u05D0 \u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8|\u0441\u043A\u0432\u043E\u0437\u043D\u044B\u043C \u0448\u0438\u0444\u0440\u043E\u0432\u0430\u043D\u0438\u0435\u043C|"
                    + "<Media omitted>|<\u05D4\u05DE\u05D3\u05D9\u05D4 \u05D4\u05D5\u05E9\u05DE\u05D8\u05D4>|<\u041C\u0435\u0434\u0438\u0430\u0444\u0430\u0439\u043B \u043E\u0442\u0441\u0443\u0442\u0441\u0442\u0432\u0443\u0435\u0442>|This message was deleted|\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D4\u05D6\u05D5 \u05E0\u05DE\u05D7\u05E7\u05D4|Missed voice call|Missed video call|"
                    + "\u05E9\u05D9\u05D7\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA \u05E9\u05DC\u05D0 \u05E0\u05E2\u05E0\u05EA\u05D4|null$)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FILE = Pattern.compile("^(?:\\u200E)?(.+?\\.[A-Za-z0-9]{2,5}) \\((?:file attached|\u05E7\u05D5\u05D1\u05E5 \u05DE\u05E6\u05D5\u05E8\u05E3|\u0444\u0430\u0439\u043B \u043F\u0440\u0438\u043A\u0440\u0435\u043F\u043B\u0451\u043D)\\)$");

    private static final class Msg {
        String date, time, sender, text;
    }

    private static String fmt(Msg x) {
        String d = x.date.length() >= 5 ? x.date.substring(0, x.date.lastIndexOf(x.date.contains("/") ? '/' : '.')) : x.date;
        return d + " " + x.time + "  " + x.sender + ":\n" + x.text;
    }

    /** Null when the text is not a WhatsApp export. */
    static Parsed parse(String raw) {
        if (raw == null) return null;
        String[] lines = raw.replace("\u200E", "").replace("\u200F", "").replace("\r", "").split("\n");
        String chat = "";
        List<Msg> msgs = new ArrayList<>();
        int matched = 0;
        for (String l : lines) {
            String line = l.trim();
            if (line.isEmpty()) continue;
            Matcher h = HEADER.matcher(line);
            if (h.matches()) { chat = h.group(1).trim(); continue; }
            Matcher m = LINE.matcher(line);
            if (m.matches()) {
                matched++;
                String rest = m.group(3);
                int c = rest.indexOf(": ");
                Msg x = new Msg();
                x.date = m.group(1);
                x.time = m.group(2);
                if (c > 0 && c < 60) { x.sender = rest.substring(0, c).trim(); x.text = rest.substring(c + 2).trim(); }
                else { x.sender = ""; x.text = rest.trim(); }       // WhatsApp's own line
                msgs.add(x);
            } else if (!msgs.isEmpty()) {
                Msg last = msgs.get(msgs.size() - 1);                // a message that continues on the next line
                last.text = last.text + "\n" + line;
            }
        }
        if (matched < 2 && chat.isEmpty()) return null;

        // Clean.
        List<Msg> clean = new ArrayList<>();
        for (Msg x : msgs) {
            if (x.sender.isEmpty()) continue;
            if (SYSTEM.matcher(x.text).find() && x.text.length() < 120) continue;
            Matcher f = FILE.matcher(x.text);
            if (f.matches()) x.text = "\uD83D\uDCCE " + f.group(1);
            if (x.text.trim().isEmpty()) continue;
            clean.add(x);
        }
        Parsed p = new Parsed();
        p.chatName = chat;
        if (clean.isEmpty()) return p;

        // The last day of the conversation (at most 30 messages).
        String lastDate = clean.get(clean.size() - 1).date;
        int from = clean.size() - 1;
        while (from > 0 && clean.get(from - 1).date.equals(lastDate)) from--;
        from = Math.max(from, clean.size() - 30);
        StringBuilder sb = new StringBuilder();
        if (from > 0) sb.append("\u2026 (").append(from).append(T.t(" \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05E7\u05D5\u05D3\u05DE\u05D5\u05EA \u05DC\u05D0 \u05E0\u05DB\u05DC\u05DC\u05D5")).append(")\n");
        for (int i = from; i < clean.size(); i++) {
            Msg x = clean.get(i);
            String d = x.date.length() >= 5 ? x.date.substring(0, x.date.lastIndexOf(x.date.contains("/") ? '/' : '.')) : x.date;
            sb.append(d).append(' ').append(x.time).append("  ").append(x.sender).append(":\n").append(x.text).append("\n\n");
        }
        p.body = sb.toString().trim();
        StringBuilder ab = new StringBuilder();
        for (Msg x : clean) ab.append(fmt(x)).append("\n\n");
        p.all = ab.toString().trim();
        if (p.all.length() > 20000) p.all = "\u2026\n" + p.all.substring(p.all.length() - 20000);

        // Subject: the latest message from the other side (the chat name), its first real line.
        Msg pick = null;
        for (int i = clean.size() - 1; i >= from && pick == null; i--) {
            Msg x = clean.get(i);
            if (chat.isEmpty() || x.sender.equals(chat)) pick = x;
        }
        if (pick == null) pick = clean.get(clean.size() - 1);
        p.last = fmt(pick);
        for (String l : pick.text.split("\n")) {
            String s = l.trim();
            // skip greetings ("\u05D4\u05D9\u05D9 \u05E8\u05D5\u05E0\u05D9 \u05D1\u05D5\u05E7\u05E8 \u05D0\u05D5\u05E8", "\u05E9\u05DC\u05D5\u05DD")
            if (s.length() < 4 || s.matches("(?iu)^(\u05D4\u05D9\u05D9|\u05D4\u05D9|\u05E9\u05DC\u05D5\u05DD|\u05D1\u05D5\u05E7\u05E8 \u05D8\u05D5\u05D1|\u05D1\u05D5\u05E7\u05E8 \u05D0\u05D5\u05E8|\u05E2\u05E8\u05D1 \u05D8\u05D5\u05D1|\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD \u05D8\u05D5\u05D1\u05D9\u05DD|hi|hello|hey|good morning|\u043F\u0440\u0438\u0432\u0435\u0442|\u0437\u0434\u0440\u0430\u0432\u0441\u0442\u0432\u0443\u0439\u0442\u0435|\u0434\u043E\u0431\u0440\u043E\u0435 \u0443\u0442\u0440\u043E)([\\s,!.].{0,25})?$")) continue;
            p.title = s.length() > 60 ? s.substring(0, 57) + "\u2026" : s;
            break;
        }
        if (chat.isEmpty()) p.chatName = pick.sender;
        return p;
    }
}
