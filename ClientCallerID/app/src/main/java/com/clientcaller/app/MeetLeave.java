package com.clientcaller.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import org.json.JSONArray;
import org.json.JSONObject;

/** Before a meeting with a place: "\uD83D\uDE97 \u05D9\u05E6\u05D0\u05EA\u05D9?" \u2013 opens the arrival-time sheet (CAL.leave) to send the ETA to the participants. */
final class MeetLeave {
    private MeetLeave() { }

    static final String ACTION = "com.clientcaller.app.MEET_LEAVE";

    private static PendingIntent alarm(Context c, String id) {
        Intent i = new Intent(c, Receiver.class).setAction(ACTION).putExtra("id", id);
        return PendingIntent.getBroadcast(c, ("leave" + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static boolean mine(JSONObject p) {
        if (Cloud.user() == null || Cloud.org().isEmpty()) return true;
        String me = Cloud.user().getUid();
        if (me.equals(p.optString("by"))) return true;
        JSONArray who = p.optJSONArray("who");
        if (who != null) for (int i = 0; i < who.length(); i++) { JSONObject w = who.optJSONObject(i); if (w != null && me.equals(w.optString("id"))) return true; }
        return false;
    }

    static void schedule(Context c, JSONObject p) {
        MeetRec.schedule(c, p);   // "🎙️ the meeting started – record" at its start
        try {
            String id = p.optString("id");
            if (id.isEmpty()) return;
            AlarmManager am = c.getSystemService(AlarmManager.class);
            am.cancel(alarm(c, id));
            boolean where = !p.optString("place").isEmpty() || !p.optString("address").isEmpty() || p.optDouble("lat", 0) != 0;
            if (p.optBoolean("deleted") || !where || !mine(p)) { LeaveAlert.cancel(c, "meet_" + id); return; }
            // with a point or an address: "time to leave" by the driving time from where I am (instead of a fixed time)
            if (p.optDouble("lat", 0) != 0 || !p.optString("address").isEmpty()) {
                LeaveAlert.set(c, "meet_" + id, p.optLong("start"), p.optDouble("lat", 0), p.optDouble("lng", 0), p.optString("place"), p.optString("address"), p.optString("title"), p.optInt("arrive", -1));
                return;
            }
            long lead = Math.max(30, p.optInt("remind", 30)) * 60_000L;
            long at = p.optLong("start") - lead;
            if (at <= System.currentTimeMillis()) return;
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, id));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static void rescheduleAll(Context c) {
        try {
            JSONArray a = MeetingsActivity.Store.all(c);
            for (int i = 0; i < a.length(); i++) schedule(c, a.getJSONObject(i));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static Intent open(Context c, String id) {
        return new Intent(c, MeetingsActivity.class).putExtra("leave", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            String id = i.getStringExtra("id");
            if (id == null) return;
            JSONObject p = MeetingsActivity.Store.map(c).optJSONObject(id);
            if (p == null || p.optBoolean("deleted") || p.optLong("start") < System.currentTimeMillis()) return;
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("meet_leave", T.t("\u05D9\u05E6\u05D9\u05D0\u05D4 \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4"), NotificationManager.IMPORTANCE_HIGH));
            int nid = 870000 + Math.abs(id.hashCode() % 10000);
            int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            PendingIntent go = PendingIntent.getActivity(c, nid, open(c, id), fl);
            String where = p.optString("place").isEmpty() ? p.optString("address") : p.optString("place");
            String title = "\uD83D\uDE97 " + T.t("\u05D9\u05D5\u05E6\u05D0 \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4?") + " " + p.optString("title");
            String text = TicketDb.fmt(p.optLong("start")) + (where.isEmpty() ? "" : " \u00B7 \uD83D\uDCCD " + where)
                    + "\n" + T.t("\"\u05D9\u05E6\u05D0\u05EA\u05D9\" \u2013 \u05E9\u05E2\u05EA \u05D4\u05D4\u05D2\u05E2\u05D4 \u05DC\u05E4\u05D9 \u05D4\u05EA\u05E0\u05D5\u05E2\u05D4, \u05D5\u05E9\u05DC\u05D9\u05D7\u05D4 \u05DC\u05DE\u05E9\u05EA\u05EA\u05E4\u05D9\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4.");
            Notification.Builder nb = new Notification.Builder(c, "meet_leave")
                    .setSmallIcon(android.R.drawable.ic_menu_directions)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(go)
                    .setAutoCancel(true)
                    .addAction(new Notification.Action.Builder(null, "\uD83D\uDE97 " + T.t("\u05D9\u05E6\u05D0\u05EA\u05D9 \u2013 \u05E9\u05DC\u05D7 \u05E9\u05E2\u05EA \u05D4\u05D2\u05E2\u05D4"), go).build());
            nm.notify(nid, nb.build());
        }
    }
}
