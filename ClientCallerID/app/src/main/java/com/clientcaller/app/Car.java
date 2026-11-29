package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Android Auto. Two parts, chosen in the settings:
 *  - car notifications: tickets, tasks and team updates read aloud in the car, voice reply adds a note;
 *  - car screen (CarService): today's tickets and tasks on the car display, navigate / call / done.
 */
final class Car {
    static final String KEY = "car_mode";
    static final String[] MODES = {"off", "notify", "screen", "both"};
    static final String ACTION_REPLY = "com.clientcaller.app.CAR_REPLY";
    static final String ACTION_READ = "com.clientcaller.app.CAR_READ";
    private static final String KEY_TEXT = "car_text";

    private Car() { }

    static String mode(Context c) {
        return CallLogger.prefs(c).getString(KEY, "notify");
    }

    static boolean notifyOn(Context c) {
        String m = mode(c);
        return "notify".equals(m) || "both".equals(m);
    }

    static boolean screenOn(Context c) {
        String m = mode(c);
        return "screen".equals(m) || "both".equals(m);
    }

    static String[] names() {
        return new String[]{T.t("\u05DB\u05D1\u05D5\u05D9"), T.t("\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05D1\u05E8\u05DB\u05D1"), T.t("\u05DE\u05E1\u05DA \u05D1\u05E8\u05DB\u05D1"), T.t("\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA + \u05DE\u05E1\u05DA")};
    }

    static String label(Context c) {
        int i = java.util.Arrays.asList(MODES).indexOf(mode(c));
        return names()[Math.max(0, i)];
    }

    /** Turns the car screen service on or off to match the chosen mode. */
    static void apply(Context c) {
        try {
            c.getPackageManager().setComponentEnabledSetting(new ComponentName(c, CarService.class),
                    screenOn(c) ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
        } catch (Throwable ignored) { }
    }

    static void choose(final Activity a, final Runnable after) {
        int cur = Math.max(0, java.util.Arrays.asList(MODES).indexOf(mode(a)));
        new AlertDialog.Builder(a)
                .setTitle(T.t("Android Auto \u2013 \u05DE\u05D4 \u05DC\u05D4\u05E6\u05D9\u05D2 \u05D1\u05E8\u05DB\u05D1"))
                .setSingleChoiceItems(names(), cur, (d, w) -> {
                    CallLogger.prefs(a).edit().putString(KEY, MODES[w]).apply();
                    apply(a);
                    d.dismiss();
                    if (w >= 2) screenHelp(a);
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    static void screenHelp(Activity a) {
        new AlertDialog.Builder(a)
                .setTitle(T.t("\u05D4\u05E4\u05E2\u05DC\u05EA \u05DE\u05E1\u05DA On IT \u05D1\u05E8\u05DB\u05D1"))
                .setMessage(T.t("\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DC\u05D0 \u05DE\u05D2\u05D9\u05E2\u05D4 \u05DE\u05D7\u05E0\u05D5\u05EA Play, \u05D5\u05DC\u05DB\u05DF \u05E6\u05E8\u05D9\u05DA \u05DC\u05D0\u05E9\u05E8 \u05D0\u05D5\u05EA\u05D4 \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA \u05D1-Android Auto:\n\n"
                        + "1. \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF: \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 Android Auto (\u05D0\u05D5 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA Android Auto).\n"
                        + "2. \u05DC\u05D2\u05DC\u05D5\u05DC \u05DC\u05EA\u05D7\u05EA\u05D9\u05EA \u05D5\u05DC\u05DC\u05D7\u05D5\u05E5 10 \u05E4\u05E2\u05DE\u05D9\u05DD \u05E2\u05DC \"\u05D2\u05E8\u05E1\u05D4\" \u05E2\u05D3 \u05E9\u05DE\u05D5\u05E4\u05D9\u05E2\u05D4 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E2\u05DC \u05DE\u05E6\u05D1 \u05DE\u05E4\u05EA\u05D7.\n"
                        + "3. \u05D1\u05EA\u05E4\u05E8\u05D9\u05D8 \u22EE \u05DC\u05DE\u05E2\u05DC\u05D4: \"\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05DE\u05E4\u05EA\u05D7\" \u2190 \u05DC\u05E1\u05DE\u05DF \"\u05DE\u05E7\u05D5\u05E8\u05D5\u05EA \u05DC\u05D0 \u05D9\u05D3\u05D5\u05E2\u05D9\u05DD\".\n"
                        + "4. \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA Android Auto: \"\u05D4\u05EA\u05D0\u05DE\u05D4 \u05D0\u05D9\u05E9\u05D9\u05EA \u05E9\u05DC \u05DE\u05E8\u05DB\u05D6 \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA\" \u2190 \u05DC\u05D5\u05D5\u05D3\u05D0 \u05E9-On IT \u05DE\u05E1\u05D5\u05DE\u05DF.\n"
                        + "5. \u05DC\u05D7\u05D1\u05E8 \u05D0\u05EA \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05E8\u05DB\u05D1: On IT \u05D9\u05D5\u05E4\u05D9\u05E2 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA.\n\n"
                        + "\u05D1\u05E8\u05DB\u05D1: \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u05D5\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD, \u05E0\u05D9\u05D5\u05D5\u05D8 \u05DC\u05DC\u05E7\u05D5\u05D7, \u05D7\u05D9\u05D5\u05D2 \u05D5\u05E1\u05D9\u05DE\u05D5\u05DF \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DB\u05D1\u05D5\u05E6\u05E2\u05D4."))
                .setPositiveButton(T.t("\u05D4\u05D1\u05E0\u05EA\u05D9"), null)
                .show();
    }

    // ------------------------------------------------------------------ car notifications

    /** Target of a notification: "t:<ticket id>", "k:<task id>" or "" (from the screen it opens). */
    static String targetOf(Intent open) {
        if (open == null) return "";
        long t = open.getLongExtra(TicketActivity.EXTRA_TICKET, 0);
        if (t > 0) return "t:" + t;
        long k = open.getLongExtra(Tasks.EXTRA_ID, 0);
        if (k > 0) return "k:" + k;
        return "";
    }

    /**
     * Makes a notification readable in Android Auto: a message the car reads aloud,
     * voice reply (adds a note to the ticket / task) and mark-as-read.
     */
    static void decorate(Context c, Notification.Builder b, int nid, String title, String body, String target) {
        if (!notifyOn(c) || Build.VERSION.SDK_INT < 28) return;
        try {
            Person me = new Person.Builder().setName(T.t("\u05D0\u05E0\u05D9")).setKey("me").build();
            Person app = new Person.Builder().setName("On IT").setKey("onit").build();
            String text = title + (body == null || body.isEmpty() ? "" : ". " + body);
            Notification.MessagingStyle st = new Notification.MessagingStyle(me)
                    .setConversationTitle(title)
                    .setGroupConversation(false)
                    .addMessage(new Notification.MessagingStyle.Message(text, System.currentTimeMillis(), app));
            b.setStyle(st).setCategory(Notification.CATEGORY_MESSAGE);

            int mutable = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            int immutable = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
            if (!target.isEmpty()) {
                Intent reply = new Intent(c, FollowupReceiver.class).setAction(ACTION_REPLY)
                        .putExtra("target", target).putExtra("nid", nid);
                RemoteInput ri = new RemoteInput.Builder(KEY_TEXT).setLabel(T.t("\u05D4\u05E2\u05E8\u05D4")).build();
                b.addAction(action(new Notification.Action.Builder(null, T.t("\u05D4\u05D5\u05E1\u05E3 \u05D4\u05E2\u05E8\u05D4"),
                        PendingIntent.getBroadcast(c, nid + 70000, reply, mutable))
                        .addRemoteInput(ri), Notification.Action.SEMANTIC_ACTION_REPLY));
            }
            Intent read = new Intent(c, FollowupReceiver.class).setAction(ACTION_READ).putExtra("nid", nid);
            b.addAction(action(new Notification.Action.Builder(null, T.t("\u05E0\u05E7\u05E8\u05D0"),
                    PendingIntent.getBroadcast(c, nid + 71000, read, immutable)), Notification.Action.SEMANTIC_ACTION_MARK_AS_READ));
        } catch (Throwable ignored) { }
    }

    private static Notification.Action action(Notification.Action.Builder ab, int semantic) {
        Bundle x = new Bundle();
        // Android Auto reads these (same keys the support library writes).
        x.putBoolean("android.support.action.showsUserInterface", false);
        x.putInt("android.support.action.semanticAction", semantic);
        return ab.setSemanticAction(semantic).setAllowGeneratedReplies(false).addExtras(x).build();
    }

    /** Voice reply / mark as read from the car. */
    static void onReceive(Context c, Intent intent) {
        int nid = intent.getIntExtra("nid", 0);
        if (ACTION_REPLY.equals(intent.getAction())) {
            Bundle r = RemoteInput.getResultsFromIntent(intent);
            CharSequence cs = r == null ? null : r.getCharSequence(KEY_TEXT);
            String text = cs == null ? "" : cs.toString().trim();
            String target = String.valueOf(intent.getStringExtra("target"));
            if (!text.isEmpty()) handleReply(c, target, text);
        }
        try { c.getSystemService(NotificationManager.class).cancel(nid); } catch (Exception ignored) { }
    }

    static boolean isDoneWord(String s) {
        String w = s.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[.!\\s]+$", "");
        return w.matches("(\u05D1\u05D5\u05E6\u05E2|\u05D1\u05D5\u05E6\u05E2\u05D4|\u05D2\u05DE\u05E8\u05EA\u05D9|\u05E1\u05D9\u05D9\u05DE\u05EA\u05D9|done|finished|completed|\u0433\u043E\u0442\u043E\u0432\u043E|\u0441\u0434\u0435\u043B\u0430\u043D\u043E|\u0432\u044B\u043F\u043E\u043B\u043D\u0435\u043D\u043E)");
    }

    static void handleReply(Context c, String target, String text) {
        try {
            long id = Long.parseLong(target.substring(2));
            if (target.startsWith("t:")) {
                TicketDb.get(c).addNote(id, T.t("\uD83D\uDE97 \u05DE\u05D4\u05E8\u05DB\u05D1: ") + text);
            } else if (target.startsWith("k:")) {
                if (isDoneWord(text)) {
                    Tasks.setDone(c, id, true);
                } else {
                    Tasks.Task t = Tasks.load(c, id);
                    if (t != null) {
                        t.notes = t.notes.isEmpty() ? text : t.notes + "\n" + text;
                        Tasks.save(c, t);
                    }
                }
            }
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------ helpers for the car screen

    /** Address to navigate to for a client (GPS pin first), or "". */
    static String addressOf(Context c, String client, String phone) {
        try {
            ClientStore s = Data.get(c);
            int row = phone == null || phone.isEmpty() ? -1 : s.find(phone);
            if (row < 0 && client != null && !client.isEmpty()) row = Place.row(c, client);
            return row < 0 ? "" : Nav.address(c, s, row);
        } catch (Throwable e) {
            return "";
        }
    }

    static void toast(Context c, String s) {
        try { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
    }
}
