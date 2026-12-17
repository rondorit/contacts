package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Everything linked to a ticket (tasks, meetings, reminders, files) or to a client (tickets, tasks, meetings, reminders, projects) \u2013 in one list. */
final class Related {
    private Related() { }

    static final class Item {
        long at;
        String icon = "", text = "", sub = "";
        boolean done;
        Runnable open;
    }

    // ------------------------------------------------------------------ a ticket

    static List<Item> forTicket(final Activity a, final TicketDb.Ticket t) {
        List<Item> out = new ArrayList<>();
        if (t == null || t.id <= 0) return out;
        final String tid = String.valueOf(t.id);
        try {
            for (final Tasks.Task k : Tasks.all(a)) if (k.ticketId == t.id) out.add(task(a, k));
        } catch (Throwable ignored) { Err.log(ignored); }
        try {
            JSONArray ms = MeetingsActivity.Store.all(a);
            for (int i = 0; i < ms.length(); i++) {
                JSONObject m = ms.getJSONObject(i);
                JSONObject l = m.optJSONObject("link");
                if (m.optBoolean("deleted") || l == null) continue;
                if ("ticket".equals(l.optString("kind")) && tid.equals(l.optString("lid"))) out.add(meeting(a, m));
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        String tag = "#" + t.id;
        try {
            JSONArray rs = Reminders.all(a);
            for (int i = 0; i < rs.length(); i++) {
                JSONObject r = rs.getJSONObject(i);
                if (r.optBoolean("deleted")) continue;
                JSONObject l = r.optJSONObject("link");
                boolean linked = l != null && "ticket".equals(l.optString("kind")) && tid.equals(l.optString("lid"));
                if (linked || mentions(r.optString("text") + " " + r.optString("notes"), tag)) out.add(reminder(a, r));
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        try {
            for (final File f : TaskFiles.list(a, "t" + t.id)) {
                Item it = new Item();
                it.at = f.lastModified();
                it.icon = "\uD83D\uDCCE";
                it.text = TaskFiles.shownName(f);
                it.sub = T.t("\u05E7\u05D5\u05D1\u05E5 \u05DE\u05E6\u05D5\u05E8\u05E3") + " \u00B7 " + Math.max(1, f.length() / 1024) + " KB";
                it.open = () -> TaskFiles.open(a, f);
                out.add(it);
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        sort(out);
        return out;
    }

    private static boolean mentions(String text, String tag) {
        int i = text.indexOf(tag);
        while (i >= 0) {
            int e = i + tag.length();
            if (e >= text.length() || !Character.isDigit(text.charAt(e))) return true;
            i = text.indexOf(tag, e);
        }
        return false;
    }

    // ------------------------------------------------------------------ a client

    static List<Item> forClient(final Activity a, String name, boolean withTickets) {
        List<Item> out = new ArrayList<>();
        final String n = norm(name);
        if (n.isEmpty()) return out;
        if (withTickets) try {
            for (final TicketDb.Ticket t : TicketDb.get(a).all()) {
                if (!n.equals(norm(t.clientName))) continue;
                Item it = new Item();
                it.at = t.updated > 0 ? t.updated : t.created;
                it.icon = "\uD83C\uDFAB";
                it.text = "#" + t.id + " " + t.title;
                it.done = !t.isOpen();
                it.sub = T.t("\u05E7\u05E8\u05D9\u05D0\u05D4") + (it.done ? " \u00B7 " + T.t("\u05E1\u05D2\u05D5\u05E8\u05D4") : "");
                it.open = () -> a.startActivity(new Intent(a, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id));
                out.add(it);
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        try {
            for (Tasks.Task k : Tasks.all(a)) if (n.equals(norm(k.client))) out.add(task(a, k));
        } catch (Throwable ignored) { Err.log(ignored); }
        try {
            JSONArray ms = MeetingsActivity.Store.all(a);
            for (int i = 0; i < ms.length(); i++) {
                JSONObject m = ms.getJSONObject(i);
                if (!m.optBoolean("deleted") && n.equals(norm(m.optString("client")))) out.add(meeting(a, m));
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        try {
            JSONArray rs = Reminders.all(a);
            for (int i = 0; i < rs.length(); i++) {
                JSONObject r = rs.getJSONObject(i);
                if (r.optBoolean("deleted")) continue;
                if (n.equals(norm(r.optString("client"))) || (n.length() > 2 && norm(r.optString("text")).contains(n))) out.add(reminder(a, r));
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        try {
            JSONArray ps = ProjectsActivity.Store.all(a);
            for (int i = 0; i < ps.length(); i++) {
                final JSONObject p = ps.getJSONObject(i);
                if (p.optBoolean("deleted") || !n.equals(norm(p.optString("client")))) continue;
                Item it = new Item();
                it.at = p.optLong("updated", p.optLong("start"));
                it.icon = "\uD83D\uDCCA";
                it.text = p.optString("name");
                it.sub = T.t("\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8");
                it.open = () -> a.startActivity(new Intent(a, ProjectsActivity.class));
                out.add(it);
            }
        } catch (Throwable ignored) { Err.log(ignored); }
        sort(out);
        return out;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ items

    private static Item task(final Activity a, final Tasks.Task k) {
        Item it = new Item();
        it.at = k.dueAt > 0 ? k.dueAt : k.created;
        it.icon = "\u2705";
        it.text = k.title;
        it.done = k.isDone();
        it.sub = T.t("\u05DE\u05E9\u05D9\u05DE\u05D4") + (k.dueAt > 0 ? " \u00B7 " + TicketDb.fmt(k.dueAt) : "") + (it.done ? " \u00B7 " + T.t("\u05D1\u05D5\u05E6\u05E2\u05D4") : "");
        it.open = () -> a.startActivity(new Intent(a, TasksActivity.class).putExtra(Tasks.EXTRA_ID, k.id));
        return it;
    }

    private static Item meeting(final Activity a, final JSONObject m) {
        Item it = new Item();
        it.at = m.optLong("start");
        it.icon = "\uD83D\uDCC5";
        it.text = m.optString("title");
        String where = m.optString("place").isEmpty() ? m.optString("address") : m.optString("place");
        it.sub = T.t("\u05E4\u05D2\u05D9\u05E9\u05D4") + " \u00B7 " + TicketDb.fmt(it.at) + (where.isEmpty() ? "" : " \u00B7 " + where);
        it.done = it.at > 0 && m.optLong("end", it.at) < System.currentTimeMillis();
        final String id = m.optString("id");
        it.open = () -> a.startActivity(new Intent(a, MeetingsActivity.class).putExtra("show", id));
        return it;
    }

    private static Item reminder(final Activity a, final JSONObject r) {
        final JSONArray items = r.optJSONArray("items");
        if (items != null) {   // a list attached here
            Item it = new Item();
            int done = 0;
            for (int i = 0; i < items.length(); i++) if (items.optJSONObject(i) != null && items.optJSONObject(i).optBoolean("d")) done++;
            it.at = r.optLong("updated", r.optLong("created"));
            it.icon = "\uD83D\uDCDD";
            it.text = r.optString("text");
            it.done = r.optBoolean("done");
            it.sub = T.t("\u05E8\u05E9\u05D9\u05DE\u05D4") + " \u00B7 \u2611 " + done + "/" + items.length();
            final String id = r.optString("id");
            it.open = () -> RemindersActivity.openId(a, id);
            return it;
        }
        Item it = new Item();
        it.at = r.optLong("when", r.optLong("at"));
        it.icon = "\u23F0";
        it.text = r.optString("text");
        it.done = r.optBoolean("done");
        JSONObject p = r.optJSONObject("place");
        it.sub = T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA") + (it.at > 0 ? " \u00B7 " + TicketDb.fmt(it.at) : "") + (p != null ? " \u00B7 \uD83D\uDCCD " + p.optString("name") : "")
                + (it.done ? " \u00B7 " + T.t("\u05D1\u05D5\u05E6\u05E2\u05D4") : "");
        it.open = () -> a.startActivity(new Intent(a, RemindersActivity.class));
        return it;
    }

    private static void sort(List<Item> l) {
        Collections.sort(l, (x, y) -> Long.compare(y.at, x.at));
    }

    // ------------------------------------------------------------------ view

    /** One row: icon, text, the kind and date; tap = open. */
    static View row(final Activity a, final Item it) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (8 * a.getResources().getDisplayMetrics().density);
        r.setPadding(0, p, 0, p);
        TextView t = new TextView(a);
        t.setText(it.icon + " " + it.text);
        t.setTextSize(Theme.BODY);
        t.setTextColor(it.done ? Theme.TEXT_SECONDARY : Theme.TEXT_PRIMARY);
        t.setTypeface(Theme.typeface(it.done ? 0 : 1));
        if (it.done) t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        TextView s = new TextView(a);
        s.setText(it.sub);
        s.setTextSize(Theme.BODY - 3);
        s.setTextColor(Theme.TEXT_SECONDARY);
        r.addView(t);
        r.addView(s);
        if (it.open != null) {
            r.setOnClickListener(v -> it.open.run());
            r.setBackgroundResource(android.R.drawable.list_selector_background);
        }
        return r;
    }

    /** A titled section with the items (up to max, then "more\u2026"); nothing when empty. */
    static void section(final Activity a, final LinearLayout box, String title, final List<Item> items, final int max) {
        box.removeAllViews();
        if (items.isEmpty()) return;
        box.addView(Ui.sectionTitle(a, title + " (" + items.size() + ")"));
        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);
        for (int i = 0; i < items.size() && i < max; i++) list.addView(row(a, items.get(i)));
        if (items.size() > max) {
            TextView more = new TextView(a);
            more.setText("\u2026 " + T.t("\u05D4\u05E6\u05D2 \u05D4\u05DB\u05DC") + " (" + items.size() + ")");
            more.setTextColor(Theme.MINT);
            more.setTextSize(Theme.BODY);
            int p = (int) (8 * a.getResources().getDisplayMetrics().density);
            more.setPadding(0, p, 0, p);
            more.setOnClickListener(v -> { list.removeAllViews(); for (Item it : items) list.addView(row(a, it)); more.setVisibility(View.GONE); });
            box.addView(more);
        }
    }
}
