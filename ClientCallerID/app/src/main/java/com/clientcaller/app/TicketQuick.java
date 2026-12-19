package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/**
 * Quick buttons on a ticket's notifications: "in progress", "remind me in an hour", "close" - and "tell the client I am
 * late" on the route's late warning. Each one works in the background (a broadcast, no screen), so it can be pressed
 * on a watch that mirrors the phone's notifications (Garmin, Wear OS) without taking the phone out.
 */
final class TicketQuick {
    private TicketQuick() { }

    static final String ACTION = "com.clientcaller.app.TICKET_QUICK";
    static final String EXTRA_OP = "tq_op", EXTRA_NID = "tq_nid", EXTRA_TEXT = "tq_text";
    static final String TAKE = "take", HOUR = "hour", CLOSE = "close", LATE = "late";

    private static PendingIntent pi(Context c, long id, String op, int nid, String text) {
        Intent i = new Intent(c, FollowupReceiver.class).setAction(ACTION)
                .setData(Uri.parse("onit-tq://" + op + "/" + id + "/" + nid))   // the data makes each button's intent its own
                .putExtra(TicketActivity.EXTRA_TICKET, id).putExtra(EXTRA_OP, op).putExtra(EXTRA_NID, nid);
        if (text != null) i.putExtra(EXTRA_TEXT, text);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Notification.Action action(String title, PendingIntent p) {
        return new Notification.Action.Builder(null, title, p).build();
    }

    /**
     * The buttons of an open ticket, first what comes next: a ticket nobody started gets "in progress" first, one in
     * work gets "close" first. max = how many to add (a notification shows three buttons in all).
     */
    static void add(Context c, Notification.Builder b, TicketDb.Ticket t, int nid, int max) {
        if (t == null || t.id <= 0 || !t.isOpen() || max <= 0) return;
        Notification.Action take = action("\u25B6 " + T.t("\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC"), pi(c, t.id, TAKE, nid, null));
        Notification.Action hour = action("\u23F0 " + T.t("\u05E2\u05D5\u05D3 \u05E9\u05E2\u05D4"), pi(c, t.id, HOUR, nid, null));
        Notification.Action close = action("\u2714 " + T.t("\u05E1\u05D2\u05D5\u05E8"), pi(c, t.id, CLOSE, nid, null));
        Notification.Action[] order = "Open".equals(t.status) ? new Notification.Action[]{take, hour, close} : new Notification.Action[]{close, hour};
        for (int i = 0; i < order.length && i < max; i++) b.addAction(order[i]);
    }

    /** "Tell the client I am late" through the WhatsApp bot, when the stop is a ticket the bot can write for; else null. */
    static Notification.Action late(Context c, String ticketRef, int nid, String text) {
        try {
            long id = Long.parseLong(ticketRef);
            TicketDb.Ticket t = TicketDb.get(c).load(id);
            if (t == null || !canBot(t)) return null;
            return action("\uD83D\uDCF2 " + T.t("\u05D4\u05D5\u05D3\u05E2 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05E2\u05DC \u05D4\u05D0\u05D9\u05D7\u05D5\u05E8"), pi(c, id, LATE, nid, text));
        } catch (Exception e) { Err.log(e); return null; }
    }

    /** The bot can write to this ticket's client: the team cloud is on, the ticket is in it and the client has a mobile number. */
    static boolean canBot(TicketDb.Ticket t) {
        return Sync.on() && Cloud.user() != null && ClientStore.mobile(t.clientPhone) && !Sync.cloudDoc("t", t.id).isEmpty();
    }

    /** A message to the ticket's client through the WhatsApp bot (the server sends what is written to waOut). */
    static boolean botSend(TicketDb.Ticket t, String text) {
        if (text == null || text.trim().isEmpty() || !canBot(t)) return false;
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("text", text.length() > 1500 ? text.substring(0, 1500) : text);
        m.put("by", Cloud.user().getUid());
        m.put("byName", Sync.myName());
        m.put("time", System.currentTimeMillis());
        Cloud.col("tickets").document(Sync.cloudDoc("t", t.id)).collection("waOut").add(m);
        return true;
    }

    static void onReceive(Context c, Intent i) {
        long id = i.getLongExtra(TicketActivity.EXTRA_TICKET, 0);
        String op = i.getStringExtra(EXTRA_OP);
        int nid = i.getIntExtra(EXTRA_NID, 0);
        TicketDb db = TicketDb.get(c);
        TicketDb.Ticket t = db.load(id);
        if (t == null || op == null) return;
        String said;
        if (LATE.equals(op)) {
            boolean ok = botSend(t, i.getStringExtra(EXTRA_TEXT));
            if (ok) db.addNote(id, "\uD83D\uDCF2 " + T.t("\u05E0\u05E9\u05DC\u05D7\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E2\u05DC \u05D0\u05D9\u05D7\u05D5\u05E8 (\u05DE\u05D4\u05D4\u05EA\u05E8\u05D0\u05D4)"));
            said = ok ? "\uD83D\uDCF2 " + T.t("\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05E2\u05DC \u05D4\u05D0\u05D9\u05D7\u05D5\u05E8 \u05E0\u05E9\u05DC\u05D7\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7") : T.t("\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05D3\u05E8\u05DA \u05D4\u05D1\u05D5\u05D8 \u2013 \u05E9\u05DC\u05D7 \u05DE\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF");
            if (!ok) { tell(c, t, said); return; }   // the late warning stays, with its WhatsApp button
        } else if (!t.isOpen()) {
            said = T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id + " " + T.t("\u05DB\u05D1\u05E8 \u05E1\u05D2\u05D5\u05E8\u05D4");
        } else if (TAKE.equals(op)) {
            String prev = t.status;
            t.status = "In progress";
            db.save(t);
            db.addNote(id, T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ") + He.status(prev) + " \u2190 " + He.status(t.status) + " " + T.t("(\u05DE\u05D4\u05D4\u05EA\u05E8\u05D0\u05D4)"));
            said = T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id + ": " + He.status(t.status);
        } else if (HOUR.equals(op)) {
            t.followupAt = System.currentTimeMillis() + 3600_000L;
            db.save(t);
            try { Followups.schedule(c, t); } catch (Exception e) { Err.log(e); }
            said = "\u23F0 " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id + ": " + T.t("\u05D0\u05D6\u05DB\u05D9\u05E8 \u05E9\u05D5\u05D1 \u05D1-") + RouteDay.hm(t.followupAt);
        } else if (CLOSE.equals(op)) {
            int left = 0;
            try { left = TicketTasks.open(c, id); } catch (Exception e) { Err.log(e); }
            if (left > 0) {
                // open sub-tasks: not closed blind from a button - the ticket's screen asks about them
                tell(c, t, "\uD83D\uDCCB " + left + " " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E2\u05D3\u05D9\u05D9\u05DF \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u2013 \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05D0 \u05E0\u05E1\u05D2\u05E8\u05D4. \u05E1\u05D5\u05D2\u05E8\u05D9\u05DD \u05DE\u05DE\u05E1\u05DA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4."));
                return;
            }
            String prev = t.status;
            t.status = "Closed";
            db.save(t);
            db.addNote(id, T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ") + He.status(prev) + " \u2190 " + He.status(t.status) + " " + T.t("(\u05DE\u05D4\u05D4\u05EA\u05E8\u05D0\u05D4)"));
            try { Followups.schedule(c, t); } catch (Exception e) { Err.log(e); }   // closed: the follow-up alarm is removed
            boolean sent = false;
            try {   // the short summary to the client, when "summary on closing" is automatic (as in the ticket's screen)
                if ("auto".equals(CallLogger.prefs(c).getString("close_summary", "auto"))) sent = botSend(t, TicketActivity.summaryText(c, t));
            } catch (Throwable e) { Err.log(e); }
            said = "\u2714 " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id + " " + T.t("\u05E0\u05E1\u05D2\u05E8\u05D4") + (sent ? " \u00B7 " + T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05E0\u05E9\u05DC\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7") : "");
        } else return;
        try { if (nid != 0) c.getSystemService(NotificationManager.class).cancel(nid); } catch (Exception e) { Err.log(e); }
        try { Toast.makeText(c, said, Toast.LENGTH_SHORT).show(); } catch (Exception e) { Err.log(e); }
    }

    /** The button could not do it: a short notification says why (a toast is not seen on a watch). */
    private static void tell(Context c, TicketDb.Ticket t, String text) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("ticket_quick", T.t("\u05DB\u05E4\u05EA\u05D5\u05E8\u05D9 \u05D4\u05EA\u05E8\u05D0\u05D4 \u2013 \u05DE\u05D4 \u05DC\u05D0 \u05D1\u05D5\u05E6\u05E2"), NotificationManager.IMPORTANCE_HIGH));
            int nid = 910000 + (int) (t.id % 50000);
            Intent open = new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            nm.notify(nid, new Notification.Builder(c, "ticket_quick").setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("\uD83C\uDFAB #" + t.id + " " + t.title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(PendingIntent.getActivity(c, nid, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                    .setAutoCancel(true).build());
        } catch (Exception e) { Err.log(e); }
    }
}
