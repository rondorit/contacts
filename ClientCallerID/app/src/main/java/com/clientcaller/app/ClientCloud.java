package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.widget.Toast;

import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The client list in the team cloud (orgs/{org}/clients) \u2013 only the columns the super user picked, never ID numbers
 * by default. The phone's Excel / Access stays the master: only the owner's phone uploads, and only rows that changed.
 * Settings live in orgs/{org}.clients = {on, cols[], who: "all" | "admin"}.
 */
final class ClientCloud {
    private ClientCloud() { }

    private static final String[] SENSITIVE = {"\u05EA\"\u05D6", "\u05EA.\u05D6", "\u05EA\u05D6", "\u05EA\u05E2\u05D5\u05D3\u05EA \u05D6\u05D4\u05D5\u05EA", "\u05D6\u05D4\u05D5\u05EA", "\u05DE\u05E1\u05E4\u05E8 \u05D6\u05D4\u05D5\u05EA", "id", "passport", "\u05D3\u05E8\u05DB\u05D5\u05DF", "\u05D1\u05E0\u05E7", "\u05D7\u05E9\u05D1\u05D5\u05DF", "\u05D0\u05E9\u05E8\u05D0\u05D9", "\u05DB\u05E8\u05D8\u05D9\u05E1",
            "\u05E1\u05D9\u05E1\u05DE", "password", "\u05E9\u05DB\u05E8", "\u05DE\u05E9\u05DB\u05D5\u05E8\u05EA", "\u05D4\u05DB\u05E0\u05E1\u05D4", "\u05DC\u05D9\u05D3\u05D4", "\u05D2\u05D9\u05DC", "\u05E8\u05E4\u05D5\u05D0", "\u05D1\u05E8\u05D9\u05D0\u05D5\u05EA"};
    private static final String[] USEFUL = {"\u05DB\u05EA\u05D5\u05D1\u05EA", "address", "\u05E2\u05D9\u05E8", "\u05D9\u05E9\u05D5\u05D1", "\u05D9\u05D9\u05E9\u05D5\u05D1", "\u05E8\u05D7\u05D5\u05D1", "\u05DE\u05D9\u05E7\u05D5\u05DD", "\u05E7\u05D5\u05D0\u05D5\u05E8\u05D3\u05D9\u05E0", "wifi", "wi-fi", "\u05E8\u05E9\u05EA", "ssid", "\u05DE\u05D9\u05D9\u05DC", "mail", "\u05D0\u05D9\u05DE\u05D9\u05D9\u05DC",
            "\u05D0\u05D9\u05E9 \u05E7\u05E9\u05E8", "\u05D4\u05E2\u05E8\u05D5\u05EA", "notes", "\u05E9\u05DB\u05D5\u05E0\u05D4", "\u05D1\u05D9\u05EA", "\u05DE\u05D7\u05DC\u05E7\u05D4", "\u05E2\u05E0\u05E3", "\u05EA\u05E4\u05E7\u05D9\u05D3"};

    static boolean sensitive(String h) {
        String l = h.toLowerCase(Locale.ROOT).trim();
        for (String s : SENSITIVE) {
            if (s.equals("id") ? l.equals("id") || l.startsWith("id ") || l.endsWith(" id") : l.contains(s)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ settings (cached from the org document by Sync)

    static JSONObject cfg(Context c) {
        try {
            return new JSONObject(CallLogger.prefs(c).getString("org_clients", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static void cache(Context c, Object v) {
        JSONObject o = v instanceof Map ? (JSONObject) JSONObject.wrap(v) : null;
        String old = CallLogger.prefs(c).getString("org_clients", "{}");
        String now = o == null ? "{}" : o.toString();
        CallLogger.prefs(c).edit().putString("org_clients", now).apply();
        if (!now.equals(old)) { soon(c); team(c); }
    }

    // ------------------------------------------------------------------ team members: the list comes from the cloud

    private static com.google.firebase.firestore.ListenerRegistration teamReg;
    static final String KEY_TEAM = "clients_team";   // this phone's client list is the team list from the cloud

    /**
     * A team member (not the super user) gets the team's client list from the cloud into this phone's list
     * (only the columns the super user shared) - unless he imported a list of his own here.
     */
    static synchronized void team(final Context c0) {
        final Context c = c0.getApplicationContext();
        if (teamReg != null) { teamReg.remove(); teamReg = null; }
        if (!Sync.on() || Cloud.isOwner()) return;
        JSONObject cfg = cfg(c);
        if (!cfg.optBoolean("on") || (!Sync.admin() && !"all".equals(cfg.optString("who", "all")))) return;
        if (!CallLogger.prefs(c).getBoolean(KEY_TEAM, false) && !Data.get(c).rows.isEmpty()) return;   // his own list: keep it
        teamReg = Cloud.col("clients").addSnapshotListener((q, err) -> {
            if (q == null || (q.isEmpty() && q.getMetadata().isFromCache())) return;
            try { fill(c, q.getDocuments()); } catch (Exception ignored) { Err.log(ignored); }
        });
    }

    static synchronized void stopTeam() {
        if (teamReg != null) { teamReg.remove(); teamReg = null; }
    }

    @SuppressWarnings("unchecked")
    private static void fill(Context c, List<com.google.firebase.firestore.DocumentSnapshot> docs) throws Exception {
        final String H_NAME = "\u05E9\u05DD", H_PHONE = "\u05D8\u05DC\u05E4\u05D5\u05DF", H_ADDR = "\u05DB\u05EA\u05D5\u05D1\u05EA";
        List<String> heads = new ArrayList<>();
        heads.add(H_NAME);
        heads.add(H_PHONE);
        heads.add(H_ADDR);
        List<Map<String, String>> recs = new ArrayList<>();
        for (com.google.firebase.firestore.DocumentSnapshot d : docs) {
            Map<String, String> r = new HashMap<>();
            r.put(H_NAME, d.getString("n") == null ? "" : d.getString("n"));
            r.put(H_PHONE, d.getString("ph") == null ? "" : d.getString("ph"));
            r.put(H_ADDR, d.getString("ad") == null ? "" : d.getString("ad"));
            Object f = d.get("f");
            if (f instanceof List) for (Object o : (List<Object>) f) {
                if (!(o instanceof Map)) continue;
                Object h = ((Map<String, Object>) o).get("h"), v = ((Map<String, Object>) o).get("v");
                if (h == null || v == null) continue;
                String hs = String.valueOf(h).trim();
                if (hs.isEmpty() || sensitive(hs)) continue;
                if (r.containsKey(hs) && !r.get(hs).isEmpty()) continue;
                r.put(hs, String.valueOf(v));
                if (!heads.contains(hs)) heads.add(hs);
            }
            if (!r.get(H_NAME).trim().isEmpty()) recs.add(r);
        }
        List<List<String>> table = new ArrayList<>();
        table.add(new ArrayList<>(heads));
        for (Map<String, String> r : recs) {
            List<String> row = new ArrayList<>();
            for (String h : heads) row.add(r.get(h) == null ? "" : r.get(h));
            table.add(row);
        }
        ClientStore s = new ClientStore();
        s.load(table);
        s.saveFile(new File(c.getFilesDir(), Data.FILE));
        CallLogger.prefs(c).edit().putBoolean(KEY_TEAM, true).putInt("team_clients", recs.size()).apply();
        Data.set(c, s);
    }

    static boolean on(Context c) {
        return cfg(c).optBoolean("on");
    }

    private static final java.util.regex.Pattern MAC_RE = java.util.regex.Pattern.compile("^(?:[0-9A-Fa-f]{2}[:\\-. ]?){5}[0-9A-Fa-f]{2}$");

    /** The columns that hold MAC addresses: named MAC / \u05DE\u05E7, or at least a third of the filled cells look like a MAC. */
    static List<Integer> macColumns(List<String> headers, List<List<String>> rows) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < headers.size(); i++) {
            String h = headers.get(i) == null ? "" : headers.get(i).trim();
            if (h.matches("(?i).*\\bmac\\b.*") || h.equals("\u05DE\u05E7") || h.contains("\u05DE\u05E7 \u05D0\u05D3\u05E8\u05E1") || h.contains("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05E7")) { out.add(i); continue; }
            int filled = 0, macs = 0;
            for (int r = 0; r < rows.size() && r < 500; r++) {
                List<String> row = rows.get(r);
                String v = i < row.size() && row.get(i) != null ? row.get(i).trim() : "";
                if (v.isEmpty()) continue;
                filled++;
                for (String x : v.split("[\\s,;/]+")) if (MAC_RE.matcher(x).matches()) { macs++; break; }
            }
            if (filled >= 3 && macs * 3 >= filled) out.add(i);
        }
        return out;
    }

    private static List<String> cols(Context c) {
        List<String> l = new ArrayList<>();
        JSONArray a = cfg(c).optJSONArray("cols");
        if (a != null) for (int i = 0; i < a.length(); i++) l.add(a.optString(i));
        return l;
    }

    private static void saveCfg(final Activity a, boolean on, List<String> cols, String who, final Runnable then) {
        Map<String, Object> m = new HashMap<>();
        m.put("on", on);
        m.put("cols", cols);
        m.put("who", who);
        m.put("by", Cloud.email());
        m.put("updated", FieldValue.serverTimestamp());
        Cloud.db().collection("orgs").document(Cloud.org()).update("clients", m)
                .addOnSuccessListener(x -> {
                    try {
                        JSONObject o = new JSONObject().put("on", on).put("cols", new JSONArray(cols)).put("who", who);
                        CallLogger.prefs(a).edit().putString("org_clients", o.toString()).apply();
                    } catch (Exception ignored) { Err.log(ignored); }
                    if (then != null) then.run();
                })
                .addOnFailureListener(e -> Toast.makeText(a, T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show());
    }

    // ------------------------------------------------------------------ upload

    private static Handler bg;
    private static final Runnable[] job = new Runnable[1];

    /** Debounced: after an import, an edit, a settings change or app start. */
    static void soon(final Context c0) {
        final Context c = c0.getApplicationContext();
        synchronized (job) {   // own lock: callers may hold the Data lock
            if (bg == null) {
                HandlerThread t = new HandlerThread("client-cloud");
                t.start();
                bg = new Handler(t.getLooper());
            }
            if (job[0] != null) bg.removeCallbacks(job[0]);
            job[0] = () -> { try { run(c, null); } catch (Throwable ignored) { Err.log(ignored); } };
            bg.postDelayed(job[0], 6000);
        }
    }

    interface Done { void on(int changed, int removed, String err); }

    private static File hashFile(Context c) { return new File(c.getFilesDir(), "client_cloud.json"); }

    private static JSONObject hashes(Context c) {
        try {
            File f = hashFile(c);
            return f.exists() ? new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)) : new JSONObject();
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void saveHashes(Context c, JSONObject h) {
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(hashFile(c))) {
            o.write(h.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static String id(String name, String phone) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] b = md.digest((name.trim().toLowerCase(Locale.ROOT) + "|" + phone).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 10; i++) sb.append(String.format("%02x", b[i]));
            return "c" + sb;
        } catch (Exception e) {
            return "c" + Integer.toHexString((name + "|" + phone).hashCode());
        }
    }

    /** Uploads changed rows and removes rows that are gone; turned off = removes everything uploaded. */
    static synchronized void run(final Context c, final Done done) {
        if (!Sync.on() || !Cloud.isOwner()) { if (done != null) done.on(0, 0, T.t("\u05E8\u05E7 \u05DE\u05E0\u05D4\u05DC-\u05D4\u05E2\u05DC \u05DE\u05E2\u05DC\u05D4 \u05D0\u05EA \u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA")); return; }
        // The Windows app's client agent is the source: this phone does not upload (the two would overwrite each other).
        if ("pc".equals(cfg(c).optString("src"))) { if (done != null) done.on(0, 0, T.t("\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DE\u05D5\u05E2\u05DC\u05D9\u05EA \u05DE\u05D4\u05DE\u05D7\u05E9\u05D1 (\u05E1\u05D5\u05DB\u05DF \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05E9\u05DC On IT \u05DC-Windows)")); return; }
        final JSONObject old = hashes(c);
        final Map<String, Map<String, Object>> docs = new HashMap<>();
        final Map<String, String> now = new HashMap<>();
        if (on(c)) {
            ClientStore st = Data.get(c);
            List<String> want = cols(c);
            List<Integer> idx = new ArrayList<>();
            // a column of MAC addresses always goes up (the monitoring names devices by it), whatever its name - also after a rename
            List<Integer> macs = macColumns(st.headers, st.rows);
            for (int i = 0; i < st.headers.size(); i++) if (want.contains(st.headers.get(i)) || i == st.nameCol || macs.contains(i)) idx.add(i);
            boolean phones = false;
            for (int pc : st.phoneCols) if (idx.contains(pc)) phones = true;
            int addrCol = -1;
            for (int i : idx) {
                String h = st.headers.get(i).toLowerCase(Locale.ROOT);
                if (h.contains("\u05DB\u05EA\u05D5\u05D1\u05EA") || h.contains("address") || h.contains("\u05E8\u05D7\u05D5\u05D1")) { addrCol = i; break; }
            }
            if (addrCol < 0) for (int i : idx) {
                String h = st.headers.get(i);
                if (h.contains("\u05D9\u05E9\u05D5\u05D1") || h.contains("\u05D9\u05D9\u05E9\u05D5\u05D1") || h.contains("\u05E2\u05D9\u05E8")) { addrCol = i; break; }
            }
            Set<String> used = new HashSet<>();
            for (int r = 0; r < st.ownRows(); r++) {   // the phone's contacts stay on the phone
                String name = st.name(r);
                if (name == null || name.trim().isEmpty()) continue;
                String ph = phones ? ClientStore.key(st.firstPhone(r) == null ? "" : st.firstPhone(r)) : "";
                String id = id(name, ph);
                for (int n = 2; used.contains(id); n++) id = id(name, ph + "#" + n);
                used.add(id);
                List<String> row = st.rows.get(r);
                List<Map<String, Object>> f = new ArrayList<>();
                StringBuilder k = new StringBuilder(name.toLowerCase(Locale.ROOT));
                for (int i : idx) {
                    String v = i < row.size() ? row.get(i) : "";
                    if (v == null || v.trim().isEmpty() || i == st.nameCol) continue;
                    Map<String, Object> cell = new HashMap<>();
                    cell.put("h", st.headers.get(i));
                    cell.put("v", v.trim());
                    f.add(cell);
                    k.append(' ').append(v.trim().toLowerCase(Locale.ROOT));
                    if (st.phoneCols.contains(i)) for (String p : ClientStore.phoneParts(v)) k.append(' ').append(p.replaceAll("\\D", ""));
                }
                Map<String, Object> d = new HashMap<>();
                d.put("n", name.trim());
                d.put("ph", phones && st.firstPhone(r) != null ? st.firstPhone(r) : "");
                d.put("ad", addrCol >= 0 && addrCol < row.size() && row.get(addrCol) != null ? row.get(addrCol).trim() : "");
                d.put("f", f);
                d.put("k", k.toString());
                String h = Integer.toHexString(new JSONObject(d).toString().hashCode());
                now.put(id, h);
                if (!h.equals(old.optString(id))) docs.put(id, d);
            }
        }
        final List<String> gone = new ArrayList<>();
        for (Iterator<String> it = old.keys(); it.hasNext(); ) { String id = it.next(); if (!now.containsKey(id)) gone.add(id); }
        if (docs.isEmpty() && gone.isEmpty()) { if (done != null) done.on(0, 0, null); return; }
        // batches of 400 operations
        final List<WriteBatch> batches = new ArrayList<>();
        WriteBatch b = null;
        int n = 0;
        for (Map.Entry<String, Map<String, Object>> e : docs.entrySet()) {
            if (b == null || n == 400) { b = Cloud.db().batch(); batches.add(b); n = 0; }
            e.getValue().put("upd", FieldValue.serverTimestamp());
            b.set(Cloud.col("clients").document(e.getKey()), e.getValue());
            n++;
        }
        for (String id : gone) {
            if (b == null || n == 400) { b = Cloud.db().batch(); batches.add(b); n = 0; }
            b.delete(Cloud.col("clients").document(id));
            n++;
        }
        final int[] left = {batches.size()};
        final boolean[] failed = {false};
        for (WriteBatch wb : batches) {
            wb.commit().addOnCompleteListener(t -> {
                synchronized (left) {
                    if (!t.isSuccessful()) failed[0] = true;
                    if (--left[0] > 0) return;
                }
                if (!failed[0]) {
                    saveHashes(c, new JSONObject(now));
                    CallLogger.prefs(c).edit().putLong("cc_last", System.currentTimeMillis()).putInt("cc_count", now.size()).apply();
                }
                if (done != null) done.on(docs.size(), gone.size(), failed[0] ? T.t("\u05D7\u05DC\u05E7 \u05DE\u05D4\u05D4\u05E2\u05DC\u05D0\u05D4 \u05E0\u05DB\u05E9\u05DC \u2013 \u05E0\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1") : null);
            });
        }
    }

    // ------------------------------------------------------------------ settings screen (super user)

    static void manage(final Activity a) {
        if (!Sync.on()) { Toast.makeText(a, T.t("\u05E6\u05E8\u05D9\u05DA \u05DC\u05D4\u05EA\u05D7\u05D1\u05E8 \u05DC\u05E2\u05E0\u05DF \u05D4\u05E6\u05D5\u05D5\u05EA"), Toast.LENGTH_LONG).show(); return; }
        if (!Cloud.isOwner()) { Toast.makeText(a, T.t("\u05E8\u05E7 \u05DE\u05E0\u05D4\u05DC-\u05D4\u05E2\u05DC \u05E7\u05D5\u05D1\u05E2 \u05DE\u05D4 \u05E2\u05D5\u05DC\u05D4 \u05DC\u05E2\u05E0\u05DF"), Toast.LENGTH_LONG).show(); return; }
        final JSONObject cf = cfg(a);
        final boolean on = cf.optBoolean("on");
        final String who = cf.optString("who", "all");
        final List<String> cols = cols(a);
        long last = CallLogger.prefs(a).getLong("cc_last", 0);
        String status = on ? "\u2705 " + T.t("\u05E4\u05E2\u05D9\u05DC") + " \u00B7 " + CallLogger.prefs(a).getInt("cc_count", 0) + T.t(" \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA") + " \u00B7 " + cols.size() + T.t(" \u05E2\u05DE\u05D5\u05D3\u05D5\u05EA")
                + (last > 0 ? " \u00B7 " + android.text.format.DateFormat.format("dd/MM HH:mm", last) : "") : "\u23F8 " + T.t("\u05DB\u05D1\u05D5\u05D9 \u2013 \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E8\u05E7 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF");
        String[] opts = {
                on ? "\u23F8 " + T.t("\u05DB\u05D1\u05D4 \u05D5\u05D4\u05E1\u05E8 \u05D0\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DE\u05D4\u05E2\u05E0\u05DF") : "\u25B6\uFE0F " + T.t("\u05D4\u05E4\u05E2\u05DC"),
                "\uD83E\uDDF1 " + T.t("\u05D1\u05D7\u05D9\u05E8\u05EA \u05E2\u05DE\u05D5\u05D3\u05D5\u05EA") + " (" + cols.size() + ")",
                "\uD83D\uDC41\uFE0F " + T.t("\u05DE\u05D9 \u05E8\u05D5\u05D0\u05D4: ") + ("admin".equals(who) ? T.t("\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD \u05D1\u05DC\u05D1\u05D3") : T.t("\u05DB\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA")),
                "\uD83D\uDD04 " + T.t("\u05E1\u05E0\u05DB\u05E8\u05DF \u05E2\u05DB\u05E9\u05D9\u05D5")};
        new AlertDialog.Builder(a).setTitle("\uD83D\uDC65 " + T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF")).setMessage(status + "\n\n" + T.t("\u05D4\u05D0\u05E7\u05E1\u05DC / Access \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05E0\u05E9\u05D0\u05E8 \u05D4\u05DE\u05E7\u05D5\u05E8. \u05E2\u05D5\u05DC\u05D5\u05EA \u05E8\u05E7 \u05D4\u05E2\u05DE\u05D5\u05D3\u05D5\u05EA \u05E9\u05D1\u05D7\u05E8\u05EA; \u05E9\u05D9\u05E0\u05D5\u05D9 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05DE\u05EA\u05E2\u05D3\u05DB\u05DF \u05D1\u05E2\u05E0\u05DF \u05DC\u05D1\u05D3."))
                .setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
                .setNeutralButton(T.t("\u05D0\u05E4\u05E9\u05E8\u05D5\u05D9\u05D5\u05EA"), (d, w) -> new AlertDialog.Builder(a).setTitle("\uD83D\uDC65 " + T.t("\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF")).setItems(opts, (d2, w2) -> {
                    if (w2 == 0) {
                        if (on) Auth.confirm(a, T.t("\u05DC\u05DB\u05D1\u05D5\u05EA \u05D5\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05DE\u05D4\u05E2\u05E0\u05DF? (\u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0 \u05E0\u05DE\u05D7\u05E7 \u05DB\u05DC\u05D5\u05DD)"), () -> saveCfg(a, false, cols, who, () -> now(a)));
                        else if (cols.isEmpty()) chooseCols(a, true);
                        else saveCfg(a, true, cols, who, () -> now(a));
                    } else if (w2 == 1) chooseCols(a, !on);
                    else if (w2 == 2) saveCfg(a, on, cols, "admin".equals(who) ? "all" : "admin", () -> manage(a));
                    else now(a);
                }).show())
                .show();
    }

    private static void now(final Activity a) {
        Toast.makeText(a, T.t("\u05DE\u05E1\u05E0\u05DB\u05E8\u05DF\u2026"), Toast.LENGTH_SHORT).show();
        new Thread(() -> run(a.getApplicationContext(), (ch, rm, err) -> a.runOnUiThread(() -> {
            Toast.makeText(a, err != null ? err : T.t("\u05E2\u05D5\u05D3\u05DB\u05E0\u05D5 ") + ch + T.t(", \u05D4\u05D5\u05E1\u05E8\u05D5 ") + rm, Toast.LENGTH_LONG).show();
            manage(a);
        }))).start();
    }

    private static void chooseCols(final Activity a, final boolean thenOn) {
        final ClientStore st = Data.get(a);
        if (st.headers.isEmpty()) { Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05E8\u05E9\u05D9\u05DE\u05EA \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"), Toast.LENGTH_LONG).show(); return; }
        final List<String> cur = cols(a);
        final int n = st.headers.size();
        final String[] labels = new String[n];
        final boolean[] chk = new boolean[n];
        for (int i = 0; i < n; i++) {
            String h = st.headers.get(i);
            boolean sens = sensitive(h);
            labels[i] = (sens ? "\uD83D\uDD12 " : i == st.nameCol ? "\uD83D\uDC64 " : st.phoneCols.contains(i) ? "\uD83D\uDCDE " : "") + h + (sens ? T.t("  (\u05E8\u05D2\u05D9\u05E9)") : i == st.nameCol ? T.t("  (\u05E9\u05DD \u2013 \u05EA\u05DE\u05D9\u05D3)") : "");
            if (cur.isEmpty()) {
                String l = h.toLowerCase(Locale.ROOT);
                boolean useful = i == st.nameCol || st.phoneCols.contains(i);
                for (String u : USEFUL) if (l.contains(u)) useful = true;
                chk[i] = useful && !sens;
            } else chk[i] = cur.contains(h) || i == st.nameCol;
        }
        new AlertDialog.Builder(a).setTitle("\uD83E\uDDF1 " + T.t("\u05D0\u05D9\u05DC\u05D5 \u05E2\u05DE\u05D5\u05D3\u05D5\u05EA \u05D9\u05E2\u05DC\u05D5 \u05DC\u05E2\u05E0\u05DF?"))
                .setMultiChoiceItems(labels, chk, (d, w, v) -> {
                    if (w == st.nameCol) { ((AlertDialog) d).getListView().setItemChecked(w, true); chk[w] = true; return; }
                    chk[w] = v;
                    if (v && sensitive(st.headers.get(w)))
                        Toast.makeText(a, "\uD83D\uDD12 " + st.headers.get(w) + T.t(" \u2013 \u05DE\u05D9\u05D3\u05E2 \u05E8\u05D2\u05D9\u05E9. \u05DE\u05D5\u05DE\u05DC\u05E5 \u05DC\u05D0 \u05DC\u05D4\u05E2\u05DC\u05D5\u05EA \u05DC\u05E2\u05E0\u05DF."), Toast.LENGTH_LONG).show();
                })
                .setPositiveButton(thenOn ? T.t("\u05E9\u05DE\u05D5\u05E8 \u05D5\u05D4\u05E4\u05E2\u05DC") : T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    final List<String> sel = new ArrayList<>();
                    boolean anySens = false;
                    for (int i = 0; i < n; i++) if (chk[i] || i == st.nameCol) { sel.add(st.headers.get(i)); if (sensitive(st.headers.get(i))) anySens = true; }
                    final String who = cfg(a).optString("who", "all");
                    final boolean on = thenOn || on(a);
                    Runnable save = () -> saveCfg(a, on, sel, who, () -> now(a));
                    if (anySens) new AlertDialog.Builder(a).setTitle("\uD83D\uDD12 " + T.t("\u05DE\u05D9\u05D3\u05E2 \u05E8\u05D2\u05D9\u05E9"))
                            .setMessage(T.t("\u05D1\u05D7\u05E8\u05EA \u05E2\u05DE\u05D5\u05D3\u05D5\u05EA \u05E9\u05DE\u05E1\u05D5\u05DE\u05E0\u05D5\u05EA \u05DB\u05E8\u05D2\u05D9\u05E9\u05D5\u05EA (\u05DB\u05DE\u05D5 \u05EA\"\u05D6). \u05D4\u05DF \u05D9\u05D4\u05D9\u05D5 \u05D2\u05DC\u05D5\u05D9\u05D5\u05EA \u05DC\u05E6\u05D5\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF. \u05DC\u05D4\u05DE\u05E9\u05D9\u05DA?"))
                            .setPositiveButton(T.t("\u05DB\u05DF, \u05DC\u05D4\u05E2\u05DC\u05D5\u05EA"), (x, y) -> save.run()).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
                    else save.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }
}
