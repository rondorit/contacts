package com.clientcaller.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;
import java.util.ArrayList;
import java.util.List;

/** The hub as a home-screen widget (up to full screen): search (opens the hub), new by tap / \uD83C\uDFA4, and the open items list. */
public class HubWidget extends AppWidgetProvider {
    private static final String REFRESH = "com.clientcaller.app.HUB_REFRESH";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c); }

    @Override
    public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        if (REFRESH.equals(i.getAction())) updateAll(c);
    }

    static void updateAll(Context c) {
        MyListWidget.updateAll(c);
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, HubWidget.class));
            if (ids == null || ids.length == 0) return;
            int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            List<HubData.Item> items = HubData.items(c, "", "");
            int late = 0;
            for (HubData.Item it : items) if (it.late || it.urgent) late++;
            for (int id : ids) {
                RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_hub);
                v.setTextViewText(R.id.wh_head, "On IT  \u00B7  " + items.size() + " " + T.t("\u05E4\u05EA\u05D5\u05D7\u05D9\u05DD") + (late > 0 ? "  \u00B7  \u23F0" + late : ""));
                v.setTextViewText(R.id.wh_search, "\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9: \u05E9\u05DD, \u05E0\u05D5\u05E9\u05D0, \u05D8\u05DC\u05E4\u05D5\u05DF, \u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA\u2026"));
                v.setOnClickPendingIntent(R.id.wh_search, PendingIntent.getActivity(c, 9970,
                        new Intent(c, HubActivity.class).putExtra("focus_search", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP), fl));
                v.setOnClickPendingIntent(R.id.wh_head, PendingIntent.getActivity(c, 9971,
                        new Intent(c, HubActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP), fl));
                v.setOnClickPendingIntent(R.id.wh_refresh, PendingIntent.getBroadcast(c, 9972, new Intent(c, HubWidget.class).setAction(REFRESH), fl));
                Object[][] cells = {{HubData.TICKET, R.id.wh_c_t, R.id.wh_n_t, R.id.wh_v_t, Modules.TICKETS, "\uD83C\uDFAB", "\u05E7\u05E8\u05D9\u05D0\u05D4"},
                        {HubData.TASK, R.id.wh_c_k, R.id.wh_n_k, R.id.wh_v_k, Modules.TASKS, "\u2705", "\u05DE\u05E9\u05D9\u05DE\u05D4"},
                        {HubData.REM, R.id.wh_c_r, R.id.wh_n_r, R.id.wh_v_r, Modules.REMINDERS, "\uD83D\uDD14", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA"},
                        {HubData.MEET, R.id.wh_c_m, R.id.wh_n_m, R.id.wh_v_m, Modules.CALENDAR, "\uD83D\uDCC5", "\u05E4\u05D2\u05D9\u05E9\u05D4"},
                        {HubData.LIST, R.id.wh_c_l, R.id.wh_n_l, R.id.wh_v_l, Modules.REMINDERS, "\uD83D\uDCDD", "\u05E8\u05E9\u05D9\u05DE\u05D4"}};
                int rc = 9900;
                for (Object[] x : cells) {
                    String k = (String) x[0];
                    boolean on = Modules.on(c, (String) x[4]);
                    v.setViewVisibility((Integer) x[1], on ? View.VISIBLE : View.GONE);
                    v.setTextViewText((Integer) x[2], x[5] + " " + T.t((String) x[6]));
                    v.setOnClickPendingIntent((Integer) x[2], PendingIntent.getActivity(c, rc++, HubData.create(c, k, false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl));
                    v.setOnClickPendingIntent((Integer) x[3], PendingIntent.getActivity(c, rc++, HubData.create(c, k, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl));
                }
                Intent svc = new Intent(c, Service.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
                svc.setData(android.net.Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME)));
                v.setRemoteAdapter(R.id.wh_list, svc);
                v.setEmptyView(R.id.wh_list, R.id.wh_empty);
                v.setTextViewText(R.id.wh_empty, T.t("\u05D0\u05D9\u05DF \u05DE\u05E9\u05D4\u05D5 \u05E4\u05EA\u05D5\u05D7 \uD83C\uDF89"));
                // a row: open it (through the hub, which stays underneath)
                Intent tpl = new Intent(c, HubActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                v.setPendingIntentTemplate(R.id.wh_list, PendingIntent.getActivity(c, 9973, tpl, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
                m.updateAppWidget(id, v);
            }
            m.notifyAppWidgetViewDataChanged(ids, R.id.wh_list);
        } catch (Exception ignored) { Err.log(ignored); }
    }

    public static class Service extends RemoteViewsService {
        @Override
        public RemoteViewsFactory onGetViewFactory(Intent intent) { return new Factory(getApplicationContext()); }
    }

    static final class Factory implements RemoteViewsService.RemoteViewsFactory {
        private final Context c;
        private List<HubData.Item> items = new ArrayList<>();

        Factory(Context c) { this.c = c; }

        @Override public void onCreate() { }
        @Override public void onDataSetChanged() { items = HubData.items(c, "", ""); if (items.size() > 80) items = items.subList(0, 80); }
        @Override public void onDestroy() { }
        @Override public int getCount() { return items.size(); }

        @Override
        public RemoteViews getViewAt(int pos) {
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.widget_hub_item);
            if (pos >= items.size()) return r;
            HubData.Item it = items.get(pos);
            r.setTextViewText(R.id.whi_title, it.title);
            r.setTextViewText(R.id.whi_sub, (it.late ? "\u23F0 " : "") + it.sub);
            r.setTextColor(R.id.whi_sub, it.late || it.urgent ? 0xFFFF6B6B : 0xFF8B949E);
            r.setViewVisibility(R.id.whi_sub, it.sub.isEmpty() ? View.GONE : View.VISIBLE);
            r.setInt(R.id.whi_bar, "setBackgroundColor", it.late || it.urgent ? 0xFFFF6B6B : 0xFF3FB68B);
            r.setOnClickFillInIntent(R.id.whi_row, new Intent().putExtra("open_kind", it.kind).putExtra("open_id", it.id));
            return r;
        }

        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int pos) { return pos; }
        @Override public boolean hasStableIds() { return false; }
    }
}
