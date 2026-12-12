package com.clientcaller.app;

import org.json.JSONObject;

import java.util.List;

/**
 * The texts and decisions of "ask the client for the missing details" (no Android here, so they are unit-tested):
 * the message itself, why the bot did not send it, whether to wait for the ticket to reach the cloud, and the
 * request kept for the ticket screen when the bot could not send it (so it is offered there, not only in a notification).
 */
final class AskClientText {
    private AskClientText() { }

    /** The message to the client: the intro (or the default one) and a line per missing detail. */
    static String request(String intro, long id, List<String> missing) {
        StringBuilder b = intro != null && !intro.trim().isEmpty() ? new StringBuilder(intro.trim())
                : new StringBuilder(T.t("\u05E9\u05DC\u05D5\u05DD! \u05E4\u05EA\u05D7\u05E0\u05D5 \u05E2\u05D1\u05D5\u05E8\u05DA \u05E7\u05E8\u05D9\u05D0\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA #") + id + ".\n" + T.t("\u05DB\u05D3\u05D9 \u05E9\u05E0\u05D5\u05DB\u05DC \u05DC\u05D8\u05E4\u05DC, \u05E0\u05E9\u05DE\u05D7 \u05E9\u05EA\u05E9\u05DC\u05D7\u05D5 \u05DB\u05D0\u05DF:"));
        if (missing != null) for (String m : missing) if (m != null && !m.trim().isEmpty()) b.append("\n\u2022 ").append(m.trim());
        return b.toString();
    }

    /**
     * Waiting for the ticket's cloud document makes sense only when it can come: the ticket is already in the cloud,
     * or I am a manager (a manager's new ticket is shared). A technician's own ticket never reaches the cloud,
     * so the request goes straight to my own WhatsApp instead of a silent minute of waiting.
     */
    static boolean waitForCloud(boolean cloudOn, boolean hasDoc, boolean admin) {
        return cloudOn && (hasDoc || admin);
    }

    /** Why the request did not go through the bot, from the server's status (or the app's own reason). */
    static String reason(String status) {
        String st = status == null ? "" : status;
        switch (st) {
            case "sent": return "";
            case "nobot": return T.t("\u05D0\u05D9\u05DF \u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E4\u05E2\u05D9\u05DC \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF");
            case "nophone": return T.t("\u05D4\u05DE\u05E1\u05E4\u05E8 \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D0\u05D9\u05E0\u05D5 \u05E0\u05D9\u05D9\u05D3");
            case "window": return T.t("\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05D0 \u05DB\u05EA\u05D1 \u05DC\u05D1\u05D5\u05D8 \u05D1-24 \u05D4\u05E9\u05E2\u05D5\u05EA \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D5\u05EA, \u05D5\u05EA\u05D1\u05E0\u05D9\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 onit_update \u05DC\u05D0 \u05DE\u05D0\u05D5\u05E9\u05E8\u05EA \u05D1-Meta (\u05DE\u05E1\u05DA \u05D4\u05D1\u05D5\u05D8 \u2190 \u05EA\u05D1\u05E0\u05D9\u05D5\u05EA)");
            case "empty": return T.t("\u05D4\u05D1\u05E7\u05E9\u05D4 \u05E8\u05D9\u05E7\u05D4");
            case "nocloud": return T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05D0 \u05D1\u05E2\u05E0\u05DF \u05E9\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA (\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E9\u05DC \u05D8\u05DB\u05E0\u05D0\u05D9 \u05E9\u05DC\u05D0 \u05D4\u05D2\u05D9\u05E2\u05D4 \u05DE\u05D4\u05E2\u05E0\u05DF)");
            case "offline": return T.t("\u05D4\u05E2\u05E0\u05DF \u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4");
            case "": return T.t("\u05D4\u05E9\u05E8\u05EA \u05DC\u05D0 \u05E2\u05E0\u05D4 \u05D1\u05D6\u05DE\u05DF");
            default: return st;
        }
    }

    /** A request the bot could not send, kept for the ticket screen: phone, text and the reason. */
    static String pending(String phone, String text, String why) {
        try {
            return new JSONObject().put("phone", phone == null ? "" : phone).put("text", text == null ? "" : text)
                    .put("why", why == null ? "" : why).put("at", System.currentTimeMillis()).toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** {phone, text, why} of a kept request, or null when there is none (or it cannot be sent: no phone or no text). */
    static String[] readPending(String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(json);
            String phone = o.optString("phone"), text = o.optString("text");
            if (phone.trim().isEmpty() || text.trim().isEmpty()) return null;
            return new String[]{phone, text, o.optString("why")};
        } catch (Exception e) {
            return null;
        }
    }
}
