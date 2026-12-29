package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Outsourcing providers: ticket details by WhatsApp, and their status replies. */
final class Outsource {
    static final String ACTION_STATUS = "com.clientcaller.app.OUT_STATUS";
    static final String[] KEYS = {"", "Sent", "In progress", "Done", "Pickup", "Approval"};
    static final String[] LABELS = {"\u2014", T.t("\u05E0\u05E9\u05DC\u05D7"), T.t("\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC"), T.t("\u05D8\u05D5\u05E4\u05DC"), T.t("\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E1\u05D5\u05E3"), T.t("\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8")};
    private static final Pattern TICKET_NO = Pattern.compile("(?:#|\u05E7\u05E8\u05D9\u05D0\u05D4\\s*(?:\u05DE\u05E1['\u05F3]?\\s*)?#?)\\s*(\\d{1,6})");
    private static final String[] PICKUP = {"\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E1\u05D5\u05E3", "\u05DE\u05DE\u05EA\u05D9\u05E0\u05D4 \u05DC\u05D0\u05D9\u05E1\u05D5\u05E3", "\u05DE\u05D5\u05DB\u05DF \u05DC\u05D0\u05D9\u05E1\u05D5\u05E3", "\u05DE\u05D5\u05DB\u05E0\u05D4 \u05DC\u05D0\u05D9\u05E1\u05D5\u05E3", "\u05DE\u05D5\u05DB\u05E0\u05D9\u05DD \u05DC\u05D0\u05D9\u05E1\u05D5\u05E3", "\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D0\u05E1\u05D5\u05E3",
            "\u05E0\u05D9\u05EA\u05DF \u05DC\u05D0\u05E1\u05D5\u05E3", "\u05DC\u05D0\u05D9\u05E1\u05D5\u05E3", "\u05DC\u05D1\u05D5\u05D0 \u05DC\u05D0\u05E1\u05D5\u05E3", "\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D1\u05D5\u05D0 \u05DC\u05E7\u05D7\u05EA", "ready for pickup", "ready to pick up", "\u0433\u043E\u0442\u043E\u0432\u043E \u043A \u0432\u044B\u0434\u0430\u0447\u0435", "\u043C\u043E\u0436\u043D\u043E \u0437\u0430\u0431\u0438\u0440\u0430\u0442\u044C"};
    private static final String[] APPROVAL = {"\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8", "\u05DE\u05DE\u05EA\u05D9\u05E0\u05D4 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8", "\u05DE\u05D7\u05DB\u05D4 \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8", "\u05DE\u05D7\u05DB\u05D9\u05DD \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8", "\u05E6\u05E8\u05D9\u05DA \u05D0\u05D9\u05E9\u05D5\u05E8", "\u05E0\u05D3\u05E8\u05E9 \u05D0\u05D9\u05E9\u05D5\u05E8",
            "\u05D3\u05E8\u05D5\u05E9 \u05D0\u05D9\u05E9\u05D5\u05E8", "\u05DC\u05D0\u05D9\u05E9\u05D5\u05E8\u05DB\u05DD", "\u05DC\u05D0\u05D9\u05E9\u05D5\u05E8\u05DA", "\u05DE\u05D0\u05E9\u05E8\u05D9\u05DD?", "\u05DE\u05D0\u05E9\u05E8?", "\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8", "awaiting approval", "waiting for approval", "\u043E\u0436\u0438\u0434\u0430\u0435\u0442 \u043F\u043E\u0434\u0442\u0432\u0435\u0440\u0436\u0434\u0435\u043D\u0438\u044F", "\u0436\u0434\u0451\u0442 \u043F\u043E\u0434\u0442\u0432\u0435\u0440\u0436\u0434\u0435\u043D\u0438\u044F"};
    private static final String[] NOT_DONE = {"\u05DC\u05D0 \u05D8\u05D5\u05E4\u05DC", "\u05DC\u05D0 \u05D1\u05D5\u05E6\u05E2", "\u05DC\u05D0 \u05EA\u05D5\u05E7\u05DF", "\u05E2\u05D5\u05D3 \u05DC\u05D0", "\u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0", "\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05E0\u05D5", "\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9", "\u05DC\u05D0 \u05E0\u05E4\u05EA\u05E8", "not done", "not fixed", "\u043D\u0435 \u0433\u043E\u0442\u043E\u0432\u043E", "\u043D\u0435 \u0441\u0434\u0435\u043B\u0430\u043D\u043E"};
    private static final String[] DONE = {"\u05D8\u05D5\u05E4\u05DC", "\u05D8\u05D5\u05E4\u05DC\u05D4", "\u05D1\u05D5\u05E6\u05E2", "\u05D1\u05D5\u05E6\u05E2\u05D4", "\u05EA\u05D5\u05E7\u05DF", "\u05EA\u05D5\u05E7\u05E0\u05D4", "\u05EA\u05D9\u05E7\u05E0\u05D5", "\u05EA\u05D9\u05E7\u05E0\u05EA\u05D9", "\u05D4\u05E1\u05EA\u05D9\u05D9\u05DD", "\u05D4\u05E1\u05EA\u05D9\u05D9\u05DE\u05D4", "\u05E1\u05D9\u05D9\u05DE\u05E0\u05D5",
            "\u05E1\u05D9\u05D9\u05DE\u05EA\u05D9", "\u05E0\u05E4\u05EA\u05E8", "\u05E0\u05E4\u05EA\u05E8\u05D4", "\u05D4\u05D5\u05E9\u05DC\u05DD", "\u05E2\u05D5\u05D1\u05D3 \u05E2\u05DB\u05E9\u05D9\u05D5", "\u05D7\u05D6\u05E8 \u05DC\u05E2\u05D1\u05D5\u05D3", "done", "fixed", "\u2705", "\u2714", "completed", "\u0433\u043E\u0442\u043E\u0432\u043E", "\u0441\u0434\u0435\u043B\u0430\u043D\u043E", "\u0432\u044B\u043F\u043E\u043B\u043D\u0435\u043D\u043E"};
    private static final String[] WORKING = {"\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC", "\u05DE\u05D8\u05E4\u05DC\u05D9\u05DD", "\u05DE\u05D8\u05E4\u05DC", "\u05DE\u05D8\u05E4\u05DC\u05EA", "\u05E0\u05D8\u05E4\u05DC", "\u05E7\u05D9\u05D1\u05DC\u05E0\u05D5", "\u05E7\u05D9\u05D1\u05DC\u05EA\u05D9", "\u05D4\u05EA\u05E7\u05D1\u05DC", "\u05D4\u05EA\u05E7\u05D1\u05DC\u05D4", "\u05E4\u05EA\u05D7\u05E0\u05D5 \u05E7\u05E8\u05D9\u05D0\u05D4",
            "\u05E0\u05E4\u05EA\u05D7\u05D4 \u05E7\u05E8\u05D9\u05D0\u05D4", "\u05D8\u05DB\u05E0\u05D0\u05D9", "\u05D1\u05D3\u05E8\u05DA", "\u05E0\u05D1\u05D3\u05D5\u05E7", "\u05D1\u05D1\u05D3\u05D9\u05E7\u05D4", "\uD83D\uDC4D", "\uD83D\uDC4C", "in progress", "working on it", "\u0432 \u0440\u0430\u0431\u043E\u0442\u0435"};

    private Outsource() { }

    private static final Pattern TASK_NO = Pattern.compile("(?i)(?:\u05DE\u05E9\u05D9\u05DE\u05D4|task|\u0437\u0430\u0434\u0430\u0447\u0430)\\s*#?\\s*(\\d{1,6})");

    /** The status a provider's reply means (Pickup, Approval, Done, In progress), or null. */
    static String detect(String text) {
        String low = QuoteApprovals.norm(text).replaceAll("[\\uFE0F]", "");
        String to = null;
        for (String w : PICKUP) if (low.contains(w)) { to = "Pickup"; break; }
        if (to == null) for (String w : APPROVAL) if (low.contains(w)) { to = "Approval"; break; }
        if (to == null) {
            boolean notDone = false;
            for (String w : NOT_DONE) if (low.contains(w)) { notDone = true; break; }
            if (!notDone) for (String w : DONE) if (low.contains(w)) { to = "Done"; break; }
            if (to == null) for (String w : WORKING) if (low.contains(w)) { to = "In progress"; break; }
        }
        return to;
    }

    static String label(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return LABELS[i];
        return key == null ? "" : key;
    }

    /** The relevant ticket details for the provider, without internal notes. */
    static String details(Context c, TicketDb.Ticket t) {
        StringBuilder sb = new StringBuilder();
        sb.append(T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA #")).append(t.id).append('\n');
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
        } catch (Exception ignored) { Err.log(ignored); }
        if (!addr.isEmpty()) {
            Place.P pin = Place.get(c, t.clientName);
            sb.append(Place.isCoords(addr) ? T.t("\uD83D\uDCCD \u05DE\u05D9\u05E7\u05D5\u05DD: \u05E0\u05E7\u05D5\u05D3\u05EA GPS") : T.t("\u05DB\u05EA\u05D5\u05D1\u05EA: ") + addr).append("\n");
            if (!pin.note.isEmpty()) sb.append(T.t("\u05D4\u05D5\u05E8\u05D0\u05D5\u05EA \u05D4\u05D2\u05E2\u05D4: ")).append(pin.note).append("\n");
            sb.append(T.t("\u05E0\u05D9\u05D5\u05D5\u05D8: ")).append(Place.wazeLink(addr)).append("\n");
        }
        sb.append(T.t("\u05E0\u05D5\u05E9\u05D0: ")).append(t.title).append('\n');
        if (!t.description.isEmpty()) sb.append(T.t("\u05EA\u05D9\u05D0\u05D5\u05E8: ")).append(t.description).append('\n');
        if (!t.equipment.isEmpty()) sb.append(T.t("\u05E6\u05D9\u05D5\u05D3: ")).append(t.equipment).append('\n');
        if (!t.mac.isEmpty()) sb.append("MAC: ").append(t.mac).append('\n');
        if (!t.outsource.isEmpty()) sb.append(T.t("\u05E4\u05E8\u05D8\u05D9\u05DD: ")).append(t.outsource).append('\n');
        if ("Urgent".equals(t.priority)) sb.append(T.t("\uD83D\uDD34 \u05D3\u05D7\u05D5\u05E3\n"));
        return sb.toString().trim();
    }

    /** Footer telling the provider how to update the status by replying. */
    static String footer(TicketDb.Ticket t) {
        return T.t("\n\n\u2014 \u05DC\u05E2\u05D3\u05DB\u05D5\u05DF \u05E1\u05D8\u05D8\u05D5\u05E1 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + T.t(" \u05D4\u05E9\u05D1: \"\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC\" / \"\u05D8\u05D5\u05E4\u05DC\" / \"\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E1\u05D5\u05E3\" / \"\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8\" (\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05D4\u05E2\u05E8\u05D4).");
    }

    // ------------------------------------------------------------------ replies

    static String clean(String s) {
        return s == null ? "" : s.replaceAll("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069]", "")
                .replaceAll("\\s*\\(\\d+[^)]*\\)\\s*$", "").trim();
    }

    /** The provider who sent this message (by name or phone), or null. */
    static TicketDb.Provider sender(Context c, String sender) {
        String name = clean(sender);
        if (name.isEmpty()) return null;
        List<TicketDb.Provider> all = TicketDb.get(c).providers();
        for (TicketDb.Provider p : all) if (p.name.equalsIgnoreCase(name)) return p;
        List<String> keys = new ArrayList<>();
        if (name.replaceAll("[^0-9]", "").length() >= 8) keys.add(ClientStore.key(name));
        try {
            for (String n : PhoneContacts.numbersForName(c, name)) keys.add(ClientStore.key(n));
        } catch (Exception ignored) { Err.log(ignored); }
        if (keys.isEmpty()) return null;
        for (TicketDb.Provider p : all) {
            String k = ClientStore.key(p.phone);
            if (k.length() >= 7 && keys.contains(k)) return p;
        }
        return null;
    }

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
        TicketDb.Provider p = sender(c, sender);
        if (p == null) return null;
        text = text.trim();
        if (text.isEmpty()) return null;

        // A reply about a task inside a ticket that this provider handles ("\u05DE\u05E9\u05D9\u05DE\u05D4 #12 \u05D8\u05D5\u05E4\u05DC").
        Matcher mk = TASK_NO.matcher(text);
        if (mk.find()) {
            Tasks.Task k = Tasks.load(c, Long.parseLong(mk.group(1)));
            if (k != null && "provider".equals(k.handlerKind) && p.name.equalsIgnoreCase(k.handler))
                return TicketTasks.providerReply(c, p, k, text);
        }
        TicketDb db = TicketDb.get(c);
        TicketDb.Ticket t = null;
        Matcher mt = TICKET_NO.matcher(text);
        if (mt.find()) {
            TicketDb.Ticket x = db.load(Long.parseLong(mt.group(1)));
            if (x != null && (p.name.equals(x.provider) || TicketExtra.parse(x.extra).find(p.name) != null)) t = x;
        }
        if (t == null) {
            for (TicketDb.Ticket x : db.all()) {
                if (!x.isOpen() || !p.name.equals(x.provider)) continue;
                if (t == null || x.updated > t.updated) t = x;
            }
        }
        if (t == null) {
            // No ticket with this provider: its newest open task inside a ticket.
            Tasks.Task last = null;
            for (Tasks.Task k : Tasks.all(c))
                if (!k.isDone() && k.ticketId > 0 && "provider".equals(k.handlerKind) && p.name.equalsIgnoreCase(k.handler)
                        && (last == null || k.created > last.created)) last = k;
            if (last != null) return TicketTasks.providerReply(c, p, last, text);
        }
        if (t == null) {
            // one of the ticket's more handlers (not the main provider)
            for (TicketDb.Ticket x : db.all()) {
                if (!x.isOpen() || TicketExtra.parse(x.extra).find(p.name) == null) continue;
                if (t == null || x.updated > t.updated) t = x;
            }
        }
        if (t != null && !p.name.equals(t.provider)) return extraReply(c, db, t, p, text);
        if (t == null) return T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DE") + p.name + T.t(" \u2013 \u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05D0\u05E6\u05DC\u05D5");

        String to = detect(text);
        String prev = t.outStatus == null ? "" : t.outStatus;
        db.addNote(t.id, "\uD83C\uDFE2 " + p.name + ": " + text);
        if (to != null && !to.equals(prev)) {
            t.outStatus = to;
            db.save(t);
            db.addNote(t.id, T.t("\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5: ") + label(prev) + " \u2190 " + label(to));
        } else {
            to = null;
        }
        notify(c, t, p.name, text, prev, to);
        return p.name + T.t(" \u2192 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + (to == null ? T.t(": \u05E0\u05D5\u05E1\u05E4\u05D4 \u05D4\u05E2\u05E8\u05D4") : ": " + label(to));
    }

    /** A reply from one of the ticket's more handlers: a note, its own status in the list, a notification. */
    private static String extraReply(Context c, TicketDb db, TicketDb.Ticket t, TicketDb.Provider p, String text) {
        TicketExtra x = TicketExtra.parse(t.extra);
        TicketExtra.Prov v = x.find(p.name);
        String to = detect(text);
        String prev = v == null ? "" : v.status;
        db.addNote(t.id, "\uD83C\uDFE2 " + p.name + ": " + text);
        if (v != null && to != null && !to.equals(prev)) {
            v.status = to;
            t.extra = x.toJson();
            db.save(t);
            db.addNote(t.id, "\uD83E\uDD1D " + p.name + ": " + label(prev) + " \u2190 " + label(to));
        } else to = null;
        notify(c, t, p.name, text, prev, null);   // no undo / close from here: the main status is not this one
        return p.name + T.t(" \u2192 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + (to == null ? T.t(": \u05E0\u05D5\u05E1\u05E4\u05D4 \u05D4\u05E2\u05E8\u05D4") : ": " + label(to));
    }

    private static void notify(Context c, TicketDb.Ticket t, String who, String text, String prev, String to) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("out_replies", T.t("\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD \u05DE\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5"), NotificationManager.IMPORTANCE_HIGH));
        int nid = 600000 + (int) t.id;
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent open = new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pOpen = PendingIntent.getActivity(c, nid, open, flags);
        String icon = "Done".equals(to) ? "\u2705 " : "Pickup".equals(to) ? "\uD83D\uDCE6 " : "Approval".equals(to) ? "\u2753 " : "\uD83C\uDFE2 ";
        Notification.Builder b = new Notification.Builder(c, "out_replies")
                .setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentTitle(icon + who + T.t(": \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id + (to == null ? "" : " \u2013 " + label(to)))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(t.clientName + " \u2013 " + t.title + "\n\u201E" + text + "\u201C"))
                .setContentIntent(pOpen)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, T.t("\u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4"), pOpen).build());
        if (to != null) {
            Intent undo = new Intent(c, FollowupReceiver.class).setAction(ACTION_STATUS)
                    .putExtra(TicketActivity.EXTRA_TICKET, t.id).putExtra("status", prev);
            b.addAction(new Notification.Action.Builder(null, T.t("\u21A9 \u05D1\u05D8\u05DC"), PendingIntent.getBroadcast(c, nid, undo, flags)).build());
        }
        if ("Done".equals(to)) {
            Intent close = new Intent(c, FollowupReceiver.class).setAction(Team.ACTION_STATUS)
                    .putExtra(TicketActivity.EXTRA_TICKET, t.id).putExtra("status", "Closed");
            b.addAction(new Notification.Action.Builder(null, T.t("\u2714 \u05E1\u05D2\u05D5\u05E8 \u05E7\u05E8\u05D9\u05D0\u05D4"), PendingIntent.getBroadcast(c, nid + 1, close, flags)).build());
        }
        nm.notify(nid, b.build());
    }

    /** Undo from the notification. */
    static void setStatus(Context c, long id, String status) {
        TicketDb db = TicketDb.get(c);
        TicketDb.Ticket t = db.load(id);
        if (t == null) return;
        String prev = t.outStatus;
        t.outStatus = status == null ? "" : status;
        db.save(t);
        db.addNote(id, T.t("\u05DE\u05D9\u05E7\u05D5\u05E8 \u05D7\u05D5\u05E5: ") + label(prev) + " \u2190 " + label(t.outStatus) + T.t(" (\u05D1\u05D5\u05D8\u05DC)"));
        try { c.getSystemService(NotificationManager.class).cancel(600000 + (int) id); } catch (Exception ignored) { Err.log(ignored); }
        Toast.makeText(c, T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id + ": " + label(t.outStatus), Toast.LENGTH_SHORT).show();
    }
}
