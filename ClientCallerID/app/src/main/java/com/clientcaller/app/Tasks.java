package com.clientcaller.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Personal tasks / to-dos: due date with reminder, priority, optional client, team member and ticket link. */
final class Tasks {
    static final String ACTION_REMIND = "com.clientcaller.app.TASK_REMIND";
    static final String ACTION_DONE = "com.clientcaller.app.TASK_DONE";
    static final String ACTION_SNOOZE = "com.clientcaller.app.TASK_SNOOZE";
    static final String EXTRA_ID = "task_id";
    static final String[] PRIORITIES = {"Low", "Normal", "High"};
    static final String[] PRIORITY_HE = {T.t("\u05E0\u05DE\u05D5\u05DB\u05D4"), T.t("\u05E8\u05D2\u05D9\u05DC\u05D4"), T.t("\u05D2\u05D1\u05D5\u05D4\u05D4")};

    static final class Task {
        long id, dueAt, created, doneAt, ticketId;
        boolean remind = true;
        String title = "", notes = "", priority = "Normal", client = "", phone = "", assignee = "", place = "", email = "", trig = "", places = "";
        /** The place reminder fires on leaving the place(s) instead of on arriving. */
        boolean placeOut;
        /** Who handles this task (a task inside a service ticket): kind (me, team, provider, dept, client, other),
         *  name, status there (Outsource.KEYS), their reference number and a phone for WhatsApp. */
        String handlerKind = "", handler = "", hStatus = "", hRef = "", hPhone = "";
        double lat, lng;
        int radius;

        /** List / project name, repeat rule ("" none, d, wd, w, w2, m, y), board stage (0 to do, 1 in progress), hourly nag. */
        String list = "", repeat = "";
        int stage;
        boolean nag;

        /** To-do list items inside the task. */
        final List<Check> items = new ArrayList<>();

        int checkedCount() {
            int n = 0;
            for (Check k : items) if (k.done) n++;
            return n;
        }

        String progress() {
            return items.isEmpty() ? "" : "\u2611\uFE0F " + checkedCount() + "/" + items.size();
        }

        String checklistJson() {
            org.json.JSONArray a = new org.json.JSONArray();
            try {
                for (Check k : items) a.put(new org.json.JSONObject().put("t", k.text).put("d", k.done));
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }

        void setChecklist(String json) {
            items.clear();
            if (json == null || json.isEmpty()) return;
            try {
                org.json.JSONArray a = new org.json.JSONArray(json);
                for (int i = 0; i < a.length(); i++) {
                    org.json.JSONObject o = a.getJSONObject(i);
                    items.add(new Check(o.optString("t"), o.optBoolean("d")));
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }

        boolean hasPlace() {
            return !place.isEmpty() && (lat != 0 || lng != 0);
        }

        boolean isDone() {
            return doneAt > 0;
        }

        boolean isOverdue() {
            return !isDone() && dueAt > 0 && dueAt < System.currentTimeMillis();
        }

        boolean isToday() {
            if (dueAt == 0) return false;
            Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
            b.setTimeInMillis(dueAt);
            return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
        }
    }

    static final class Check {
        String text;
        boolean done;

        Check(String text, boolean done) {
            this.text = text;
            this.done = done;
        }
    }

    private Tasks() { }

    static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS tasks (_id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, notes TEXT, priority TEXT,"
                + " due_at INTEGER, remind INTEGER, client TEXT, phone TEXT, assignee TEXT, ticket_id INTEGER,"
                + " created INTEGER, done_at INTEGER, place TEXT, lat REAL, lng REAL, radius INTEGER, checklist TEXT, list_name TEXT, repeat_rule TEXT, stage INTEGER, nag INTEGER, email TEXT, trig TEXT, places TEXT, place_out INTEGER,"
                + " handler_kind TEXT, handler TEXT, h_status TEXT, h_ref TEXT, h_phone TEXT)");
    }

    static void addHandler(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN handler_kind TEXT");
        db.execSQL("ALTER TABLE tasks ADD COLUMN handler TEXT");
        db.execSQL("ALTER TABLE tasks ADD COLUMN h_status TEXT");
        db.execSQL("ALTER TABLE tasks ADD COLUMN h_ref TEXT");
        db.execSQL("ALTER TABLE tasks ADD COLUMN h_phone TEXT");
    }

    static void addV12(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN list_name TEXT");
        db.execSQL("ALTER TABLE tasks ADD COLUMN repeat_rule TEXT");
        db.execSQL("ALTER TABLE tasks ADD COLUMN stage INTEGER");
        db.execSQL("ALTER TABLE tasks ADD COLUMN nag INTEGER");
    }

    static void addPlace(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN place TEXT");
        db.execSQL("ALTER TABLE tasks ADD COLUMN lat REAL");
        db.execSQL("ALTER TABLE tasks ADD COLUMN lng REAL");
        db.execSQL("ALTER TABLE tasks ADD COLUMN radius INTEGER");
    }

    private static final String[] COLS = {"_id", "title", "notes", "priority", "due_at", "remind", "client", "phone", "assignee",
            "ticket_id", "created", "done_at", "place", "lat", "lng", "radius", "checklist", "list_name", "repeat_rule", "stage", "nag", "email", "trig", "places", "place_out",
            "handler_kind", "handler", "h_status", "h_ref", "h_phone"};

    private static Task read(Cursor c) {
        Task t = new Task();
        t.id = c.getLong(0);
        t.title = s(c, 1);
        t.notes = s(c, 2);
        t.priority = s(c, 3).isEmpty() ? "Normal" : s(c, 3);
        t.dueAt = c.getLong(4);
        t.remind = c.getInt(5) != 0;
        t.client = s(c, 6);
        t.phone = s(c, 7);
        t.assignee = s(c, 8);
        t.ticketId = c.getLong(9);
        t.created = c.getLong(10);
        t.doneAt = c.getLong(11);
        t.place = s(c, 12);
        t.lat = c.getDouble(13);
        t.lng = c.getDouble(14);
        t.radius = c.getInt(15);
        t.setChecklist(s(c, 16));
        t.list = s(c, 17);
        t.repeat = s(c, 18);
        t.stage = c.getInt(19);
        t.nag = c.getInt(20) != 0;
        t.email = s(c, 21);
        t.trig = s(c, 22);
        t.places = s(c, 23);
        t.placeOut = !c.isNull(24) && c.getInt(24) != 0;
        t.handlerKind = s(c, 25);
        t.handler = s(c, 26);
        t.hStatus = s(c, 27);
        t.hRef = s(c, 28);
        t.hPhone = s(c, 29);
        return t;
    }

    private static String s(Cursor c, int i) {
        String v = c.getString(i);
        return v == null ? "" : v;
    }

    static List<Task> all(Context c) {
        List<Task> out = new ArrayList<>();
        try (Cursor cur = TicketDb.get(c).getReadableDatabase().query("tasks", COLS, null, null, null, null, null)) {
            while (cur.moveToNext()) out.add(read(cur));
        }
        // Open first (by due date, no date last), then done (newest first).
        java.util.Collections.sort(out, (a, b) -> {
            if (a.isDone() != b.isDone()) return a.isDone() ? 1 : -1;
            if (a.isDone()) return Long.compare(b.doneAt, a.doneAt);
            long da = a.dueAt == 0 ? Long.MAX_VALUE : a.dueAt, db = b.dueAt == 0 ? Long.MAX_VALUE : b.dueAt;
            if (da != db) return Long.compare(da, db);
            return Integer.compare(rank(b.priority), rank(a.priority));
        });
        return out;
    }

    /** The tasks inside a service ticket, oldest first (the order they were added). */
    static List<Task> forTicket(Context c, long ticketId) {
        List<Task> out = new ArrayList<>();
        if (ticketId <= 0) return out;
        try (Cursor cur = TicketDb.get(c).getReadableDatabase().query("tasks", COLS, "ticket_id=?",
                new String[]{String.valueOf(ticketId)}, null, null, "created")) {
            while (cur.moveToNext()) out.add(read(cur));
        }
        return out;
    }

    static int rank(String p) {
        return "High".equals(p) ? 2 : "Low".equals(p) ? 0 : 1;
    }

    static String priorityHe(String p) {
        return PRIORITY_HE[rank(p)];
    }

    static Task load(Context c, long id) {
        try (Cursor cur = TicketDb.get(c).getReadableDatabase().query("tasks", COLS, "_id=?",
                new String[]{String.valueOf(id)}, null, null, null)) {
            return cur.moveToFirst() ? read(cur) : null;
        }
    }

    static void save(Context c, Task t) {
        ContentValues v = new ContentValues();
        v.put("title", t.title);
        v.put("notes", t.notes);
        v.put("priority", t.priority);
        v.put("due_at", t.dueAt);
        v.put("remind", t.remind ? 1 : 0);
        v.put("client", t.client);
        v.put("phone", t.phone);
        v.put("assignee", t.assignee);
        v.put("ticket_id", t.ticketId);
        if (t.created == 0) t.created = System.currentTimeMillis();
        v.put("created", t.created);
        v.put("done_at", t.doneAt);
        v.put("place", t.place);
        v.put("lat", t.lat);
        v.put("lng", t.lng);
        v.put("radius", t.radius);
        v.put("checklist", t.checklistJson());
        v.put("list_name", t.list);
        v.put("repeat_rule", t.repeat);
        v.put("stage", t.stage);
        v.put("nag", t.nag ? 1 : 0);
        v.put("email", t.email);
        v.put("trig", t.trig);
        v.put("places", t.places);
        v.put("place_out", t.placeOut ? 1 : 0);
        v.put("handler_kind", t.handlerKind);
        v.put("handler", t.handler);
        v.put("h_status", t.hStatus);
        v.put("h_ref", t.hRef);
        v.put("h_phone", t.hPhone);
        if (t.id == 0) t.id = TicketDb.get(c).getWritableDatabase().insert("tasks", null, v);
        else TicketDb.get(c).getWritableDatabase().update("tasks", v, "_id=?", new String[]{String.valueOf(t.id)});
        schedule(c, t);
        Geo.sync(c, t);
        if (t.isDone()) try { c.getSystemService(NotificationManager.class).cancel(800000 + (int) t.id); } catch (Exception ignored) { Err.log(ignored); }
        try { Sync.taskChanged(t); } catch (Throwable ignored) { Err.log(ignored); }
        TicketsWidget.updateAll(c);
        TasksWidget.updateAll(c);
    }

    static void delete(Context c, long id) {
        cancel(c, id);
        try { c.getSystemService(NotificationManager.class).cancel(800000 + (int) id); } catch (Exception ignored) { Err.log(ignored); }
        Geo.remove(c, id);
        TicketDb.get(c).getWritableDatabase().delete("tasks", "_id=?", new String[]{String.valueOf(id)});
        try { Sync.taskDeleted(id); } catch (Throwable ignored) { Err.log(ignored); }
    }

    static final String[] REPEAT_KEYS = {"", "d", "wd", "w", "w2", "m", "y"};
    static final String[] REPEAT_HE = {T.t("\u05DC\u05DC\u05D0 \u05D7\u05D6\u05E8\u05D4"), T.t("\u05DB\u05DC \u05D9\u05D5\u05DD"), T.t("\u05DB\u05DC \u05D9\u05D5\u05DD \u05E2\u05D1\u05D5\u05D3\u05D4 (\u05D0'\u2013\u05D4')"), T.t("\u05DB\u05DC \u05E9\u05D1\u05D5\u05E2"), T.t("\u05DB\u05DC \u05E9\u05D1\u05D5\u05E2\u05D9\u05D9\u05DD"), T.t("\u05DB\u05DC \u05D7\u05D5\u05D3\u05E9"), T.t("\u05DB\u05DC \u05E9\u05E0\u05D4")};

    static String repeatHe(String r) {
        for (int i = 0; i < REPEAT_KEYS.length; i++) if (REPEAT_KEYS[i].equals(r)) return REPEAT_HE[i];
        return "";
    }

    /** Next due time after "from" for a repeat rule. */
    static long nextDue(String rule, long from) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(from);
        long now = System.currentTimeMillis();
        do {
            switch (rule) {
                case "d": c.add(Calendar.DAY_OF_MONTH, 1); break;
                case "wd":
                    do { c.add(Calendar.DAY_OF_MONTH, 1); }
                    while (c.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY || c.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY);
                    break;
                case "w": c.add(Calendar.WEEK_OF_YEAR, 1); break;
                case "w2": c.add(Calendar.WEEK_OF_YEAR, 2); break;
                case "m": c.add(Calendar.MONTH, 1); break;
                case "y": c.add(Calendar.YEAR, 1); break;
                default: return 0;
            }
        } while (c.getTimeInMillis() < now);
        return c.getTimeInMillis();
    }

    static void setDone(Context c, long id, boolean done) {
        Task t = load(c, id);
        if (t == null) return;
        boolean wasDone = t.isDone();
        t.doneAt = done ? System.currentTimeMillis() : 0;
        if (done) t.stage = 0;
        save(c, t);
        if (done && !wasDone && !t.repeat.isEmpty()) {
            // A repeating task: open the next one.
            Task n = load(c, id);
            n.id = 0;
            n.doneAt = 0;
            n.created = 0;
            n.ticketId = 0;
            n.dueAt = nextDue(t.repeat, t.dueAt > 0 ? t.dueAt : System.currentTimeMillis());
            for (Check k : n.items) k.done = false;
            save(c, n);
            t.repeat = "";
            save(c, t);
        }
        try { c.getSystemService(NotificationManager.class).cancel(800000 + (int) id); } catch (Exception ignored) { Err.log(ignored); }
    }

    /**
     * The launcher badge counts the app's notifications in the shade, not open tasks. Removes the ones that are no
     * longer relevant: reminders of tasks that were closed or deleted (also from the cloud / another device),
     * follow-ups of closed tickets, and the morning summary / backup notices (seen once the app is opened).
     */
    static void clearStale(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            for (android.service.notification.StatusBarNotification sb : nm.getActiveNotifications()) {
                int id = sb.getId();
                boolean drop = false;
                if (id == 9988 || id == 9987 || id == 9997) drop = true;
                else if (id >= 800000 && id < 900000) {
                    Task t = load(c, id - 800000);
                    drop = t == null || t.isDone();
                } else if (id > 50000 && id < 80000 && "followups".equals(sb.getNotification().getChannelId())) {
                    TicketDb.Ticket k = TicketDb.get(c).load(id - 50000);
                    drop = k == null || !k.isOpen();
                }
                if (drop) nm.cancel(sb.getTag(), id);
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static int openCount(Context c) {
        int n = 0;
        for (Task t : all(c)) if (!t.isDone()) n++;
        return n;
    }

    // ------------------------------------------------------------------ reminders

    private static PendingIntent remindIntent(Context c, long id) {
        Intent i = new Intent(c, FollowupReceiver.class).setAction(ACTION_REMIND).putExtra(EXTRA_ID, id);
        return PendingIntent.getBroadcast(c, 800000 + (int) id, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void schedule(Context c, Task t) {
        try {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            PendingIntent pi = remindIntent(c, t.id);
            am.cancel(pi);
            if (!t.isDone() && t.remind && t.dueAt > System.currentTimeMillis())
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.dueAt, pi);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static void cancel(Context c, long id) {
        try { c.getSystemService(AlarmManager.class).cancel(remindIntent(c, id)); } catch (Exception ignored) { Err.log(ignored); }
    }

    static void rescheduleAll(Context c) {
        for (Task t : all(c)) {
            schedule(c, t);
            Geo.sync(c, t);
        }
    }

    /** Receiver entry point for the reminder / done / snooze actions. */
    static void onReceive(Context c, Intent intent) {
        long id = intent.getLongExtra(EXTRA_ID, 0);
        String a = intent.getAction();
        if (ACTION_DONE.equals(a)) {
            setDone(c, id, true);
            return;
        }
        Task t = load(c, id);
        if (t == null || t.isDone()) return;
        if (ACTION_SNOOZE.equals(a)) {
            long ms = intent.getLongExtra("ms", AlarmManager.INTERVAL_HOUR);
            t.dueAt = System.currentTimeMillis() + ms;
            save(c, t);
            try { c.getSystemService(NotificationManager.class).cancel(800000 + (int) id); } catch (Exception ignored) { Err.log(ignored); }
            return;
        }
        notify(c, t);
        if (t.nag) {
            // Keep reminding every hour until it is done.
            try {
                c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                        System.currentTimeMillis() + AlarmManager.INTERVAL_HOUR, remindIntent(c, t.id));
            } catch (Exception ignored) { Err.log(ignored); }
        }
    }

    static void notify(Context c, Task t) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("tasks", T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), NotificationManager.IMPORTANCE_HIGH));
        int nid = 800000 + (int) t.id;
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent open = new Intent(c, TasksActivity.class).putExtra(EXTRA_ID, t.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Intent done = new Intent(c, FollowupReceiver.class).setAction(ACTION_DONE).putExtra(EXTRA_ID, t.id);
        Intent snooze = new Intent(c, FollowupReceiver.class).setAction(ACTION_SNOOZE).putExtra(EXTRA_ID, t.id);
        String sub = (t.client.isEmpty() ? "" : t.client + " \u2022 ") + (t.notes.isEmpty() ? "" : t.notes);
        Notification.Builder nb = new Notification.Builder(c, "tasks")
                .setSmallIcon(android.R.drawable.ic_menu_today)
                .setContentTitle(("High".equals(t.priority) ? "\uD83D\uDD34 " : "\u2705 ") + t.title)
                .setContentText(sub.isEmpty() ? T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DE\u05E9\u05D9\u05DE\u05D4") : sub)
                .setStyle(new Notification.BigTextStyle().bigText(sub.isEmpty() ? T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DE\u05E9\u05D9\u05DE\u05D4") : sub))
                .setContentIntent(PendingIntent.getActivity(c, nid, open, flags))
                .addAction(new Notification.Action.Builder(null, T.t("\u2714 \u05D1\u05D5\u05E6\u05E2"), PendingIntent.getBroadcast(c, nid + 1, done, flags)).build())
                .addAction(!t.phone.isEmpty() ? null : new Notification.Action.Builder(null, T.t("\u23F0 \u05E2\u05D5\u05D3 \u05E9\u05E2\u05D4"), PendingIntent.getBroadcast(c, nid + 2, snooze, flags)).build())
                .addAction(new Notification.Action.Builder(null, T.t("\uD83D\uDCC6 \u05D3\u05D7\u05D4\u2026"), PendingIntent.getActivity(c, nid + 4,
                        new Intent(c, TasksActivity.class).putExtra("snooze", t.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)).build())
                .setAutoCancel(true)
                .addAction(t.phone.isEmpty() ? null : new Notification.Action.Builder(null, T.t("\uD83D\uDCDE \u05D7\u05D9\u05D9\u05D2"),
                        PendingIntent.getActivity(c, nid + 3, new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + t.phone))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)).build());
        nm.notify(nid, Car.build(c, nb, nid, t.title, sub, "k:" + t.id));
    }
}
