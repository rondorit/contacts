package com.clientcaller.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * The field technician's home screen (from Ron's sketch): date, time, Hebrew date and holiday on top; big buttons for
 * tickets (open / new / added), tasks (open / new / added) and meetings (the next one today / new); below \u2013 the day:
 * right the schedule on a time line, left the order of the day (route stops and today's tasks); at the bottom \u2013
 * management and a page of your choice. Everything one-handed.
 */
public class HomeActivity extends DayActivity {
    private TextView clock, day;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() { @Override public void run() { setClock(); h.postDelayed(this, 30_000); } };
    private LinearLayout rows;

    private int dp(int v) { return Ui.dp(this, v); }

    @Override
    protected void top(LinearLayout page) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setGravity(Gravity.CENTER);
        head.setBackground(Theme.cardBg(this));
        head.setPadding(dp(12), dp(8), dp(12), dp(8));
        // One row: the time big on the right, the day and dates on the left
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        clock = Ui.text(this, "", 38, Theme.TEXT_PRIMARY, true);
        clock.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        clock.setTextDirection(View.TEXT_DIRECTION_LTR);
        head.addView(clock, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout dates = new LinearLayout(this);
        dates.setOrientation(LinearLayout.VERTICAL);
        dates.setGravity(Gravity.LEFT);
        day = Ui.text(this, "", 17, Theme.TEXT_PRIMARY, true);
        day.setGravity(Gravity.LEFT);
        day.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        dates.addView(day);
        String heb = JewishDates.hebrewToday(), hol = JewishDates.holidayToday();
        TextView hd = Ui.text(this, heb + (hol.isEmpty() ? "" : "  \u00B7  \uD83D\uDD4E " + hol), 14, hol.isEmpty() ? Theme.TEXT_SECONDARY : Theme.MINT, !hol.isEmpty());
        hd.setGravity(Gravity.LEFT);
        hd.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        dates.addView(hd);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, -2, 1f);
        dl.setMarginStart(dp(12));
        head.addView(dates, dl);
        page.addView(head, new LinearLayout.LayoutParams(-1, -2));
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        page.addView(rows, new LinearLayout.LayoutParams(-1, -2));
        setClock();
    }

    private void setClock() {
        if (clock == null) return;
        java.util.Date now = new java.util.Date();
        clock.setText(new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(now));
        String[] days = {"\u05E8\u05D0\u05E9\u05D5\u05DF", "\u05E9\u05E0\u05D9", "\u05E9\u05DC\u05D9\u05E9\u05D9", "\u05E8\u05D1\u05D9\u05E2\u05D9", "\u05D7\u05DE\u05D9\u05E9\u05D9", "\u05E9\u05D9\u05E9\u05D9", "\u05E9\u05D1\u05EA"};
        java.util.Calendar c = java.util.Calendar.getInstance();
        if (day != null) day.setText(T.t("\u05D9\u05D5\u05DD ") + T.t(days[c.get(java.util.Calendar.DAY_OF_WEEK) - 1]) + "  "
                + c.get(java.util.Calendar.DAY_OF_MONTH) + "/" + (c.get(java.util.Calendar.MONTH) + 1) + "/" + c.get(java.util.Calendar.YEAR));
    }

    @Override protected boolean columns() { return false; }   // the day (schedule + order of the day) opens from "\uD83D\uDCCB \u05E1\u05D9\u05DB\u05D5\u05DD \u05D9\u05D5\u05DE\u05D9"
    @Override protected String rightTitle() { return "\uD83D\uDD52 " + T.t("\u05DC\u05D5\"\u05D6"); }
    @Override protected String leftTitle() { return "\uD83D\uDDC2\uFE0F " + T.t("\u05E1\u05D3\u05E8 \u05D9\u05D5\u05DD"); }

    @Override
    protected void onResume() {
        super.onResume();
        buttons();
        Attend.refresh(this, this::buttons);
        Attend.schedule(this);
        Updater.auto(this);
        NotifCheck.auto(this);   // the phone's notifications: permission, channels, battery \u2013 fix when wrong
        h.removeCallbacks(tick);
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
        h.removeCallbacks(cdTick);
    }

    // ------------------------------------------------------------------ the big buttons

    private void buttons() {
        if (rows == null) return;
        rows.removeAllViews();
        long now = System.currentTimeMillis(), day = 86_400_000L;
        workShortcut();   // \uD83D\uDEE0\uFE0F work mode: on the app icon (long press)
        // the four modes: field \u00B7 driving \u00B7 office \u00B7 system (long press \u2013 the car / office / listening settings)
        LinearLayout md = new LinearLayout(this);
        md.setBaselineAligned(false);
        String cur = Modes.current(this);
        for (final String m : Modes.ALL) {
            if (!Modes.allowed(this, m)) continue;
            TextView t = Ui.text(this, Modes.name(m), 14, m.equals(cur) ? Theme.ON_MINT : Theme.TEXT_PRIMARY, true);
            t.setGravity(android.view.Gravity.CENTER);
            t.setPadding(0, dp(12), 0, dp(12));
            t.setBackground(Theme.shape(m.equals(cur) ? Theme.MINT : Theme.SURFACE_RAISED, 14, this));
            t.setOnClickListener(v -> Modes.open(this, m));
            t.setOnLongClickListener(v -> { Modes.settings(this, this::buttons); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (md.getChildCount() > 0) lp.setMarginStart(dp(8));   // 8dp like the tile grid: the tabs line up with the 2 columns   // equal widths across the full row, under the clock
            md.addView(t, lp);
        }
        LinearLayout.LayoutParams mdl = new LinearLayout.LayoutParams(-1, -2);
        mdl.bottomMargin = dp(6);
        rows.addView(md, mdl);
        // attendance is not on this screen any more (Ron's request): one of the 4 tiles can open it ("\u23F1\uFE0F \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA")
        if (false && Attend.ready() && Modules.on(this, Modules.ATTEND)) {
            boolean in = Attend.isIn(this);
            TextView ab = big(in ? "\uD83D\uDC4B \u05D9\u05E6\u05D9\u05D0\u05D4 \u00B7 " + Attend.hm(Attend.inAt(this)) + " \u00B7 " + Attend.dur(now - Attend.inAt(this)) : "\u2705 \u05DB\u05E0\u05D9\u05E1\u05D4", -1,
                    v -> Attend.toggle(this, this::buttons));
            if (!in) { ab.setTextColor(Theme.ON_MINT); ab.setBackground(Theme.shape(Theme.MINT, 16, this)); }
            row("\u23F1\uFE0F \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", ab, big("\uD83D\uDCCA \u05D3\u05D5\u05D7", -1, v -> startActivity(new Intent(this, AttendActivity.class))));
        }
        // tickets
        List<TicketDb.Ticket> open = new ArrayList<>(), added = new ArrayList<>();
        try {
            for (TicketDb.Ticket t : TicketDb.get(this).all()) {
                if (t.isOpen()) open.add(t);
                if (t.created > now - day) added.add(t);
            }
        } catch (Exception ignored) { }
        // tickets / tasks / meetings / reminders: one tile each, a 2\u00D72 grid (Ron's sketch) \u2013 tap: new by typing; long press: new by dictation
        TextView tkT = newTile("\uD83C\uDFAB " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"), open.size(),
                v -> startActivity(new Intent(this, QuickTicketActivity.class)),
                v -> startActivity(new Intent(this, QuickTicketActivity.class).putExtra("voice", true)));
        // tasks
        List<Tasks.Task> todo = new ArrayList<>(), tAdded = new ArrayList<>();
        try {
            for (Tasks.Task k : Tasks.all(this)) {
                if (k.doneAt == 0) todo.add(k);
                if (k.created > now - day) tAdded.add(k);
            }
        } catch (Exception ignored) { }
        TextView tsT = newTile("\u2705 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), todo.size(),
                v -> startActivity(new Intent(this, TasksActivity.class).putExtra("new", true)),
                v -> startActivity(new Intent(this, TasksActivity.class).putExtra("new", true).putExtra("voice", true)));
        // meetings: the next one today
        JSONObject next = null;
        int todayN = 0;
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 23); k.set(Calendar.MINUTE, 59);
        long end = k.getTimeInMillis();
        try {
            JSONArray ms = MeetingsActivity.Store.all(this);
            for (int i = 0; i < ms.length(); i++) {
                JSONObject m = ms.optJSONObject(i);
                if (m == null || m.optBoolean("deleted")) continue;
                long st = m.optLong("start"), en = Math.max(m.optLong("end"), st);
                if (st <= end && st > end - 24 * 3600_000L) todayN++;
                if (en < now || st > end) continue;
                if (next == null || st < next.optLong("start")) next = m;
            }
        } catch (Exception ignored) { }
        TextView mtT = newTile("\uD83D\uDCC5 " + T.t("\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD"), todayN,
                v -> startActivity(new Intent(this, MeetingsActivity.class).putExtra("pre", "{}")),
                v -> startActivity(new Intent(this, MeetingsActivity.class).putExtra("voice", true)));
        // reminders
        int remOpen = 0, remToday = 0;
        try {
            JSONArray rs = Reminders.all(this);
            long d0 = RouteDay.dayStart(now), d1 = d0 + day;
            for (int i = 0; i < rs.length(); i++) {
                JSONObject r = rs.optJSONObject(i);
                if (r == null || r.optBoolean("done") || r.optBoolean("deleted") || !Reminders.mine(r)) continue;
                if (r.optJSONArray("items") != null && r.optLong("when") == 0 && r.optJSONObject("place") == null) continue;   // a plain list
                remOpen++;
                long w = r.optLong("snooze") > 0 ? r.optLong("snooze") : r.optLong("when");
                if (w > 0 && w < d1) remToday++;
            }
        } catch (Exception ignored) { }
        TextView rmT = newTile("\uD83D\uDD14 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"), remOpen,
                v -> startActivity(new Intent(this, RemindersActivity.class).putExtra("new_rem", true)),
                v -> startActivity(new Intent(this, RemindersActivity.class).putExtra("voice", true)));
        grid2(tkT, tsT, dp(8));
        grid2(mtT, rmT, dp(8));
        TextView hint = Ui.text(this, T.t("\u05E0\u05D2\u05D9\u05E2\u05D4 \u2013 \u05D7\u05D3\u05E9 \u05D1\u05D4\u05E7\u05DC\u05D3\u05D4 \u00B7 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05D7\u05D3\u05E9 \u05D1\u05D4\u05DB\u05EA\u05D1\u05D4 \uD83C\uDFA4"), 12, Ui.MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(4), 0, 0);
        rows.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        // \u23F3 the countdown tile was taken off (Ron's request) \u2013 the timer is one of the screens for the 4 tiles
        if (false) {
        cd = big("", -1, v -> { if (cdOpen != null) cdOpen.run(); else timerMenu(); });
        if (android.os.Build.VERSION.SDK_INT >= 26) cd.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        cd.setTextSize(16);
        cd.setMaxLines(3);
        cd.setOnLongClickListener(v -> { timerMenu(); return true; });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, dp(84));
        sl.topMargin = dp(14);
        rows.addView(cd, sl);
        cdAt = 0;
        h.removeCallbacks(cdTick);
        h.post(cdTick);
        }
        // 8 tiles (4 + 4 more, Ron's request), each opens a screen of your choice (long press \u2013 change)
        for (int i = 0; i < 8; i += 2) grid2(slot("home_slot_" + i), slot("home_slot_" + (i + 1)), dp(i == 0 ? 10 : 8));
    }

    // ------------------------------------------------------------------ \u23F3 countdown

    private TextView cd;
    private long cdAt, cdEnd;          // when the target was computed; the moment counted down to
    private String cdWhat = "", cdSub = "";
    private Runnable cdOpen;
    private static final String TIMER_END = "home_timer_end", TIMER_NAME = "home_timer_name";

    private final Runnable cdTick = new Runnable() {
        @Override public void run() {
            if (cd == null) return;
            long now = System.currentTimeMillis();
            if (now - cdAt > 30_000 || (cdEnd > 0 && cdEnd < now)) { cdTarget(now); cdAt = now; }
            if (cdEnd <= 0) {
                cd.setText("\u23F1\uFE0F " + T.t("\u05D0\u05D9\u05DF \u05E2\u05D5\u05D3 \u05D9\u05E6\u05D9\u05D0\u05D4 \u05D0\u05D5 \u05E4\u05D2\u05D9\u05E9\u05D4 \u05D4\u05D9\u05D5\u05DD") + "\n" + T.t("\u05D4\u05E7\u05E9 \u2013 \u05D8\u05D9\u05D9\u05DE\u05E8"));
            } else {
                long left = Math.max(0, cdEnd - now) / 1000;
                String t = left >= 3600 ? (left / 3600) + ":" + two((left % 3600) / 60) + ":" + two(left % 60) : two(left / 60) + ":" + two(left % 60);
                cd.setText("\u23F3 " + t + "  " + cdWhat + "\n" + cdSub);
            }
            cd.setTextColor(cdEnd > 0 && cdEnd - now < 10 * 60_000L ? Theme.WARNING : Theme.TEXT_PRIMARY);
            h.postDelayed(this, 1000);
        }
    };

    private static String two(long v) { return v < 10 ? "0" + v : String.valueOf(v); }

    /** The nearest of: my timer, leaving for the next route stop, the next meeting. */
    private void cdTarget(long now) {
        cdEnd = 0; cdWhat = ""; cdSub = ""; cdOpen = null;
        long timer = CallLogger.prefs(this).getLong(TIMER_END, 0);
        if (timer > now) {
            cdEnd = timer;
            cdWhat = T.t("\u05D8\u05D9\u05D9\u05DE\u05E8");
            cdSub = "\u23F1\uFE0F " + CallLogger.prefs(this).getString(TIMER_NAME, "") + "  \u00B7  " + T.t("\u05E2\u05D3 ") + RouteDay.hm(timer) + "  \u00B7  " + T.t("\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05D1\u05D9\u05D8\u05D5\u05DC");
            cdOpen = this::timerMenu;
            return;
        }
        // the route: when to leave for the next stop not reached yet
        try {
            JSONObject r = RouteDay.load(this, now);
            RouteDay.timeline(r);
            JSONArray st = RouteDay.stops(r);
            for (int i = 0; i < st.length(); i++) {
                JSONObject x = st.optJSONObject(i);
                if (x == null || x.optBoolean("done") || x.optLong("here") > 0) continue;
                long drive = x.optLong("drive") * 60_000L, fix = x.optLong("fix");
                long leave = fix > 0 && x.optLong("arr") < fix ? fix - drive - 5 * 60_000L : x.optLong("arr") - drive;
                if (leave < now - 60_000L) continue;
                String name = x.optString("client").isEmpty() ? x.optString("title") : x.optString("client") + " \u2013 " + x.optString("title");
                cdEnd = leave;
                cdWhat = T.t("\u05E2\u05D3 \u05D4\u05D9\u05E6\u05D9\u05D0\u05D4");
                cdSub = "\uD83D\uDDFA\uFE0F " + name + "  \u00B7  " + T.t("\u05E6\u05D0 \u05D1-") + RouteDay.hm(leave) + (fix > 0 ? "  \u00B7  " + T.t("\u05E0\u05E7\u05D1\u05E2 \u05DC-") + RouteDay.hm(fix) : "");
                cdOpen = () -> startActivity(new Intent(this, RouteActivity.class));
                break;
            }
        } catch (Exception ignored) { }
        // the next meeting today (when it comes before leaving for the next stop)
        try {
            JSONArray ms = MeetingsActivity.Store.all(this);
            long d1 = RouteDay.dayStart(now) + 86_400_000L;
            JSONObject best = null;
            for (int i = 0; i < ms.length(); i++) {
                JSONObject m = ms.optJSONObject(i);
                if (m == null || m.optBoolean("deleted")) continue;
                long s = m.optLong("start");
                if (s <= now || s >= d1) continue;
                if (best == null || s < best.optLong("start")) best = m;
            }
            if (best != null && (cdEnd == 0 || best.optLong("start") < cdEnd)) {
                final String id = best.optString("id");
                cdEnd = best.optLong("start");
                cdWhat = T.t("\u05DC\u05E4\u05D2\u05D9\u05E9\u05D4");
                cdSub = "\uD83D\uDCC5 " + best.optString("title") + "  \u00B7  " + RouteDay.hm(cdEnd) + (best.optString("place").isEmpty() ? "" : "  \u00B7  \uD83D\uDCCD " + best.optString("place"));
                cdOpen = () -> startActivity(new Intent(this, MeetingsActivity.class).putExtra("show", id));
            }
        } catch (Exception ignored) { }
    }

    /** \u23F1\uFE0F A timer of my own (also set in the phone's clock, so it rings), the day screen. */
    private void timerMenu() {
        final long running = CallLogger.prefs(this).getLong(TIMER_END, 0);
        final int[] mins = {5, 10, 15, 20, 30, 45, 60, 90};
        List<String> items = new ArrayList<>();
        for (int m : mins) items.add("\u23F1\uFE0F " + m + " " + T.t("\u05D3\u05E7'"));
        items.add("\u270F\uFE0F " + T.t("\u05D6\u05DE\u05DF \u05D0\u05D7\u05E8\u2026"));
        if (running > System.currentTimeMillis()) items.add("\u26D4 " + T.t("\u05D1\u05D8\u05DC \u05D0\u05EA \u05D4\u05D8\u05D9\u05D9\u05DE\u05E8"));
        items.add("\uD83D\uDCCB " + T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D9\u05D5\u05DE\u05D9 \u2013 \u05DC\u05D5\"\u05D6 \u05D5\u05E1\u05D3\u05E8 \u05D9\u05D5\u05DD"));
        new AlertDialog.Builder(this).setTitle("\u23F3 " + T.t("\u05D8\u05D9\u05D9\u05DE\u05E8 \u05D5\u05E1\u05E4\u05D9\u05E8\u05D4 \u05DC\u05D0\u05D7\u05D5\u05E8"))
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    String it = items.get(w);
                    if (w < mins.length) startTimer(mins[w]);
                    else if (it.startsWith("\u270F\uFE0F")) {
                        final android.widget.EditText e = new android.widget.EditText(this);
                        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                        e.setHint(T.t("\u05D3\u05E7\u05D5\u05EA"));
                        new AlertDialog.Builder(this).setTitle(T.t("\u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA?")).setView(e)
                                .setPositiveButton(T.t("\u05D4\u05EA\u05D7\u05DC"), (q, z) -> { try { startTimer(Integer.parseInt(e.getText().toString().trim())); } catch (Exception ignored) { } })
                                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
                    } else if (it.startsWith("\u26D4")) {
                        CallLogger.prefs(this).edit().remove(TIMER_END).apply();
                        try { startActivity(new Intent(android.provider.AlarmClock.ACTION_DISMISS_TIMER).putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)); } catch (Exception ignored) { }
                        cdAt = 0;
                    } else startActivity(new Intent(this, DayActivity.class));
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    private void startTimer(int minutes) {
        if (minutes <= 0 || minutes > 24 * 60) return;
        CallLogger.prefs(this).edit().putLong(TIMER_END, System.currentTimeMillis() + minutes * 60_000L)
                .putString(TIMER_NAME, minutes + " " + T.t("\u05D3\u05E7'")).apply();
        cdAt = 0;
        // the phone's clock rings at the end (even when On IT is closed)
        try {
            startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                    .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, minutes * 60)
                    .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "On IT")
                    .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true));
        } catch (Exception e) {
            android.widget.Toast.makeText(this, T.t("\u05D4\u05D8\u05D9\u05D9\u05DE\u05E8 \u05E8\u05E5 \u05D1\u05DE\u05E1\u05DA; \u05E9\u05E2\u05D5\u05DF \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05DC\u05E6\u05DC\u05E6\u05D5\u05DC"), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** "\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4" also on the app icon (long press on On IT's icon in the phone's home screen). */
    private void workShortcut() {
        try {
            android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
            if (sm == null || !sm.getDynamicShortcuts().isEmpty()) return;
            Intent go = new Intent(this, WorkModeActivity.class).setAction(Intent.ACTION_VIEW);
            sm.setDynamicShortcuts(java.util.Collections.singletonList(new android.content.pm.ShortcutInfo.Builder(this, "work")
                    .setShortLabel(T.t("\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4"))
                    .setLongLabel("\uD83D\uDEE0\uFE0F " + T.t("\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4 \u2013 \u05D9\u05D3 \u05D0\u05D7\u05EA"))
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher))
                    .setIntent(go).build()));
        } catch (Exception ignored) { }
    }

    /** A tile that opens the screen chosen for it; empty \u2013 choose; long press \u2013 change. */
    private TextView slot(final String key) {
        final TextView b = big("", -1, null);
        final Runnable label = () -> {
            String k = CallLogger.prefs(this).getString(key, "");
            String t = "\u2B50 " + T.t("\u05D1\u05D7\u05E8 \u05DE\u05E1\u05DA\u2026");
            for (String[] p : PAGES) if (p[0].equals(k)) t = T.t(p[1]);
            b.setText(t);
        };
        label.run();
        b.setOnClickListener(v -> {
            String k = CallLogger.prefs(this).getString(key, "");
            if (k.isEmpty()) choosePage(key, label); else openPage(k);
        });
        b.setOnLongClickListener(v -> { choosePage(key, label); return true; });
        return b;
    }

    /** Tile height: bigger since attendance and the countdown left the screen. */
    private static final int TILE = 80;

    /** Tile height that fits the whole screen without scrolling: 2 rows of counts + 4 rows of chosen screens + the bottom bar
     *  (7 tile rows) under the clock and the modes; between 56 and 80 dp. */
    private int tile() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int h = (int) (m.heightPixels / m.density);
        return Math.max(56, Math.min(TILE, (h - 290) / 7));
    }

    /** A category tile: the count shown; tap \u2013 new by typing, long press \u2013 new by dictation (\uD83C\uDFA4). */
    private TextView newTile(String label, int n, View.OnClickListener typed, View.OnClickListener voice) {
        TextView b = big(label, n, typed);
        b.setOnLongClickListener(v -> { voice.onClick(v); return true; });
        b.setContentDescription(label + " \u2013 " + T.t("\u05E0\u05D2\u05D9\u05E2\u05D4: \u05D7\u05D3\u05E9 \u05D1\u05D4\u05E7\u05DC\u05D3\u05D4; \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4: \u05D1\u05D4\u05DB\u05EA\u05D1\u05D4"));
        return b;
    }

    /** Two equal tiles side by side \u2013 the same grid as the 4 tiles and the bottom bar. */
    private void grid2(TextView a, TextView b, int top) {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        g.setBaselineAligned(false);
        LinearLayout.LayoutParams la = new LinearLayout.LayoutParams(0, dp(tile()), 1f);
        la.setMarginEnd(dp(8));
        g.addView(a, la);
        g.addView(b, new LinearLayout.LayoutParams(0, dp(tile()), 1f));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.topMargin = top;
        rows.addView(g, gl);
    }

    private void row(String label, TextView... bs) {
        TextView l = Ui.text(this, label, 13, Theme.MINT, true);
        l.setPadding(dp(4), dp(12), dp(4), dp(4));
        l.setTextSize(15);
        rows.addView(l);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setBaselineAligned(false);   // a tile whose text wraps must not drop below the others
        for (int i = 0; i < bs.length; i++) {
            boolean narrow = "mic".equals(bs[i].getTag());   // the mic is also "new" (long press \u2013 typed)
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(tile()), narrow ? 0.6f : bs.length == 2 && i == 0 ? 2f : 1f);
            if (i < bs.length - 1) lp.setMarginEnd(dp(8));
            r.addView(bs[i], lp);
        }
        rows.addView(r, new LinearLayout.LayoutParams(-1, -2));
    }

    /** \uD83C\uDFA4 The "new" button: tap \u2013 new by voice (dictation); long press \u2013 new by typing. */
    private TextView mic(String what, View.OnClickListener voice, View.OnClickListener typed) {
        TextView b = big("\uD83C\uDFA4", -1, voice);
        b.setOnLongClickListener(v -> { typed.onClick(v); return true; });
        if (android.os.Build.VERSION.SDK_INT >= 26) b.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        b.setTextSize(31);
        b.setTag("mic");
        b.setContentDescription(what + " \u2013 " + T.t("\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4: \u05D4\u05E7\u05DC\u05D3\u05D4"));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Theme.MINT);
        g.setCornerRadius(dp(16));
        b.setBackground(g);
        return b;
    }

    /** A big button; n >= 0 shows a count. */
    private TextView big(String text, int n, View.OnClickListener l) {
        TextView b = Ui.text(this, text + (n >= 0 ? "  " + n : ""), 21, Theme.TEXT_PRIMARY, true);
        b.setGravity(Gravity.CENTER);
        b.setMaxLines(2);
        // shrinks to fit the tile (narrow tiles: "\u05E4\u05EA\u05D5\u05D7\u05D5\u05EA 7", "\u05D0\u05D9\u05DF \u05E2\u05D5\u05D3 \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD") instead of cutting the text
        if (android.os.Build.VERSION.SDK_INT >= 26)
            b.setAutoSizeTextTypeUniformWithConfiguration(11, 21, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setPadding(dp(6), 0, dp(6), 0);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(1), Theme.HAIRLINE);
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    private void listTickets(final List<TicketDb.Ticket> ts) {
        if (ts.isEmpty()) { android.widget.Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05D5\u05E1\u05E4\u05D5 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D1-24 \u05D4\u05E9\u05E2\u05D5\u05EA \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA"), android.widget.Toast.LENGTH_SHORT).show(); return; }
        String[] items = new String[ts.size()];
        for (int i = 0; i < ts.size(); i++) items[i] = (ts.get(i).isOpen() ? "\uD83D\uDFE2 " : "\u26AA ") + "#" + ts.get(i).id + " " + ts.get(i).title + (ts.get(i).clientName.isEmpty() ? "" : " \u00B7 " + ts.get(i).clientName);
        new AlertDialog.Builder(this).setTitle("\uD83C\uDD95 " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E9\u05E0\u05D5\u05E1\u05E4\u05D5 \u05D1-24 \u05D4\u05E9\u05E2\u05D5\u05EA \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA"))
                .setItems(items, (d, w) -> startActivity(new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, ts.get(w).id)))
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    private void listTasks(final List<Tasks.Task> ts) {
        if (ts.isEmpty()) { android.widget.Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05D5\u05E1\u05E4\u05D5 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05D1-24 \u05D4\u05E9\u05E2\u05D5\u05EA \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA"), android.widget.Toast.LENGTH_SHORT).show(); return; }
        String[] items = new String[ts.size()];
        for (int i = 0; i < ts.size(); i++) items[i] = (ts.get(i).doneAt > 0 ? "\u2714\uFE0F " : "") + ts.get(i).title + (ts.get(i).client.isEmpty() ? "" : " \u00B7 " + ts.get(i).client);
        new AlertDialog.Builder(this).setTitle("\uD83C\uDD95 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05E9\u05E0\u05D5\u05E1\u05E4\u05D5 \u05D1-24 \u05D4\u05E9\u05E2\u05D5\u05EA \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA"))
                .setItems(items, (d, w) -> startActivity(new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, ts.get(w).id)))
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    // ------------------------------------------------------------------ the left column: today's tasks too

    @Override
    protected void moreLeft() {
        List<Tasks.Task> today = new ArrayList<>();
        long d1 = day0 + 86_400_000L;
        try { for (Tasks.Task k : Tasks.all(this)) if (k.doneAt == 0 && k.dueAt > 0 && k.dueAt < d1) today.add(k); } catch (Exception ignored) { }
        if (today.isEmpty()) return;
        java.util.Collections.sort(today, (a, b) -> Long.compare(a.dueAt, b.dueAt));
        left.addView(title("\u2705 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05D4\u05D9\u05D5\u05DD")));
        for (final Tasks.Task k : today) {
            TextView v = Ui.text(this, (k.dueAt < day0 ? "\u26A0\uFE0F " : "") + k.title + (k.client.isEmpty() ? "" : "\n" + k.client), 14, Theme.TEXT_PRIMARY, false);
            v.setBackground(Theme.cardBg(this));
            v.setPadding(dp(10), dp(8), dp(10), dp(8));
            v.setOnClickListener(x -> startActivity(new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, k.id)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            left.addView(v, lp);
        }
    }

    // ------------------------------------------------------------------ the bottom bar: management + a chosen page

    private static final String[][] PAGES = {
            {"tickets", "\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"}, {"tasks", "\u2705 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"}, {"meet", "\uD83D\uDCC5 \u05D9\u05D5\u05DE\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"}, {"route", "\uD83D\uDDFA\uFE0F \u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD"}, {"routemap", "\uD83D\uDDFA\uFE0F \u05DE\u05E4\u05EA \u05D4\u05DE\u05E1\u05DC\u05D5\u05DC"}, {"monitor", "\uD83D\uDEF0\uFE0F \u05E0\u05D9\u05D8\u05D5\u05E8"},
            {"dash", "\uD83E\uDDE9 \u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9"}, {"dash2", "\uD83E\uDDE9 \u05DC\u05D5\u05D7 \u05D0\u05D9\u05E9\u05D9 2"}, {"dash3", "\uD83E\uDDE9 \u05DC\u05D5\u05D7 \u05D0\u05D9\u05E9\u05D9 3"}, {"hub", "\uD83C\uDFE0 \u05DE\u05E8\u05DB\u05D6"}, {"search", "\uD83D\uDD0E \u05D7\u05D9\u05E4\u05D5\u05E9"}, {"quotes", "\uD83D\uDCB0 \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8"}, {"rem", "\uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"},
            {"day", "\uD83D\uDCCB \u05E1\u05D9\u05DB\u05D5\u05DD \u05D9\u05D5\u05DE\u05D9"}, {"attend", "\u23F1\uFE0F \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA"}, {"timer", "\u23F3 \u05D8\u05D9\u05D9\u05DE\u05E8"}, {"plan", "\uD83D\uDCD0 \u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05DE\u05E1\u05E7\u05D9\u05E6\u05D4"}, {"speak", "\uD83D\uDD0A \u05D4\u05E7\u05E8\u05D0 \u05EA\u05D2\u05D5\u05D1\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"}, {"bots", "\uD83C\uDF9B\uFE0F \u05DC\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D4 \u2013 \u05D1\u05D5\u05D8\u05D9\u05DD"}, {"m_field", "\uD83D\uDEE0\uFE0F \u05DE\u05E1\u05DA \u05E9\u05D8\u05D7"}, {"m_drive", "\uD83D\uDE97 \u05DE\u05E1\u05DA \u05E0\u05D4\u05D9\u05D2\u05D4"}, {"m_office", "\uD83C\uDFE2 \u05DE\u05E1\u05DA \u05DE\u05E0\u05D4\u05DC\u05D4"}, {"m_system", "\u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u05DE\u05E2\u05E8\u05DB\u05EA"}, {"alu", "\uD83D\uDCCF \u05E1\u05E7\u05D9\u05E6\u05D5\u05EA \u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD"}, {"team", "\u2601\uFE0F \u05E6\u05D5\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF"}, {"lists", "\uD83D\uDCDD \u05E8\u05E9\u05D9\u05DE\u05D5\u05EA"}};

    @Override
    protected void bottom(LinearLayout page) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBaselineAligned(false);   // a label on two lines must not push its tile down
        bar.setPadding(0, dp(6), 0, dp(10));
        TextView mng = big("\u2699\uFE0F " + T.t("\u05E0\u05D9\u05D4\u05D5\u05DC"), -1, v -> startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
        final TextView fav = big("", -1, null);
        Runnable label = () -> {
            String k = CallLogger.prefs(this).getString("home_page", "");
            String t = "\u2B50 " + T.t("\u05D1\u05D7\u05E8 \u05D3\u05E3\u2026");
            for (String[] p : PAGES) if (p[0].equals(k)) t = T.t(p[1]);
            fav.setText(t);
        };
        label.run();
        fav.setOnClickListener(v -> {
            String k = CallLogger.prefs(this).getString("home_page", "");
            if (k.isEmpty()) choosePage("home_page", label); else openPage(k);
        });
        fav.setOnLongClickListener(v -> { choosePage("home_page", label); return true; });
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, dp(tile()), 1f);
        a.setMarginEnd(dp(8));
        bar.addView(mng, a);
        // \uD83D\uDEE0\uFE0F work mode was taken off the bar (Ron's request) \u2013 it stays on the app icon (long press) and in the "\u05E9\u05D8\u05D7" mode
        bar.addView(fav, new LinearLayout.LayoutParams(0, dp(tile()), 1f));
        page.addView(bar, new LinearLayout.LayoutParams(-1, -2));
    }

    private void choosePage(final String key, final Runnable after) {
        String[] names = new String[PAGES.length];
        for (int i = 0; i < PAGES.length; i++) names[i] = T.t(PAGES[i][1]);
        new AlertDialog.Builder(this).setTitle("\u2B50 " + T.t("\u05D0\u05D9\u05D6\u05D4 \u05D3\u05E3 \u05D9\u05E4\u05EA\u05D7 \u05D4\u05DB\u05E4\u05EA\u05D5\u05E8? (\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05D4\u05D7\u05DC\u05E4\u05D4)"))
                .setItems(names, (d, w) -> { CallLogger.prefs(this).edit().putString(key, PAGES[w][0]).apply(); after.run(); })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void openPage(String k) {
        Class<?> c;
        switch (k) {
            case "tickets": c = TicketsActivity.class; break;
            case "tasks": c = TasksActivity.class; break;
            case "meet": c = MeetingsActivity.class; break;
            case "route": c = RouteActivity.class; break;
            case "monitor": c = MonitorActivity.class; break;
            case "routemap": startActivity(new Intent(this, RouteActivity.class).putExtra("map", true)); return;
            case "dash": c = DashActivity.class; break;
            case "dash2": case "dash3": startActivity(new Intent(this, DashActivity.class).putExtra("board", k.charAt(4) - '0')); return;
            case "hub": c = HubActivity.class; break;
            case "search": c = SearchActivity.class; break;
            case "quotes": c = QuotesActivity.class; break;
            case "day": c = DayActivity.class; break;
            case "timer": timerMenu(); return;
            case "bots": startActivity(new Intent(this, BotHealthActivity.class)); return;
            case "m_field": Modes.open(this, Modes.FIELD); return;
            case "m_drive": Modes.open(this, Modes.DRIVE); return;
            case "m_office": Modes.open(this, Modes.OFFICE); return;
            case "m_system": Modes.open(this, Modes.SYSTEM); return;
            case "speak": startActivity(VoiceReplyActivity.intent(this)); return;
            case "plan": startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://rondorit.github.io/contacts/plan.html"))); return;
            case "alu": startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://rondorit.github.io/contacts/alu.html"))); return;
            case "attend": c = AttendActivity.class; break;
            case "team": c = CloudActivity.class; break;
            case "lists": startActivity(new Intent(this, RemindersActivity.class).putExtra("new_list", false)); return;
            default: c = RemindersActivity.class;
        }
        startActivity(new Intent(this, c));
    }
}
