package com.clientcaller.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

/** Home-screen widget: \uD83C\uDFA4 a service ticket (the default), a task, a meeting or a reminder, straight from speech. */
public class VoiceWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        updateAll(c);
    }

    static void updateAll(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, VoiceWidget.class));
            if (ids == null || ids.length == 0) return;
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_voice);
            v.setTextViewText(R.id.wv_ticket_t, T.t("\u05E7\u05E8\u05D9\u05D0\u05D4"));
            v.setTextViewText(R.id.wv_task_t, T.t("\u05DE\u05E9\u05D9\u05DE\u05D4"));
            v.setTextViewText(R.id.wv_meet_t, T.t("\u05E4\u05D2\u05D9\u05E9\u05D4"));
            v.setTextViewText(R.id.wv_rem_t, T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA"));
            v.setViewVisibility(R.id.wv_rem, Modules.on(c, Modules.REMINDERS) ? View.VISIBLE : View.GONE);
            int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            v.setOnClickPendingIntent(R.id.wv_ticket, PendingIntent.getActivity(c, 9981, VoiceActivity.intent(c, "ticket"), flags));
            v.setOnClickPendingIntent(R.id.wv_task, PendingIntent.getActivity(c, 9982,
                    new Intent(c, TasksActivity.class).putExtra("new", true).putExtra("voice", true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), flags));
            v.setOnClickPendingIntent(R.id.wv_meet, PendingIntent.getActivity(c, 9983,
                    new Intent(c, MeetingsActivity.class).putExtra("voice", true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), flags));
            v.setOnClickPendingIntent(R.id.wv_rem, PendingIntent.getActivity(c, 9984,
                    new Intent(c, RemindersActivity.class).putExtra("voice", true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), flags));
            m.updateAppWidget(ids, v);
        } catch (Exception ignored) { }
    }
}
