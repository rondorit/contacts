package com.clientcaller.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Shows the client card over the incoming-call screen, plus a notification. */
final class CallPopup {
    private static final String CHANNEL = "client_calls";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static View overlay;
    private static String tagOverride;
    private static String lastKey = "";
    private static long lastTime;

    private CallPopup() { }

    /** Called by both call hooks; shows the card once per call if the number is a client. */
    static void onIncoming(Context ctx, final String number) {
        final Context app = ctx.getApplicationContext();
        MAIN.post(() -> {
            ClientStore s = Data.get(app);
            int row = s.find(number);
            String contact = row < 0 ? PhoneContacts.name(app, number) : null;
            boolean team = false;
            if (row < 0 && contact == null) { contact = TeamNames.name(app, number); team = contact != null; }
            if (row < 0 && contact == null) {
                org.json.JSONObject ld = Leads.byPhone(app, number);
                if (ld != null) {
                    contact = ld.optString("name").isEmpty() ? ClientStore.pretty(number) : ld.optString("name");
                    tagOverride = "\uD83D\uDCE5 " + T.t("\u05DC\u05D9\u05D3") + (ld.optString("src").isEmpty() ? "" : " \u00B7 " + ld.optString("src")) + " \u00B7 " + Leads.stageHe(ld.optString("stage"));
                }
            }
            if (row < 0 && contact == null) return;
            String k = ClientStore.key(number);
            long now = System.currentTimeMillis();
            if (k.equals(lastKey) && now - lastTime < 20000) return;
            lastKey = k;
            lastTime = now;
            if (row >= 0) show(app, row);
            else if (Settings.canDrawOverlays(app)) {
                if (team) {
                    org.json.JSONObject t = TeamNames.get(app, number);
                    String by = t == null ? "" : t.optString("byName");
                    tagOverride = "\uD83E\uDD1D " + T.t("\u05D6\u05D5\u05D4\u05D4 \u05E2\"\u05D9 \u05D4\u05E6\u05D5\u05D5\u05EA") + (by.isEmpty() ? "" : " (" + by + ")");
                }
                showContactOverlay(app, contact, number);
            }
        });
    }

    /**
     * WhatsApp call: we only get the name WhatsApp shows (contact name, or the number if not saved).
     * Find the client by number, by Excel name, or through the phone contact's numbers.
     */
    /** Excel row of a client shown by WhatsApp (number, exact Excel name, or a phone contact's numbers); -1 if none. */
    static int findClientRow(Context ctx, String shown) {
        ClientStore s = Data.get(ctx);
        if (shown.replaceAll("[^0-9]", "").length() >= 8) {
            int r = s.find(shown);
            if (r >= 0) return r;
            // A number not in the list: maybe it is saved in the phone's contacts under a name that is.
            try {
                String nm = PhoneContacts.name(ctx, shown.replaceAll("[^+0-9]", ""));
                if (nm != null && !nm.trim().isEmpty()) {
                    for (int i = 0; i < s.rows.size(); i++) if (s.name(i).trim().equalsIgnoreCase(nm.trim())) return i;
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        for (int r = 0; r < s.rows.size(); r++) {
            if (s.name(r).trim().equalsIgnoreCase(shown)) return r;
        }
        // A name from the phone's contacts: its numbers in the phone columns first.
        java.util.List<String> nums = PhoneContacts.numbersForName(ctx, shown);
        for (String ph : nums) {
            int r = s.findPrimary(ph);
            if (r >= 0) return r;
        }
        // A number found only in another column (e.g. "contact person") belongs to that row only if the names agree.
        for (String ph : nums) {
            int r = s.findOther(ph);
            if (r >= 0 && sameName(s.name(r), shown)) return r;
        }
        return -1;
    }

    /** At least two words in common (or one, when one of the names is a single word). */
    static boolean sameName(String a, String b) {
        java.util.Set<String> wa = new java.util.HashSet<>(), wb = new java.util.HashSet<>();
        for (String w : a.toLowerCase(java.util.Locale.ROOT).split("[\\s,.\\-()]+")) if (w.length() >= 2) wa.add(w);
        for (String w : b.toLowerCase(java.util.Locale.ROOT).split("[\\s,.\\-()]+")) if (w.length() >= 2) wb.add(w);
        int common = 0;
        for (String w : wa) if (wb.contains(w)) common++;
        return common >= 2 || (common == 1 && (wa.size() == 1 || wb.size() == 1));
    }

    static String onWhatsApp(Context ctx, List<String> candidates) {
        Context app = ctx.getApplicationContext();
        ClientStore s = Data.get(app);
        int row = -1;
        String number = null, who = candidates.get(0);
        for (String shown : candidates) {
            String digits = shown.replaceAll("[^0-9]", "");
            if (digits.length() >= 8) {
                if (number == null) number = shown;
                row = s.find(shown);
            }
            if (row < 0) {
                for (int r = 0; r < s.rows.size(); r++) {
                    if (s.name(r).trim().equalsIgnoreCase(shown)) { row = r; break; }
                }
            }
            if (row < 0) {
                for (String ph : PhoneContacts.numbersForName(app, shown)) {
                    int r = s.find(ph);
                    if (r >= 0) { row = r; break; }
                    if (number == null) number = ph;
                }
            }
            if (row >= 0) { who = shown; break; }
        }
        String key = "wa:" + who;
        long now = System.currentTimeMillis();
        if (key.equals(lastKey) && now - lastTime < 120000) return T.t("\u05DB\u05D1\u05E8 \u05D4\u05D5\u05E6\u05D2 (") + who + ")";
        if (!Settings.canDrawOverlays(app)) return T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05EA \u05D4\u05E6\u05D2\u05D4 \u05DE\u05E2\u05DC \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA");
        if (row >= 0) {
            lastKey = key;
            lastTime = now;
            tagOverride = T.t("\uD83D\uDCAC \u05DC\u05E7\u05D5\u05D7 \u05DE\u05EA\u05E7\u05E9\u05E8 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4");
            show(app, row);
            return T.t("\u05D6\u05D5\u05D4\u05D4 \u05DB\u05DC\u05E7\u05D5\u05D7: ") + s.name(row);
        }
        if (number != null) {
            lastKey = key;
            lastTime = now;
            tagOverride = T.t("\uD83D\uDCAC \u05DE\u05EA\u05E7\u05E9\u05E8 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4");
            showContactOverlay(app, who, number);
            return T.t("\u05DC\u05D0 \u05D1\u05D0\u05E7\u05E1\u05DC, \u05D4\u05D5\u05E6\u05D2 \u05DB\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8: ") + who;
        }
        return T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05D0\u05E7\u05E1\u05DC \u05D5\u05DC\u05D0 \u05D1\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8: ") + who;
    }

    /** Simulation: the call tile as if the number called now (a client from the list, or the given name). */
    static void simulate(Context ctx, final String number, final String name) {
        final Context app = ctx.getApplicationContext();
        MAIN.post(() -> {
            lastKey = "";
            int row = Data.get(app).find(number);
            tagOverride = "\uD83E\uDDEA " + T.t("\u05D4\u05D3\u05DE\u05D9\u05D4 \u2013 \u05E9\u05D9\u05D7\u05D4 \u05E0\u05DB\u05E0\u05E1\u05EA");
            if (row >= 0) show(app, row);
            else if (Settings.canDrawOverlays(app)) showContactOverlay(app, name.isEmpty() ? T.t("\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D3\u05D9\u05E7\u05D4") : name, number);
        });
    }

    static void show(Context ctx, int row) {
        Context app = ctx.getApplicationContext();
        if (OrgStop.on(app)) return;   // \u26D4 the organisation was stopped
        notify(app, row);
        if (Settings.canDrawOverlays(app)) showOverlay(app, row);
    }

    static void hide() {
        MAIN.post(CallPopup::removeOverlay);
    }

    private static void removeOverlay() {
        if (overlay == null) return;
        try {
            WindowManager wm = (WindowManager) overlay.getContext().getSystemService(Context.WINDOW_SERVICE);
            wm.removeView(overlay);
        } catch (Exception ignored) { Err.log(ignored); }
        overlay = null;
    }

    /** Popup for a caller found in the phone's contacts (not in the Excel list). */
    private static void showContactOverlay(final Context app, final String name, final String number) {
        removeOverlay();
        float d = app.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(app);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(T.dir());
        int p = (int) (16 * d);
        box.setPadding(p, p, p, p);
        int accent = tagOverride != null ? Theme.WA_FG : Theme.CALL_FG;
        GradientDrawable bg = Theme.shape(Theme.SURFACE, Theme.R_CARD, app);
        bg.setStroke((int) (1 * d), Theme.HAIRLINE);
        box.setBackground(bg);
        box.setElevation(0);

        TextView tag = Theme.badge(app, tagOverride != null ? tagOverride : T.t("\u05DE\u05EA\u05E7\u05E9\u05E8 \u05DE\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), accent);
        tagOverride = null;
        LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagParams.bottomMargin = Theme.dp(app, Theme.S2);
        box.addView(tag, tagParams);

        TextView nm = Theme.text(app, name, 22, Theme.TEXT_PRIMARY, 2);
        box.addView(nm);

        TextView ph = Theme.body(app, number, Theme.TEXT_SECONDARY);
        ph.setPadding(0, (int) (4 * d), 0, (int) (8 * d));
        box.addView(ph);

        final long[] openId = {0};
        final String[] openLabel = {""};
        try {
            java.util.List<String> keys = new java.util.ArrayList<>();
            keys.add(ClientStore.key(number));
            int openCount = 0;
            String last = "";
            for (TicketDb.Ticket t : TicketDb.get(app).forClient(name, keys)) {
                if (!t.isOpen()) continue;
                if (openCount == 0) { last = "#" + t.id + " " + t.title + " (" + He.status(t.status) + ")"; openId[0] = t.id; openLabel[0] = last; }
                openCount++;
            }
            if (openCount > 0) {
                TextView tk = new TextView(app);
                tk.setText(T.t("\u1F3AB \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA: ") + openCount + "\n" + last);
                tk.setTextColor(Theme.DANGER);
                tk.setTextSize(Theme.BODY);
                tk.setPadding(0, 0, 0, (int) (8 * d));
                box.addView(tk);
            }
        } catch (Exception ignored) { Err.log(ignored); }

        LinearLayout buttons = new LinearLayout(app);
        Button ticket = new Button(app);
        ticket.setText(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"));
        ticket.setAllCaps(false);
        ticket.setTextSize(18);
        final Runnable newTicket = () -> {
            removeOverlay();
            Intent i = new Intent(app, QuickTicketActivity.class)
                    .putExtra(QuickTicketActivity.EXTRA_NAME, name)
                    .putExtra(QuickTicketActivity.EXTRA_PHONE, number)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { app.startActivity(i); } catch (Exception ignored) { Err.log(ignored); }
        };
        ticket.setOnClickListener(v -> { if (openId[0] > 0) askAnother(app, box, buttons, openId[0], openLabel[0], newTicket); else newTicket.run(); });
        Button close = new Button(app);
        close.setText(T.t("\u05E1\u05D2\u05D5\u05E8"));
        close.setAllCaps(false);
        close.setOnClickListener(v -> removeOverlay());
        buttons.addView(ticket, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        buttons.addView(close, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(buttons);
        if (openId[0] > 0) askAnother(app, box, buttons, openId[0], openLabel[0], newTicket);

        FrameLayout frame = new FrameLayout(app);
        int m = (int) (12 * d);
        frame.setPadding(m, m, m, m);
        frame.addView(box);
        Ui.polish(frame);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        place(app, frame, box, lp, d);
    }

    private static void showOverlay(final Context app, final int row) {
        removeOverlay();
        ClientStore s = Data.get(app);
        float d = app.getResources().getDisplayMetrics().density;

        LinearLayout box = new LinearLayout(app);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(T.dir());
        int p = (int) (16 * d);
        box.setPadding(p, p, p, p);
        int accent = tagOverride != null ? Theme.WA_FG : Theme.CALL_FG;
        GradientDrawable bg = Theme.shape(Theme.SURFACE, Theme.R_CARD, app);
        bg.setStroke((int) (1 * d), Theme.HAIRLINE);
        box.setBackground(bg);
        box.setElevation(0);

        TextView tag = Theme.badge(app, tagOverride != null ? tagOverride : T.t("\u05DC\u05E7\u05D5\u05D7 \u05DE\u05EA\u05E7\u05E9\u05E8"), accent);
        tagOverride = null;
        LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagParams.bottomMargin = Theme.dp(app, Theme.S2);
        box.addView(tag, tagParams);

        TextView name = Theme.text(app, s.name(row), 22, Theme.TEXT_PRIMARY, 2);
        box.addView(name);

        TextView body = Theme.body(app, s.details(row), Theme.TEXT_SECONDARY);
        body.setMaxLines(10);
        body.setEllipsize(TextUtils.TruncateAt.END);
        body.setPadding(0, (int) (6 * d), 0, (int) (8 * d));
        box.addView(body);

        // Open tickets of this client, so you know what the call is probably about.
        final long[] openId = {0};
        final String[] openLabel = {""};
        try {
            int openCount = 0;
            String last = "";
            for (TicketDb.Ticket t : TicketDb.get(app).forClient(s.name(row), s.keysForRow(row))) {
                if (!t.isOpen()) continue;
                if (openCount == 0) { last = "#" + t.id + " " + t.title + " (" + He.status(t.status) + ")"; openId[0] = t.id; openLabel[0] = last; }
                openCount++;
            }
            if (openCount > 0) {
                TextView tk = new TextView(app);
                tk.setText(T.t("\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA: ") + openCount + "\n" + last);
                tk.setTextColor(Theme.DANGER);
                tk.setTextSize(Theme.BODY);
                tk.setPadding(0, 0, 0, (int) (8 * d));
                box.addView(tk);
            }
        } catch (Exception ignored) { Err.log(ignored); }

        LinearLayout buttons = new LinearLayout(app);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button ticket = new Button(app);
        ticket.setText(T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"));
        ticket.setAllCaps(false);
        ticket.setTextSize(18);
        final Runnable newTicket = () -> {
            removeOverlay();
            Intent i = new Intent(app, QuickTicketActivity.class)
                    .putExtra(QuickTicketActivity.EXTRA_ROW, row)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { app.startActivity(i); } catch (Exception ignored) { Err.log(ignored); }
        };
        ticket.setOnClickListener(v -> {
            if (openId[0] > 0) askAnother(app, box, buttons, openId[0], openLabel[0], newTicket); else newTicket.run();
        });
        buttons.addView(ticket, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button open = new Button(app);
        open.setText(T.t("\u05DB\u05E8\u05D8\u05D9\u05E1"));
        open.setAllCaps(false);
        open.setOnClickListener(v -> {
            removeOverlay();
            Intent i = new Intent(app, DetailActivity.class)
                    .putExtra(DetailActivity.EXTRA_ROW, row)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { app.startActivity(i); } catch (Exception ignored) { Err.log(ignored); }
        });
        Button close = new Button(app);
        close.setText(T.t("\u05E1\u05D2\u05D5\u05E8"));
        close.setAllCaps(false);
        close.setOnClickListener(v -> removeOverlay());
        buttons.addView(open, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        buttons.addView(close, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(buttons);
        if (openId[0] > 0) askAnother(app, box, buttons, openId[0], openLabel[0], newTicket);

        FrameLayout frame = new FrameLayout(app);
        int m = (int) (12 * d);
        frame.setPadding(m, m, m, m);
        frame.addView(box);
        Ui.polish(frame);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        place(app, frame, box, lp, d);
    }


    /** Shows the popup where the user last dragged it (top by default), lets it be dragged up / down, and brings it back
     * on top a few times during the ring: another caller-ID app (e.g. Truecaller) that opens its window after ours covers it. */
    private static void place(final Context app, final FrameLayout frame, final View handle, final WindowManager.LayoutParams lp, float d) {
        final WindowManager wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
        final android.content.SharedPreferences sp = CallLogger.prefs(app);
        lp.gravity = Gravity.TOP;
        lp.y = sp.getInt("popup_y", (int) (70 * d));
        int max = app.getResources().getDisplayMetrics().heightPixels - (int) (160 * d);
        if (lp.y > max) lp.y = Math.max(0, max);
        handle.setOnTouchListener(new View.OnTouchListener() {
            float y0; int start; boolean moved;
            @Override public boolean onTouch(View v, android.view.MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN: y0 = ev.getRawY(); start = lp.y; moved = false; return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        int dy = (int) (ev.getRawY() - y0);
                        if (Math.abs(dy) > 12) moved = true;
                        if (moved) {
                            lp.y = Math.max(0, start + dy);
                            try { wm.updateViewLayout(frame, lp); } catch (Exception ignored) { Err.log(ignored); }
                        }
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                        if (moved) sp.edit().putInt("popup_y", lp.y).apply();
                        return true;
                }
                return false;
            }
        });
        try {
            wm.addView(frame, lp);
            overlay = frame;
        } catch (Exception ignored) { return; }
        for (long ms : new long[]{1200, 2800, 5000}) {
            MAIN.postDelayed(() -> {
                if (overlay != frame) return;   // closed / replaced meanwhile
                try {
                    wm.removeViewImmediate(frame);
                    wm.addView(frame, lp);   // added last = drawn on top of the other app's window
                } catch (Exception ignored) { Err.log(ignored); }
            }, ms);
        }
    }

    /**
     * The client already has an open ticket: the tile asks "open another ticket?" in place of its buttons.
     * Yes \u2013 a new ticket; No \u2013 no new ticket, the open one opens; Cancel \u2013 back to the tile.
     */
    private static void askAnother(final Context app, final LinearLayout box, final LinearLayout buttons, final long openId, String label, final Runnable newTicket) {
        float d = app.getResources().getDisplayMetrics().density;
        final LinearLayout q = new LinearLayout(app);
        q.setOrientation(LinearLayout.VERTICAL);
        TextView msg = Theme.body(app, T.t("\u05DC\u05DC\u05E7\u05D5\u05D7 \u05D9\u05E9 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4:") + "\n" + label + "\n\n" + T.t("\u05DC\u05E4\u05EA\u05D5\u05D7 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05E0\u05D5\u05E1\u05E4\u05EA?"), Theme.TEXT_PRIMARY);
        msg.setPadding(0, (int) (4 * d), 0, (int) (8 * d));
        q.addView(msg);
        LinearLayout row = new LinearLayout(app);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button yes = new Button(app);
        yes.setText(T.t("\u05DB\u05DF \u2013 \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"));
        yes.setAllCaps(false);
        yes.setOnClickListener(v -> newTicket.run());
        Button no = new Button(app);
        no.setText(T.t("\u05DC\u05D0 \u2013 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D4\u05E4\u05EA\u05D5\u05D7\u05D4"));
        no.setAllCaps(false);
        no.setOnClickListener(v -> {
            removeOverlay();
            try { app.startActivity(new Intent(app, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, openId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { Err.log(ignored); }
        });
        Button cancel = new Button(app);
        cancel.setText(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"));
        cancel.setAllCaps(false);
        cancel.setOnClickListener(v -> { box.removeView(q); buttons.setVisibility(android.view.View.VISIBLE); });
        row.addView(yes, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(no, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        q.addView(row);
        q.addView(cancel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        buttons.setVisibility(android.view.View.GONE);
        int at = box.indexOfChild(buttons);
        box.addView(q, at < 0 ? box.getChildCount() : at + 1);
    }

    private static void notify(Context app, int row) {
        try {
            ClientStore s = Data.get(app);
            NotificationManager nm = app.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL, T.t("\u05E9\u05D9\u05D7\u05D5\u05EA \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), NotificationManager.IMPORTANCE_HIGH));
            Intent i = new Intent(app, DetailActivity.class)
                    .putExtra(DetailActivity.EXTRA_ROW, row)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(app, row, i,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            String details = s.details(row);
            int nl = details.indexOf('\n');
            Notification n = new Notification.Builder(app, CHANNEL)
                    .setSmallIcon(android.R.drawable.sym_call_incoming)
                    .setContentTitle(T.t("\u05DC\u05E7\u05D5\u05D7 \u05DE\u05EA\u05E7\u05E9\u05E8: ") + s.name(row))
                    .setContentText(nl < 0 ? details : details.substring(0, nl))
                    .setStyle(new Notification.BigTextStyle().bigText(details))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_CALL)
                    .addAction(new Notification.Action.Builder(null, T.t("\uD83D\uDCC7 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05DC\u05E7\u05D5\u05D7"), pi).build())
                    .addAction(new Notification.Action.Builder(null, T.t("\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"), PendingIntent.getActivity(app, 50000 + row,
                            new Intent(app, TicketActivity.class).putExtra(DetailActivity.EXTRA_ROW, row).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build())
                    .build();
            nm.notify(1000 + row, n);
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
