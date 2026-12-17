package com.clientcaller.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Errors the app catches and carries on from ("swallowed" errors) used to leave no trace. Now each one is counted here,
 * per place in the code, so that a later crash report or a failed pre-pilot test shows what went wrong quietly before it.
 * Kept in memory only (this run of the app), cheap enough for a loop, and never throws.
 */
final class Err {
    private static final int MAX_PLACES = 150, MAX_DETAILED = 3000;
    private static final Map<String, int[]> counts = new HashMap<>();
    private static final Map<String, String> lastMsg = new HashMap<>();
    private static int total;

    private Err() { }

    /** A caught error that the code ignores: remember where and how often. */
    static void log(Throwable e) {
        if (e == null) return;
        try {
            String key;
            synchronized (Err.class) {
                total++;
                if (total > MAX_DETAILED) return;   // a place that fails in a loop: counted, no more work
            }
            key = e.getClass().getSimpleName() + " @ " + place(e);
            boolean first;
            synchronized (Err.class) {
                int[] n = counts.get(key);
                first = n == null;
                if (first) {
                    if (counts.size() >= MAX_PLACES) return;
                    counts.put(key, n = new int[1]);
                }
                n[0]++;
                String m = e.getMessage();
                if (m != null) lastMsg.put(key, m.length() > 160 ? m.substring(0, 160) : m);
            }
            if (first) try { android.util.Log.w("OnIT", "swallowed: " + key, e); } catch (Throwable ignored) { /* unit tests: no Android */ }
        } catch (Throwable ignored) { /* never from here */ }
    }

    /** The first frame inside the app ("Sync.pull:120"), else the first frame at all. */
    static String place(Throwable e) {
        StackTraceElement[] st = e.getStackTrace();
        if (st == null || st.length == 0) return "?";
        StackTraceElement at = st[0];
        for (int i = 0; i < Math.min(st.length, 12); i++)
            if (st[i].getClassName().startsWith("com.clientcaller.app.")) { at = st[i]; break; }
        String c = at.getClassName();
        return c.substring(c.lastIndexOf('.') + 1) + "." + at.getMethodName() + ":" + at.getLineNumber();
    }

    static synchronized int total() { return total; }

    private static synchronized List<Map.Entry<String, int[]>> top() {
        List<Map.Entry<String, int[]>> l = new ArrayList<>(counts.entrySet());
        Collections.sort(l, (a, b) -> b.getValue()[0] - a.getValue()[0]);
        return l;
    }

    /** For the crash report on this phone: the most frequent places, with the last message of each. */
    static String summary(int max) {
        List<Map.Entry<String, int[]>> l = top();
        if (l.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(max, l.size()); i++) {
            String k = l.get(i).getKey(), m;
            synchronized (Err.class) { m = lastMsg.get(k); }
            sb.append(i > 0 ? "\n" : "").append(l.get(i).getValue()[0]).append("x ").append(k);
            if (m != null) sb.append(" - ").append(m);
        }
        return sb.toString();
    }

    /** For a report that leaves the phone (a failed test): places and counts only - no messages, which may hold client data. */
    static String brief(int max) {
        List<Map.Entry<String, int[]>> l = top();
        if (l.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(max, l.size()); i++)
            sb.append(i > 0 ? ", " : "").append(l.get(i).getKey().replace(" @ ", "@")).append("x").append(l.get(i).getValue()[0]);
        return sb.toString();
    }

    static synchronized void reset() { counts.clear(); lastMsg.clear(); total = 0; }
}
