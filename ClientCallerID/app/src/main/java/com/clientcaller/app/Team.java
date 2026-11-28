package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Team members who get service tickets by WhatsApp, and their replies (T.t("\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC") / T.t("\u05D1\u05D5\u05E6\u05E2")). */
final class Team {
    static final String KEY = "team";
    static final String ACTION_STATUS = "com.clientcaller.app.TEAM_TICKET_STATUS";
    private static final Pattern TICKET_NO = Pattern.compile("(?:#|\u05E7\u05E8\u05D9\u05D0\u05D4\\s*(?:\u05DE\u05E1['\u05F3]?\\s*)?#?)\\s*(\\d{1,6})");
    private static final String[] DONE = {"\u05D1\u05D5\u05E6\u05E2", "\u05D1\u05D5\u05E6\u05E2\u05D4", "\u05D8\u05D5\u05E4\u05DC", "\u05D8\u05D5\u05E4\u05DC\u05D4", "\u05E1\u05D9\u05D9\u05DE\u05EA\u05D9", "\u05E1\u05D9\u05D9\u05DE\u05E0\u05D5", "\u05D4\u05E1\u05EA\u05D9\u05D9\u05DD", "\u05D4\u05E1\u05EA\u05D9\u05D9\u05DE\u05D4", "\u05EA\u05D5\u05E7\u05DF", "\u05EA\u05D5\u05E7\u05E0\u05D4",
            "\u05EA\u05D9\u05E7\u05E0\u05EA\u05D9", "\u05EA\u05D9\u05E7\u05E0\u05D5", "\u05D2\u05DE\u05E8\u05EA\u05D9", "\u05D2\u05DE\u05E8\u05E0\u05D5", "\u05D4\u05D5\u05E9\u05DC\u05DD", "\u05D4\u05D5\u05E9\u05DC\u05DE\u05D4", "\u05E0\u05E4\u05EA\u05E8", "\u05E0\u05E4\u05EA\u05E8\u05D4", "\u05E4\u05EA\u05E8\u05EA\u05D9", "\u05E2\u05D5\u05D1\u05D3 \u05E2\u05DB\u05E9\u05D9\u05D5", "done", "fixed", "\u2705", "\u2714", "completed", "finished", "\u0433\u043E\u0442\u043E\u0432\u043E", "\u0441\u0434\u0435\u043B\u0430\u043D\u043E", "\u0432\u044B\u043F\u043E\u043B\u043D\u0435\u043D\u043E"};
    private static final String[] NOT_DONE = {"\u05DC\u05D0 \u05D1\u05D5\u05E6\u05E2", "\u05DC\u05D0 \u05D8\u05D5\u05E4\u05DC", "\u05DC\u05D0 \u05E1\u05D9\u05D9\u05DE\u05EA\u05D9", "\u05E2\u05D5\u05D3 \u05DC\u05D0", "\u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0", "\u05DC\u05D0 \u05EA\u05D5\u05E7\u05DF", "\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9", "\u05DC\u05D0 \u05E2\u05D5\u05D1\u05D3", "\u05DC\u05D0 \u05E0\u05E4\u05EA\u05E8", "not done", "not fixed", "\u043D\u0435 \u0433\u043E\u0442\u043E\u0432\u043E", "\u043D\u0435 \u0441\u0434\u0435\u043B\u0430\u043D\u043E", "\u043D\u0435 \u0432\u044B\u043F\u043E\u043B\u043D\u0435\u043D\u043E"};
    private static final String[] WORKING = {"\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC", "\u05DE\u05D8\u05E4\u05DC", "\u05DE\u05D8\u05E4\u05DC\u05EA", "\u05DE\u05D8\u05E4\u05DC\u05D9\u05DD", "\u05D0\u05D8\u05E4\u05DC", "\u05E0\u05D8\u05E4\u05DC", "\u05E7\u05D9\u05D1\u05DC\u05EA\u05D9", "\u05E7\u05D9\u05D1\u05DC\u05E0\u05D5", "\u05D1\u05D3\u05E8\u05DA", "\u05DE\u05D2\u05D9\u05E2", "\u05DE\u05D2\u05D9\u05E2\u05D4",
            "\u05DE\u05D2\u05D9\u05E2\u05D9\u05DD", "\u05E2\u05DC \u05D6\u05D4", "\u05D0\u05E0\u05D9 \u05E2\u05DC", "\u05E1\u05D1\u05D1\u05D4", "\u05D0\u05D5\u05E7\u05D9\u05D9", "\u05D0\u05D5\u05E7\u05D9", "ok", "\uD83D\uDC4D", "\uD83D\uDC4C", "\uD83D\uDE4F", "in progress", "working on it", "\u0432 \u0440\u0430\u0431\u043E\u0442\u0435", "\u0440\u0430\u0431\u043E\u0442\u0430\u044E"};

    static final class Member {
        String name = "", phone = "";
    }

    private Team() { }

    static List<Member> list(Context c) {
        List<Member> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Member m = new Member();
                m.name = o.optString("name");
                m.phone = o.optString("phone");
                out.add(m);
            }
        } catch (Exception ignored) { }
        return out;
    }

    static void save(Context c, List<Member> list) {
        JSONArray a = new JSONArray();
        try {
            for (Member m : list) a.put(new JSONObject().put("name", m.name).put("phone", m.phone));
        } catch (Exception ignored) { }
        CallLogger.prefs(c).edit().putString(KEY, a.toString()).apply();
    }

    static Member byName(Context c, String name) {
        for (Member m : list(c)) if (m.name.equalsIgnoreCase(name.trim())) return m;
        return null;
    }

    // ------------------------------------------------------------------ management UI

    static void manage(final Activity a) {
        final List<Member> all = list(a);
        String[] items = new String[all.size() + 1];
        for (int i = 0; i < all.size(); i++) items[i] = "\uD83D\uDC77 " + all.get(i).name + (all.get(i).phone.isEmpty() ? "" : "  \u2022  " + all.get(i).phone);
        items[all.size()] = T.t("\u2795 \u05D4\u05D5\u05E1\u05E3 \u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA");
        new AlertDialog.Builder(a)
                .setTitle(T.t("\u05D0\u05E0\u05E9\u05D9 \u05E6\u05D5\u05D5\u05EA"))
                .setItems(items, (d, w) -> edit(a, w < all.size() ? w : -1, () -> manage(a)))
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .show();
    }

    private static void edit(final Activity a, final int index, final Runnable after) {
        final List<Member> all = list(a);
        final Member m = index >= 0 ? all.get(index) : new Member();
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (16 * a.getResources().getDisplayMetrics().density);
        box.setPadding(p, p / 2, p, 0);
        final EditText name = new EditText(a);
        name.setHint(T.t("\u05E9\u05DD"));
        name.setText(m.name);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        box.addView(name);
        final EditText phone = new EditText(a);
        phone.setHint(T.t("\u05D8\u05DC\u05E4\u05D5\u05DF (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"));
        phone.setText(m.phone);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        box.addView(phone);
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle(index >= 0 ? T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA") : T.t("\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA \u05D7\u05D3\u05E9"))
                .setView(box)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    m.name = name.getText().toString().trim();
                    m.phone = phone.getText().toString().trim();
                    if (m.name.isEmpty()) {
                        Toast.makeText(a, T.t("\u05D7\u05E1\u05E8 \u05E9\u05DD"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (index < 0) all.add(m);
                    save(a, all);
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null);
        if (index >= 0) b.setNeutralButton(T.t("\u05DE\u05D7\u05E7"), (d, w) -> Auth.confirm(a, T.t("\u05DE\u05D7\u05D9\u05E7\u05EA ") + m.name, () -> {
            all.remove(index);
            save(a, all);
            if (after != null) after.run();
        }));
        b.show();
    }

    /** Lets the user pick a team member (or none). Returns "" for none. */
    interface Picked { void on(String name); }

    static void choose(final Activity a, String current, final Picked cb) {
        final List<Member> all = list(a);
        // Cloud team members (who use the app themselves) can be picked too.
        for (String[] u : Sync.users(a)) {
            boolean have = false;
            for (Member m : all) if (m.name.equalsIgnoreCase(u[1])) { have = true; break; }
            if (!have && !u[1].isEmpty()) {
                Member m = new Member();
                m.name = u[1];
                all.add(m);
            }
        }
        if (all.isEmpty()) {
            new AlertDialog.Builder(a)
                    .setMessage(T.t("\u05E2\u05D5\u05D3 \u05D0\u05D9\u05DF \u05D0\u05E0\u05E9\u05D9 \u05E6\u05D5\u05D5\u05EA. \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05E2\u05DB\u05E9\u05D9\u05D5?"))
                    .setPositiveButton(T.t("\u05D4\u05D5\u05E1\u05E3"), (d, w) -> edit(a, -1, () -> choose(a, current, cb)))
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .show();
            return;
        }
        String[] items = new String[all.size() + 2];
        for (int i = 0; i < all.size(); i++) items[i] = (all.get(i).name.equals(current) ? "\u2713 " : "\uD83D\uDC77 ") + all.get(i).name;
        items[all.size()] = T.t("\u2795 \u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA \u05D7\u05D3\u05E9");
        items[all.size() + 1] = T.t("\u2716 \u05DC\u05DC\u05D0 \u05E9\u05D9\u05D5\u05DA");
        new AlertDialog.Builder(a)
                .setTitle(T.t("\u05E9\u05D9\u05D5\u05DA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA"))
                .setItems(items, (d, w) -> {
                    if (w < all.size()) cb.on(all.get(w).name);
                    else if (w == all.size()) edit(a, -1, () -> choose(a, current, cb));
                    else cb.on("");
                })
                .show();
    }

    // ------------------------------------------------------------------ sending

    static String message(Context c, TicketDb.Ticket t) {
        StringBuilder sb = new StringBuilder();
        sb.append(T.t("\uD83D\uDEE0\uFE0F \u05DE\u05E9\u05D9\u05DE\u05D4 \u2013 \u05E7\u05E8\u05D9\u05D0\u05D4 #")).append(t.id).append('\n');
        if (!t.clientName.isEmpty()) sb.append(T.t("\u05DC\u05E7\u05D5\u05D7: ")).append(t.clientName).append('\n');
        if (!t.clientPhone.isEmpty()) sb.append(T.t("\u05D8\u05DC\u05E4\u05D5\u05DF: ")).append(t.clientPhone).append('\n');
        String addr = "";
        try {
            ClientStore s = Data.get(c);
            int row = t.clientPhone.isEmpty() ? -1 : s.find(t.clientPhone);
            if (row < 0 && !t.clientName.isEmpty())
                for (int r = 0; r < s.rows.size(); r++) if (s.name(r).equalsIgnoreCase(t.clientName)) { row = r; break; }
            if (row >= 0) addr = Nav.address(c, s, row);
            if (addr.isEmpty()) { Place.P p0 = Place.get(c, t.clientName); if (p0.has()) addr = p0.coords(); }
        } catch (Exception ignored) { }
        if (!addr.isEmpty()) {
            Place.P pin = Place.get(c, t.clientName);
            sb.append(Place.isCoords(addr) ? T.t("\uD83D\uDCCD \u05DE\u05D9\u05E7\u05D5\u05DD: \u05E0\u05E7\u05D5\u05D3\u05EA GPS") : T.t("\u05DB\u05EA\u05D5\u05D1\u05EA: ") + addr).append("\n");
            if (!pin.note.isEmpty()) sb.append(T.t("\u05D4\u05D5\u05E8\u05D0\u05D5\u05EA \u05D4\u05D2\u05E2\u05D4: ")).append(pin.note).append("\n");
            sb.append(T.t("\u05E0\u05D9\u05D5\u05D5\u05D8: ")).append(Place.wazeLink(addr)).append("\n");
        }
        sb.append(T.t("\u05E0\u05D5\u05E9\u05D0: ")).append(t.title).append('\n');
        if (!t.description.isEmpty()) sb.append(T.t("\u05E4\u05D9\u05E8\u05D5\u05D8: ")).append(t.description).append('\n');
        if (!t.equipment.isEmpty()) sb.append(T.t("\u05E6\u05D9\u05D5\u05D3: ")).append(t.equipment).append('\n');
        if (!t.mac.isEmpty()) sb.append("MAC: ").append(t.mac).append('\n');
        if ("Urgent".equals(t.priority)) sb.append(T.t("\uD83D\uDD34 \u05D3\u05D7\u05D5\u05E3\n"));
        sb.append(T.t("\n\u05DC\u05E2\u05D3\u05DB\u05D5\u05DF \u05D4\u05E9\u05D1 \u05DC\u05D4\u05D5\u05D3\u05E2\u05D4: \"\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC\" \u05D0\u05D5 \"\u05D1\u05D5\u05E6\u05E2\" (\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05D4\u05E2\u05E8\u05D4)."));
        return sb.toString();
    }

    static void send(Activity a, TicketDb.Ticket t) {
        Member m = byName(a, t.assignee);
        if ((m == null || m.phone.trim().isEmpty()) && Sync.on()) {
            for (String[] u : Sync.users(a)) if (u[1].equalsIgnoreCase(t.assignee)) {
                Toast.makeText(a, T.t("\u2601\uFE0F \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05EA\u05D5\u05E4\u05D9\u05E2 \u05D0\u05E6\u05DC ") + t.assignee + T.t(" \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"), Toast.LENGTH_LONG).show();
                return;
            }
        }
        if (m == null || m.phone.trim().isEmpty()) {
            Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0\u05D9\u05E9 \u05D4\u05E6\u05D5\u05D5\u05EA"), Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(m.phone)
                    + "?text=" + Uri.encode(message(a, t)))));
            CallLogger.prefs(a).edit().putString("team_last_" + m.name, "t:" + t.id).apply();
            TicketDb.get(a).addNote(t.id, T.t("\u05E0\u05E9\u05DC\u05D7 \u05DC\u05D0\u05D9\u05E9 \u05D4\u05E6\u05D5\u05D5\u05EA ") + m.name + T.t(" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7: ") + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------------ replies

    /** The team member who sent this WhatsApp notification, or null. */
    static Member sender(Context c, String sender) {
        if (sender == null) return null;
        String name = sender.replaceAll("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069]", "")
                .replaceAll("\\s*\\(\\d+[^)]*\\)\\s*$", "").trim();
        List<Member> all = list(c);
        if (all.isEmpty()) return null;
        for (Member m : all) if (m.name.equalsIgnoreCase(name)) return m;
        List<String> keys = new ArrayList<>();
        if (name.replaceAll("[^0-9]", "").length() >= 8) keys.add(ClientStore.key(name));
        try {
            for (String n : PhoneContacts.numbersForName(c, name)) keys.add(ClientStore.key(n));
        } catch (Exception ignored) { }
        for (Member m : all) {
            String k = ClientStore.key(m.phone);
            if (k.length() >= 7 && keys.contains(k)) return m;
        }
        return null;
    }

    /** Handles a WhatsApp message from a team member. Returns a log line, or null if the sender isn't on the team. */
    static String fromWhatsApp(Context c, Notification n, String title) {
        Bundle ex = n.extras;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return null;
        String sender = title;
        CharSequence tx = ex.getCharSequence(Notification.EXTRA_TEXT);
        String text = tx == null ? "" : tx.toString();
        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            CharSequence t = last.getCharSequence("text");
            if (t != null) text = t.toString();
            CharSequence s = last.getCharSequence("sender");
            if (s != null && s.length() > 0) sender = s.toString();
        }
        Member m = sender(c, sender);
        if (m == null) return null;
        text = text.trim();
        if (text.isEmpty()) return T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05E8\u05D9\u05E7\u05D4 \u05DE\u05D0\u05D9\u05E9 \u05D4\u05E6\u05D5\u05D5\u05EA ") + m.name;

        String taskReply = taskReply(c, m, text);
        if (taskReply != null) return taskReply;

        TicketDb db = TicketDb.get(c);
        TicketDb.Ticket t = null;
        Matcher mt = TICKET_NO.matcher(text);
        if (mt.find()) t = db.load(Long.parseLong(mt.group(1)));
        if (t == null) {
            for (TicketDb.Ticket x : db.all()) {
                if (!x.isOpen() || !m.name.equalsIgnoreCase(x.assignee)) continue;
                if (t == null || x.updated > t.updated) t = x;
            }
        }
        if (t == null) return T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DE\u05D0\u05D9\u05E9 \u05D4\u05E6\u05D5\u05D5\u05EA ") + m.name + T.t(" \u2013 \u05D0\u05D9\u05DF \u05DC\u05D5 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05DE\u05E9\u05D5\u05D9\u05DB\u05EA");

        String low = QuoteApprovals.norm(text).replaceAll("[\\uFE0F]", "");
        String to = null;
        boolean notDone = false;
        for (String w : NOT_DONE) if (low.contains(w)) { notDone = true; break; }
        if (!notDone) {
            for (String w : DONE) if (low.contains(w)) { to = "Closed"; break; }
            if (to == null && low.length() <= 80) for (String w : WORKING) if (low.contains(w)) { to = "In progress"; break; }
        }
        String prev = t.status;
        db.addNote(t.id, "\uD83D\uDC77 " + m.name + ": " + text);
        if (to != null && !to.equals(prev)) {
            t.status = to;
            db.save(t);
            db.addNote(t.id, T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ") + He.status(prev) + " \u2190 " + He.status(to) + T.t(" (\u05DC\u05E4\u05D9 ") + m.name + ")");
            try { Followups.schedule(c, t); } catch (Exception ignored) { }
            try { Followups.syncCalendar(c, t); } catch (Exception ignored) { }
        } else {
            to = null;
        }
        notify(c, t, m, text, prev, to);
        return T.t("\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA ") + m.name + T.t(" \u2192 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + (to == null ? T.t(": \u05E0\u05D5\u05E1\u05E4\u05D4 \u05D4\u05E2\u05E8\u05D4") : ": " + He.status(to));
    }

    private static final Pattern TASK_NO = Pattern.compile("(?i)(?:\u05DE\u05E9\u05D9\u05DE\u05D4|task|\u0437\u0430\u0434\u0430\u0447\u0430)\\s*#?\\s*(\\d{1,6})");

    /** A reply about a task: T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 #5 \u05D1\u05D5\u05E6\u05E2"), or T.t("\u05D1\u05D5\u05E6\u05E2") when the last thing sent to this member was a task. */
    private static String taskReply(Context c, Member m, String text) {
        Tasks.Task k = null;
        Matcher mk = TASK_NO.matcher(text);
        if (mk.find()) {
            k = Tasks.load(c, Long.parseLong(mk.group(1)));
        } else if (!TICKET_NO.matcher(text).find()) {
            String last = CallLogger.prefs(c).getString("team_last_" + m.name, "");
            if (last.startsWith("k:")) k = Tasks.load(c, Long.parseLong(last.substring(2)));
        }
        if (k == null || k.isDone()) return null;
        String low = QuoteApprovals.norm(text).replaceAll("[\\uFE0F]", "");
        boolean notDone = false;
        for (String w : NOT_DONE) if (low.contains(w)) { notDone = true; break; }
        boolean done = false;
        if (!notDone) for (String w : DONE) if (low.contains(w)) { done = true; break; }
        boolean working = false;
        if (!done && !notDone && low.length() <= 80) for (String w : WORKING) if (low.contains(w)) { working = true; break; }
        k.notes = (k.notes.isEmpty() ? "" : k.notes + "\n") + "\uD83D\uDC77 " + m.name + ": " + text;
        if (working) k.stage = 1;
        Tasks.save(c, k);
        if (done) {
            Tasks.setDone(c, k.id, true);
            CallLogger.prefs(c).edit().remove("team_last_" + m.name).apply();
        }
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("team_replies", T.t("\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E6\u05D5\u05D5\u05EA"), NotificationManager.IMPORTANCE_HIGH));
            Intent open = new Intent(c, TasksActivity.class).putExtra(Tasks.EXTRA_ID, k.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            nm.notify(830000 + (int) k.id, new Notification.Builder(c, "team_replies")
                    .setSmallIcon(android.R.drawable.ic_menu_info_details)
                    .setContentTitle((done ? "\u2705 " : working ? "\uD83D\uDD27 " : "\uD83D\uDC77 ") + m.name + T.t(": \u05DE\u05E9\u05D9\u05DE\u05D4 ") + (done ? T.t("\u05D1\u05D5\u05E6\u05E2\u05D4") : working ? T.t("\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC") : T.t("\u2013 \u05D4\u05E2\u05E8\u05D4")))
                    .setContentText(k.title + " \u2013 \u201E" + text + "\u201C")
                    .setContentIntent(PendingIntent.getActivity(c, 830000 + (int) k.id, open,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                    .setAutoCancel(true)
                    .build());
        } catch (Exception ignored) { }
        return T.t("\u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA ") + m.name + T.t(" \u2192 \u05DE\u05E9\u05D9\u05DE\u05D4 #") + k.id + (done ? T.t(": \u05D1\u05D5\u05E6\u05E2\u05D4") : working ? T.t(": \u05D1\u05D8\u05D9\u05E4\u05D5\u05DC") : T.t(": \u05D4\u05E2\u05E8\u05D4"));
    }

    private static void notify(Context c, TicketDb.Ticket t, Member m, String text, String prev, String to) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("team_replies", T.t("\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E6\u05D5\u05D5\u05EA"), NotificationManager.IMPORTANCE_HIGH));
        int nid = 500000 + (int) t.id;
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent open = new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pOpen = PendingIntent.getActivity(c, nid, open, flags);
        String head = to == null ? "\uD83D\uDC77 " + m.name + T.t(" \u2013 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id
                : ("Closed".equals(to) ? "\u2705 " : "\uD83D\uDD27 ") + m.name + T.t(": \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + " " + He.status(to);
        Notification.Builder b = new Notification.Builder(c, "team_replies")
                .setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentTitle(head)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(t.clientName + " \u2013 " + t.title + "\n\u201E" + text + "\u201C"))
                .setContentIntent(pOpen)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, T.t("\u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4"), pOpen).build());
        if (to != null) {
            Intent undo = new Intent(c, FollowupReceiver.class).setAction(ACTION_STATUS)
                    .putExtra(TicketActivity.EXTRA_TICKET, t.id).putExtra("status", prev);
            b.addAction(new Notification.Action.Builder(null, T.t("\u21A9 \u05D1\u05D8\u05DC (") + He.status(prev) + ")",
                    PendingIntent.getBroadcast(c, nid, undo, flags)).build());
        }
        if ("Closed".equals(to) && !t.clientPhone.isEmpty()) {
            Intent sum = new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id)
                    .putExtra(TicketActivity.EXTRA_SUMMARY, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            b.addAction(new Notification.Action.Builder(null, T.t("\uD83D\uDCAC \u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7"), PendingIntent.getActivity(c, nid + 1, sum, flags)).build());
        }
        nm.notify(nid, b.build());
    }

    /** Undo from the notification. */
    static void setStatus(Context c, long id, String status) {
        TicketDb db = TicketDb.get(c);
        TicketDb.Ticket t = db.load(id);
        if (t == null || status == null) return;
        String prev = t.status;
        t.status = status;
        db.save(t);
        db.addNote(id, T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ") + He.status(prev) + " \u2190 " + He.status(status) + T.t(" (\u05D1\u05D5\u05D8\u05DC)"));
        try { Followups.schedule(c, t); } catch (Exception ignored) { }
        try { c.getSystemService(NotificationManager.class).cancel(500000 + (int) id); } catch (Exception ignored) { }
        Toast.makeText(c, T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id + ": " + He.status(status), Toast.LENGTH_SHORT).show();
    }
}
