package com.clientcaller.app;

import android.app.Notification;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Parcelable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * WhatsApp with a client who has an open ticket: what he writes, and what you answer from the notification, goes into
 * the ticket's notes by itself (his newest open ticket). Android does not let other apps see messages typed inside
 * WhatsApp itself; for those, "paste copied text" in the ticket.
 */
final class WaTicketLog {
    private WaTicketLog() { }

    private static final String KEY = "wa_ticket_seen";

    static void onMessage(Context c, Notification n, String title) {
        try {
            Bundle ex = n.extras;
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            if (ex.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return;
            String sid = n.getShortcutId() == null ? "" : n.getShortcutId();
            if (sid.contains("@g.us")) return;
            String name = Outsource.clean(title);
            List<String> keys = new ArrayList<>();
            String jid = WaApp.phoneOfShortcut(sid);   // "" for a private id (@lid) - not a phone number
            if (jid.length() >= 8) keys.add(ClientStore.key(jid));
            if (name.replaceAll("[^0-9]", "").length() >= 8) keys.add(ClientStore.key(name));
            try { for (String p : PhoneContacts.numbersForName(c, name)) keys.add(ClientStore.key(p)); } catch (Exception ignored) { Err.log(ignored); }
            if (keys.isEmpty()) return;
            TicketDb.Ticket hit = null;
            for (TicketDb.Ticket t : TicketDb.get(c).all()) {
                if (!t.isOpen() || t.clientPhone.isEmpty()) continue;
                String k = ClientStore.key(t.clientPhone);
                if (k.length() >= 7 && keys.contains(k) && (hit == null || t.updated > hit.updated)) hit = t;
            }
            if (hit == null) return;
            Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (msgs == null || msgs.length == 0) return;
            SharedPreferences sp = CallLogger.prefs(c);
            Set<String> seen = new HashSet<>(sp.getStringSet(KEY, new HashSet<>()));
            boolean changed = false;
            for (Parcelable p : msgs) {
                if (!(p instanceof Bundle)) continue;
                Bundle m = (Bundle) p;
                CharSequence tx = m.getCharSequence("text");
                String text = tx == null ? "" : tx.toString().trim();
                long time = m.getLong("time", 0);
                if (text.isEmpty() || time < System.currentTimeMillis() - 2 * 86400000L) continue;
                String h = hit.id + ":" + time + ":" + Integer.toHexString(text.hashCode());
                if (seen.contains(h)) continue;
                seen.add(h);
                changed = true;
                boolean mine = m.getCharSequence("sender") == null && m.getParcelable("sender_person") == null;
                if (!mine && WaMedia.kind(text) != null) WaMedia.onMedia(c, hit.id, WaMedia.kind(text), time, hit.clientName.isEmpty() ? name : hit.clientName);
                if (!mine && WaMedia.kind(text) == null) NewReq.check(c, hit, name, text);   // a different subject? offer a new ticket
                TicketDb.get(c).addNote(hit.id, "\uD83D\uDCAC " + (mine ? T.t("\u05E2\u05E0\u05D9\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4:") : (hit.clientName.isEmpty() ? name : hit.clientName) + " " + T.t("\u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4:")) + " " + text);
                if (!mine && WaMedia.kind(text) == null) {   // read aloud / answer by voice
                    VoiceReplyActivity.remember(c, ClientStore.key(hit.clientPhone), n);
                    Speak.reply(c, "t:" + hit.id, hit.clientName.isEmpty() ? name : hit.clientName, text);
                }
                if (!mine) TicketAlert.update(c, hit.id, "\uD83D\uDCAC " + (hit.clientName.isEmpty() ? name : hit.clientName) + " " + T.t("\u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), text);
            }
            if (changed) {
                if (seen.size() > 400) { List<String> l = new ArrayList<>(seen); seen = new HashSet<>(l.subList(l.size() - 300, l.size())); }
                sp.edit().putStringSet(KEY, seen).apply();
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
