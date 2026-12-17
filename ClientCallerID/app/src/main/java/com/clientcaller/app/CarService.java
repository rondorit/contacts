package com.clientcaller.app;

import android.content.Intent;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.car.app.CarAppService;
import androidx.car.app.CarContext;
import androidx.car.app.CarToast;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.ItemList;
import androidx.car.app.model.ListTemplate;
import androidx.car.app.model.Pane;
import androidx.car.app.model.PaneTemplate;
import androidx.car.app.model.Row;
import androidx.car.app.model.SectionedItemList;
import androidx.car.app.model.Template;
import androidx.car.app.validation.HostValidator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import androidx.car.app.constraints.ConstraintManager;
import org.json.JSONArray;
import org.json.JSONObject;




/**
 * On IT on the Android Auto display: open tickets and today's tasks,
 * with navigate to the client, call and "done". Turned on in the settings (Car.apply).
 * The app is not from Google Play, so Android Auto shows it only with "Unknown sources" on.
 */
public final class CarService extends CarAppService {

    private static final int MAX = 6;

    @NonNull
    @Override
    public HostValidator createHostValidator() {
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR;
    }

    @NonNull
    @Override
    public Session onCreateSession() {
        return new Session() {
            @NonNull
            @Override
            public Screen onCreateScreen(@NonNull Intent intent) {
                android.content.SharedPreferences sp = CallLogger.prefs(getCarContext());
                if (System.currentTimeMillis() - sp.getLong("car_cmd_auto", 0) > 3 * 3600_000L) {
                    sp.edit().putLong("car_cmd_auto", System.currentTimeMillis()).apply();
                    Car.console(getCarContext(), null, null);
                }
                return new Home(getCarContext());
            }
        };
    }

    // ------------------------------------------------------------------ home: a menu

    /** The most rows a list may show now (fewer while driving). */
    static int limit(CarContext c) {
        try { return Math.max(3, c.getCarService(ConstraintManager.class).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)); }
        catch (Throwable e) { return MAX; }
    }

    static final class Home extends Screen {
        Home(CarContext c) { super(c); }

        @NonNull
        @Override
        public Template onGetTemplate() {
            CarContext c = getCarContext();
            int open = 0, urgent = 0, tasks = 0, rems = 0;
            try { for (TicketDb.Ticket t : TicketDb.get(c).all()) if (t.isOpen()) { open++; if ("Urgent".equals(t.priority)) urgent++; } } catch (Throwable ignored) { Err.log(ignored); }
            long end = endOfToday();
            try { for (Tasks.Task t : Tasks.all(c)) if (!t.isDone() && (t.dueAt == 0 || t.dueAt <= end)) tasks++; } catch (Throwable ignored) { Err.log(ignored); }
            try { rems = RemindersScreen.today(c).size(); } catch (Throwable ignored) { Err.log(ignored); }
            String next = "";
            try {
                JSONObject r = RouteDay.load(c, RouteDay.dayStart(System.currentTimeMillis()));
                RouteDay.timeline(r);
                JSONObject nx = CarCommands.nextStop(r);
                if (nx != null) next = CarCommands.name(nx) + (nx.optLong("fix") > 0 ? " \u00B7 " + RouteDay.hm(nx.optLong("fix")) : "");
            } catch (Throwable ignored) { Err.log(ignored); }
            ItemList.Builder l = new ItemList.Builder();
            l.addItem(row("\uD83C\uDFA4 \u05E4\u05E7\u05D5\u05D3\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA", "\u05E0\u05E4\u05EA\u05D7\u05EA \u05E9\u05D9\u05D7\u05EA On IT \u2013 \u05DC\u05D5\u05D7\u05E6\u05D9\u05DD \u05EA\u05E9\u05D5\u05D1\u05D4 \u05D5\u05D0\u05D5\u05DE\u05E8\u05D9\u05DD \u05E4\u05E7\u05D5\u05D3\u05D4", () -> {
                Car.console(getCarContext(), null, null);
                CarToast.makeText(getCarContext(), T.t("\u05E9\u05D9\u05D7\u05EA \u05D4\u05E4\u05E7\u05D5\u05D3\u05D5\u05EA \u05E0\u05E4\u05EA\u05D7\u05D4 \u05D1\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA"), CarToast.LENGTH_LONG).show();
            }));
            l.addItem(row("\uD83D\uDDFA\uFE0F \u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD", next.isEmpty() ? "\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4" : "\u05D4\u05D1\u05D0\u05D4: " + next, () -> getScreenManager().push(new RouteScreen(getCarContext()))));
            l.addItem(row("\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD", "\u05DE\u05DB\u05DC \u05D4\u05D9\u05D5\u05DE\u05E0\u05D9\u05DD \u05E9\u05E0\u05D1\u05D7\u05E8\u05D5 \u05DC\u05DE\u05E1\u05DC\u05D5\u05DC", () -> getScreenManager().push(new MeetingsScreen(getCarContext()))));
            l.addItem(row("\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA", open + (urgent > 0 ? " \u00B7 " + urgent + " " + T.t("\u05D3\u05D7\u05D5\u05E4\u05D5\u05EA") : ""), () -> getScreenManager().push(new TicketsScreen(getCarContext()))));
            l.addItem(row("\u2705 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD", String.valueOf(tasks), () -> getScreenManager().push(new TasksScreen(getCarContext()))));
            l.addItem(row("\uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD", String.valueOf(rems), () -> getScreenManager().push(new RemindersScreen(getCarContext()))));
            return new ListTemplate.Builder().setTitle("On IT").setHeaderAction(Action.APP_ICON).setSingleList(l.build())
                    .setActionStrip(new ActionStrip.Builder().addAction(new Action.Builder().setTitle(T.t("\u05E8\u05E2\u05E0\u05DF")).setOnClickListener(this::invalidate).build()).build())
                    .build();
        }
    }

    static Row row(String title, String text, androidx.car.app.model.OnClickListener l) {
        Row.Builder b = new Row.Builder().setTitle(T.t(title)).setBrowsable(true).setOnClickListener(l);
        if (text != null && !text.isEmpty()) b.addText(T.t(text));
        return b.build();
    }

    // ------------------------------------------------------------------ tickets / tasks lists

    static final class TicketsScreen extends Screen {
        TicketsScreen(CarContext c) { super(c); }

        @NonNull
        @Override
        public Template onGetTemplate() {
            CarContext c = getCarContext();
            ItemList.Builder tickets = new ItemList.Builder().setNoItemsMessage(T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"));
            try {
                List<TicketDb.Ticket> all = new ArrayList<>();
                for (TicketDb.Ticket t : TicketDb.get(c).all()) if (t.isOpen()) all.add(t);
                Collections.sort(all, (a, b) -> {
                    int u = Boolean.compare("Urgent".equals(b.priority), "Urgent".equals(a.priority));
                    return u != 0 ? u : Long.compare(b.updated, a.updated);
                });
                int n = 0, max = limit(c);
                for (TicketDb.Ticket t : all) {
                    if (n++ >= max) break;
                    final long id = t.id;
                    tickets.addItem(new Row.Builder()
                            .setTitle(("Urgent".equals(t.priority) ? "\uD83D\uDD34 " : "") + "#" + t.id + " " + t.title)
                            .addText((t.clientName.isEmpty() ? "" : t.clientName + " \u2022 ") + He.status(t.status))
                            .setBrowsable(true)
                            .setOnClickListener(() -> getScreenManager().push(new TicketScreen(getCarContext(), id)))
                            .build());
                }
            } catch (Throwable ignored) { Err.log(ignored); }
            return new ListTemplate.Builder().setTitle(T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA")).setHeaderAction(Action.BACK).setSingleList(tickets.build()).build();
        }
    }

    static final class TasksScreen extends Screen {
        TasksScreen(CarContext c) { super(c); }

        @NonNull
        @Override
        public Template onGetTemplate() {
            CarContext c = getCarContext();
            ItemList.Builder tasks = new ItemList.Builder().setNoItemsMessage(T.t("\u05D0\u05D9\u05DF \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD"));
            try {
                long end = endOfToday();
                List<Tasks.Task> all = new ArrayList<>();
                for (Tasks.Task t : Tasks.all(c)) {
                    if (t.isDone()) continue;
                    if (t.dueAt > 0 && t.dueAt > end) continue;   // later days stay on the phone
                    all.add(t);
                }
                Collections.sort(all, (a, b) -> {
                    int h = Integer.compare(Tasks.rank(b.priority), Tasks.rank(a.priority));
                    if (h != 0) return h;
                    long x = a.dueAt == 0 ? Long.MAX_VALUE : a.dueAt, y = b.dueAt == 0 ? Long.MAX_VALUE : b.dueAt;
                    return Long.compare(x, y);
                });
                int n = 0, max = limit(c);
                for (Tasks.Task t : all) {
                    if (n++ >= max) break;
                    final long id = t.id;
                    String sub = (t.dueAt > 0 ? TicketDb.fmt(t.dueAt) : T.t("\u05DC\u05DC\u05D0 \u05DE\u05D5\u05E2\u05D3")) + (t.client.isEmpty() ? "" : " \u2022 " + t.client);
                    tasks.addItem(new Row.Builder()
                            .setTitle(("High".equals(t.priority) ? "\uD83D\uDD34 " : "") + t.title)
                            .addText(sub)
                            .setBrowsable(true)
                            .setOnClickListener(() -> getScreenManager().push(new TaskScreen(getCarContext(), id)))
                            .build());
                }
            } catch (Throwable ignored) { Err.log(ignored); }
            return new ListTemplate.Builder().setTitle(T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD")).setHeaderAction(Action.BACK).setSingleList(tasks.build()).build();
        }
    }

    // ------------------------------------------------------------------ the day's route

    static final class RouteScreen extends Screen {
        RouteScreen(CarContext c) { super(c); }

        @NonNull
        @Override
        public Template onGetTemplate() {
            CarContext c = getCarContext();
            ItemList.Builder l = new ItemList.Builder().setNoItemsMessage(T.t("\u05D0\u05D9\u05DF \u05EA\u05D7\u05E0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD. \u05DE\u05EA\u05DB\u05E0\u05E0\u05D9\u05DD \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF: \u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD."));
            try {
                JSONObject r = RouteDay.load(c, RouteDay.dayStart(System.currentTimeMillis()));
                RouteDay.timeline(r);
                JSONArray st = RouteDay.stops(r);
                int n = 0, max = limit(c);
                for (int i = 0; i < st.length() && n < max; i++) {
                    JSONObject x = st.optJSONObject(i);
                    if (x == null || x.optBoolean("done")) continue;
                    n++;
                    final String id = x.optString("id");
                    l.addItem(new Row.Builder().setTitle(n + ". " + CarCommands.name(x))
                            .addText(stopTime(x) + (x.optString("addr").isEmpty() ? "" : " \u2022 " + x.optString("addr")))
                            .setBrowsable(true)
                            .setOnClickListener(() -> getScreenManager().push(new StopScreen(getCarContext(), id)))
                            .build());
                }
            } catch (Throwable ignored) { Err.log(ignored); }
            return new ListTemplate.Builder().setTitle(T.t("\u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD")).setHeaderAction(Action.BACK).setSingleList(l.build())
                    .setActionStrip(new ActionStrip.Builder().addAction(new Action.Builder().setTitle(T.t("\u05E8\u05E2\u05E0\u05DF")).setOnClickListener(this::invalidate).build()).build())
                    .build();
        }
    }

    static String stopTime(JSONObject x) {
        if (x.optLong("here") > 0) return T.t("\u05D0\u05E6\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 \u05DE-") + RouteDay.hm(x.optLong("here"));
        if (x.optLong("fix") > 0) {
            String s = T.t("\u05D1\u05E9\u05E2\u05D4 ") + RouteDay.hm(x.optLong("fix"));
            if (!x.optBoolean("unknown") && x.optLong("drive") > 0) s += " \u2022 " + T.t("\u05E6\u05D0 \u05E2\u05D3 ") + RouteDay.hm(x.optLong("fix") - x.optLong("drive") * 60_000L - 5 * 60_000L);
            return s;
        }
        return x.optBoolean("unknown") ? T.t("\u05D6\u05DE\u05DF \u05D2\u05DE\u05D9\u05E9") : T.t("\u05D4\u05D2\u05E2\u05D4 ") + RouteDay.hm(x.optLong("arr"));
    }

    static final class StopScreen extends Screen {
        private final String id;

        StopScreen(CarContext c, String id) { super(c); this.id = id; }

        private JSONObject[] find() {
            JSONObject r = RouteDay.load(getCarContext(), RouteDay.dayStart(System.currentTimeMillis()));
            RouteDay.timeline(r);
            JSONArray st = RouteDay.stops(r);
            for (int i = 0; i < st.length(); i++) if (st.optJSONObject(i) != null && id.equals(st.optJSONObject(i).optString("id"))) return new JSONObject[]{r, st.optJSONObject(i)};
            return null;
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            JSONObject[] f = find();
            Pane.Builder p = new Pane.Builder();
            if (f == null) {
                p.addRow(new Row.Builder().setTitle(T.t("\u05D4\u05EA\u05D7\u05E0\u05D4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4")).build());
                return new PaneTemplate.Builder(p.build()).setTitle(T.t("\u05DE\u05E1\u05DC\u05D5\u05DC")).setHeaderAction(Action.BACK).build();
            }
            final JSONObject x = f[1];
            p.addRow(new Row.Builder().setTitle(CarCommands.name(x)).addText(x.optString("client").isEmpty() ? x.optString("src") : x.optString("title")).build());
            p.addRow(new Row.Builder().setTitle(stopTime(x)).addText(x.optInt("dur", RouteDay.DEFAULT_DUR) + T.t(" \u05D3\u05E7' \u05D0\u05E6\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7")).build());
            final String addr = x.optDouble("lat", 0) != 0 ? x.optDouble("lat") + "," + x.optDouble("lng") : x.optString("addr");
            if (!x.optString("addr").isEmpty()) p.addRow(new Row.Builder().setTitle(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA")).addText(x.optString("addr")).build());
            if (!addr.isEmpty()) p.addAction(navAction(this, addr));
            p.addAction(new Action.Builder().setTitle(T.t("\u2714 \u05E1\u05D9\u05D9\u05DE\u05EA\u05D9")).setOnClickListener(() -> {
                JSONObject[] g = find();
                if (g != null) {
                    try { g[1].put("done", true); if (g[1].optLong("here") == 0) g[1].put("here", System.currentTimeMillis()); } catch (Exception ignored) { Err.log(ignored); }
                    RouteDay.markSource(getCarContext(), g[1], true);
                    RouteDay.save(getCarContext(), g[0]);
                    RouteActivity.refresh(getCarContext());
                }
                CarToast.makeText(getCarContext(), T.t("\u05E1\u05D5\u05DE\u05DF \u05D1\u05D5\u05E6\u05E2"), CarToast.LENGTH_SHORT).show();
                getScreenManager().pop();
            }).build());
            ActionStrip.Builder strip = new ActionStrip.Builder();
            boolean any = false;
            if (!x.optString("phone").isEmpty()) {
                final String phone = x.optString("phone");
                strip.addAction(new Action.Builder().setTitle(T.t("\uD83D\uDCDE \u05D7\u05D9\u05D9\u05D2")).setOnClickListener(() -> {
                    try { getCarContext().startCarApp(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone))); } catch (Throwable e) { CarToast.makeText(getCarContext(), T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05D7\u05D9\u05D9\u05D2 \u05DE\u05D4\u05E8\u05DB\u05D1"), CarToast.LENGTH_LONG).show(); }
                }).build());
                strip.addAction(new Action.Builder().setTitle(T.t("\uD83D\uDCF2 \u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA")).setOnClickListener(() -> {
                    final CarContext cc = getCarContext();
                    new Thread(() -> {
                        String a = CarCommands.run(cc, "\u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA");
                        Car.console(cc, T.t("\u05D0\u05E0\u05D9 \u05D1\u05D3\u05E8\u05DA"), a);
                    }).start();
                    CarToast.makeText(cc, T.t("\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05DE\u05D7\u05DB\u05D4 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), CarToast.LENGTH_LONG).show();
                }).build());
                any = true;
            }
            PaneTemplate.Builder pt = new PaneTemplate.Builder(p.build()).setTitle(T.t("\u05EA\u05D7\u05E0\u05D4")).setHeaderAction(Action.BACK);
            if (any) pt.setActionStrip(strip.build());
            return pt.build();
        }
    }

    // ------------------------------------------------------------------ today's meetings (all the chosen calendars)

    static final class MeetingsScreen extends Screen {
        private volatile JSONArray loaded;

        MeetingsScreen(CarContext c) {
            super(c);
            final CarContext cc = c;
            new Thread(() -> {
                JSONObject r = CarCommands.today(cc);
                JSONArray out = new JSONArray();
                JSONArray st = RouteDay.stops(r);
                for (int i = 0; i < st.length(); i++) {
                    JSONObject x = st.optJSONObject(i);
                    String k = x == null ? "" : x.optString("kind");
                    if (x != null && x.optLong("fix") > 0 && ("meet".equals(k) || "cal".equals(k) || "ol".equals(k))) out.put(x);
                }
                loaded = out;
                new android.os.Handler(android.os.Looper.getMainLooper()).post(this::invalidate);
            }).start();
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            ListTemplate.Builder lt = new ListTemplate.Builder().setTitle(T.t("\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD")).setHeaderAction(Action.BACK);
            if (loaded == null) return lt.setLoading(true).build();
            ItemList.Builder l = new ItemList.Builder().setNoItemsMessage(T.t("\u05D0\u05D9\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD (\u05E2\u05DD \u05DE\u05E7\u05D5\u05DD)"));
            int max = limit(getCarContext());
            for (int i = 0; i < loaded.length() && i < max; i++) {
                JSONObject x = loaded.optJSONObject(i);
                final String id = x.optString("id");
                l.addItem(new Row.Builder().setTitle(RouteDay.hm(x.optLong("fix")) + " " + x.optString("title"))
                        .addText((x.optBoolean("done") ? "\u2705 " : "") + x.optString("addr") + (x.optString("src").isEmpty() ? "" : " \u2022 " + x.optString("src")))
                        .setBrowsable(true)
                        .setOnClickListener(() -> getScreenManager().push(new StopScreen(getCarContext(), id)))
                        .build());
            }
            return lt.setSingleList(l.build()).build();
        }
    }

    // ------------------------------------------------------------------ today's reminders

    static final class RemindersScreen extends Screen {
        RemindersScreen(CarContext c) { super(c); }

        /** Mine, not done, due by the end of today (not lists). */
        static List<JSONObject> today(android.content.Context c) {
            List<JSONObject> out = new ArrayList<>();
            JSONArray all = Reminders.all(c);
            long end = endOfToday();
            for (int i = 0; i < all.length(); i++) {
                JSONObject r = all.optJSONObject(i);
                if (r == null || r.optBoolean("done") || r.optBoolean("deleted") || r.optJSONArray("items") != null || !Reminders.mine(r)) continue;
                long w = r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when");
                if (w > 0 && w <= end) out.add(r);
            }
            Collections.sort(out, (a, b) -> Long.compare(a.optLong("when"), b.optLong("when")));
            return out;
        }

        @NonNull
        @Override
        public Template onGetTemplate() {
            ItemList.Builder l = new ItemList.Builder().setNoItemsMessage(T.t("\u05D0\u05D9\u05DF \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD"));
            int n = 0, max = limit(getCarContext());
            for (JSONObject r : today(getCarContext())) {
                if (n++ >= max) break;
                final String id = r.optString("id");
                final String phone = r.optString("phone");
                JSONObject pl = r.optJSONObject("place");
                l.addItem(new Row.Builder().setTitle(r.optString("text"))
                        .addText(TicketDb.fmt(r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when")) + (pl != null && !pl.optString("name").isEmpty() ? " \u2022 " + pl.optString("name") : ""))
                        .setOnClickListener(() -> getScreenManager().push(new ReminderScreen(getCarContext(), id)))
                        .setBrowsable(true)
                        .build());
            }
            return new ListTemplate.Builder().setTitle(T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD")).setHeaderAction(Action.BACK).setSingleList(l.build()).build();
        }
    }

    static final class ReminderScreen extends Screen {
        private final String id;

        ReminderScreen(CarContext c, String id) { super(c); this.id = id; }

        @NonNull
        @Override
        public Template onGetTemplate() {
            JSONObject r = null;
            JSONArray all = Reminders.all(getCarContext());
            for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null && id.equals(all.optJSONObject(i).optString("id"))) r = all.optJSONObject(i);
            Pane.Builder p = new Pane.Builder();
            if (r == null) {
                p.addRow(new Row.Builder().setTitle(T.t("\u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4")).build());
                return new PaneTemplate.Builder(p.build()).setTitle(T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA")).setHeaderAction(Action.BACK).build();
            }
            p.addRow(new Row.Builder().setTitle(r.optString("text")).addText(TicketDb.fmt(r.optLong("when"))).build());
            JSONObject pl = r.optJSONObject("place");
            if (!r.optBoolean("done")) p.addAction(new Action.Builder().setTitle(T.t("\u2714 \u05D1\u05D5\u05E6\u05E2")).setOnClickListener(() -> {
                Reminders.markDone(getCarContext(), id);
                CarToast.makeText(getCarContext(), T.t("\u05E1\u05D5\u05DE\u05DF \u05D1\u05D5\u05E6\u05E2"), CarToast.LENGTH_SHORT).show();
                getScreenManager().pop();
            }).build());
            if (pl != null && (pl.optDouble("lat", 0) != 0 || !pl.optString("address").isEmpty()))
                p.addAction(navAction(this, pl.optDouble("lat", 0) != 0 ? pl.optDouble("lat") + "," + pl.optDouble("lng") : pl.optString("address")));
            else if (!r.optString("phone").isEmpty()) p.addAction(callAction(this, r.optString("phone")));
            return new PaneTemplate.Builder(p.build()).setTitle(T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA")).setHeaderAction(Action.BACK).build();
        }
    }

    static long endOfToday() {
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, 23);
        k.set(java.util.Calendar.MINUTE, 59);
        k.set(java.util.Calendar.SECOND, 59);
        return k.getTimeInMillis();
    }

    // ------------------------------------------------------------------ ticket details

    static final class TicketScreen extends Screen {
        private final long id;

        TicketScreen(CarContext c, long id) { super(c); this.id = id; }

        @NonNull
        @Override
        public Template onGetTemplate() {
            CarContext c = getCarContext();
            TicketDb.Ticket t = TicketDb.get(c).load(id);
            Pane.Builder p = new Pane.Builder();
            if (t == null) {
                p.addRow(new Row.Builder().setTitle(T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4")).build());
                return new PaneTemplate.Builder(p.build()).setTitle("On IT").setHeaderAction(Action.BACK).build();
            }
            p.addRow(new Row.Builder().setTitle(t.title.isEmpty() ? "#" + t.id : t.title)
                    .addText(He.status(t.status) + " \u2022 " + He.priority(t.priority)).build());
            if (!t.clientName.isEmpty() || !t.clientPhone.isEmpty())
                p.addRow(new Row.Builder().setTitle(t.clientName.isEmpty() ? t.clientPhone : t.clientName)
                        .addText(t.clientPhone.isEmpty() ? T.t("\u05DC\u05E7\u05D5\u05D7") : t.clientPhone).build());
            if (!t.description.isEmpty())
                p.addRow(new Row.Builder().setTitle(T.t("\u05EA\u05D9\u05D0\u05D5\u05E8")).addText(shorten(t.description)).build());
            final String addr = Car.addressOf(c, t.clientName, t.clientPhone);
            if (!addr.isEmpty()) p.addRow(new Row.Builder().setTitle(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA")).addText(addr).build());
            addNavCall(this, p, addr, t.clientPhone);
            final String tt = "#" + t.id + " " + t.title;
            return new PaneTemplate.Builder(p.build()).setTitle(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id).setHeaderAction(Action.BACK)
                    .setActionStrip(new ActionStrip.Builder().addAction(new Action.Builder().setTitle("\uD83C\uDF99\uFE0F " + T.t("\u05D4\u05E2\u05E8\u05D4"))
                            .setOnClickListener(() -> getScreenManager().push(new CarVoiceNote(getCarContext(), "t:" + id, tt))).build()).build())
                    .build();
        }
    }

    // ------------------------------------------------------------------ task details

    static final class TaskScreen extends Screen {
        private final long id;

        TaskScreen(CarContext c, long id) { super(c); this.id = id; }

        @NonNull
        @Override
        public Template onGetTemplate() {
            CarContext c = getCarContext();
            Tasks.Task t = Tasks.load(c, id);
            Pane.Builder p = new Pane.Builder();
            if (t == null) {
                p.addRow(new Row.Builder().setTitle(T.t("\u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4")).build());
                return new PaneTemplate.Builder(p.build()).setTitle("On IT").setHeaderAction(Action.BACK).build();
            }
            p.addRow(new Row.Builder().setTitle(t.title.isEmpty() ? T.t("\u05DE\u05E9\u05D9\u05DE\u05D4") : t.title)
                    .addText((t.dueAt > 0 ? TicketDb.fmt(t.dueAt) : T.t("\u05DC\u05DC\u05D0 \u05DE\u05D5\u05E2\u05D3")) + " \u2022 " + Tasks.priorityHe(t.priority)).build());
            if (!t.client.isEmpty()) p.addRow(new Row.Builder().setTitle(t.client)
                    .addText(t.phone.isEmpty() ? T.t("\u05DC\u05E7\u05D5\u05D7") : t.phone).build());
            if (!t.notes.isEmpty()) p.addRow(new Row.Builder().setTitle(T.t("\u05D4\u05E2\u05E8\u05D5\u05EA")).addText(shorten(t.notes)).build());
            String addr = (t.lat != 0 || t.lng != 0)
                    ? String.format(java.util.Locale.US, "%.6f,%.6f", t.lat, t.lng)
                    : Car.addressOf(c, t.client, t.phone);
            if (!t.isDone()) {
                p.addAction(new Action.Builder().setTitle(T.t("\u2714 \u05D1\u05D5\u05E6\u05E2"))
                        .setOnClickListener(() -> {
                            Tasks.setDone(getCarContext(), id, true);
                            CarToast.makeText(getCarContext(), T.t("\u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05E1\u05D5\u05DE\u05E0\u05D4 \u05DB\u05D1\u05D5\u05E6\u05E2\u05D4"), CarToast.LENGTH_SHORT).show();
                            getScreenManager().pop();
                        }).build());
            }
            // A pane has room for two actions: done + navigate (or call when there is no address).
            if (!addr.isEmpty()) p.addAction(navAction(this, addr));
            else if (!t.phone.isEmpty()) p.addAction(callAction(this, t.phone));
            if (t.isDone() && !t.phone.isEmpty() && !addr.isEmpty()) p.addAction(callAction(this, t.phone));
            final String tt = t.title;
            return new PaneTemplate.Builder(p.build()).setTitle(T.t("\u05DE\u05E9\u05D9\u05DE\u05D4")).setHeaderAction(Action.BACK)
                    .setActionStrip(new ActionStrip.Builder().addAction(new Action.Builder().setTitle("\uD83C\uDF99\uFE0F " + T.t("\u05D4\u05E2\u05E8\u05D4"))
                            .setOnClickListener(() -> getScreenManager().push(new CarVoiceNote(getCarContext(), "k:" + id, tt))).build()).build())
                    .build();
        }
    }

    // ------------------------------------------------------------------ shared

    private static void addNavCall(Screen s, Pane.Builder p, String addr, String phone) {
        if (!addr.isEmpty()) p.addAction(navAction(s, addr));
        if (phone != null && !phone.isEmpty()) p.addAction(callAction(s, phone));
    }

    static Action navAction(Screen s, String addr) {
        return new Action.Builder().setTitle(T.t("\uD83E\uDDED \u05E0\u05D5\u05D5\u05D8")).setOnClickListener(() -> {
            String q = Place.isCoords(addr.replace(" ", "")) ? "geo:" + addr.replace(" ", "") + "?q=" + addr.replace(" ", "")
                    : "geo:0,0?q=" + Uri.encode(addr);
            try {
                s.getCarContext().startCarApp(new Intent(CarContext.ACTION_NAVIGATE, Uri.parse(q)));
            } catch (Throwable e) {
                CarToast.makeText(s.getCarContext(), T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05E0\u05D9\u05D5\u05D5\u05D8 \u05D1\u05E8\u05DB\u05D1"), CarToast.LENGTH_LONG).show();
            }
        }).build();
    }

    static Action callAction(Screen s, String phone) {
        return new Action.Builder().setTitle(T.t("\uD83D\uDCDE \u05D7\u05D9\u05D9\u05D2")).setOnClickListener(() -> {
            try {
                s.getCarContext().startCarApp(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone)));
            } catch (Throwable e) {
                CarToast.makeText(s.getCarContext(), T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05D7\u05D9\u05D9\u05D2 \u05DE\u05D4\u05E8\u05DB\u05D1"), CarToast.LENGTH_LONG).show();
            }
        }).build();
    }

    private static String shorten(String s) {
        String one = s.replace('\n', ' ').trim();
        return one.length() > 120 ? one.substring(0, 117) + "\u2026" : one;
    }
}

