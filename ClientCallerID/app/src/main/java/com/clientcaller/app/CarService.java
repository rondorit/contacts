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
                return new Home(getCarContext());
            }
        };
    }

    // ------------------------------------------------------------------ home: tickets + tasks

    static final class Home extends Screen {
        Home(CarContext c) { super(c); }

        @NonNull
        @Override
        public Template onGetTemplate() {
            CarContext c = getCarContext();
            ItemList.Builder tickets = new ItemList.Builder();
            int nt = 0;
            try {
                List<TicketDb.Ticket> all = new ArrayList<>();
                for (TicketDb.Ticket t : TicketDb.get(c).all()) if (t.isOpen()) all.add(t);
                Collections.sort(all, (a, b) -> {
                    int u = Boolean.compare("Urgent".equals(b.priority), "Urgent".equals(a.priority));
                    return u != 0 ? u : Long.compare(b.updated, a.updated);
                });
                for (TicketDb.Ticket t : all) {
                    if (nt++ >= MAX) break;
                    final long id = t.id;
                    tickets.addItem(new Row.Builder()
                            .setTitle(("Urgent".equals(t.priority) ? "\uD83D\uDD34 " : "") + "#" + t.id + " " + t.title)
                            .addText((t.clientName.isEmpty() ? "" : t.clientName + " \u2022 ") + He.status(t.status))
                            .setBrowsable(true)
                            .setOnClickListener(() -> getScreenManager().push(new TicketScreen(getCarContext(), id)))
                            .build());
                }
            } catch (Throwable ignored) { }

            ItemList.Builder tasks = new ItemList.Builder();
            int nk = 0;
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
                for (Tasks.Task t : all) {
                    if (nk++ >= MAX) break;
                    final long id = t.id;
                    String sub = (t.dueAt > 0 ? TicketDb.fmt(t.dueAt) : T.t("\u05DC\u05DC\u05D0 \u05DE\u05D5\u05E2\u05D3"))
                            + (t.client.isEmpty() ? "" : " \u2022 " + t.client);
                    tasks.addItem(new Row.Builder()
                            .setTitle(("High".equals(t.priority) ? "\uD83D\uDD34 " : "") + t.title)
                            .addText(sub)
                            .setBrowsable(true)
                            .setOnClickListener(() -> getScreenManager().push(new TaskScreen(getCarContext(), id)))
                            .build());
                }
            } catch (Throwable ignored) { }

            ListTemplate.Builder lt = new ListTemplate.Builder()
                    .setTitle("On IT")
                    .setHeaderAction(Action.APP_ICON)
                    .setActionStrip(new ActionStrip.Builder()
                            .addAction(new Action.Builder().setTitle(T.t("\u05E8\u05E2\u05E0\u05DF"))
                                    .setOnClickListener(this::invalidate).build())
                            .build());
            if (nt == 0 && nk == 0) {
                lt.setSingleList(new ItemList.Builder().setNoItemsMessage(T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u05D5\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD")).build());
            } else {
                if (nt > 0) lt.addSectionedList(SectionedItemList.create(tickets.build(), T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA")));
                if (nk > 0) lt.addSectionedList(SectionedItemList.create(tasks.build(), T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD")));
            }
            return lt.build();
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
            return new PaneTemplate.Builder(p.build()).setTitle(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id).setHeaderAction(Action.BACK).build();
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
            return new PaneTemplate.Builder(p.build()).setTitle(T.t("\u05DE\u05E9\u05D9\u05DE\u05D4")).setHeaderAction(Action.BACK).build();
        }
    }

    // ------------------------------------------------------------------ shared

    private static void addNavCall(Screen s, Pane.Builder p, String addr, String phone) {
        if (!addr.isEmpty()) p.addAction(navAction(s, addr));
        if (phone != null && !phone.isEmpty()) p.addAction(callAction(s, phone));
    }

    private static Action navAction(Screen s, String addr) {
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

    private static Action callAction(Screen s, String phone) {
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
