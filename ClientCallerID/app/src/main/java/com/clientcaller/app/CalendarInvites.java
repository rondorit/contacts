package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.CalendarContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Meeting invitations that reach me (Gmail / Google Calendar, Outlook / Exchange): they land in the phone's calendar,
 * and a new one becomes an On IT meeting with its details and a notes template (agenda, notes, decisions, follow-ups).
 * Watched by a content-triggered job on the calendar (also when the app is closed). An invitation = an event whose
 * organiser is not the calendar's owner. Later changes of time / place / cancellation update the meeting.
 * The meetings are kept on this phone only unless the user chose to share them with the team ("priv").
 */
final class CalendarInvites {
    private CalendarInvites() { }

    static final String ON = "inv_import", SHARE = "inv_share", SEEN = "inv_seen", INIT = "inv_init";
    private static final int JOB = 47111;
    private static final String CH = "invites";

    static boolean on(Context c) { return CallLogger.prefs(c).getBoolean(ON, true); }

    static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    /** Watches the calendar (again after every run; also from App start). */
    static void schedule(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            if (!on(c) || !allowed(c)) { js.cancel(JOB); return; }
            JobInfo ji = new JobInfo.Builder(JOB, new ComponentName(c, Job.class))
                    .addTriggerContentUri(new JobInfo.TriggerContentUri(CalendarContract.Events.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                    .setTriggerContentUpdateDelay(8000)
                    .setTriggerContentMaxDelay(120000)
                    .build();
            js.schedule(ji);
        } catch (Throwable ignored) { Err.log(ignored); }
    }

    public static class Job extends JobService {
        @Override
        public boolean onStartJob(final JobParameters p) {
            new Thread(() -> {
                try { scan(getApplicationContext()); } catch (Throwable ignored) { Err.log(ignored); }
                jobFinished(p, false);
                schedule(getApplicationContext());
            }).start();
            return true;
        }

        @Override
        public boolean onStopJob(JobParameters p) { return true; }
    }

    private static String source(String accType, String calName) {
        String t = accType == null ? "" : accType.toLowerCase(Locale.ROOT);
        if (t.contains("google")) return "Gmail";
        if (t.contains("outlook") || t.contains("exchange") || t.contains("microsoft") || t.contains("eas")) return "Outlook";
        return calName == null || calName.isEmpty() ? T.t("\u05D4\u05D9\u05D5\u05DE\u05DF") : calName;
    }

    private static String clean(String html) {
        if (html == null) return "";
        // style / head / script blocks first (Gmail and Outlook put whole style sheets into the description), also when escaped
        String s = noCss(html);
        s = s.replaceAll("(?i)<br\\s*/?>|</p>|</div>|</li>|</tr>|</h\\d>", "\n").replaceAll("<[^>]+>", "")
                .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'");
        s = noCss(s).replaceAll("<[^>]+>", "");
        s = s.replaceAll("[ \\t\\u00A0]+", " ").replaceAll("(?m)^ +| +$", "").replaceAll("\\n\\s*\\n\\s*\\n+", "\n\n").trim();
        // the long Teams / Meet footer ("Join on your computer\u2026", dial-in numbers) adds nothing to the notes
        s = s.replaceAll("(?s)_{8,}.*$", "").trim();
        return s.length() > 1500 ? s.substring(0, 1500) + "\u2026" : s;
    }

    /** Removes style sheets: style / head / script / comment blocks and bare CSS rules ("@font-face {...}", "p.x {a: b;}"). */
    static String noCss(String s) {
        if (s == null) return "";
        s = s.replaceAll("(?is)<(style|head|script)[^>]*>.*?</\\1\\s*>", "\n").replaceAll("(?s)<!--.*?-->", "")
                .replaceAll("(?is)&lt;(style|head|script)\\b.*?&lt;/\\1\\s*&gt;", "\n");
        s = s.replaceAll("(?s)@(?:font-face|media|import|charset|page)[^{};]*(?:\\{(?:[^{}]|\\{[^{}]*\\})*\\}|;)", "");
        s = s.replaceAll("(?s)[^{}\\n]{0,200}\\{[^{}]*?[\\w-]+\\s*:[^{}]*\\}", "");
        // the tail of a rule that was cut ("serif;}") and stray braces
        s = s.replaceAll("[^\\n{}]{0,200};\\s*\\}", "").replaceAll("(?m)^\\s*[{}]+\\s*$", "");
        return s;
    }

    /** Notes of meetings imported before the style-sheet cleanup: cleaned once. */
    static void fixOldNotes(Context c) {
        try {
            JSONArray a = MeetingsActivity.Store.all(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject m = a.getJSONObject(i);
                String n = m.optString("notes");
                if (!(n.contains("font-face") || n.contains("font-family") || n.contains("<style") || n.contains("{"))) continue;
                String k = noCss(n).replaceAll("\\n\\s*\\n\\s*\\n+", "\n\n").trim();
                if (k.equals(n)) continue;
                m.put("notes", k).put("updated", System.currentTimeMillis());
                MeetingsActivity.Store.save(c, m.toString());
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static String link(String text) {
        Matcher m = Pattern.compile("https://(?:teams\\.microsoft\\.com|teams\\.live\\.com|meet\\.google\\.com|[\\w.-]*zoom\\.us|[\\w.-]*webex\\.com)/[^\\s<>\"')]+").matcher(text == null ? "" : text);
        return m.find() ? m.group() : "";
    }

    /** Looks for new / changed invitations in the phone's calendar. */
    static synchronized void scan(Context c) {
        if (!on(c) || !allowed(c)) return;
        SharedPreferences pr = CallLogger.prefs(c);
        JSONObject seen;
        try { seen = new JSONObject(pr.getString(SEEN, "{}")); } catch (Exception e) { seen = new JSONObject(); }
        boolean first = !pr.getBoolean(INIT, false);
        if (!pr.getBoolean("inv_css_fix", false)) { fixOldNotes(c); pr.edit().putBoolean("inv_css_fix", true).apply(); }
        boolean changed = dedupe(c, seen);
        long now = System.currentTimeMillis();
        ContentResolver cr = c.getContentResolver();
        String[] proj = {CalendarContract.Events._ID, CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND,
                CalendarContract.Events.EVENT_LOCATION, CalendarContract.Events.DESCRIPTION, CalendarContract.Events.ORGANIZER,
                CalendarContract.Events.OWNER_ACCOUNT, CalendarContract.Events.ACCOUNT_NAME, CalendarContract.Events.ACCOUNT_TYPE,
                CalendarContract.Events.CALENDAR_DISPLAY_NAME, CalendarContract.Events.HAS_ATTENDEE_DATA,
                CalendarContract.Events.SELF_ATTENDEE_STATUS, CalendarContract.Events.STATUS, CalendarContract.Events.UID_2445};
        String sel = CalendarContract.Events.DTSTART + ">=? AND " + CalendarContract.Events.DTSTART + "<=? AND " + CalendarContract.Events.DELETED + "=0";
        String[] args = {String.valueOf(now - 2 * 3600000L), String.valueOf(now + 180L * 86400000L)};
        try (Cursor q = cr.query(CalendarContract.Events.CONTENT_URI, proj, sel, args, null)) {
            if (q == null) return;
            while (q.moveToNext()) {
                long ev = q.getLong(0);
                String title = q.getString(1) == null ? "" : q.getString(1);
                String org = q.getString(6) == null ? "" : q.getString(6).trim();
                String owner = q.getString(7) == null ? "" : q.getString(7).trim(), acc = q.getString(8) == null ? "" : q.getString(8).trim();
                if (title.startsWith("\uD83D\uDCC5 ") || title.startsWith("\uD83D\uDCDE")) continue;      // written by On IT
                if (org.isEmpty() || org.equalsIgnoreCase(owner) || org.equalsIgnoreCase(acc) || q.getInt(11) != 1) continue;   // not an invitation
                String uid = q.getString(14) == null ? "" : q.getString(14);
                String key = acc + "|" + (uid.isEmpty() ? String.valueOf(ev) : uid);
                long start = q.getLong(2), end = q.isNull(3) ? start + 3600000L : q.getLong(3);
                String loc = q.getString(4) == null ? "" : q.getString(4).trim();
                boolean cancelled = q.getInt(13) == CalendarContract.Events.STATUS_CANCELED;
                boolean declined = q.getInt(12) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED;
                JSONObject known = seen.optJSONObject(key);
                if (first) {   // the invitations already in the calendar when this starts: not opened, only remembered
                    try { seen.put(key, new JSONObject().put("ev", ev).put("st", start).put("en", end).put("loc", loc).put("x", cancelled)); } catch (Exception ignored) { Err.log(ignored); }
                    changed = true;
                    continue;
                }
                if (known == null) {
                    if (cancelled || declined) continue;
                    // the same invitation from another calendar (the mailbox as Gmail and as Outlook) or a new copy of the event: one meeting
                    String mid = InviteDedup.find(MeetingsActivity.Store.all(c), title, start, end);
                    if (mid == null) mid = open(c, ev, title, start, end, loc, q.getString(5), org, source(q.getString(9), q.getString(10)) + (acc.contains("@") ? " \u00B7 " + acc : ""));
                    try { seen.put(key, new JSONObject().put("ev", ev).put("m", mid).put("st", start).put("en", end).put("loc", loc).put("x", false)); } catch (Exception ignored) { Err.log(ignored); }
                    changed = true;
                } else if (!known.optString("m").isEmpty() && (known.optLong("st") != start || known.optLong("en") != end
                        || !known.optString("loc").equals(loc) || known.optBoolean("x") != cancelled)) {
                    update(c, known.optString("m"), title, start, end, loc, cancelled);
                    try { known.put("st", start).put("en", end).put("loc", loc).put("x", cancelled); } catch (Exception ignored) { Err.log(ignored); }
                    changed = true;
                }
            }
        } catch (Exception ignored) { Err.log(ignored); }
        if (changed || first) pr.edit().putString(SEEN, seen.toString()).putBoolean(INIT, true).apply();
    }

    /** Meetings that were opened more than once for one invitation: one stays (see InviteDedup), the calendar keys follow it. */
    private static boolean dedupe(Context c, JSONObject seen) {
        try {
            java.util.Map<String, String> x = InviteDedup.extras(MeetingsActivity.Store.all(c));
            if (x.isEmpty()) return false;
            for (java.util.Iterator<String> it = seen.keys(); it.hasNext(); ) {
                JSONObject k = seen.optJSONObject(it.next());
                if (k != null && x.containsKey(k.optString("m"))) k.put("m", x.get(k.optString("m")));
            }
            for (String id : x.keySet()) {
                MeetingsActivity.Store.remove(c, id);
                c.getSystemService(NotificationManager.class).cancel(id.hashCode());
            }
            return true;
        } catch (Exception e) { Err.log(e); }
        return false;
    }

    /** The invitations that were already in the calendar (remembered, not opened): open the ones of the next days too. */
    static void openExisting(Context c, int days) {
        SharedPreferences pr = CallLogger.prefs(c);
        try {
            JSONObject seen = new JSONObject(pr.getString(SEEN, "{}")), keep = new JSONObject();
            long until = System.currentTimeMillis() + days * 86400000L;
            for (java.util.Iterator<String> it = seen.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONObject x = seen.optJSONObject(k);
                if (x != null && x.optString("m").isEmpty() && x.optLong("st") <= until) continue;   // forget it: the scan opens it
                keep.put(k, x);
            }
            pr.edit().putString(SEEN, keep.toString()).putBoolean(INIT, true).apply();
        } catch (Exception ignored) { Err.log(ignored); }
        scan(c);
    }

    private static String attendees(ContentResolver cr, long ev, String org) {
        StringBuilder s = new StringBuilder();
        try (Cursor a = CalendarContract.Attendees.query(cr, ev, new String[]{CalendarContract.Attendees.ATTENDEE_NAME, CalendarContract.Attendees.ATTENDEE_EMAIL})) {
            while (a != null && a.moveToNext() && s.length() < 600) {
                String n = a.getString(0) == null ? "" : a.getString(0).trim(), e = a.getString(1) == null ? "" : a.getString(1).trim();
                if (e.equalsIgnoreCase(org)) continue;
                String who = n.isEmpty() ? e : n;
                if (who.isEmpty()) continue;
                s.append(s.length() == 0 ? "" : ", ").append(who);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return s.toString();
    }

    /** A new On IT meeting from the invitation, with the notes template; a notification opens it. */
    private static String open(Context c, long ev, String title, long start, long end, String loc, String desc, String org, String src) {
        String id = "m" + Long.toString(System.currentTimeMillis(), 36) + Long.toString(ev % 1296, 36);
        String guests = attendees(c.getContentResolver(), ev, org);
        String body = clean(desc), url = link(desc);
        StringBuilder n = new StringBuilder();
        n.append("\uD83D\uDCE8 ").append(T.t("\u05D6\u05D9\u05DE\u05D5\u05DF \u05DE")).append(src).append(": ").append(org).append("\n");
        if (!url.isEmpty()) n.append("\uD83D\uDD17 ").append(url).append("\n");
        if (!body.isEmpty()) n.append("\n\uD83D\uDCCB ").append(T.t("\u05E2\u05DC \u05E1\u05D3\u05E8 \u05D4\u05D9\u05D5\u05DD:")).append("\n").append(body).append("\n");
        n.append("\n\uD83D\uDCDD ").append(T.t("\u05D4\u05E2\u05E8\u05D5\u05EA \u05DC\u05E4\u05D2\u05D9\u05E9\u05D4:")).append("\n\u2022 \n")
                .append("\n\u2705 ").append(T.t("\u05D4\u05D7\u05DC\u05D8\u05D5\u05EA:")).append("\n\u2022 \n")
                .append("\n\uD83D\uDCCC ").append(T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05DE\u05E9\u05DA (\u05DE\u05D9 / \u05DE\u05D4 / \u05E2\u05D3 \u05DE\u05EA\u05D9):")).append("\n\u2022 ");
        try {
            JSONObject m = new JSONObject().put("id", id).put("title", title.isEmpty() ? T.t("\u05E4\u05D2\u05D9\u05E9\u05D4") : title).put("start", start).put("end", end)
                    .put("place", loc).put("address", "").put("lat", 0).put("lng", 0).put("phone", "").put("client", "").put("who", new JSONArray())
                    .put("guests", guests).put("notes", n.toString()).put("remind", 30).put("calEv", ev).put("from", src)
                    .put("priv", !CallLogger.prefs(c).getBoolean(SHARE, false))
                    .put("by", Cloud.user() == null ? "" : Cloud.user().getUid()).put("created", System.currentTimeMillis()).put("updated", System.currentTimeMillis());
            MeetingsActivity.Store.save(c, m.toString());
        } catch (Exception ignored) { Err.log(ignored); }
        notify(c, id, "\uD83D\uDCE8 " + T.t("\u05D6\u05D9\u05DE\u05D5\u05DF \u05D7\u05D3\u05E9 \u05E0\u05E4\u05EA\u05D7 \u05DB\u05E4\u05D2\u05D9\u05E9\u05D4"), title + " \u00B7 " + new SimpleDateFormat("EEE dd/MM HH:mm", Locale.getDefault()).format(new Date(start)) + " \u00B7 " + src);
        return id;
    }

    private static void update(Context c, String mid, String title, long start, long end, String loc, boolean cancelled) {
        try {
            JSONArray all = MeetingsActivity.Store.all(c);
            for (int i = 0; i < all.length(); i++) {
                JSONObject m = all.getJSONObject(i);
                if (!mid.equals(m.optString("id"))) continue;
                String t = m.optString("title").replaceFirst("^\u274C ", "");
                m.put("title", cancelled ? "\u274C " + t : t).put("start", start).put("end", end).put("place", loc).put("updated", System.currentTimeMillis());
                MeetingsActivity.Store.save(c, m.toString());
                notify(c, mid, cancelled ? "\u274C " + T.t("\u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D1\u05D5\u05D8\u05DC\u05D4") : "\uD83D\uDD04 " + T.t("\u05D4\u05D6\u05D9\u05DE\u05D5\u05DF \u05E2\u05D5\u05D3\u05DB\u05DF"),
                        t + " \u00B7 " + new SimpleDateFormat("EEE dd/MM HH:mm", Locale.getDefault()).format(new Date(start)));
                return;
            }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static void notify(Context c, String mid, String title, String text) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel(CH) == null)
                nm.createNotificationChannel(new NotificationChannel(CH, T.t("\u05D6\u05D9\u05DE\u05D5\u05E0\u05D9\u05DD \u05DC\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"), NotificationManager.IMPORTANCE_DEFAULT));
            Intent i = new Intent(c, MeetingsActivity.class).putExtra("show", mid).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            Notification n = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_menu_my_calendar)
                    .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, mid.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build();
            nm.notify(mid.hashCode(), n);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Settings: on / off, share with the team, and the calendar permission. */
    static void settings(final Activity a, final Runnable done) {
        final SharedPreferences pr = CallLogger.prefs(a);
        String[] items = {
                (on(a) ? "\u2705 " : "\u2B1C ") + T.t("\u05D6\u05D9\u05DE\u05D5\u05DF \u05D7\u05D3\u05E9 \u05DE-Gmail / Outlook \u05E0\u05E4\u05EA\u05D7 \u05DB\u05E4\u05D2\u05D9\u05E9\u05D4 \u05E2\u05DD \u05D4\u05E2\u05E8\u05D5\u05EA"),
                (pr.getBoolean(SHARE, false) ? "\u2705 " : "\u2B1C ") + T.t("\u05DC\u05E9\u05EA\u05E3 \u05D0\u05EA \u05D4\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D0\u05DC\u05D4 \u05E2\u05DD \u05D4\u05E6\u05D5\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF (\u05D0\u05D7\u05E8\u05EA \u2013 \u05E8\u05E7 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4)"),
                "\uD83D\uDD04 " + T.t("\u05DC\u05D1\u05D3\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"),
                "\uD83D\uDCE5 " + T.t("\u05DC\u05E4\u05EA\u05D5\u05D7 \u05D2\u05DD \u05D0\u05EA \u05D4\u05D6\u05D9\u05DE\u05D5\u05E0\u05D9\u05DD \u05E9\u05DB\u05D1\u05E8 \u05D1\u05D9\u05D5\u05DE\u05DF \u05DC\u05E9\u05D1\u05D5\u05E2 \u05D4\u05E7\u05E8\u05D5\u05D1"),
                (MeetRec.prompt(a) ? "\u2705 " : "\u2B1C ") + T.t("\u05D1\u05EA\u05D7\u05D9\u05DC\u05EA \u05DB\u05DC \u05E4\u05D2\u05D9\u05E9\u05D4: \u05D4\u05EA\u05E8\u05D0\u05D4 \"\uD83C\uDF99\uFE0F \u05D4\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D4\u05D7\u05DC\u05D4 \u2013 \u05D4\u05E7\u05DC\u05D8\" (\u05D4\u05E7\u05DC\u05D8\u05D4, \u05EA\u05DE\u05DC\u05D5\u05DC \u05D5\u05E1\u05D9\u05DB\u05D5\u05DD)")};
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCE8 " + T.t("\u05D6\u05D9\u05DE\u05D5\u05E0\u05D9\u05DD \u05D5\u05D4\u05E7\u05DC\u05D8\u05EA \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"))
                .setMessage(allowed(a) ? T.t("\u05D4\u05D6\u05D9\u05DE\u05D5\u05E0\u05D9\u05DD \u05DE\u05D2\u05D9\u05E2\u05D9\u05DD \u05DE\u05D4\u05D9\u05D5\u05DE\u05DF \u05E9\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF: \u05D1-Outlook \u05E6\u05E8\u05D9\u05DA \u05DC\u05D4\u05E4\u05E2\u05D9\u05DC \"\u05E1\u05E0\u05DB\u05E8\u05D5\u05DF \u05D9\u05D5\u05DE\u05E0\u05D9\u05DD\", \u05D5\u05D1-Gmail \u05D4\u05DD \u05E0\u05DB\u05E0\u05E1\u05D9\u05DD \u05DC\u05D9\u05D5\u05DE\u05DF Google \u05DC\u05D1\u05D3.")
                        : "\u26A0\uFE0F " + T.t("\u05E6\u05E8\u05D9\u05DA \u05D4\u05E8\u05E9\u05D0\u05EA \u05E7\u05E8\u05D9\u05D0\u05EA \u05D9\u05D5\u05DE\u05DF \u2013 \u05D4\u05D9\u05D0 \u05EA\u05EA\u05D1\u05E7\u05E9 \u05E2\u05DB\u05E9\u05D9\u05D5."))
                .setItems(items, (d, w) -> {
                    if (w == 0) pr.edit().putBoolean(ON, !on(a)).apply();
                    else if (w == 1) pr.edit().putBoolean(SHARE, !pr.getBoolean(SHARE, false)).apply();
                    else if (w == 2) new Thread(() -> scan(a.getApplicationContext())).start();
                    else if (w == 3) new Thread(() -> openExisting(a.getApplicationContext(), 7)).start();
                    else {
                        pr.edit().putBoolean(MeetRec.PROMPT, !MeetRec.prompt(a)).apply();
                        MeetLeave.rescheduleAll(a);
                    }
                    if (!allowed(a)) a.requestPermissions(new String[]{Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR}, 4711);
                    schedule(a);
                    if (done != null) done.run();
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }
}
