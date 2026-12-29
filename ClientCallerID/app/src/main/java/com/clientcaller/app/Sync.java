package com.clientcaller.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.SetOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Two-way sync of service tickets, their notes and tasks with Firestore.
 * The manager's phone shares everything; a technician's phone shares only what is assigned to him.
 * Client lists are never uploaded \u2013 only the name, phone and address that a ticket needs.
 */
final class Sync {
    static Context app;
    private static boolean applying;
    private static final List<ListenerRegistration> regs = new ArrayList<>();

    private Sync() { }

    private static SharedPreferences p() {
        return CallLogger.prefs(app);
    }

    /** The app context, also when no screen started the sync yet (the field screen, a notification, the voice reply\u2026). */
    static void ensure(Context c) { if (app == null && c != null) app = c.getApplicationContext(); }

    static boolean on() {
        if (app == null) {
            try { app = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null); } catch (Throwable ignored) { Err.log(ignored); }
        }
        if (app == null) return false;
        try {
            return Cloud.user() != null && !p().getString("cloud_role", "").isEmpty() && !p().getString("cloud_org", "").isEmpty()
                    && p().getBoolean("cloud_sync", true);
        } catch (Throwable e) {
            return false;
        }
    }

    /** Why the cloud is off, in words (for the health check); "" when on. */
    static String whyOff() {
        if (on()) return "";
        if (app == null) return "\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D0\u05D5\u05EA\u05D7\u05DC\u05D4";
        if (Cloud.user() == null) return "\u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05D7\u05E9\u05D1\u05D5\u05DF Google \u05D1\u05E2\u05E0\u05DF (\u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF \u2190 \u05DB\u05E0\u05D9\u05E1\u05D4)";
        if (p().getString("cloud_org", "").isEmpty()) return "\u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05D7\u05E9\u05D1\u05D5\u05DF, \u05D0\u05D1\u05DC \u05DC\u05D0 \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF (\u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF \u2190 \u05D1\u05D7\u05E8 / \u05D4\u05E6\u05D8\u05E8\u05E3 \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF)";
        if (p().getString("cloud_role", "").isEmpty()) return "\u05D0\u05D9\u05DF \u05EA\u05E4\u05E7\u05D9\u05D3 \u05D1\u05D0\u05E8\u05D2\u05D5\u05DF (\u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF)";
        if (!p().getBoolean("cloud_sync", true)) return "\u05D4\u05E1\u05E0\u05DB\u05E8\u05D5\u05DF \u05DC\u05E2\u05E0\u05DF \u05DB\u05D1\u05D5\u05D9 (\u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF \u2190 \u05D4\u05E4\u05E2\u05DC \u05E1\u05E0\u05DB\u05E8\u05D5\u05DF)";
        return "\u05DC\u05D0 \u05D9\u05D3\u05D5\u05E2";
    }

    static boolean admin() {
        return Cloud.ROLE_ADMIN.equals(p().getString("cloud_role", ""));
    }

    private static String uid() {
        FirebaseUser u = Cloud.user();
        return u == null ? "" : u.getUid();
    }

    static String myName() {
        FirebaseUser u = Cloud.user();
        return u == null ? "" : (u.getDisplayName() == null ? Cloud.email() : u.getDisplayName());
    }

    // ------------------------------------------------------------------ id mapping (local id <-> cloud doc id)

    private static String docOf(String kind, long localId) {
        return p().getString("l2c_" + kind + localId, null);
    }

    static String cloudDoc(String kind, long localId) {
        String d = docOf(kind, localId);
        return d == null ? "" : d;
    }

    static long localTicket(String doc) {
        return localOf("t", doc);
    }

    private static long localOf(String kind, String doc) {
        return p().getLong("c2l_" + kind + doc, 0);
    }

    /** Screen to open for a push about cloud doc {@code doc} ("ticket" or "task"). */
    static Intent openIntent(Context c, String kind, String doc) {
        if ("attend".equals(kind)) return new Intent(c, AttendActivity.class).putExtra("issues", true);
        if ("monitor".equals(kind)) return new Intent(c, MonitorActivity.class);
        if ("support".equals(kind))   // the operator entered / finished: the owner sees who is inside and can close the access
            return new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_SUPPORT, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if ("task".equals(kind)) {
            long id = localOf("k", doc);
            Intent i = new Intent(c, TasksActivity.class);
            if (id > 0) i.putExtra(Tasks.EXTRA_ID, id);
            return i;
        }
        long id = localOf("t", doc);
        if (id > 0) return new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, id);
        return new Intent(c, TicketsActivity.class);
    }

    private static void map(String kind, long localId, String doc) {
        p().edit().putString("l2c_" + kind + localId, doc).putLong("c2l_" + kind + doc, localId).apply();
    }

    // ------------------------------------------------------------------ cloud users (for assignment)

    static void cacheUsers(List<String[]> users) {
        JSONArray a = new JSONArray();
        try {
            for (String[] u : users) a.put(new JSONObject().put("uid", u[0]).put("name", u[1]).put("email", u[2]));
        } catch (Exception ignored) { Err.log(ignored); }
        p().edit().putString("cloud_users", a.toString()).apply();
    }

    /** [uid, name, email] of every cloud team member. */
    static List<String[]> users(Context c) {
        List<String[]> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(CallLogger.prefs(c).getString("cloud_users", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new String[]{o.optString("uid"), o.optString("name"), o.optString("email")});
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    private static String uidOfName(String name) {
        if (name == null || name.isEmpty()) return "";
        for (String[] u : users(app)) if (u[1].equalsIgnoreCase(name) || u[2].equalsIgnoreCase(name)) return u[0];
        return "";
    }

    // ------------------------------------------------------------------ push (local -> cloud)

    static void ticketChanged(TicketDb.Ticket t) {
        if (applying || !on()) return;
        String doc = docOf("t", t.id);
        if (doc == null) {
            if (!admin()) return; // a technician shares only tickets that came from the cloud
            doc = "a" + t.id;
            map("t", t.id, doc);
        }
        Map<String, Object> m = new HashMap<>();
        m.put("title", t.title);
        m.put("description", t.description);
        m.put("status", t.status);
        m.put("priority", t.priority);
        m.put("category", t.category);
        m.put("clientName", t.clientName);
        m.put("clientPhone", t.clientPhone);
        m.put("clientAddress", address(t));
        m.put("placeNote", Place.get(app, t.clientName).note);
        m.put("clientLang", T.page(app, t.clientName, t.clientPhone));
        m.put("equipment", t.equipment);
        m.put("mac", t.mac);
        m.put("provider", t.provider);
        m.put("outStatus", t.outStatus);
        m.put("extra", t.extra == null ? "" : t.extra);
        m.put("followupAt", t.followupAt);
        m.put("created", t.created);
        m.put("updated", System.currentTimeMillis());
        m.put("updatedBy", uid());
        m.put("assigneeName", t.assignee);
        String au = uidOfName(t.assignee);
        if (admin()) m.put("assigneeUid", au.isEmpty() ? "" : au);
        Cloud.col("tickets").document(doc).set(m, SetOptions.merge());
    }

    static String address(TicketDb.Ticket t) {
        try {
            ClientStore s = Data.get(app);
            int row = t.clientPhone.isEmpty() ? -1 : s.find(t.clientPhone);
            if (row < 0) for (int r = 0; r < s.rows.size(); r++) if (s.name(r).equalsIgnoreCase(t.clientName)) { row = r; break; }
            if (row >= 0) return Nav.address(app, s, row);
            Place.P pin = Place.get(app, t.clientName);
            return pin.has() ? pin.coords() : "";
        } catch (Exception e) {
            return "";
        }
    }

    static void noteAdded(long ticketId, String text, long time) {
        if (applying || !on()) return;
        String doc = docOf("t", ticketId);
        if (doc == null) return;
        Map<String, Object> n = new HashMap<>();
        n.put("text", text);
        n.put("time", time);
        n.put("by", uid());
        n.put("byName", myName());
        Cloud.col("tickets").document(doc).collection("notes").add(n);
        Map<String, Object> bump = new HashMap<>();
        bump.put("updated", System.currentTimeMillis());
        bump.put("updatedBy", uid());
        bump.put("lastNote", text.length() > 120 ? text.substring(0, 120) : text);
        Cloud.col("tickets").document(doc).set(bump, SetOptions.merge());
    }

    /** A photo was added to a ticket on this phone: share a small copy with the team (as a note). */
    static void photoAdded(final long ticketId, final java.io.File f) {
        if (applying || !on()) return;
        final String doc = docOf("t", ticketId);
        if (doc == null) return;
        new Thread(() -> {
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = 1;
                android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
                if (b == null) return;
                float sc = Math.min(1f, 1024f / Math.max(b.getWidth(), b.getHeight()));
                if (sc < 1f) {
                    android.graphics.Bitmap r = android.graphics.Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * sc), Math.round(b.getHeight() * sc), true);
                    if (r != b) b.recycle();
                    b = r;
                }
                byte[] out = null;
                for (int qual = 65; qual >= 30; qual -= 15) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    b.compress(android.graphics.Bitmap.CompressFormat.JPEG, qual, bo);
                    out = bo.toByteArray();
                    if (out.length < 450 * 1024) break;
                }
                b.recycle();
                Map<String, Object> n = new HashMap<>();
                n.put("text", T.t("\uD83D\uDCF7 \u05EA\u05DE\u05D5\u05E0\u05D4"));
                n.put("img", android.util.Base64.encodeToString(out, android.util.Base64.NO_WRAP));
                n.put("time", System.currentTimeMillis());
                n.put("by", uid());
                n.put("byName", myName());
                Cloud.col("tickets").document(doc).collection("notes").add(n);
                Map<String, Object> bump = new HashMap<>();
                bump.put("updated", System.currentTimeMillis());
                bump.put("updatedBy", uid());
                bump.put("lastNote", T.t("\uD83D\uDCF7 \u05EA\u05DE\u05D5\u05E0\u05D4"));
                Cloud.col("tickets").document(doc).set(bump, SetOptions.merge());
            } catch (Throwable ignored) { Err.log(ignored); }
        }).start();
    }

    /** "Restore from the cloud" on a new phone: pull everything again (already-known items are not duplicated). */
    static void restoreAll(Context c) {
        SharedPreferences.Editor e = p().edit();
        for (String k : p().getAll().keySet()) if (k.startsWith("tseen_") || k.startsWith("kseen_")) e.remove(k);
        e.apply();
        start(c);
    }

    /** Link for the client to follow this ticket (status page + QR). Needs the ticket in the cloud. */
    static String portalLink(long ticketId) {
        if (!on()) return null;
        String doc = docOf("t", ticketId);
        if (doc == null) return null;
        String k = p().getString("portal_" + doc, null);
        if (k == null) {
            k = token();
            p().edit().putString("portal_" + doc, k).apply();
            Map<String, Object> m = new HashMap<>();
            m.put("portalToken", k);
            m.put("updatedBy", uid());
            Cloud.col("tickets").document(doc).set(m, SetOptions.merge());
        }
        return PORTAL + "?k=" + k;
    }

    static final String PORTAL = "https://rondorit.github.io/contacts/p.html";

    /** QR sticker for a client: scanning it opens a page where the client reports a problem. */
    static String clientLink(String name, String phone) {
        if (!on()) return null;
        String key = "cpub_" + ClientStore.key(phone) + "_" + name;
        String k = p().getString(key, null);
        if (k == null) {
            k = token();
            p().edit().putString(key, k).apply();
            Map<String, Object> m = new HashMap<>();
            m.put("type", "client");
            m.put("lang", T.page(app, name, phone));
            m.put("org", Cloud.org());
            m.put("by", uid());
            m.put("client", name);
            m.put("phone", phone == null ? "" : phone);
            m.put("orgName", p().getString("cloud_org_name", ""));
            m.put("created", System.currentTimeMillis());
            Cloud.db().collection("public").document(k).set(m);
        } else {
            // keep the page's language in step with the client's
            Map<String, Object> lm = new HashMap<>();
            lm.put("lang", T.page(app, name, phone));
            Cloud.db().collection("public").document(k).set(lm, SetOptions.merge());
        }
        return PORTAL + "?k=" + k;
    }

    /** Location request for a task: the location goes into the task (and the client's place, when known). */
    static String taskLocationLink(long taskId, String client, String phone) {
        if (!on() || taskId <= 0) return null;
        String key = "lpub_k_" + taskId;
        String k = p().getString(key, null);
        if (k == null) {
            k = token();
            p().edit().putString(key, k).apply();
            Map<String, Object> m = new HashMap<>();
            m.put("type", "locreq");
            m.put("lang", T.page(app, client, phone));
            m.put("org", Cloud.org());
            m.put("by", uid());
            m.put("client", client == null ? "" : client.trim());
            m.put("task", taskId);
            m.put("orgName", p().getString("cloud_org_name", ""));
            m.put("lat", 0d);
            m.put("lng", 0d);
            m.put("acc", 0d);
            m.put("note", "");
            m.put("at", 0L);
            m.put("created", System.currentTimeMillis());
            Cloud.db().collection("public").document(k).set(m);
        }
        return "https://rondorit.github.io/contacts/p.html?k=" + k;
    }

    /** Link the client opens to scan the equipment's MAC / serial (public/{token}, type "scanreq"); one per ticket / client. */
    static String scanRequestLink(long ticketId, String client, String phone, String what, String equip) {
        if (!on()) return null;
        String c = client == null ? "" : client.trim();
        String key = ticketId > 0 ? "spub_t" + ticketId : "spub_c" + c.toLowerCase(java.util.Locale.ROOT);
        String k = p().getString(key, null);
        Map<String, Object> m = new HashMap<>();
        m.put("what", what);
        m.put("equip", equip == null ? "" : equip);
        m.put("lang", T.page(app, c, phone));
        if (k == null) {
            k = token();
            p().edit().putString(key, k).apply();
            m.put("type", "scanreq");
            m.put("org", Cloud.org());
            m.put("by", uid());
            m.put("client", c);
            m.put("ticket", ticketId);
            m.put("orgName", p().getString("cloud_org_name", ""));
            m.put("mac", "");
            m.put("serial", "");
            m.put("note", "");
            m.put("img", "");
            m.put("at", 0L);
            m.put("created", System.currentTimeMillis());
            Cloud.db().collection("public").document(k).set(m);
        } else {
            m.put("by", uid());
            Cloud.db().collection("public").document(k).set(m, SetOptions.merge());
        }
        return "https://rondorit.github.io/contacts/p.html?k=" + k;
    }

    /** Link the client opens to send back his location (public/{token}, type "locreq"). */
    static String locationRequestLink(String client, String phone) {
        if (!on()) return null;
        String key = "lpub_" + client.trim().toLowerCase(java.util.Locale.ROOT);
        String k = p().getString(key, null);
        if (k == null) {
            k = token();
            p().edit().putString(key, k).apply();
            Map<String, Object> m = new HashMap<>();
            m.put("type", "locreq");
            m.put("lang", T.page(app, client, phone));
            m.put("org", Cloud.org());
            m.put("by", uid());
            m.put("client", client.trim());
            m.put("orgName", p().getString("cloud_org_name", ""));
            m.put("lat", 0d);
            m.put("lng", 0d);
            m.put("acc", 0d);
            m.put("note", "");
            m.put("at", 0L);
            m.put("created", System.currentTimeMillis());
            Cloud.db().collection("public").document(k).set(m);
        } else {
            // keep the page's language in step with the client's
            Map<String, Object> lm = new HashMap<>();
            lm.put("lang", T.page(app, client, phone));
            Cloud.db().collection("public").document(k).set(lm, SetOptions.merge());
        }
        return PORTAL + "?k=" + k;
    }

    /** Public approval page for a quote (public/{token}); re-publishing updates the same link. */
    static String quoteLink(Context c, QuoteDb.Quote q) {
        String k = p().getString("qpub_" + q.id, null);
        if (k == null) {
            k = token();
            p().edit().putString("qpub_" + q.id, k).apply();
        }
        Issuer.Profile iss = Issuer.of(c, q);
        Map<String, Object> m = new HashMap<>();
        m.put("type", "quote");
        m.put("lang", T.page(c, q.clientName, q.clientPhone));
        m.put("org", Cloud.org());
        m.put("by", uid());
        m.put("quoteId", q.id);
        m.put("title", q.title);
        m.put("client", q.clientName);
        m.put("issuer", iss.v[2].isEmpty() ? iss.v[0] : iss.v[2]);
        m.put("issuerPhone", iss.v[3]);
        List<Map<String, Object>> lines = new ArrayList<>();
        for (QuoteDb.Line l : q.lines) {
            Map<String, Object> lm = new HashMap<>();
            lm.put("n", l.name);
            lm.put("q", l.qty);
            lm.put("p", l.price);
            lines.add(lm);
        }
        m.put("lines", lines);
        m.put("subtotal", q.subtotal());
        m.put("discount", q.discount());
        m.put("vat", q.vat());
        m.put("total", q.total());
        m.put("notes", q.notes);
        m.put("validUntil", q.created + q.validDays * 86400000L);
        m.put("status", "Sent");
        m.put("reply", "");
        m.put("answeredAt", 0L);
        m.put("created", System.currentTimeMillis());
        Cloud.db().collection("public").document(k).set(m);
        return PORTAL + "?k=" + k;
    }

    static String token() {
        java.security.SecureRandom r = new java.security.SecureRandom();
        String abc = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 22; i++) b.append(abc.charAt(r.nextInt(abc.length())));
        return b.toString();
    }

    /** Technician reached the client's address (LocationShare). */
    static void arrived(long ticketId) {
        if (!on()) return;
        String doc = docOf("t", ticketId);
        if (doc == null) return;
        Map<String, Object> m = new HashMap<>();
        m.put("arrivedAt", System.currentTimeMillis());
        m.put("arrivedBy", uid());
        m.put("updatedBy", uid());
        Cloud.col("tickets").document(doc).set(m, SetOptions.merge());
    }

    static void ticketDeleted(long id) {
        if (applying || !on()) return;
        String doc = docOf("t", id);
        if (doc == null) return;
        // remembered, so the cloud copy never brings a deleted ticket back to this phone
        p().edit().putBoolean("tdel_" + doc, true).apply();
        if (admin()) Cloud.col("tickets").document(doc).delete();
    }

    static void taskChanged(Tasks.Task t) {
        if (applying || !on()) return;
        String doc = docOf("k", t.id);
        if (doc == null) {
            if (!admin()) return;
            doc = "a" + t.id;
            map("k", t.id, doc);
        }
        Map<String, Object> m = new HashMap<>();
        m.put("title", t.title);
        m.put("notes", t.notes);
        m.put("priority", t.priority);
        m.put("dueAt", t.dueAt);
        m.put("doneAt", t.doneAt);
        m.put("stage", t.stage);
        m.put("list", t.list);
        m.put("client", t.client);
        m.put("phone", t.phone);
        m.put("email", t.email);
        m.put("assigneeName", t.assignee);
        if (admin()) m.put("assigneeUid", uidOfName(t.assignee));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Tasks.Check k : t.items) {
            Map<String, Object> im = new HashMap<>();
            im.put("t", k.text);
            im.put("d", k.done);
            items.add(im);
        }
        m.put("items", items);
        m.put("handlerKind", t.handlerKind);
        m.put("handler", t.handler);
        m.put("hStatus", t.hStatus);
        m.put("hRef", t.hRef);
        m.put("hPhone", t.hPhone);
        String tdoc = t.ticketId > 0 ? docOf("t", t.ticketId) : null;
        m.put("ticketDoc", tdoc == null ? "" : tdoc);
        m.put("updated", System.currentTimeMillis());
        m.put("updatedBy", uid());
        Cloud.col("tasks").document(doc).set(m, SetOptions.merge());
    }

    static void taskDeleted(long id) {
        if (applying || !on() || !admin()) return;
        String doc = docOf("k", id);
        if (doc != null) Cloud.col("tasks").document(doc).delete();
    }

    /** First time: share all existing tickets and tasks (manager only). */
    static void uploadAll(Context c) {
        if (!on() || !admin()) return;
        if (p().getBoolean("cloud_uploaded", false)) return;
        for (TicketDb.Ticket t : TicketDb.get(c).all()) {
            ticketChanged(t);
            for (TicketDb.Note n : TicketDb.get(c).notes(t.id)) noteAdded(t.id, n.text, n.time);
        }
        for (Tasks.Task k : Tasks.all(c)) taskChanged(k);
        p().edit().putBoolean("cloud_uploaded", true).apply();
    }

    // ------------------------------------------------------------------ pull (cloud -> local)

    /** Starts listening for changes made by others. Safe to call many times. */
    static synchronized void start(Context c) {
        app = c.getApplicationContext();
        if (!on()) return;
        Push.register(app);
        for (ListenerRegistration r : regs) r.remove();
        regs.clear();
        Cloud.col("members").get().addOnSuccessListener(q -> {
            List<String[]> us = new ArrayList<>();
            for (QueryDocumentSnapshot d : q) us.add(new String[]{d.getId(), str(d, "name"), str(d, "email")});
            cacheUsers(us);
            uploadAll(app);
        });
        Reminders.listen(app, regs);
        ClientCloud.team(app);   // a team member: the client list from the cloud
        // Attendance enforcement: my level (set by the manager) and the organisation's known places.
        regs.add(Cloud.col("attendPolicy").document(uid()).addSnapshotListener((d, err) -> { if (err == null) AttendGuard.cachePolicy(app, d); }));
        regs.add(Cloud.col("attendPolicy").document("_places").addSnapshotListener((d, err) -> { if (err == null) AttendGuard.cachePlaces(app, d); }));
        // The user's fixed places (home, work\u2026) \u2013 shared with his web app / other phone.
        regs.add(Cloud.db().collection("users").document(uid()).addSnapshotListener((d, err) -> {
            if (d != null && d.exists()) MyPlaces.fromCloud(app, d.get("myPlaces"), d.getLong("myPlacesAt"));
        }));
        // Modules the manager opened for each role / member.
        regs.add(Cloud.db().collection("orgs").document(Cloud.org()).addSnapshotListener((d, err) -> {
            if (d == null || !d.exists()) return;
            Object m = d.get("modules");
            @SuppressWarnings("unchecked") java.util.Map<String, Object> mm = m instanceof java.util.Map ? (java.util.Map<String, Object>) m : null;
            Modules.cache(app, mm);
            Object al = d.get("allowed");   // \uD83E\uDDFE the plan
            @SuppressWarnings("unchecked") java.util.Map<String, Object> am = al instanceof java.util.Map ? (java.util.Map<String, Object>) al : null;
            Modules.cachePlan(app, am);
            p().edit().putString("org_owner", d.getString("owner") == null ? "" : d.getString("owner")).apply();
            OrgStop.mark(app, Boolean.TRUE.equals(d.getBoolean("suspended")), d.getString("suspendNote"));   // \u26D4
            ClientCloud.cache(app, d.get("clients"));
        }));
        Query tq = Cloud.col("tickets");
        Query kq = Cloud.col("tasks");
        if (!admin()) {
            tq = tq.whereEqualTo("assigneeUid", uid());
            kq = kq.whereEqualTo("assigneeUid", uid());
        }
        regs.add(Cloud.db().collection("public").whereEqualTo("by", uid()).whereEqualTo("type", "locreq")
                .addSnapshotListener((snap, err) -> {
                    if (snap == null) return;
                    for (QueryDocumentSnapshot d : snap) {
                        long at = num(d, "at");
                        if (at == 0 || p().getLong("lans_" + d.getId(), 0) == at) continue;
                        p().edit().putLong("lans_" + d.getId(), at).apply();
                        long taskId = num(d, "task");
                        if (taskId > 0) {
                            try { taskLocation(taskId, str(d, "client"), d.getDouble("lat"), d.getDouble("lng"), str(d, "note"), d.getString("img"), at); } catch (Exception ignored) { Err.log(ignored); }
                            if (str(d, "client").isEmpty()) continue;
                        }
                        try {
                            Place.P pl = Place.get(app, str(d, "client"));
                            pl.lat = d.getDouble("lat");
                            pl.lng = d.getDouble("lng");
                            String note = str(d, "note");
                            if (!note.isEmpty()) pl.note = note;
                            String img = d.getString("img");
                            if (img != null && !img.isEmpty()) Place.savePhoto(app, pl.client, img, at);
                            if (pl.has()) Place.savedFromOutside(app, pl, T.t("\u05D4\u05DC\u05E7\u05D5\u05D7 \u05E9\u05DC\u05D7 \u05D0\u05EA \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05E7\u05D9\u05E9\u05D5\u05E8"));
                        } catch (Exception ignored) { Err.log(ignored); }
                    }
                }));
        regs.add(Cloud.db().collection("public").whereEqualTo("by", uid()).whereEqualTo("type", "scanreq")
                .addSnapshotListener((snap, err) -> {
                    if (snap == null) return;
                    for (QueryDocumentSnapshot d : snap) {
                        long at = num(d, "at");
                        if (at == 0 || p().getLong("sans_" + d.getId(), 0) == at) continue;
                        p().edit().putLong("sans_" + d.getId(), at).apply();
                        try { ScanRequest.answered(app, d, at); } catch (Exception ignored) { Err.log(ignored); }
                    }
                }));
        regs.add(Cloud.db().collection("public").whereEqualTo("by", uid()).whereEqualTo("type", "quote")
                .addSnapshotListener((snap, err) -> {
                    if (snap == null) return;
                    for (QueryDocumentSnapshot d : snap) {
                        String st = str(d, "status");
                        if (!"Approved".equals(st) && !"Rejected".equals(st)) continue;
                        long ans = num(d, "answeredAt");
                        if (p().getLong("qans_" + d.getId(), 0) == ans) continue;
                        p().edit().putLong("qans_" + d.getId(), ans).apply();
                        try { QuoteApprovals.fromPortal(app, num(d, "quoteId"), st, str(d, "reply")); } catch (Exception ignored) { Err.log(ignored); }
                    }
                }));
        // A technician keeps on this phone only the tickets assigned to him: a ticket that left his list
        // (reassigned, or seen earlier as a manager / another account) is removed here (not in the cloud).
        final boolean techOnly = !admin();
        regs.add(tq.addSnapshotListener((snap, err) -> {
            if (snap == null) return;
            for (DocumentChange ch : snap.getDocumentChanges()) {
                if (ch.getType() == DocumentChange.Type.REMOVED) {
                    if (techOnly) dropLocalTicket(ch.getDocument().getId());
                    // a manager: the ticket was deleted from the computer (or on another manager's phone) - it goes from here too
                    else if (!snap.getMetadata().isFromCache()) goneInCloud(ch.getDocument().getId());
                    continue;
                }
                try { applyTicket(ch.getDocument()); } catch (Exception ignored) { Err.log(ignored); }
            }
            if (techOnly && !snap.getMetadata().isFromCache()) {
                java.util.Set<String> mine = new java.util.HashSet<>();
                for (QueryDocumentSnapshot d : snap) mine.add(d.getId());
                List<String> gone = new ArrayList<>();
                for (String k : p().getAll().keySet()) if (k.startsWith("c2l_t") && !mine.contains(k.substring(5))) gone.add(k.substring(5));
                for (String doc : gone) dropLocalTicket(doc);
            }
        }));
        // \uD83D\uDEDF the app version of this phone, for support (the platform manager sees who needs an update)
        try {
            java.util.Map<String, Object> av = new java.util.HashMap<>();
            av.put("appVer", Updater.myName(app)); av.put("appVerAt", System.currentTimeMillis());
            av.put("appDevice", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL);
            Cloud.db().collection("users").document(uid()).set(av, com.google.firebase.firestore.SetOptions.merge());
        } catch (Exception ignored) { Err.log(ignored); }
        // My role as the manager set it (it was read only when joining): a change restarts the sync with the right list.
        final String roleNow = p().getString("cloud_role", "");
        regs.add(Cloud.col("members").document(uid()).addSnapshotListener((d, err) -> {
            if (d == null || !d.exists()) return;
            Long uq = d.getLong("updateReq");   // \uD83D\uDEDF support asked this phone to update now
            if (uq != null && uq > p().getLong("upd_req_seen", 0)) {
                p().edit().putLong("upd_req_seen", uq).apply();
                new Thread(() -> Updater.requested(app)).start();
            }
            String r = str(d, "role");
            if (r.isEmpty() || r.equals(roleNow)) return;
            p().edit().putString("cloud_role", r).apply();
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> start(app));
        }));
        regs.add(kq.addSnapshotListener((snap, err) -> {
            if (snap == null) return;
            for (DocumentChange ch : snap.getDocumentChanges()) {
                if (ch.getType() == DocumentChange.Type.REMOVED) continue;
                try { applyTask(ch.getDocument()); } catch (Exception ignored) { Err.log(ignored); }
            }
        }));
    }

    /** Removes the local copy of cloud ticket {@code doc} from this phone only (the cloud copy stays). */
    /**
     * A manager's phone: a ticket left the cloud. It is removed from this phone only after the server itself confirms that the
     * ticket no longer exists (deleted from the computer, or on another manager's phone) - never because of a listener hiccup,
     * and never while offline (the check fails, nothing is removed).
     */
    private static void goneInCloud(final String doc) {
        if (localOf("t", doc) <= 0) return;
        try {
            Cloud.col("tickets").document(doc).get(com.google.firebase.firestore.Source.SERVER).addOnSuccessListener(d -> {
                try { if (d != null && !d.exists()) dropLocalTicket(doc); } catch (Exception e) { Err.log(e); }
            });
        } catch (Exception e) { Err.log(e); }
    }

    private static void dropLocalTicket(String doc) {
        long local = localOf("t", doc);
        if (local <= 0) return;
        applying = true;
        try { TicketDb.get(app).delete(local); } catch (Exception ignored) { Err.log(ignored); } finally { applying = false; }
        try { TicketAlert.cancel(app, local); } catch (Throwable ignored) { Err.log(ignored); }
        p().edit().remove("c2l_t" + doc).remove("l2c_t" + local).remove("tseen_" + doc).apply();
    }

    /** The contact sent a location for a task: place + coordinates (navigation, arrival reminder), a line in the notes. */
    private static void taskLocation(long id, String client, double lat, double lng, String note, String img, long at) {
        Tasks.Task t = Tasks.load(app, id);
        if (t == null || (lat == 0 && lng == 0)) return;
        t.lat = lat;
        t.lng = lng;
        t.place = note.isEmpty() ? "\uD83D\uDCCD " + (client.isEmpty() ? T.t("\u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05E0\u05E9\u05DC\u05D7") : client) : note;
        if (t.radius <= 0) t.radius = 200;
        String stamp = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date(at));
        t.notes = (t.notes.isEmpty() ? "" : t.notes + "\n") + stamp + "  \uD83D\uDCCD " + (client.isEmpty() ? T.t("\u05D0\u05D9\u05E9 \u05D4\u05E7\u05E9\u05E8") : client)
                + T.t(" \u05E9\u05DC\u05D7 \u05DE\u05D9\u05E7\u05D5\u05DD: ") + String.format(java.util.Locale.US, "%.5f,%.5f", lat, lng) + (note.isEmpty() ? "" : " \u2013 " + note);
        Tasks.save(app, t);
        if (img != null && !img.isEmpty()) {
            try {
                byte[] b = android.util.Base64.decode(img.contains(",") ? img.substring(img.indexOf(',') + 1) : img, android.util.Base64.DEFAULT);
                java.io.File f = new java.io.File(Media.dir(app), "k" + id + "_" + at + ".jpg");
                try (java.io.FileOutputStream os = new java.io.FileOutputStream(f)) { os.write(b); }
            } catch (Exception ignored) { Err.log(ignored); }
        }
        Tasks.Task shown = Tasks.load(app, id);
        if (shown != null) {
            shown.notes = "\uD83D\uDCCD " + T.t("\u05D4\u05EA\u05E7\u05D1\u05DC \u05DE\u05D9\u05E7\u05D5\u05DD \u05DC\u05DE\u05E9\u05D9\u05DE\u05D4") + (note.isEmpty() ? "" : ": " + note);
            Tasks.notify(app, shown);
        }
    }

    static synchronized void stop() {
        for (ListenerRegistration r : regs) r.remove();
        regs.clear();
        ClientCloud.stopTeam();
    }

    private static String str(DocumentSnapshot d, String k) {
        String v = d.getString(k);
        return v == null ? "" : v;
    }

    private static long num(DocumentSnapshot d, String k) {
        Long v = d.getLong(k);
        return v == null ? 0 : v;
    }

    private static void applyTicket(DocumentSnapshot d) {
        String doc = d.getId();
        if (p().getBoolean("tdel_" + doc, false)) {          // deleted on this phone: delete the cloud copy again (it was offline / failed)
            if (admin()) Cloud.col("tickets").document(doc).delete();
            return;
        }
        long local = localOf("t", doc);
        long cloudUpdated = num(d, "updated");
        String seenKey = "tseen_" + doc;
        boolean mine = uid().equals(str(d, "updatedBy"));
        TicketDb db = TicketDb.get(app);
        TicketDb.Ticket t = local > 0 ? db.load(local) : null;
        if (t != null && (mine || cloudUpdated <= p().getLong(seenKey, 0))) {
            p().edit().putLong(seenKey, Math.max(cloudUpdated, p().getLong(seenKey, 0))).apply();
            return;
        }
        boolean isNew = t == null;
        if (isNew) {
            if (mine && local > 0) return;
            t = new TicketDb.Ticket();
        }
        String prevStatus = t.status;
        t.title = str(d, "title");
        t.description = str(d, "description");
        if (!str(d, "status").isEmpty()) t.status = str(d, "status");
        if (!str(d, "priority").isEmpty()) t.priority = str(d, "priority");
        if (!str(d, "category").isEmpty()) t.category = str(d, "category");
        t.clientName = str(d, "clientName");
        t.clientPhone = str(d, "clientPhone");
        // A technician saved the client's location in the field -> keep it on this phone too.
        try {
            double[] pin = Place.coords(str(d, "clientAddress"));
            if (pin != null && !t.clientName.isEmpty() && d.getBoolean("placeFromField") == Boolean.TRUE) {
                Place.P p = Place.get(app, t.clientName);
                if (Math.abs(p.lat - pin[0]) > 1e-5 || Math.abs(p.lng - pin[1]) > 1e-5) {
                    p.lat = pin[0];
                    p.lng = pin[1];
                    if (!str(d, "placeNote").isEmpty()) p.note = str(d, "placeNote");
                    Place.savedFromOutside(app, p, T.t("\u05E0\u05E9\u05DE\u05E8 \u05DE\u05D4\u05E9\u05D8\u05D7 \u05E2\"\u05D9 ") + str(d, "assigneeName"));
                }
            }
        } catch (Exception ignored) { Err.log(ignored); }
        t.equipment = str(d, "equipment");
        t.mac = str(d, "mac");
        t.provider = str(d, "provider");
        t.outStatus = str(d, "outStatus");
        if (d.contains("extra")) t.extra = str(d, "extra");
        t.followupAt = num(d, "followupAt");
        t.assignee = str(d, "assigneeName");
        applying = true;
        try {
            db.save(t);
            if (isNew) {
                map("t", t.id, doc);
                db.addNote(t.id, T.t("\u2601\uFE0F \u05D4\u05EA\u05E7\u05D1\u05DC\u05D4 \u05DE\u05D4\u05E2\u05E0\u05DF"));
                // a new ticket from the bot / the web / the team \u2013 not the first download of an existing list
                if (num(d, "created") > System.currentTimeMillis() - 6 * 3600_000L && !uid().equals(str(d, "updatedBy")) && t.isOpen()) {
                    String src = str(d, "source");
                    TicketAlert.newTicket(app, t.id, "whatsapp".equals(src) ? T.t("\uD83E\uDD16 \u05DE\u05D4\u05D1\u05D5\u05D8 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") : "qr".equals(src) || "portal".equals(src) ? T.t("\uD83D\uDD33 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7") : T.t("\u2601\uFE0F \u05DE\u05D4\u05E6\u05D5\u05D5\u05EA"));
                }
                if ("whatsapp".equals(str(d, "source")) && admin()) { final long nt = t.id; TplSuggest.check(app, nt, true, null); }
            } else if (!prevStatus.equals(t.status)) {
                db.addNote(t.id, T.t("\u2601\uFE0F \u05E1\u05D8\u05D8\u05D5\u05E1: ") + He.status(prevStatus) + " \u2190 " + He.status(t.status));
                if (!uid().equals(str(d, "updatedBy"))) TicketAlert.update(app, t.id, "\u2601\uFE0F " + (str(d, "updatedByName").isEmpty() ? T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05DE\u05D4\u05E6\u05D5\u05D5\u05EA") : str(d, "updatedByName")),
                        T.t("\u05E1\u05D8\u05D8\u05D5\u05E1: ") + He.status(prevStatus) + " \u2190 " + He.status(t.status));
            }
            try { Followups.schedule(app, t); } catch (Exception ignored) { Err.log(ignored); }
        } finally {
            applying = false;
        }
        p().edit().putLong(seenKey, cloudUpdated).apply();
        pullNotes(doc, t.id, null);
        TicketsWidget.updateAll(app);
    }

    /** Pulls the cloud notes (and pictures) of a ticket now; {@code onNew} runs if any arrived. */
    static void refreshNotes(long local, Runnable onNew) {
        if (!on() || local <= 0) return;
        String doc = docOf("t", local);
        if (doc == null || doc.isEmpty()) return;
        try { pullNotes(doc, local, onNew); } catch (Exception ignored) { Err.log(ignored); }
    }

    /** \uD83D\uDCF7 While a ticket is open on the screen: listens to its cloud notes, so a picture / message the client sends
     *  (WhatsApp bot, portal, team) appears in the open ticket within a second. Remove the returned listener in onPause. */
    static ListenerRegistration watchNotes(final long local) {
        if (!on() || local <= 0) return null;
        final String doc = docOf("t", local);
        if (doc == null || doc.isEmpty()) return null;
        try {
            try { pullNotes(doc, local, null); } catch (Exception ignored) { Err.log(ignored); }   // opening the ticket: anything missed (see pullNotes)
            return Cloud.col("tickets").document(doc).collection("notes").whereGreaterThan("time", Math.max(0, p().getLong("nseen_" + doc, 0) - NOTE_LATE))
                    .addSnapshotListener((snap, err) -> {
                        if (snap == null || snap.isEmpty() || snap.getMetadata().hasPendingWrites()) return;
                        try { pullNotes(doc, local, null); } catch (Exception ignored) { Err.log(ignored); }
                    });
        } catch (Exception e) { return null; }
    }

    /** A note can reach the cloud after a newer one: a picture's note carries the time the client sent it, and is written
     *  only after the picture was downloaded and made smaller - so several pictures sent together arrive out of order. */
    private static final long NOTE_LATE = 30 * 60000L;

    /**
     * The ticket's notes that this phone has not taken yet. A note is known by its id (the set "nids_<doc>"), not only by
     * its time: taking "newer than the newest seen" lost every note written late - mostly the client's pictures.
     * The first pull after this fix looks at all the ticket's notes once and saves the pictures that were skipped before.
     */
    private static void pullNotes(final String doc, final long local, final Runnable onNew) {
        final String key = "nseen_" + doc, idKey = "nids_" + doc;
        final long since = p().getLong(key, 0);
        final boolean first = !p().contains(idKey);
        Cloud.col("tickets").document(doc).collection("notes").whereGreaterThan("time", first ? 0 : Math.max(0, since - NOTE_LATE)).get()
                .addOnSuccessListener(q -> {
                    // several pulls may run together (the ticket listener, the open screen, a push): each note is taken once
                    final long seen = p().getLong(key, 0);
                    final java.util.Set<String> ids = new java.util.HashSet<>(p().getStringSet(idKey, new java.util.HashSet<String>()));
                    final boolean firstNow = !p().contains(idKey);
                    boolean recovered = false;
                    long max = seen;
                    applying = true;
                    try {
                        java.util.List<QueryDocumentSnapshot> ns = new ArrayList<>();
                        for (QueryDocumentSnapshot n : q) ns.add(n);
                        java.util.Collections.sort(ns, (a, b) -> Long.compare(num(a, "time"), num(b, "time")));
                        for (QueryDocumentSnapshot n : ns) {
                            long time = num(n, "time");
                            if (!ids.add(n.getId())) continue;                 // taken already
                            final boolean before = firstNow && time <= seen;   // an earlier version took it - or skipped it
                            max = Math.max(max, time);
                            if (uid().equals(str(n, "by"))) continue;
                            String img = n.getString("img");
                            java.io.File pic = null;
                            boolean had = false;
                            if (img != null && !img.isEmpty()) {
                                try {
                                    // the note's id in the name: several pictures sent at the same moment are all kept
                                    String nid = n.getId();
                                    java.io.File f = new java.io.File(Media.dir(app), "t" + local + "_" + time + "_" + (nid.length() > 8 ? nid.substring(0, 8) : nid) + "_c.jpg");
                                    had = f.exists();
                                    if (!had) {
                                        byte[] bytes = android.util.Base64.decode(img.contains(",") ? img.substring(img.indexOf(',') + 1) : img, android.util.Base64.DEFAULT);
                                        try (java.io.FileOutputStream os = new java.io.FileOutputStream(f)) { os.write(bytes); }
                                    }
                                    pic = f;
                                } catch (Exception ignored) { Err.log(ignored); }
                            }
                            if (before) {   // its text was taken long ago; a picture that was skipped is saved now, quietly
                                if (pic != null && !had) recovered = true;
                                continue;
                            }
                            TicketDb.get(app).addNote(local, "\u2601\uFE0F " + str(n, "byName") + ": " + str(n, "text"));
                            if (since > 0) {   // not the first download
                                if (pic != null) TicketAlert.photo(app, local, "\uD83D\uDCF7 " + str(n, "byName"), str(n, "text"), pic);
                                else TicketAlert.update(app, local, "\u2601\uFE0F " + str(n, "byName"), str(n, "text"));
                            }
                        }
                    } finally {
                        applying = false;
                    }
                    boolean got = max > p().getLong(key, 0) || recovered;
                    p().edit().putLong(key, Math.max(max, p().getLong(key, 0))).putStringSet(idKey, ids).apply();
                    if (got) {
                        TicketAlert.notesArrived(local);   // the open ticket screen shows them now
                        if (onNew != null) onNew.run();
                    }
                });
    }

    private static void applyTask(DocumentSnapshot d) {
        String doc = d.getId();
        long local = localOf("k", doc);
        long cloudUpdated = num(d, "updated");
        String seenKey = "kseen_" + doc;
        boolean mine = uid().equals(str(d, "updatedBy"));
        Tasks.Task t = local > 0 ? Tasks.load(app, local) : null;
        if (t != null && (mine || cloudUpdated <= p().getLong(seenKey, 0))) return;
        if (t == null) {
            if (mine && local > 0) return;
            t = new Tasks.Task();
        }
        t.title = str(d, "title");
        t.notes = str(d, "notes");
        if (!str(d, "priority").isEmpty()) t.priority = str(d, "priority");
        t.dueAt = num(d, "dueAt");
        t.doneAt = num(d, "doneAt");
        t.stage = (int) num(d, "stage");
        t.list = str(d, "list");
        t.client = str(d, "client");
        t.phone = str(d, "phone");
        t.email = str(d, "email");
        t.assignee = str(d, "assigneeName");
        t.handlerKind = str(d, "handlerKind");
        t.handler = str(d, "handler");
        t.hStatus = str(d, "hStatus");
        t.hRef = str(d, "hRef");
        t.hPhone = str(d, "hPhone");
        if (!str(d, "ticketDoc").isEmpty()) { long lt = localOf("t", str(d, "ticketDoc")); if (lt > 0) t.ticketId = lt; }
        t.items.clear();
        Object items = d.get("items");
        if (items instanceof List) {
            for (Object o : (List<?>) items) {
                if (o instanceof Map) {
                    Map<?, ?> im = (Map<?, ?>) o;
                    t.items.add(new Tasks.Check(String.valueOf(im.get("t")), Boolean.TRUE.equals(im.get("d"))));
                }
            }
        }
        applying = true;
        try {
            Tasks.save(app, t);
            if (local == 0) map("k", t.id, doc);
        } finally {
            applying = false;
        }
        p().edit().putLong(seenKey, cloudUpdated).apply();
    }
}
