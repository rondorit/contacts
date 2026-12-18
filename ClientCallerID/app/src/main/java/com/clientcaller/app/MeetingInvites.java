package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Parcelable;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Meeting invitations sent by WhatsApp (calendar.js keeps them in meeting.inv = [{name, phone, st, at, said, ans}],
 * st: "" not sent, "sent", "yes", "no"). A short WhatsApp reply from an invited person ("\u05DE\u05D0\u05E9\u05E8", "\uD83D\uDC4D",
 * "\u05DC\u05D0 \u05DE\u05EA\u05D0\u05D9\u05DD") marks their answer on the meeting and posts a notice.
 */
final class MeetingInvites {
    private MeetingInvites() { }

    /** WhatsApp message notification. Returns a log line when it answered an invitation, else null. */
    static String fromWhatsApp(Context c, Notification n, String title) {
        try {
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
            int yes = QuoteApprovals.intent(text);
            if (yes == 0 || sender == null) return null;
            String name = sender.replaceAll("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069]", "")
                    .replaceAll("\\s*\\(\\d+[^)]*\\)\\s*$", "").trim();
            java.util.Set<String> keys = new java.util.HashSet<>();
            if (name.replaceAll("[^0-9]", "").length() >= 8) keys.add(ClientStore.key(name));
            for (String p : PhoneContacts.numbersForName(c, name)) keys.add(ClientStore.key(p));
            int row = CallPopup.findClientRow(c, name);
            if (row >= 0) {
                String p = Data.get(c).firstPhone(row);
                if (p != null && !p.isEmpty()) keys.add(ClientStore.key(p));
            }
            keys.remove("");

            // the invitation (still waiting, or answered in the last hours) of a meeting that has not ended
            long now = System.currentTimeMillis();
            JSONObject bestM = null;
            JSONObject bestI = null;
            JSONArray all = MeetingsActivity.Store.all(c);
            for (int i = 0; i < all.length(); i++) {
                JSONObject m = all.getJSONObject(i);
                if (m.optLong("end") < now - 3_600_000L) continue;
                JSONArray inv = m.optJSONArray("inv");
                if (inv == null) continue;
                for (int k = 0; k < inv.length(); k++) {
                    JSONObject p = inv.optJSONObject(k);
                    if (p == null || p.optString("st").isEmpty()) continue;
                    boolean waiting = "sent".equals(p.optString("st"));
                    if (!waiting && now - p.optLong("ans") > 6 * 3_600_000L) continue;
                    String pk = ClientStore.key(p.optString("phone"));
                    boolean same = (!pk.isEmpty() && keys.contains(pk))
                            || VoiceContact.norm(p.optString("name")).equals(VoiceContact.norm(name));
                    if (!same) continue;
                    if (bestI == null || p.optLong("at") > bestI.optLong("at")) { bestI = p; bestM = m; }
                }
            }
            if (bestM == null) return null;
            bestI.put("st", yes > 0 ? "yes" : "no").put("said", text.trim()).put("ans", now);
            bestM.put("updated", now);
            MeetingsActivity.Store.save(c, bestM.toString());
            notifyAnswer(c, bestM, bestI, yes > 0);
            return T.t("\u05EA\u05E9\u05D5\u05D1\u05D4 \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4 \"") + bestM.optString("title") + "\": " + bestI.optString("name")
                    + " " + (yes > 0 ? T.t("\u05D0\u05D9\u05E9\u05E8/\u05D4") : T.t("\u05DC\u05D0 \u05DE\u05EA\u05D0\u05D9\u05DD"));
        } catch (Exception e) {
            return null;
        }
    }

    private static void notifyAnswer(Context c, JSONObject m, JSONObject p, boolean yes) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("meeting_replies", T.t("\u05D0\u05D9\u05E9\u05D5\u05E8\u05D9 \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"), NotificationManager.IMPORTANCE_HIGH));
            int id = 470000 + Math.abs(m.optString("id").hashCode() % 20000);
            Intent open = new Intent(c, MeetingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            int yesN = 0, all = 0;
            JSONArray inv = m.optJSONArray("inv");
            for (int k = 0; inv != null && k < inv.length(); k++) {
                JSONObject x = inv.optJSONObject(k);
                if (x == null || x.optString("st").isEmpty()) continue;
                all++;
                if ("yes".equals(x.optString("st"))) yesN++;
            }
            String body = "\uD83D\uDCC5 " + m.optString("title") + " \u00B7 " + TicketDb.fmt(m.optLong("start"))
                    + "\n\uD83D\uDCAC " + p.optString("said") + "\n" + T.t("\u05D0\u05D9\u05E9\u05E8\u05D5: ") + yesN + "/" + all;
            Notification nb = new Notification.Builder(c, "meeting_replies")
                    .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
                    .setContentTitle((yes ? "\u2705 " : "\u274C ") + p.optString("name") + " " + (yes ? T.t("\u05D0\u05D9\u05E9\u05E8/\u05D4 \u05D0\u05EA \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4") : T.t("\u2014 \u05DC\u05D0 \u05DE\u05EA\u05D0\u05D9\u05DD \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4")))
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body))
                    .setContentIntent(PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                    .setAutoCancel(true)
                    .build();
            nm.notify(id, nb);
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
