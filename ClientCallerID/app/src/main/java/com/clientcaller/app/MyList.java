package com.clientcaller.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "My list": the day's tickets, tasks, reminders and lists as one plain list (like a shopping list), in the order the
 * user dragged them to. The list keeps only the order (keys "kind:id"); the items themselves stay where they live
 * (TicketDb / Tasks / Reminders), so a tap opens the real ticket and a tick closes it. What is due today (or late /
 * urgent) joins by itself; an item said into the microphone is created and joins; a closed item drops out.
 */
final class MyList {
    private MyList() { }

    static final String KEY_ORDER = "mylist_order", KEY_HIDDEN = "mylist_hidden", KEY_AUTO = "mylist_auto";

    static String key(String kind, String id) { return kind + ":" + id; }

    private static SharedPreferences prefs(Context c) { return CallLogger.prefs(c); }

    static boolean auto(Context c) { return prefs(c).getBoolean(KEY_AUTO, true); }

    private static List<String> order(Context c) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(KEY_ORDER, "[]"));
            for (int i = 0; i < a.length(); i++) if (!out.contains(a.optString(i))) out.add(a.optString(i));
        } catch (Exception e) { Err.log(e); }
        return out;
    }

    private static Set<String> hidden(Context c) {
        Set<String> out = new HashSet<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(KEY_HIDDEN, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        } catch (Exception e) { Err.log(e); }
        return out;
    }

    private static void store(Context c, List<String> order, Set<String> hidden) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (order != null) e.putString(KEY_ORDER, new JSONArray(order).toString());
        if (hidden != null) e.putString(KEY_HIDDEN, new JSONArray(hidden).toString());
        e.apply();
        if (order != null) toRoute(c, order);
        MyListWidget.updateAll(c);
    }

    // ------------------------------------------------------------------ one order with the day's route (schedule, map, car)

    /** The list key of a route stop (a ticket / task / reminder that is on the list), or null. */
    private static String stopKey(JSONObject x, java.util.Collection<String> keys) {
        if (x == null || x.optBoolean("done") || x.optString("ref").isEmpty()) return null;
        String kind = x.optString("kind"), ref = x.optString("ref");
        String[] tries = "ticket".equals(kind) ? new String[]{HubData.TICKET} : "task".equals(kind) ? new String[]{HubData.TASK}
                : "rem".equals(kind) ? new String[]{HubData.REM, HubData.LIST} : new String[0];
        for (String k : tries) if (keys.contains(key(k, ref))) return key(k, ref);
        return null;
    }

    /**
     * The list was reordered: today's route stops that are on the list take the same order among themselves. They
     * trade places only with each other - meetings and other stops stay where they are - and the times are worked
     * out again, so the schedule, the map and the car follow.
     */
    private static void toRoute(Context c, List<String> order) {
        try {
            JSONObject r = RouteDay.load(c, RouteDay.dayStart(System.currentTimeMillis()));
            JSONArray out = routeOrder(RouteDay.stops(r), order);
            if (out == null) return;
            r.put("stops", out);
            RouteDay.timeline(r);
            RouteDay.save(c, r);
            RouteActivity.refresh(c);
        } catch (Throwable e) { Err.log(e); }
    }

    /** The stops in the list's order (only stops that are on the list move, within their own places); null = no change. */
    static JSONArray routeOrder(JSONArray st, List<String> order) {
        List<Integer> slots = new ArrayList<>();
        List<JSONObject> mine = new ArrayList<>();
        final Map<JSONObject, Integer> rank = new java.util.IdentityHashMap<>();
        for (int i = 0; i < st.length(); i++) {
            String k = stopKey(st.optJSONObject(i), order);
            if (k == null) continue;
            slots.add(i);
            mine.add(st.optJSONObject(i));
            rank.put(st.optJSONObject(i), order.indexOf(k));
        }
        if (mine.size() < 2) return null;
        List<JSONObject> sorted = new ArrayList<>(mine);
        java.util.Collections.sort(sorted, (a, b) -> rank.get(a) - rank.get(b));   // stable: equal ranks keep their route order
        boolean same = true;
        for (int i = 0; i < mine.size(); i++) if (mine.get(i) != sorted.get(i)) same = false;
        if (same) return null;
        JSONArray out = new JSONArray();
        int n = 0;
        for (int i = 0; i < st.length(); i++) {
            if (n < slots.size() && slots.get(n) == i) out.put(sorted.get(n++)); else out.put(st.opt(i));
        }
        return out;
    }

    /** Today's route was saved (dragged, planned by the traffic): the list items that are stops follow its order. */
    static synchronized void fromRoute(Context c, JSONObject r) {
        try {
            if (r == null || r.optLong("day") != RouteDay.dayStart(System.currentTimeMillis())) return;
            List<String> out = listOrder(order(c), RouteDay.stops(r));
            if (out == null) return;
            prefs(c).edit().putString(KEY_ORDER, new JSONArray(out).toString()).apply();
            MyListWidget.updateAll(c);
        } catch (Throwable e) { Err.log(e); }
    }

    /** The list in the route's order (only items that are stops move, within their own places); null = no change. */
    static List<String> listOrder(List<String> order, JSONArray st) {
        List<String> inRoute = new ArrayList<>();
        for (int i = 0; i < st.length(); i++) {
            String k = stopKey(st.optJSONObject(i), order);
            if (k != null && !inRoute.contains(k)) inRoute.add(k);
        }
        if (inRoute.size() < 2) return null;
        List<String> out = new ArrayList<>(order);
        int n = 0;
        boolean changed = false;
        for (int i = 0; i < out.size(); i++) {
            if (!inRoute.contains(order.get(i))) continue;
            if (!order.get(i).equals(inRoute.get(n))) changed = true;
            out.set(i, inRoute.get(n++));
        }
        return changed ? out : null;
    }

    /** For the rows: list key -> the arrival time by today's route ("10:40"), for items that are stops. */
    static Map<String, String> routeTimes(Context c) {
        Map<String, String> m = new java.util.HashMap<>();
        try {
            JSONArray st = RouteDay.stops(RouteDay.load(c, RouteDay.dayStart(System.currentTimeMillis())));
            List<String> order = order(c);
            for (int i = 0; i < st.length(); i++) {
                JSONObject x = st.optJSONObject(i);
                String k = stopKey(x, order);
                if (k != null) m.put(k, x.optLong("arr") > 0 ? RouteDay.hm(x.optLong("arr")) : "");
            }
        } catch (Throwable e) { Err.log(e); }
        return m;
    }

    /** Everything that is open and can be on the list (tickets, tasks, reminders, lists), by key. */
    static Map<String, HubData.Item> open(Context c) {
        Map<String, HubData.Item> m = new LinkedHashMap<>();
        for (HubData.Item it : HubData.items(c, "", "")) {
            if (HubData.MEET.equals(it.kind) || it.done) continue;
            m.put(key(it.kind, it.id), it);
        }
        return m;
    }

    /** The list, in the user's order. */
    static synchronized List<HubData.Item> items(Context c) {
        Map<String, HubData.Item> open = open(c);
        List<String> order = order(c);
        Set<String> hidden = hidden(c);
        boolean changed = false;
        if (auto(c)) {
            Calendar end = Calendar.getInstance();
            end.set(Calendar.HOUR_OF_DAY, 23);
            end.set(Calendar.MINUTE, 59);
            end.set(Calendar.SECOND, 59);
            long eod = end.getTimeInMillis();
            Set<String> follow = new HashSet<>();
            try {
                for (TicketDb.Ticket t : TicketDb.get(c).all())
                    if (t.isOpen() && t.followupAt > 0 && t.followupAt <= eod) follow.add(key(HubData.TICKET, String.valueOf(t.id)));
            } catch (Throwable e) { Err.log(e); }
            for (Map.Entry<String, HubData.Item> e : open.entrySet()) {
                HubData.Item it = e.getValue();
                boolean today = HubData.TICKET.equals(it.kind) ? follow.contains(e.getKey()) || it.urgent : it.late || (it.at > 0 && it.at <= eod);
                if (today && !order.contains(e.getKey()) && !hidden.contains(e.getKey())) { order.add(e.getKey()); changed = true; }
            }
        }
        List<HubData.Item> out = new ArrayList<>();
        for (String k : order) {
            HubData.Item it = open.get(k);
            if (it != null) out.add(it);
        }
        if (changed) prefs(c).edit().putString(KEY_ORDER, new JSONArray(order).toString()).apply();
        return out;
    }

    /** Puts an item on the list: at (0 = first; < 0 = last). */
    static synchronized void add(Context c, String key, int at) {
        List<String> order = order(c);
        Set<String> hidden = hidden(c);
        order.remove(key);
        hidden.remove(key);
        if (at < 0 || at > order.size()) order.add(key); else order.add(at, key);
        store(c, order, hidden);
    }

    /** Off the list (the item itself stays open); it does not come back by itself. */
    static synchronized void remove(Context c, String key) {
        List<String> order = order(c);
        Set<String> hidden = hidden(c);
        order.remove(key);
        hidden.add(key);
        store(c, order, hidden);
    }

    /** The new order after a drag: the keys shown, top to bottom. Keys of closed items are dropped here. */
    static synchronized void reorder(Context c, List<String> keys) {
        Set<String> hidden = hidden(c), openKeys = open(c).keySet();
        hidden.retainAll(openKeys);
        store(c, new ArrayList<>(keys), hidden);
    }

    /** One place up / down (the widget's arrow), among the items shown. */
    static synchronized void move(Context c, String key, int by) {
        List<String> keys = new ArrayList<>();
        for (HubData.Item it : items(c)) keys.add(key(it.kind, it.id));
        int i = keys.indexOf(key), to = i + by;
        if (i < 0 || to < 0 || to >= keys.size()) return;
        keys.remove(i);
        keys.add(to, key);
        reorder(c, keys);
    }

    static int place(Context c, String key) {
        List<HubData.Item> l = items(c);
        for (int i = 0; i < l.size(); i++) if (key(l.get(i).kind, l.get(i).id).equals(key)) return i;
        return -1;
    }

    // ------------------------------------------------------------------ done

    /**
     * Closes a task / reminder / list right here; returns how to undo it. A ticket is not closed here (null): it is
     * closed in its own screen, with the usual questions (open sub-tasks, a summary to the client).
     */
    static Runnable done(final Context c, final String kind, final String id) {
        try {
            if (HubData.TASK.equals(kind)) {
                final long tid = Long.parseLong(id);
                Tasks.setDone(c, tid, true);
                TasksWidget.updateAll(c);
                return () -> { Tasks.setDone(c, tid, false); TasksWidget.updateAll(c); };
            }
            if (HubData.REM.equals(kind) || HubData.LIST.equals(kind)) {
                JSONObject r = Reminders.get(c, id);
                if (r == null) return null;
                final String before = r.toString();
                Reminders.markDone(c, id);
                return () -> {
                    try { Reminders.put(c, new JSONObject(before).put("updated", System.currentTimeMillis()), true); } catch (Exception e) { Err.log(e); }
                };
            }
        } catch (Exception e) { Err.log(e); }
        return null;
    }

    // ------------------------------------------------------------------ said / typed

    private static final Pattern REM = Pattern.compile("^(?:\u05EA\u05D6\u05DB\u05D9\u05E8|\u05EA\u05D6\u05DB\u05D9\u05E8\u05D9|\u05D4\u05D6\u05DB\u05E8|\u05DC\u05D4\u05D6\u05DB\u05D9\u05E8|\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D7\u05D3\u05E9\u05D4|\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA|remind me to|remind me|reminder)\\s+(?:\u05DC\u05D9\\s+)?(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TICKET = Pattern.compile("^(?:\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4|\u05EA\u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4|\u05EA\u05E4\u05EA\u05D7\u05D9 \u05E7\u05E8\u05D9\u05D0\u05D4|\u05E4\u05EA\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4|\u05DC\u05E4\u05EA\u05D5\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4|\u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA|\u05E7\u05E8\u05D9\u05D0\u05D4|new ticket|ticket)\\s+(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TASK = Pattern.compile("^(?:\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4|\u05EA\u05D5\u05E1\u05D9\u05E3 \u05DE\u05E9\u05D9\u05DE\u05D4|\u05EA\u05D5\u05E1\u05D9\u05E4\u05D9 \u05DE\u05E9\u05D9\u05DE\u05D4|\u05D4\u05D5\u05E1\u05E3 \u05DE\u05E9\u05D9\u05DE\u05D4|\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DE\u05E9\u05D9\u05DE\u05D4|\u05DE\u05E9\u05D9\u05DE\u05D4|new task|task)\\s+(.+)$", Pattern.CASE_INSENSITIVE);

    /**
     * What was said (or typed) becomes items on the list: "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05D4\u05DE\u05D3\u05E4\u05E1\u05EA \u05DC\u05D0 \u05DE\u05D3\u05E4\u05D9\u05E1\u05D4" a ticket, "\u05EA\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D9 \u05D1\u05D0\u05E8\u05D1\u05E2
     * \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05E1\u05E4\u05E7" a reminder, anything else a task; "... \u05D5\u05D2\u05DD ..." makes several. Returns one line per item made.
     */
    static List<String> say(Context c, String said) {
        List<String> made = new ArrayList<>();
        if (said == null) return made;
        for (String part : said.trim().split("\\s+\u05D5\u05D2\u05DD\\s+|\\s*[;\\n]+\\s*")) {
            String s = part.trim().replaceAll("[.!?,]+$", "").trim();
            if (s.isEmpty()) continue;
            try {
                String line = one(c, s);
                if (line != null) made.add(line);
            } catch (Throwable e) { Err.log(e); }
        }
        return made;
    }

    private static String one(Context c, String s) throws Exception {
        Matcher m = REM.matcher(s);
        boolean rem = m.find() && Modules.on(c, Modules.REMINDERS);
        if (rem || !Modules.on(c, Modules.TASKS) && !TICKET.matcher(s).find() && Modules.on(c, Modules.REMINDERS)) {
            String what = rem ? m.group(1) : s;
            HebrewWhen.Parsed p = HebrewWhen.parse(what);
            String text = p.rest == null || p.rest.trim().isEmpty() ? what : p.rest.trim();
            String uid = Cloud.user() == null ? "" : Cloud.user().getUid();
            String id = "r" + Long.toString(System.currentTimeMillis(), 36) + Long.toString((long) (Math.random() * 1679616), 36);
            JSONObject r = new JSONObject().put("id", id).put("text", text).put("notes", "").put("when", p.when).put("heb", "").put("repeat", "").put("done", false)
                    .put("by", uid).put("for", uid).put("created", System.currentTimeMillis()).put("updated", System.currentTimeMillis())
                    .put("client", "").put("phone", "").put("act", "").put("msg", "");
            Reminders.put(c, r, true);
            add(c, key(HubData.REM, id), -1);
            return "\uD83D\uDD14 " + text + (p.when > 0 ? " \u00B7 " + TicketDb.fmt(p.when) : "");
        }
        m = TICKET.matcher(s);
        if (m.find() && Modules.on(c, Modules.TICKETS)) {
            String w = m.group(1).replaceAll("^(?:\u05DC|\u05D0\u05E6\u05DC|\u05E2\u05D1\u05D5\u05E8)\\s*", "").trim();
            String[] who = VoiceActivity.client(c, w);
            TicketDb.Ticket t = new TicketDb.Ticket();
            t.clientName = who[0] == null ? "" : who[0];
            t.clientPhone = who[1] == null ? "" : who[1];
            String title = who[2] == null || who[2].trim().isEmpty() ? w : who[2].trim();
            t.title = title.length() > 80 ? title.substring(0, 80) + "\u2026" : title;
            t.description = m.group(1);
            TicketDb.get(c).save(t);
            add(c, key(HubData.TICKET, String.valueOf(t.id)), -1);
            return "\uD83C\uDFAB #" + t.id + " " + t.title + (t.clientName.isEmpty() ? "" : " \u00B7 " + t.clientName);
        }
        m = TASK.matcher(s);
        String what = m.find() ? m.group(1) : s;
        HebrewWhen.Parsed p = HebrewWhen.parse(what);
        Tasks.Task t = new Tasks.Task();
        t.title = p.rest == null || p.rest.trim().isEmpty() ? what : p.rest.trim();
        t.dueAt = p.when;
        Tasks.save(c, t);
        if (t.id <= 0) return null;
        add(c, key(HubData.TASK, String.valueOf(t.id)), -1);
        TasksWidget.updateAll(c);
        return "\u2705 " + t.title + (t.dueAt > 0 ? " \u00B7 " + TicketDb.fmt(t.dueAt) : "");
    }
}
