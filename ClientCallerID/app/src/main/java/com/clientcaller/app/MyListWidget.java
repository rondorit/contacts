package com.clientcaller.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * "My list" as a home-screen widget: the same items in the same order as the screen. Tick = close, tap = open the
 * ticket / task itself, the arrow = one place up, the microphone = add by voice.
 */
public class MyListWidget extends AppWidgetProvider {
    private static final String REFRESH = "com.clientcaller.app.MYLIST_REFRESH";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c); }

    @Override
    public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        if (REFRESH.equals(i.getAction())) updateAll(c);
    }

    static void updateAll(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, MyListWidget.class));
            if (ids == null || ids.length == 0) return;
            int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            List<HubData.Item> items = MyList.items(c);
            int late = 0;
            for (HubData.Item it : items) if (it.late || it.urgent) late++;
            for (int id : ids) {
                RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_mylist);
                v.setTextViewText(R.id.wm_head, "\uD83D\uDDD2\uFE0F " + T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E9\u05DC\u05D9") + (items.isEmpty() ? "" : " \u00B7 " + items.size()) + (late > 0 ? " \u00B7 \u23F0" + late : ""));
                Intent open = new Intent(c, MyListActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                v.setOnClickPendingIntent(R.id.wm_head, PendingIntent.getActivity(c, 9960, open, fl));
                Intent say = new Intent(c, MyListActivity.class).putExtra(MyListActivity.EXTRA_VOICE, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                v.setOnClickPendingIntent(R.id.wm_voice, PendingIntent.getActivity(c, 9961, say, fl));
                v.setOnClickPendingIntent(R.id.wm_refresh, PendingIntent.getBroadcast(c, 9962, new Intent(c, MyListWidget.class).setAction(REFRESH), fl));
                Intent svc = new Intent(c, Service.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
                svc.setData(android.net.Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME)));
                v.setRemoteAdapter(R.id.wm_list, svc);
                v.setEmptyView(R.id.wm_list, R.id.wm_empty);
                v.setTextViewText(R.id.wm_empty, T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E8\u05D9\u05E7\u05D4 \u2013 \u05DC\u05D7\u05E5 \uD83C\uDFA4 \u05D5\u05D0\u05DE\u05D5\u05E8 \u05DE\u05D4 \u05D9\u05E9 \u05DC\u05DA \u05D4\u05D9\u05D5\u05DD"));
                v.setOnClickPendingIntent(R.id.wm_empty, PendingIntent.getActivity(c, 9963, say, fl));
                // a row: open / tick / up, through MyListGo (no screen of its own)
                Intent tpl = new Intent(c, MyListGo.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                v.setPendingIntentTemplate(R.id.wm_list, PendingIntent.getActivity(c, 9964, tpl, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
                m.updateAppWidget(id, v);
            }
            m.notifyAppWidgetViewDataChanged(ids, R.id.wm_list);
        } catch (Exception e) { Err.log(e); }
    }

    /** From the screen's menu: asks the launcher to put the widget on the home screen (or says how). */
    static void pin(Activity a) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(a);
            if (m.isRequestPinAppWidgetSupported() && m.requestPinAppWidget(new ComponentName(a, MyListWidget.class), null, null)) return;
        } catch (Exception e) { Err.log(e); }
        Toast.makeText(a, T.t("\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u05E2\u05DC \u05DE\u05E1\u05DA \u05D4\u05D1\u05D9\u05EA \u2190 \u05D5\u05D5\u05D9\u05D3\u05D2'\u05D8\u05D9\u05DD \u2190 On IT \u2190 \"\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E9\u05DC\u05D9\""), Toast.LENGTH_LONG).show();
    }

    public static class Service extends RemoteViewsService {
        @Override
        public RemoteViewsFactory onGetViewFactory(Intent intent) { return new Factory(getApplicationContext()); }
    }

    static final class Factory implements RemoteViewsService.RemoteViewsFactory {
        private final Context c;
        private List<HubData.Item> items = new ArrayList<>();
        private java.util.Map<String, String> stops = new java.util.HashMap<>();

        Factory(Context c) { this.c = c; }

        @Override public void onCreate() { }
        @Override public void onDataSetChanged() {
            try { items = MyList.items(c); } catch (Throwable e) { Err.log(e); items = new ArrayList<>(); }
            if (items.size() > 60) items = items.subList(0, 60);
            stops = MyList.routeTimes(c);
        }
        @Override public void onDestroy() { }
        @Override public int getCount() { return items.size(); }

        @Override
        public RemoteViews getViewAt(int pos) {
            RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.widget_mylist_item);
            if (pos >= items.size()) return r;
            HubData.Item it = items.get(pos);
            r.setTextViewText(R.id.wmi_title, it.title);
            String stop = stops.get(MyList.key(it.kind, it.id));
            String under = it.sub + (stop == null ? "" : (it.sub.isEmpty() ? "" : " \u00B7 ") + "\uD83D\uDE97" + (stop.isEmpty() ? "" : " " + stop));
            r.setTextViewText(R.id.wmi_sub, (it.late ? "\u23F0 " : "") + under);
            r.setTextColor(R.id.wmi_sub, it.late || it.urgent ? 0xFFFF6B6B : 0xFF8B949E);
            r.setViewVisibility(R.id.wmi_sub, under.isEmpty() ? View.GONE : View.VISIBLE);
            r.setViewVisibility(R.id.wmi_up, pos == 0 ? View.INVISIBLE : View.VISIBLE);
            r.setOnClickFillInIntent(R.id.wmi_open, fill(MyListGo.OPEN, it));
            r.setOnClickFillInIntent(R.id.wmi_done, fill(MyListGo.DONE, it));
            r.setOnClickFillInIntent(R.id.wmi_up, fill(MyListGo.UP, it));
            return r;
        }

        private static Intent fill(String act, HubData.Item it) {
            // the data makes each row's intent its own (extras alone are not compared)
            return new Intent().setData(android.net.Uri.parse("onit-mylist://" + act + "/" + it.kind + "/" + android.net.Uri.encode(it.id)))
                    .putExtra(MyListGo.EXTRA_ACT, act).putExtra(MyListGo.EXTRA_KIND, it.kind).putExtra(MyListGo.EXTRA_ID, it.id);
        }

        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int pos) { return pos; }
        @Override public boolean hasStableIds() { return false; }
    }
}
