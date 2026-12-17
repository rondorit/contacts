package com.clientcaller.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One home-screen widget for reminders and tasks: what is next of both, by time; \u2713 = done, tap = open; \uD83D\uDD14\uD83C\uDFA4 / \u2705\uD83C\uDFA4 = new by voice. */
public class PlanWidget extends AppWidgetProvider {
    private static final int[] ROW = {R.id.wp_row0, R.id.wp_row1, R.id.wp_row2, R.id.wp_row3, R.id.wp_row4, R.id.wp_row5};
    private static final int[] DONE = {R.id.wp_done0, R.id.wp_done1, R.id.wp_done2, R.id.wp_done3, R.id.wp_done4, R.id.wp_done5};
    private static final int[] OPEN = {R.id.wp_open0, R.id.wp_open1, R.id.wp_open2, R.id.wp_open3, R.id.wp_open4, R.id.wp_open5};
    private static final int[] TITLE = {R.id.wp_title0, R.id.wp_title1, R.id.wp_title2, R.id.wp_title3, R.id.wp_title4, R.id.wp_title5};
    private static final int[] SUB = {R.id.wp_sub0, R.id.wp_sub1, R.id.wp_sub2, R.id.wp_sub3, R.id.wp_sub4, R.id.wp_sub5};

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c); }

    private static final class It {
        boolean reminder;
        long at, order;
        String title = "", sub = "", rid = "";
        long tid;
        boolean late;
    }

    static void updateAll(Context c) {
        HubWidget.updateAll(c);
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, PlanWidget.class));
            if (ids == null || ids.length == 0) return;
            long now = System.currentTimeMillis();
            List<It> items = new ArrayList<>();
            int rems = 0, tasks = 0, late = 0;
            JSONArray rs = Reminders.all(c);
            for (int i = 0; i < rs.length(); i++) {
                JSONObject r = rs.getJSONObject(i);
                if (r.optBoolean("done") || !Reminders.mine(r)) continue;
                It it = new It();
                it.reminder = true;
                it.rid = r.optString("id");
                it.at = r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when");
                it.late = it.at > 0 && it.at < now;
                it.title = "\uD83D\uDD14 " + r.optString("text");
                StringBuilder sb = new StringBuilder();
                if (it.at > 0) sb.append(it.late ? "\u23F0 " : "").append(TicketDb.fmt(it.at));
                JSONObject p = r.optJSONObject("place");
                if (p != null && !p.optString("name").isEmpty()) sb.append(sb.length() > 0 ? "  \u2022  " : "").append("\uD83D\uDCCD ").append(p.optString("name"));
                if (!r.optString("client").isEmpty()) sb.append(sb.length() > 0 ? "  \u2022  " : "").append(r.optString("client"));
                it.sub = sb.toString();
                it.order = it.at > 0 ? it.at : Long.MAX_VALUE - 1;
                items.add(it);
                rems++;
                if (it.late) late++;
            }
            for (Tasks.Task t : Tasks.all(c)) {
                if (t.isDone()) continue;
                It it = new It();
                it.tid = t.id;
                it.at = t.dueAt;
                it.late = t.isOverdue();
                it.title = "\u2705 " + ("High".equals(t.priority) ? "\uD83D\uDD34 " : "") + t.title;
                StringBuilder sb = new StringBuilder();
                if (t.dueAt > 0) sb.append(it.late ? "\u23F0 " : "").append(TicketDb.fmt(t.dueAt));
                if (!t.items.isEmpty()) sb.append(sb.length() > 0 ? "  \u2022  " : "").append(t.progress());
                if (t.hasPlace()) sb.append(sb.length() > 0 ? "  \u2022  " : "").append("\uD83D\uDCCD ").append(t.place);
                if (!t.client.isEmpty()) sb.append(sb.length() > 0 ? "  \u2022  " : "").append(t.client);
                it.sub = sb.toString();
                it.order = t.dueAt > 0 ? t.dueAt : Long.MAX_VALUE;
                items.add(it);
                tasks++;
                if (it.late) late++;
            }
            Collections.sort(items, (x, y) -> Long.compare(x.order, y.order));

            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_plan);
            int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            v.setTextViewText(R.id.wp_head, "\uD83D\uDCCB \uD83D\uDD14" + rems + "  \u2705" + tasks + (late > 0 ? "  \u23F0" + late : ""));
            v.setTextViewText(R.id.wp_empty, T.t("\u05D0\u05D9\u05DF \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA") + " \uD83C\uDF89");
            Intent remList = new Intent(c, RemindersActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            v.setOnClickPendingIntent(R.id.wp_head, PendingIntent.getActivity(c, 9990, remList, flags));
            Intent remSay = new Intent(c, RemindersActivity.class).putExtra("voice", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            v.setOnClickPendingIntent(R.id.wp_rem, PendingIntent.getActivity(c, 9991, remSay, flags));
            Intent taskSay = new Intent(c, TasksActivity.class).putExtra("new", true).putExtra("voice", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            v.setOnClickPendingIntent(R.id.wp_task, PendingIntent.getActivity(c, 9992, taskSay, flags));
            int k = 0;
            for (It it : items) {
                if (k >= ROW.length) break;
                v.setViewVisibility(ROW[k], View.VISIBLE);
                v.setTextViewText(TITLE[k], it.title);
                v.setTextViewText(SUB[k], it.sub);
                v.setTextColor(SUB[k], it.late ? 0xFFFF6B6B : 0xFF8B949E);
                v.setViewVisibility(SUB[k], it.sub.isEmpty() ? View.GONE : View.VISIBLE);
                Intent done, op;
                int rc;
                if (it.reminder) {
                    rc = Math.abs(it.rid.hashCode() % 100000);
                    done = new Intent(c, Reminders.Receiver.class).setAction(Reminders.ACTION_DONE).putExtra("id", it.rid);
                    op = new Intent(c, RemindersActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                } else {
                    rc = 500000 + (int) (it.tid % 100000);
                    done = new Intent(c, FollowupReceiver.class).setAction(Tasks.ACTION_DONE).putExtra(Tasks.EXTRA_ID, it.tid);
                    op = new Intent(c, TasksActivity.class).putExtra(Tasks.EXTRA_ID, it.tid).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                }
                v.setOnClickPendingIntent(DONE[k], PendingIntent.getBroadcast(c, 730000 + rc, done, flags));
                v.setOnClickPendingIntent(OPEN[k], PendingIntent.getActivity(c, 740000 + rc, op, flags));
                k++;
            }
            for (int r = k; r < ROW.length; r++) v.setViewVisibility(ROW[r], View.GONE);
            v.setViewVisibility(R.id.wp_empty, k == 0 ? View.VISIBLE : View.GONE);
            m.updateAppWidget(ids, v);
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
