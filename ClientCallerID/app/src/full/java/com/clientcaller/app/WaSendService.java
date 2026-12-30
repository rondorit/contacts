package com.clientcaller.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * Presses "send" in WhatsApp for a message On IT just opened there (voice reply, quick answers, the meeting invitation).
 * Armed only for a few seconds after On IT opens the chat, only in WhatsApp, and only when the text box holds that message.
 * Turned on once by the user: Settings \u2192 Accessibility \u2192 On IT.
 */
public class WaSendService extends AccessibilityService {
    private static String armedText;
    private static long armedUntil;
    private static boolean backToWork;
    /** A screen to come back to right after sending (the driving screen); null = none. */
    private static Class<?> backTo;

    /** The next WhatsApp chat that opens with this text: press send. */
    static void arm(String text, boolean thenBackToWork) {
        armedText = text;
        armedUntil = System.currentTimeMillis() + 20_000;
        backToWork = thenBackToWork;
        backTo = null;
    }

    /** Same, then back to this screen (after sending). */
    static void arm(String text, Class<?> thenBackTo) {
        arm(text, false);
        backTo = thenBackTo;
    }

    static boolean enabled(Context c) {
        String on = android.provider.Settings.Secure.getString(c.getContentResolver(), android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return on != null && on.contains(c.getPackageName() + "/") && on.contains("WaSendService");
    }

    /** Opens the phone's accessibility settings, with a short explanation first. */
    static void ask(final android.app.Activity a) {
        new android.app.AlertDialog.Builder(a).setTitle("\u2705 \u05E9\u05DC\u05D9\u05D7\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")
                .setMessage("\u05DB\u05D3\u05D9 \u05E9\u05D4\u05D5\u05D3\u05E2\u05D4 \u05E9\u05D4\u05DB\u05EA\u05D1\u05EA \u05EA\u05D9\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D2\u05DD \u05D1\u05DC\u05D9 \u05DC\u05DC\u05D7\u05D5\u05E5 \"\u05E9\u05DC\u05D7\":\n\n\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05E0\u05D2\u05D9\u05E9\u05D5\u05EA \u2190 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA \u05DE\u05D5\u05EA\u05E7\u05E0\u05D5\u05EA \u2190 On IT \u2190 \u05D4\u05E4\u05E2\u05DC.\n\n"
                        + "On IT \u05DC\u05D5\u05D7\u05E5 \u05E8\u05E7 \u05E2\u05DC \"\u05E9\u05DC\u05D7\" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4, \u05E8\u05E7 \u05D1\u05E9\u05E0\u05D9\u05D5\u05EA \u05D0\u05D7\u05E8\u05D9 \u05E9\u05D4\u05D5\u05D0 \u05E2\u05E6\u05DE\u05D5 \u05E4\u05EA\u05D7 \u05D0\u05EA \u05D4\u05E6'\u05D0\u05D8 \u05E2\u05DD \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4.\n\n"
                        + "\u05D0\u05D5\u05EA\u05D5 \u05E9\u05D9\u05E8\u05D5\u05EA \u05D2\u05DD \u05D1\u05D5\u05D3\u05E7 \u05D0\u05EA \u05DE\u05D4 \u05E9\u05D0\u05EA\u05D4 \u05DE\u05E7\u05DC\u05D9\u05D3 \u05D0\u05D5 \u05DE\u05DB\u05EA\u05D9\u05D1 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 \u05E8\u05E7 \u05DB\u05D3\u05D9 \u05DC\u05D4\u05E6\u05D9\u05E2 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D0\u05D5 \u05E4\u05D2\u05D9\u05E9\u05D4 (\"\u05D0\u05EA\u05E7\u05E9\u05E8 \u05D0\u05DC\u05D9\u05DA \u05D1\u05E2\u05D5\u05D3 \u05E9\u05E2\u05EA\u05D9\u05D9\u05DD\", \"\u05E0\u05E7\u05D1\u05E2 \u05DE\u05D7\u05E8 \u05D1-11\"). \u05D4\u05D1\u05D3\u05D9\u05E7\u05D4 \u05E0\u05E2\u05E9\u05D9\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF, \u05D5\u05E9\u05D5\u05DD \u05D8\u05E7\u05E1\u05D8 \u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05DB\u05D1\u05D5\u05EA \u05D0\u05EA \u05D6\u05D4 \u05D1\u05DE\u05E1\u05DA \u05DE\u05E6\u05D1 \u05D4\u05D1\u05D5\u05D8\u05D9\u05DD.")
                .setPositiveButton("\u05E4\u05EA\u05D7 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA", (d, w) -> {
                    try { a.startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { Err.log(ignored); }
                })
                .setNegativeButton("\u05DC\u05D0 \u05E2\u05DB\u05E9\u05D9\u05D5", null).show();
    }

    // ---- watching what is typed in WhatsApp: reminders / meetings while typing or dictating
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private String draft = "", draftWho = "";
    private boolean draftOffered;
    /** The typing paused: read the whole draft again \u2013 the card opens, or takes in what was added (time, place). */
    private final Runnable pause = () -> {
        if (draft.isEmpty()) return;
        org.json.JSONObject o = ChatCommit.typingFind(this, draft, draftWho);
        if (o != null && WaCard.show(this, o, draft, true)) draftOffered = true;
        else if (o != null && !draftOffered && ChatCommit.typed(this, draft, draftWho, false)) draftOffered = true;   // no card: the notification
    };

    private void typing(AccessibilityEvent e) {
        CallLogger.prefs(this).edit().putLong("wa_typed_at", System.currentTimeMillis()).apply();
        if (armedText != null && System.currentTimeMillis() < armedUntil) return;   // On IT's own message
        AccessibilityNodeInfo src = e.getSource();
        if (src != null && (src.isPassword() || (src.getViewIdResourceName() != null && !src.getViewIdResourceName().endsWith(":id/entry")))) return;
        String now = e.getText() == null || e.getText().isEmpty() || e.getText().get(0) == null ? "" : e.getText().get(0).toString().trim();
        if (src != null && src.getText() != null) now = src.getText().toString().trim();
        h.removeCallbacks(pause);
        if (now.isEmpty()) {
            // the box emptied: the draft was sent (or erased) \u2013 the card takes the whole message; with no card, a full check (AI too)
            if (WaCard.open()) WaCard.sent(this, ChatCommit.typingFind(this, draft, draftWho), draft);
            else if (draft.length() > 8 && !draftOffered) ChatCommit.typed(this, draft, draftWho, true);
            draft = ""; draftOffered = false;
            return;
        }
        if (draft.isEmpty() || !now.startsWith(draft.substring(0, Math.min(6, draft.length())))) draftOffered = false;   // a new message
        draft = now;
        draftWho = chatName(e.getPackageName().toString());
        if (WaCard.open()) WaCard.typing(this);   // still typing: the card waits for the rest
        h.postDelayed(pause, 1400);
    }

    private String chatName(String p) {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return draftWho;
            AccessibilityNodeInfo n = first(root.findAccessibilityNodeInfosByViewId(p + ":id/conversation_contact_name"));
            return n == null || n.getText() == null ? draftWho : n.getText().toString();
        } catch (Exception x) { return draftWho; }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            CharSequence pk = e.getPackageName();
            if (pk != null && pk.toString().startsWith("com.whatsapp")) try { typing(e); } catch (Exception ignored) { Err.log(ignored); }
            return;
        }
        if (armedText == null || System.currentTimeMillis() > armedUntil) { armedText = null; return; }
        CharSequence pkg = e.getPackageName();
        if (pkg == null || !pkg.toString().startsWith("com.whatsapp")) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        String p = pkg.toString();
        // the text box must hold our message (so nothing else is ever sent)
        AccessibilityNodeInfo entry = first(root.findAccessibilityNodeInfosByViewId(p + ":id/entry"));
        if (entry == null || entry.getText() == null) return;
        String have = entry.getText().toString().trim(), want = armedText.trim();
        if (have.isEmpty() || !(have.equals(want) || want.startsWith(have.length() > 20 ? have.substring(0, 20) : have))) return;
        AccessibilityNodeInfo send = first(root.findAccessibilityNodeInfosByViewId(p + ":id/send"));
        if (send == null) {
            for (String d : new String[]{"Send", "\u05E9\u05DC\u05D7", "\u05E9\u05DC\u05D9\u05D7\u05D4"}) { send = first(root.findAccessibilityNodeInfosByText(d)); if (send != null) break; }
        }
        if (send == null) return;
        AccessibilityNodeInfo n = send;
        while (n != null && !n.isClickable()) n = n.getParent();
        if (n == null || !n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
        armedText = null;
        if (backTo != null) {
            final Class<?> to = backTo;
            backTo = null;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try { startActivity(new Intent(this, to).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)); } catch (Exception ignored) { Err.log(ignored); }
            }, 900);
            return;
        }
        if (backToWork && CallLogger.prefs(this).getBoolean(WorkModeActivity.ON, false)) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try { startActivity(new Intent(this, WorkModeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)); } catch (Exception ignored) { Err.log(ignored); }
            }, 700);
        }
    }

    private static AccessibilityNodeInfo first(List<AccessibilityNodeInfo> l) { return l == null || l.isEmpty() ? null : l.get(0); }

    @Override
    public void onInterrupt() { }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        CallLogger.prefs(this).edit().putBoolean("acc_up", true).putLong("acc_up_at", System.currentTimeMillis()).apply();
    }

    @Override
    public boolean onUnbind(Intent i) {
        CallLogger.prefs(this).edit().putBoolean("acc_up", false).apply();
        Watchdog.soon(this);
        return super.onUnbind(i);
    }
}
