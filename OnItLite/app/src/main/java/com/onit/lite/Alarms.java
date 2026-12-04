package com.onit.lite;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/** Exact alarms for task due times and reminders (they survive reboot through BootReceiver). */
final class Alarms {
    static final String[] REPEATS = {"", "d", "w", "m", "y"};
    static final String[] REPEAT_HE = {"\u05DC\u05DC\u05D0 \u05D7\u05D6\u05E8\u05D4", "\u05DB\u05DC \u05D9\u05D5\u05DD", "\u05DB\u05DC \u05E9\u05D1\u05D5\u05E2", "\u05DB\u05DC \u05D7\u05D5\u05D3\u05E9", "\u05DB\u05DC \u05E9\u05E0\u05D4"};
    private static final int SNOOZE_BASE = 1000000;

    private Alarms() { }

    static int code(String kind, int id) { return id * 2 + (Store.REMS.equals(kind) ? 1 : 0); }

    static long timeOf(String kind, JSONObject o) {
        if (Store.TASKS.equals(kind)) return o.optBoolean("alarm", true) ? o.optLong("due") : 0;
        if (Store.REMS.equals(kind)) return o.optLong("at");
        return 0;
    }

    private static PendingIntent pi(Context c, String kind, int id, boolean snooze) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(AlarmReceiver.FIRE)
                .putExtra("kind", kind).putExtra("id", id).putExtra("snz", snooze);
        return PendingIntent.getBroadcast(c, code(kind, id) + (snooze ? SNOOZE_BASE : 0), i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** (Re)schedule one item: cancels and sets again when it is open and in the future. */
    static void set(Context c, String kind, JSONObject o) {
        int id = o.optInt("id");
        cancel(c, kind, id);
        if (o.optBoolean("done")) return;
        long t = timeOf(kind, o);
        if (t <= System.currentTimeMillis()) return;
        exact(c, t, pi(c, kind, id, false));
    }

    static void snooze(Context c, String kind, int id, long t) { exact(c, t, pi(c, kind, id, true)); }

    static void cancel(Context c, String kind, int id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(pi(c, kind, id, false));
        am.cancel(pi(c, kind, id, true));
    }

    private static void exact(Context c, long t, PendingIntent p) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
            else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p);
        }
    }

    static void all(Context c) {
        for (String k : new String[]{Store.TASKS, Store.REMS}) {
            JSONArray a = Store.arr(c, k);
            boolean changed = false;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                // a repeating reminder that was missed while the phone was off moves to its next time
                if (Store.REMS.equals(k) && !o.optBoolean("done") && !o.optString("rep").isEmpty()
                        && o.optLong("at") > 0 && o.optLong("at") <= System.currentTimeMillis()) {
                    Store.put(o, "at", next(o.optLong("at"), o.optString("rep")));
                    changed = true;
                }
                set(c, k, o);
            }
            if (changed) Store.save(c);
        }
    }

    /** The next time after now for a repeat rule. */
    static long next(long at, String rep) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(at);
        long now = System.currentTimeMillis();
        int guard = 0;
        while (cal.getTimeInMillis() <= now && guard++ < 5000) {
            switch (rep) {
                case "d": cal.add(Calendar.DAY_OF_YEAR, 1); break;
                case "w": cal.add(Calendar.WEEK_OF_YEAR, 1); break;
                case "m": cal.add(Calendar.MONTH, 1); break;
                case "y": cal.add(Calendar.YEAR, 1); break;
                default: return at;
            }
        }
        return cal.getTimeInMillis();
    }

    static String repeatName(String rep) {
        for (int i = 0; i < REPEATS.length; i++) if (REPEATS[i].equals(rep)) return REPEAT_HE[i];
        return "";
    }
}
