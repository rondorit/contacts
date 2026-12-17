package com.clientcaller.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.HashMap;
import java.util.Map;

/**
 * A client's WhatsApp message (to my own WhatsApp) was logged into his open ticket: when the AI sees a different
 * subject (the ticket is about e-mail, he asks to add a streamer), a notification offers to open a separate ticket.
 */
final class NewReq {
    private NewReq() { }

    static void check(Context c0, final TicketDb.Ticket t, final String name, final String text) {
        final Context c = c0.getApplicationContext();
        if (text == null || text.trim().length() < 12 || !Sync.on() || Cloud.user() == null) return;
        String about = (t.title + "\n" + t.description).trim();
        Map<String, Object> m = new HashMap<>();
        m.put("kind", "newreq");
        m.put("text", about.length() > 1000 ? about.substring(0, 1000) : about);
        m.put("items", text.length() > 2000 ? text.substring(0, 2000) : text);
        m.put("by", Cloud.user().getUid());
        m.put("at", System.currentTimeMillis());
        Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
            final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
            reg[0] = ref.addSnapshotListener((d, e) -> {
                if (d == null || d.getString("status") == null) return;
                if (reg[0] != null) reg[0].remove();
                try {
                    org.json.JSONObject o = new org.json.JSONObject(String.valueOf(d.getString("sumJson")));
                    if (o.optBoolean("isNew")) notifyNew(c, t, name, text, o.optString("title"));
                } catch (Exception ignored) { Err.log(ignored); }
            });
        });
    }

    private static void notifyNew(Context c, TicketDb.Ticket t, String name, String text, String title) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("newreq", "\u05D1\u05E7\u05E9\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05DE\u05DC\u05E7\u05D5\u05D7", NotificationManager.IMPORTANCE_HIGH));
        int id = 78000 + (int) (Math.abs(text.hashCode()) % 900);
        Intent open = new Intent(c, QuickTicketActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(QuickTicketActivity.EXTRA_NAME, t.clientName.isEmpty() ? name : t.clientName)
                .putExtra(QuickTicketActivity.EXTRA_PHONE, t.clientPhone)
                .putExtra(QuickTicketActivity.EXTRA_DESC, text);
        PendingIntent pi = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent keep = PendingIntent.getActivity(c, id + 1, new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String who = t.clientName.isEmpty() ? name : t.clientName;
        android.app.Notification.Builder b = (Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(c, "newreq") : new android.app.Notification.Builder(c))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("\uD83C\uDD95 \u05D1\u05E7\u05E9\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05DE" + who + (title.isEmpty() ? "?" : ": " + title + "?"))
                .setStyle(new android.app.Notification.BigTextStyle().bigText("\"" + text + "\"\n\u05E0\u05E8\u05E9\u05DD \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 #" + t.id + " (" + t.title + "), \u05D0\u05D1\u05DC \u05E0\u05E8\u05D0\u05D4 \u05DB\u05DE\u05D5 \u05E0\u05D5\u05E9\u05D0 \u05D0\u05D7\u05E8."))
                .setContentText(text)
                .setContentIntent(pi).setAutoCancel(true)
                .addAction(0, "\uD83C\uDD95 \u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4", pi)
                .addAction(0, "\u05D4\u05E9\u05D0\u05E8 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 #" + t.id, keep);
        try { nm.notify(id, b.build()); } catch (SecurityException ignored) { Err.log(ignored); }
    }
}
