package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Parcelable;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import org.json.JSONObject;
import java.util.Locale;

/**
 * The WhatsApp bot on the phone: answers a client's WhatsApp message by itself (through the notification's
 * "reply"), asks what the problem is, opens a service ticket and sends its number. "\u05E1\u05D8\u05D8\u05D5\u05E1" = the client's open
 * tickets; "0" = a person (the bot is quiet in that chat for 12 hours). Works while the phone is on and online.
 */
final class WaBot {
    private WaBot() { }

    private static SharedPreferences sp(Context c) { return CallLogger.prefs(c); }

    static boolean on(Context c) { return sp(c).getBoolean("bot_on", false) && Modules.on(c, Modules.BOT); }   // \uD83E\uDDFE the bot module: closed in the plan / for this user

    /** Send clients to the business bot (WhatsApp Cloud API number) instead of opening tickets here. */
    static boolean redirect(Context c) { return sp(c).getBoolean("bot_redirect", true) && !botNumber(c).isEmpty(); }

    static String botNumber(Context c) { return sp(c).getString("bot_number", "0533742727").trim(); }

    static String botIntl(Context c) {
        String d = botNumber(c).replaceAll("\\D", "");
        return d.startsWith("0") ? "972" + d.substring(1) : d;
    }

    private static String owner(Context c) {
        String n = sp(c).getString("bot_owner", "").trim();
        // a whole sentence was typed ("\u05DB\u05D0\u05DF \u05D4\u05E2\u05D5\u05D6\u05E8 \u05E9\u05DC \u05E8\u05D5\u05DF, \u05D0\u05E9\u05D9\u05D1 \u05D1\u05DE\u05D4\u05E8\u05D4"): keep only the name
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:\u05D4\u05E2\u05D5\u05D6\u05E8|\u05D4\u05E2\u05D5\u05D6\u05E8\u05EA|\u05D4\u05D1\u05D5\u05D8)\\s+\u05E9\u05DC\\s+([^\\s,.!?]+)").matcher(n);
        if (m.find()) n = m.group(1);
        else if (n.split("[\\s,]+").length > 3) n = n.split("[\\s,]+")[0];
        if (n.isEmpty()) n = Sync.myName();
        return n == null || n.isEmpty() ? T.t("\u05D4\u05D8\u05DB\u05E0\u05D0\u05D9") : n;
    }

    private static final long ASK_FOR = 2 * 3600_000L, ADD_FOR = 30 * 60_000L, GREET_GAP = 12 * 3600_000L, PAUSE = 12 * 3600_000L;

    /** null = not for the bot (the usual "open a ticket?" offer follows). */
    /** Why the bot let the last message pass (shown in the WhatsApp log). */
    static String why = "";

    static String onMessage(Context c, String pkg, Notification n, String title) {
        why = "";
        if (!on(c)) { why = "\u05D4\u05D1\u05D5\u05D8 \u05DB\u05D1\u05D5\u05D9"; return null; }
        if (!"both".equals(sp(c).getString("bot_app", "w4b")) && !"com.whatsapp.w4b".equals(pkg)) { why = "\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E4\u05E8\u05D8\u05D9 \u2013 \u05D4\u05D1\u05D5\u05D8 \u05DE\u05D5\u05D2\u05D3\u05E8 \u05DC-Business \u05D1\u05DC\u05D1\u05D3"; return null; }
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        Bundle ex = n.extras;
        if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) { why = "\u05E7\u05D1\u05D5\u05E6\u05D4"; return null; }
        String sender = title == null ? "" : title.trim();
        String text = ex.getCharSequence(Notification.EXTRA_TEXT) == null ? "" : ex.getCharSequence(Notification.EXTRA_TEXT).toString();
        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            // the last line is my own (the bot's reply shown in the conversation): not a client message
            if (last.getCharSequence("sender") == null && last.getParcelable("sender_person") == null) return T.t("\u05D1\u05D5\u05D8: \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E9\u05DC\u05D9");
            if (last.getCharSequence("text") != null) text = last.getCharSequence("text").toString();
            if (last.getCharSequence("sender") != null && last.getCharSequence("sender").length() > 0) sender = last.getCharSequence("sender").toString();
        }
        text = text.trim();
        if (sender.isEmpty() || text.isEmpty() || replyAction(n) == null) { why = "\u05D0\u05D9\u05DF \u05DB\u05E4\u05EA\u05D5\u05E8 \"\u05D4\u05E9\u05D1\" \u05D1\u05D4\u05EA\u05E8\u05D0\u05D4"; return null; }
        if (sp(c).getString("bot_mine", "").contains("\u0001" + text.hashCode() + "\u0001")) return T.t("\u05D1\u05D5\u05D8: \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E9\u05DC\u05D9");

        // who: a client from the list (or anyone, by the setting)
        ClientStore s = Data.get(c);
        int row = CallPopup.findClientRow(c, sender);
        String name = row >= 0 ? s.name(row) : sender, phone = row >= 0 ? s.firstPhone(row) : "";
        if (row < 0) {
            if (!"all".equals(sp(c).getString("bot_who", "clients"))) { why = "\u05DC\u05D0 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA (\u05D4\u05D2\u05D3\u05E8\u05D4: \u05E8\u05E7 \u05DC\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA)"; return null; }
            if (sender.replaceAll("[^0-9]", "").length() >= 8) phone = sender;
            else try { java.util.List<String> ns = PhoneContacts.numbersForName(c, sender); if (!ns.isEmpty()) phone = ns.get(0); } catch (Exception ignored) { Err.log(ignored); }
        }
        // \uD83D\uDEAB the exclusion list (family, a supplier\u2026): the bot does not answer them
        java.util.List<String> phones = new java.util.ArrayList<>();
        phones.add(phone);
        phones.add(sender);
        BotSkip.Item skip = BotSkip.check(c, phones, sender);
        if (skip != null) { why = "\u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05D4\u05D7\u05E8\u05D2\u05D4 \u2013 \u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4"; return null; }
        String key = "bot_" + Integer.toHexString(sender.toLowerCase(Locale.ROOT).hashCode());
        long now = System.currentTimeMillis();
        if (sp(c).getLong(key + "_pause", 0) > now) { why = "\u05D4\u05E9\u05D9\u05D7\u05D4 \u05D4\u05D5\u05E2\u05D1\u05E8\u05D4 \u05D0\u05DC\u05D9\u05DA (0) \u2013 \u05D4\u05D1\u05D5\u05D8 \u05E9\u05D5\u05EA\u05E7 12 \u05E9\u05E2\u05D5\u05EA"; return null; }
        // WhatsApp posts the same message again when the notification is updated
        if (text.equals(sp(c).getString(key + "_last", "")) && now - sp(c).getLong(key + "_lastAt", 0) < 10 * 60_000L) return T.t("\u05D1\u05D5\u05D8: \u05DB\u05D1\u05E8 \u05D8\u05D5\u05E4\u05DC");
        sp(c).edit().putString(key + "_last", text).putLong(key + "_lastAt", now).apply();

        String first = firstName(sender, name);
        String low = text.toLowerCase(Locale.ROOT).trim();
        // commands
        if (low.matches("^(0|\u05E0\u05E6\u05D9\u05D2|\u05D0\u05D3\u05DD|\u05D1\u05DF \u05D0\u05D3\u05DD|human|agent|\u05E8\u05D5\u05DF)[.!]?$")) {
            sp(c).edit().putLong(key + "_pause", now + PAUSE).remove(key + "_step").apply();
            reply(c, n, "\uD83D\uDC4D " + T.t("\u05D1\u05E1\u05D3\u05E8, \u05D4\u05E2\u05D1\u05E8\u05EA\u05D9 \u05DC") + owner(c) + T.t(" \u2013 \u05D9\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05DA \u05D1\u05D4\u05E7\u05D3\u05DD."));
            notifyMe(c, "\uD83D\uDE4B " + name + " " + T.t("\u05D1\u05D9\u05E7\u05E9 \u05DC\u05D3\u05D1\u05E8 \u05D0\u05D9\u05EA\u05DA (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"), text, 0, row, name, phone);
            return T.t("\u05D1\u05D5\u05D8: \u05D4\u05D5\u05E2\u05D1\u05E8 \u05DC\u05D0\u05D3\u05DD \u2013 ") + name;
        }
        String step0 = sp(c).getString(key + "_step", "");
        boolean request = WaMessages.isFault(text) || text.split("\\s+").length >= 5 || isMedia(low) || isRequest(low)
                || ("ask".equals(step0) && now - sp(c).getLong(key + "_at", 0) < ASK_FOR);
        // "redirect": a greeting gets the link to the business bot's WhatsApp (once in 12 hours); a real request still opens a ticket here
        if (redirect(c) && !request && !"done".equals(step0)) {
            if (now - sp(c).getLong(key + "_greet", 0) < GREET_GAP) { why = "\u05D1\u05E8\u05DB\u05D4 \u2013 \u05DB\u05D1\u05E8 \u05E0\u05E9\u05DC\u05D7\u05D4 \u05D1-12 \u05D4\u05E9\u05E2\u05D5\u05EA \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA"; return null; }
            sp(c).edit().putLong(key + "_greet", now).putString(key + "_step", "ask").putLong(key + "_at", now).apply();
            reply(c, n, T.t("\u05E9\u05DC\u05D5\u05DD ") + first + "! \uD83E\uDD16 " + T.t("\u05DB\u05D0\u05DF \u05D4\u05E2\u05D5\u05D6\u05E8 \u05E9\u05DC ") + owner(c) + ".\n"
                    + T.t("\u05DC\u05E4\u05EA\u05D9\u05D7\u05EA \u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA, \u05DE\u05E6\u05D1 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D5\u05DE\u05E2\u05E0\u05D4 \u05DE\u05D4\u05D9\u05E8 \u2013 \u05DB\u05EA\u05D1\u05D5 \u05DC\u05E0\u05D5 \u05D1\u05DE\u05E1\u05E4\u05E8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA (\u05D0\u05E4\u05E9\u05E8 \u05D2\u05DD \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA \u05D0\u05D5 \u05EA\u05DE\u05D5\u05E0\u05D4):") + "\n"
                    + "https://wa.me/" + botIntl(c) + "?text=" + android.net.Uri.encode(T.t("\u05E9\u05DC\u05D5\u05DD")) + "\n"
                    + T.t("\u05DC\u05E9\u05D9\u05D7\u05D4 \u05E2\u05DD ") + owner(c) + T.t(" \u2013 \u05DB\u05EA\u05D1\u05D5 \u05DB\u05D0\u05DF 0."));
            return T.t("\u05D1\u05D5\u05D8: \u05D4\u05E4\u05E0\u05D9\u05D4 \u05DC\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u2013 ") + name;
        }
        if (low.matches("^(\u05E1\u05D8\u05D8\u05D5\u05E1|status|\u05DE\u05D4 \u05D4\u05DE\u05E6\u05D1|\u05DE\u05D4 \u05E7\u05D5\u05E8\u05D4 \u05E2\u05DD \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4)[?.!]*$")) {
            reply(c, n, status(c, name, phone));
            return T.t("\u05D1\u05D5\u05D8: \u05E1\u05D8\u05D8\u05D5\u05E1 \u2013 ") + name;
        }
        String step = sp(c).getString(key + "_step", "");
        long stepAt = sp(c).getLong(key + "_at", 0);
        // right after a ticket: more messages are added to it
        if ("done".equals(step) && now - stepAt < ADD_FOR) {
            long tid = sp(c).getLong(key + "_tid", 0);
            if (tid > 0 && TicketDb.get(c).load(tid) != null) {
                TicketDb.get(c).addNote(tid, "\uD83D\uDCAC " + name + T.t(" (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4): ") + text);
                TicketAlert.update(c, tid, "\uD83D\uDCAC " + name + " " + T.t("\u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), text);
                if (!sp(c).getBoolean(key + "_added", false)) {
                    reply(c, n, "\uD83D\uDC4D " + T.t("\u05D4\u05D5\u05E1\u05E4\u05EA\u05D9 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 #") + tid + ".");
                    sp(c).edit().putBoolean(key + "_added", true).apply();
                }
                return T.t("\u05D1\u05D5\u05D8: \u05E0\u05D5\u05E1\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 #") + tid;
            }
        }
        if (request) {
            long tid = open(c, name, phone, text, row);
            sp(c).edit().putString(key + "_step", "done").putLong(key + "_at", now).putLong(key + "_tid", tid).putBoolean(key + "_added", false).apply();
            String link = null;
            try { link = Sync.on() ? Sync.portalLink(tid) : null; } catch (Exception ignored) { Err.log(ignored); }
            reply(c, n, "\u2705 " + T.t("\u05E0\u05E4\u05EA\u05D7\u05D4 \u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA #") + tid + ".\n" + owner(c) + T.t(" \u05D9\u05D7\u05D6\u05D5\u05E8 \u05D0\u05DC\u05D9\u05DA \u05D1\u05D4\u05E7\u05D3\u05DD.")
                    + (link == null ? "" : "\n" + T.t("\u05DE\u05E2\u05E7\u05D1 \u05D0\u05D7\u05E8\u05D9 \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4: ") + link)
                    + "\n" + T.t("\u05E8\u05D5\u05E6\u05D4 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05E4\u05E8\u05D8\u05D9\u05DD \u05D0\u05D5 \u05EA\u05DE\u05D5\u05E0\u05D4? \u05E4\u05E9\u05D5\u05D8 \u05E9\u05DC\u05D7 \u05DB\u05D0\u05DF.")
                    + (redirect(c) ? "\n" + T.t("\u05D1\u05E4\u05E2\u05DD \u05D4\u05D1\u05D0\u05D4 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E4\u05E0\u05D5\u05EA \u05D9\u05E9\u05E8 \u05DC\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA: ") + "https://wa.me/" + botIntl(c) : ""));
            return T.t("\u05D1\u05D5\u05D8: \u05E0\u05E4\u05EA\u05D7\u05D4 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + tid + " \u2013 " + name;
        }
        // a short first message ("\u05D4\u05D9\u05D9", "\u05E9\u05DC\u05D5\u05DD"): greet once and ask what happened
        if (now - sp(c).getLong(key + "_greet", 0) < GREET_GAP) return null;
        sp(c).edit().putString(key + "_step", "ask").putLong(key + "_at", now).putLong(key + "_greet", now).apply();
        reply(c, n, T.t("\u05E9\u05DC\u05D5\u05DD ") + first + "! \uD83E\uDD16 " + T.t("\u05DB\u05D0\u05DF \u05D4\u05E2\u05D5\u05D6\u05E8 \u05E9\u05DC ") + owner(c) + ".\n"
                + T.t("\u05DB\u05D3\u05D9 \u05DC\u05E4\u05EA\u05D5\u05D7 \u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA \u2013 \u05DB\u05EA\u05D5\u05D1 \u05D1\u05E7\u05E6\u05E8\u05D4 \u05DE\u05D4 \u05D4\u05D1\u05E2\u05D9\u05D4 (\u05D0\u05E4\u05E9\u05E8 \u05D2\u05DD \u05EA\u05DE\u05D5\u05E0\u05D4).") + "\n"
                + T.t("\u05DC\u05E1\u05D8\u05D8\u05D5\u05E1 \u05E9\u05DC \u05E7\u05E8\u05D9\u05D0\u05D4 \u2013 \u05DB\u05EA\u05D5\u05D1 \"\u05E1\u05D8\u05D8\u05D5\u05E1\". \u05DC\u05D3\u05D1\u05E8 \u05E2\u05DD ") + owner(c) + T.t(" \u2013 \u05DB\u05EA\u05D5\u05D1 0."));
        return T.t("\u05D1\u05D5\u05D8: \u05D1\u05E8\u05DB\u05D4 \u05D5\u05E9\u05D0\u05DC\u05D4 \u2013 ") + name;
    }

    /** The first name to greet: the WhatsApp name when it is a name, else the list's; skips titles ("\u05DE\u05E0\u05D4\u05DC\u05EA", "\u05DE\u05E9\u05E8\u05D3"\u2026). */
    private static String firstName(String sender, String listName) {
        String src = sender.replaceAll("[^0-9]", "").length() >= 7 || sender.trim().isEmpty() ? listName : sender;
        for (String w : src.trim().split("[\\s,.\\-\u2013]+")) {
            if (w.isEmpty() || w.matches("(?i)(\u05DE\u05E0\u05D4\u05DC|\u05DE\u05E0\u05D4\u05DC\u05EA|\u05DE\u05E9\u05E8\u05D3|\u05D7\u05D1\u05E8\u05EA|\u05D7\u05D1\u05E8\u05D4|\u05DE\u05E8|\u05D2\u05D1'|\u05D2\u05D1\u05F3|\u05D3\"\u05E8|\u05D3\u05F4\u05E8|\u05E2\u05D5\"\u05D3|\u05E2\u05D5\u05F4\u05D3|\u05E8\u05D5\"\u05D7|\u05E8\u05D5\u05F4\u05D7|\u05D4\u05E0\u05D4\u05DC\u05EA|\u05DE\u05D6\u05DB\u05D9\u05E8\u05D5\u05EA|\u05DE\u05D6\u05DB\u05D9\u05E8\u05D4|\u05DE\u05D7\u05DC\u05E7\u05EA|\u05E6\u05D5\u05D5\u05EA|\u05E7\u05D9\u05D1\u05D5\u05E5|\u05DE\u05D5\u05E9\u05D1)")) continue;
            return w;
        }
        return src.trim().isEmpty() ? T.t("\u05E9\u05DC\u05D5\u05DD") : src.trim().split("\\s+")[0];
    }

    /** "\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05E1\u05D8\u05E8\u05D9\u05DE\u05E8", "\u05E8\u05D5\u05E6\u05D4 \u05DE\u05E0\u05D5\u05D9 \u05D7\u05D3\u05E9": a request even when short (not just a greeting). */
    private static boolean isRequest(String low) {
        if (low.split("\\s+").length < 2) return false;
        return low.matches(".*(\u05D0\u05E4\u05E9\u05E8|\u05E8\u05D5\u05E6\u05D4|\u05E6\u05E8\u05D9\u05DA|\u05E6\u05E8\u05D9\u05DB\u05D4|\u05D1\u05D1\u05E7\u05E9\u05D4|\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3|\u05DC\u05D4\u05D7\u05DC\u05D9\u05E3|\u05DC\u05D1\u05D8\u05DC|\u05DC\u05E9\u05E0\u05D5\u05EA|\u05DC\u05D7\u05D1\u05E8|\u05DC\u05D4\u05EA\u05E7\u05D9\u05DF|\u05DC\u05D4\u05E2\u05D1\u05D9\u05E8|\u05DE\u05E0\u05D5\u05D9|\u05E1\u05D8\u05E8\u05D9\u05DE\u05E8|\u05DE\u05DE\u05D9\u05E8|\u05E8\u05D0\u05D5\u05D8\u05E8|\u05E0\u05EA\u05D1|\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8|\u05D8\u05DC\u05D5\u05D5\u05D9\u05D6\u05D9\u05D4|\u05D8\u05DC\u05D5\u05D9\u05D6\u05D9\u05D4|\u05E2\u05E8\u05D5\u05E5|\u05E2\u05E8\u05D5\u05E6\u05D9\u05DD|\u05DE\u05E1\u05DC\u05D5\u05DC|\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05EA|\u05DC\u05D0 \u05E2\u05D5\u05D1\u05D3|\u05DC\u05D0 \u05E2\u05D5\u05D1\u05D3\u05EA|\u05EA\u05E7\u05D5\u05DC|\u05E0\u05E4\u05DC|\u05D0\u05D9\u05DF \u05E7\u05DC\u05D9\u05D8\u05D4|\u05D0\u05D9\u05DF \u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8|\u05DE\u05E6\u05DC\u05DE\u05D4|\u05DE\u05D7\u05E9\u05D1|\u05DE\u05D3\u05E4\u05E1\u05EA|\u05D8\u05DC\u05E4\u05D5\u05DF).*");
    }

    private static boolean isMedia(String low) {
        return low.contains("\uD83D\uDCF7") || low.contains("photo") || low.contains("\u05EA\u05DE\u05D5\u05E0\u05D4") || low.contains("\uD83C\uDFA5") || low.contains("video")
                || low.contains("\uD83D\uDCC4") || low.contains("document") || low.contains("\uD83C\uDFA4") || low.contains("voice") || low.contains("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA");
    }

    /** A new ticket from the bot (category / urgency guessed from the text); I get a notification. */
    private static long open(Context c, String name, String phone, String text, int row) {
        TicketDb.Ticket t = new TicketDb.Ticket();
        t.clientName = name;
        t.clientPhone = phone == null ? "" : phone;
        String one = text.replace('\n', ' ').trim();
        t.title = one.length() > 60 ? one.substring(0, 60) + "\u2026" : one;
        t.description = "\uD83E\uDD16 " + T.t("\u05E0\u05E4\u05EA\u05D7\u05D4 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E2\u05DC \u05D9\u05D3\u05D9 \u05D4\u05D1\u05D5\u05D8:") + "\n" + text;
        try {
            Classify.Guess g = Classify.guess(c, text);
            if (g.category != null) t.category = g.category;
            if (g.priority != null) t.priority = g.priority;
            if (g.provider != null) t.provider = g.provider;
        } catch (Exception ignored) { Err.log(ignored); }
        long id = TicketDb.get(c).save(t);
        TplSuggest.check(c, id, true, null);
        notifyMe(c, "\uD83E\uDD16 " + T.t("\u05D4\u05D1\u05D5\u05D8 \u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + id + " \u2013 " + name, text, id, row, name, phone);
        return id;
    }

    private static String status(Context c, String name, String phone) {
        StringBuilder b = new StringBuilder();
        int k = 0;
        for (TicketDb.Ticket t : TicketDb.get(c).all()) {
            if (!t.isOpen()) continue;
            boolean mine = t.clientName.trim().equalsIgnoreCase(name.trim())
                    || (!phone.isEmpty() && t.clientPhone.replaceAll("\\D", "").endsWith(last9(phone)));
            if (!mine) continue;
            b.append("\n#").append(t.id).append(" ").append(t.title).append(" \u2013 ").append(statusName(t.status));
            if (++k >= 5) break;
        }
        return k == 0 ? T.t("\u05D0\u05D9\u05DF \u05DC\u05DA \u05DB\u05E8\u05D2\u05E2 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA. \u05DB\u05D3\u05D9 \u05DC\u05E4\u05EA\u05D5\u05D7 \u2013 \u05DB\u05EA\u05D5\u05D1 \u05DE\u05D4 \u05D4\u05D1\u05E2\u05D9\u05D4.") : "\uD83D\uDCCB " + T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D4\u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u05E9\u05DC\u05DA:") + b;
    }

    private static String last9(String p) { String d = p.replaceAll("\\D", ""); return d.length() > 9 ? d.substring(d.length() - 9) : d; }

    private static String statusName(String s) {
        switch (s) {
            case "In progress": return T.t("\u05D1\u05D8\u05D9\u05E4\u05D5\u05DC");
            case "Waiting for client": return T.t("\u05DE\u05DE\u05EA\u05D9\u05E0\u05D4 \u05DC\u05EA\u05E9\u05D5\u05D1\u05D4 \u05E9\u05DC\u05DA");
            case "Waiting for outsourcing": return T.t("\u05DE\u05DE\u05EA\u05D9\u05E0\u05D4 \u05DC\u05E1\u05E4\u05E7");
            default: return T.t("\u05D4\u05EA\u05E7\u05D1\u05DC\u05D4");
        }
    }

    // ------------------------------------------------------------------ the reply through WhatsApp's own notification

    private static Notification.Action replyAction(Notification n) {
        if (n.actions != null) for (Notification.Action a : n.actions)
            if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) return a;
        for (Notification.Action a : new Notification.WearableExtender(n).getActions())
            if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) return a;
        return null;
    }

    private static void reply(Context c, Notification n, String text) {
        Notification.Action a = replyAction(n);
        if (a == null) return;
        try {
            Intent i = new Intent();
            Bundle b = new Bundle();
            for (RemoteInput r : a.getRemoteInputs()) b.putCharSequence(r.getResultKey(), text);
            RemoteInput.addResultsToIntent(a.getRemoteInputs(), i, b);
            a.actionIntent.send(c, 0, i);
            String mine = sp(c).getString("bot_mine", "");
            if (mine.length() > 2000) mine = mine.substring(mine.length() - 1000);
            sp(c).edit().putString("bot_mine", mine + "\u0001" + text.trim().hashCode() + "\u0001").apply();
            sp(c).edit().putInt("bot_sent", sp(c).getInt("bot_sent", 0) + 1).apply();
        } catch (Exception e) {
            sp(c).edit().putString("bot_err", String.valueOf(e.getMessage())).apply();
        }
    }

    private static void notifyMe(Context c, String head, String text, long tid, int row, String name, String phone) {
        if (tid > 0) { TicketAlert.update(c, tid, head, text); return; }   // a ticket: the pop-up of ticket updates
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("wa_bot", T.t("\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = tid > 0 ? new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, tid)
                : row >= 0 ? new Intent(c, DetailActivity.class).putExtra(DetailActivity.EXTRA_ROW, row)
                : new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_NAME, name).putExtra(TicketActivity.EXTRA_PHONE, phone).putExtra(TicketActivity.EXTRA_DESC, text);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int nid = 830000 + Math.abs((name + tid).hashCode() % 10000);
        nm.notify(nid, new Notification.Builder(c, "wa_bot").setSmallIcon(android.R.drawable.ic_menu_send)
                .setContentTitle(head).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(c, nid, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).build());
    }

    // ------------------------------------------------------------------ settings

    private static boolean listening(Context c) {
        String l = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return l != null && l.contains(c.getPackageName());
    }

    static String summary(Context c) {
        return on(c) ? "\u2713 " + T.t("\u05E4\u05E2\u05D9\u05DC") + " \u00B7 " + sp(c).getInt("bot_sent", 0) + T.t(" \u05EA\u05E9\u05D5\u05D1\u05D5\u05EA") : T.t("\u05DB\u05D1\u05D5\u05D9");
    }

    static void settings(final Activity a, final Runnable changed) {
        int p = Ui.dp(a, 18);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p / 2, p, 0);
        TextView info = Ui.text(a, T.t("\u05D4\u05D1\u05D5\u05D8 \u05E2\u05D5\u05E0\u05D4 \u05DC\u05D1\u05D3 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05E9\u05DB\u05D5\u05EA\u05D1 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4: \u05E9\u05D5\u05D0\u05DC \u05DE\u05D4 \u05D4\u05D1\u05E2\u05D9\u05D4, \u05E4\u05D5\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA \u05D5\u05E9\u05D5\u05DC\u05D7 \u05D0\u05EA \u05D4\u05DE\u05E1\u05E4\u05E8 \u05E9\u05DC\u05D4. \"\u05E1\u05D8\u05D8\u05D5\u05E1\" \u2013 \u05D4\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D4\u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7; \"0\" \u2013 \u05DE\u05E2\u05D1\u05D9\u05E8 \u05D0\u05DC\u05D9\u05DA (\u05D4\u05D1\u05D5\u05D8 \u05E9\u05D5\u05EA\u05E7 \u05D1\u05E9\u05D9\u05D7\u05D4 \u05D4\u05D6\u05D5 12 \u05E9\u05E2\u05D5\u05EA). \u05E2\u05D5\u05D1\u05D3 \u05DB\u05E9\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05D3\u05DC\u05D5\u05E7 \u05D5\u05DE\u05D7\u05D5\u05D1\u05E8, \u05D5\u05D3\u05D5\u05E8\u05E9 \"\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4\" (\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA)."), 13, Ui.MUTED, false);
        box.addView(info);
        final CheckBox onBox = new CheckBox(a);
        onBox.setText(T.t("\u05D4\u05D1\u05D5\u05D8 \u05E4\u05E2\u05D9\u05DC"));
        onBox.setChecked(on(a));
        box.addView(onBox);
        box.addView(Ui.text(a, T.t("\u05DE\u05D4 \u05D4\u05D1\u05D5\u05D8 \u05E2\u05D5\u05E9\u05D4"), 13, Ui.MUTED, true));
        final RadioGroup mode = new RadioGroup(a);
        RadioButton m1 = new RadioButton(a); m1.setText(T.t("\u05DE\u05E4\u05E0\u05D4 \u05DC\u05D1\u05D5\u05D8 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05DE\u05E1\u05E4\u05E8 \u05E0\u05E4\u05E8\u05D3)")); m1.setId(5);
        RadioButton m2 = new RadioButton(a); m2.setText(T.t("\u05E4\u05D5\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05E2\u05E6\u05DE\u05D5, \u05DB\u05D0\u05DF")); m2.setId(6);
        mode.addView(m1); mode.addView(m2);
        mode.check(sp(a).getBoolean("bot_redirect", true) ? 5 : 6);
        box.addView(mode);
        box.addView(Ui.text(a, T.t("\u05DE\u05E1\u05E4\u05E8 \u05D4\u05D1\u05D5\u05D8 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), 13, Ui.MUTED, true));
        final EditText num = new EditText(a);
        num.setSingleLine(true);
        num.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        num.setText(botNumber(a));
        box.addView(num);
        box.addView(Ui.text(a, T.t("\u05DE\u05D0\u05D9\u05D6\u05D4 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05E2\u05E0\u05D5\u05EA"), 13, Ui.MUTED, true));
        final RadioGroup app = new RadioGroup(a);
        RadioButton b1 = new RadioButton(a); b1.setText(T.t("WhatsApp Business \u05D1\u05DC\u05D1\u05D3")); b1.setId(1);
        RadioButton b2 = new RadioButton(a); b2.setText(T.t("Business \u05D5\u05D2\u05DD \u05D4\u05E4\u05E8\u05D8\u05D9")); b2.setId(2);
        app.addView(b1); app.addView(b2);
        app.check("both".equals(sp(a).getString("bot_app", "w4b")) ? 2 : 1);
        box.addView(app);
        box.addView(Ui.text(a, T.t("\u05DC\u05DE\u05D9 \u05DC\u05E2\u05E0\u05D5\u05EA"), 13, Ui.MUTED, true));
        final RadioGroup who = new RadioGroup(a);
        RadioButton w1 = new RadioButton(a); w1.setText(T.t("\u05E8\u05E7 \u05DC\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4")); w1.setId(3);
        RadioButton w2 = new RadioButton(a); w2.setText(T.t("\u05DC\u05DB\u05DC \u05DE\u05D9 \u05E9\u05DB\u05D5\u05EA\u05D1 (\u05DC\u05D0 \u05D1\u05E7\u05D1\u05D5\u05E6\u05D5\u05EA)")); w2.setId(4);
        who.addView(w1); who.addView(w2);
        who.check("all".equals(sp(a).getString("bot_who", "clients")) ? 4 : 3);
        box.addView(who);
        box.addView(Ui.text(a, T.t("\u05D4\u05E9\u05DD \u05E9\u05DC\u05DA \u05D1\u05DC\u05D1\u05D3, \u05DC\u05DE\u05E9\u05DC: \u05E8\u05D5\u05DF (\u05D4\u05D1\u05D5\u05D8 \u05D0\u05D5\u05DE\u05E8 \"\u05DB\u05D0\u05DF \u05D4\u05E2\u05D5\u05D6\u05E8 \u05E9\u05DC \u05E8\u05D5\u05DF\")"), 13, Ui.MUTED, true));
        final EditText ow = new EditText(a);
        ow.setSingleLine(true);
        ow.setText(sp(a).getString("bot_owner", ""));
        ow.setHint(owner(a));
        box.addView(ow);
        TextView skipBtn = Ui.text(a, "\uD83D\uDEAB " + T.t("\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05D7\u05E8\u05D2\u05D4 \u2013 \u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05D9\u05E2\u05E0\u05D4 \u05DC\u2026 (") + BotSkip.list(a).size() + ")", 14, Theme.MINT, true);
        skipBtn.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 4));
        skipBtn.setOnClickListener(v -> BotSkip.manage(a));
        box.addView(skipBtn);
        String err = sp(a).getString("bot_err", "");
        if (!err.isEmpty()) box.addView(Ui.text(a, "\u26A0\uFE0F " + err, 12, Theme.WARNING, false));
        // \uD83E\uDDEA why it did (not) answer: the last messages that reached WhatsApp Business
        box.addView(Ui.text(a, "\n\uD83E\uDDEA " + T.t("\u05D1\u05D3\u05D9\u05E7\u05D4 \u2013 \u05DE\u05D4 \u05E7\u05E8\u05D4 \u05D1\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA \u05DC-Business"), 14, Theme.MINT, true));
        box.addView(Ui.text(a, (listening(a) ? "\u2705 " + T.t("\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA: \u05E4\u05E2\u05D9\u05DC\u05D4") : "\u26D4 " + T.t("\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05DB\u05D1\u05D5\u05D9\u05D4 \u2013 \u05D4\u05D1\u05D5\u05D8 \u05DC\u05D0 \u05E8\u05D5\u05D0\u05D4 \u05D4\u05D5\u05D3\u05E2\u05D5\u05EA (\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u2190 \u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u2190 On IT)"))
                + "\n" + (on(a) ? "\u2705 " + T.t("\u05D4\u05D1\u05D5\u05D8 \u05E4\u05E2\u05D9\u05DC") : "\u26D4 " + T.t("\u05D4\u05D1\u05D5\u05D8 \u05DB\u05D1\u05D5\u05D9")), 13, Ui.MUTED, false));
        StringBuilder lastB = new StringBuilder();
        int shown = 0;
        for (String e : CallLogger.prefs(a).getString(WaCallListener.KEY_LOG, "").split("\n\n")) {
            if (!e.contains("\uD83D\uDCBC") || shown >= 4) continue;
            String t = e.replaceAll("\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4=\\S* \\| \u05E1\u05D5\u05D2=\\S* \\| \u05D0\u05D3\u05DD=[^|]*\\| ", "");
            lastB.append(lastB.length() > 0 ? "\n\n" : "").append(t);
            shown++;
        }
        TextView diag = Ui.text(a, lastB.length() == 0 ? T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D2\u05D9\u05E2\u05D4 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC-WhatsApp Business \u05DE\u05D0\u05D6 \u05D4\u05D4\u05EA\u05E7\u05E0\u05D4 \u2013 \u05D0\u05DD \u05E9\u05DC\u05D7\u05EA \u05D5\u05DC\u05D0 \u05DE\u05D5\u05E4\u05D9\u05E2 \u05DB\u05D0\u05DF: \u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05DB\u05D1\u05D5\u05D9\u05D4, \u05D0\u05D5 \u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05E9\u05DC WhatsApp Business \u05DE\u05D5\u05E9\u05EA\u05E7\u05D5\u05EA.")
                : lastB.toString(), 12, Ui.MUTED, false);
        diag.setTextIsSelectable(true);
        box.addView(diag);
        box.addView(Ui.text(a, T.t("\u05DC\u05D1\u05D3\u05D9\u05E7\u05D4 \u05DE\u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D4\u05E4\u05E8\u05D8\u05D9 \u05E9\u05DC\u05DA: (1) \"\u05DC\u05DE\u05D9 \u05DC\u05E2\u05E0\u05D5\u05EA\" \u2190 \u05DC\u05DB\u05DC \u05DE\u05D9 \u05E9\u05DB\u05D5\u05EA\u05D1 (\u05D4\u05DE\u05E1\u05E4\u05E8 \u05D4\u05E4\u05E8\u05D8\u05D9 \u05E9\u05DC\u05DA \u05DC\u05D0 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA); (2) \u05D1\u05E8\u05DB\u05D4 (\"\u05E9\u05DC\u05D5\u05DD\") \u05E0\u05E2\u05E0\u05D9\u05EA \u05E4\u05E2\u05DD \u05D1-12 \u05E9\u05E2\u05D5\u05EA \u05DC\u05DB\u05DC \u05E9\u05D5\u05DC\u05D7 \u2013 \u05DC\u05D1\u05D3\u05D9\u05E7\u05D4 \u05D7\u05D5\u05D6\u05E8\u05EA \u05DC\u05D7\u05E5 \"\uD83D\uDD04 \u05D0\u05E4\u05E1 \u05E9\u05D9\u05D7\u05D5\u05EA\"; (3) \u05EA\u05D9\u05D0\u05D5\u05E8 \u05EA\u05E7\u05DC\u05D4 (5 \u05DE\u05D9\u05DC\u05D9\u05DD \u05D5\u05DE\u05E2\u05DC\u05D4) \u05D0\u05D5 \"\u05E1\u05D8\u05D8\u05D5\u05E1\" \u05E0\u05E2\u05E0\u05D9\u05DD \u05EA\u05DE\u05D9\u05D3; (4) \u05D0\u05D7\u05E8\u05D9 \"0\" \u05D4\u05D1\u05D5\u05D8 \u05E9\u05D5\u05EA\u05E7 12 \u05E9\u05E2\u05D5\u05EA; (5) \u05D4\u05D4\u05EA\u05E8\u05D0\u05D4 \u05E9\u05DC WhatsApp Business \u05E6\u05E8\u05D9\u05DB\u05D4 \u05DC\u05D4\u05D5\u05E4\u05D9\u05E2 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF (\u05DC\u05D0 \u05DE\u05D5\u05E9\u05EA\u05E7\u05EA, \u05D5\u05DC\u05D0 \u05DB\u05E9\u05D4\u05E6'\u05D0\u05D8 \u05E4\u05EA\u05D5\u05D7 \u05E2\u05DC \u05D4\u05DE\u05E1\u05DA)."), 12, Ui.MUTED, false));
        TextView reset = Ui.text(a, "\uD83D\uDD04 " + T.t("\u05D0\u05E4\u05E1 \u05E9\u05D9\u05D7\u05D5\u05EA (\u05DC\u05D1\u05D3\u05D9\u05E7\u05D4)"), 14, Theme.MINT, true);
        reset.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        reset.setOnClickListener(v -> {
            SharedPreferences.Editor e = sp(a).edit();
            for (String k : sp(a).getAll().keySet())
                if (k.startsWith("bot_") && k.matches("bot_[0-9a-f]+_(greet|step|at|last|lastAt|pause|tid|added)")) e.remove(k);
            e.apply();
            android.widget.Toast.makeText(a, T.t("\uD83D\uDD04 \u05D0\u05D5\u05E4\u05E1 \u2013 \u05D4\u05D1\u05D5\u05D8 \u05D9\u05E2\u05E0\u05D4 \u05DC\u05DB\u05DC \u05E9\u05D5\u05DC\u05D7 \u05DB\u05D0\u05D9\u05DC\u05D5 \u05D6\u05D5 \u05D4\u05E4\u05E2\u05DD \u05D4\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4"), android.widget.Toast.LENGTH_LONG).show();
        });
        box.addView(reset);
        TextView hc = Ui.text(a, "\uD83E\uDE7A " + T.t("\u05DE\u05E6\u05D1 \u05DB\u05DC \u05D4\u05D1\u05D5\u05D8\u05D9\u05DD \u2013 \u05D1\u05D3\u05D9\u05E7\u05D4 \u05DE\u05E8\u05D5\u05DB\u05D6\u05EA"), 14, Theme.MINT, true);
        hc.setPadding(0, 0, 0, Ui.dp(a, 8));
        hc.setOnClickListener(v -> a.startActivity(new Intent(a, BotHealthActivity.class)));
        box.addView(hc);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle("\uD83E\uDD16 " + T.t("\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")).setView(sv)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    sp(a).edit().putBoolean("bot_on", onBox.isChecked()).putString("bot_app", app.getCheckedRadioButtonId() == 2 ? "both" : "w4b")
                            .putString("bot_who", who.getCheckedRadioButtonId() == 4 ? "all" : "clients").putString("bot_owner", ow.getText().toString().trim())
                            .putBoolean("bot_redirect", mode.getCheckedRadioButtonId() == 5).putString("bot_number", num.getText().toString().trim())
                            .remove("bot_err").apply();
                    if (onBox.isChecked() && !listening(a))
                        new AlertDialog.Builder(a).setMessage(T.t("\u05DB\u05D3\u05D9 \u05E9\u05D4\u05D1\u05D5\u05D8 \u05D9\u05E8\u05D0\u05D4 \u05D0\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u2013 \u05D4\u05E4\u05E2\u05DC \u05D0\u05EA \"\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4\" (\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05DC-On IT)."))
                                .setPositiveButton(T.t("\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA"), (x, y) -> a.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")))
                                .setNegativeButton(T.t("\u05D0\u05D7\u05E8 \u05DB\u05DA"), null).show();
                    if (changed != null) changed.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }
}
