package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;

/**
 * While driving: a WhatsApp message gets an automatic answer once per chat ("\u05D0\u05E0\u05D9 \u05D1\u05E0\u05D4\u05D9\u05D2\u05D4, \u05D0\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05DA\u2026"),
 * is read aloud with a voice reply offered, and is remembered \u2013 when the drive ends, a list of whom to get back to.
 */
final class Drive {
    private Drive() { }

    static final String DEFAULT = "\u05E9\u05DC\u05D5\u05DD, \u05D0\u05E0\u05D9 \u05DB\u05E8\u05D2\u05E2 \u05D1\u05E0\u05D4\u05D9\u05D2\u05D4 \u05D5\u05DC\u05D0 \u05D9\u05DB\u05D5\u05DC \u05DC\u05E2\u05E0\u05D5\u05EA. \u05D0\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05DA \u05D1\u05D4\u05E7\u05D3\u05DD. \u05D0\u05DD \u05D6\u05D4 \u05D3\u05D7\u05D5\u05E3 \u2013 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8.";

    private static SharedPreferences sp(Context c) { return CallLogger.prefs(c); }

    static boolean replyOn(Context c) { return sp(c).getBoolean("drive_reply_on", true); }

    static String text(Context c) { return sp(c).getString("drive_reply", DEFAULT); }

    static void editText(final Activity a, final Runnable after) {
        final android.widget.EditText e = new android.widget.EditText(a);
        e.setText(text(a));
        e.setMinLines(3);
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCAC \u05D4\u05EA\u05E9\u05D5\u05D1\u05D4 \u05D4\u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05E0\u05D4\u05D9\u05D2\u05D4").setView(e)
                .setPositiveButton("\u05E9\u05DE\u05D5\u05E8", (d, w) -> { sp(a).edit().putString("drive_reply", e.getText().toString().trim()).apply(); after.run(); })
                .setNeutralButton("\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC", (d, w) -> { sp(a).edit().remove("drive_reply").apply(); after.run(); })
                .setNegativeButton("\u05D1\u05D9\u05D8\u05D5\u05DC", null).show();
    }

    private static String clean(String title) {
        return title == null ? "" : title.replaceAll("\\s*\\(\\d+.*\\)\\s*$", "").trim();
    }

    /** A WhatsApp message arrived. read = it was already read aloud (a client with an open ticket). */
    static void onWhatsApp(Context c, Notification n, String title, boolean read) {
        try {
            if (!Modes.driving(c) || n == null) return;
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            Bundle ex = n.extras;
            if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return;
            CharSequence conv = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
            if (conv != null && conv.length() > 0) return;   // a group
            CharSequence tx = ex.getCharSequence(Notification.EXTRA_TEXT);
            String text = tx == null ? "" : tx.toString().trim();
            String who = clean(title);
            if (who.isEmpty() || text.isEmpty() || text.equals(text(c).trim()) || who.equalsIgnoreCase("WhatsApp")) return;
            String replied = sp(c).getString("drive_replied", "");
            if (replyOn(c) && !replied.contains("|" + who + "|")) {
                if (answer(c, n, text(c))) sp(c).edit().putString("drive_replied", replied + "|" + who + "|").apply();
            }
            String missed = sp(c).getString("drive_missed", "");
            if (!missed.contains("|" + who + "|")) sp(c).edit().putString("drive_missed", missed + "|" + who + "|").apply();
            if (!read) Speak.reply(c, "", who, text);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static boolean answer(Context c, Notification n, String text) {
        Notification.Action a = null;
        if (n.actions != null) for (Notification.Action x : n.actions)
            if (x.getRemoteInputs() != null && x.getRemoteInputs().length > 0) { a = x; break; }
        if (a == null) for (Notification.Action x : new Notification.WearableExtender(n).getActions())
            if (x.getRemoteInputs() != null && x.getRemoteInputs().length > 0) { a = x; break; }
        if (a == null) return false;
        try {
            Intent i = new Intent();
            Bundle b = new Bundle();
            for (RemoteInput r : a.getRemoteInputs()) b.putCharSequence(r.getResultKey(), text);
            RemoteInput.addResultsToIntent(a.getRemoteInputs(), i, b);
            a.actionIntent.send(c, 0, i);
            return true;
        } catch (Exception e) { return false; }
    }

    /** The drive ended: whom to get back to. */
    static void ended(Context c) {
        String missed = sp(c).getString("drive_missed", "");
        sp(c).edit().putString("drive_missed", "").putString("drive_replied", "").apply();
        StringBuilder b = new StringBuilder();
        for (String s : missed.split("\\|")) if (!s.trim().isEmpty()) b.append(b.length() > 0 ? ", " : "").append(s.trim());
        if (b.length() == 0) return;
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("modes", "\u05DE\u05E6\u05D1\u05D9 \u05E2\u05D1\u05D5\u05D3\u05D4 (\u05E0\u05D4\u05D9\u05D2\u05D4 / \u05DE\u05E9\u05E8\u05D3)", NotificationManager.IMPORTANCE_HIGH));
            nm.notify(889310, new Notification.Builder(c, "modes").setSmallIcon(android.R.drawable.ic_menu_call)
                    .setContentTitle("\uD83D\uDE97 \u05E1\u05D9\u05D9\u05DE\u05EA \u05DC\u05E0\u05E1\u05D5\u05E2 \u2013 \u05DC\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC:").setContentText(b.toString())
                    .setStyle(new Notification.BigTextStyle().bigText("\u05DB\u05EA\u05D1\u05D5 \u05DC\u05DA \u05D1\u05D6\u05DE\u05DF \u05D4\u05E0\u05D4\u05D9\u05D2\u05D4: " + b + (replyOn(c) ? "\n\u05DB\u05D5\u05DC\u05DD \u05E7\u05D9\u05D1\u05DC\u05D5 \u05EA\u05E9\u05D5\u05D1\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05E9\u05EA\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05D4\u05DD." : "")))
                    .setAutoCancel(true).build());
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
