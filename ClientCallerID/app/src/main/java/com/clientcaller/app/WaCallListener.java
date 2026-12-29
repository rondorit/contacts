package com.clientcaller.app;

import android.app.Notification;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads WhatsApp's call notification (WhatsApp calls don't go through the phone system)
 * and shows the client card for the caller. Keeps a short log for troubleshooting.
 */
public class WaCallListener extends NotificationListenerService {
    static final String KEY_LOG = "wa_log";
    static final String KEY_CONNECTED = "wa_connected";

    @Override
    public void onListenerConnected() {
        CallLogger.prefs(this).edit().putLong(KEY_CONNECTED, System.currentTimeMillis()).putBoolean("wa_listening", true).apply();
        Sync.ensure(this);
    }

    @Override
    public void onListenerDisconnected() {
        CallLogger.prefs(this).edit().putBoolean("wa_listening", false).putLong("wa_disconnected", System.currentTimeMillis()).apply();
        try { requestRebind(new android.content.ComponentName(this, WaCallListener.class)); } catch (Throwable ignored) { Err.log(ignored); }
        Watchdog.soon(this);   // alert if it does not come back
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            String pkg = sbn.getPackageName();
            // health check: any notification at all, and the self-test one
            CallLogger.prefs(this).edit().putLong("nl_any", System.currentTimeMillis()).putString("nl_any_pkg", pkg)
                    .putBoolean("wa_listening", true).apply();
            if (getPackageName().equals(pkg) && sbn.getNotification().extras.getBoolean("onit_selftest", false)) {
                CallLogger.prefs(this).edit().putLong("nl_self", System.currentTimeMillis()).apply();
                return;
            }
            if ("com.google.android.gm".equals(pkg) || "com.samsung.android.email.provider".equals(pkg)
                    || "com.microsoft.office.outlook".equals(pkg)) {
                Notification gn = sbn.getNotification();
                if ((gn.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
                if ("com.microsoft.office.outlook".equals(pkg) && OutlookMail.on(this)) {
                    if (QuoteApprovals.fromGmail(this, gn) == null) OutlookMail.soon(this);
                    return;
                }
                String r = QuoteApprovals.fromGmail(this, gn);
                // Not about a quote: maybe a reply to an e-mail sent from a ticket / task.
                if (r == null) r = MailReplies.fromMail(this, gn);
                if (r != null) log((pkg.endsWith(".gm") ? "Gmail" : T.t("\u05DE\u05D9\u05D9\u05DC")) + " \u2192 " + r);
                return;
            }
            if (!"com.whatsapp".equals(pkg) && !"com.whatsapp.w4b".equals(pkg)) return;
            CallLogger.prefs(this).edit().putLong("wa_seen_" + ("com.whatsapp.w4b".equals(pkg) ? "b" : "p"), System.currentTimeMillis()).apply();   // for the health check
            Notification n = sbn.getNotification();
            Bundle ex = n.extras;
            String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
            String bigTitle = str(ex.getCharSequence(Notification.EXTRA_TITLE_BIG));
            String conv = str(ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
            String text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
            String person = "";
            int callType = 0;
            if (Build.VERSION.SDK_INT >= 31) {
                android.app.Person p = ex.getParcelable(Notification.EXTRA_CALL_PERSON);
                if (p != null && p.getName() != null) person = p.getName().toString();
                callType = ex.getInt(Notification.EXTRA_CALL_TYPE, 0);
            }
            String low = (text + " " + title).toLowerCase(Locale.ROOT);
            boolean isMessage = Notification.CATEGORY_MESSAGE.equals(n.category)
                    || ex.getParcelableArray(Notification.EXTRA_MESSAGES) != null;
            boolean isCall = Notification.CATEGORY_CALL.equals(n.category) || callType > 0 || !person.isEmpty()
                    || (!isMessage && (low.contains("call") || low.contains("\u05E9\u05D9\u05D7\u05D4") || low.contains("\u05E9\u05D9\u05D7\u05EA")));
            String result;
            if (!isCall) {
                // An answer to a question we asked from a ticket / task goes there first.
                WaBot.why = "";
                if (isMessage) WaRecent.record(this, pkg, n, title);   // the chat around a location opened later in On IT
                ChatCommit.fromWhatsApp(this, n, title);   // "\u05D0\u05EA\u05E7\u05E9\u05E8 \u05D1\u05E2\u05D5\u05D3 \u05E9\u05E2\u05EA\u05D9\u05D9\u05DD" / "\u05E0\u05E7\u05D1\u05E2 \u05E4\u05D2\u05D9\u05E9\u05D4 \u05DE\u05D7\u05E8 \u05D1-11\u2026" \u2192 offer a reminder / meeting
                String q = Ask.fromWhatsApp(this, n, title);
                long t0 = System.currentTimeMillis();
                if (q == null && isMessage) WaTicketLog.onMessage(this, n, title);   // a client with an open ticket: into its notes
                if (isMessage) Drive.onWhatsApp(this, n, title, Speak.lastAt(this) >= t0);   // driving: auto answer, read aloud
                if (q == null) q = Team.fromWhatsApp(this, n, title);
                if (q == null) q = Outsource.fromWhatsApp(this, n, title);
                if (q == null) q = MeetingInvites.fromWhatsApp(this, n, title);
                if (q == null) q = WaTask.fromWhatsApp(this, n, title);
                if (q == null) q = QuoteApprovals.fromWhatsApp(this, n, title);
                if (q == null) q = Survey.fromWhatsApp(this, n, title);
                // the bot answers the client by itself (asks, opens a ticket, sends its number)
                if (q == null) q = WaBot.onMessage(this, pkg, n, title);
                result = q != null ? q : WaMessages.onNotification(this, n, title);
            } else {
                List<String> names = new ArrayList<>();
                for (String c : new String[]{person, title, bigTitle, conv}) {
                    if (!c.isEmpty() && !names.contains(c)) names.add(c);
                }
                boolean missed = "missed_call".equals(n.category) || low.contains("missed")
                        || low.contains("\u05E9\u05DC\u05D0 \u05E0\u05E2\u05E0\u05EA\u05D4") || low.contains("\u05E9\u05D4\u05D7\u05DE\u05E6\u05EA");
                if (missed) result = MissedCalls.fromWhatsApp(this, names);
                else result = names.isEmpty() ? T.t("\u05D0\u05D9\u05DF \u05E9\u05DD \u05D1\u05D4\u05EA\u05E8\u05D0\u05D4") : CallPopup.onWhatsApp(this, names);
            }
            log(("com.whatsapp.w4b".equals(pkg) ? "\uD83D\uDCBC Business | " : "\uD83D\uDCAC " + T.t("\u05E4\u05E8\u05D8\u05D9") + " | ") + T.t("\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4=") + n.category + T.t(" | \u05E1\u05D5\u05D2=") + callType + T.t(" | \u05D0\u05D3\u05DD=") + person + T.t(" | \u05DB\u05D5\u05EA\u05E8\u05EA=") + title
                    + T.t(" | \u05D8\u05E7\u05E1\u05D8=") + (text.length() > 40 ? text.substring(0, 40) : text) + "\n\u2192 " + result
                    + (WaBot.why.isEmpty() ? "" : "\n\uD83E\uDD16 " + WaBot.why));
        } catch (Exception e) {
            log(T.t("\u05E9\u05D2\u05D9\u05D0\u05D4: ") + e);
        }
    }

    private static String str(CharSequence c) {
        return c == null ? "" : c.toString().trim();
    }

    private void log(String line) {
        SharedPreferences p = CallLogger.prefs(this);
        String old = p.getString(KEY_LOG, "");
        String entry = TicketDb.fmt(System.currentTimeMillis()) + "  " + line;
        String all = entry + (old.isEmpty() ? "" : "\n\n" + old);
        String[] parts = all.split("\n\n");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(parts.length, 8); i++) {
            if (i > 0) sb.append("\n\n");
            sb.append(parts[i]);
        }
        p.edit().putString(KEY_LOG, sb.toString()).apply();
    }
}
