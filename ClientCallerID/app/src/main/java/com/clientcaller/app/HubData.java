package com.clientcaller.app;

import android.content.Context;
import android.content.Intent;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** What is open across the app \u2013 tickets, tasks, reminders, lists, meetings \u2013 for the hub screen and the hub widget, with search. */
final class HubData {
    private HubData() { }

    static final String TICKET = "t", TASK = "k", REM = "r", LIST = "l", MEET = "m";

    static final class Item {
        String kind, id, title = "", sub = "", hay = "";
        long at, order;
        boolean late, done, urgent;
    }

    /** kind = "" for all; query = "" for the open items (else everything that matches, closed tickets included). */
    static List<Item> items(Context c, String kind, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String qd = q.replaceAll("\\D", "");
        boolean search = !q.isEmpty();
        List<Item> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        if (on(kind, TICKET) && Modules.on(c, Modules.TICKETS)) try {
            for (TicketDb.Ticket t : TicketDb.get(c).all()) {
                if (!search && !t.isOpen()) continue;
                Item it = new Item();
                it.kind = TICKET; it.id = String.valueOf(t.id);
                it.title = "\uD83C\uDFAB #" + t.id + " " + t.title;
                it.urgent = "Urgent".equals(t.priority);
                it.late = t.isOverdue();
                it.done = !t.isOpen();
                StringBuilder s = new StringBuilder();
                if (!t.clientName.isEmpty()) s.append(t.clientName);
                s.append(s.length() > 0 ? " \u00B7 " : "").append(He.status(t.status));
                if (!t.provider.isEmpty()) s.append(" \u00B7 \uD83E\uDD1D ").append(t.provider);
                if (t.followupAt > 0 && t.isOpen()) s.append(" \u00B7 \uD83D\uDD14 ").append(TicketDb.fmt(t.followupAt));
                it.sub = s.toString();
                it.at = t.followupAt > 0 ? t.followupAt : t.updated;
                it.order = it.done ? Long.MAX_VALUE - 10 : it.urgent || it.late ? 0 : t.followupAt > 0 ? t.followupAt : now + (now - t.updated);
                it.hay = (t.title + " " + t.clientName + " " + t.provider + " " + t.description + " " + t.equipment + " " + t.mac + " #" + t.id).toLowerCase(Locale.ROOT);
                if (search && !match(it.hay, t.clientPhone, q, qd)) continue;
                out.add(it);
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        if (on(kind, TASK) && Modules.on(c, Modules.TASKS)) try {
            for (Tasks.Task t : Tasks.all(c)) {
                if (t.isDone()) continue;
                Item it = new Item();
                it.kind = TASK; it.id = String.valueOf(t.id);
                it.title = "\u2705 " + ("High".equals(t.priority) ? "\uD83D\uDD34 " : "") + t.title;
                it.urgent = "High".equals(t.priority);
                it.late = t.isOverdue();
                StringBuilder s = new StringBuilder();
                if (t.dueAt > 0) s.append(TicketDb.fmt(t.dueAt));
                if (!t.items.isEmpty()) s.append(s.length() > 0 ? " \u00B7 " : "").append(t.progress());
                if (!t.client.isEmpty()) s.append(s.length() > 0 ? " \u00B7 " : "").append(t.client);
                if (t.hasPlace()) s.append(s.length() > 0 ? " \u00B7 " : "").append("\uD83D\uDCCD ").append(t.place);
                it.sub = s.toString();
                it.at = t.dueAt;
                it.order = it.late ? 1 : t.dueAt > 0 ? t.dueAt : now + 30L * 24 * 3600_000L;
                it.hay = (t.title + " " + t.client + " " + t.notes).toLowerCase(Locale.ROOT);
                if (search && !match(it.hay, t.phone, q, qd)) continue;
                out.add(it);
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        if ((on(kind, REM) || on(kind, LIST)) && Modules.on(c, Modules.REMINDERS)) try {
            JSONArray rs = Reminders.all(c);
            for (int i = 0; i < rs.length(); i++) {
                JSONObject r = rs.getJSONObject(i);
                if (r.optBoolean("deleted") || r.optBoolean("done") || !Reminders.mine(r)) continue;
                JSONArray items = r.optJSONArray("items");
                boolean list = items != null;
                if (list ? !on(kind, LIST) : !on(kind, REM)) continue;
                Item it = new Item();
                it.kind = list ? LIST : REM; it.id = r.optString("id");
                it.at = r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when");
                it.late = it.at > 0 && it.at < now;
                StringBuilder s = new StringBuilder(), names = new StringBuilder();
                if (list) {
                    int left = 0;
                    for (int k = 0; k < items.length(); k++) {
                        JSONObject x = items.optJSONObject(k);
                        if (x == null) continue;
                        names.append(' ').append(x.optString("t"));
                        if (!x.optBoolean("d")) left++;
                    }
                    it.title = "\uD83D\uDCDD " + r.optString("text");
                    s.append(left).append("/").append(items.length()).append(" ").append(T.t("\u05E0\u05E9\u05D0\u05E8\u05D5"));
                } else it.title = "\uD83D\uDD14 " + r.optString("text");
                if (it.at > 0) s.append(s.length() > 0 ? " \u00B7 " : "").append(TicketDb.fmt(it.at));
                JSONObject p = r.optJSONObject("place");
                if (p != null && !p.optString("name").isEmpty()) s.append(s.length() > 0 ? " \u00B7 " : "").append("\uD83D\uDCCD ").append(p.optString("name"));
                if (!r.optString("client").isEmpty()) s.append(s.length() > 0 ? " \u00B7 " : "").append(r.optString("client"));
                it.sub = s.toString();
                it.order = it.late ? 2 : it.at > 0 ? it.at : now + 40L * 24 * 3600_000L;
                it.hay = (r.optString("text") + " " + r.optString("client") + " " + r.optString("notes") + names).toLowerCase(Locale.ROOT);
                if (search && !match(it.hay, r.optString("phone"), q, qd)) continue;
                out.add(it);
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        if (on(kind, MEET) && Modules.on(c, Modules.CALENDAR)) try {
            JSONArray ms = MeetingsActivity.Store.all(c);
            for (int i = 0; i < ms.length(); i++) {
                JSONObject m = ms.getJSONObject(i);
                long st = m.optLong("start"), en = m.optLong("end", st);
                if (m.optBoolean("deleted") || en < now) continue;
                if (!search && st > now + 7L * 24 * 3600_000L) continue;   // the coming week
                Item it = new Item();
                it.kind = MEET; it.id = m.optString("id");
                it.title = "\uD83D\uDCC5 " + m.optString("title");
                String where = m.optString("place").isEmpty() ? m.optString("address") : m.optString("place");
                it.sub = TicketDb.fmt(st) + (where.isEmpty() ? "" : " \u00B7 \uD83D\uDCCD " + where) + (m.optString("client").isEmpty() ? "" : " \u00B7 " + m.optString("client"));
                it.at = st;
                it.order = st;
                it.hay = (m.optString("title") + " " + m.optString("client") + " " + where + " " + m.optString("notes")).toLowerCase(Locale.ROOT);
                if (search && !match(it.hay, "", q, qd)) continue;
                out.add(it);
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        Collections.sort(out, (x, y) -> x.order != y.order ? Long.compare(x.order, y.order) : Long.compare(x.at, y.at));
        return out;
    }

    private static boolean on(String kind, String k) { return kind == null || kind.isEmpty() || kind.equals(k); }

    private static boolean match(String hay, String phone, String q, String qd) {
        if (qd.length() >= 3 && phone != null && phone.replaceAll("\\D", "").contains(qd)) return true;
        for (String w : q.split("\\s+")) if (!w.isEmpty() && !hay.contains(w)) return false;
        return true;
    }

    // ------------------------------------------------------------------ open / create

    static Intent open(Context c, String kind, String id) {
        Intent i;
        switch (kind) {
            case TICKET: i = new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, Long.parseLong(id)); break;
            case TASK: i = new Intent(c, TasksActivity.class).putExtra(Tasks.EXTRA_ID, Long.parseLong(id)); break;
            case MEET: i = new Intent(c, MeetingsActivity.class).putExtra("show", id); break;
            default: i = new Intent(c, RemindersActivity.class).putExtra("open_rem", id); break;
        }
        return i;
    }

    /** voice = by the microphone, else the empty form. */
    static Intent create(Context c, String kind, boolean voice) {
        switch (kind) {
            case TICKET: return voice ? new Intent(c, VoiceActivity.class).putExtra("kind", "ticket") : new Intent(c, TicketActivity.class);
            case TASK: return new Intent(c, TasksActivity.class).putExtra("new", true).putExtra("voice", voice);
            case MEET: return voice ? new Intent(c, MeetingsActivity.class).putExtra("voice", true) : new Intent(c, MeetingsActivity.class).putExtra("pre", "{}");
            case LIST: return voice ? new Intent(c, RemindersActivity.class).putExtra("voice", true) : new Intent(c, RemindersActivity.class).putExtra("new_list", true);
            default: return voice ? new Intent(c, RemindersActivity.class).putExtra("voice", true) : new Intent(c, RemindersActivity.class).putExtra("new_rem", true);
        }
    }
}
