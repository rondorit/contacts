package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Parcelable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tasks from WhatsApp:
 *  1. A message that starts with T.t("\u05DE\u05E9\u05D9\u05DE\u05D4") (e.g. T.t("\u05DE\u05E9\u05D9\u05DE\u05D4: \u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05DE\u05D3\u05E4\u05E1\u05EA \u05DE\u05D7\u05E8 \u05D1-10")) creates a task
 *     right away (date/time understood from the text), with "open" and "undo" buttons.
 *  2. The WhatsApp-message notification of the app also gets a T.t("\u2705 \u05DE\u05E9\u05D9\u05DE\u05D4") button (see WaMessages).
 */
final class WaTask {
    static final String KEY_ENABLED = "wa_task";
    static final String ACTION_UNDO = "com.clientcaller.app.WA_TASK_UNDO";
    private static final String CHANNEL = "wa_tasks";
    // T.t("\u05DE\u05E9\u05D9\u05DE\u05D4") / T.t("#\u05DE\u05E9\u05D9\u05DE\u05D4") / "task" at the start, but not a team reply like T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 #12 \u05D1\u05D5\u05E6\u05E2").
    private static final Pattern KEYWORD = Pattern.compile("^\\s*#?(\u05DE\u05E9\u05D9\u05DE\u05D4|task|todo|\u0437\u0430\u0434\u0430\u0447\u0430)(?!\\s*#\\d)(?=[\\s:\\-\u2013])\\s*[:\\-\u2013]?\\s*(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private WaTask() { }

    static boolean enabled(Context c) {
        return CallLogger.prefs(c).getBoolean(KEY_ENABLED, true);
    }

    /** Returns a log line if the message was turned into a task, otherwise null. */
    static String fromWhatsApp(Context c, Notification n, String title) {
        if (!enabled(c)) return null;
        Bundle ex = n.extras;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        String sender = title, text = ex.getCharSequence(Notification.EXTRA_TEXT) == null ? "" : ex.getCharSequence(Notification.EXTRA_TEXT).toString();
        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            CharSequence t = last.getCharSequence("text");
            if (t != null) text = t.toString();
            CharSequence s = last.getCharSequence("sender");
            if (s != null && s.length() > 0) sender = s.toString();
        }
        Matcher m = KEYWORD.matcher(text);
        if (!m.matches() || sender == null) return null;
        String body = m.group(2).trim();
        if (body.isEmpty()) return null;
        // Same message shown twice (WhatsApp re-posts notifications): only once.
        String dupKey = "watask_" + Integer.toHexString((sender + body).hashCode());
        long now = System.currentTimeMillis();
        if (now - CallLogger.prefs(c).getLong(dupKey, 0) < 10 * 60 * 1000L) return T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05DB\u05E4\u05D5\u05DC\u05D4)");
        CallLogger.prefs(c).edit().putLong(dupKey, now).apply();

        Tasks.Task t = build(c, sender.trim(), body);
        t.notes = T.t("\uD83D\uDCAC \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 ") + sender.trim() + ":\n" + body;
        Tasks.save(c, t);
        notifyCreated(c, t);
        return T.t("\u05E0\u05D5\u05E6\u05E8\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4: ") + t.title;
    }

    /** Task prefilled from a message: client (if known), title from the first line, date/time from the text. */
    static Tasks.Task build(Context c, String sender, String text) {
        Tasks.Task t = new Tasks.Task();
        int row = CallPopup.findClientRow(c, sender);
        if (row >= 0) {
            ClientStore s = Data.get(c);
            t.client = s.name(row);
            t.phone = s.firstPhone(row);
        } else {
            t.client = sender;
            if (sender.replaceAll("[^0-9]", "").length() >= 8) t.phone = sender;
        }
        String first = text.split("\n")[0].trim();
        HebrewWhen.Parsed p = HebrewWhen.parse(first);
        t.title = p.rest.isEmpty() ? first : p.rest;
        if (t.title.length() > 80) t.title = t.title.substring(0, 80) + "\u2026";
        t.dueAt = p.when;
        t.remind = p.when > 0;
        return t;
    }

    /** Intent that opens a new prefilled task (for the button on WhatsApp-message notifications). */
    static Intent newTaskIntent(Context c, String sender, String text) {
        Tasks.Task t = build(c, sender, text);
        return new Intent(c, TasksActivity.class).putExtra("new", true)
                .putExtra("title", t.title).putExtra("notes", T.t("\uD83D\uDCAC \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 ") + sender + ":\n" + text).putExtra("due", t.dueAt)
                .putExtra(TicketActivity.EXTRA_NAME, t.client).putExtra(TicketActivity.EXTRA_PHONE, t.phone)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    private static void notifyCreated(Context c, Tasks.Task t) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), NotificationManager.IMPORTANCE_DEFAULT));
        int nid = 660000 + (int) (t.id % 100000);
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(c, nid, new Intent(c, TasksActivity.class).putExtra(Tasks.EXTRA_ID, t.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl);
        PendingIntent undo = PendingIntent.getBroadcast(c, nid + 1, new Intent(c, FollowupReceiver.class).setAction(ACTION_UNDO)
                .putExtra(Tasks.EXTRA_ID, t.id), fl);
        String when = t.dueAt > 0 ? " \u2022 " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date(t.dueAt)) : "";
        nm.notify(nid, new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_today)
                .setContentTitle(T.t("\u2705 \u05E0\u05D5\u05E6\u05E8\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"))
                .setContentText(t.title + when)
                .setStyle(new Notification.BigTextStyle().bigText(t.title + when + (t.client.isEmpty() ? "" : "\n" + t.client)))
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, T.t("\u05E4\u05EA\u05D7 / \u05E2\u05E8\u05D5\u05DA"), open).build())
                .addAction(new Notification.Action.Builder(null, T.t("\u21A9 \u05D1\u05D8\u05DC"), undo).build())
                .setAutoCancel(true)
                .build());
    }

    static void onUndo(Context c, Intent i) {
        long id = i.getLongExtra(Tasks.EXTRA_ID, 0);
        if (id > 0) Tasks.delete(c, id);
        c.getSystemService(NotificationManager.class).cancel(660000 + (int) (id % 100000));
    }
}
