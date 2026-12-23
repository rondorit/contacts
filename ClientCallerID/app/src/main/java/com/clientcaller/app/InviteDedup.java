package com.clientcaller.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * One invitation = one meeting. The same invitation reaches the phone's calendar more than once (the same mailbox as a
 * Google account and as an Outlook account, a calendar that was synced again and gave the event a new id), so an
 * invitation is recognised by what it is - title and times - and not only by the calendar's key. No Android here.
 */
final class InviteDedup {
    private InviteDedup() { }

    static String sig(String title, long start, long end) {
        String t = (title == null ? "" : title).replaceFirst("^\u274C ", "").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
        return t + "|" + start + "|" + end;
    }

    private static boolean invitation(JSONObject m) {
        return m != null && !m.optBoolean("deleted") && !m.optString("from").isEmpty() && !m.optString("id").isEmpty();
    }

    /** The meeting that was already opened for this invitation (from another calendar / an earlier copy of the event), or null. */
    static String find(JSONArray meetings, String title, long start, long end) {
        String s = sig(title, start, end);
        for (int i = 0; meetings != null && i < meetings.length(); i++) {
            JSONObject m = meetings.optJSONObject(i);
            if (invitation(m) && s.equals(sig(m.optString("title"), m.optLong("start"), m.optLong("end")))) return m.optString("id");
        }
        return null;
    }

    private static boolean recorded(JSONObject m) {
        JSONArray r = m.optJSONArray("rec");
        return (r != null && r.length() > 0) || !m.optString("transcript").isEmpty();
    }

    /** The notes without their first line ("invitation from Gmail - x@y": differs between the copies). */
    private static String body(JSONObject m) {
        String n = m.optString("notes");
        int i = n.indexOf('\n');
        return i < 0 ? "" : n.substring(i + 1).trim();
    }

    private static long score(JSONObject m) {
        return (recorded(m) ? 1_000_000L : 0) + (m.optString("client").isEmpty() ? 0 : 100_000L) + m.optString("notes").length();
    }

    /**
     * Copies of one invitation that can go: {copy's id -> the id of the meeting that stays}. The richest copy stays (a
     * recording, a client, the longest notes; then the oldest). A copy goes only when nothing would be lost with it:
     * no recording, and its notes are the same as the kept one's or were never edited. A meeting the user made himself
     * from another calendar's event ("extCopy") is never removed.
     */
    static Map<String, String> extras(JSONArray meetings) {
        Map<String, JSONObject> keep = new HashMap<>();
        for (int i = 0; meetings != null && i < meetings.length(); i++) {
            JSONObject m = meetings.optJSONObject(i);
            if (!invitation(m)) continue;
            String s = sig(m.optString("title"), m.optLong("start"), m.optLong("end"));
            JSONObject k = keep.get(s);
            if (k == null || score(m) > score(k) || (score(m) == score(k) && m.optLong("created") < k.optLong("created"))) keep.put(s, m);
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; meetings != null && i < meetings.length(); i++) {
            JSONObject m = meetings.optJSONObject(i);
            if (!invitation(m) || m.optBoolean("extCopy") || recorded(m)) continue;
            JSONObject k = keep.get(sig(m.optString("title"), m.optLong("start"), m.optLong("end")));
            if (k == null || k == m || k.optString("id").equals(m.optString("id"))) continue;
            boolean untouched = Math.abs(m.optLong("updated") - m.optLong("created")) < 3000;
            if (body(m).equals(body(k)) || untouched) out.put(m.optString("id"), k.optString("id"));
        }
        return out;
    }
}
