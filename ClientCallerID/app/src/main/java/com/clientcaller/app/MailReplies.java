package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * E-mail replies to tickets / tasks: e-mails sent from the app carry a tag in the subject
 * ("[#T12]" = ticket 12, "[#K5]" = task 5); when a reply arrives (Gmail / Samsung Email / Outlook
 * notification) its text is added to that ticket / task. Without a tag: "ticket #12" in the subject,
 * or the sender's name of an e-mail sent from a ticket / task in the last 30 days.
 */
final class MailReplies {
    private MailReplies() { }

    private static final Pattern TAG = Pattern.compile("\\[#([TK])(\\d+)\\]");
    private static final Pattern TICKET = Pattern.compile("(?iu)(\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA|\u05E7\u05E8\u05D9\u05D0\u05D4|ticket|\u0437\u0430\u044F\u0432\u043A\u0430)\\s*(?:\u2116|#)\\s*(\\d+)");
    private static final String K_SENT = "mail_sent", K_SEEN = "mail_seen", CHANNEL = "asks";

    // ------------------------------------------------------------------ sending

    /** The subject with the tag of "t:12" / "k:5" (or a files prefix "t12" / "k5"); unchanged when unknown or already there. */
    static String tag(String subject, String target) {
        String s = subject == null ? "" : subject;
        String t = norm(target);
        if (t == null || TAG.matcher(s).find()) return s;
        return s + " [#" + (t.startsWith("t:") ? "T" : "K") + t.substring(2) + "]";
    }

    /** "t:12" / "k:5" from "t:12", "t12", "k5"; null for a task not saved yet ("kx\u2026"). */
    static String norm(String target) {
        if (target == null) return null;
        Matcher m = Pattern.compile("^([tk]):?(\\d+)$").matcher(target.trim());
        return m.matches() ? m.group(1) + ":" + m.group(2) : null;
    }

    /** Remembers who was e-mailed from which ticket / task (so a reply without the tag can still be matched). */
    static void sent(Context c, String target, String name, String email) {
        String t = norm(target);
        if (t == null) return;
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString(K_SENT, "[]"));
            JSONArray out = new JSONArray();
            long now = System.currentTimeMillis();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && now - o.optLong("at") < 30L * 24 * 3600 * 1000 && out.length() < 200) out.put(o);
            }
            out.put(new JSONObject().put("t", t).put("n", name == null ? "" : name.trim())
                    .put("e", email == null ? "" : email.trim().toLowerCase(Locale.ROOT)).put("at", now));
            CallLogger.prefs(c).edit().putString(K_SENT, out.toString()).apply();
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** "t:12" / "k:5" from a "[#T12]" / "[#K5]" tag (or "\u05E7\u05E8\u05D9\u05D0\u05D4 #12") in the text; null when none. */
    static String target(String text) {
        if (text == null) return null;
        Matcher m = TAG.matcher(text);
        if (m.find()) return ("T".equals(m.group(1)) ? "t:" : "k:") + m.group(2);
        Matcher tk = TICKET.matcher(text);
        return tk.find() ? "t:" + tk.group(2) : null;
    }

    // ------------------------------------------------------------------ receiving

    /** An e-mail notification. Returns a log line when it was added to a ticket / task, else null. */
    static String fromMail(Context c, Notification n) {
        Bundle ex = n.extras;
        String sender = str(ex.getCharSequence(Notification.EXTRA_TITLE)).trim();
        String text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
        String big = str(ex.getCharSequence(Notification.EXTRA_BIG_TEXT));
        String all = text + "\n" + big;
        String target = null;
        Matcher m = TAG.matcher(all);
        if (m.find()) target = ("T".equals(m.group(1)) ? "t:" : "k:") + m.group(2);
        if (target == null) {
            Matcher tk = TICKET.matcher(all);
            if (tk.find()) target = "t:" + tk.group(2);
        }
        if (target == null) target = bySender(c, sender);
        if (target == null) return null;
        long id = Long.parseLong(target.substring(2));
        if (target.startsWith("t:") ? TicketDb.get(c).load(id) == null : Tasks.load(c, id) == null) return null;

        String reply = replyText(text, big);
        if (reply.isEmpty()) return null;
        // The same e-mail shows again when the notification is updated.
        String h = target + Integer.toHexString((sender + reply).hashCode());
        try {
            JSONArray seen = new JSONArray(CallLogger.prefs(c).getString(K_SEEN, "[]"));
            for (int i = 0; i < seen.length(); i++) if (h.equals(seen.optString(i))) return null;
            seen.put(h);
            JSONArray keep = new JSONArray();
            for (int i = Math.max(0, seen.length() - 300); i < seen.length(); i++) keep.put(seen.optString(i));
            CallLogger.prefs(c).edit().putString(K_SEEN, keep.toString()).apply();
        } catch (Exception ignored) { Err.log(ignored); }

        Ask.log(c, target, "\u2709\uFE0F " + sender + T.t(" \u05E2\u05E0\u05D4 \u05D1\u05DE\u05D9\u05D9\u05DC: ") + reply);
        notifyReply(c, target, sender, reply);
        return T.t("\u05DE\u05D9\u05D9\u05DC \u05DE") + sender + " \u2192 " + (target.startsWith("t:") ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id : T.t("\u05DE\u05E9\u05D9\u05DE\u05D4"));
    }

    private static String bySender(Context c, String sender) {
        if (sender.isEmpty()) return null;
        String s = sender.toLowerCase(Locale.ROOT);
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString(K_SENT, "[]"));
            for (int i = a.length() - 1; i >= 0; i--) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String n = o.optString("n").toLowerCase(Locale.ROOT), e = o.optString("e");
                if ((!n.isEmpty() && (n.equals(s) || s.contains(n) || n.contains(s))) || (!e.isEmpty() && s.contains(e))) return o.optString("t");
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    /** The new text of the reply: without the subject line and the quoted e-mail below it. */
    static String replyText(String text, String big) {
        String body = big.isEmpty() ? text : big;
        StringBuilder out = new StringBuilder();
        int lines = 0;
        for (String raw : body.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            String low = line.toLowerCase(Locale.ROOT);
            if (low.startsWith("re:") || low.startsWith("fwd:") || low.startsWith("\u05D4\u05E9\u05D1:") || TAG.matcher(line).find()
                    || (!big.isEmpty() && line.equals(text.trim()))) continue;
            String head = line.split("(?i)(\u05D1\u05EA\u05D0\u05E8\u05D9\u05DA|\u05D1-?\u05D9\u05D5\u05DD [\u05D0-\u05E9]|\\bon .{0,80}wrote|wrote:|\u05DB\u05EA\u05D1:|\u05DB\u05EA\u05D1/\u05D4|\u05DB\u05EA\u05D1\u05D4:|-----|\\s>|^>|from:|\u05DE\u05D0\u05EA:|\u05E0\u05E9\u05DC\u05D7 \u05DE|sent from|\\s--\\s)")[0].trim();
            if (head.isEmpty()) break;
            if (out.length() > 0) out.append(' ');
            out.append(head);
            if (!head.equals(line) || ++lines >= 6 || out.length() > 500) break;
        }
        String r = out.toString().trim();
        return r.length() > 500 ? r.substring(0, 497) + "\u2026" : r;
    }

    static void notifyReply(Context c, String target, String who, String text) {
        Speak.reply(c, target, who, text);
        if (target.startsWith("t:")) {   // a ticket: the pop-up of ticket updates
            try { TicketAlert.update(c, Long.parseLong(target.substring(2)), "\u2709\uFE0F " + who + " " + T.t("\u05D1\u05DE\u05D9\u05D9\u05DC"), text); return; } catch (Exception ignored) { Err.log(ignored); }
        }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, T.t("\u05EA\u05E9\u05D5\u05D1\u05D5\u05EA \u05DC\u05E9\u05D0\u05DC\u05D5\u05EA"), NotificationManager.IMPORTANCE_DEFAULT));
        long id = Long.parseLong(target.substring(2));
        Intent open = target.startsWith("t:")
                ? new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, id)
                : new Intent(c, TasksActivity.class).putExtra(Tasks.EXTRA_ID, id);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int nid = 690000 + (int) (id % 100000) + (target.startsWith("t:") ? 0 : 50000);
        String where = target.startsWith("t:") ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + id : T.t("\u05DE\u05E9\u05D9\u05DE\u05D4");
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_action_email)
                .setContentTitle("\u2709\uFE0F " + who + " \u00B7 " + where)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text + "\n" + T.t("\u05E0\u05E9\u05DE\u05E8 \u05D1") + where))
                .setContentIntent(PendingIntent.getActivity(c, nid, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(0, "\uD83D\uDD0A " + T.t("\u05D4\u05E7\u05E8\u05D0"), Speak.action(c, nid % 100000, who + " " + T.t("\u05E2\u05E0\u05D4 \u05D1\u05DE\u05D9\u05D9\u05DC") + ": " + text))
                .setAutoCancel(true);
        nm.notify(nid, Car.build(c, b, nid, who + T.t(" \u05E2\u05E0\u05D4 \u05D1\u05DE\u05D9\u05D9\u05DC"), text, target));
    }

    private static String str(CharSequence cs) {
        return cs == null ? "" : cs.toString();
    }
}
