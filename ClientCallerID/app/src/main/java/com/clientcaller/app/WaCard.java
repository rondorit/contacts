package com.clientcaller.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The big card over WhatsApp while typing / dictating a promise ("\u05D0\u05E4\u05D2\u05D5\u05E9 \u05D0\u05D5\u05EA\u05DA \u05DE\u05D7\u05E8 \u05D1-10:30 \u05D1\u05E8\u05D7\u05D5\u05D1\u2026"):
 * it stays open and keeps reading while the message grows (time, place, who), says when it has everything,
 * and only then is chosen \u2013 \u23F0 reminder \u00B7 \uD83D\uDCC5 meeting \u00B7 \uD83D\uDCC5 meeting + calendar \u00B7 \u270F\uFE0F edit. Drawn by the accessibility service
 * (an accessibility overlay: no extra permission, does not take the keyboard).
 */
final class WaCard {
    private WaCard() { }

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable AUTO_CLOSE = WaCard::close;
    private static WindowManager wm;
    private static View view;
    private static TextView head, when, where, who, src, state;
    private static JSONObject cur;
    private static String text = "";
    private static boolean sent;

    static boolean open() { return view != null; }

    /** Found (or found more) in the draft: show / update the card. still = the typing paused. */
    static boolean show(AccessibilityService s, JSONObject o, String t, boolean still) {
        if (o == null) return false;
        if (view == null) build(s);
        if (view == null) return false;
        cur = o;
        text = t;
        sent = false;
        fill(s);
        if (still) stable(s); else typing(s);
        H.removeCallbacks(AUTO_CLOSE);
        H.postDelayed(AUTO_CLOSE, 10 * 60_000L);
        return true;
    }

    /** The message is still being typed: wait for the rest. */
    static void typing(Context c) {
        if (view == null || sent) return;
        state.setText("\u23F3 \u05DE\u05DE\u05E9\u05D9\u05DA \u05DC\u05E7\u05DC\u05D5\u05D8\u2026 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05DE\u05E9\u05D9\u05DA \u05DC\u05DB\u05EA\u05D5\u05D1 \u05D0\u05D5 \u05DC\u05D4\u05DB\u05EA\u05D9\u05D1 (\u05D9\u05D5\u05DD, \u05E9\u05E2\u05D4, \u05DE\u05E7\u05D5\u05DD)");
        state.setTextColor(Theme.WARNING);
    }

    private static void stable(Context c) {
        if (view == null || sent) return;
        boolean meet = "meeting".equals(cur.optString("type"));
        boolean place = !cur.optString("address").isEmpty() || !cur.optString("place").isEmpty();
        state.setText(meet && !place ? "\u2713 \u05E0\u05E7\u05DC\u05D8\u05D5 \u05D9\u05D5\u05DD \u05D5\u05E9\u05E2\u05D4 \u00B7 \u05DE\u05E7\u05D5\u05DD \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05D0\u05DE\u05E8 \u2013 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05DE\u05E9\u05D9\u05DA \u05DC\u05DB\u05EA\u05D5\u05D1 \u05D0\u05D5 \u05DC\u05D1\u05D7\u05D5\u05E8" : "\u2713 \u05E0\u05E7\u05DC\u05D8\u05D5 \u05DB\u05DC \u05D4\u05E4\u05E8\u05D8\u05D9\u05DD \u2013 \u05D1\u05D3\u05D5\u05E7 \u05D5\u05D1\u05D7\u05E8 (\u05D0\u05D5 \u05D4\u05DE\u05E9\u05DA \u05DC\u05DB\u05EA\u05D5\u05D1)");
        state.setTextColor(meet && !place ? Theme.WARNING : Theme.MINT);
    }

    /** The message was sent: the final reading, from the whole message. */
    static void sent(Context c, JSONObject o, String t) {
        if (view == null) return;
        if (o != null) { cur = o; text = t; }
        sent = true;
        fill(c);
        state.setText("\u2713 \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05E0\u05E9\u05DC\u05D7\u05D4 \u2013 \u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05D4\u05E4\u05E8\u05D8\u05D9\u05DD \u05D5\u05D1\u05D7\u05E8");
        state.setTextColor(Theme.MINT);
        H.removeCallbacks(AUTO_CLOSE);
        H.postDelayed(AUTO_CLOSE, 5 * 60_000L);
    }

    static void close() {
        H.removeCallbacks(AUTO_CLOSE);
        try { if (view != null && wm != null) wm.removeView(view); } catch (Exception ignored) { Err.log(ignored); }
        view = null;
    }

    private static void fill(Context c) {
        String type = cur.optString("type");
        head.setText(("meeting".equals(type) ? "\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4" : "call".equals(type) ? "\uD83D\uDCDE \u05E9\u05D9\u05D7\u05D4 \u05D7\u05D5\u05D6\u05E8\u05EA" : "\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA") + " \u2013 " + cur.optString("title"));
        long w = ChatCommit.when(cur);
        String day = w <= 0 ? "" : new SimpleDateFormat("EEEE d/M", new Locale("he")).format(new Date(w));
        String rel = "";
        if (w > 0) {
            java.util.Calendar a = java.util.Calendar.getInstance(), b = java.util.Calendar.getInstance();
            b.setTimeInMillis(w);
            int dd = b.get(java.util.Calendar.DAY_OF_YEAR) - a.get(java.util.Calendar.DAY_OF_YEAR) + 365 * (b.get(java.util.Calendar.YEAR) - a.get(java.util.Calendar.YEAR));
            rel = dd == 0 ? "\u05D4\u05D9\u05D5\u05DD \u00B7 " : dd == 1 ? "\u05DE\u05D7\u05E8 \u00B7 " : dd == 2 ? "\u05DE\u05D7\u05E8\u05EA\u05D9\u05D9\u05DD \u00B7 " : "";
        }
        when.setText(w <= 0 ? "\uD83D\uDD50 \u05E9\u05E2\u05D4 \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05E7\u05DC\u05D8\u05D4" : "\uD83D\uDD50 " + rel + day + " \u00B7 " + new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(w)));
        String pl = cur.optString("address").isEmpty() ? cur.optString("place") : cur.optString("address");
        boolean meet = "meeting".equals(type);
        where.setVisibility(pl.isEmpty() && !meet ? View.GONE : View.VISIBLE);
        where.setText(pl.isEmpty() ? "\uD83D\uDCCD \u05DE\u05E7\u05D5\u05DD \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05D0\u05DE\u05E8" : "\uD83D\uDCCD " + pl);
        where.setTextColor(pl.isEmpty() ? Theme.WARNING : Theme.TEXT_PRIMARY);
        String wh = cur.optString("who");
        String ph = cur.optString("phone");
        if (ph.replaceAll("[^0-9]", "").length() < 8 && !wh.isEmpty()) {   // who I am talking to: the chat's number, kept with the offer
            ph = ChatCommit.phoneFor(who.getContext(), wh);
            try { if (!ph.isEmpty()) cur.put("phone", ph); } catch (Exception ignored) { Err.log(ignored); }
        }
        who.setVisibility(wh.isEmpty() ? View.GONE : View.VISIBLE);
        who.setText("\uD83D\uDC64 \u05E2\u05DD: " + wh + (ph.isEmpty() ? "" : "  \u00B7  " + ph + (meet ? "\n" + "\uD83D\uDCE8 \u00AB\u05E4\u05D2\u05D9\u05E9\u05D4 + \u05D9\u05D5\u05DE\u05DF\u00BB \u2013 \u05D4\u05D6\u05D9\u05DE\u05D5\u05DF \u05D9\u05D9\u05E9\u05DC\u05D7 \u05D0\u05DC\u05D9\u05D5 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4" : ""))
                + (ph.isEmpty() && meet ? "\n" + "\u26A0\uFE0F \u05D4\u05DE\u05E1\u05E4\u05E8 \u05DC\u05D0 \u05D6\u05D5\u05D4\u05D4 \u2013 \u05D4\u05D6\u05D9\u05DE\u05D5\u05DF \u05DC\u05D0 \u05D9\u05D9\u05E9\u05DC\u05D7 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA" : ""));
        src.setText("\uD83D\uDCAC \"" + (text.length() > 220 ? text.substring(0, 220) + "\u2026" : text) + "\"");
    }

    private static TextView button(Context c, String s, int bg, int fg, View.OnClickListener l) {
        TextView t = Ui.text(c, s, 16, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12));
        t.setBackground(Theme.shape(bg, 14, c));
        t.setOnClickListener(l);
        return t;
    }

    private static void act(Context c, String as) {
        if (cur == null) return;
        String id = ChatCommit.stash(c, cur);
        ChatCommit.markSeen(c, text);
        close();
        if ("edit".equals(as)) {
            try { c.startActivity(new Intent(c, OfferActivity.class).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { Err.log(ignored); }
            return;
        }
        c.sendBroadcast(new Intent(c, ChatCommit.Receiver.class).setAction(ChatCommit.ACTION).putExtra("id", id).putExtra("as", as));
    }

    private static void build(AccessibilityService s) {
        wm = (WindowManager) s.getSystemService(Context.WINDOW_SERVICE);
        FrameLayout outer = new FrameLayout(s);
        outer.setPadding(Ui.dp(s, 10), 0, Ui.dp(s, 10), 0);
        LinearLayout card = new LinearLayout(s);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(Ui.dp(s, 16), Ui.dp(s, 14), Ui.dp(s, 16), Ui.dp(s, 14));
        android.graphics.drawable.GradientDrawable bg = Theme.shape(Theme.SURFACE_RAISED, 20, s);
        bg.setStroke(Ui.dp(s, 2), Theme.MINT);
        card.setBackground(bg);
        card.setElevation(Ui.dp(s, 12));
        LinearLayout top = new LinearLayout(s);
        top.setGravity(Gravity.CENTER_VERTICAL);
        head = Ui.text(s, "", 19, Theme.TEXT_PRIMARY, true);
        top.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView x = Ui.text(s, "\u2715", 22, Theme.TEXT_SECONDARY, true);
        x.setPadding(Ui.dp(s, 12), 0, Ui.dp(s, 4), 0);
        x.setOnClickListener(v -> { ChatCommit.markSeen(s, text); close(); });
        top.addView(x);
        card.addView(top);
        state = Ui.text(s, "", 14, Theme.WARNING, true);
        state.setPadding(0, Ui.dp(s, 4), 0, Ui.dp(s, 6));
        card.addView(state);
        when = Ui.text(s, "", 20, Theme.TEXT_PRIMARY, true);
        card.addView(when);
        where = Ui.text(s, "", 18, Theme.TEXT_PRIMARY, false);
        where.setPadding(0, Ui.dp(s, 4), 0, 0);
        card.addView(where);
        who = Ui.text(s, "", 16, Theme.TEXT_PRIMARY, false);
        who.setPadding(0, Ui.dp(s, 4), 0, 0);
        card.addView(who);
        src = Ui.text(s, "", 13, Theme.TEXT_SECONDARY, false);
        src.setMaxLines(3);
        src.setPadding(0, Ui.dp(s, 6), 0, Ui.dp(s, 10));
        card.addView(src);
        LinearLayout r1 = new LinearLayout(s);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1f);
        bp.setMarginEnd(Ui.dp(s, 6));
        r1.addView(button(s, "\u23F0 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA", Theme.SURFACE, Theme.TEXT_PRIMARY, v -> act(s, "remind")), bp);
        r1.addView(button(s, "\uD83D\uDCC5 \u05E4\u05D2\u05D9\u05E9\u05D4", Theme.SURFACE, Theme.TEXT_PRIMARY, v -> act(s, "meet")), new LinearLayout.LayoutParams(bp));
        r1.addView(button(s, "\uD83D\uDCC5 + \u05D9\u05D5\u05DE\u05DF", Theme.MINT, Theme.ON_MINT, v -> act(s, "meetcal")), new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(r1);
        LinearLayout r2 = new LinearLayout(s);
        r2.setPadding(0, Ui.dp(s, 6), 0, 0);
        r2.addView(button(s, "\u270F\uFE0F \u05E2\u05E8\u05D5\u05DA", Theme.SURFACE, Theme.TEXT_PRIMARY, v -> act(s, "edit")), bp);
        r2.addView(button(s, "\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5", Theme.SURFACE, Theme.TEXT_SECONDARY, v -> { ChatCommit.markSeen(s, text); close(); }), new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(r2);
        outer.addView(card, new FrameLayout.LayoutParams(-1, -2));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP;
        lp.y = Ui.dp(s, 64);
        try { wm.addView(outer, lp); view = outer; } catch (Exception e) { view = null; }
    }
}
