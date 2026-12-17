package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Parcelable;

import java.util.HashMap;
import java.util.Map;

/** WhatsApp message from a client -> notification with "Open ticket" (client + message filled in). */
final class WaMessages {
    static final String KEY_ENABLED = "wa_msg_ticket";
    private static final String CHANNEL = "wa_messages";
    private static final Map<String, String> recent = new HashMap<>();
    private static final Map<String, Long> recentTime = new HashMap<>();

    private WaMessages() { }

    static final String ACTION_REMIND = "com.clientcaller.app.WA_REMIND";
    /** A message about a fault: offered even when the sender is not in the Excel list. */
    private static final java.util.regex.Pattern FAULT = java.util.regex.Pattern.compile(
            "(\u05EA\u05E7\u05DC\u05D4|\u05EA\u05E7\u05D5\u05DC|\u05DC\u05D0 \u05E2\u05D5\u05D1\u05D3|\u05DC\u05D0 \u05E2\u05D5\u05D1\u05D3\u05EA|\u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7|\u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7\u05EA|\u05DC\u05D0 \u05E0\u05D3\u05DC\u05E7|\u05DC\u05D0 \u05DE\u05D3\u05E4\u05D9\u05E1|\u05DC\u05D0 \u05DE\u05EA\u05D7\u05D1\u05E8|\u05E0\u05EA\u05E7\u05E2|\u05E7\u05E8\u05E1|\u05E9\u05D2\u05D9\u05D0\u05D4|\u05D1\u05E2\u05D9\u05D4|\u05D3\u05D7\u05D5\u05E3|\u05D0\u05D9\u05DF \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8|\u05D0\u05D9\u05DF \u05E8\u05E9\u05EA|\u05D0\u05D9\u05DF \u05D7\u05D9\u05D1\u05D5\u05E8|\u05E0\u05E4\u05DC"
                    + "|problem|issue|error|not working|doesn.?t work|won.?t open|broken|urgent|crash"
                    + "|\u043D\u0435 \u0440\u0430\u0431\u043E\u0442\u0430\u0435\u0442|\u043D\u0435 \u043E\u0442\u043A\u0440\u044B\u0432\u0430\u0435\u0442\u0441\u044F|\u043E\u0448\u0438\u0431\u043A\u0430|\u043F\u0440\u043E\u0431\u043B\u0435\u043C\u0430|\u0441\u043B\u043E\u043C\u0430\u043B|\u0441\u0440\u043E\u0447\u043D\u043E)",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    static boolean isFault(String text) {
        return text != null && FAULT.matcher(text).find();
    }

    static final String KEY_MODE = "wa_msg_mode";   // 0 = off, 1 = Excel clients only, 2 = also phone contacts

    static int mode(Context c) {
        android.content.SharedPreferences p = CallLogger.prefs(c);
        if (p.contains(KEY_MODE)) return p.getInt(KEY_MODE, 1);
        return p.getBoolean(KEY_ENABLED, true) ? 1 : 0;
    }

    static boolean enabled(Context c) {
        return mode(c) > 0;
    }

    /** Returns a short description for the diagnostics log. */
    static String onNotification(Context c, Notification n, String title) {
        if (!enabled(c)) return T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DE\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05DB\u05D1\u05D5\u05D9\u05D4");
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA - \u05D3\u05D9\u05DC\u05D5\u05D2");
        Bundle ex = n.extras;
        if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return T.t("\u05E7\u05D1\u05D5\u05E6\u05D4 - \u05D3\u05D9\u05DC\u05D5\u05D2");

        String sender = title;
        String text = ex.getCharSequence(Notification.EXTRA_TEXT) == null ? ""
                : ex.getCharSequence(Notification.EXTRA_TEXT).toString();
        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            CharSequence t = last.getCharSequence("text");
            if (t != null) text = t.toString();
            CharSequence s = last.getCharSequence("sender");
            if (s != null && s.length() > 0) sender = s.toString();
        }
        text = text.trim();
        if (sender == null || sender.trim().isEmpty() || text.isEmpty()) return T.t("\u05D0\u05D9\u05DF \u05E9\u05D5\u05DC\u05D7 \u05D0\u05D5 \u05D8\u05E7\u05E1\u05D8");

        ClientStore s = Data.get(c);
        int row = CallPopup.findClientRow(c, sender.trim());
        String phone = null;
        String name = sender.trim();
        if (row >= 0) {
            name = s.name(row);
            phone = s.firstPhone(row);
        } else {
            String digits = name.replaceAll("[^0-9]", "");
            if (digits.length() >= 8) phone = name;
            else if (!PhoneContacts.numbersForName(c, name).isEmpty()) phone = PhoneContacts.numbersForName(c, name).get(0);
        }
        boolean fault = isFault(text);
        if (row < 0 && phone == null && !fault) return T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DE\u05DE\u05D9 \u05E9\u05DC\u05D0 \u05DC\u05E7\u05D5\u05D7: ") + name;
        if (row < 0 && mode(c) == 1 && !fault) return T.t("\u05DC\u05D0 \u05D1\u05D0\u05E7\u05E1\u05DC (\u05E8\u05E7 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DE\u05D4\u05D0\u05E7\u05E1\u05DC): ") + name;

        // Collect this sender's messages from the last 15 minutes into one description.
        long now = System.currentTimeMillis();
        String key = name;
        String prev = recent.get(key);
        Long prevT = recentTime.get(key);
        String desc = (prev != null && prevT != null && now - prevT < 15 * 60 * 1000)
                ? (prev.endsWith(text) ? prev : prev + "\n" + text) : text;
        if (desc.length() > 1500) desc = desc.substring(desc.length() - 1500);
        recent.put(key, desc);
        recentTime.put(key, now);

        Intent open = new Intent(c, TicketActivity.class)
                .putExtra(TicketActivity.EXTRA_DESC, T.t("\u05D4\u05D5\u05D3\u05E2\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4:\n") + desc)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (row >= 0) open.putExtra(DetailActivity.EXTRA_ROW, row);
        else open.putExtra(TicketActivity.EXTRA_NAME, name).putExtra(TicketActivity.EXTRA_PHONE, phone == null ? "" : phone);
        int id = 80000 + Math.abs(key.hashCode() % 10000);
        PendingIntent pi = PendingIntent.getActivity(c, id, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DE\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"),
                NotificationManager.IMPORTANCE_DEFAULT));
        Notification.Builder nb0 = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentTitle((fault ? "\uD83D\uDEE0 " + T.t("\u05EA\u05E7\u05DC\u05D4 \u2013 ") : "\uD83D\uDCAC ") + name + T.t(" \u05DB\u05EA\u05D1 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") + (row >= 0 ? "" : T.t(" (\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8)")))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(desc))
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(null, T.t("\uD83D\uDCDD \u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA"), pi).build())
                .addAction(new Notification.Action.Builder(null, T.t("\u2705 \u05DE\u05E9\u05D9\u05DE\u05D4"), PendingIntent.getActivity(c, id + 20000,
                        WaTask.newTaskIntent(c, name, desc), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
                .addAction(new Notification.Action.Builder(null, T.t("\u23F0 \u05EA\u05D6\u05DB\u05D9\u05E8 \u05D1\u05E2\u05D5\u05D3 \u05E9\u05E2\u05D4"), PendingIntent.getBroadcast(c, id + 40000,
                        new Intent(c, FollowupReceiver.class).setAction(ACTION_REMIND).putExtra("name", name)
                                .putExtra("phone", phone == null ? "" : phone).putExtra("text", desc).putExtra("nid", id),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
                .setAutoCancel(true)
                .setOnlyAlertOnce(true);
        // In the car (Android Auto) it is read aloud; a voice reply becomes a task.
        nm.notify(id, Car.build(c, nb0, id, (fault ? T.t("\u05EA\u05E7\u05DC\u05D4 \u2013 ") : "") + name, desc, ""));
        return (fault ? T.t("\u05EA\u05E7\u05DC\u05D4 \u2013 ") : "") + T.t("\u05D4\u05D5\u05E6\u05E2\u05D4 \u05E7\u05E8\u05D9\u05D0\u05D4: ") + name;
    }

    /** "\u23F0 Remind me in an hour": a task with the message, due in one hour (its reminder rings then). */
    static void onRemind(Context c, Intent i) {
        String name = String.valueOf(i.getStringExtra("name")), text = String.valueOf(i.getStringExtra("text"));
        Tasks.Task t = WaTask.build(c, name, text);
        if (t.phone.isEmpty()) t.phone = String.valueOf(i.getStringExtra("phone")).replace("null", "");
        String first = text.split("\n")[0].trim();
        if (first.length() > 60) first = first.substring(0, 57) + "\u2026";
        t.title = (isFault(text) ? T.t("\u05EA\u05E7\u05DC\u05D4: ") : T.t("\u05DC\u05D7\u05D6\u05D5\u05E8 \u05DC") + name + ": ") + first;
        t.notes = T.t("\uD83D\uDCAC \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 ") + name + ":\n" + text;
        t.dueAt = System.currentTimeMillis() + 60 * 60 * 1000L;
        t.remind = true;
        Tasks.save(c, t);
        try { c.getSystemService(NotificationManager.class).cancel(i.getIntExtra("nid", 0)); } catch (Exception ignored) { Err.log(ignored); }
        android.widget.Toast.makeText(c, T.t("\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05E2\u05D5\u05D3 \u05E9\u05E2\u05D4: ") + name, android.widget.Toast.LENGTH_LONG).show();
    }
}
