package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;

/**
 * \uD83D\uDD14 One place for "something new happened in a ticket": a client's WhatsApp, an e-mail reply, a note or a status from
 * the team cloud, a new ticket from the bot / the web / a client. Shown in the status bar AND as a pop-up (heads-up):
 * a high-importance channel with sound and vibration. One notification per ticket \u2013 the newest update replaces it.
 */
final class TicketAlert {
    private TicketAlert() { }

    static final String CH = "ticket_updates";
    /** The ticket that is open on the screen right now (its updates are seen there \u2013 no pop-up). */
    static volatile long onScreen = 0;
    /** Redraws the open ticket screen (its notes and pictures) when new notes arrive from the cloud. */
    static volatile java.lang.ref.WeakReference<Runnable> screenRefresh;

    /** New notes of a ticket arrived: the open screen of that ticket shows them at once. */
    static void notesArrived(long id) {
        java.lang.ref.WeakReference<Runnable> w = screenRefresh;
        Runnable r = w == null ? null : w.get();
        if (r != null && onScreen == id) new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
    }

    static void channel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CH) != null) return;
        NotificationChannel ch = new NotificationChannel(CH, T.t("\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA (\u05E7\u05D5\u05E4\u05E5)"), NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4, \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 / \u05DE\u05D9\u05D9\u05DC \u05DE\u05DC\u05E7\u05D5\u05D7, \u05E2\u05D3\u05DB\u05D5\u05DF \u05DE\u05D4\u05E6\u05D5\u05D5\u05EA \u2013 \u05D1\u05E9\u05D5\u05E8\u05EA \u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05D5\u05D1\u05D7\u05DC\u05D5\u05DF \u05E7\u05D5\u05E4\u05E5"));
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 250, 150, 250});
        ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build());
        ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm.createNotificationChannel(ch);
    }

    /** A new ticket (from outside: the bot, the web, a client, the team). */
    /** Removes the ticket's notification (the ticket left this phone). */
    static void cancel(Context c, long id) {
        c.getSystemService(NotificationManager.class).cancel(770000 + (int) (id % 100000));
    }

    static void newTicket(Context c, long id, String how) {
        TicketDb.Ticket t = TicketDb.get(c).load(id);
        if (t == null) return;
        post(c, t, "\uD83C\uDD95 " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4") + (how == null || how.isEmpty() ? "" : " \u00B7 " + how),
                t.title + (t.clientName.isEmpty() ? "" : "\n\uD83D\uDC64 " + t.clientName) + (t.description.isEmpty() ? "" : "\n" + t.description));
    }

    /** An update in a ticket: icon + who / where ("\uD83D\uDCAC \u05D3\u05E0\u05D9 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), and the text. */
    static void update(Context c, long id, String head, String text) {
        TicketDb.Ticket t = TicketDb.get(c).load(id);
        if (t == null) return;
        post(c, t, head, text, null);
    }

    /** \uD83D\uDCF7 A picture arrived in a ticket (e.g. the client sent it on WhatsApp): the notification shows the picture itself. */
    static void photo(Context c, long id, String head, String text, java.io.File f) {
        TicketDb.Ticket t = TicketDb.get(c).load(id);
        if (t == null) return;
        android.graphics.Bitmap bm = null;
        try { bm = Media.thumb(f, 720); } catch (Throwable ignored) { Err.log(ignored); }
        post(c, t, head, text, bm);
    }

    private static void post(Context c, TicketDb.Ticket t, String head, String text) {
        post(c, t, head, text, null);
    }

    private static void post(Context c, TicketDb.Ticket t, String head, String text, android.graphics.Bitmap pic) {
        try {
            if (!CallLogger.prefs(c).getBoolean("ticket_alerts", true)) return;
            if (onScreen == t.id) return;
            channel(c);
            int nid = 770000 + (int) (t.id % 100000);
            Intent open = new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            String title = "\uD83C\uDFAB #" + t.id + " " + t.title + (t.clientName.isEmpty() ? "" : " \u00B7 " + t.clientName);
            String body = head + (text == null || text.isEmpty() ? "" : ": " + text);
            Notification.Builder b = new Notification.Builder(c, CH)
                    .setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(pic != null ? new Notification.BigPictureStyle().bigPicture(pic).setSummaryText(body) : new Notification.BigTextStyle().bigText(body))
                    .setCategory(Notification.CATEGORY_MESSAGE)
                    .setWhen(System.currentTimeMillis())
                    .setShowWhen(true)
                    .setGroup("tickets")
                    .addAction(0, "\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0"), Speak.action(c, 50000 + (int) (t.id % 30000), T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 ") + t.id + ". " + body))
                    .setContentIntent(PendingIntent.getActivity(c, nid, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                    .setAutoCancel(true);
            TicketQuick.add(c, b, t, nid, 2);   // background buttons (also on a watch): in progress / close, in an hour
            c.getSystemService(NotificationManager.class).notify(nid, Car.build(c, b, nid, title, body, "t:" + t.id));
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
