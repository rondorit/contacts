package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Parcelable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tasks from WhatsApp:
 *  1. A message that starts with T.t("\u05DE\u05E9\u05D9\u05DE\u05D4") (e.g. T.t("\u05DE\u05E9\u05D9\u05DE\u05D4: \u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05DE\u05D3\u05E4\u05E1\u05EA \u05DE\u05D7\u05E8 \u05D1-10")) creates a task
 *     right away (date/time understood from the text), with "open" and "undo" buttons.
 *  2. The WhatsApp-message notification of the app also gets a T.t("\u2705 \u05DE\u05E9\u05D9\u05DE\u05D4") button (see WaMessages).
 */
final class WaTask {
    static final String KEY_ENABLED = "wa_task";
    static final String ACTION_UNDO = "com.clientcaller.app.WA_TASK_UNDO";
    private static final String CHANNEL = "wa_tasks";
    // T.t("\u05DE\u05E9\u05D9\u05DE\u05D4") / T.t("#\u05DE\u05E9\u05D9\u05DE\u05D4") / "task" at the start, but not a team reply like T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 #12 \u05D1\u05D5\u05E6\u05E2").
    private static final Pattern KEYWORD = Pattern.compile("^\\s*#?(\u05DE\u05E9\u05D9\u05DE\u05D4|task|todo|\u0437\u0430\u0434\u0430\u0447\u0430)(?!\\s*#\\d)(?=[\\s:\\-\u2013])\\s*[:\\-\u2013]?\\s*(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private WaTask() { }

    static boolean enabled(Context c) {
        return CallLogger.prefs(c).getBoolean(KEY_ENABLED, true);
    }

    // ------------------------------------------------------------------ user keywords
    static final String KEY_WORDS = "wa_task_words";       // one per line
    static final String KEY_ANYWHERE = "wa_task_anywhere"; // false = only at the start of the message

    static java.util.List<String> words(Context c) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String w : CallLogger.prefs(c).getString(KEY_WORDS, "").split("\n")) {
            w = w.trim();
            if (!w.isEmpty() && !out.contains(w)) out.add(w);
        }
        return out;
    }

    static boolean anywhere(Context c) {
        return CallLogger.prefs(c).getBoolean(KEY_ANYWHERE, false);
    }

    /**
     * The task text if the message has one of the user's keywords, else null.
     * "keyword: text" / "keyword - text" -> text; otherwise the whole message (the keyword is part of it, e.g. "\u05DC\u05D4\u05D6\u05DE\u05D9\u05DF \u05D8\u05D5\u05E0\u05E8").
     */
    static String matchUserWord(Context c, String text) {
        String msg = text == null ? "" : text.trim();
        if (msg.isEmpty()) return null;
        boolean any = anywhere(c);
        for (String w : words(c)) {
            String q = Pattern.quote(w);
            Matcher st = Pattern.compile("^#?" + q + "(?=$|[\\s:\\-\u2013,.!?])\\s*([:\\-\u2013])?\\s*(.*)$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL).matcher(msg);
            if (st.matches()) {
                String rest = st.group(2).trim();
                return st.group(1) != null && !rest.isEmpty() ? rest : msg;
            }
            if (any && Pattern.compile("(^|[\\s,.!?:;()\"'#])" + q + "(?=$|[\\s,.!?:;()\"'])",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(msg).find()) return msg;
        }
        return null;
    }

    /** Settings: on/off, the user's keywords, where in the message they count. */
    static void settings(final android.app.Activity a, final Runnable after) {
        final android.content.SharedPreferences sp = CallLogger.prefs(a);
        android.widget.LinearLayout lay = new android.widget.LinearLayout(a);
        lay.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 18);
        lay.setPadding(pad, Ui.dp(a, 8), pad, 0);
        final android.widget.Switch on = new android.widget.Switch(a);
        on.setText(T.t("\u05E4\u05EA\u05D9\u05D7\u05EA \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D4\u05D5\u05D3\u05E2\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"));
        on.setChecked(enabled(a));
        lay.addView(on);
        lay.addView(Ui.text(a, T.t("\u05EA\u05DE\u05D9\u05D3: \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E9\u05DE\u05EA\u05D7\u05D9\u05DC\u05D4 \u05D1\"\u05DE\u05E9\u05D9\u05DE\u05D4\" (\u05D0\u05D5 task / \u0437\u0430\u0434\u0430\u0447\u0430).\n\u05DE\u05D9\u05DC\u05D5\u05EA \u05DE\u05E4\u05EA\u05D7 \u05E9\u05DC\u05DA \u2013 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05E2\u05DC \u05DE\u05D9\u05DC\u05D4 \u05DE\u05D5\u05D7\u05E7\u05EA \u05D0\u05D5\u05EA\u05D4:"), 13, Ui.MUTED, false));
        final android.widget.LinearLayout list = new android.widget.LinearLayout(a);
        list.setOrientation(android.widget.LinearLayout.VERTICAL);
        lay.addView(list);
        final java.util.List<String> ws = words(a);
        final Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            list.removeAllViews();
            if (ws.isEmpty()) list.addView(Ui.text(a, T.t("(\u05E2\u05D3\u05D9\u05D9\u05DF \u05D0\u05D9\u05DF \u2013 \u05D4\u05D5\u05E1\u05E3 \u05DC\u05DE\u05D8\u05D4, \u05DC\u05DE\u05E9\u05DC: \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA, \u05DC\u05D4\u05D6\u05DE\u05D9\u05DF, \u05DC\u05D1\u05D3\u05D5\u05E7, \u05DC\u05D4\u05EA\u05E7\u05E9\u05E8)"), 13, Ui.MUTED, false));
            for (final String w : ws) {
                android.widget.TextView tv = Ui.text(a, "\u2716  " + w, 16, Ui.TEXT, false);
                tv.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
                tv.setOnClickListener(v -> { ws.remove(w); draw[0].run(); });
                list.addView(tv);
            }
        };
        draw[0].run();
        android.widget.LinearLayout addRow = new android.widget.LinearLayout(a);
        final android.widget.EditText in = new android.widget.EditText(a);
        in.setHint(T.t("\u05DE\u05D9\u05DC\u05D4 \u05D0\u05D5 \u05D1\u05D9\u05D8\u05D5\u05D9 \u05D7\u05D3\u05E9"));
        in.setSingleLine(true);
        addRow.addView(in, new android.widget.LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.Button add = new android.widget.Button(a);
        add.setText(T.t("\u2795 \u05D4\u05D5\u05E1\u05E3"));
        add.setOnClickListener(v -> {
            for (String w : in.getText().toString().split("[,\\n]")) {
                w = w.trim();
                if (!w.isEmpty() && !ws.contains(w)) ws.add(w);
            }
            in.setText("");
            draw[0].run();
        });
        addRow.addView(add);
        lay.addView(addRow);
        final android.widget.RadioGroup where = new android.widget.RadioGroup(a);
        android.widget.RadioButton r0 = new android.widget.RadioButton(a);
        r0.setText(T.t("\u05E8\u05E7 \u05DB\u05E9\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DE\u05EA\u05D7\u05D9\u05DC\u05D4 \u05D1\u05DE\u05D9\u05DC\u05D4"));
        r0.setId(android.view.View.generateViewId());
        android.widget.RadioButton r1 = new android.widget.RadioButton(a);
        r1.setText(T.t("\u05D1\u05DB\u05DC \u05DE\u05E7\u05D5\u05DD \u05D1\u05D4\u05D5\u05D3\u05E2\u05D4"));
        r1.setId(android.view.View.generateViewId());
        where.addView(r0);
        where.addView(r1);
        where.check(anywhere(a) ? r1.getId() : r0.getId());
        lay.addView(where);
        lay.addView(Ui.text(a, T.t("\"\u05DE\u05D9\u05DC\u05D4: \u05D8\u05E7\u05E1\u05D8\" \u2013 \u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05D4\u05D9\u05D0 \u05D4\u05D8\u05E7\u05E1\u05D8 \u05E9\u05D0\u05D7\u05E8\u05D9 \u05D4\u05E0\u05E7\u05D5\u05D3\u05EA\u05D9\u05D9\u05DD. \u05D1\u05DC\u05D9 \u05E0\u05E7\u05D5\u05D3\u05EA\u05D9\u05D9\u05DD \u2013 \u05DB\u05DC \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4. \u05D4\u05EA\u05D0\u05E8\u05D9\u05DA \u05D5\u05D4\u05E9\u05E2\u05D4 \u05DE\u05D5\u05D1\u05E0\u05D9\u05DD \u05DE\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 (\"\u05DE\u05D7\u05E8 \u05D1-10\")."), 12, Ui.MUTED, false));
        android.widget.ScrollView sc = new android.widget.ScrollView(a);
        sc.addView(lay);
        new android.app.AlertDialog.Builder(a)
                .setTitle(T.t("\u2705 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"))
                .setView(sc)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, x) -> {
                    String pending = in.getText().toString().trim();
                    if (!pending.isEmpty() && !ws.contains(pending)) ws.add(pending);
                    sp.edit().putBoolean(KEY_ENABLED, on.isChecked())
                            .putString(KEY_WORDS, String.join("\n", ws))
                            .putBoolean(KEY_ANYWHERE, where.getCheckedRadioButtonId() == r1.getId())
                            .apply();
                    if (after != null) after.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** Returns a log line if the message was turned into a task, otherwise null. */
    static String fromWhatsApp(Context c, Notification n, String title) {
        if (!enabled(c)) return null;
        Bundle ex = n.extras;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        String sender = title, text = ex.getCharSequence(Notification.EXTRA_TEXT) == null ? "" : ex.getCharSequence(Notification.EXTRA_TEXT).toString();
        Parcelable[] msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle last = (Bundle) msgs[msgs.length - 1];
            CharSequence t = last.getCharSequence("text");
            if (t != null) text = t.toString();
            CharSequence s = last.getCharSequence("sender");
            if (s != null && s.length() > 0) sender = s.toString();
        }
        if (sender == null) return null;
        Matcher m = KEYWORD.matcher(text);
        String body;
        if (m.matches()) body = m.group(2).trim();
        else {
            body = matchUserWord(c, text);
            if (body == null) return null;
        }
        if (body.isEmpty()) return null;
        // Same message shown twice (WhatsApp re-posts notifications): only once.
        String dupKey = "watask_" + Integer.toHexString((sender + body).hashCode());
        long now = System.currentTimeMillis();
        if (now - CallLogger.prefs(c).getLong(dupKey, 0) < 10 * 60 * 1000L) return T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05DB\u05E4\u05D5\u05DC\u05D4)");
        CallLogger.prefs(c).edit().putLong(dupKey, now).apply();

        Tasks.Task t = build(c, sender.trim(), body);
        t.notes = T.t("\uD83D\uDCAC \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 ") + sender.trim() + ":\n" + body;
        Tasks.save(c, t);
        notifyCreated(c, t);
        return T.t("\u05E0\u05D5\u05E6\u05E8\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4: ") + t.title;
    }

    /** Task prefilled from a message: client (if known), title from the first line, date/time from the text. */
    static Tasks.Task build(Context c, String sender, String text) {
        Tasks.Task t = new Tasks.Task();
        int row = CallPopup.findClientRow(c, sender);
        if (row >= 0) {
            ClientStore s = Data.get(c);
            t.client = s.name(row);
            t.phone = s.firstPhone(row);
        } else {
            t.client = sender;
            if (sender.replaceAll("[^0-9]", "").length() >= 8) t.phone = sender;
        }
        String first = text.split("\n")[0].trim();
        HebrewWhen.Parsed p = HebrewWhen.parse(first);
        t.title = p.rest.isEmpty() ? first : p.rest;
        if (t.title.length() > 80) t.title = t.title.substring(0, 80) + "\u2026";
        t.dueAt = p.when;
        t.remind = p.when > 0;
        return t;
    }

    /** Intent that opens a new prefilled task (for the button on WhatsApp-message notifications). */
    static Intent newTaskIntent(Context c, String sender, String text) {
        Tasks.Task t = build(c, sender, text);
        return new Intent(c, TasksActivity.class).putExtra("new", true)
                .putExtra("title", t.title).putExtra("notes", T.t("\uD83D\uDCAC \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 ") + sender + ":\n" + text).putExtra("due", t.dueAt)
                .putExtra(TicketActivity.EXTRA_NAME, t.client).putExtra(TicketActivity.EXTRA_PHONE, t.phone)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    private static void notifyCreated(Context c, Tasks.Task t) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), NotificationManager.IMPORTANCE_DEFAULT));
        int nid = 660000 + (int) (t.id % 100000);
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(c, nid, new Intent(c, TasksActivity.class).putExtra(Tasks.EXTRA_ID, t.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl);
        PendingIntent undo = PendingIntent.getBroadcast(c, nid + 1, new Intent(c, FollowupReceiver.class).setAction(ACTION_UNDO)
                .putExtra(Tasks.EXTRA_ID, t.id), fl);
        String when = t.dueAt > 0 ? " \u2022 " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date(t.dueAt)) : "";
        nm.notify(nid, new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_today)
                .setContentTitle(T.t("\u2705 \u05E0\u05D5\u05E6\u05E8\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"))
                .setContentText(t.title + when)
                .setStyle(new Notification.BigTextStyle().bigText(t.title + when + (t.client.isEmpty() ? "" : "\n" + t.client)))
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, T.t("\u05E4\u05EA\u05D7 / \u05E2\u05E8\u05D5\u05DA"), open).build())
                .addAction(new Notification.Action.Builder(null, T.t("\u21A9 \u05D1\u05D8\u05DC"), undo).build())
                .setAutoCancel(true)
                .build());
    }

    static void onUndo(Context c, Intent i) {
        long id = i.getLongExtra(Tasks.EXTRA_ID, 0);
        if (id > 0) Tasks.delete(c, id);
        c.getSystemService(NotificationManager.class).cancel(660000 + (int) (id % 100000));
    }
}
