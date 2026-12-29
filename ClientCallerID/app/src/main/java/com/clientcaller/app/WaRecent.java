package com.clientcaller.app;

import android.app.Notification;
import android.content.Context;
import android.os.Bundle;
import android.os.Parcelable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * The latest WhatsApp messages of each chat, kept on the phone only for 48 hours (from WhatsApp's notifications).
 * Used when a location from WhatsApp is opened / shared in On IT: whose chat it came from (the meeting's contact)
 * and what was written around it (the AI finds the agreed day and time).
 */
final class WaRecent {
    private WaRecent() {}

    private static final String KEY = "wa_recent";
    static final long KEEP = 48 * 3600_000L;
    /** A location message this recent belongs to the location being opened. */
    static final long LOC_WINDOW = 3 * 3600_000L;

    static final class Msg {
        final long time; final String from; final String text;   // from = "" for my own message
        Msg(long time, String from, String text) { this.time = time; this.from = from; this.text = text; }
    }

    static final class Chat {
        final String name; String phone = "";
        final List<Msg> msgs = new ArrayList<>();
        Chat(String name) { this.name = name; }
        long last() { return msgs.isEmpty() ? 0 : msgs.get(msgs.size() - 1).time; }
        long lastLocation() {
            for (int i = msgs.size() - 1; i >= 0; i--) if (isLocation(msgs.get(i).text)) return msgs.get(i).time;
            return 0;
        }
    }

    // ------------------------------------------------------------------ pure (unit-tested)

    /** WhatsApp's notification text for a location ("\uD83D\uDCCD \u05DE\u05D9\u05E7\u05D5\u05DD", "\uD83D\uDCCD Location", "\u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05D6\u05DE\u05DF \u05D0\u05DE\u05EA"). */
    static boolean isLocation(String text) {
        if (text == null) return false;
        String t = text.trim().toLowerCase(Locale.ROOT);
        if (t.length() > 80) return false;
        return t.contains("\uD83D\uDCCD") || t.startsWith("\u05DE\u05D9\u05E7\u05D5\u05DD") || t.startsWith("location") || t.startsWith("live location")
                || t.contains("maps.google.") || t.contains("google.com/maps") || t.startsWith("geo:");
    }

    /** Adds the messages to the chat (no duplicates), drops what is older than 48 hours, keeps the last 25. */
    static void merge(Chat c, List<Msg> in, long now) {
        for (Msg m : in) {
            if (m.text.isEmpty() || m.time < now - KEEP) continue;
            boolean dup = false;
            for (Msg x : c.msgs) if (x.time == m.time && x.text.equals(m.text)) { dup = true; break; }
            if (!dup) c.msgs.add(m);
        }
        java.util.Collections.sort(c.msgs, (a, b) -> Long.compare(a.time, b.time));
        while (!c.msgs.isEmpty() && c.msgs.get(0).time < now - KEEP) c.msgs.remove(0);
        while (c.msgs.size() > 25) c.msgs.remove(0);
    }

    /** The chat a location just opened came from: the latest location message in the last 3 hours; null if none. */
    static Chat forLocation(List<Chat> chats, long now) {
        Chat best = null;
        long at = 0;
        for (Chat c : chats) {
            long l = c.lastLocation();
            if (l > now - LOC_WINDOW && l > at) { at = l; best = c; }
        }
        return best;
    }

    /** The chat as text for the AI: "\u05D9\u05D5\u05DD \u05D4' 29/12 13:06 \u05D3\u05E0\u05D9: ..." (the AI reads "\u05D7\u05DE\u05D9\u05E9\u05D9", "\u05DE\u05D7\u05E8" against these dates). */
    static String asText(Chat c, long now) {
        StringBuilder sb = new StringBuilder();
        String[] days = {"\u05D0'", "\u05D1'", "\u05D2'", "\u05D3'", "\u05D4'", "\u05D5'", "\u05E9'"};
        Calendar k = Calendar.getInstance();
        for (Msg m : c.msgs) {
            if (m.time < now - KEEP) continue;
            k.setTimeInMillis(m.time);
            String line = String.format(Locale.ROOT, "\u05D9\u05D5\u05DD %s %02d/%02d %02d:%02d %s: %s", days[k.get(Calendar.DAY_OF_WEEK) - 1], k.get(Calendar.DAY_OF_MONTH),
                    k.get(Calendar.MONTH) + 1, k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE), m.from.isEmpty() ? "\u05D0\u05E0\u05D9" : m.from, m.text.replace('\n', ' '));
            sb.append(sb.length() == 0 ? "" : "\n").append(line);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ the phone

    /** From WaCallListener: a WhatsApp message notification (private chats only). */
    static void record(Context ctx, String pkg, Notification n, String title) {
        try {
            Bundle ex = n.extras;
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            String sid = n.getShortcutId() == null ? "" : n.getShortcutId();
            if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false) || sid.contains("@g.us")) {
                CharSequence conv = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
                recordGroup(ctx, Outsource.clean(conv == null || conv.length() == 0 ? title : conv.toString()), sid.contains("@g.us") ? sid : "", pkg);
                return;
            }
            String name = Outsource.clean(title);
            if (name.isEmpty()) return;
            Parcelable[] arr = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (arr == null || arr.length == 0) return;
            List<Msg> in = new ArrayList<>();
            for (Parcelable p : arr) {
                if (!(p instanceof Bundle)) continue;
                Bundle m = (Bundle) p;
                CharSequence tx = m.getCharSequence("text");
                boolean mine = m.getCharSequence("sender") == null && m.getParcelable("sender_person") == null;
                in.add(new Msg(m.getLong("time", 0), mine ? "" : name, tx == null ? "" : tx.toString().trim()));
            }
            long now = System.currentTimeMillis();
            synchronized (WaRecent.class) {
                List<Chat> chats = load(ctx);
                Chat c = null;
                for (Chat x : chats) if (x.name.equals(name)) { c = x; break; }
                if (c == null) { c = new Chat(name); chats.add(c); }
                String ph = WaApp.phoneOfShortcut(sid);
                if (ph.length() >= 8) c.phone = ph;
                merge(c, in, now);
                save(ctx, chats, now);
            }
        } catch (Exception e) { Err.log(e); }
    }

    static List<Chat> load(Context ctx) {
        List<Chat> r = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(ctx).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Chat c = new Chat(o.optString("n"));
                c.phone = o.optString("p");
                JSONArray ms = o.optJSONArray("m");
                if (ms != null) for (int j = 0; j < ms.length(); j++) {
                    JSONObject m = ms.getJSONObject(j);
                    c.msgs.add(new Msg(m.optLong("t"), m.optString("f"), m.optString("x")));
                }
                r.add(c);
            }
        } catch (Exception e) { Err.log(e); }
        return r;
    }

    private static void save(Context ctx, List<Chat> chats, long now) throws Exception {
        java.util.Collections.sort(chats, (a, b) -> Long.compare(b.last(), a.last()));
        JSONArray a = new JSONArray();
        for (Chat c : chats) {
            if (a.length() >= 15 || c.last() < now - KEEP) break;
            JSONArray ms = new JSONArray();
            for (Msg m : c.msgs) ms.put(new JSONObject().put("t", m.time).put("f", m.from).put("x", m.text.length() > 400 ? m.text.substring(0, 400) : m.text));
            a.put(new JSONObject().put("n", c.name).put("p", c.phone).put("m", ms));
        }
        CallLogger.prefs(ctx).edit().putString(KEY, a.toString()).apply();
    }
    // ------------------------------------------------------------------ WhatsApp groups (for "update to the group")

    static final class Group {
        final String name, jid, pkg; final long at;
        Group(String name, String jid, String pkg, long at) { this.name = name; this.jid = jid; this.pkg = pkg; this.at = at; }
    }
    private static final String KEY_GROUPS = "wa_groups";

    /** Pure (unit-tested): the group first in the list (newest), one entry per name, at most 30. */
    static List<Group> upsert(List<Group> in, Group g) {
        List<Group> r = new ArrayList<>();
        if (g.name.isEmpty()) return in;
        String jid = g.jid, pkg = g.pkg;
        for (Group x : in) if (x.name.equals(g.name)) { if (jid.isEmpty()) jid = x.jid; if (pkg.isEmpty()) pkg = x.pkg; }
        r.add(new Group(g.name, jid, pkg, g.at));
        for (Group x : in) if (!x.name.equals(g.name) && r.size() < 30) r.add(x);
        return r;
    }

    static void recordGroup(Context ctx, String name, String jid, String pkg) {
        if (name == null || name.isEmpty()) return;
        try {
            synchronized (WaRecent.class) {
                List<Group> l = upsert(groups(ctx), new Group(name, jid == null ? "" : jid, pkg == null ? "" : pkg, System.currentTimeMillis()));
                JSONArray a = new JSONArray();
                for (Group g : l) a.put(new JSONObject().put("n", g.name).put("j", g.jid).put("p", g.pkg).put("t", g.at));
                CallLogger.prefs(ctx).edit().putString(KEY_GROUPS, a.toString()).apply();
            }
        } catch (Exception e) { Err.log(e); }
    }

    /** The WhatsApp groups seen in notifications, newest first. */
    static List<Group> groups(Context ctx) {
        List<Group> r = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(ctx).getString(KEY_GROUPS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                r.add(new Group(o.optString("n"), o.optString("j"), o.optString("p"), o.optLong("t")));
            }
        } catch (Exception e) { Err.log(e); }
        return r;
    }
}
