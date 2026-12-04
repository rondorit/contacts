package com.onit.lite;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.net.Uri;

import org.json.JSONObject;

/** Fires a reminder / task alarm as a notification, and handles its "done" and "snooze" buttons. */
public class AlarmReceiver extends BroadcastReceiver {
    static final String FIRE = "com.onit.lite.FIRE", DONE = "com.onit.lite.DONE", SNOOZE = "com.onit.lite.SNOOZE";
    static final String CHANNEL = "reminders";

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction() == null ? "" : i.getAction();
        String kind = i.getStringExtra("kind");
        int id = i.getIntExtra("id", 0);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        int code = Alarms.code(kind, id);
        JSONObject o = Store.find(c, kind, id);
        if (o == null) { nm.cancel(code); return; }
        if (DONE.equals(a)) {
            nm.cancel(code);
            if (Store.TASKS.equals(kind) || o.optString("rep").isEmpty()) {
                Store.put(o, "done", true);
                Store.put(o, "doneAt", System.currentTimeMillis());
                Store.save(c);
                Alarms.cancel(c, kind, id);
            }
            MainActivity.refresh();
            return;
        }
        if (SNOOZE.equals(a)) {
            nm.cancel(code);
            Alarms.snooze(c, kind, id, System.currentTimeMillis() + 10 * 60000L);
            return;
        }
        if (o.optBoolean("done")) return;
        if (Store.REMS.equals(kind) && !o.optString("rep").isEmpty() && !i.getBooleanExtra("snz", false)) {
            Store.put(o, "at", Alarms.next(o.optLong("at"), o.optString("rep")));
            Store.save(c);
            Alarms.set(c, kind, o);
        }
        show(c, nm, kind, o, code);
        MainActivity.refresh();
    }

    private static PendingIntent action(Context c, String act, String kind, int id) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(act).putExtra("kind", kind).putExtra("id", id);
        return PendingIntent.getBroadcast(c, Alarms.code(kind, id), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void channel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA", NotificationManager.IMPORTANCE_HIGH);
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
    }

    private static void show(Context c, NotificationManager nm, String kind, JSONObject o, int code) {
        channel(c);
        boolean task = Store.TASKS.equals(kind);
        String title = (task ? "\u2705 " : "\uD83D\uDD14 ") + o.optString("title");
        StringBuilder sub = new StringBuilder();
        String who = o.optString("who"), ph = o.optString("ph");
        if (!who.isEmpty() || !ph.isEmpty()) sub.append("\uD83D\uDC64 ").append(who.isEmpty() ? ph : who);
        if (!o.optString("notes").isEmpty()) sub.append(sub.length() > 0 ? "\n" : "").append(o.optString("notes"));
        Intent open = new Intent(c, MainActivity.class).putExtra("tab", kind)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Icon ic = Icon.createWithResource(c, R.drawable.ic_stat);
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setColor(Ui.ACCENT)
                .setContentTitle(title)
                .setContentText(sub.toString())
                .setStyle(new Notification.BigTextStyle().bigText(sub.toString()))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, code, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(new Notification.Action.Builder(ic, "\u2714 \u05D1\u05D5\u05E6\u05E2", action(c, DONE, kind, o.optInt("id"))).build())
                .addAction(new Notification.Action.Builder(ic, "\u23F0 \u05E2\u05D5\u05D3 10 \u05D3\u05E7'", action(c, SNOOZE, kind, o.optInt("id"))).build());
        if (!ph.isEmpty()) {
            Intent dial = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(ph))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            b.addAction(new Notification.Action.Builder(ic, "\uD83D\uDCDE \u05D7\u05D9\u05D5\u05D2", PendingIntent.getActivity(c, code, dial, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
        }
        try { nm.notify(code, b.build()); } catch (SecurityException ignored) { }
    }
}
