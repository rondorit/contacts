package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_FILE = 1;
    private static final int REQ_ROLE = 2;
    private static final int REQ_PERMS = 3;
    private static final int REQ_BACKUP = 4;
    private static final int REQ_RESTORE = 5;
    private static final int REQ_EXPORT = 6;
    private static final int REQ_ACCESS_SAVE = 7;
    private static final int REQ_ACCESS_SOURCE = 8;

    private static final String[] TAB_ICONS = {"\uD83C\uDFE0", "\uD83D\uDC65", "\uD83C\uDFAB", "\u2699\uFE0F"};
    private static final String[] TAB_NAMES = {T.t("\u05E8\u05D0\u05E9\u05D9"), T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"), T.t("\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA")};

    private int tab = 0;
    private final LinearLayout[] pages = new LinearLayout[4];
    private final android.widget.ScrollView[] scrolls = new android.widget.ScrollView[4];
    private final LinearLayout[] tabButtons = new LinearLayout[4];
    private TextView headerSub;
    private EditText search;
    private View tilesGap;
    private LinearLayout clientTiles;   // client action tiles: above the list, or below the results while searching
    private LinearLayout listBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.applyWindow(this);
        // \uD83D\uDCE6 first run after the setup link (not in a team yet): the code the setup page copied -> the setup screen
        if (savedInstanceState == null && Cloud.org().isEmpty()) {
            String setupCode = PkgSetupActivity.Companion.clip(this);
            if (!setupCode.isEmpty()) startActivity(new Intent(this, PkgSetupActivity.class).putExtra("code", setupCode));
        }
        // the hub is the first screen (this one stays underneath: "\u2630 all screens" there comes back here)
        if (savedInstanceState == null && Intent.ACTION_MAIN.equals(getIntent().getAction())) {
            Class<?> first = DashActivity.startClass(this);   // chosen in "my board" (default: the hub)
            if (first != null) startActivity(new Intent(this, first));
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(Theme.CANVAS);
        header.setPadding(dp(20), dp(16), dp(20), dp(12));
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        titleRow.addView(Theme.title(this, "On IT", Theme.TEXT_PRIMARY), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView find = Theme.title(this, "\uD83D\uDD0E", Theme.TEXT_PRIMARY);
        find.setPadding(dp(12), 0, dp(12), 0);
        find.setContentDescription(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05DB\u05DC\u05DC\u05D9"));
        find.setOnClickListener(v -> startActivity(new Intent(this, SearchActivity.class)));
        titleRow.addView(find);
        if (T.showLangButton()) titleRow.addView(T.langButton(this));
        header.addView(titleRow);
        headerSub = Theme.caption(this, "", Theme.TEXT_SECONDARY);
        header.addView(headerSub);
        final Class<?> startC = DashActivity.startClass(this);   // the chosen start screen (from "start screen" in management)
        TextView toHub = Theme.caption(this, "\uD83C\uDFE0 " + (startC == null ? T.t("\u05DE\u05E1\u05DA \u05DE\u05E8\u05D5\u05DB\u05D6") : DashActivity.startName(this)) + " \u203A", Theme.MINT);
        toHub.setPadding(0, dp(6), 0, 0);
        toHub.setOnClickListener(v -> startActivity(new Intent(this, startC == null ? HubActivity.class : startC)));
        header.addView(toHub);
        root.addView(header);

        // Pages
        android.widget.FrameLayout content = new android.widget.FrameLayout(this);
        for (int i = 0; i < 4; i++) {
            pages[i] = new LinearLayout(this);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            pages[i].setPadding(dp(12), dp(8), dp(12), dp(24));
            scrolls[i] = new android.widget.ScrollView(this);
            scrolls[i].setFillViewport(true);
            scrolls[i].addView(pages[i]);
            content.addView(scrolls[i]);
        }
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Clients page: search box stays, list below it
        search = new EditText(this);
        search.setHint(T.t("\uD83D\uDD0D  \u05D7\u05D9\u05E4\u05D5\u05E9 \u05DC\u05E4\u05D9 \u05E9\u05DD, \u05D8\u05DC\u05E4\u05D5\u05DF, \u05D7\u05DC\u05E7\u05D4\u2026"));
        search.setSingleLine(true);
        search.setBackground(Theme.fieldBg(this));
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        search.setTextColor(Theme.TEXT_PRIMARY);
        search.setHintTextColor(Theme.TEXT_TERTIARY);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { refreshList(); }
        });
        LinearLayout.LayoutParams slp = Ui.cardParams(this);
        slp.topMargin = dp(12);
        pages[1].addView(search, slp);
        List<View> clientActions = new ArrayList<>();
        clientActions.add(Ui.tile(this, "\u2795", T.t("\u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9"), "", 0, v -> startActivity(new Intent(this, ClientEditActivity.class))));
        clientActions.add(Ui.tile(this, "\uD83D\uDCE5", T.t("\u05D9\u05D9\u05D1\u05D5\u05D0"), T.t("\u05D0\u05E7\u05E1\u05DC / Access"), Ui.MUTED, v -> pickFile()));
        clientActions.add(Ui.tile(this, "\uD83D\uDCE4", T.t("\u05D9\u05D9\u05E6\u05D5\u05D0"), T.t("\u05DC\u05D0\u05E7\u05E1\u05DC"), Ui.MUTED, v -> startExport()));
        clientActions.add(Ui.tile(this, "\u2753", T.t("\u05DE\u05D9 \u05D6\u05D4?"), T.t("\u05DE\u05E1\u05E4\u05E8 \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8"), Ui.MUTED, v -> startActivity(new Intent(this, TeamNames.Who.class))));
        clientActions.add(Ui.tile(this, "\uD83D\uDCE5", T.t("\u05DC\u05D9\u05D3\u05D9\u05DD"), T.t("\u05E4\u05E0\u05D9\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA"), Ui.MUTED, v -> startActivity(new Intent(this, Leads.Board.class))));
        clientActions.add(Ui.tile(this, "\uD83E\uDD1D", T.t("\u05D4\u05E4\u05E0\u05D9\u05D5\u05EA"), T.t("\u05E2\u05DE\u05DC\u05D5\u05EA \u05D5\u05DE\u05D9\u05D3\u05E8\u05D2"), Ui.MUTED, v -> startActivity(new Intent(this, Referrals.Report.class))));
        tilesGap = new View(this);
        clientTiles = new LinearLayout(this);
        clientTiles.setOrientation(LinearLayout.VERTICAL);
        Ui.grid(this, clientTiles, clientActions, 4);
        pages[1].addView(clientTiles);
        clientTiles.addView(Ui.text(this, T.t("  \u05DC\u05D7\u05D9\u05E6\u05D4 \u05E2\u05DC \u05DC\u05E7\u05D5\u05D7 \u05E4\u05D5\u05EA\u05D7\u05EA \u05D0\u05EA \u05D4\u05DB\u05E8\u05D8\u05D9\u05E1, \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 - \u05E2\u05E8\u05D9\u05DB\u05D4"), 12, Ui.MUTED, false));
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        pages[1].addView(listBox);

        // Bottom tabs
        View tabsLine = new View(this);
        tabsLine.setBackgroundColor(Theme.HAIRLINE);
        root.addView(tabsLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        LinearLayout tabs = new LinearLayout(this);
        tabs.setBackgroundColor(Theme.SURFACE);
        tabs.setElevation(0);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout tb = new LinearLayout(this);
            tb.setOrientation(LinearLayout.VERTICAL);
            tb.setGravity(android.view.Gravity.CENTER);
            tb.setPadding(0, dp(8), 0, dp(8));
            TextView ic = Ui.text(this, TAB_ICONS[i], 22, Theme.TEXT_SECONDARY, false);
            ic.setGravity(android.view.Gravity.CENTER);
            ic.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            TextView nm = Ui.text(this, TAB_NAMES[i], 12, Theme.TEXT_SECONDARY, false);
            nm.setGravity(android.view.Gravity.CENTER);
            nm.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            tb.addView(ic);
            tb.addView(nm);
            tb.setOnClickListener(v -> showTab(idx));
            tabButtons[i] = tb;
            if (i == 2 && !Modules.on(this, Modules.TICKETS)) tb.setVisibility(View.GONE);
            tabs.addView(tb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(tabs);

        setContentView(root);
        He.rtl(this);
        installCrashCatcher();
        String lastCrash = CallLogger.prefs(this).getString("last_crash", "");
        if (!lastCrash.isEmpty()) {
            CallLogger.prefs(this).edit().remove("last_crash").commit();
            new AlertDialog.Builder(this).setTitle(T.t("\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E0\u05E1\u05D2\u05E8\u05D4 \u05D1\u05D2\u05DC\u05DC \u05E9\u05D2\u05D9\u05D0\u05D4"))
                    .setMessage(T.t("\u05E6\u05DC\u05DD \u05D0\u05EA \u05D4\u05DE\u05E1\u05DA \u05D5\u05E9\u05DC\u05D7 \u05DC\u05E7\u05DC\u05D5\u05D3:\n\n") + lastCrash)
                    .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), null).show();
        }
        Backup.scheduleReminder(this);
        Daily.schedule(this);
        try { Sync.start(this); } catch (Throwable ignored) { Err.log(ignored); }
        new Thread(() -> { try { Recurring.runDue(this); } catch (Throwable ignored) { Err.log(ignored); } }).start();
        showTab(Math.max(0, Math.min(3, getIntent().getIntExtra("tab", 0))));
        if (getIntent().getBooleanExtra(Backup.EXTRA_BACKUP, false)) startBackup();
    }

    private void showTab(int i) {
        if (i == 3 && tab != 3 && manageFull && manageStore != null) { manageFull = false; buildManage(manageStore); }   // manage opens as a search
        tab = i;
        for (int k = 0; k < 4; k++) {
            scrolls[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
            tabButtons[k].setBackground(k == i ? Theme.pillBg(this, Theme.MINT_CONTAINER) : null);
            ((TextView) tabButtons[k].getChildAt(0)).setTextColor(k == i ? Theme.MINT : Theme.TEXT_SECONDARY);
            ((TextView) tabButtons[k].getChildAt(1)).setTextColor(k == i ? Theme.MINT : Theme.TEXT_SECONDARY);
            ((TextView) tabButtons[k].getChildAt(1)).setTypeface(Theme.typeface(k == i ? 1 : 0));
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);   // e.g. the "new version" notification while the app is open
        openPendingTile();
    }

    /** Left with the Home button: coming back from the launcher opens the chosen start screen (not this one). */
    private boolean leftHome;

    private long ownStart;

    @Override
    public void startActivityForResult(Intent intent, int requestCode, Bundle options) {
        ownStart = android.os.SystemClock.uptimeMillis();   // opening a screen of ours is not "leaving the app"
        super.startActivityForResult(intent, requestCode, options);
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (android.os.SystemClock.uptimeMillis() - ownStart > 1500) leftHome = true;
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        if (!leftHome) return;
        leftHome = false;
        Class<?> first = DashActivity.startClass(this);
        if (first != null) startActivity(new Intent(this, first));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tasks.clearStale(this);   // badge = notifications in the shade: drop stale ones
        Geo.resume(this);   // a place chosen in Google Maps (fixed places)
        refresh();
        Updater.auto(this);
        NotifCheck.auto(this);   // the phone's notifications: permission, channels, battery \u2013 fix when wrong   // "a new version is available" (at most every 4 hours); from the notification \u2013 download now
    }

    private boolean setupDone() {
        // The "caller ID & spam app" role is optional: incoming calls are also caught from the phone state
        // (READ_PHONE_STATE + READ_CALL_LOG), so another app holding it (e.g. Truecaller) is fine.
        boolean role = true;
        // a team member (not the super user) gets the clients from the team cloud - no import needed here
        boolean clients = !Data.get(this).rows.isEmpty() || (Sync.on() && !Cloud.isOwner());
        return clients && hasPermissions() && Settings.canDrawOverlays(this) && role;
    }

    private void refresh() {
        ClientStore s = Data.get(this);
        List<TicketDb.Ticket> all = TicketDb.get(this).all();
        int open = 0, late = 0, today = 0;
        Calendar endOfDay = Calendar.getInstance();
        endOfDay.set(Calendar.HOUR_OF_DAY, 23);
        endOfDay.set(Calendar.MINUTE, 59);
        List<TicketDb.Ticket> upcoming = new ArrayList<>();
        for (TicketDb.Ticket t : all) {
            if (!t.isOpen()) continue;
            open++;
            if (t.isOverdue()) late++;
            if (t.followupAt > 0 && t.followupAt <= endOfDay.getTimeInMillis()) today++;
            upcoming.add(t);
        }
        java.util.Collections.sort(upcoming, (a, b) -> {
            long fa = a.followupAt == 0 ? Long.MAX_VALUE : a.followupAt;
            long fb = b.followupAt == 0 ? Long.MAX_VALUE : b.followupAt;
            return Long.compare(fa, fb);
        });
        headerSub.setText(s.rows.size() + T.t(" \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA  \u2022  ") + open + T.t(" \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA") + (late > 0 ? "  \u2022  " + late + T.t(" \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8") : ""));

        buildHome(s, open, late, today, upcoming);
        buildTickets(all, open, late, upcoming);
        buildManage(s);
        refreshList();
    }

    // ------------------------------------------------------------------ Home

    private void buildHome(ClientStore s, int open, int late, int today, List<TicketDb.Ticket> upcoming) {
        LinearLayout p = pages[0];
        p.removeAllViews();
        if (!setupDone()) {
            // say exactly what is missing; a tap fixes the first missing item directly
            final boolean noClients = Data.get(this).rows.isEmpty() && !(Sync.on() && !Cloud.isOwner());
            final boolean noPerms = !hasPermissions(), noOverlay = !Settings.canDrawOverlays(this);
            List<String> miss = new ArrayList<>();
            if (noClients) miss.add(T.t("\u05D9\u05D9\u05D1\u05D5\u05D0 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"));
            if (noPerms) miss.add(T.t("\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA (\u05D8\u05DC\u05E4\u05D5\u05DF, \u05D9\u05D5\u05DE\u05DF \u05E9\u05D9\u05D7\u05D5\u05EA, \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA, \u05D9\u05D5\u05DE\u05DF, \u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8)"));
            if (noOverlay) miss.add(T.t("\u05D4\u05E6\u05D2\u05D4 \u05DE\u05E2\u05DC \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA"));
            LinearLayout warn = Ui.rowCard(this, T.t("\u26A0\uFE0F  \u05D4\u05D4\u05D2\u05D3\u05E8\u05D4 \u05DC\u05D0 \u05D4\u05D5\u05E9\u05DC\u05DE\u05D4"),
                    T.t("\u05D7\u05E1\u05E8: ") + String.join(" \u00B7 ", miss) + T.t(" \u2013 \u05DC\u05D7\u05E5 \u05DC\u05D4\u05E9\u05DC\u05DE\u05D4"), "", 0, v -> {
                        if (noClients) showTab(3);
                        else if (noPerms) askPermissions();
                        else if (noOverlay) startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    });
            android.graphics.drawable.GradientDrawable warnBg = Theme.raisedBg(this);
            warnBg.setStroke(dp(1), Theme.WARNING);
            warn.setBackground(warnBg);
            p.addView(warn, Ui.cardParams(this));
        }
        p.addView(Ui.sectionTitle(this, T.t("\u05DE\u05D1\u05D8 \u05DE\u05D4\u05D9\u05E8")));
        List<View> stats = new ArrayList<>();
        if (Modules.on(this, Modules.TICKETS)) stats.add(Ui.stat(this, "\uD83C\uDFAB", String.valueOf(open), T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), Ui.PRIMARY, v -> openTickets(TicketsActivity.OPEN)));
        if (Modules.on(this, Modules.TICKETS)) stats.add(Ui.stat(this, "\u23F0", String.valueOf(late), T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"), late > 0 ? Ui.RED : Ui.GREEN, v -> openTickets(TicketsActivity.OVERDUE)));
        if (Modules.on(this, Modules.TICKETS)) stats.add(Ui.stat(this, "\uD83D\uDCC5", String.valueOf(today), T.t("\u05DE\u05E2\u05E7\u05D1\u05D9\u05DD \u05DC\u05D4\u05D9\u05D5\u05DD"), Ui.ORANGE, v -> openTickets(TicketsActivity.OPEN)));
        stats.add(Ui.stat(this, "\uD83D\uDC65", String.valueOf(s.rows.size()), T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), Ui.PRIMARY_DARK, v -> showTab(1)));
        Ui.grid(this, p, stats, 2);

        p.addView(Ui.sectionTitle(this, T.t("\u05E4\u05E2\u05D5\u05DC\u05D5\u05EA \u05DE\u05D4\u05D9\u05E8\u05D5\u05EA")));
        List<View> quick = new ArrayList<>();
        if (Modules.on(this, Modules.TICKETS)) quick.add(Ui.tile(this, "\uD83D\uDCDD", T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"), "", 0, v -> startActivity(new Intent(this, TicketActivity.class))));
        quick.add(Ui.tile(this, "\uD83D\uDC64", T.t("\u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9"), "", 0, v -> startActivity(new Intent(this, ClientEditActivity.class))));
        if (Modules.on(this, Modules.QUOTES)) quick.add(Ui.tile(this, "\uD83D\uDCB0", T.t("\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8"), "", 0, v -> startActivity(new Intent(this, QuotesActivity.class))));
        if (Acct.available(this)) quick.add(Ui.tile(this, "\uD83E\uDDFE", T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA"), "", 0, v -> startActivity(new Intent(this, AcctActivity.class))));
        quick.add(Ui.tile(this, "\uD83D\uDCC5", T.t("\u05D4\u05D9\u05D5\u05DD \u05E9\u05DC\u05D9"), "", 0, v -> startActivity(new Intent(this, TodayActivity.class))));
        quick.add(Ui.tile(this, "\uD83E\uDDE9", T.t("\u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9"), "", 0, v -> startActivity(new Intent(this, DashActivity.class))));
        quick.add(Ui.tile(this, "\uD83E\uDDE9", DashActivity.boardName(2), "", 0, v -> startActivity(new Intent(this, DashActivity.class).putExtra("board", 2))));
        quick.add(Ui.tile(this, "\uD83E\uDDE9", DashActivity.boardName(3), "", 0, v -> startActivity(new Intent(this, DashActivity.class).putExtra("board", 3))));
        if (Modules.on(this, Modules.MONITOR)) quick.add(Ui.tile(this, "\uD83D\uDEF0\uFE0F", T.t("\u05E0\u05D9\u05D8\u05D5\u05E8"), "", 0, v -> startActivity(new Intent(this, MonitorActivity.class))));
        if (Sync.admin()) quick.add(Ui.tile(this, "\uD83E\uDDEA", T.t("\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05E4\u05D9\u05D9\u05DC\u05D5\u05D8"), "", 0, v -> startActivity(new Intent(this, QaActivity.class))));
        quick.add(Ui.tile(this, "\uD83D\uDCC5", T.t("\u05DE\u05E1\u05DA \u05D4\u05D9\u05D5\u05DD"), "", 0, v -> startActivity(new Intent(this, DayActivity.class))));
        quick.add(Ui.tile(this, "\uD83D\uDDFA\uFE0F", T.t("\u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD"), "", 0, v -> startActivity(new Intent(this, RouteActivity.class))));
        if (Modules.on(this, Modules.TICKETS) || Modules.on(this, Modules.TASKS)) {
            int closedN = ClosedActivity.count(this);
            quick.add(Ui.tile(this, "\uD83C\uDFC1", T.t("\u05E0\u05E1\u05D2\u05E8\u05D5 \u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"), closedN == 0 ? "" : closedN + T.t(" \u05D1-7 \u05D9\u05DE\u05D9\u05DD"), 0, v -> startActivity(new Intent(this, ClosedActivity.class))));
        }
        int openTasks = Tasks.openCount(this);
        if (Modules.on(this, Modules.TASKS)) quick.add(Ui.tile(this, "\u2705", T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), openTasks == 0 ? "" : openTasks + T.t(" \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), 0, v -> startActivity(new Intent(this, TasksActivity.class))));
        if (Modules.on(this, Modules.PROJECTS)) quick.add(Ui.tile(this, "\uD83D\uDCD0", T.t("\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD"), T.t("\u05D2\u05D0\u05E0\u05D8"), 0, v -> startActivity(new Intent(this, ProjectsActivity.class))));
        if (Modules.on(this, Modules.CALENDAR)) quick.add(Ui.tile(this, "\uD83D\uDCC5", T.t("\u05D9\u05D5\u05DE\u05DF"), T.t("\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA"), 0, v -> startActivity(new Intent(this, MeetingsActivity.class))));
        if (Modules.on(this, Modules.REMINDERS)) quick.add(Ui.tile(this, "\uD83D\uDD14", T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"), T.t("\u05D5\u05D4\u05DB\u05DC \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"), 0, v -> startActivity(new Intent(this, RemindersActivity.class))));
        if (Modules.on(this, Modules.CALENDAR)) quick.add(Ui.tile(this, "\uD83C\uDFA4", T.t("\u05E4\u05D2\u05D9\u05E9\u05D4 \u05D1\u05E7\u05D5\u05DC"), T.t("\u05E2\u05DD AI"), 0, v -> startActivity(new Intent(this, MeetingsActivity.class).putExtra("voice", true))));
        if (Modules.on(this, Modules.REPORTS)) quick.add(Ui.tile(this, "\uD83D\uDCCA", T.t("\u05D3\u05D5\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"), "", 0, v -> startActivity(new Intent(this, ReportActivity.class))));
        if (Modules.on(this, Modules.REPORTS)) quick.add(Ui.tile(this, "\uD83D\uDCC8", T.t("\u05DC\u05D5\u05D7 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD"), "", 0, v -> startActivity(new Intent(this, StatsActivity.class))));
        long lastBk = CallLogger.prefs(this).getLong(Backup.KEY_LAST, 0);
        boolean oldBk = System.currentTimeMillis() - lastBk > 7L * 24 * 3600 * 1000;
        quick.add(Ui.tile(this, "\uD83D\uDCD6", T.t("\u05DE\u05D3\u05E8\u05D9\u05DA \u05DC\u05DE\u05E9\u05EA\u05DE\u05E9"), "", 0, v -> startActivity(new Intent(this, GuideActivity.class))));
        if (Links.allowed()) quick.add(Ui.tile(this, "\uD83D\uDD17", T.t("\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD"), T.t("\u05EA\u05D7\u05D6\u05D5\u05E7\u05EA \u05D4\u05DE\u05E2\u05E8\u05DB\u05EA"), 0, v -> Links.show(this)));
        quick.add(Ui.tile(this, "\u2601\uFE0F", T.t("\u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA"), T.t("\u05E0\u05D9\u05E1\u05D9\u05D5\u05E0\u05D9"), 0, v -> startActivity(new Intent(this, CloudActivity.class))));
        quick.add(Ui.tile(this, "\uD83D\uDCBE", T.t("\u05D2\u05D9\u05D1\u05D5\u05D9"), lastBk == 0 ? T.t("\u05DC\u05D0 \u05D1\u05D5\u05E6\u05E2") : TicketDb.fmt(lastBk).substring(0, 10),
                oldBk ? Ui.RED : Ui.GREEN, v -> startBackup()));
        quick.add(Ui.tile(this, "\u2699\uFE0F", T.t("\u05E0\u05D9\u05D4\u05D5\u05DC \u05D5\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA"), "", 0, v -> showTab(3)));
        Ui.grid(this, p, quick, 3);

        if (!Modules.on(this, Modules.TICKETS)) return;
        p.addView(Ui.sectionTitle(this, T.t("\u05DE\u05E2\u05E7\u05D1\u05D9\u05DD \u05E7\u05E8\u05D5\u05D1\u05D9\u05DD")));
        int shownCount = 0;
        for (TicketDb.Ticket t : upcoming) {
            if (t.followupAt == 0 || shownCount >= 5) break;
            p.addView(ticketCard(t), Ui.cardParams(this));
            shownCount++;
        }
        if (shownCount == 0) p.addView(Ui.text(this, T.t("   \u05D0\u05D9\u05DF \u05DE\u05E2\u05E7\u05D1\u05D9\u05DD \u05E4\u05EA\u05D5\u05D7\u05D9\u05DD \uD83D\uDC4D"), 14, Ui.MUTED, false));
    }

    private void openTickets(int filter) {
        startActivity(new Intent(this, TicketsActivity.class).putExtra(TicketsActivity.EXTRA_FILTER, filter));
    }

    private LinearLayout ticketCard(final TicketDb.Ticket t) {
        String badge;
        int color;
        if (t.isOverdue()) { badge = T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"); color = Ui.RED; }
        else if ("Urgent".equals(t.priority)) { badge = T.t("\u05D3\u05D7\u05D5\u05E3"); color = Ui.ORANGE; }
        else if (!t.isOpen()) { badge = T.t("\u05E1\u05D2\u05D5\u05E8\u05D4"); color = Ui.MUTED; }
        else { badge = He.status(t.status); color = Ui.PRIMARY; }
        String sub = "#" + t.id + "  \u2022  " + (t.clientName.isEmpty() ? T.t("\u05DC\u05DC\u05D0 \u05DC\u05E7\u05D5\u05D7") : t.clientName)
                + (t.followupAt > 0 && t.isOpen() ? T.t("\n\u05DE\u05E2\u05E7\u05D1: ") + TicketDb.fmt(t.followupAt) : "")
                + (t.provider.isEmpty() ? "" : T.t("\n\u05E0\u05D5\u05EA\u05DF \u05E9\u05D9\u05E8\u05D5\u05EA: ") + t.provider);
        return Ui.rowCard(this, t.title, sub, badge, color, v -> startActivity(
                new Intent(this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, t.id)));
    }

    // ------------------------------------------------------------------ Tickets

    private void buildTickets(List<TicketDb.Ticket> all, int open, int late, List<TicketDb.Ticket> openSorted) {
        LinearLayout p = pages[2];
        p.removeAllViews();
        int closed = 0;
        for (TicketDb.Ticket t : all) if (!t.isOpen()) closed++;
        p.addView(Ui.sectionTitle(this, T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA")));
        List<View> tiles = new ArrayList<>();
        tiles.add(Ui.tile(this, "\uD83D\uDCDD", T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"), "", 0, v -> startActivity(new Intent(this, TicketActivity.class))));
        tiles.add(Ui.tile(this, "\uD83D\uDCC2", T.t("\u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), String.valueOf(open), Ui.PRIMARY, v -> openTickets(TicketsActivity.OPEN)));
        tiles.add(Ui.tile(this, "\u23F0", T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"), String.valueOf(late), late > 0 ? Ui.RED : Ui.MUTED, v -> openTickets(TicketsActivity.OVERDUE)));
        tiles.add(Ui.tile(this, "\u2705", T.t("\u05E1\u05D2\u05D5\u05E8\u05D5\u05EA"), String.valueOf(closed), Ui.MUTED, v -> openTickets(TicketsActivity.CLOSED)));
        tiles.add(Ui.tile(this, "\uD83D\uDDC2\uFE0F", T.t("\u05D4\u05DB\u05DC"), String.valueOf(all.size()), Ui.MUTED, v -> openTickets(TicketsActivity.ALL)));
        tiles.add(Ui.tile(this, "\uD83D\uDCCA", T.t("\u05D3\u05D5\u05D7"), "", 0, v -> startActivity(new Intent(this, ReportActivity.class))));
        Ui.grid(this, p, tiles, 3);
        p.addView(Ui.sectionTitle(this, T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA")));
        int n = 0;
        for (TicketDb.Ticket t : openSorted) {
            if (n++ >= 30) break;
            p.addView(ticketCard(t), Ui.cardParams(this));
        }
        if (openSorted.isEmpty()) p.addView(Ui.text(this, T.t("   \u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \uD83D\uDC4D"), 14, Ui.MUTED, false));
    }

    // ------------------------------------------------------------------ Manage

    private EditText manageSearch;
    /** false: the manage tab opens as a search (tiles by relevance); true: the full page by categories. */
    private boolean manageFull;
    private static final int REQ_MANAGE_VOICE = 41;
    private LinearLayout manageBody;
    private ClientStore manageStore;
    private String manageQuery = "";
    private int manageHits;

    /** Manage: a search box (stays while typing) above the tiles, which it filters. */
    private void buildManage(ClientStore s) {
        LinearLayout outer = pages[3];
        outer.removeAllViews();
        manageStore = s;
        if (manageSearch == null) {
            manageSearch = new EditText(this);
            manageSearch.setHint(T.t("\uD83D\uDD0D  \u05D7\u05D9\u05E4\u05D5\u05E9 \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA: \u05D2\u05E8\u05E1\u05D4, \u05D2\u05D9\u05D1\u05D5\u05D9, \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4, \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA\u2026"));
            manageSearch.setSingleLine(true);
            manageSearch.setBackground(Theme.fieldBg(this));
            manageSearch.setPadding(dp(16), dp(12), dp(16), dp(12));
            manageSearch.setTextColor(Theme.TEXT_PRIMARY);
            manageSearch.setHintTextColor(Theme.TEXT_TERTIARY);
            manageSearch.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence q, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence q, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable e) {
                    manageQuery = e.toString().trim();
                    if (manageStore != null && manageBody != null) fillManage(manageStore);
                }
            });
        }
        if (manageSearch.getParent() != null) ((android.view.ViewGroup) manageSearch.getParent()).removeView(manageSearch);
        // the search row: \uD83D\uDD0D type or \uD83C\uDFA4 say what you look for \u00B7 next to it \u2013 into the full manage page (by categories)
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBaselineAligned(false);
        row.addView(manageSearch, new LinearLayout.LayoutParams(0, dp(54), 1f));
        TextView mic = Ui.text(this, "\uD83C\uDFA4", 24, Theme.ON_MINT, true);
        mic.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.GradientDrawable mg = new android.graphics.drawable.GradientDrawable();
        mg.setColor(Theme.MINT);
        mg.setCornerRadius(dp(14));
        mic.setBackground(mg);
        mic.setContentDescription(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05D1\u05E7\u05D5\u05DC"));
        mic.setOnClickListener(v -> {
            try {
                startActivityForResult(new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                        .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, T.t("\u05DE\u05D4 \u05DC\u05D7\u05E4\u05E9 \u05D1\u05E0\u05D9\u05D4\u05D5\u05DC?")), REQ_MANAGE_VOICE);
            } catch (Exception e) { android.widget.Toast.makeText(this, T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D4\u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF"), android.widget.Toast.LENGTH_SHORT).show(); }
        });
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(dp(54), dp(54));
        ml.setMarginStart(dp(8));
        row.addView(mic, ml);
        TextView full = Ui.text(this, manageFull ? "\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9") : "\u2699\uFE0F " + T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05E0\u05D9\u05D4\u05D5\u05DC"), 14, Theme.TEXT_PRIMARY, true);
        full.setGravity(android.view.Gravity.CENTER);
        full.setPadding(dp(10), 0, dp(10), 0);
        full.setBackground(Theme.fieldBg(this));
        full.setOnClickListener(v -> { manageFull = !manageFull; buildManage(manageStore); });
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-2, dp(54));
        fl.setMarginStart(dp(8));
        // the settings tree is always shown (typing searches): no switch between "search" and "full"
        LinearLayout.LayoutParams slp = Ui.cardParams(this);
        slp.topMargin = dp(12);
        outer.addView(row, slp);
        manageBody = new LinearLayout(this);
        manageBody.setOrientation(LinearLayout.VERTICAL);
        outer.addView(manageBody, new LinearLayout.LayoutParams(-1, -2));
        fillManage(s);
    }

    /** The categories of \u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC, in order: {title, tile titles\u2026}. A tile not listed goes to "\u2699\uFE0F \u05E2\u05D5\u05D3 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA". */
    private static final String[][] CATS = {
            {"\uD83D\uDD04 \u05D2\u05E8\u05E1\u05D4, \u05E2\u05D6\u05E8\u05D4 \u05D5\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA", "\u05D1\u05D3\u05D5\u05E7 \u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD", "\u05DE\u05D3\u05E8\u05D9\u05DA \u05D4\u05E7\u05DE\u05D4 \u05D5\u05E6'\u05E7\u05DC\u05D9\u05E1\u05D8\u05D9\u05DD", "\u05DE\u05D3\u05E8\u05D9\u05DA \u05DC\u05DE\u05E9\u05EA\u05DE\u05E9", "\u05DE\u05D3\u05E8\u05D9\u05DA \u05E4\u05E7\u05D5\u05D3\u05D5\u05EA \u05E7\u05D5\u05DC\u05D9\u05D5\u05EA", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05D7\u05DC\u05D5\u05E0\u05D9\u05EA", "\u05DE\u05E6\u05D1 \u05D4\u05D3\u05DE\u05D9\u05D4", "\u05E9\u05E4\u05D4 / Language"},
            {"\uD83D\uDC51 \u05DE\u05E0\u05D4\u05DC-\u05E2\u05DC", "\u05E9\u05D5\u05EA\u05E4\u05D9 On IT", "\u05E6\u05D9\u05DC\u05D5\u05DD \u05DB\u05DC \u05D4\u05DE\u05E1\u05DB\u05D9\u05DD", "\u05DE\u05D5\u05E0\u05D9\u05DD", "\u05E1\u05E4\u05E7\u05D9\u05DD \u05D5\u05D0\u05E0\u05E9\u05D9 \u05DE\u05E7\u05E6\u05D5\u05E2", "\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD", "\u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA"},
            {"\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D5\u05E9\u05D9\u05E8\u05D5\u05EA", "\u05D3\u05D5\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA", "\u05DC\u05D5\u05D7 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD", "\u05E9\u05D3\u05D5\u05EA \u05D7\u05D5\u05D1\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4", "\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D5\u05EA", "\u05D0\u05E0\u05E9\u05D9 \u05E6\u05D5\u05D5\u05EA", "\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA", "\u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E1\u05D2\u05D9\u05E8\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4", "\u05EA\u05D1\u05E0\u05D9\u05D5\u05EA \u05D4\u05D5\u05D3\u05E2\u05D4", "\u05E1\u05E7\u05E8 \u05E9\u05D1\u05D9\u05E2\u05D5\u05EA \u05E8\u05E6\u05D5\u05DF", "\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA", "\u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4", "\u05EA\u05D7\u05D6\u05D5\u05E7\u05D4 \u05DE\u05D7\u05D6\u05D5\u05E8\u05D9\u05EA"},
            {"\uD83D\uDCB0 \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D5\u05EA\u05D5\u05DB\u05E0\u05D9\u05D5\u05EA", "\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05DE\u05E1\u05E7\u05D9\u05E6\u05D4", "\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8", "\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF"},
            {"\uD83D\uDC65 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA", "\u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9", "\u05D9\u05D9\u05D1\u05D5\u05D0", "\u05D9\u05D9\u05E6\u05D5\u05D0 \u05DC\u05D0\u05E7\u05E1\u05DC", "\u05E2\u05D3\u05DB\u05D5\u05DF \u05E7\u05D5\u05D1\u05E5 Access", "\u05E2\u05DE\u05D5\u05D3\u05EA \u05E9\u05DD", "\u05E2\u05DE\u05D5\u05D3\u05D5\u05EA \u05D8\u05DC\u05E4\u05D5\u05DF", "\u05DB\u05EA\u05D5\u05D1\u05EA \u05DC\u05E0\u05D9\u05D5\u05D5\u05D8", "\u05E9\u05D3\u05D5\u05EA \u05DE\u05D5\u05E1\u05EA\u05E8\u05D9\u05DD"},
            {"\uD83D\uDCDE \u05E9\u05D9\u05D7\u05D5\u05EA", "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05EA\u05E7\u05E9\u05E8", "\u05E9\u05DE\u05D9\u05E8\u05EA \u05E9\u05D9\u05D7\u05D4", "\u05DE\u05E1\u05E4\u05E8\u05D9\u05DD \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8\u05D9\u05DD", "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8", "\u05E9\u05D9\u05D7\u05D4 \u05E9\u05DC\u05D0 \u05E0\u05E2\u05E0\u05EA\u05D4 \u2190 \u05DE\u05E9\u05D9\u05DE\u05D4", "\u05EA\u05DE\u05DC\u05D5\u05DC \u05E9\u05D9\u05D7\u05D5\u05EA", "\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA"},
            {"\uD83D\uDCC5 \u05D9\u05D5\u05DE\u05DF", "\u05D9\u05D5\u05DE\u05DF \u05DC\u05E9\u05D9\u05D7\u05D5\u05EA", "\u05D9\u05D5\u05DE\u05E0\u05D9\u05DD \u05DE\u05D7\u05D5\u05D1\u05E8\u05D9\u05DD", "\u05E1\u05D5\u05D2 \u05E8\u05D9\u05E9\u05D5\u05DD \u05D1\u05D9\u05D5\u05DE\u05DF", "\u05D6\u05D9\u05DE\u05D5\u05E0\u05D9\u05DD \u05DE\u05D4\u05D9\u05D5\u05DE\u05DF"},
            {"\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D5\u05DE\u05D9\u05D9\u05DC", "\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DE\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05E9\u05D9\u05D7\u05D4 \u05E9\u05DC\u05D0 \u05E0\u05E2\u05E0\u05EA\u05D4 \u2190 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE\u05D4\u05D1\u05D5\u05D8", "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 / \u05D8\u05DC\u05D2\u05E8\u05DD \u05DC\u05E9\u05DC\u05D9\u05D7\u05D4", "\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D5\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05D7\u05D9\u05D1\u05D5\u05E8 Outlook"},
            {"\uD83D\uDCF1 \u05DE\u05E1\u05DB\u05D9\u05DD \u05D5\u05E9\u05D9\u05DE\u05D5\u05E9", "\u05DE\u05E1\u05DA \u05D4\u05E4\u05EA\u05D9\u05D7\u05D4", "\u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9 \u2013 \u05E2\u05E8\u05D9\u05DB\u05D4", "\u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05E7\u05D1\u05D5\u05E2\u05D9\u05DD", "\u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", "\u05E4\u05EA\u05D9\u05D7\u05D4 \u05D1\u05E7\u05D5\u05DC \u2013 \u05DC\u05E7\u05D5\u05D7 \u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC", "\u05D4\u05E9\u05D4\u05D9\u05D9\u05EA \u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF", "Android Auto"},
            {"\uD83D\uDD10 \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05D5\u05D0\u05D1\u05D8\u05D7\u05D4", "\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA", "\u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u05D5\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA", "\u05D4\u05E6\u05D2\u05D4 \u05DE\u05E2\u05DC \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA", "\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05D7\u05D9\u05E7\u05D4", "\u05E0\u05E2\u05D9\u05DC\u05EA \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"},
            {"\uD83D\uDCBE \u05D2\u05D9\u05D1\u05D5\u05D9", "\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD", "\u05D2\u05D9\u05D1\u05D5\u05D9 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9", "\u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D2\u05D9\u05D1\u05D5\u05D9", "\u05E1\u05D9\u05DB\u05D5\u05DD \u05D1\u05D5\u05E7\u05E8"}};

    /** Extra words a tile is found by in the search (other spellings, what it is for). */
    private static final String[][] KEYS = {
            {"\u05D1\u05D3\u05D5\u05E7 \u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD", "\u05D2\u05E8\u05E1\u05D4 \u05D2\u05D9\u05E8\u05E1\u05D4 \u05D2\u05E8\u05E1\u05D0 \u05E2\u05D3\u05DB\u05D5\u05DF \u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D4\u05EA\u05E7\u05E0\u05D4 \u05D4\u05D5\u05E8\u05D3\u05D4 apk version update"},
            {"\u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E1\u05D2\u05D9\u05E8\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4", "\u05E1\u05D9\u05DB\u05D5\u05DD \u05E1\u05D2\u05D9\u05E8\u05D4 \u05E1\u05D2\u05D9\u05E8\u05EA \u05E1\u05D9\u05D5\u05DD \u05D8\u05D9\u05E4\u05D5\u05DC \u05E9\u05DC\u05D9\u05D7\u05D4 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D1\u05D5\u05D8 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 \u05DC\u05D0 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC\u05E9\u05D0\u05D5\u05DC summary close"},
            {"\u05DE\u05D3\u05E8\u05D9\u05DA \u05D4\u05E7\u05DE\u05D4 \u05D5\u05E6'\u05E7\u05DC\u05D9\u05E1\u05D8\u05D9\u05DD", "\u05D4\u05E7\u05DE\u05D4 \u05D4\u05E7\u05DE\u05EA \u05D4\u05EA\u05E7\u05E0\u05D4 \u05DC\u05D4\u05EA\u05E7\u05D9\u05DF \u05D4\u05EA\u05E7\u05E0\u05EA \u05E6\u05E7\u05DC\u05D9\u05E1\u05D8 \u05E6'\u05E7\u05DC\u05D9\u05E1\u05D8 \u05E8\u05E9\u05D9\u05DE\u05D4 \u05E8\u05E9\u05D9\u05DE\u05EA \u05D1\u05D3\u05D9\u05E7\u05D4 \u05D4\u05D5\u05E8\u05D0\u05D5\u05EA \u05D0\u05D9\u05DA \u05DE\u05E7\u05D9\u05DE\u05D9\u05DD \u05D0\u05E8\u05D2\u05D5\u05DF \u05D7\u05D3\u05E9 \u05E1\u05D5\u05DB\u05DF \u05E0\u05D9\u05D8\u05D5\u05E8 \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05E7\u05D5\u05D3 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9 \u05E7\u05DC\u05D9\u05D8\u05D4 \u05D8\u05DB\u05E0\u05D0\u05D9 \u05D7\u05D3\u05E9 \u05D0\u05D9\u05E9 \u05E6\u05D5\u05D5\u05EA \u05D4\u05D6\u05DE\u05E0\u05D4 onboarding setup checklist install"},
            {"\u05DE\u05D3\u05E8\u05D9\u05DA \u05DC\u05DE\u05E9\u05EA\u05DE\u05E9", "\u05E2\u05D6\u05E8\u05D4 \u05D4\u05E1\u05D1\u05E8 \u05DE\u05D3\u05E8\u05D9\u05DA guide help pdf"},
            {"\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA", "\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05E0\u05D5\u05D8\u05D9\u05E4\u05D9\u05E7\u05E6\u05D9\u05D4 notification \u05D7\u05DC\u05D5\u05DF \u05E7\u05D5\u05E4\u05E5 \u05E6\u05DC\u05D9\u05DC \u05E8\u05D8\u05D8 \u05DC\u05D0 \u05DE\u05E7\u05D1\u05DC"},
            {"\u05E9\u05E4\u05D4 / Language", "\u05E9\u05E4\u05D4 \u05D0\u05E0\u05D2\u05DC\u05D9\u05EA \u05E2\u05E8\u05D1\u05D9\u05EA \u05E4\u05D5\u05E8\u05D8\u05D5\u05D2\u05D6\u05D9\u05EA english language"},
            {"\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA", "\u05D4\u05E8\u05E9\u05D0\u05D4 \u05D0\u05D9\u05E9\u05D5\u05E8 permission"},
            {"\u05E0\u05E2\u05D9\u05DC\u05EA \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4", "\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E7\u05D5\u05D3 \u05D8\u05D1\u05D9\u05E2\u05EA \u05D0\u05E6\u05D1\u05E2 \u05E0\u05E2\u05D9\u05DC\u05D4 lock"},
            {"\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD", "\u05D2\u05D9\u05D1\u05D5\u05D9 backup \u05E9\u05DE\u05D9\u05E8\u05D4"},
            {"\u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D2\u05D9\u05D1\u05D5\u05D9", "\u05E9\u05D7\u05D6\u05D5\u05E8 restore"},
            {"\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05D1\u05D5\u05D8 whatsapp bot meta"},
            {"\u05D7\u05D9\u05D1\u05D5\u05E8 Outlook", "\u05DE\u05D9\u05D9\u05DC \u05D0\u05D9\u05DE\u05D9\u05D9\u05DC email outlook microsoft \u05D9\u05D5\u05DE\u05DF"},
            {"\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05EA\u05E7\u05E9\u05E8", "\u05E9\u05D9\u05D7\u05D4 \u05E0\u05DB\u05E0\u05E1\u05EA caller id \u05D7\u05DC\u05D5\u05E0\u05D9\u05EA"},
            {"\u05DE\u05D5\u05E0\u05D9\u05DD", "\u05E2\u05DC\u05D5\u05D9\u05D5\u05EA \u05E2\u05DC\u05D5\u05EA \u05DB\u05E1\u05E3 \u05DE\u05D7\u05D9\u05E8 \u05E4\u05D9\u05EA\u05D5\u05D7"},
            {"\u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA", "\u05E2\u05E0\u05DF \u05E6\u05D5\u05D5\u05EA cloud ai \u05EA\u05E7\u05E8\u05D4"},
            {"\u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u05D5\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA", "\u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u05EA\u05E4\u05E7\u05D9\u05D3\u05D9\u05DD role"},
            {"\u05DE\u05E1\u05DA \u05D4\u05E4\u05EA\u05D9\u05D7\u05D4", "\u05DE\u05E1\u05DA \u05D1\u05D9\u05EA \u05E4\u05EA\u05D9\u05D7\u05D4 \u05E9\u05D8\u05D7 home"},
            {"Android Auto", "\u05E8\u05DB\u05D1 \u05D0\u05D5\u05D8\u05D5 car"},
            {"\u05D0\u05DB\u05D9\u05E4\u05EA \u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", "\u05D0\u05DB\u05D9\u05E4\u05D4 \u05E8\u05DE\u05D5\u05EA \u05D0\u05D1\u05D8\u05D7\u05D4 \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u05E9\u05E2\u05D5\u05DF \u05D8\u05DB\u05E0\u05D0\u05D9 \u05D8\u05D1\u05D9\u05E2\u05EA \u05D0\u05E6\u05D1\u05E2 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05D6\u05D5\u05D9\u05E3 \u05D7\u05E8\u05D9\u05D2\u05D9\u05DD \u05D0\u05D9\u05E9\u05D5\u05E8 \u05E9\u05E2\u05D5\u05EA"},
            {"\u05DE\u05E6\u05D1 \u05D4\u05D1\u05D5\u05D8\u05D9\u05DD", "\u05D1\u05D5\u05D8 \u05D1\u05D3\u05D9\u05E7\u05D4 \u05DE\u05E6\u05D1 \u05EA\u05E7\u05D9\u05DF \u05E4\u05E2\u05D9\u05DC \u05DB\u05D1\u05D5\u05D9 \u05D4\u05E4\u05E2\u05DC\u05D4 \u05DB\u05D9\u05D1\u05D5\u05D9 \u05E1\u05D8\u05D8\u05D5\u05E1 health meta \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E2\u05E1\u05E7\u05D9 business"},
            {"\u05E9\u05DC\u05D9\u05D7\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05E9\u05DC\u05D7 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E0\u05D2\u05D9\u05E9\u05D5\u05EA accessibility \u05DC\u05D7\u05D9\u05E6\u05D4 \u05E9\u05DC\u05D9\u05D7\u05D4 \u05D4\u05E9\u05D1 \u05D1\u05E7\u05D5\u05DC"},
            {"\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05DE\u05D4\u05E6'\u05D0\u05D8", "\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E6\u05D0\u05D8 \u05D4\u05D1\u05D8\u05D7\u05D4 \u05D0\u05EA\u05E7\u05E9\u05E8 \u05E4\u05D2\u05D9\u05E9\u05D4 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05D5\u05D6 \u05D6\u05D9\u05D4\u05D5\u05D9 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9"},
            {"\u05D4\u05E7\u05E8\u05D0\u05EA \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA", "\u05D4\u05E7\u05E8\u05D0\u05D4 \u05E7\u05D5\u05DC \u05D4\u05E7\u05E8\u05D0 \u05EA\u05E9\u05D5\u05D1\u05D4 \u05EA\u05D2\u05D5\u05D1\u05D4 \u05D3\u05D9\u05D1\u05D5\u05E8 speak tts \u05E8\u05DE\u05E7\u05D5\u05DC"},
            {"\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05DE\u05E1\u05E7\u05D9\u05E6\u05D4", "\u05E1\u05E7\u05D9\u05E6\u05D4 \u05E9\u05E8\u05D8\u05D5\u05D8 \u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05E1\u05E8\u05D9\u05E7\u05D4 \u05E6\u05D9\u05DC\u05D5\u05DD \u05DB\u05EA\u05D1 \u05D9\u05D3 \u05DE\u05EA\u05D0\u05E8 \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05E0\u05E7\u05D5\u05D3\u05D5\u05EA \u05E8\u05E9\u05EA dxf pdf plan"}};

    private final java.util.Map<View, String> manageKeys = new java.util.HashMap<>();
    private List<View> managePool;
    static final String EXTRA_TILE = "open_tile";

    /** From the general search: \u2699\uFE0F manage opens and the tile asked for is "tapped". */
    private void openPendingTile() {
        final String want = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_TILE);
        if (want == null || managePool == null) return;
        getIntent().removeExtra(EXTRA_TILE);
        for (final View t : managePool) {
            if (!want.equals(tileTitle(t))) continue;
            showTab(3);
            t.post(t::performClick);
            return;
        }
    }

    private static String tileTitle(View t) {
        // the tile: icon, title, status \u2013 the title is the second text
        java.util.List<String> texts = new java.util.ArrayList<>();
        collectTexts(t, texts);
        return texts.size() >= 2 ? texts.get(1).trim() : texts.isEmpty() ? "" : texts.get(0).trim();
    }

    private static void collectTexts(View v, java.util.List<String> out) {
        if (v instanceof TextView) { out.add(((TextView) v).getText().toString()); return; }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTexts(g.getChildAt(i), out);
        }
    }

    /**
     * \u2699\uFE0F The settings tree: {level, group, tile titles\u2026} - one place, by who uses it. Levels: "me" everyone, "admin" managers
     * (and a phone without a team), "owner" the super user, "plat" the platform's manager. Each group folds; a tile in no
     * group goes to "\u2699\uFE0F \u05E2\u05D5\u05D3 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA" (under "me"). The same tree will drive the web app and Windows.
     */
    private static final String[][] TREE = {
            {"me", "\uD83D\uDCF1 \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05D5\u05D4\u05DE\u05E1\u05DB\u05D9\u05DD", "\u05DE\u05E1\u05DA \u05D4\u05E4\u05EA\u05D9\u05D7\u05D4", "\u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9 \u2013 \u05E2\u05E8\u05D9\u05DB\u05D4", "\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA", "\u05D4\u05E6\u05D2\u05D4 \u05DE\u05E2\u05DC \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA", "\u05E0\u05E2\u05D9\u05DC\u05EA \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4", "\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05D7\u05D9\u05E7\u05D4", "Android Auto", "\u05E9\u05E4\u05D4 / Language", "\u05E4\u05EA\u05D9\u05D7\u05D4 \u05D1\u05E7\u05D5\u05DC \u2013 \u05DC\u05E7\u05D5\u05D7 \u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC", "\u05D4\u05E9\u05D4\u05D9\u05D9\u05EA \u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF", "\u05DE\u05E6\u05D1 \u05D4\u05D3\u05DE\u05D9\u05D4"},
            {"me", "\uD83D\uDCDE \u05E9\u05D9\u05D7\u05D5\u05EA", "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05EA\u05E7\u05E9\u05E8", "\u05E9\u05DE\u05D9\u05E8\u05EA \u05E9\u05D9\u05D7\u05D4", "\u05DE\u05E1\u05E4\u05E8\u05D9\u05DD \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8\u05D9\u05DD", "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8", "\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05DB\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA", "\u05E9\u05D9\u05D7\u05D4 \u05E9\u05DC\u05D0 \u05E0\u05E2\u05E0\u05EA\u05D4 \u2190 \u05DE\u05E9\u05D9\u05DE\u05D4", "\u05EA\u05DE\u05DC\u05D5\u05DC \u05E9\u05D9\u05D7\u05D5\u05EA", "\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05D7\u05DC\u05D5\u05E0\u05D9\u05EA"},
            {"me", "\uD83D\uDCC5 \u05D9\u05D5\u05DE\u05DF", "\u05D9\u05D5\u05DE\u05DF \u05DC\u05E9\u05D9\u05D7\u05D5\u05EA", "\u05D9\u05D5\u05DE\u05E0\u05D9\u05DD \u05DE\u05D7\u05D5\u05D1\u05E8\u05D9\u05DD", "\u05E1\u05D5\u05D2 \u05E8\u05D9\u05E9\u05D5\u05DD \u05D1\u05D9\u05D5\u05DE\u05DF", "\u05D6\u05D9\u05DE\u05D5\u05E0\u05D9\u05DD \u05DE\u05D4\u05D9\u05D5\u05DE\u05DF", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05DE\u05D4\u05E6'\u05D0\u05D8"},
            {"me", "\uD83D\uDCAC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D5\u05DE\u05D9\u05D9\u05DC", "\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DE\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 / \u05D8\u05DC\u05D2\u05E8\u05DD \u05DC\u05E9\u05DC\u05D9\u05D7\u05D4", "\u05E9\u05DC\u05D9\u05D7\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D5\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05D4\u05E7\u05E8\u05D0\u05EA \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA", "\u05D7\u05D9\u05D1\u05D5\u05E8 Outlook"},
            {"me", "\uD83D\uDCCD \u05DE\u05D9\u05E7\u05D5\u05DD \u05D5\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", "\u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05E7\u05D1\u05D5\u05E2\u05D9\u05DD", "\u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD"},
            {"me", "\uD83D\uDD14 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05D5\u05E1\u05D9\u05DB\u05D5\u05DD \u05D1\u05D5\u05E7\u05E8", "\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA", "\u05E1\u05D9\u05DB\u05D5\u05DD \u05D1\u05D5\u05E7\u05E8"},
            {"me", "\uD83D\uDCBE \u05D2\u05D9\u05D1\u05D5\u05D9", "\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD", "\u05D2\u05D9\u05D1\u05D5\u05D9 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9", "\u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D2\u05D9\u05D1\u05D5\u05D9"},
            {"me", "\uD83D\uDC64 \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D5\u05D4\u05E2\u05D6\u05E8\u05D4", "\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D5\u05D4\u05D0\u05E8\u05D2\u05D5\u05DF", "\u05D9\u05E9 \u05DC\u05D9 \u05E7\u05D5\u05D3 \u05D4\u05EA\u05E7\u05E0\u05D4", "\u05D1\u05D3\u05D5\u05E7 \u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD", "\u05DE\u05D3\u05E8\u05D9\u05DA \u05DC\u05DE\u05E9\u05EA\u05DE\u05E9", "\u05DE\u05D3\u05E8\u05D9\u05DA \u05E4\u05E7\u05D5\u05D3\u05D5\u05EA \u05E7\u05D5\u05DC\u05D9\u05D5\u05EA", "\u05E9\u05D5\u05EA\u05E4\u05D9 On IT"},
            {"admin", "\uD83D\uDC65 \u05E6\u05D5\u05D5\u05EA", "\u05E6\u05D5\u05D5\u05EA \u05D5\u05D4\u05D6\u05DE\u05E0\u05D5\u05EA", "\u05D0\u05E0\u05E9\u05D9 \u05E6\u05D5\u05D5\u05EA", "\u05D7\u05D1\u05D9\u05DC\u05D5\u05EA \u05D4\u05EA\u05E7\u05E0\u05D4", "\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA"},
            {"admin", "\uD83E\uDDE9 \u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u05D5\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA", "\u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u05D5\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA", "\u05D0\u05DB\u05D9\u05E4\u05EA \u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA"},
            {"admin", "\uD83D\uDDC2\uFE0F \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA", "\u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9", "\u05D9\u05D9\u05D1\u05D5\u05D0", "\u05D9\u05D9\u05E6\u05D5\u05D0 \u05DC\u05D0\u05E7\u05E1\u05DC", "\u05E2\u05D3\u05DB\u05D5\u05DF \u05E7\u05D5\u05D1\u05E5 Access", "\u05E2\u05DE\u05D5\u05D3\u05EA \u05E9\u05DD", "\u05E2\u05DE\u05D5\u05D3\u05D5\u05EA \u05D8\u05DC\u05E4\u05D5\u05DF", "\u05DB\u05EA\u05D5\u05D1\u05EA \u05DC\u05E0\u05D9\u05D5\u05D5\u05D8", "\u05E9\u05D3\u05D5\u05EA \u05DE\u05D5\u05E1\u05EA\u05E8\u05D9\u05DD", "\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF"},
            {"admin", "\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D5\u05E9\u05D9\u05E8\u05D5\u05EA", "\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D5\u05EA", "\u05E9\u05D3\u05D5\u05EA \u05D7\u05D5\u05D1\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4", "\u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E1\u05D2\u05D9\u05E8\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4", "\u05EA\u05D1\u05E0\u05D9\u05D5\u05EA \u05D4\u05D5\u05D3\u05E2\u05D4", "\u05E1\u05E7\u05E8 \u05E9\u05D1\u05D9\u05E2\u05D5\u05EA \u05E8\u05E6\u05D5\u05DF", "\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA", "\u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4", "\u05EA\u05D7\u05D6\u05D5\u05E7\u05D4 \u05DE\u05D7\u05D6\u05D5\u05E8\u05D9\u05EA"},
            {"admin", "\uD83D\uDCB0 \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D5\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA", "\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8", "\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF", "\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05D5\u05D4\u05E0\u05D4\u05DC\u05EA \u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA", "\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05DE\u05E1\u05E7\u05D9\u05E6\u05D4", "\u05E1\u05E7\u05D9\u05E6\u05D5\u05EA \u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD"},
            {"admin", "\uD83D\uDEF0\uFE0F \u05E0\u05D9\u05D8\u05D5\u05E8", "\u05D8\u05D1\u05DC\u05EA \u05E8\u05E9\u05EA (MAC)", "\u05DE\u05E4\u05D5\u05EA \u05E0\u05EA\u05D1\u05D9\u05DD", "\u05E1\u05D5\u05DB\u05E0\u05D9 \u05E0\u05D9\u05D8\u05D5\u05E8 \u05D1\u05E7\u05D5\u05D3", "\u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA"},
            {"admin", "\uD83E\uDD16 \u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4", "\u05DC\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D4 \u2013 \u05D1\u05D5\u05D8\u05D9\u05DD", "\u05E9\u05D9\u05D7\u05D4 \u05E9\u05DC\u05D0 \u05E0\u05E2\u05E0\u05EA\u05D4 \u2190 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE\u05D4\u05D1\u05D5\u05D8"},
            {"admin", "\uD83D\uDCCA \u05D3\u05D5\u05D7\u05D5\u05EA", "\u05D3\u05D5\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA", "\u05DC\u05D5\u05D7 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD"},
            {"admin", "\uD83E\uDDED \u05D4\u05E7\u05DE\u05D4 \u05D5\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA", "\u05DE\u05D3\u05E8\u05D9\u05DA \u05D4\u05E7\u05DE\u05D4 \u05D5\u05E6'\u05E7\u05DC\u05D9\u05E1\u05D8\u05D9\u05DD", "\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05E4\u05D9\u05D9\u05DC\u05D5\u05D8"},
            {"owner", "\uD83D\uDC51 \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF", "\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD, \u05D1\u05E2\u05DC\u05D5\u05EA \u05D5\u05EA\u05DE\u05D9\u05DB\u05D4", "\u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA"},
            {"plat", "\uD83C\uDF10 \u05E4\u05DC\u05D8\u05E4\u05D5\u05E8\u05DE\u05D4", "\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA On IT", "\u05D7\u05D9\u05D1\u05D5\u05E8 \u05D4\u05D1\u05D5\u05D8 \u05DC-Meta", "\u05E2\u05DC\u05D5\u05D9\u05D5\u05EA \u05D5\u05EA\u05DE\u05D7\u05D5\u05E8", "\u05DE\u05D5\u05E0\u05D9\u05DD", "\u05E1\u05E4\u05E7\u05D9\u05DD \u05D5\u05D0\u05E0\u05E9\u05D9 \u05DE\u05E7\u05E6\u05D5\u05E2", "\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD", "\u05E6\u05D9\u05DC\u05D5\u05DD \u05DB\u05DC \u05D4\u05DE\u05E1\u05DB\u05D9\u05DD"}};
    private static final String[][] LEVELS = {{"me", "\uD83D\uDC64 \u05E9\u05DC\u05D9"}, {"admin", "\uD83D\uDEE1\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF"}, {"owner", "\uD83D\uDC51 \u05DE\u05E0\u05D4\u05DC-\u05E2\u05DC"}, {"plat", "\uD83C\uDF10 \u05E4\u05DC\u05D8\u05E4\u05D5\u05E8\u05DE\u05D4"}};

    private boolean levelOn(String lv) {
        boolean owner = Cloud.isOwner();
        switch (lv) {
            case "admin": return !Sync.on() || Sync.admin() || owner;
            case "owner": return owner;
            case "plat": return owner && "beki".equals(Cloud.org());
            default: return true;
        }
    }

    /** The settings tree: levels, folding groups (closed; the summary says how many and \u26A0\uFE0F when one needs attention). */
    private void layoutManage(LinearLayout p, List<View> pool) {
        manageKeys.clear();
        if (!manageQuery.isEmpty()) { searchManage(p, pool); return; }
        java.util.Map<String, View> byTitle = new java.util.LinkedHashMap<>();
        for (View t : pool) if (!byTitle.containsKey(tileTitle(t))) byTitle.put(tileTitle(t), t);
        java.util.Set<String> known = new java.util.HashSet<>();
        for (String[] g : TREE) for (int k = 2; k < g.length; k++) known.add(T.t(g[k]));
        // \u2B50 the common ones (open)
        List<View> common = new ArrayList<>();
        for (String[] k : KEYS) { View t = byTitle.get(T.t(k[0])); if (t != null && !common.contains(t) && common.size() < 6) common.add(t); }
        java.util.Set<View> placed = new java.util.HashSet<>();
        for (String[] lv : LEVELS) {
            if (!levelOn(lv[0])) continue;
            boolean head = false;
            for (String[] g : TREE) {
                if (!g[0].equals(lv[0])) continue;
                List<View> tiles = new ArrayList<>();
                for (int k = 2; k < g.length; k++) { View t = byTitle.get(T.t(g[k])); if (t != null && !tiles.contains(t)) tiles.add(t); }
                if (tiles.isEmpty()) continue;
                if (!head) { p.addView(Ui.sectionTitle(this, T.t(lv[1]))); head = true; }
                if ("me".equals(lv[0]) && !common.isEmpty() && !placed.contains(common.get(0))) { foldGroup(p, "\u2B50 " + T.t("\u05E0\u05E4\u05D5\u05E6\u05D9\u05DD"), copyless(common), true); placed.add(common.get(0)); }
                foldGroup(p, T.t(g[1]), tiles, false);
            }
            if ("me".equals(lv[0])) {   // tiles in no group
                List<View> rest = new ArrayList<>();
                for (java.util.Map.Entry<String, View> e : byTitle.entrySet()) if (!known.contains(e.getKey())) rest.add(e.getValue());
                if (!rest.isEmpty()) foldGroup(p, "\u2699\uFE0F " + T.t("\u05E2\u05D5\u05D3 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA"), rest, false);
            }
        }
    }

    /** The common row shows the same tiles as their groups: a tile view has one parent, so the row gets twins that tap the original. */
    private List<View> copyless(List<View> tiles) {
        List<View> out = new ArrayList<>();
        for (final View t : tiles) {
            java.util.List<String> tx = new java.util.ArrayList<>();
            collectTexts(t, tx);
            String icon = tx.size() >= 1 ? tx.get(0) : "", title = tx.size() >= 2 ? tx.get(1) : "", sub = tx.size() >= 3 ? tx.get(2) : "";
            out.add(Ui.tile(this, icon, title, sub, Ui.MUTED, v -> t.performClick()));
        }
        return out;
    }

    /** One folding group: a header (\u25B8 name \u00B7 count \u00B7 \u26A0\uFE0F) and its tiles; open / closed is kept per group. */
    private void foldGroup(LinearLayout p, String title, List<View> tiles, boolean openByDefault) {
        final SharedPreferences sp = CallLogger.prefs(this);
        final String key = "mg_open_" + title;
        boolean warn = false;
        for (View t : tiles) if (hasRed(t)) { warn = true; break; }
        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        Ui.grid(this, body, tiles, 3);
        final boolean open = sp.getBoolean(key, openByDefault);
        body.setVisibility(open ? View.VISIBLE : View.GONE);
        final TextView h = Ui.text(this, (open ? "\u25BE " : "\u25C2 ") + title + "  \u00B7  " + tiles.size() + (warn ? "  \u26A0\uFE0F" : ""), 16, Theme.TEXT_PRIMARY, true);
        h.setPadding(dp(16), dp(14), dp(16), dp(14));
        h.setBackground(Theme.fieldBg(this));
        final boolean w = warn;
        h.setOnClickListener(v -> {
            boolean now = body.getVisibility() != View.VISIBLE;
            body.setVisibility(now ? View.VISIBLE : View.GONE);
            h.setText((now ? "\u25BE " : "\u25C2 ") + title + "  \u00B7  " + tiles.size() + (w ? "  \u26A0\uFE0F" : ""));
            sp.edit().putBoolean(key, now).apply();
        });
        LinearLayout.LayoutParams lp = Ui.cardParams(this);
        lp.topMargin = dp(6);
        p.addView(h, lp);
        p.addView(body, new LinearLayout.LayoutParams(-1, -2));
    }

    private static boolean hasRed(View v) {
        if (v instanceof TextView) return ((TextView) v).getCurrentTextColor() == Ui.RED;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hasRed(g.getChildAt(i))) return true;
        }
        return false;
    }

    /** Search mode: the tiles that fit what is typed / said, the best fits first; empty \u2013 the common ones. */
    private void searchManage(LinearLayout p, List<View> pool) {
        for (View t : pool) {
            String title = tileTitle(t), cat = "";
            for (String[] c : TREE) for (int k = 2; k < c.length; k++) if (T.t(c[k]).equals(title)) cat = T.t(c[1]);
            String keys = "";
            for (String[] k : KEYS) if (T.t(k[0]).equals(title)) keys = k[1] + " " + T.t(k[1]);
            manageKeys.put(t, keys + " " + cat);
        }
        List<View> shown = new ArrayList<>();
        if (manageQuery.isEmpty()) {
            for (String[] k : KEYS) for (View t : pool) if (T.t(k[0]).equals(tileTitle(t)) && shown.size() < 9) shown.add(t);
            p.addView(Ui.sectionTitle(this, "\u2B50 " + T.t("\u05E0\u05E4\u05D5\u05E6\u05D9\u05DD \u2013 \u05D0\u05D5 \u05D7\u05E4\u05E9 \u05DC\u05DE\u05E2\u05DC\u05D4")));
        } else {
            final java.util.Map<View, Integer> score = new java.util.HashMap<>();
            java.util.List<String> terms = SmartFind.terms(manageQuery);
            String nq = norm(manageQuery);
            for (View t : pool) {
                String title = tileTitle(t), keys = manageKeys.get(t), all = textOf(t);
                int sc = SmartFind.score(terms, title, keys == null ? "" : keys, all);
                if (norm(title).startsWith(nq)) sc += 1000;   // typed the start of the name
                else if (norm(title).contains(nq)) sc += 500;
                if (sc > 0) { score.put(t, sc); shown.add(t); }
            }
            java.util.Collections.sort(shown, (a, b) -> score.get(b) - score.get(a));
            if (!shown.isEmpty()) p.addView(Ui.sectionTitle(this, "\uD83D\uDD0D " + shown.size() + T.t(" \u05EA\u05D5\u05E6\u05D0\u05D5\u05EA")));
        }
        manageHits += shown.size();
        if (!shown.isEmpty()) Ui.grid(this, p, shown, 3);
    }

    /** Scrolls the manage page so the category title is at the top. */
    private void jumpTo(View head) {
        android.view.ViewParent v = head.getParent();
        while (v != null && !(v instanceof android.widget.ScrollView)) v = v.getParent();
        if (!(v instanceof android.widget.ScrollView)) return;
        android.widget.ScrollView sv = (android.widget.ScrollView) v;
        int[] a = new int[2], b = new int[2];
        head.getLocationInWindow(a);
        sv.getLocationInWindow(b);
        sv.smoothScrollTo(0, sv.getScrollY() + a[1] - b[1] - dp(8));
    }

    /** Lays out a section's tiles; while searching, only the matching ones (and no title for an empty section). */
    private void mgrid(LinearLayout p, List<View> tiles) {
        List<View> shown = tiles;
        if (!manageQuery.isEmpty()) {
            shown = new ArrayList<>();
            String[] words = norm(manageQuery).split(" ");
            for (View t : tiles) {
                String hay = norm(textOf(t) + " " + (manageKeys.containsKey(t) ? manageKeys.get(t) : ""));
                boolean all = true;
                for (String w : words) if (!w.isEmpty() && !hay.contains(w)) { all = false; break; }
                if (all) shown.add(t);
            }
            if (shown.isEmpty()) {   // drop the section title added just before
                int last = p.getChildCount() - 1;
                if (last >= 0 && p.getChildAt(last) instanceof TextView) p.removeViewAt(last);
                return;
            }
        }
        manageHits += shown.size();
        Ui.grid(this, p, shown, 3);
    }

    private static String textOf(View v) {
        if (v instanceof TextView) return ((TextView) v).getText() + " ";
        StringBuilder b = new StringBuilder();
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) b.append(textOf(g.getChildAt(i)));
        }
        return b.toString();
    }

    private static String norm(String x) {
        return x == null ? "" : x.toLowerCase(java.util.Locale.ROOT).replaceAll("[\"'\u05F3\u05F4\\-\u2013\u2014.,:()/]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Closing a ticket: send the client a summary automatically by the bot (else ask) / always ask / never. */
    private void closeSummaryDialog() {
        final String[] keys = {"auto", "ask", "off"};
        String[] names = {T.t("\uD83E\uDD16 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 \u2013 \u05D3\u05E8\u05DA \u05D1\u05D5\u05D8 \u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DB\u05E9\u05D0\u05E4\u05E9\u05E8, \u05D0\u05D7\u05E8\u05EA \u05DC\u05E9\u05D0\u05D5\u05DC"), T.t("\u2753 \u05DC\u05E9\u05D0\u05D5\u05DC \u05D0\u05D5\u05EA\u05D9 \u05D1\u05DB\u05DC \u05E1\u05D2\u05D9\u05E8\u05D4"), T.t("\uD83D\uDEAB \u05DC\u05D0 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05E1\u05D9\u05DB\u05D5\u05DD")};
        String cur = CallLogger.prefs(this).getString("close_summary", "auto");
        int sel = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(cur)) sel = i;
        new android.app.AlertDialog.Builder(this).setTitle("\uD83D\uDCAC " + T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E1\u05D2\u05D9\u05E8\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4"))
                .setSingleChoiceItems(names, sel, (d, w) -> {
                    CallLogger.prefs(this).edit().putString("close_summary", keys[w]).apply();
                    d.dismiss();
                    refresh();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    /** Call transcripts: off / ask after calls with clients / ask after every call (the dialer records; On IT transcribes). */
    private void callRecDialog() {
        final String[] labels = {T.t("\u05DB\u05D1\u05D5\u05D9"), T.t("\u05DC\u05E9\u05D0\u05D5\u05DC \u05D0\u05D7\u05E8\u05D9 \u05E9\u05D9\u05D7\u05D5\u05EA \u05E2\u05DD \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), T.t("\u05DC\u05E9\u05D0\u05D5\u05DC \u05D0\u05D7\u05E8\u05D9 \u05DB\u05DC \u05E9\u05D9\u05D7\u05D4")};
        new android.app.AlertDialog.Builder(this).setTitle(T.t("\uD83C\uDF99\uFE0F \u05EA\u05DE\u05DC\u05D5\u05DC \u05D5\u05E1\u05D9\u05DB\u05D5\u05DD \u05E9\u05D9\u05D7\u05D5\u05EA"))
                .setMessage(T.t("\u05D4\u05D7\u05D9\u05D9\u05D2\u05DF \u05E9\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DE\u05E7\u05DC\u05D9\u05D8 (\u05D1\u05E1\u05DE\u05E1\u05D5\u05E0\u05D2: \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u2190 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05D4\u05E7\u05DC\u05D8\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA). \u05D1\u05E1\u05D5\u05E3 \u05E9\u05D9\u05D7\u05D4 On IT \u05E9\u05D5\u05D0\u05DC\u05EA \u05D0\u05DD \u05DC\u05EA\u05DE\u05DC\u05DC \u05D5\u05DC\u05E1\u05DB\u05DD; \u05D4\u05E1\u05D9\u05DB\u05D5\u05DD \u05E0\u05E9\u05DE\u05E8 \u05D1\u05D9\u05D5\u05DE\u05DF \u05DB\u05E4\u05D2\u05D9\u05E9\u05D4. \u05E0\u05E1\u05E4\u05E8 \u05D1\u05EA\u05E7\u05E8\u05EA \u05D4-AI."))
                .setSingleChoiceItems(labels, CallRec.mode(this), (d, w) -> {
                    d.dismiss();
                    CallLogger.prefs(this).edit().putInt(CallRec.KEY_MODE, w).apply();
                    if (w > 0) {
                        java.util.List<String> need = new java.util.ArrayList<>();
                        for (String pm : CallRec.perms()) if (checkSelfPermission(pm) != android.content.pm.PackageManager.PERMISSION_GRANTED) need.add(pm);
                        if (checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) != android.content.pm.PackageManager.PERMISSION_GRANTED) need.add(android.Manifest.permission.READ_CALL_LOG);
                        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 77);
                    }
                    refresh();
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    /** App lock: on / off and after how long in the background; every change is confirmed with fingerprint / phone lock. */
    private void lockDialog() {
        final String[] labels = {T.t("\u05DB\u05D1\u05D5\u05D9\u05D4"), T.t("\u05DE\u05D9\u05D3 \u05D1\u05D9\u05E6\u05D9\u05D0\u05D4 \u05DE\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"), T.t("\u05D0\u05D7\u05E8\u05D9 \u05D3\u05E7\u05D4"), T.t("\u05D0\u05D7\u05E8\u05D9 5 \u05D3\u05E7\u05D5\u05EA"), T.t("\u05D0\u05D7\u05E8\u05D9 15 \u05D3\u05E7\u05D5\u05EA"), T.t("\u05D0\u05D7\u05E8\u05D9 \u05E9\u05E2\u05D4")};
        final int[] mins = {-1, 0, 1, 5, 15, 60};
        int cur = 0;
        if (AppLock.on(this)) for (int i = 1; i < mins.length; i++) if (mins[i] == AppLock.minutes(this)) cur = i;
        new android.app.AlertDialog.Builder(this).setTitle(T.t("\uD83D\uDD12 \u05E0\u05E2\u05D9\u05DC\u05EA \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 (\u05D8\u05D1\u05D9\u05E2\u05EA \u05D0\u05E6\u05D1\u05E2 / \u05E7\u05D5\u05D3 \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF)"))
                .setSingleChoiceItems(labels, cur, (d, w) -> {
                    d.dismiss();
                    AppLock.ask(this, T.t("\u05E9\u05D9\u05E0\u05D5\u05D9 \u05E0\u05E2\u05D9\u05DC\u05EA \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"), () -> {
                        SharedPreferences.Editor ed = CallLogger.prefs(this).edit().putBoolean(AppLock.KEY_ON, mins[w] >= 0);
                        if (mins[w] >= 0) ed.putInt(AppLock.KEY_MIN, mins[w]);
                        ed.apply();
                        AppLock.unlockNow();
                        refresh();
                    });
                })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    private void fillManage(ClientStore s) {
        LinearLayout p = manageBody;
        p.removeAllViews();
        manageHits = 0;
        SharedPreferences sp = CallLogger.prefs(this);
        final int ok = Ui.GREEN, need = Ui.RED, info = Ui.MUTED;
        final List<View> pool = new ArrayList<>();   // every tile; laid out by category at the end

        StringBuilder cols = new StringBuilder();
        for (int c : s.phoneCols) {
            if (cols.length() > 0) cols.append(", ");
            cols.append(s.headers.get(c));
        }
        LinearLayout status = Ui.card(this);
        status.addView(Ui.text(this, s.rows.isEmpty() ? T.t("\u05E2\u05D3\u05D9\u05D9\u05DF \u05D0\u05D9\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA - \u05D4\u05EA\u05D7\u05DC \u05D1\u05D9\u05D9\u05D1\u05D5\u05D0") : s.rows.size() + T.t(" \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), 16, Ui.TEXT, true));
        if (!s.rows.isEmpty()) {
            status.addView(Ui.text(this, T.t("\u05E2\u05DE\u05D5\u05D3\u05EA \u05E9\u05DD: ") + s.headers.get(s.nameCol)
                    + T.t("   \u2022   \u05E2\u05DE\u05D5\u05D3\u05D5\u05EA \u05D8\u05DC\u05E4\u05D5\u05DF: ") + (cols.length() == 0 ? T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5") : cols), 13, Ui.MUTED, false));
        }
        if (manageQuery.isEmpty()) p.addView(status, Ui.cardParams(this));

        if (Cloud.isOwner()) {   // the super user's own tools
            List<View> su = new ArrayList<>();
            su.add(Ui.tile(this, "\uD83E\uDD1D", T.t("\u05E9\u05D5\u05EA\u05E4\u05D9 On IT"), T.t("\u05E9\u05D5\u05EA\u05E4\u05D9\u05DD, \u05DC\u05D9\u05D3\u05D9\u05DD, \u05D4\u05E6\u05E2\u05D5\u05EA"), 0, v -> WebLinks.open(this, "https://rondorit.github.io/contacts/a.html")));
            su.add(Ui.tile(this, "\uD83D\uDCF8", T.t("\u05E6\u05D9\u05DC\u05D5\u05DD \u05DB\u05DC \u05D4\u05DE\u05E1\u05DB\u05D9\u05DD"), T.t("\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA PNG + ZIP \u05DC\u05E9\u05D9\u05EA\u05D5\u05E3"), 0, v -> ScreenShots.ask(this)));
            su.add(Ui.tile(this, "\uD83D\uDCCA", T.t("\u05DE\u05D5\u05E0\u05D9\u05DD"), T.t("\u05E2\u05DC\u05D5\u05D9\u05D5\u05EA, \u05E4\u05D9\u05EA\u05D5\u05D7, \u05E4\u05E0\u05D9\u05D5\u05EA \u05D5\u05D2\u05E8\u05E1\u05D4"), 0, v -> {
                String ver = "";
                try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { Err.log(ignored); }
                WebLinks.open(this, "https://rondorit.github.io/contacts/a.html?tab=counters&v=" + Uri.encode(ver));
            }));
            su.add(Ui.tile(this, "\uD83E\uDDF0", T.t("\u05E1\u05E4\u05E7\u05D9\u05DD \u05D5\u05D0\u05E0\u05E9\u05D9 \u05DE\u05E7\u05E6\u05D5\u05E2"), T.t("\u05D0\u05D9\u05E9\u05D5\u05E8, \u05DE\u05D5\u05DE\u05DC\u05E6\u05D9\u05DD, \u05E4\u05E0\u05D9\u05D5\u05EA"), 0, v -> WebLinks.open(this, "https://rondorit.github.io/contacts/s.html")));
            su.add(Ui.tile(this, "\uD83D\uDD17", T.t("\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD"), T.t("\u05EA\u05D7\u05D6\u05D5\u05E7\u05EA \u05D4\u05DE\u05E2\u05E8\u05DB\u05EA"), 0, v -> Links.show(this)));
            su.add(Ui.tile(this, "\u2601\uFE0F", T.t("\u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA"), T.t("\u05E6\u05D5\u05D5\u05EA \u05D5\u05EA\u05E7\u05E8\u05EA AI"), 0, v -> startActivity(new Intent(this, CloudActivity.class))));
            pool.addAll(su);
        }
        long lastBk = sp.getLong(Backup.KEY_LAST, 0);
        boolean oldBk = System.currentTimeMillis() - lastBk > 7L * 24 * 3600 * 1000;
        List<View> bk = new ArrayList<>();
        int np = NotifCheck.problems(this).size();
        if (Modules.on(this, Modules.ATTEND) && (Sync.admin() || Cloud.isOwner()))
            bk.add(Ui.tile(this, "\uD83D\uDEE1\uFE0F", T.t("\u05D0\u05DB\u05D9\u05E4\u05EA \u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA"), T.t("\u05E8\u05DE\u05D4 \u05DC\u05DB\u05DC \u05E2\u05D5\u05D1\u05D3 \u00B7 \u05D7\u05E8\u05D9\u05D2\u05D9\u05DD \u00B7 \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA"), 0,
                    v -> startActivity(new Intent(this, AttendActivity.class).putExtra("policies", true))));
        final boolean waAuto = WaSendService.enabled(this);
        bk.add(Ui.tile(this, "\u2705", T.t("\u05E9\u05DC\u05D9\u05D7\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), waAuto ? T.t("\u05E4\u05D5\u05E2\u05DC") : T.t("\u05DB\u05D1\u05D5\u05D9 \u2013 \u05DC\u05D4\u05E4\u05E2\u05DC\u05D4"), 0, v -> {
            if (WaSendService.enabled(this)) startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
            else WaSendService.ask(this);
        }));
        final boolean cmOn = ChatCommit.on(this);
        bk.add(Ui.tile(this, "\uD83D\uDCC5", T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D5\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05DE\u05D4\u05E6'\u05D0\u05D8"), cmOn ? T.t("\u05E4\u05D5\u05E2\u05DC") : T.t("\u05DB\u05D1\u05D5\u05D9"), 0, v -> {
            CallLogger.prefs(this).edit().putBoolean("commit_on", !ChatCommit.on(this)).apply();
            android.widget.Toast.makeText(this, ChatCommit.on(this) ? T.t("\uD83D\uDCC5 \u05E4\u05D5\u05E2\u05DC: \u05D4\u05D1\u05D8\u05D7\u05D5\u05EA \u05D1\u05E6'\u05D0\u05D8 \u05D9\u05D5\u05E6\u05E2\u05D5 \u05DB\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA / \u05E4\u05D2\u05D9\u05E9\u05D4") : T.t("\u05DB\u05D1\u05D5\u05D9"), android.widget.Toast.LENGTH_LONG).show();
            recreate();
        }));
        bk.add(Ui.tile(this, "\uD83D\uDD0A", T.t("\u05D4\u05E7\u05E8\u05D0\u05EA \u05EA\u05D2\u05D5\u05D1\u05D5\u05EA \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), T.t(Speak.MODES[Speak.mode(this)].substring(Speak.MODES[Speak.mode(this)].indexOf(' ') + 1)), 0, v -> Speak.choose(this)));
        bk.add(Ui.tile(this, "\uD83D\uDD14", T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA"), np == 0 ? T.t("\u05EA\u05E7\u05D9\u05DF") : np + T.t(" \u05D1\u05E2\u05D9\u05D5\u05EA"), np == 0 ? ok : need, v -> NotifCheck.show(this)));
        bk.add(Ui.tile(this, "\uD83D\uDCBE", T.t("\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD"), lastBk == 0 ? T.t("\u05DC\u05D0 \u05D1\u05D5\u05E6\u05E2") : T.t("\u05D0\u05D7\u05E8\u05D5\u05DF: ") + TicketDb.fmt(lastBk).substring(0, 10),
                oldBk ? need : ok, v -> startBackup()));
        int autoDays = sp.getInt(Daily.KEY_AUTO_DAYS, 0);
        bk.add(Ui.tile(this, "\u2601\uFE0F", T.t("\u05D2\u05D9\u05D1\u05D5\u05D9 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9"), autoDays == 0 ? T.t("\u05DB\u05D1\u05D5\u05D9") : autoDays == 1 ? T.t("\u05D9\u05D5\u05DE\u05D9") : T.t("\u05E9\u05D1\u05D5\u05E2\u05D9"),
                autoDays == 0 ? info : ok, v -> Daily.backupSettings(this, this::refresh)));
        boolean daySum = sp.getBoolean(Daily.KEY_SUMMARY, true);
        bk.add(Ui.tile(this, "\u2600\uFE0F", T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D1\u05D5\u05E7\u05E8"), daySum ? sp.getInt(Daily.KEY_HOUR, 7) + ":30" : T.t("\u05DB\u05D1\u05D5\u05D9"),
                daySum ? ok : info, v -> Daily.summarySettings(this, this::refresh)));
        bk.add(Ui.tile(this, "\u267B\uFE0F", T.t("\u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D2\u05D9\u05D1\u05D5\u05D9"), "", 0, v -> new AlertDialog.Builder(this)
                .setTitle(T.t("\u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D2\u05D9\u05D1\u05D5\u05D9"))
                .setMessage(T.t("\u05D4\u05E9\u05D7\u05D6\u05D5\u05E8 \u05D9\u05D7\u05DC\u05D9\u05E3 \u05D0\u05EA \u05DB\u05DC \u05D4\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA, \u05E0\u05D5\u05EA\u05E0\u05D9 \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA, \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D5\u05D4\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05E9\u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D1\u05EA\u05D5\u05DB\u05DF \u05E7\u05D5\u05D1\u05E5 \u05D4\u05D2\u05D9\u05D1\u05D5\u05D9. \u05DC\u05D4\u05DE\u05E9\u05D9\u05DA?"))
                .setPositiveButton(T.t("\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D1\u05E5 \u05D2\u05D9\u05D1\u05D5\u05D9"), (d, w) -> Auth.confirm(this, T.t("\u05E9\u05D7\u05D6\u05D5\u05E8 \u05D9\u05D7\u05DC\u05D9\u05E3 \u05D0\u05EA \u05DB\u05DC \u05D4\u05E0\u05EA\u05D5\u05E0\u05D9\u05DD"), () -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(i, REQ_RESTORE);
                }))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show()));
        pool.addAll(bk);
        List<View> data = new ArrayList<>();
        data.add(Ui.tile(this, "\uD83D\uDCE5", T.t("\u05D9\u05D9\u05D1\u05D5\u05D0"), T.t("\u05D0\u05E7\u05E1\u05DC / Access"), info, v -> pickFile()));
        data.add(Ui.tile(this, "\uD83D\uDCE4", T.t("\u05D9\u05D9\u05E6\u05D5\u05D0 \u05DC\u05D0\u05E7\u05E1\u05DC"), "", 0, v -> startExport()));
        if (Data.fromAccess(this)) {
            int changes = Data.list(this, Data.KEY_ACC_EDITS).size() + Data.list(this, Data.KEY_ACC_DELETES).size();
            data.add(Ui.tile(this, "\uD83D\uDD04", T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05E7\u05D5\u05D1\u05E5 Access"), changes == 0 ? T.t("\u05D0\u05D9\u05DF \u05E9\u05D9\u05E0\u05D5\u05D9\u05D9\u05DD") : changes + T.t(" \u05E9\u05D9\u05E0\u05D5\u05D9\u05D9\u05DD"),
                    changes == 0 ? info : Ui.ORANGE, v -> startAccessUpdate()));
        } else {
            data.add(Ui.tile(this, "\uD83D\uDD04", T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05E7\u05D5\u05D1\u05E5 Access"), T.t("\u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8"), need, v -> new AlertDialog.Builder(this)
                    .setTitle(T.t("\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E7\u05D5\u05D1\u05E5 Access"))
                    .setMessage(T.t("\u05DB\u05D3\u05D9 \u05DC\u05E2\u05D3\u05DB\u05DF \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4-Access, \u05D9\u05D9\u05D1\u05D0 \u05D0\u05D5\u05EA\u05D5 \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA \u05D3\u05E8\u05DA \"\u05D9\u05D9\u05D1\u05D5\u05D0\" - \u05D9\u05E9\u05D9\u05E8\u05D5\u05EA \u05DE-Google Drive ")
                            + T.t("(\u05D1\u05D7\u05DC\u05D5\u05DF \u05D1\u05D7\u05D9\u05E8\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5: \u05EA\u05E4\u05E8\u05D9\u05D8 \u2630 \u2190 Drive). \u05DE\u05D0\u05D5\u05EA\u05D5 \u05E8\u05D2\u05E2 \u05DB\u05DC \u05DC\u05E7\u05D5\u05D7 \u05E9\u05EA\u05D5\u05E1\u05D9\u05E3, \u05EA\u05E2\u05E8\u05D5\u05DA \u05D0\u05D5 \u05EA\u05DE\u05D7\u05E7 ")
                            + T.t("\u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D9\u05E2\u05D5\u05D3\u05DB\u05DF \u05D1\u05E7\u05D5\u05D1\u05E5.\n\n\u05E9\u05D9\u05DD \u05DC\u05D1: \u05D9\u05D9\u05D1\u05D5\u05D0 \u05DE\u05D7\u05D3\u05E9 \u05DE\u05D7\u05DC\u05D9\u05E3 \u05D0\u05EA \u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 ")
                            + T.t("\u05D1\u05EA\u05D5\u05DB\u05DF \u05D4\u05E7\u05D5\u05D1\u05E5."))
                    .setPositiveButton(T.t("\u05D9\u05D9\u05D1\u05D5\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5"), (d, w) -> pickFile())
                    .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                    .show()));
        }
        data.add(Ui.tile(this, "\uD83D\uDC64", T.t("\u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9"), "", 0, v -> startActivity(new Intent(this, ClientEditActivity.class))));
        data.add(Ui.tile(this, "\uD83D\uDD24", T.t("\u05E2\u05DE\u05D5\u05D3\u05EA \u05E9\u05DD"), s.headers.isEmpty() ? "" : s.headers.get(s.nameCol), info, v -> chooseNameColumn()));
        data.add(Ui.tile(this, "\uD83D\uDCDE", T.t("\u05E2\u05DE\u05D5\u05D3\u05D5\u05EA \u05D8\u05DC\u05E4\u05D5\u05DF"), cols.toString(), info, v -> choosePhoneColumns()));
        int navCol = Nav.column(this, s);
        String navSuffix = sp.getString(Nav.KEY_SUFFIX, "");
        data.add(Ui.tile(this, "\uD83E\uDDED", T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DC\u05E0\u05D9\u05D5\u05D5\u05D8"), navCol < 0 ? T.t("\u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8\u05D4") : s.headers.get(navCol)
                + (navSuffix.isEmpty() ? "" : " + " + navSuffix), navCol < 0 ? need : info, v -> chooseNavColumn()));
        List<String> hiddenCols = Data.hiddenColumns(this);
        data.add(Ui.tile(this, "\uD83D\uDE48", T.t("\u05E9\u05D3\u05D5\u05EA \u05DE\u05D5\u05E1\u05EA\u05E8\u05D9\u05DD"), hiddenCols.isEmpty() ? T.t("\u05D0\u05D9\u05DF") : String.join(", ", hiddenCols),
                info, v -> chooseHiddenColumns()));
        pool.addAll(data);
        List<View> svc = new ArrayList<>();
        if (Modules.on(this, Modules.REPORTS)) svc.add(Ui.tile(this, "\uD83D\uDCCA", T.t("\u05D3\u05D5\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"), "", 0, v -> startActivity(new Intent(this, ReportActivity.class))));
        if (Modules.on(this, Modules.REPORTS)) svc.add(Ui.tile(this, "\uD83D\uDCC8", T.t("\u05DC\u05D5\u05D7 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD"), "", 0, v -> startActivity(new Intent(this, StatsActivity.class))));
        final boolean surveyOn = sp.getBoolean("survey_on", true);
        svc.add(Ui.tile(this, "\u2B50", T.t("\u05E1\u05E7\u05E8 \u05E9\u05D1\u05D9\u05E2\u05D5\u05EA \u05E8\u05E6\u05D5\u05DF"), surveyOn ? T.t("\u05D1\u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7") : T.t("\u05DB\u05D1\u05D5\u05D9"), surveyOn ? ok : info, v -> {
            sp.edit().putBoolean("survey_on", !surveyOn).apply();
            Toast.makeText(this, !surveyOn ? T.t("\u05D1\u05E7\u05E9\u05EA \u05D3\u05D9\u05E8\u05D5\u05D2 \u05EA\u05E6\u05D5\u05E8\u05E3 \u05DC\u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7") : T.t("\u05D1\u05E7\u05E9\u05EA \u05D4\u05D3\u05D9\u05E8\u05D5\u05D2 \u05DB\u05D5\u05D1\u05EA\u05D4"), Toast.LENGTH_SHORT).show();
            refresh();
        }));
        if (Modules.on(this, Modules.QUOTES)) svc.add(Ui.tile(this, "\uD83D\uDCB0", T.t("\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8"), "", 0, v -> startActivity(new Intent(this, QuotesActivity.class))));
        if (Acct.available(this)) svc.add(Ui.tile(this, "\uD83E\uDDFE", T.t("\u05D7\u05E9\u05D1\u05D5\u05E0\u05D9\u05D5\u05EA \u05D5\u05D4\u05E0\u05D4\u05DC\u05EA \u05D7\u05E9\u05D1\u05D5\u05E0\u05D5\u05EA"), T.t("\u05DE\u05D5\u05E8\u05E0\u05D9\u05E0\u05D2 \u00B7 \u05D4\u05D5\u05E6\u05D0\u05D5\u05EA \u00B7 \u05D3\u05D5\u05D7\u05D5\u05EA"), 0, v -> startActivity(new Intent(this, AcctActivity.class))));
        svc.add(Ui.tile(this, "\uD83D\uDCD0", T.t("\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05DE\u05E1\u05E7\u05D9\u05E6\u05D4"), T.t("\u05E6\u05D9\u05DC\u05D5\u05DD \u05E1\u05E7\u05D9\u05E6\u05D4 \u2190 \u05E9\u05E8\u05D8\u05D5\u05D8, \u05E6\u05D9\u05D5\u05D3 \u05D5\u05EA\u05DE\u05D7\u05D5\u05E8"), 0,
                v -> startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://rondorit.github.io/contacts/plan.html")))));
        svc.add(Ui.tile(this, "\u1F4CF", T.t("\u05E1\u05E7\u05D9\u05E6\u05D5\u05EA \u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD"), T.t("\u05D7\u05DC\u05D5\u05E0\u05D5\u05EA, \u05D4\u05D6\u05D6\u05D4, \u05D5\u05D9\u05D8\u05E8\u05D9\u05E0\u05D5\u05EA, \u05EA\u05E8\u05D9\u05E1\u05D9\u05DD, \u05DE\u05DE\"\u05D3 \u2013 \u05E2\u05DD \u05DE\u05D9\u05D3\u05D5\u05EA"), 0,
                v -> startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://rondorit.github.io/contacts/alu.html")))));
        if (Modules.on(this, Modules.QUOTES)) svc.add(Ui.tile(this, "\uD83C\uDFF7\uFE0F", T.t("\u05DE\u05D7\u05D9\u05E8\u05D5\u05DF"), "", 0, v -> startActivity(new Intent(this, CatalogActivity.class))));
        final String closeSum = sp.getString("close_summary", "auto");
        svc.add(Ui.tile(this, "\uD83D\uDCAC", T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E1\u05D2\u05D9\u05E8\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4"), "off".equals(closeSum) ? T.t("\u05DC\u05D0 \u05DC\u05E9\u05DC\u05D5\u05D7") : "ask".equals(closeSum) ? T.t("\u05DC\u05E9\u05D0\u05D5\u05DC \u05DB\u05DC \u05E4\u05E2\u05DD") : T.t("\u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 (\u05D1\u05D5\u05D8) / \u05DC\u05E9\u05D0\u05D5\u05DC"),
                "off".equals(closeSum) ? info : ok, v -> closeSummaryDialog()));
        svc.add(Ui.tile(this, "\u2709\uFE0F", T.t("\u05EA\u05D1\u05E0\u05D9\u05D5\u05EA \u05D4\u05D5\u05D3\u05E2\u05D4"), "", 0, v -> startActivity(new Intent(this, TemplatesActivity.class))));
        svc.add(Ui.tile(this, "\uD83C\uDFE2", T.t("\u05E0\u05D5\u05EA\u05E0\u05D9 \u05E9\u05D9\u05E8\u05D5\u05EA"), "", 0, v -> startActivity(new Intent(this, ProvidersActivity.class))));
        if (Modules.on(this, Modules.TASKS)) svc.add(Ui.tile(this, "\u2705", T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), "", 0, v -> startActivity(new Intent(this, TasksActivity.class))));
        int loansOut = Loans.out(this).size(), loansLate = Loans.overdueCount(this);
        if (Modules.on(this, Modules.MAINT)) svc.add(Ui.tile(this, "\uD83D\uDCE6", T.t("\u05E6\u05D9\u05D5\u05D3 \u05D1\u05D4\u05E9\u05D0\u05DC\u05D4"), loansLate > 0 ? loansLate + T.t(" \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8") : loansOut == 0 ? "" : loansOut + T.t(" \u05DE\u05D5\u05E9\u05D0\u05DC\u05D9\u05DD"),
                loansLate > 0 ? Ui.RED : 0, v -> startActivity(new Intent(this, LoansActivity.class))));
        int recCount = Recurring.all(this).size();
        if (Modules.on(this, Modules.MAINT)) svc.add(Ui.tile(this, "\uD83D\uDD01", T.t("\u05EA\u05D7\u05D6\u05D5\u05E7\u05D4 \u05DE\u05D7\u05D6\u05D5\u05E8\u05D9\u05EA"), recCount == 0 ? "" : recCount + T.t(" \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), 0, v -> Recurring.manage(this)));
        int teamSize = Team.list(this).size();
        svc.add(Ui.tile(this, "\uD83D\uDC77", T.t("\u05D0\u05E0\u05E9\u05D9 \u05E6\u05D5\u05D5\u05EA"), teamSize == 0 ? "" : teamSize + T.t(" \u05D0\u05E0\u05E9\u05D9\u05DD"), 0, v -> Team.manage(this)));
        svc.add(Ui.tile(this, "\uD83C\uDFF7\uFE0F", T.t("\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D5\u05EA"), "", 0, v -> startActivity(new Intent(this, CategoriesActivity.class))));
        pool.addAll(svc);
        long calId = sp.getLong(CallLogger.KEY_CAL_ID, 0);
        String calText = calId < 0 ? T.t("\u05DB\u05D1\u05D5\u05D9") : calId == 0 ? T.t("\u05D9\u05D5\u05DE\u05DF \u05E8\u05D0\u05E9\u05D9") : sp.getString(CallLogger.KEY_CAL_NAME, T.t("\u05D9\u05D5\u05DE\u05DF \u05E9\u05E0\u05D1\u05D7\u05E8"));
        boolean ask = sp.getBoolean(CallLogger.KEY_ASK, true);
        boolean unknown = sp.getBoolean(CallLogger.KEY_UNKNOWN, false);
        boolean contacts = sp.getBoolean(PhoneContacts.KEY_ENABLED, true);
        List<View> calls = new ArrayList<>();
        calls.add(Ui.tile(this, "\uD83D\uDCC5", T.t("\u05D9\u05D5\u05DE\u05DF \u05DC\u05E9\u05D9\u05D7\u05D5\u05EA"), calText, calId < 0 ? info : ok, v -> chooseCalendar()));
        calls.add(Ui.tile(this, "\uD83D\uDDC2\uFE0F", T.t("\u05D9\u05D5\u05DE\u05E0\u05D9\u05DD \u05DE\u05D7\u05D5\u05D1\u05E8\u05D9\u05DD"), CallLogger.prefs(this).contains(CalSync.PUSH) ? T.t("\u2713 \u05E1\u05E0\u05DB\u05E8\u05D5\u05DF \u05D3\u05D5-\u05DB\u05D9\u05D5\u05D5\u05E0\u05D9") : T.t("Gmail \u00B7 Outlook \u00B7 \u05DE\u05E7\u05D5\u05DE\u05D9"), CallLogger.prefs(this).contains(CalSync.PUSH) ? ok : 0, v -> CalSync.choose(this, this::refresh)));
        int missedMode = MissedCalls.mode(this);
        calls.add(Ui.tile(this, "\uD83D\uDCF5", T.t("\u05E9\u05D9\u05D7\u05D4 \u05E9\u05DC\u05D0 \u05E0\u05E2\u05E0\u05EA\u05D4 \u2190 \u05DE\u05E9\u05D9\u05DE\u05D4"), missedMode == 0 ? T.t("\u05DB\u05D1\u05D5\u05D9") : missedMode == 1 ? T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D5\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8") : T.t("\u05DB\u05DC \u05DE\u05E1\u05E4\u05E8"),
                missedMode == 0 ? info : ok, v -> MissedCalls.settings(this, this::refresh)));
        if (Sync.on()) {
            int bm = MissedCalls.botMode(this);
            calls.add(Ui.tile(this, "\uD83D\uDCAC", T.t("\u05E9\u05D9\u05D7\u05D4 \u05E9\u05DC\u05D0 \u05E0\u05E2\u05E0\u05EA\u05D4 \u2190 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE\u05D4\u05D1\u05D5\u05D8"), bm == 0 ? T.t("\u05DB\u05D1\u05D5\u05D9") : bm == 1 ? T.t("\u05DC\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA") : T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D5\u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8\u05D9\u05DD"),
                    bm == 0 ? info : ok, v -> MissedCalls.botSettings(this, this::refresh)));
        }
        final boolean allDay = CallLogger.allDay(this);
        calls.add(Ui.tile(this, "\uD83D\uDDD3\uFE0F", T.t("\u05E1\u05D5\u05D2 \u05E8\u05D9\u05E9\u05D5\u05DD \u05D1\u05D9\u05D5\u05DE\u05DF"), allDay ? T.t("\u05D9\u05D5\u05DD \u05E9\u05DC\u05DD") : T.t("\u05D0\u05D9\u05E8\u05D5\u05E2 \u05E2\u05DD \u05E9\u05E2\u05D4"), info, v ->
                new AlertDialog.Builder(this)
                        .setTitle(T.t("\u05D0\u05D9\u05DA \u05DC\u05E8\u05E9\u05D5\u05DD \u05E9\u05D9\u05D7\u05D5\u05EA \u05D5\u05DE\u05E2\u05E7\u05D1\u05D9\u05DD \u05D1\u05D9\u05D5\u05DE\u05DF?"))
                        .setSingleChoiceItems(new String[]{T.t("\uD83D\uDCCC \u05D0\u05D9\u05E8\u05D5\u05E2 \u05E9\u05DC \u05D9\u05D5\u05DD \u05E9\u05DC\u05DD (\u05D4\u05E9\u05E2\u05D4 \u05D1\u05DB\u05D5\u05EA\u05E8\u05EA, \u05DC\u05D0 \u05D7\u05D5\u05E1\u05DD \u05D6\u05DE\u05DF)"), T.t("\uD83D\uDD52 \u05D0\u05D9\u05E8\u05D5\u05E2 \u05E2\u05DD \u05E9\u05E2\u05D4 (\u05DB\u05DE\u05D5 \u05E4\u05D2\u05D9\u05E9\u05D4)")},
                                allDay ? 0 : 1, (d, which) -> {
                                    sp.edit().putBoolean(CallLogger.KEY_ALL_DAY, which == 0).apply();
                                    d.dismiss();
                                    refresh();
                                })
                        .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                        .show()));
        calls.add(Ui.tile(this, "\uD83D\uDCAC", T.t("\u05E9\u05DE\u05D9\u05E8\u05EA \u05E9\u05D9\u05D7\u05D4"), ask ? T.t("\u05DC\u05E9\u05D0\u05D5\u05DC \u05DB\u05DC \u05E4\u05E2\u05DD") : T.t("\u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA"), info, v -> {
            sp.edit().putBoolean(CallLogger.KEY_ASK, !ask).apply();
            refresh();
        }));
        calls.add(Ui.tile(this, "\u2753", T.t("\u05DE\u05E1\u05E4\u05E8\u05D9\u05DD \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8\u05D9\u05DD"), unknown ? T.t("\u05E0\u05E8\u05E9\u05DE\u05D9\u05DD") : T.t("\u05DC\u05D0 \u05E0\u05E8\u05E9\u05DE\u05D9\u05DD"), info, v -> {
            sp.edit().putBoolean(CallLogger.KEY_UNKNOWN, !unknown).apply();
            refresh();
        }));
        calls.add(Ui.tile(this, "\uD83D\uDCC7", T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8"), contacts ? T.t("\u05E4\u05E2\u05D9\u05DC") : T.t("\u05DB\u05D1\u05D5\u05D9"), contacts ? ok : info, v -> {
            sp.edit().putBoolean(PhoneContacts.KEY_ENABLED, !contacts).apply();
            refresh();
        }));
        // \uD83D\uDCC7 the phone's contacts shown as clients too (not saved to the client file / the cloud)
        final boolean asClients = sp.getBoolean(Data.KEY_CONTACTS_AS_CLIENTS, true);
        calls.add(Ui.tile(this, "\uD83D\uDCC7", T.t("\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05DB\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), asClients ? T.t("\u05D2\u05DD \u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05E9\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF") : T.t("\u05E8\u05E7 \u05E7\u05D5\u05D1\u05E5 \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), asClients ? ok : info, v -> {
            if (!asClients && checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{android.Manifest.permission.READ_CONTACTS}, 62);
            sp.edit().putBoolean(Data.KEY_CONTACTS_AS_CLIENTS, !asClients).apply();
            Data.reset();
            Toast.makeText(this, !asClients ? T.t("\uD83D\uDCC7 \u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05DE\u05D5\u05E6\u05D2\u05D9\u05DD \u05DB\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA (\u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8\u05D9\u05DD \u05D1\u05E7\u05D5\u05D1\u05E5 \u05D5\u05DC\u05D0 \u05E2\u05D5\u05DC\u05D9\u05DD \u05DC\u05E2\u05E0\u05DF)") : T.t("\uD83D\uDCC7 \u05E8\u05E7 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DE\u05D4\u05E7\u05D5\u05D1\u05E5"), Toast.LENGTH_LONG).show();
            refresh();
        }));
        calls.add(Ui.tile(this, "\uD83E\uDDEA", T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D7\u05DC\u05D5\u05E0\u05D9\u05EA"), T.t("\u05DC\u05DC\u05E7\u05D5\u05D7 \u05D4\u05E8\u05D0\u05E9\u05D5\u05DF"), info, v -> testPopup()));
        String enabledListeners = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        final boolean waOn = enabledListeners != null && enabledListeners.contains(getPackageName());
        final int waMode = WaMessages.mode(this);
        String[] waModeText = {T.t("\u05DB\u05D1\u05D5\u05D9"), T.t("\u05E8\u05E7 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DE\u05D4\u05D0\u05E7\u05E1\u05DC"), T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA + \u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8")};
        calls.add(Ui.tile(this, "\uD83D\uDCDD", T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DE\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), waModeText[waMode], waMode > 0 ? ok : info, v ->
                new AlertDialog.Builder(this)
                        .setTitle(T.t("\u05D4\u05E6\u05E2\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4 \u05DE\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"))
                        .setSingleChoiceItems(new String[]{T.t("\u05DB\u05D1\u05D5\u05D9 \u2013 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7\u05D5\u05EA \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA (\u05E2\u05D3\u05DB\u05D5\u05E0\u05D9 \u05E1\u05D8\u05D8\u05D5\u05E1 \u05DE\u05DE\u05E9\u05D9\u05DB\u05D9\u05DD \u05DC\u05E2\u05D1\u05D5\u05D3)"),
                                waModeText[1], waModeText[2]}, waMode, (d, which) -> {
                            sp.edit().putInt(WaMessages.KEY_MODE, which).apply();
                            d.dismiss();
                            refresh();
                        })
                        .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                        .show()));
        final boolean waTask = WaTask.enabled(this);
        final int nWords = WaTask.words(this).size();
        calls.add(Ui.tile(this, "\u2705", T.t("\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"),
                waTask ? (nWords == 0 ? T.t("\u05E4\u05E2\u05D9\u05DC \u2013 \"\u05DE\u05E9\u05D9\u05DE\u05D4\" \u00B7 \u05D4\u05D5\u05E1\u05E3 \u05DE\u05D9\u05DC\u05D5\u05EA \u05DE\u05E4\u05EA\u05D7") : T.t("\u05E4\u05E2\u05D9\u05DC \u2013 \"\u05DE\u05E9\u05D9\u05DE\u05D4\" + ") + nWords + T.t(" \u05DE\u05D9\u05DC\u05D5\u05EA \u05DE\u05E4\u05EA\u05D7")) : T.t("\u05DB\u05D1\u05D5\u05D9"),
                waTask ? ok : info, v -> WaTask.settings(this, this::refresh)));
        calls.add(Ui.tile(this, "\uD83D\uDCF2", T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 / \u05D8\u05DC\u05D2\u05E8\u05DD \u05DC\u05E9\u05DC\u05D9\u05D7\u05D4"), WaApp.label(), ok, v -> WaApp.choose(this, this::refresh)));
        calls.add(Ui.tile(this, "\uD83D\uDCAC", T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), waOn ? T.t("\u2713 \u05E4\u05E2\u05D9\u05DC") : T.t("\u05DC\u05D0 \u05DE\u05D5\u05E4\u05E2\u05DC"), waOn ? ok : info, v -> whatsAppSetup(waOn)));
        pool.addAll(calls);
        List<View> perms = new ArrayList<>();
        boolean hp = hasPermissions();
        perms.add(Ui.tile(this, "\uD83E\uDDE9", T.t("\u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u05D5\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA"), Modules.summary(this), 0, v -> Modules.manage(this, () -> recreate())));
        perms.add(Ui.tile(this, "\uD83D\uDCCD", T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD"), "", 0, v -> Geo.diagnose(this)));
        perms.add(Ui.tile(this, "\uD83D\uDCE7", T.t("\u05D7\u05D9\u05D1\u05D5\u05E8 Outlook"), OutlookMail.summary(this), 0, v -> OutlookMail.manage(this, () -> recreate())));
        perms.add(Ui.tile(this, "\uD83E\uDD16", T.t("\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), WaBot.summary(this), 0, v -> WaBot.settings(this, () -> recreate())));
        perms.add(Ui.tile(this, "\uD83C\uDF9B\uFE0F", T.t("\u05DC\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D4 \u2013 \u05D1\u05D5\u05D8\u05D9\u05DD"), T.t("\u05DE\u05DB\u05D5\u05D5\u05E0\u05D9\u05DD, \u05D1\u05D3\u05D9\u05E7\u05D4 \u05E9\u05D2\u05E8\u05EA\u05D9\u05EA, \u05D4\u05E4\u05E2\u05DC\u05D4 \u05D5\u05DB\u05D9\u05D1\u05D5\u05D9 \u05D1\u05DE\u05E7\u05D5\u05DD \u05D0\u05D7\u05D3"), 0, v -> startActivity(new Intent(this, BotHealthActivity.class))));
        perms.add(Ui.tile(this, "\uD83C\uDFE0", T.t("\u05DE\u05E1\u05DA \u05D4\u05E4\u05EA\u05D9\u05D7\u05D4"), DashActivity.startName(this), 0, v -> DashActivity.chooseStart(this, this::refresh)));
        perms.add(Ui.tile(this, "\uD83E\uDDE9", T.t("\u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9 \u2013 \u05E2\u05E8\u05D9\u05DB\u05D4"), T.t("\u05D7\u05DC\u05D5\u05E0\u05D5\u05EA, \u05E8\u05D5\u05D7\u05D1, \u05E2\u05D9\u05E6\u05D5\u05D1, \u05E1\u05D3\u05E8"), 0, v -> startActivity(new Intent(this, DashActivity.class).putExtra("edit", true))));
        perms.add(Ui.tile(this, "\uD83E\uDDE9", DashActivity.boardName(2) + " \u2013 " + T.t("\u05E2\u05E8\u05D9\u05DB\u05D4"), T.t("\u05DC\u05D5\u05D7 \u05E8\u05D9\u05E7 \u05DC\u05E2\u05D9\u05E6\u05D5\u05D1 \u05D0\u05D9\u05E9\u05D9"), 0, v -> startActivity(new Intent(this, DashActivity.class).putExtra("board", 2).putExtra("edit", true))));
        perms.add(Ui.tile(this, "\uD83E\uDDE9", DashActivity.boardName(3) + " \u2013 " + T.t("\u05E2\u05E8\u05D9\u05DB\u05D4"), T.t("\u05DC\u05D5\u05D7 \u05E8\u05D9\u05E7 \u05DC\u05E2\u05D9\u05E6\u05D5\u05D1 \u05D0\u05D9\u05E9\u05D9"), 0, v -> startActivity(new Intent(this, DashActivity.class).putExtra("board", 3).putExtra("edit", true))));
        perms.add(Ui.tile(this, "\uD83D\uDCCB", T.t("\u05E9\u05D3\u05D5\u05EA \u05D7\u05D5\u05D1\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"), QuickTicketActivity.summary(this), 0, v -> QuickTicketActivity.settings(this, this::refresh)));
        perms.add(Ui.tile(this, "\uD83E\uDDEA", T.t("\u05DE\u05E6\u05D1 \u05D4\u05D3\u05DE\u05D9\u05D4"), Sim.summary(this), Sim.on(this) ? 0xFFFFB020 : 0, v -> Sim.settings(this, this::refresh)));
        if (Modules.on(this, Modules.ATTEND))
            perms.add(Ui.tile(this, "\u23F1\uFE0F", T.t("\u05E9\u05E2\u05D5\u05DF \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA"), Attend.isIn(this) ? T.t("\u05D1\u05E4\u05E0\u05D9\u05DD \u05DE-") + Attend.hm(Attend.inAt(this)) : T.t("\u05DB\u05E0\u05D9\u05E1\u05D4, \u05D9\u05E6\u05D9\u05D0\u05D4 \u05D5\u05D3\u05D5\u05D7 \u05D7\u05D5\u05D3\u05E9\u05D9"), 0, v -> startActivity(new Intent(this, AttendActivity.class))));
        perms.add(Ui.tile(this, "\uD83D\uDD04", T.t("\u05D1\u05D3\u05D5\u05E7 \u05E2\u05D3\u05DB\u05D5\u05E0\u05D9\u05DD"), T.t("\u05D4\u05D2\u05E8\u05E1\u05D4 \u05E9\u05DC\u05DA: ") + Updater.myName(this).replace("-cloud-preview", ""), 0, v -> Updater.check(this, true)));
        perms.add(Ui.tile(this, "\uD83D\uDCC2", T.t("\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D5\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), WaMedia.summary(this), WaMedia.granted(this) ? 0 : Ui.MUTED, v -> WaMedia.settings(this, this::refresh)));
        perms.add(Ui.tile(this, "\u2B50", T.t("\u05DE\u05E7\u05D5\u05DE\u05D5\u05EA \u05E7\u05D1\u05D5\u05E2\u05D9\u05DD"), MyPlaces.list(this).size() + T.t(" \u05E9\u05DE\u05D5\u05E8\u05D9\u05DD"), 0, v -> MyPlaces.manage(this, () -> recreate())));
        perms.add(Ui.tile(this, "\uD83C\uDFA4", T.t("\u05E4\u05EA\u05D9\u05D7\u05D4 \u05D1\u05E7\u05D5\u05DC \u2013 \u05DC\u05E7\u05D5\u05D7 \u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC"), VoiceActivity.defaultClient(this), 0, v -> {
            final android.widget.EditText e = new android.widget.EditText(this);
            e.setText(VoiceActivity.defaultClient(this));
            e.setSingleLine(true);
            new android.app.AlertDialog.Builder(this).setTitle("\uD83C\uDFA4 " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4, \u05DE\u05E9\u05D9\u05DE\u05D4 \u05D0\u05D5 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D1\u05E7\u05D5\u05DC \u2013 \u05DB\u05E9\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0:")).setView(e)
                    .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                        String n = e.getText().toString().trim();
                        CallLogger.prefs(this).edit().putString("voice_ticket_client", n.isEmpty() ? VoiceActivity.DEFAULT_CLIENT : n).apply();
                        recreate();
                    })
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
        }));
        perms.add(Ui.tile(this, "\u23F1", T.t("\u05D4\u05E9\u05D4\u05D9\u05D9\u05EA \u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF"), ListenActivity.pauseSec(this) + " " + T.t("\u05E9\u05E0\u05D9\u05D5\u05EA"), 0, v -> ListenActivity.choosePause(this, () -> recreate())));
        perms.add(Ui.tile(this, "\uD83E\uDDED", T.t("\u05DE\u05D3\u05E8\u05D9\u05DA \u05D4\u05E7\u05DE\u05D4 \u05D5\u05E6'\u05E7\u05DC\u05D9\u05E1\u05D8\u05D9\u05DD"), T.t("\u05D0\u05E8\u05D2\u05D5\u05DF \u00B7 \u05E1\u05D5\u05DB\u05DF \u00B7 \u05DC\u05E7\u05D5\u05D7 \u00B7 \u05D8\u05DB\u05E0\u05D0\u05D9"), 0, v -> startActivity(new Intent(this, SetupActivity.class))));
        perms.add(Ui.tile(this, "\uD83D\uDCD6", T.t("\u05DE\u05D3\u05E8\u05D9\u05DA \u05DC\u05DE\u05E9\u05EA\u05DE\u05E9"), "", 0, v -> startActivity(new Intent(this, GuideActivity.class))));
        perms.add(Ui.tile(this, "\uD83C\uDFA4", T.t("\u05DE\u05D3\u05E8\u05D9\u05DA \u05E4\u05E7\u05D5\u05D3\u05D5\u05EA \u05E7\u05D5\u05DC\u05D9\u05D5\u05EA"), T.t("\u05DE\u05D4 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D5\u05DE\u05E8"), 0,
                v -> startActivity(new Intent(this, GuideActivity.class).putExtra("page", "voice-guide.html"))));
        perms.add(Ui.tile(this, "\uD83D\uDE97", "Android Auto", Car.label(this), "off".equals(Car.mode(this)) ? 0 : ok, v -> Car.choose(this, this::refresh)));
        perms.add(Ui.tile(this, "\uD83D\uDCE8", T.t("\u05D6\u05D9\u05DE\u05D5\u05E0\u05D9\u05DD \u05DE\u05D4\u05D9\u05D5\u05DE\u05DF"), CalendarInvites.on(this) && CalendarInvites.allowed(this) ? T.t("\u2713 \u05E0\u05E4\u05EA\u05D7\u05D9\u05DD \u05DB\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA") : T.t("\u05DB\u05D1\u05D5\u05D9"),
                CalendarInvites.on(this) && CalendarInvites.allowed(this) ? ok : 0, v -> CalendarInvites.settings(this, this::refresh)));
        perms.add(Ui.tile(this, "\uD83C\uDF10", "\u05E9\u05E4\u05D4 / Language", T.NAMES[java.util.Arrays.asList(T.CODES).indexOf(T.lang())], 0, v -> T.choose(this)));
        perms.add(Ui.tile(this, "\uD83D\uDD10", T.t("\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA"), hp ? T.t("\u2713 \u05D0\u05D5\u05E9\u05E8\u05D5") : T.t("\u05E0\u05D3\u05E8\u05E9 \u05D0\u05D9\u05E9\u05D5\u05E8"), hp ? ok : need, v -> askPermissions()));
        boolean ov = Settings.canDrawOverlays(this);
        perms.add(Ui.tile(this, "\uD83E\uDE9F", T.t("\u05D4\u05E6\u05D2\u05D4 \u05DE\u05E2\u05DC \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA"), ov ? T.t("\u2713 \u05DE\u05D0\u05D5\u05E9\u05E8") : T.t("\u05E0\u05D3\u05E8\u05E9 \u05D0\u05D9\u05E9\u05D5\u05E8"), ov ? ok : need,
                v -> startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())))));
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = getSystemService(RoleManager.class);
            boolean held = rm != null && rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
            perms.add(Ui.tile(this, "\uD83C\uDD94", T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05EA\u05E7\u05E9\u05E8"),
                    held ? T.t("\u2713 \u05DE\u05D5\u05D2\u05D3\u05E8") : T.t("\u2713 \u05E4\u05E2\u05D9\u05DC (\u05D3\u05E8\u05DA \u05DE\u05E6\u05D1 \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF)"), held ? ok : info, v -> {
                        if (held) askCallerIdRole();
                        else new android.app.AlertDialog.Builder(this).setTitle(T.t("\uD83C\uDD94 \u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05EA\u05E7\u05E9\u05E8"))
                                .setMessage(T.t("On IT \u05DE\u05D6\u05D4\u05D4 \u05E9\u05D9\u05D7\u05D5\u05EA \u05E0\u05DB\u05E0\u05E1\u05D5\u05EA \u05D2\u05DD \u05D1\u05DC\u05D9 \u05DC\u05D4\u05D9\u05D5\u05EA \"\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05D6\u05D9\u05D4\u05D5\u05D9 \u05D4\u05E9\u05D9\u05D7\u05D5\u05EA\" \u05E9\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u2013 \u05D3\u05E8\u05DA \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05D5\u05D9\u05D5\u05DE\u05DF \u05D4\u05E9\u05D9\u05D7\u05D5\u05EA. \u05D0\u05DD \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D0\u05D7\u05E8\u05EA (\u05DC\u05DE\u05E9\u05DC Truecaller) \u05DE\u05D5\u05D2\u05D3\u05E8\u05EA \u05DB\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC, \u05D0\u05D9\u05DF \u05E6\u05D5\u05E8\u05DA \u05DC\u05E9\u05E0\u05D5\u05EA. \u05DC\u05D4\u05D2\u05D3\u05D9\u05E8 \u05D0\u05EA On IT \u05DB\u05D1\u05E8\u05D9\u05E8\u05EA \u05D4\u05DE\u05D7\u05D3\u05DC \u05D1\u05DE\u05E7\u05D5\u05DE\u05D4?"))
                                .setPositiveButton(T.t("\u05D4\u05D2\u05D3\u05E8 \u05D0\u05EA On IT"), (d, w) -> askCallerIdRole())
                                .setNegativeButton(T.t("\u05D4\u05E9\u05D0\u05E8 \u05DB\u05DA"), null).show();
                    }));
        }
        final boolean authOn = Auth.enabled(this);
        perms.add(Ui.tile(this, "\uD83D\uDD0F", T.t("\u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05D7\u05D9\u05E7\u05D4"), authOn ? T.t("\u05D8\u05D1\u05D9\u05E2\u05EA \u05D0\u05E6\u05D1\u05E2: \u05E4\u05E2\u05D9\u05DC") : T.t("\u05DB\u05D1\u05D5\u05D9"), authOn ? ok : info,
                v -> Auth.confirm(this, authOn ? T.t("\u05DB\u05D9\u05D1\u05D5\u05D9 \u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05D7\u05D9\u05E7\u05D4") : T.t("\u05D4\u05E4\u05E2\u05DC\u05EA \u05D0\u05D9\u05E9\u05D5\u05E8 \u05DE\u05D7\u05D9\u05E7\u05D4"), () -> {
                    sp.edit().putBoolean(Auth.KEY_ENABLED, !authOn).apply();
                    refresh();
                })));
        if (Modules.on(this, Modules.AI)) {
            final int crm = CallRec.mode(this);
            perms.add(Ui.tile(this, "\uD83C\uDF99\uFE0F", T.t("\u05EA\u05DE\u05DC\u05D5\u05DC \u05E9\u05D9\u05D7\u05D5\u05EA"), crm == 0 ? T.t("\u05DB\u05D1\u05D5\u05D9") : crm == 1 ? T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u05E2\u05DD \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA") : T.t("\u05DB\u05DC \u05D4\u05E9\u05D9\u05D7\u05D5\u05EA"),
                    crm == 0 ? info : ok, v -> callRecDialog()));
            perms.add(Ui.tile(this, "\uD83D\uDCFC", T.t("\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA"), T.t("\u05EA\u05DE\u05DC\u05D5\u05DC \u05E8\u05D8\u05E8\u05D5\u05D0\u05E7\u05D8\u05D9\u05D1\u05D9 \u05D5\u05E9\u05D9\u05D5\u05DA"), 0, v -> startActivity(new Intent(this, CallRecsActivity.class))));
        }
        if (Build.VERSION.SDK_INT >= 29) {
            final boolean lockOn = AppLock.on(this);
            perms.add(Ui.tile(this, "\uD83D\uDD12", T.t("\u05E0\u05E2\u05D9\u05DC\u05EA \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"), lockOn ? T.t("\u05E4\u05E2\u05D9\u05DC\u05D4 \u2013 \u05D0\u05D7\u05E8\u05D9 ") + AppLock.minutes(this) + T.t(" \u05D3\u05E7'") : T.t("\u05DB\u05D1\u05D5\u05D9\u05D4"), lockOn ? ok : info,
                    v -> lockDialog()));
        }
        pool.addAll(perms);

        // \u2699\uFE0F settings that live in other screens, so that all of them are here (the settings tree)
        pool.add(Ui.tile(this, "\u2601\uFE0F", T.t("\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D5\u05D4\u05D0\u05E8\u05D2\u05D5\u05DF"), Cloud.user() == null ? T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD Google") : Cloud.email(), info, v -> startActivity(new Intent(this, CloudActivity.class))));
        if (Cloud.org().isEmpty()) pool.add(Ui.tile(this, "\uD83D\uDCE6", T.t("\u05D9\u05E9 \u05DC\u05D9 \u05E7\u05D5\u05D3 \u05D4\u05EA\u05E7\u05E0\u05D4"), T.t("\u05D4\u05EA\u05E7\u05E0\u05D4 \u05DE\u05D7\u05D1\u05D9\u05DC\u05D4"), info, v -> startActivity(new Intent(this, PkgSetupActivity.class))));
        if (Sync.on() && (Sync.admin() || Cloud.isOwner())) {
            pool.add(Ui.tile(this, "\uD83D\uDC65", T.t("\u05E6\u05D5\u05D5\u05EA \u05D5\u05D4\u05D6\u05DE\u05E0\u05D5\u05EA"), T.t("\u05D4\u05D6\u05DE\u05E0\u05D4, \u05EA\u05E4\u05E7\u05D9\u05D3\u05D9\u05DD, \u05D4\u05E1\u05E8\u05D4"), info, v -> startActivity(new Intent(this, CloudActivity.class))));
            pool.add(Ui.tile(this, "\uD83D\uDCE6", T.t("\u05D7\u05D1\u05D9\u05DC\u05D5\u05EA \u05D4\u05EA\u05E7\u05E0\u05D4"), T.t("\u05E7\u05D9\u05E9\u05D5\u05E8 \u05D0\u05D7\u05D3 \u05E9\u05DE\u05EA\u05E7\u05D9\u05DF \u05D4\u05DB\u05DC"), info, v -> startActivity(new Intent(this, PkgMakeActivity.class))));
            pool.add(Ui.tile(this, "\uD83D\uDDC2\uFE0F", T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF"), T.t("\u05DE\u05D4 \u05E2\u05D5\u05DC\u05D4 \u05DC\u05E6\u05D5\u05D5\u05EA \u05D5\u05DC\u05DE\u05D9"), info, v -> startActivity(new Intent(this, CloudActivity.class))));
            if (Modules.on(this, Modules.MONITOR)) pool.add(Ui.tile(this, "\uD83D\uDCE1", T.t("\u05D8\u05D1\u05DC\u05EA \u05E8\u05E9\u05EA (MAC)"), T.t("\u05DE\u05E7\u05D5\u05E8: \u05DE\u05D7\u05E9\u05D1 / \u05D8\u05DC\u05E4\u05D5\u05DF / \u05E2\u05E0\u05DF"), info, v -> startActivity(new Intent(this, MonitorActivity.class).putExtra("open", "net"))));
            if (Modules.on(this, Modules.MONITOR)) pool.add(Ui.tile(this, "\uD83D\uDDFA\uFE0F", T.t("\u05DE\u05E4\u05D5\u05EA \u05E0\u05EA\u05D1\u05D9\u05DD"), T.t("\u05DE\u05D9 \u05D7\u05D5\u05DC\u05E7 \u05D0\u05D9\u05D6\u05D4 \u05E0\u05EA\u05D1"), info, v -> startActivity(new Intent(this, MonitorActivity.class).putExtra("open", "map"))));
            if (Modules.on(this, Modules.MONITOR)) pool.add(Ui.tile(this, "\uD83D\uDEF0\uFE0F", T.t("\u05E1\u05D5\u05DB\u05E0\u05D9 \u05E0\u05D9\u05D8\u05D5\u05E8 \u05D1\u05E7\u05D5\u05D3"), T.t("\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF"), info, v -> startActivity(new Intent(this, MonitorActivity.class).putExtra("open", "code"))));
            if (Modules.on(this, Modules.MONITOR)) pool.add(Ui.tile(this, "\uD83D\uDD0D", T.t("\u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA"), T.t("\u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF / \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF"), info, v -> startActivity(new Intent(this, MonitorActivity.class).putExtra("open", "scan"))));
            pool.add(Ui.tile(this, "\uD83E\uDDEA", T.t("\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05E4\u05D9\u05D9\u05DC\u05D5\u05D8"), T.t("\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA"), info, v -> startActivity(new Intent(this, QaActivity.class))));
        }
        if (Cloud.isOwner()) pool.add(Ui.tile(this, "\u2B50", T.t("\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD, \u05D1\u05E2\u05DC\u05D5\u05EA \u05D5\u05EA\u05DE\u05D9\u05DB\u05D4"), T.t("\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD, \u05D2\u05D9\u05E9\u05EA \u05EA\u05DE\u05D9\u05DB\u05D4, \u05EA\u05E7\u05E8\u05EA AI"), info, v -> startActivity(new Intent(this, CloudActivity.class))));
        if (Cloud.isOwner() && "beki".equals(Cloud.org())) {
            pool.add(Ui.tile(this, "\uD83C\uDFE2", T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA On IT"), T.t("\u05E4\u05E2\u05D9\u05DC \u00B7 \u05E4\u05D9\u05D9\u05DC\u05D5\u05D8 \u00B7 \u05D1\u05D5\u05D8"), info, v -> WebLinks.open(this, "https://rondorit.github.io/contacts/a.html?tab=orgs")));
            pool.add(Ui.tile(this, "\uD83E\uDD16", T.t("\u05D7\u05D9\u05D1\u05D5\u05E8 \u05D4\u05D1\u05D5\u05D8 \u05DC-Meta"), T.t("\u05DE\u05E1\u05E4\u05E8, \u05D8\u05D5\u05E7\u05DF, \u05EA\u05E4\u05E8\u05D9\u05D8"), info, v -> WebLinks.open(this, "https://rondorit.github.io/contacts/a.html?tab=wa")));
            pool.add(Ui.tile(this, "\uD83D\uDCB0", T.t("\u05E2\u05DC\u05D5\u05D9\u05D5\u05EA \u05D5\u05EA\u05DE\u05D7\u05D5\u05E8"), T.t("\u05E2\u05DC\u05D5\u05EA \u05DC\u05DC\u05E7\u05D5\u05D7, \u05DE\u05D7\u05D9\u05E8 \u05DE\u05D5\u05DE\u05DC\u05E5"), info, v -> WebLinks.open(this, "https://rondorit.github.io/contacts/a.html?tab=costs")));
        }
        layoutManage(p, pool);
        java.util.List<String[]> idx = new ArrayList<>();
        for (View t : pool) {
            String title = tileTitle(t), keys = "";
            for (String[] k : KEYS) if (T.t(k[0]).equals(title)) keys = k[1] + " " + T.t(k[1]);
            for (String[] c : TREE) for (int k = 2; k < c.length; k++) if (T.t(c[k]).equals(title)) keys += " " + T.t(c[1]);
            String all = textOf(t);
            idx.add(new String[]{title, keys.trim(), all.replace(title, "").trim()});
        }
        SmartFind.saveIndex(this, idx);
        managePool = pool;
        openPendingTile();

        if (!manageQuery.isEmpty() && manageHits == 0) {
            TextView none = Ui.text(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05E0\u05D9\u05D4\u05D5\u05DC: ") + manageQuery, 14, Ui.MUTED, false);
            none.setPadding(dp(16), dp(24), dp(16), dp(8));
            p.addView(none);
            final String q0 = manageQuery;
            TextView more = Ui.text(this, "\uD83D\uDD0E " + T.t("\u05D7\u05E4\u05E9 \u05D1\u05DB\u05DC \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4") + (Sync.on() && Modules.on(this, Modules.AI) ? T.t(" / \u05E9\u05D0\u05DC \u05D0\u05EA \u05D4-AI \u05D0\u05D9\u05E4\u05D4 \u05D6\u05D4") : ""), 15, Theme.MINT, true);
            more.setPadding(dp(16), dp(8), dp(16), dp(24));
            more.setOnClickListener(v -> startActivity(new Intent(this, SearchActivity.class).putExtra("q", q0)));
            p.addView(more);
        }
    }

    // ------------------------------------------------------------------ Clients list

    private void refreshList() {
        ClientStore s = Data.get(this);
        List<Integer> rows = s.search(search.getText().toString());
        listBox.removeAllViews();
        // While searching: results right under the search box, tiles moved below them
        boolean searching = search.getText().toString().trim().length() > 0;
        if (clientTiles != null) {
            pages[1].removeView(clientTiles);
            pages[1].removeView(tilesGap);
            if (searching) {   // results first, a stretch gap, then the tiles at the bottom of the screen
                pages[1].addView(tilesGap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                pages[1].addView(clientTiles);
            } else {
                pages[1].addView(clientTiles, pages[1].indexOfChild(search) + 1);
            }
        }
        int count = 0;
        for (final int r : rows) {
            if (count >= 300) {
                listBox.addView(Ui.text(this, T.t("  \u05DE\u05D5\u05E6\u05D2\u05D9\u05DD 300 \u05E8\u05D0\u05E9\u05D5\u05E0\u05D9\u05DD \u05DE\u05EA\u05D5\u05DA ") + rows.size() + T.t(" - \u05D7\u05E4\u05E9 \u05DB\u05D3\u05D9 \u05DC\u05E6\u05DE\u05E6\u05DD"), 13, Ui.MUTED, false));
                break;
            }
            count++;
            String phone = s.firstPhone(r);
            LinearLayout card = Ui.rowCard(this, s.name(r), phone, "", 0, v -> { clearSearch(); openCard(r); });
            card.setOnLongClickListener(v -> {
                clearSearch();
                startActivity(new Intent(this, ClientEditActivity.class).putExtra(DetailActivity.EXTRA_ROW, r));
                return true;
            });
            listBox.addView(card, Ui.cardParams(this));
        }
        if (rows.isEmpty()) {
            listBox.addView(Ui.text(this, s.rows.isEmpty() ? T.t("  \u05D0\u05D9\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA - \u05DC\u05D7\u05E5 \"\u05D9\u05D9\u05D1\u05D5\u05D0\" \u05D0\u05D5 \"\u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9\"") : T.t("  \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"),
                    14, Ui.MUTED, false));
        }
    }

    /** After a client is picked from the results, the search box starts empty again. */
    private void clearSearch() {
        if (search != null && search.length() > 0) search.setText("");
    }

    private void openCard(int row) {
        startActivity(new Intent(this, DetailActivity.class).putExtra(DetailActivity.EXTRA_ROW, row));
    }

    // ------------------------------------------------------------------ import

    private void pickFile() {
        if (CallLogger.prefs(this).getBoolean(Data.KEY_EDITED, false)) {
            new AlertDialog.Builder(this)
                    .setTitle(T.t("\u05D9\u05E9 \u05E9\u05D9\u05E0\u05D5\u05D9\u05D9\u05DD \u05E9\u05DC\u05D0 \u05D9\u05D5\u05E6\u05D0\u05D5"))
                    .setMessage(T.t("\u05D4\u05D5\u05E1\u05E4\u05EA \u05D0\u05D5 \u05E2\u05E8\u05DB\u05EA \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05D5\u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0 \u05D9\u05D9\u05E6\u05D0\u05EA \u05D0\u05D5\u05EA\u05DD \u05DC\u05D0\u05E7\u05E1\u05DC. ")
                            + T.t("\u05D9\u05D9\u05D1\u05D5\u05D0 \u05E7\u05D5\u05D1\u05E5 \u05D7\u05D3\u05E9 \u05D9\u05DE\u05D7\u05E7 \u05D0\u05EA \u05D4\u05E9\u05D9\u05E0\u05D5\u05D9\u05D9\u05DD \u05D4\u05D0\u05DC\u05D4. \u05DE\u05D4 \u05DC\u05E2\u05E9\u05D5\u05EA?"))
                    .setPositiveButton(T.t("\u05D9\u05D9\u05E6\u05D0 \u05E7\u05D5\u05D3\u05DD"), (d, w) -> startExport())
                    .setNeutralButton(T.t("\u05D9\u05D9\u05D1\u05D0 \u05D1\u05DB\u05DC \u05D6\u05D0\u05EA"), (d, w) -> pickFileNow())
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                    .show();
            return;
        }
        pickFileNow();
    }

    private void startExport() {
        if (Data.get(this).headers.isEmpty()) {
            Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DC\u05D9\u05D9\u05E6\u05D5\u05D0"), Toast.LENGTH_SHORT).show();
            return;
        }
        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        i.putExtra(Intent.EXTRA_TITLE, "clients-" + date + ".xlsx");
        startActivityForResult(i, REQ_EXPORT);
    }

    /** Runs on a background thread: loads the rows as the client list. */
    private void finishImport(List<List<String>> table) throws Exception {
        ClientStore s = new ClientStore();
        s.load(table);
        if (s.rows.isEmpty()) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05E7\u05D5\u05D1\u05E5"));
        s.saveFile(new File(getFilesDir(), Data.FILE));
        Data.set(this, s);
        // a list of his own replaces the team list from the cloud (which stops filling this phone)
        ClientCloud.stopTeam();
        CallLogger.prefs(this).edit().putBoolean(Data.KEY_EDITED, false).putBoolean(ClientCloud.KEY_TEAM, false).apply();
        Data.clearAccessChanges(this);
        final int n = s.rows.size();
        runOnUiThread(() -> {
            Toast.makeText(this, T.t("\u05D9\u05D5\u05D1\u05D0\u05D5 ") + n + T.t(" \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), Toast.LENGTH_LONG).show();
            refresh();
        });
    }

    /** An Access file with several tables: ask which one holds the clients. */
    private void chooseAccessTable(final File f, final List<String> tables) {
        final String last = CallLogger.prefs(this).getString("access_table", "");
        if (tables.remove(last)) tables.add(0, last);
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D1\u05D0\u05D9\u05D6\u05D5 \u05D8\u05D1\u05DC\u05D4 \u05E0\u05DE\u05E6\u05D0\u05D9\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA?"))
                .setItems(tables.toArray(new String[0]), (d, w) -> {
                    final String name = tables.get(w);
                    CallLogger.prefs(this).edit().putString(Data.KEY_ACC_TABLE, name).apply();
                    new Thread(() -> {
                        try {
                            finishImport(AccessImport.read(f, name));
                        } catch (Exception e) {
                            final String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                            runOnUiThread(() -> Toast.makeText(this, T.t("\u05E9\u05D2\u05D9\u05D0\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5: ") + msg,
                                    Toast.LENGTH_LONG).show());
                        }
                    }).start();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private void pickFileNow() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_FILE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_MANAGE_VOICE) {
            if (resultCode == RESULT_OK && data != null) {
                java.util.ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
                if (r != null && !r.isEmpty() && manageSearch != null) {
                    manageFull = false;
                    manageSearch.setText(r.get(0));   // fills the results as typing would
                    manageSearch.setSelection(manageSearch.getText().length());
                }
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
        if (Daily.onResult(this, requestCode, resultCode, data)) { refresh(); return; }
        if (WaMedia.onResult(this, requestCode, resultCode, data)) { refresh(); return; }
        if (requestCode == REQ_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            Toast.makeText(this, T.t("\u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5\u2026"), Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try {
                    byte[] bytes;
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E4\u05EA\u05D5\u05D7 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5"));
                        bytes = ClientStore.readAll(in);
                    }
                    if (AccessImport.isAccess(bytes)) {
                        final File f = new File(getFilesDir(), Data.ACCESS_COPY);
                        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                            o.write(bytes);
                        }
                        try {
                            getContentResolver().takePersistableUriPermission(uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                        } catch (Exception e1) {
                            try {
                                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            } catch (Exception ignored) { Err.log(ignored); }
                        }
                        CallLogger.prefs(this).edit().putString(Data.KEY_ACC_URI, uri.toString()).apply();
                        final List<String> tables = AccessImport.tables(f);
                        if (tables.isEmpty()) throw new IOException(T.t("\u05D0\u05D9\u05DF \u05D8\u05D1\u05DC\u05D0\u05D5\u05EA \u05D1\u05E7\u05D5\u05D1\u05E5 \u05D4-Access"));
                        if (tables.size() == 1) {
                            CallLogger.prefs(this).edit().putString(Data.KEY_ACC_TABLE, tables.get(0)).apply();
                            finishImport(AccessImport.read(f, tables.get(0)));
                        }
                        else runOnUiThread(() -> chooseAccessTable(f, tables));
                    } else {
                        CallLogger.prefs(this).edit().remove(Data.KEY_ACC_TABLE).remove(Data.KEY_ACC_URI).apply();
                        finishImport(ClientStore.readTable(bytes));
                    }
                } catch (Exception e) {
                    final String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                    runOnUiThread(() -> Toast.makeText(this, T.t("\u05E9\u05D2\u05D9\u05D0\u05D4 \u05D1\u05E7\u05E8\u05D9\u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5: ") + msg, Toast.LENGTH_LONG).show());
                }
            }).start();
        } else if (requestCode == REQ_ACCESS_SOURCE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            accessSourcePicked(data.getData());
        } else if (requestCode == REQ_ACCESS_SAVE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            runAccessUpdate(data.getData());
        } else if (requestCode == REQ_EXPORT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            new Thread(() -> {
                try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05DB\u05EA\u05D5\u05D1 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5"));
                    Data.get(this).writeXlsx(out);
                    CallLogger.prefs(this).edit().putBoolean(Data.KEY_EDITED, false).apply();
                    runOnUiThread(() -> Toast.makeText(this, T.t("\u05E7\u05D5\u05D1\u05E5 \u05D4\u05D0\u05E7\u05E1\u05DC \u05E0\u05E9\u05DE\u05E8"), Toast.LENGTH_LONG).show());
                } catch (Exception e) {
                    final String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                    runOnUiThread(() -> Toast.makeText(this, T.t("\u05D4\u05D9\u05D9\u05E6\u05D5\u05D0 \u05E0\u05DB\u05E9\u05DC: ") + msg, Toast.LENGTH_LONG).show());
                }
            }).start();
        } else if ((requestCode == REQ_BACKUP || requestCode == REQ_RESTORE)
                && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            final boolean backup = requestCode == REQ_BACKUP;
            new Thread(() -> {
                try {
                    if (backup) {
                        try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                            if (out == null) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05DB\u05EA\u05D5\u05D1 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5"));
                            Backup.write(this, out);
                        }
                    } else {
                        try (InputStream in = getContentResolver().openInputStream(uri)) {
                            if (in == null) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E4\u05EA\u05D5\u05D7 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5"));
                            Backup.restore(this, in);
                        }
                    }
                    runOnUiThread(() -> {
                        Toast.makeText(this, backup ? T.t("\u05D4\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05E9\u05DE\u05E8") : T.t("\u05D4\u05E9\u05D7\u05D6\u05D5\u05E8 \u05D4\u05D5\u05E9\u05DC\u05DD"), Toast.LENGTH_LONG).show();
                        refresh();
                    });
                } catch (Exception e) {
                    final String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                    runOnUiThread(() -> Toast.makeText(this, (backup ? T.t("\u05D4\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05DB\u05E9\u05DC: ") : T.t("\u05D4\u05E9\u05D7\u05D6\u05D5\u05E8 \u05E0\u05DB\u05E9\u05DC: ")) + msg,
                            Toast.LENGTH_LONG).show());
                }
            }).start();
        } else if (requestCode == REQ_ROLE) {
            refresh();
        }
    }

    // ------------------------------------------------------------------ permissions

    private String[] neededPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            return new String[]{Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.READ_CALL_LOG, Manifest.permission.POST_NOTIFICATIONS,
                    Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR,
                    Manifest.permission.READ_CONTACTS};
        }
        return new String[]{Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG,
                Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR,
                Manifest.permission.READ_CONTACTS};
    }

    private boolean hasPermissions() {
        for (String perm : neededPermissions()) {
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    private void askPermissions() {
        if (hasPermissions()) {
            Toast.makeText(this, T.t("\u05DB\u05D1\u05E8 \u05D0\u05D5\u05E9\u05E8"), Toast.LENGTH_SHORT).show();
            return;
        }
        requestPermissions(neededPermissions(), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 62) { Data.reset(); refresh(); return; }   // \uD83D\uDCC7 contacts as clients: read them now
        if (requestCode != REQ_PERMS) return;
        for (int i = 0; i < permissions.length; i++) {
            if (results[i] != PackageManager.PERMISSION_GRANTED
                    && !shouldShowRequestPermissionRationale(permissions[i])) {
                // Permanently denied: send the user to the app's settings page.
                Toast.makeText(this, T.t("\u05E4\u05EA\u05D7 \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05D5\u05D0\u05E9\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF, \u05D9\u05D5\u05DE\u05DF \u05E9\u05D9\u05D7\u05D5\u05EA, \u05D9\u05D5\u05DE\u05DF \u05D5\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA"),
                        Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
                break;
            }
        }
        refresh();
    }

    private void askCallerIdRole() {
        if (Build.VERSION.SDK_INT < 29) return;
        RoleManager rm = getSystemService(RoleManager.class);
        if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
            Toast.makeText(this, T.t("\u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D6\u05D4 - \u05E9\u05DC\u05D1\u05D9\u05DD 2 \u05D5-3 \u05DE\u05E1\u05E4\u05D9\u05E7\u05D9\u05DD"), Toast.LENGTH_LONG).show();
            return;
        }
        if (rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
            Toast.makeText(this, T.t("\u05DB\u05D1\u05E8 \u05DE\u05D5\u05D2\u05D3\u05E8"), Toast.LENGTH_SHORT).show();
            return;
        }
        startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), REQ_ROLE);
    }

    private void chooseCalendar() {
        if (!CallLogger.hasPermissions(this)) {
            Toast.makeText(this, T.t("\u05D1\u05E6\u05E2 \u05E7\u05D5\u05D3\u05DD \u05D0\u05EA \u05E9\u05DC\u05D1 2 (\u05D4\u05E8\u05E9\u05D0\u05EA \u05D9\u05D5\u05DE\u05DF)"), Toast.LENGTH_LONG).show();
            return;
        }
        final List<Long> ids = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        ids.add(-1L);
        labels.add(T.t("\u05DB\u05D1\u05D5\u05D9 - \u05DC\u05D0 \u05DC\u05E8\u05E9\u05D5\u05DD \u05E9\u05D9\u05D7\u05D5\u05EA"));
        ids.add(0L);
        labels.add(T.t("\u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 - \u05D9\u05D5\u05DE\u05DF \u05E8\u05D0\u05E9\u05D9"));
        CallLogger.listCalendars(this, ids, labels);
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D9\u05D5\u05DE\u05DF \u05DC\u05E8\u05D9\u05E9\u05D5\u05DD \u05E9\u05D9\u05D7\u05D5\u05EA \u05D5\u05DE\u05E2\u05E7\u05D1\u05D9\u05DD"))
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    CallLogger.prefs(this).edit()
                            .putLong(CallLogger.KEY_CAL_ID, ids.get(which))
                            .putString(CallLogger.KEY_CAL_NAME, labels.get(which))
                            .apply();
                    refresh();
                })
                .show();
    }

    /** Guide for turning on notification access (needed to see WhatsApp calls). */
    private void whatsAppSetup(boolean on) {
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05EA\u05E7\u05E9\u05E8\u05D9\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"))
                .setMessage((on ? T.t("\u05D4\u05D6\u05D9\u05D4\u05D5\u05D9 \u05E4\u05E2\u05D9\u05DC.\n\n") : "")
                        + T.t("\u05DB\u05D3\u05D9 \u05DC\u05D6\u05D4\u05D5\u05EA \u05E9\u05D9\u05D7\u05D5\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4, \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E7\u05D5\u05E8\u05D0\u05EA \u05D0\u05EA \u05D4\u05D4\u05EA\u05E8\u05D0\u05D4 \"\u05E9\u05D9\u05D7\u05D4 \u05E0\u05DB\u05E0\u05E1\u05EA\" \u05E9\u05DC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4.\n\n")
                        + T.t("\u05D4\u05E4\u05E2\u05DC\u05D4 (\u05E4\u05E2\u05DD \u05D0\u05D7\u05EA):\n")
                        + T.t("1. \u05DC\u05D7\u05E5 \"\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4\" \u2190 \u05EA\u05E4\u05E8\u05D9\u05D8 \u22EE \u05DC\u05DE\u05E2\u05DC\u05D4 \u2190 \"\u05D0\u05E4\u05E9\u05E8 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05DE\u05D5\u05D2\u05D1\u05DC\u05D5\u05EA\" (\u05D0\u05DD \u05DE\u05D5\u05E4\u05D9\u05E2).\n")
                        + T.t("2. \u05D7\u05D6\u05D5\u05E8 \u05D5\u05DC\u05D7\u05E5 \"\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA\" \u05D5\u05D4\u05E4\u05E2\u05DC \u05D0\u05EA \"On IT\".\n\n")
                        + T.t("\u05D4\u05D6\u05D9\u05D4\u05D5\u05D9 \u05E2\u05D5\u05D1\u05D3 \u05DB\u05E9\u05D4\u05E9\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D6\u05D4\u05D4 \u05DC\u05E9\u05DD \u05D1\u05D0\u05E7\u05E1\u05DC, \u05DB\u05E9\u05D4\u05DE\u05E1\u05E4\u05E8 \u05DC\u05D0 \u05E9\u05DE\u05D5\u05E8 (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE\u05E6\u05D9\u05D2 \u05DE\u05E1\u05E4\u05E8), ")
                        + T.t("\u05D0\u05D5 \u05D3\u05E8\u05DA \u05D4\u05DE\u05E1\u05E4\u05E8 \u05D4\u05E9\u05DE\u05D5\u05E8 \u05D1\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8."))
                .setPositiveButton(T.t("\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA"), (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    } catch (Exception e) {
                        Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DE\u05E1\u05DA \u05D4\u05D4\u05D2\u05D3\u05E8\u05D4"), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(T.t("\u05DE\u05D4 \u05D6\u05D5\u05D4\u05D4 \u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"), (d, w) -> showWaLog())
                .setNeutralButton(T.t("\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"), (d, w) -> startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
                .show();
    }

    private void showWaLog() {
        SharedPreferences sp = CallLogger.prefs(this);
        long conn = sp.getLong(WaCallListener.KEY_CONNECTED, 0);
        String log = sp.getString(WaCallListener.KEY_LOG, "");
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA"))
                .setMessage(T.t("\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E9\u05D9\u05E8\u05D5\u05EA \u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA: ") + (conn == 0 ? T.t("\u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0 \u05D4\u05EA\u05D7\u05D1\u05E8") : TicketDb.fmt(conn))
                        + "\n\n" + (log.isEmpty() ? T.t("\u05DC\u05D0 \u05D4\u05EA\u05E7\u05D1\u05DC\u05D5 \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E2\u05D3\u05D9\u05D9\u05DF.") : log))
                .setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .show();
    }

    // ------------------------------------------------------------------ Access write-back

    private void startAccessUpdate() {
        final List<String> edits = Data.list(this, Data.KEY_ACC_EDITS);
        final List<String> dels = Data.list(this, Data.KEY_ACC_DELETES);
        if (edits.isEmpty() && dels.isEmpty()) {
            Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E9\u05D9\u05E0\u05D5\u05D9\u05D9\u05DD \u05DC\u05E2\u05D3\u05DB\u05D5\u05DF \u05D1-Access"), Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05E7\u05D5\u05D1\u05E5 Access"))
                .setMessage(edits.size() + T.t(" \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DC\u05E2\u05D3\u05DB\u05D5\u05DF/\u05D4\u05D5\u05E1\u05E4\u05D4, ") + dels.size() + T.t(" \u05DC\u05DE\u05D7\u05D9\u05E7\u05D4.\n\n")
                        + T.t("\u05D1\u05D7\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5 \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4-Access \u05D4\u05E2\u05D3\u05DB\u05E0\u05D9 (\u05DC\u05DE\u05E9\u05DC \u05DE-Google Drive \u2190 Metzer). ")
                        + T.t("\u05D4\u05E9\u05D9\u05E0\u05D5\u05D9\u05D9\u05DD \u05DE\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05D9\u05D9\u05DB\u05EA\u05D1\u05D5 \u05DC\u05EA\u05D5\u05DB\u05D5, \u05D5\u05E9\u05D0\u05E8 \u05D4\u05E8\u05E9\u05D5\u05DE\u05D5\u05EA \u05DC\u05D0 \u05D9\u05E9\u05EA\u05E0\u05D5.\n\n\u05D5\u05D3\u05D0 \u05E9\u05D4\u05E7\u05D5\u05D1\u05E5 \u05E1\u05D2\u05D5\u05E8 \u05D1-Access \u05D1\u05DE\u05D7\u05E9\u05D1."))
                .setPositiveButton(T.t("\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D1\u05E5 Access"), (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    startActivityForResult(i, REQ_ACCESS_SOURCE);
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** The user picked the current Access file: keep a fresh copy, then ask where to save the result. */
    private void accessSourcePicked(final Uri uri) {
        Toast.makeText(this, T.t("\u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5\u2026"), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                byte[] bytes;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E4\u05EA\u05D5\u05D7 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5"));
                    bytes = ClientStore.readAll(in);
                }
                if (bytes.length == 0) throw new IOException(T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05E9\u05E0\u05D1\u05D7\u05E8 \u05E8\u05D9\u05E7 (0 \u05D1\u05EA\u05D9\u05DD). \u05D1\u05D7\u05E8 \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4-Access \u05D4\u05DE\u05E7\u05D5\u05E8\u05D9."));
                if (!AccessImport.isAccess(bytes)) throw new IOException(T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05E9\u05E0\u05D1\u05D7\u05E8 \u05D0\u05D9\u05E0\u05D5 \u05E7\u05D5\u05D1\u05E5 Access"));
                final File copy = new File(getFilesDir(), Data.ACCESS_COPY);
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(copy)) {
                    o.write(bytes);
                }
                try {
                    getContentResolver().takePersistableUriPermission(uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (Exception ignored) { Err.log(ignored); }
                CallLogger.prefs(this).edit().putString(Data.KEY_ACC_URI, uri.toString()).apply();
                final List<String> tables = AccessImport.tables(copy);
                String table = CallLogger.prefs(this).getString(Data.KEY_ACC_TABLE, "");
                if (!tables.contains(table)) {
                    if (tables.size() == 1) {
                        CallLogger.prefs(this).edit().putString(Data.KEY_ACC_TABLE, tables.get(0)).apply();
                    } else {
                        runOnUiThread(() -> new AlertDialog.Builder(this)
                                .setTitle(T.t("\u05D1\u05D0\u05D9\u05D6\u05D5 \u05D8\u05D1\u05DC\u05D4 \u05E0\u05DE\u05E6\u05D0\u05D9\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA?"))
                                .setItems(tables.toArray(new String[0]), (d, w) -> {
                                    CallLogger.prefs(this).edit().putString(Data.KEY_ACC_TABLE, tables.get(w)).apply();
                                    showSaveOptions(uri, bytes.length);
                                })
                                .show());
                        return;
                    }
                }
                final int size = bytes.length;
                runOnUiThread(() -> showSaveOptions(uri, size));
            } catch (Throwable e) {
                final String msg = errorText(e);
                runOnUiThread(() -> new AlertDialog.Builder(this).setTitle(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5"))
                        .setMessage(msg).setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), null).show());
            }
        }).start();
    }

    private void showSaveOptions(final Uri source, int size) {
        final String[] opts = {
                T.t("\uD83D\uDCE4 \u05E9\u05EA\u05E3 / \u05E9\u05DE\u05D5\u05E8 \u05DC-Drive"),
                T.t("\uD83D\uDCC1 \u05E9\u05DE\u05D5\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF (\u05EA\u05D9\u05E7\u05D9\u05D9\u05EA \u05D4\u05D5\u05E8\u05D3\u05D5\u05EA)"),
                T.t("\uD83D\uDCBE \u05E9\u05DE\u05D5\u05E8 \u05DB\u05E7\u05D5\u05D1\u05E5 \u05D7\u05D3\u05E9"),
                T.t("\u270F\uFE0F \u05E2\u05D3\u05DB\u05DF \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5 \u05E9\u05E0\u05D1\u05D7\u05E8: ") + describe(source),
                T.t("\uD83D\uDCE7 \u05E9\u05DC\u05D7 \u05D1\u05DE\u05D9\u05D9\u05DC (Gmail)")};
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05E0\u05E7\u05E8\u05D0 (") + (size / 1024) + T.t(" KB). \u05D0\u05D9\u05E4\u05D4 \u05DC\u05E9\u05DE\u05D5\u05E8 \u05D0\u05EA \u05D4\u05DE\u05E2\u05D5\u05D3\u05DB\u05DF?"))
                .setItems(opts, (d, w) -> {
                    if (w == 0) {
                        runAccessUpdate(null);
                    } else if (w == 1) {
                        runAccessUpdate(Uri.parse("downloads:"));
                    } else if (w == 2) {
                        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
                        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("application/octet-stream");
                        String ext = AccessImport.extension(new File(getFilesDir(), Data.ACCESS_COPY));
                        i.putExtra(Intent.EXTRA_TITLE, "clients-" + date + "." + ext);
                        startActivityForResult(i, REQ_ACCESS_SAVE);
                    } else if (w == 3) {
                        runAccessUpdate(source);
                    } else {
                        runAccessUpdate(Uri.parse("gmail:"));
                    }
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    /** Writes bytes to a document; checks the result is not empty. Drive needs mode "w" (not "wt"). */
    private String writeDocument(Uri target, byte[] out) throws IOException {
        String auth = target.getAuthority() == null ? "" : target.getAuthority();
        boolean drive = auth.contains("com.google.android.apps.docs");
        String[] modes = drive ? new String[]{"w", "rwt", "wt"} : new String[]{"wt", "w", "rwt"};
        Exception lastErr = null;
        for (String mode : modes) {
            try (android.os.ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(target, mode)) {
                if (pfd == null) continue;
                try (java.io.FileOutputStream os = new java.io.FileOutputStream(pfd.getFileDescriptor())) {
                    os.write(out);
                    os.flush();
                    try { os.getFD().sync(); } catch (Exception ignored) { Err.log(ignored); }
                }
            } catch (Exception e) {
                lastErr = e;
                continue;
            }
            long len = readLength(target);
            if (len <= 0) {
                try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
                len = readLength(target);
            }
            if (len == out.length) return T.t("\u2713 \u05D0\u05D5\u05DE\u05EA (") + (out.length / 1024) + " KB)";
            if (len > 0 && !drive) return T.t("\u05E0\u05DB\u05EA\u05D1\u05D5 ") + len + T.t(" \u05D1\u05EA\u05D9\u05DD");
        }
        throw new IOException(T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05E0\u05E9\u05DE\u05E8 \u05E8\u05D9\u05E7") + (lastErr == null ? "" : " (" + lastErr.getMessage() + ")")
                + T.t(". \u05D4\u05E9\u05EA\u05DE\u05E9 \u05D1\"\u05E9\u05EA\u05E3 / \u05E9\u05DE\u05D5\u05E8 \u05DC-Drive\"."));
    }

    private long readLength(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            return in == null ? -1 : ClientStore.readAll(in).length;
        } catch (Exception e) {
            return -1;
        }
    }

    /** Reads the newest Access file, writes the app's changes into it, and saves it to target. */
    private void runAccessUpdate(final Uri targetIn) {
        final boolean viaGmail = targetIn != null && "gmail".equals(targetIn.getScheme());
        final Uri target = viaGmail ? null : targetIn;
        Toast.makeText(this, T.t("\u05DE\u05E2\u05D3\u05DB\u05DF \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4-Access\u2026"), Toast.LENGTH_SHORT).show();
        final String uriStr = CallLogger.prefs(this).getString(Data.KEY_ACC_URI, "");
        new Thread(() -> {
            try {
                // 1. Start from the copy of the Access file the user just picked.
                File work = new File(getCacheDir(), "work.accdb");
                byte[] src;
                File copy = new File(getFilesDir(), Data.ACCESS_COPY);
                if (!copy.exists()) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D1\u05E5 Access. \u05DC\u05D7\u05E5 \u05E9\u05D5\u05D1 \u05E2\u05DC \"\u05E2\u05D3\u05DB\u05D5\u05DF \u05E7\u05D5\u05D1\u05E5 Access\" \u05D5\u05D1\u05D7\u05E8 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5."));
                try (InputStream in = new java.io.FileInputStream(copy)) {
                    src = ClientStore.readAll(in);
                }
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(work)) {
                    o.write(src);
                }

                // 2. Apply the app's changes.
                ClientStore s = Data.get(this);
                List<String> edits = Data.list(this, Data.KEY_ACC_EDITS);
                List<List<String>> changed = new ArrayList<>();
                List<Integer> changedRows = new ArrayList<>();
                for (int r = 0; r < s.rows.size(); r++) {
                    if (edits.contains(Data.identity(s, r))) {
                        changed.add(s.rows.get(r));
                        changedRows.add(r);
                    }
                }
                List<String> dels = new ArrayList<>();
                for (String d : Data.list(this, Data.KEY_ACC_DELETES)) dels.add(d.substring(2));
                String table = CallLogger.prefs(this).getString(Data.KEY_ACC_TABLE, "");
                AccessExport.Result res = AccessExport.apply(work, table, s.headers, changed, dels,
                        Data.ID_COL, s.headers.get(s.nameCol));

                if (src.length == 0) throw new IOException(T.t("\u05E7\u05D5\u05D1\u05E5 \u05D4\u05DE\u05E7\u05D5\u05E8 \u05E9\u05E0\u05E7\u05E8\u05D0 \u05DE-Drive \u05E8\u05D9\u05E7 (0 \u05D1\u05EA\u05D9\u05DD). \u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5 \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA Drive \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D5\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1."));
                final long srcLen = src.length;
                // 2b. Make sure the result opens and reads completely before writing it anywhere.
                int rowsAfter;
                try {
                    rowsAfter = AccessImport.verify(work, table);
                } catch (Exception ve) {
                    throw new IOException(T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5 \u05D4\u05DE\u05E2\u05D5\u05D3\u05DB\u05DF \u05E0\u05DB\u05E9\u05DC\u05D4 - \u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8, \u05D4\u05DE\u05E7\u05D5\u05E8\u05D9 \u05DC\u05D0 \u05D4\u05E9\u05EA\u05E0\u05D4. (") + ve.getMessage() + ")");
                }
                // Keep the version before this update, so it can be restored.
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(getFilesDir(), "access-before-update.bin"))) {
                    o.write(src);
                }

                // 3. Write the result.
                byte[] out;
                try (InputStream in = new java.io.FileInputStream(work)) {
                    out = ClientStore.readAll(in);
                }
                if (out.length == 0) throw new IOException(T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05D4\u05DE\u05E2\u05D5\u05D3\u05DB\u05DF \u05E8\u05D9\u05E7 - \u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8"));
                final String where;
                final String verifiedText;
                final boolean drive;
                File shared = null;
                if (target == null) {
                    String date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
                    File dir = new File(getCacheDir(), "share");
                    dir.mkdirs();
                    shared = new File(dir, "clients-" + date + "." + AccessImport.extension(work));
                    try (java.io.FileOutputStream o = new java.io.FileOutputStream(shared)) {
                        o.write(out);
                    }
                    where = shared.getName() + T.t(" (\u05DC\u05E9\u05D9\u05EA\u05D5\u05E3)");
                    verifiedText = "\u2713 " + (out.length / 1024) + " KB";
                    drive = false;
                } else if ("downloads".equals(target.getScheme())) {
                    String date = new java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(new java.util.Date());
                    String name = "clients-" + date + "." + AccessImport.extension(work);
                    android.content.ContentValues cv = new android.content.ContentValues();
                    cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                    cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream");
                    cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/");
                    Uri dl = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (dl == null) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05D9\u05E6\u05D5\u05E8 \u05E7\u05D5\u05D1\u05E5 \u05D1\u05EA\u05D9\u05E7\u05D9\u05D9\u05EA \u05D4\u05D4\u05D5\u05E8\u05D3\u05D5\u05EA"));
                    try (java.io.OutputStream os = getContentResolver().openOutputStream(dl)) {
                        if (os == null) throw new IOException(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05DB\u05EA\u05D5\u05D1"));
                        os.write(out);
                    }
                    verifiedText = "\u2713 " + (readLength(dl) / 1024) + " KB";
                    where = name + T.t(" (\u05D4\u05E7\u05D1\u05E6\u05D9\u05DD \u05E9\u05DC\u05D9 \u2190 \u05D4\u05D5\u05E8\u05D3\u05D5\u05EA)");
                    drive = false;
                } else {
                    verifiedText = writeDocument(target, out);
                    where = describe(target);
                    drive = target.getAuthority() != null && target.getAuthority().contains("com.google.android.apps.docs");
                }
                final File sharedFile = shared;
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(getFilesDir(), Data.ACCESS_COPY))) {
                    o.write(out);
                }

                // 4. New clients got an ID from Access: keep it in the app too.
                int ic = s.headers.indexOf(Data.ID_COL);
                if (ic >= 0) {
                    for (java.util.Map.Entry<Integer, String> e : res.newKeys.entrySet()) {
                        s.rows.get(changedRows.get(e.getKey())).set(ic, e.getValue());
                    }
                }
                s.saveFile(new File(getFilesDir(), Data.FILE));
                Data.reset();
                Data.clearAccessChanges(this);
                CallLogger.prefs(this).edit().putBoolean(Data.KEY_EDITED, false).apply();

                final String msg = T.t("\u05E0\u05E9\u05DE\u05E8 \u05D0\u05DC: ") + where + "  " + verifiedText + "\n"
                        + T.t("\u05D2\u05D5\u05D3\u05DC: \u05DE\u05E7\u05D5\u05E8 ") + (srcLen / 1024) + T.t(" KB \u2190 \u05DE\u05E2\u05D5\u05D3\u05DB\u05DF ") + (out.length / 1024) + " KB\n\n"
                        + (drive ? T.t("Google Drive \u05DE\u05E1\u05E0\u05DB\u05E8\u05DF \u05DC\u05DE\u05D7\u05E9\u05D1 \u05EA\u05D5\u05DA \u05D3\u05E7\u05D4-\u05E9\u05EA\u05D9\u05D9\u05DD. \u05D0\u05DD \u05D4\u05E7\u05D5\u05D1\u05E5 \u05E4\u05EA\u05D5\u05D7 \u05D1-Access \u05D1\u05DE\u05D7\u05E9\u05D1, \u05E1\u05D2\u05D5\u05E8 \u05D0\u05D5\u05EA\u05D5 - ")
                        + T.t("\u05D0\u05D7\u05E8\u05EA Drive \u05D9\u05E9\u05DE\u05D5\u05E8 \u05E2\u05D5\u05EA\u05E7 \u05E0\u05D5\u05E1\u05E3 \u05D1\u05E9\u05DD \u05E2\u05DD (1).\n\n") : "")
                        + T.t("\u05D1\u05E7\u05D5\u05D1\u05E5 ") + rowsAfter + T.t(" \u05E8\u05E9\u05D5\u05DE\u05D5\u05EA.\n")
                        + T.t("\u05E7\u05D5\u05D1\u05E5 \u05D4-Access \u05E2\u05D5\u05D3\u05DB\u05DF: ") + res.updated + T.t(" \u05E2\u05D5\u05D3\u05DB\u05E0\u05D5, ") + res.added + T.t(" \u05E0\u05D5\u05E1\u05E4\u05D5, ")
                        + res.deleted + T.t(" \u05E0\u05DE\u05D7\u05E7\u05D5")
                        + (res.notFound > 0 ? "\n" + res.notFound + T.t(" \u05DC\u05DE\u05D7\u05D9\u05E7\u05D4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D5 \u05D1\u05E7\u05D5\u05D1\u05E5") : "")
                        + (res.warnings.isEmpty() ? "" : T.t("\n\n\u05E9\u05D3\u05D5\u05EA \u05E9\u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8\u05D5:\n") + String.join("\n", res.warnings));
                runOnUiThread(() -> {
                    if (sharedFile != null) {
                        Uri u = FilesProvider.uriFor(sharedFile);
                        Intent si = new Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                                .putExtra(Intent.EXTRA_STREAM, u)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        si.setClipData(android.content.ClipData.newRawUri("", u));
                        if (viaGmail) {
                            si.setPackage("com.google.android.gm");
                            si.putExtra(Intent.EXTRA_SUBJECT, T.t("\u05D1\u05D3\u05D9\u05E7\u05EA Access"));
                            si.putExtra(Intent.EXTRA_TEXT, T.t("\u05E7\u05D5\u05D1\u05E5 Access \u05DE\u05E2\u05D5\u05D3\u05DB\u05DF: ") + sharedFile.getName()
                                    + " (" + (sharedFile.length() / 1024) + " KB)");
                            try {
                                startActivity(si);
                            } catch (Exception e) {
                                si.setPackage(null);
                                startActivity(Intent.createChooser(si, T.t("\u05E9\u05DC\u05D9\u05D7\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5")));
                            }
                        } else {
                            startActivity(Intent.createChooser(si, T.t("\u05E9\u05DE\u05D5\u05E8 \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4-Access (\u05D1\u05D7\u05E8: \u05E9\u05DE\u05D9\u05E8\u05D4 \u05D1-Drive)")));
                        }
                    }
                    new AlertDialog.Builder(this).setTitle(T.t("\u05D4\u05E2\u05D3\u05DB\u05D5\u05DF \u05D4\u05D5\u05E9\u05DC\u05DD")).setMessage(msg)
                            .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), null).show();
                    refresh();
                });
            } catch (Throwable e) {
                final String msg = errorText(e);
                runOnUiThread(() -> new AlertDialog.Builder(this).setTitle(T.t("\u05D4\u05E2\u05D3\u05DB\u05D5\u05DF \u05E0\u05DB\u05E9\u05DC"))
                        .setMessage(msg + T.t("\n\n\u05D0\u05E4\u05E9\u05E8 \u05DC\u05E0\u05E1\u05D5\u05EA \"\u05E9\u05DE\u05D5\u05E8 \u05DB\u05E7\u05D5\u05D1\u05E5 \u05D7\u05D3\u05E9\"."))
                        .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), null).show());
            }
        }).start();
    }

    /** "file name (Google Drive)" for a document Uri. */
    private String describe(Uri u) {
        String name = u.getLastPathSegment();
        try (android.database.Cursor c = getContentResolver().query(u,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
        } catch (Exception ignored) { Err.log(ignored); }
        String auth = u.getAuthority() == null ? "" : u.getAuthority();
        String place = auth.contains("com.google.android.apps.docs") ? "Google Drive"
                : auth.contains("externalstorage") || auth.contains("media") || auth.contains("downloads") ? T.t("\u05D6\u05D9\u05DB\u05E8\u05D5\u05DF \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF")
                : auth.contains("onedrive") || auth.contains("skydrive") ? "OneDrive" : auth;
        return name + " (" + place + ")";
    }

    private void installCrashCatcher() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        if (prev instanceof CrashSaver) return;
        Thread.setDefaultUncaughtExceptionHandler(new CrashSaver(getApplicationContext(), prev));
    }

    static final class CrashSaver implements Thread.UncaughtExceptionHandler {
        private final android.content.Context ctx;
        private final Thread.UncaughtExceptionHandler prev;

        CrashSaver(android.content.Context c, Thread.UncaughtExceptionHandler p) {
            ctx = c;
            prev = p;
        }

        @Override
        public void uncaughtException(Thread t, Throwable e) {
            try {
                String quiet = Err.summary(6);   // what went wrong quietly before the crash
                CallLogger.prefs(ctx).edit().putString("last_crash", errorText(e)
                        + (quiet.isEmpty() ? "" : "\n\n\u05E9\u05D2\u05D9\u05D0\u05D5\u05EA \u05E9\u05E7\u05D8\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05DB\u05DF (" + Err.total() + "):\n" + quiet)).commit();
            } catch (Throwable ignored) { /* the crash itself is passed on below */ }
            if (prev != null) prev.uncaughtException(t, e);
        }
    }

    /** Full error text for troubleshooting: type, message, cause and where it happened. */
    static String errorText(Throwable e) {
        StringBuilder sb = new StringBuilder();
        Throwable t = e;
        int depth = 0;
        while (t != null && depth < 3) {
            if (depth > 0) sb.append("\n\u2190 ");
            sb.append(t.getClass().getSimpleName());
            if (t.getMessage() != null) sb.append(": ").append(t.getMessage());
            StackTraceElement[] st = t.getStackTrace();
            for (int k = 0; k < Math.min(3, st.length); k++) {
                sb.append("\n   at ").append(st[k].getClassName().replace("com.healthmarketscience.jackcess.", "jk."))
                        .append('.').append(st[k].getMethodName()).append(':').append(st[k].getLineNumber());
            }
            t = t.getCause();
            depth++;
        }
        return sb.toString();
    }

    private void startBackup() {
        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, "backup-service-" + date + ".zip");
        Toast.makeText(this, T.t("\u05D1\u05D7\u05E8 \u05D4\u05D9\u05DB\u05DF \u05DC\u05E9\u05DE\u05D5\u05E8 - \u05DE\u05D5\u05DE\u05DC\u05E5 Google Drive"), Toast.LENGTH_LONG).show();
        startActivityForResult(i, REQ_BACKUP);
    }

    private void chooseNavColumn() {
        Nav.chooseColumn(this, this::refresh);
    }

    /** Which Excel columns to hide in the client card. */
    private void chooseHiddenColumns() {
        final ClientStore s = Data.get(this);
        if (s.headers.isEmpty()) {
            Toast.makeText(this, T.t("\u05D9\u05D9\u05D1\u05D0 \u05E7\u05D5\u05D3\u05DD \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4\u05D0\u05E7\u05E1\u05DC"), Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] names = s.headers.toArray(new String[0]);
        final boolean[] checked = new boolean[names.length];
        List<String> hidden = Data.hiddenColumns(this);
        for (int i = 0; i < names.length; i++) checked[i] = hidden.contains(names[i].trim());
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05E1\u05DE\u05DF \u05E9\u05D3\u05D5\u05EA \u05E9\u05DC\u05D0 \u05D9\u05D5\u05E6\u05D2\u05D5 \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7"))
                .setMultiChoiceItems(names, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), (d, w) -> {
                    List<String> chosen = new ArrayList<>();
                    for (int i = 0; i < names.length; i++) if (checked[i]) chosen.add(names[i].trim());
                    Data.saveHiddenColumns(this, chosen);
                    refresh();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private void chooseNameColumn() {
        final ClientStore s = Data.get(this);
        if (s.headers.isEmpty()) {
            Toast.makeText(this, T.t("\u05D9\u05D9\u05D1\u05D0 \u05E7\u05D5\u05D3\u05DD \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4\u05D0\u05E7\u05E1\u05DC"), Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] names = s.headers.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05D1\u05D0\u05D9\u05D6\u05D5 \u05E2\u05DE\u05D5\u05D3\u05D4 \u05E0\u05DE\u05E6\u05D0 \u05E9\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7?"))
                .setSingleChoiceItems(names, s.nameCol, (d, which) -> {
                    Data.saveNameColumn(this, names[which]);
                    d.dismiss();
                    refresh();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private void choosePhoneColumns() {
        final ClientStore s = Data.get(this);
        if (s.headers.isEmpty()) {
            Toast.makeText(this, T.t("\u05D9\u05D9\u05D1\u05D0 \u05E7\u05D5\u05D3\u05DD \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4\u05D0\u05E7\u05E1\u05DC"), Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] names = s.headers.toArray(new String[0]);
        final boolean[] checked = new boolean[names.length];
        for (int c : s.phoneCols) checked[c] = true;
        new AlertDialog.Builder(this)
                .setTitle(T.t("\u05E1\u05DE\u05DF \u05D0\u05EA \u05D4\u05E2\u05DE\u05D5\u05D3\u05D5\u05EA \u05E9\u05D1\u05D4\u05DF \u05DE\u05E1\u05E4\u05E8\u05D9 \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF"))
                .setMultiChoiceItems(names, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8"), (d, w) -> {
                    List<String> chosen = new ArrayList<>();
                    for (int i = 0; i < names.length; i++) if (checked[i]) chosen.add(names[i]);
                    Data.savePhoneColumns(this, chosen);
                    refresh();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .show();
    }

    private void testPopup() {
        ClientStore s = Data.get(this);
        if (s.rows.isEmpty()) {
            Toast.makeText(this, T.t("\u05D9\u05D9\u05D1\u05D0 \u05E7\u05D5\u05D3\u05DD \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4\u05D0\u05E7\u05E1\u05DC"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, T.t("\u05D1\u05E6\u05E2 \u05E7\u05D5\u05D3\u05DD \u05D0\u05EA \u05E9\u05DC\u05D1 3 \u05DB\u05D3\u05D9 \u05DC\u05E8\u05D0\u05D5\u05EA \u05D0\u05EA \u05D4\u05D7\u05DC\u05D5\u05E0\u05D9\u05EA"), Toast.LENGTH_LONG).show();
        }
        CallPopup.show(this, 0);
    }

    // ------------------------------------------------------------------ helpers

    private Button addButton(LinearLayout root, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        root.addView(b, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
