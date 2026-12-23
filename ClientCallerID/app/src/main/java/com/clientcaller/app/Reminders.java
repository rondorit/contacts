package com.clientcaller.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;

/**
 * Reminders: the phone's copy (files/reminders.json), synced with orgs/{org}/reminders (mine and the ones I sent),
 * an alarm for each one due for me (and a geofence for a place), and the notification with \u2713 / snooze.
 */
final class Reminders {
    private Reminders() { }

    static final String ACTION_FIRE = "com.clientcaller.app.REM_FIRE", ACTION_DONE = "com.clientcaller.app.REM_DONE",
            ACTION_SNOOZE = "com.clientcaller.app.REM_SNOOZE", ACTION_TOMORROW = "com.clientcaller.app.REM_TOMORROW",
            ACTION_NAG = "com.clientcaller.app.REM_NAG";
    private static JSONObject cache;

    private static File file(Context c) { return new File(c.getFilesDir(), "reminders.json"); }

    static synchronized JSONObject map(Context c) {
        if (cache != null) return cache;
        try {
            File f = file(c);
            cache = f.exists() ? new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)) : new JSONObject();
        } catch (Exception e) {
            cache = new JSONObject();
        }
        return cache;
    }

    private static synchronized void write(Context c) {
        try (FileOutputStream o = new FileOutputStream(file(c))) {
            o.write(map(c).toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static synchronized JSONArray all(Context c) {
        JSONArray a = new JSONArray();
        for (Iterator<String> it = map(c).keys(); it.hasNext(); ) {
            JSONObject r = map(c).optJSONObject(it.next());
            if (r != null && !r.optBoolean("deleted")) a.put(r);
        }
        return a;
    }

    static synchronized JSONObject get(Context c, String id) { return map(c).optJSONObject(id); }

    private static String me() { return Cloud.user() == null ? "" : Cloud.user().getUid(); }

    static boolean mine(JSONObject r) {
        String f = r.optString("for");
        return f.isEmpty() || f.equals(me());
    }

    static synchronized void save(Context c, String json) {
        try { put(c, new JSONObject(json), true); } catch (Exception ignored) { Err.log(ignored); }
    }

    static synchronized void put(Context c, JSONObject r, boolean push) {
        try {
            map(c).put(r.getString("id"), r);
            write(c);
            if (push) push(r);
            schedule(c, r);
            PlanWidget.updateAll(c);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static synchronized void remove(Context c, String id) {
        try {
            JSONObject r = new JSONObject().put("id", id).put("deleted", true).put("updated", System.currentTimeMillis());
            JSONObject old = map(c).optJSONObject(id);
            if (old != null) { r.put("for", old.optString("for")); r.put("by", old.optString("by")); }
            put(c, r, true);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static boolean cloud() { return Cloud.user() != null && !Cloud.org().isEmpty(); }

    private static void push(JSONObject r) {
        if (!cloud()) return;
        try { Cloud.col("reminders").document(r.getString("id")).set(ProjectsActivity.Store.toMap(r)); } catch (Throwable ignored) { Err.log(ignored); }
    }

    /** Mine (for me) and the ones I sent: the newer copy wins on each side. */
    static void listen(final Context c, final java.util.List<ListenerRegistration> regs) {
        if (!cloud()) return;
        for (String field : new String[]{"for", "by"}) {
            regs.add(Cloud.col("reminders").whereEqualTo(field, me()).addSnapshotListener((qs, e) -> {
                if (qs == null) return;
                synchronized (Reminders.class) {
                    for (DocumentSnapshot d : qs.getDocuments()) {
                        Map<String, Object> data = d.getData();
                        if (data == null) continue;
                        JSONObject remote = (JSONObject) JSONObject.wrap(data);
                        if (remote == null) continue;
                        JSONObject local = map(c).optJSONObject(d.getId());
                        long ru = remote.optLong("updated"), lu = local == null ? -1 : local.optLong("updated");
                        if (ru > lu) {
                            boolean isNew = local == null;
                            put(c, remote, false);
                            // a reminder a team member sent me: tell me now
                            if (isNew && mine(remote) && !remote.optString("by").equals(me()) && !remote.optBoolean("done") && !remote.optBoolean("deleted"))
                                show(c, remote, "\uD83D\uDCE8 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DE") + remote.optString("byName"));
                        } else if (lu > ru) push(local);
                    }
                }
            }));
        }
    }

    // ------------------------------------------------------------------ alarms, places, notifications

    private static PendingIntent alarm(Context c, String id) {
        Intent i = new Intent(c, Receiver.class).setAction(ACTION_FIRE).putExtra("id", id);
        return PendingIntent.getBroadcast(c, ("rem" + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void schedule(Context c, JSONObject r) {
        try {
            String id = r.getString("id");
            AlarmManager am = c.getSystemService(AlarmManager.class);
            am.cancel(alarm(c, id));
            final com.google.android.gms.tasks.Task<Void> removed = LocationServices.getGeofencingClient(c).removeGeofences(Collections.singletonList("rem_" + id));
            if (r.optBoolean("deleted") || r.optBoolean("done") || !mine(r)) {
                stopNag(c, id);
                LeaveAlert.cancel(c, "rem_" + id);
                Geo.watch(c);
                c.getSystemService(NotificationManager.class).cancel(nid(id));
                return;
            }
            long at = r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when");
            if (at > System.currentTimeMillis()) {
                stopNag(c, id);   // moved to a later time (snoozed, the next time of a repeating one): nothing to nag about until then
                if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, id));
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, id));
            }
            JSONObject p = r.optJSONObject("place");
            // a time and a place ("\u05DC\u05D0\u05E1\u05D5\u05E3 \u05D0\u05EA \u05D9\u05D5\u05E1\u05D9 \u05DE\u05D1\u05D9\u05EA \u05D4\u05E1\u05E4\u05E8 \u05D1-16:00"): when to leave, by the driving time from where I am
            boolean leaving = p != null && "out".equals(p.optString("dir"));
            if (p != null && at > 0 && !leaving) LeaveAlert.set(c, "rem_" + id, at, p.optDouble("lat", 0), p.optDouble("lng", 0), p.optString("name"), p.optString("address"), r.optString("text"));
            else LeaveAlert.cancel(c, "rem_" + id);
            if (p != null && (p.optDouble("lat") != 0 || p.optDouble("lng") != 0) && Geo.fineGranted(c) && Geo.backgroundGranted(c)) {
                Geofence g = new Geofence.Builder().setRequestId("rem_" + id)
                        .setCircularRegion(p.optDouble("lat"), p.optDouble("lng"), Math.max(100, p.optInt("r", 200)))
                        .setExpirationDuration(Geofence.NEVER_EXPIRE).setTransitionTypes(leaving ? Geofence.GEOFENCE_TRANSITION_EXIT : Geofence.GEOFENCE_TRANSITION_ENTER).build();
                final Context ac = c.getApplicationContext();
                // add only after the removal finished - otherwise the late removal deletes the new fence
                removed.addOnCompleteListener(x -> {
                    try {
                        LocationServices.getGeofencingClient(ac).addGeofences(new GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(g).build(), Geo.pendingIntent(ac))
                                .addOnSuccessListener(v -> Geo.status(ac, "ok"))
                                .addOnFailureListener(e -> Geo.status(ac, e instanceof com.google.android.gms.common.api.ApiException
                                        ? "error_" + ((com.google.android.gms.common.api.ApiException) e).getStatusCode() : "error: " + e.getMessage()));
                    } catch (SecurityException ignored) { Err.log(ignored); }
                });
            }
            Geo.watch(c);
            if (!r.optString("trig").isEmpty()) Triggers.ensure(c);
        } catch (SecurityException ignored) {
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static void rescheduleAll(Context c) {
        try {
            JSONArray a = all(c);
            for (int i = 0; i < a.length(); i++) schedule(c, a.getJSONObject(i));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    static int nid(String id) { return 600000 + Math.abs(id.hashCode() % 100000); }

    // ------------------------------------------------------------------ the nag, and the reminders' own sound

    /** Minutes between two rings of a reminder that was not handled (0 = off). */
    static int nagMin(Context c) { return CallLogger.prefs(c).getInt("rem_nag_min", RemNag.DEFAULT_MIN); }

    /** The reminders' own sound (a ringtone's address); empty = the phone's notification sound, as the other notifications. */
    static String sound(Context c) { return CallLogger.prefs(c).getString("rem_sound", ""); }

    /** The reminders' channel (made when missing); the channels of other sounds are removed. */
    static String channel(Context c) {
        String s = sound(c), id = RemNag.channelId(s);
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel(id) == null) {
                NotificationChannel ch = new NotificationChannel(id, T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"), NotificationManager.IMPORTANCE_HIGH);
                ch.enableVibration(true);
                if (!s.isEmpty()) ch.setSound(android.net.Uri.parse(s), new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_EVENT).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                nm.createNotificationChannel(ch);
            }
            for (NotificationChannel o : nm.getNotificationChannels())
                if (RemNag.stale(o.getId(), id)) nm.deleteNotificationChannel(o.getId());
        } catch (Exception e) { Err.log(e); }
        return id;
    }

    private static PendingIntent nagPi(Context c, String id, int shown) {
        Intent i = new Intent(c, Receiver.class).setAction(ACTION_NAG).putExtra("id", id).putExtra("n", shown);
        return PendingIntent.getBroadcast(c, ("nag" + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void stopNag(Context c, String id) {
        try { c.getSystemService(AlarmManager.class).cancel(nagPi(c, id, 0)); } catch (Exception e) { Err.log(e); }
    }

    /** The next ring of a reminder that is on the screen ({@code shown} = how many nags it already had). */
    private static void setNag(Context c, String id, int shown) {
        try {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            long at = RemNag.nextAt(System.currentTimeMillis(), nagMin(c), shown);
            if (at == 0) { am.cancel(nagPi(c, id, 0)); return; }
            if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, nagPi(c, id, shown));
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, nagPi(c, id, shown));
        } catch (Exception e) { Err.log(e); }
    }

    private static boolean onScreen(Context c, int n) {
        try {
            for (android.service.notification.StatusBarNotification s : c.getSystemService(NotificationManager.class).getActiveNotifications())
                if (s.getId() == n) return true;
        } catch (Exception e) { Err.log(e); }
        return false;
    }

    /** A notification as a reminder's one (its channel, its sound) - to hear the sound that was chosen. */
    static void test(Context c) {
        try {
            c.getSystemService(NotificationManager.class).notify(991301, new Notification.Builder(c, channel(c))
                    .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("\uD83D\uDD14 " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u2013 On IT"))
                    .setContentText(T.t("\u05DB\u05DA \u05E0\u05E9\u05DE\u05E2\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA")).setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true).build());
        } catch (Exception e) { Err.log(e); }
    }

    static void show(Context c, JSONObject r, String head) { show(c, r, head, 0); }

    /** {@code shown} = which nag this is (0 = the reminder itself). */
    static void show(Context c, JSONObject r, String head, int shown) {
        try {
            String id = r.getString("id");
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            String chId = channel(c);
            int n = nid(id), flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            Intent open = new Intent(c, RemindersActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            // linked to a ticket / task: the notification opens it
            JSONObject lk = r.optJSONObject("link");
            long llid = 0;
            if (lk != null) try { llid = Long.parseLong(lk.optString("lid")); } catch (Exception ignored) { Err.log(ignored); }
            if (lk != null && "ticket".equals(lk.optString("kind"))) {
                if (llid <= 0 && !lk.optString("cid").isEmpty()) llid = Sync.localTicket(lk.optString("cid"));
                if (llid > 0 && TicketDb.get(c).load(llid) != null)
                    open = new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, llid).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            } else if (lk != null && "task".equals(lk.optString("kind")) && llid > 0 && Tasks.load(c, llid) != null)
                open = new Intent(c, TasksActivity.class).putExtra(Tasks.EXTRA_ID, llid).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            // the client, and the number to call - with the name of the person it belongs to when that is not the client
            String who = r.optString("client"), callee = r.optString("who");
            if (!r.optString("phone").isEmpty() && (!who.isEmpty() || !callee.isEmpty()))
                who += (who.isEmpty() ? "" : " \u00B7 ") + (callee.isEmpty() ? "" : "\uD83D\uDCDE " + callee + " ") + r.optString("phone");
            String act = r.optString("act"), ph = r.optString("phone");
            boolean doIt = ("call".equals(act) || "wa".equals(act)) && !ph.isEmpty();
            String sub = (head == null ? "" : head + "\n") + (lk != null && !lk.optString("title").isEmpty() ? "\uD83D\uDD17 " + lk.optString("title") + "\n" : "")
                    + (who.isEmpty() ? "" : "\uD83D\uDC64 " + who + "\n")
                    + listLines(r) + topicLines(r)
                    + (doIt && "wa".equals(act) && !r.optString("msg").isEmpty() ? "\uD83D\uDCAC \"" + r.optString("msg") + "\"\n" : "") + r.optString("notes");
            Notification.Builder b = new Notification.Builder(c, chId)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle("\uD83D\uDD14 " + r.optString("text"))
                    .setContentText(sub.trim().isEmpty() ? T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA") : sub.trim())
                    .setStyle(new Notification.BigTextStyle().bigText(sub.trim().isEmpty() ? T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA") : sub.trim()))
                    .setContentIntent(PendingIntent.getActivity(c, n, open, flags))
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .setAutoCancel(true);
            if (doIt) {
                // "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u2026" / "\u05DC\u05E9\u05DC\u05D5\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u2026": one tap = approve the call / the message (opened ready to send)
                Intent go = new Intent(c, ReminderGo.class).putExtra(ReminderGo.EXTRA_ID, id).putExtra(ReminderGo.EXTRA_ACT, act).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                PendingIntent goPi = PendingIntent.getActivity(c, n + 4, go, flags);
                String name = r.optString("client").isEmpty() ? ph : r.optString("client");
                b.addAction(new Notification.Action.Builder(null, ("call".equals(act) ? "\uD83D\uDCDE " + T.t("\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC-") : "\uD83D\uDCAC " + T.t("\u05E9\u05DC\u05D7 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC-")) + name, goPi).build());
                b.setContentIntent(goPi);
            }
            b.addAction(new Notification.Action.Builder(null, "\u2713 " + T.t("\u05D1\u05D5\u05E6\u05E2"),
                            PendingIntent.getBroadcast(c, n + 1, new Intent(c, Receiver.class).setAction(ACTION_DONE).putExtra("id", id), flags)).build());
            if (!doIt) b.addAction(new Notification.Action.Builder(null, "\uD83D\uDCA4 " + T.t("\u05E9\u05E2\u05D4"),
                            PendingIntent.getBroadcast(c, n + 2, new Intent(c, Receiver.class).setAction(ACTION_SNOOZE).putExtra("id", id), flags)).build());
            b.addAction(new Notification.Action.Builder(null, "\uD83D\uDCA4 " + T.t("\u05DE\u05D7\u05E8 9:00"),
                            PendingIntent.getBroadcast(c, n + 3, new Intent(c, Receiver.class).setAction(ACTION_TOMORROW).putExtra("id", id), flags)).build());
            // a nag is posted as a new notification (not an update of the one on the screen), so the phone rings again
            // and a watch that mirrors the notifications (Garmin, Wear OS) shows it and vibrates again
            if (shown > 0) nm.cancel(n);
            nm.notify(n, b.build());
            setNag(c, id, shown);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** The topics of a "call ..." reminder that are still open, one per line (to have them in front of the eyes during the call). */
    static String topicLines(JSONObject r) {
        org.json.JSONArray a = r.optJSONArray("topics");
        if (a == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length() && i < 12; i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null && !x.optBoolean("d") && !x.optString("t").isEmpty()) b.append("\u2610 ").append(x.optString("t")).append("\n");
        }
        return b.toString();
    }

    /** A list (a reminder with items): what is still to get / do, one per line. */
    static String listLines(JSONObject r) {
        JSONArray a = r.optJSONArray("items");
        if (a == null || a.length() == 0) return "";
        StringBuilder b = new StringBuilder();
        int left = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null || x.optBoolean("d")) continue;
            if (left++ < 15) b.append("\u2610 ").append(x.optString("t")).append(x.optString("q").isEmpty() ? "" : " \u2013 " + x.optString("q")).append("\n");
        }
        if (left > 15) b.append("+").append(left - 15).append("\n");
        return left == 0 ? "\u2611 " + T.t("\u05D4\u05DB\u05DC \u05E1\u05D5\u05DE\u05DF") + "\n" : b.toString();
    }

    /** The next time of a repeating reminder (Hebrew holidays move with the Hebrew calendar). */
    static long next(JSONObject r) {
        long now = System.currentTimeMillis(), w = r.optLong("when");
        String rep = r.optString("repeat");
        if (w == 0 || rep.isEmpty()) return 0;
        if ("yearly".equals(rep) && !r.optString("heb").isEmpty()) {
            JewishDates.Hit h = JewishDates.find(r.optString("heb"), Math.max(now, w) + 86_400_000L);
            if (h != null) {
                Calendar k = Calendar.getInstance();
                k.setTimeInMillis(w);
                Calendar n = Calendar.getInstance();
                n.setTimeInMillis(h.day);
                n.set(Calendar.HOUR_OF_DAY, k.get(Calendar.HOUR_OF_DAY));
                n.set(Calendar.MINUTE, k.get(Calendar.MINUTE));
                return n.getTimeInMillis();
            }
        }
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(w);
        for (int guard = 0; guard < 1000 && k.getTimeInMillis() <= now; guard++) {
            switch (rep) {
                case "daily": k.add(Calendar.DAY_OF_MONTH, 1); break;
                case "weekdays":
                    do { k.add(Calendar.DAY_OF_MONTH, 1); } while (k.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY || k.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY);
                    break;
                case "weekly": k.add(Calendar.DAY_OF_MONTH, 7); break;
                case "monthly": k.add(Calendar.MONTH, 1); break;
                case "yearly": k.add(Calendar.YEAR, 1); break;
                default: return 0;
            }
        }
        return k.getTimeInMillis();
    }

    /** From Geo's receiver: arrived at a reminder's place. */
    static void arrived(Context c, String id) {
        JSONObject r = get(c, id);
        if (r == null || r.optBoolean("done") || r.optBoolean("deleted") || !mine(r)) return;
        JSONObject p = r.optJSONObject("place");
        boolean out = p != null && "out".equals(p.optString("dir"));
        show(c, r, (out ? "\uD83D\uDEAA " + T.t("\u05D9\u05E6\u05D0\u05EA \u05DE") : "\uD83D\uDCCD " + T.t("\u05D4\u05D2\u05E2\u05EA \u05DC")) + (p == null ? "" : p.optString("name")));
    }

    /** Done (a repeating one moves to its next time). */
    static void markDone(Context c, String id) {
        try {
            JSONObject r = get(c, id);
            if (r == null) return;
            JSONObject x = new JSONObject(r.toString());
            long n = next(x);
            if (n > 0) { x.put("when", n); x.put("snooze", 0); }
            else { x.put("done", true); x.put("doneAt", System.currentTimeMillis()); }
            x.put("updated", System.currentTimeMillis());
            put(c, x, true);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            String id = i.getStringExtra("id");
            if (id == null) return;
            JSONObject r = get(c, id);
            if (r == null) return;
            try {
                String a = i.getAction() == null ? "" : i.getAction();
                if (ACTION_NAG.equals(a)) {
                    // not handled and still on the screen: once more (swiped away, done or snoozed - no more)
                    int shown = i.getIntExtra("n", 0) + 1;
                    boolean open = !r.optBoolean("done") && !r.optBoolean("deleted") && mine(r);
                    if (RemNag.ring(open, onScreen(c, nid(id)), nagMin(c), shown))
                        show(c, r, "\u23F0 " + T.t("\u05E0\u05D5\u05D3\u05E0\u05D9\u05E7") + " " + shown + "/" + RemNag.MAX, shown);
                    return;
                }
                stopNag(c, id);
                c.getSystemService(NotificationManager.class).cancel(nid(id));
                if (ACTION_FIRE.equals(a)) {
                    if (!r.optBoolean("done") && !r.optBoolean("deleted") && mine(r)) show(c, r, r.optString("repeat").isEmpty() ? null : "\uD83D\uDD01");
                    return;
                }
                JSONObject x = new JSONObject(r.toString());
                if (ACTION_DONE.equals(a)) {
                    long n = next(x);
                    if (n > 0) { x.put("when", n); x.put("snooze", 0); }
                    else { x.put("done", true); x.put("doneAt", System.currentTimeMillis()); }
                    x.put("updated", System.currentTimeMillis());
                    put(c, x, true);
                    return;
                }
                if (ACTION_SNOOZE.equals(a)) {
                    x.put("snooze", System.currentTimeMillis() + 3_600_000L);
                } else if (ACTION_TOMORROW.equals(a)) {
                    Calendar k = Calendar.getInstance();
                    k.add(Calendar.DAY_OF_MONTH, 1);
                    k.set(Calendar.HOUR_OF_DAY, 9);
                    k.set(Calendar.MINUTE, 0);
                    k.set(Calendar.SECOND, 0);
                    x.put("snooze", k.getTimeInMillis());
                }
                x.put("updated", System.currentTimeMillis());
                put(c, x, true);
            } catch (Exception ignored) { Err.log(ignored); }
        }
    }
}
