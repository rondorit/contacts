package com.clientcaller.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Projects with a Gantt chart: the shared web module (assets/projects.js) in a WebView, kept in a file and synced to the team cloud. */
public class ProjectsActivity extends Activity {
    private WebView web;
    private ListenerRegistration reg;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modules.gate(this, Modules.PROJECTS)) return;   // \uD83E\uDDFE not in the plan / closed for this user
        Theme.applyWindow(this);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setBackgroundColor(Theme.CANVAS);
        web.setWebChromeClient(new WebChromeClient());   // confirm() dialogs
        WebLinks.attach(this, web);
        web.addJavascriptInterface(new Bridge(), "App");
        setContentView(web);
        String html = "<!DOCTYPE html><html dir=\"rtl\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,viewport-fit=cover\">"
                + "<style>:root{--bg:" + css(Theme.CANVAS) + ";--surface:" + css(Theme.SURFACE) + ";--surface2:" + css(Theme.SURFACE_RAISED) + ";--line:" + css(Theme.HAIRLINE)
                + ";--text:" + css(Theme.TEXT_PRIMARY) + ";--muted:" + css(Theme.TEXT_SECONDARY) + ";--mint:" + css(Theme.MINT) + ";--blue:" + css(Theme.CALL_FG)
                + ";--orange:" + css(Theme.WARNING) + ";--red:" + css(Theme.DANGER) + "}"
                + "html,body{margin:0;background:var(--bg);color:var(--text);font-family:sans-serif;font-size:15px}#m{padding:12px 10px 40px}</style></head><body><div id=\"m\"></div>"
                + "<script src=\"projects.js\"></script><script>"
                + "PM.init({save:function(p){App.save(JSON.stringify(p))},remove:function(id){App.remove(id)},"
                + "clients:function(){return JSON.parse(App.clients())},tickets:function(c){return JSON.parse(App.tickets(c||''))},"
                + "openTicket:function(l){App.openTicket(String(l.lid||''),String(l.cid||''))},users:function(){return JSON.parse(App.users())},"
                + "me:App.me(),tr:function(s){return App.t(s)},back:function(){App.close()},"
                + "market:function(t,cb){window.__mk=cb;App.market(t,false)},suggest:function(t,cb){window.__mk=cb;App.market(t,true)},"
                + "lists:function(p){return JSON.parse(App.lists(p.id))},listFor:function(p){App.listFor(p.id,p.name||'',p.client||'')},openList:function(id){App.openList(id)},"
                + "meeting:function(p){App.meeting(p.id,p.name||'',p.client||'')}});"
                + "PM.setProjects(JSON.parse(App.all()));PM.render(document.getElementById('m'));"
                + (getIntent().hasExtra("id") ? "PM.open(" + JSONObject.quote(getIntent().getStringExtra("id")) + ");" : "")
                + "</script></body></html>";
        web.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null);
    }

    private static String css(int c) {
        return String.format("#%06X", c & 0xFFFFFF);
    }

    @Override
    protected void onStart() {
        super.onStart();
        reg = Store.listen(this, () -> runOnUiThread(this::reload));
    }

    @Override
    protected void onStop() {
        if (reg != null) reg.remove();
        reg = null;
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();   // ticket statuses may have changed
    }

    private void reload() {
        if (web != null) web.evaluateJavascript("window.PM&&PM.setProjects(JSON.parse(App.all()))", null);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.PM?PM.back():false", r -> { if (!"true".equals(r)) finish(); });
    }

    private final class Bridge {
        @JavascriptInterface public String all() { return Store.all(ProjectsActivity.this).toString(); }
        /** The lists attached to a project: [{id, text, done, total, left}]. */
        @JavascriptInterface public String lists(String pid) {
            org.json.JSONArray a = new org.json.JSONArray();
            try {
                for (JSONObject r : RemindersActivity.listsFor(ProjectsActivity.this, "project", pid)) {
                    org.json.JSONArray it = r.optJSONArray("items");
                    int left = 0;
                    for (int i = 0; i < it.length(); i++) if (!it.optJSONObject(i).optBoolean("d")) left++;
                    a.put(new JSONObject().put("id", r.optString("id")).put("text", r.optString("text")).put("done", r.optBoolean("done")).put("total", it.length()).put("left", left));
                }
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }
        @JavascriptInterface public void listFor(String pid, String name, String client) {
            runOnUiThread(() -> RemindersActivity.listFor(ProjectsActivity.this, "project", pid, 0, "", name, client));
        }
        @JavascriptInterface public void openList(String id) { runOnUiThread(() -> RemindersActivity.openId(ProjectsActivity.this, id)); }
        @JavascriptInterface public void save(String json) { Store.save(ProjectsActivity.this, json); }
        @JavascriptInterface public void remove(String id) { Store.remove(ProjectsActivity.this, id); }
        @JavascriptInterface public String t(String s) { return T.t(s); }
        @JavascriptInterface public String me() { return Cloud.user() == null ? "" : Sync.myName(); }
        @JavascriptInterface public void close() { runOnUiThread(ProjectsActivity.this::finish); }

        @JavascriptInterface public void meeting(String id, String name, String client) {
            runOnUiThread(() -> MeetingsActivity.newFor(ProjectsActivity.this, "project", id, "", "", name, client));
        }

        @JavascriptInterface public void market(final String text, final boolean auto) {
            final Market.Contacted cb = (biz, ph, kind) -> web.evaluateJavascript(
                    "window.__mk&&__mk({biz:" + JSONObject.quote(biz) + ",phone:" + JSONObject.quote(ph) + "}," + JSONObject.quote(kind) + ")", null);
            runOnUiThread(() -> {
                if (auto) Market.suggest(ProjectsActivity.this, text, cb, null);
                else Market.open(ProjectsActivity.this, text, cb);
            });
        }

        @JavascriptInterface public String clients() {
            JSONArray a = new JSONArray();
            try {
                ClientStore s = Data.get(ProjectsActivity.this);
                java.util.TreeSet<String> names = new java.util.TreeSet<>();
                for (int r = 0; r < s.rows.size(); r++) { String n = s.name(r); if (n != null && !n.trim().isEmpty()) names.add(n.trim()); }
                for (String n : names) a.put(n);
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }

        @JavascriptInterface public String tickets(String client) {
            JSONArray mine = new JSONArray(), all = new JSONArray();
            try {
                for (TicketDb.Ticket k : TicketDb.get(ProjectsActivity.this).all()) {
                    JSONObject o = new JSONObject().put("lid", String.valueOf(k.id)).put("cid", Sync.cloudDoc("t", k.id))
                            .put("title", k.title).put("status", k.status).put("client", k.clientName);
                    all.put(o);
                    if (!client.isEmpty() && client.equalsIgnoreCase(k.clientName.trim())) mine.put(o);
                }
            } catch (Exception ignored) { Err.log(ignored); }
            return (mine.length() > 0 ? mine : all).toString();
        }

        @JavascriptInterface public void openTicket(String lid, String cid) {
            long id = 0;
            try { id = Long.parseLong(lid); } catch (Exception ignored) { Err.log(ignored); }
            if (id <= 0 && !cid.isEmpty()) id = Sync.localTicket(cid);
            if (id > 0 && TicketDb.get(ProjectsActivity.this).load(id) != null)
                startActivity(new Intent(ProjectsActivity.this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, id));
            else runOnUiThread(() -> android.widget.Toast.makeText(ProjectsActivity.this, T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4"), android.widget.Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface public String users() {
            JSONArray a = new JSONArray();
            for (String[] u : Sync.users(ProjectsActivity.this)) a.put(u[1].isEmpty() ? u[2] : u[1]);
            return a.toString();
        }
    }

    // ------------------------------------------------------------------ storage: files/projects.json + orgs/{org}/projects/{id}

    static final class Store {
        private static JSONObject cache;

        private static File file(Context c) { return new File(c.getFilesDir(), "projects.json"); }

        static synchronized JSONObject map(Context c) {
            if (cache != null) return cache;
            try {
                File f = file(c);
                cache = f.exists() ? new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)) : new JSONObject();
            } catch (Exception e) {
                cache = new JSONObject();
            }
            return cache;
        }

        private static synchronized void write(Context c) {
            try (FileOutputStream o = new FileOutputStream(file(c))) {
                o.write(map(c).toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) { Err.log(ignored); }
        }

        /** Live projects (deleted ones are kept as markers so the deletion syncs). */
        static synchronized JSONArray all(Context c) {
            JSONArray a = new JSONArray();
            JSONObject m = map(c);
            for (Iterator<String> it = m.keys(); it.hasNext(); ) {
                JSONObject p = m.optJSONObject(it.next());
                if (p != null && !p.optBoolean("deleted")) a.put(p);
            }
            return a;
        }

        static synchronized void save(Context c, String json) {
            try {
                JSONObject p = new JSONObject(json);
                map(c).put(p.getString("id"), p);
                write(c);
                push(p);
            } catch (Exception ignored) { Err.log(ignored); }
        }

        static synchronized void remove(Context c, String id) {
            try {
                JSONObject p = new JSONObject().put("id", id).put("deleted", true).put("updated", System.currentTimeMillis());
                map(c).put(id, p);
                write(c);
                push(p);
            } catch (Exception ignored) { Err.log(ignored); }
        }

        private static boolean cloud() {
            return Cloud.user() != null && !Cloud.org().isEmpty();
        }

        private static void push(JSONObject p) {
            if (!cloud()) return;
            try {
                Cloud.col("projects").document(p.getString("id")).set(toMap(p));
            } catch (Throwable ignored) { Err.log(ignored); }
        }

        /** Keeps the newer copy of each project on both sides; calls changed when the phone's copy changed. */
        static ListenerRegistration listen(final Context c, final Runnable changed) {
            if (!cloud()) return null;
            try {
                return Cloud.col("projects").addSnapshotListener((qs, e) -> {
                    if (qs == null) return;
                    boolean any = false;
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    synchronized (Store.class) {
                        JSONObject m = map(c);
                        for (DocumentSnapshot d : qs.getDocuments()) {
                            seen.add(d.getId());
                            Map<String, Object> data = d.getData();
                            if (data == null) continue;
                            JSONObject remote = (JSONObject) JSONObject.wrap(data);
                            if (remote == null) continue;
                            JSONObject local = m.optJSONObject(d.getId());
                            long ru = remote.optLong("updated"), lu = local == null ? -1 : local.optLong("updated");
                            if (ru > lu) {
                                try { m.put(d.getId(), remote); any = true; } catch (Exception ignored) { Err.log(ignored); }
                            } else if (lu > ru) push(local);
                        }
                        // made on this phone before joining / while offline
                        for (Iterator<String> it = m.keys(); it.hasNext(); ) {
                            String k = it.next();
                            if (!seen.contains(k) && !qs.getMetadata().isFromCache()) push(m.optJSONObject(k));
                        }
                        if (any) write(c);
                    }
                    if (any) changed.run();
                });
            } catch (Throwable t) {
                return null;
            }
        }

        static Object toJava(Object v) {
            if (v instanceof JSONObject) return toMap((JSONObject) v);
            if (v instanceof JSONArray) {
                List<Object> l = new ArrayList<>();
                JSONArray a = (JSONArray) v;
                for (int i = 0; i < a.length(); i++) l.add(toJava(a.opt(i)));
                return l;
            }
            return v == JSONObject.NULL ? null : v;
        }

        static Map<String, Object> toMap(JSONObject o) {
            Map<String, Object> m = new HashMap<>();
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                m.put(k, toJava(o.opt(k)));
            }
            return m;
        }
    }
}
