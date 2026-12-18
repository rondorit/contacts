package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The On IT calendar and the other calendars: events of the chosen calendars (Gmail, Outlook, Samsung, the phone's own,
 * and Outlook directly) shown in the On IT calendar with their source, opened there to change; and On IT's meetings
 * copied into several chosen calendars.
 */
final class CalSync {
    private CalSync() { }

    static final String SHOW_OFF = "calsync_show_off", SHOW_OL = "calsync_show_ol", PUSH = "calsync_push";

    static Set<String> set(Context c, String key) {
        Set<String> s = new HashSet<>();
        for (String x : CallLogger.prefs(c).getString(key, "").split(",")) if (!x.trim().isEmpty()) s.add(x.trim());
        return s;
    }

    /** The calendars On IT's meetings are copied into (empty = the one calendar of the older setting). */
    static List<Long> pushTargets(Context c) {
        List<Long> out = new ArrayList<>();
        for (String x : set(c, PUSH)) try { out.add(Long.parseLong(x)); } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    private static boolean canRead(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    /** Events of the shown calendars between from and to (off the UI thread for Outlook): [{k, id, ev, start, end, title, loc, src, link}]. */
    static JSONArray external(Context c, long from, long to) {
        JSONArray out = new JSONArray();
        Set<String> seen = new HashSet<>();
        // events that are On IT meetings already (invitations opened as meetings)
        Set<Long> asMeetings = new HashSet<>();
        JSONArray ms = MeetingsActivity.Store.all(c);
        for (int i = 0; i < ms.length(); i++) {
            JSONObject m = ms.optJSONObject(i);
            if (m != null && m.optLong("calEv") > 0) asMeetings.add(m.optLong("calEv"));
            if (m != null) seen.add(norm(m.optString("title")) + "@" + m.optLong("start"));
        }
        if (canRead(c)) {
            Set<String> off = set(c, SHOW_OFF);
            java.util.Map<String, String> labels = RouteDay.calendarLabels(c);
            Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(b, from);
            ContentUris.appendId(b, to);
            String[] cols = {CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                    CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.DESCRIPTION, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_ID};
            try (Cursor q = c.getContentResolver().query(b.build(), cols, null, null, CalendarContract.Instances.BEGIN)) {
                while (q != null && q.moveToNext()) {
                    long ev = q.getLong(0);
                    String title = q.getString(1) == null ? "" : q.getString(1), desc = q.getString(5) == null ? "" : q.getString(5);
                    String cal = String.valueOf(q.getLong(7));
                    if (off.contains(cal) || asMeetings.contains(ev)) continue;
                    if (desc.trim().endsWith("On IT") || title.startsWith("📅 ") || title.startsWith("📞")) continue;   // On IT's own copies
                    long s = q.getLong(2), e = q.getLong(3);
                    String k = norm(title) + "@" + s;
                    if (!seen.add(k)) continue;
                    out.put(new JSONObject().put("k", "cal").put("id", "c" + ev + "_" + s).put("ev", ev).put("start", s).put("end", e).put("allDay", q.getInt(6) == 1)
                            .put("title", title).put("loc", q.getString(4) == null ? "" : q.getString(4)).put("src", labels.containsKey(cal) ? labels.get(cal) : "יומן"));
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        if (CallLogger.prefs(c).getBoolean(SHOW_OL, true) && OutlookMail.calendarOn(c) && android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            try {
                JSONArray ev = OutlookMail.events(c, from, to);
                for (int i = 0; i < ev.length(); i++) {
                    JSONObject o = ev.getJSONObject(i);
                    String k = norm(o.optString("title")) + "@" + o.optLong("start");
                    if (!seen.add(k)) continue;   // also in a phone calendar (Outlook synced to the phone)
                    out.put(new JSONObject().put("k", "ol").put("id", "o" + Math.abs(o.optString("id").hashCode())).put("start", o.optLong("start")).put("end", o.optLong("end"))
                            .put("title", o.optString("title")).put("loc", o.optString("loc")).put("link", o.optString("link"))
                            .put("src", "Outlook · " + CallLogger.prefs(c).getString("ol_user", "")));
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        return out;
    }

    private static String norm(String s) {
        return s == null ? "" : s.replaceAll("[^\\p{L}\\p{N}]+", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** Opens an outside event where it lives, to change it there. */
    static void open(Activity a, JSONObject x) {
        try {
            Intent i;
            if ("ol".equals(x.optString("k"))) {
                i = !x.optString("link").isEmpty() ? new Intent(Intent.ACTION_VIEW, Uri.parse(x.optString("link")))
                        : a.getPackageManager().getLaunchIntentForPackage("com.microsoft.office.outlook");
                if (i == null) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://outlook.office.com/calendar/"));
            } else {
                i = new Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, x.optLong("ev")))
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, x.optLong("start")).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, x.optLong("end"));
            }
            a.startActivity(i);
        } catch (Exception e) {
            android.widget.Toast.makeText(a, T.t("לא ניתן לפתוח: ") + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** The settings: which calendars are shown in On IT, and which get copies of On IT's meetings. */
    static void choose(final Activity a, final Runnable after) {
        if (!canRead(a)) {
            a.requestPermissions(new String[]{Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR}, 83);
            return;
        }
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(Ui.dp(a, 18), Ui.dp(a, 6), Ui.dp(a, 18), 0);
        final List<String> ids = new ArrayList<>(), names = new ArrayList<>();
        final List<Boolean> writable = new ArrayList<>();
        String[] cols = {CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL};
        try (Cursor q = a.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI, cols, CalendarContract.Calendars.VISIBLE + "=1", null, CalendarContract.Calendars.ACCOUNT_NAME)) {
            while (q != null && q.moveToNext()) {
                ids.add(String.valueOf(q.getLong(0)));
                names.add(RouteDay.calLabel(q.getString(3), q.getString(2), q.getString(1)));
                writable.add(q.getInt(4) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        Set<String> off = set(a, SHOW_OFF), push = set(a, PUSH);
        long legacy = CallLogger.prefs(a).getLong(CallLogger.KEY_CAL_ID, 0);
        if (push.isEmpty() && legacy > 0) push.add(String.valueOf(legacy));

        f.addView(head(a, "📥 " + T.t("להציג ביומן On IT")));
        final List<CheckBox> show = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) show.add(check(a, f, names.get(i), !off.contains(ids.get(i))));
        CheckBox ol = null;
        if (OutlookMail.calendarOn(a)) ol = check(a, f, "Outlook · " + CallLogger.prefs(a).getString("ol_user", "") + " (" + T.t("ישירות") + ")",
                CallLogger.prefs(a).getBoolean(SHOW_OL, true));
        f.addView(head(a, "📤 " + T.t("להעתיק אליהם פגישות של On IT")));
        final List<CheckBox> to = new ArrayList<>();
        final List<String> toIds = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            if (!writable.get(i)) continue;
            toIds.add(ids.get(i));
            to.add(check(a, f, names.get(i), push.contains(ids.get(i))));
        }
        TextView note = Ui.text(a, T.t("יומן של חשבון Google או Outlook בטלפון מסתנכרן לבד ל-Gmail / Outlook. אירוע שמופיע בשני יומנים מוצג פעם אחת."), 11, Theme.TEXT_TERTIARY, false);
        note.setPadding(0, Ui.dp(a, 8), 0, 0);
        f.addView(note);
        final CheckBox olF = ol;
        ScrollView sv = new ScrollView(a);
        sv.addView(f);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        new AlertDialog.Builder(a).setTitle("🗂️ " + T.t("יומנים מחוברים")).setView(sv)
                .setPositiveButton(T.t("שמור"), (d, w) -> {
                    StringBuilder so = new StringBuilder(), pu = new StringBuilder();
                    for (int i = 0; i < ids.size(); i++) if (!show.get(i).isChecked()) so.append(so.length() > 0 ? "," : "").append(ids.get(i));
                    for (int i = 0; i < toIds.size(); i++) if (to.get(i).isChecked()) pu.append(pu.length() > 0 ? "," : "").append(toIds.get(i));
                    android.content.SharedPreferences.Editor e = CallLogger.prefs(a).edit().putString(SHOW_OFF, so.toString()).putString(PUSH, pu.toString());
                    if (olF != null) e.putBoolean(SHOW_OL, olF.isChecked());
                    e.apply();
                    // copy every meeting to the calendars chosen now
                    new Thread(() -> {
                        JSONArray all = MeetingsActivity.Store.all(a);
                        for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null) MeetingsActivity.Store.phone(a, all.optJSONObject(i));
                    }).start();
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("ביטול"), null).show();
    }

    private static TextView head(Activity a, String s) {
        TextView t = Ui.text(a, s, 14, Theme.CALL_FG, true);
        t.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 2));
        return t;
    }

    private static CheckBox check(Activity a, LinearLayout f, String text, boolean on) {
        CheckBox b = new CheckBox(a);
        b.setText(text);
        b.setTextColor(Theme.TEXT_PRIMARY);
        b.setChecked(on);
        f.addView(b);
        return b;
    }
}
