package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

import com.google.firebase.firestore.ListenerRegistration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Reminders: the shared web module (assets/reminders.js) in a WebView; storage, alarms and sync in Reminders. */
public class RemindersActivity extends Activity {
    private WebView web;
    private static final int REQ_VOICE = 82;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modules.gate(this, Modules.REMINDERS)) return;
        Theme.applyWindow(this);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setBackgroundColor(Theme.CANVAS);
        web.setWebChromeClient(new WebChromeClient());
        WebLinks.attach(this, web);
        web.addJavascriptInterface(new Bridge(), "App");
        setContentView(web);
        String html = "<!DOCTYPE html><html dir=\"rtl\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,viewport-fit=cover\">"
                + "<style>:root{--bg:" + css(Theme.CANVAS) + ";--surface:" + css(Theme.SURFACE) + ";--surface2:" + css(Theme.SURFACE_RAISED) + ";--line:" + css(Theme.HAIRLINE)
                + ";--text:" + css(Theme.TEXT_PRIMARY) + ";--muted:" + css(Theme.TEXT_SECONDARY) + ";--mint:" + css(Theme.MINT) + ";--blue:" + css(Theme.CALL_FG)
                + ";--orange:" + css(Theme.WARNING) + ";--red:" + css(Theme.DANGER) + "}"
                + "html,body{margin:0;background:var(--bg);color:var(--text);font-family:sans-serif;font-size:15px}#m{padding:12px 10px 40px}a{color:var(--mint)}</style></head><body><div id=\"m\"></div>"
                + "<script src=\"projects.js\"></script><script src=\"calendar.js\"></script><script src=\"reminders.js\"></script><script>"
                + "REM.init({save:function(r){App.save(JSON.stringify(r))},remove:function(id){App.remove(id)},meId:App.meId(),me:App.me(),"
                + "users:function(){return JSON.parse(App.users())},hub:function(){return JSON.parse(App.hub())},open:function(x){App.open(x.kind,String(x.id))},"
                + "myPlaces:function(){return JSON.parse(App.myPlaces())},findPlace:function(q,cb){window.__fp=cb;App.findPlace(q)},share:function(t){App.share(t)},openUrl:function(u){App.openUrl(u)},links:function(k){return JSON.parse(App.links(k))},openLink:function(l){App.openLink(JSON.stringify(l))},client:function(t){return JSON.parse(App.client(t))},dfltClient:function(){return JSON.parse(App.dflt())},listen:function(cb){window.__vo=cb;App.listen()},when:function(t){return JSON.parse(App.when(t))},"
                + "taskItems:function(l){return JSON.parse(App.taskItems(JSON.stringify(l)))},setTaskItems:function(l,i){return App.setTaskItems(JSON.stringify(l),JSON.stringify(i))},"
                + "tr:function(s){return App.t(s)},back:function(){App.close()}});"
                + "REM.setReminders(JSON.parse(App.all()));REM.render(document.getElementById('m'));"
                + (getIntent().getBooleanExtra("voice", false) ? "setTimeout(function(){REM.voice()},300);" : "")
                + (getIntent().hasExtra("say") ? "setTimeout(function(){var t=" + JSONObject.quote(getIntent().getStringExtra("say")) + ";if(!REM.listCommand(t))REM.newReminder({text:t})},300);" : "")
                + (getIntent().hasExtra("rem_new") ? "setTimeout(function(){REM.newFor(" + getIntent().getStringExtra("rem_new") + ")},300);" : "")
                + "</script></body></html>";
        web.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null);
    }

    /** A new reminder linked to a ticket ("ticket") / task ("task"), opened from its screen. */
    static void newFor(android.app.Activity a, String kind, long lid, String cid, String title, String client, String phone) {
        try {
            org.json.JSONObject l = new org.json.JSONObject().put("kind", kind).put("lid", String.valueOf(lid)).put("cid", cid == null ? "" : cid)
                    .put("title", title).put("client", client == null ? "" : client);
            org.json.JSONObject pre = new org.json.JSONObject().put("text", "").put("link", l).put("client", client == null ? "" : client).put("phone", phone == null ? "" : phone);
            a.startActivity(new Intent(a, RemindersActivity.class).putExtra("rem_new", pre.toString()));
        } catch (Exception ignored) { }
    }

    private static String css(int c) { return String.format("#%06X", c & 0xFFFFFF); }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.evaluateJavascript("window.REM&&REM.setReminders(JSON.parse(App.all()))", null);
    }

    @Override
    public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        web.evaluateJavascript("window.REM?REM.back():false", r -> { if (!"true".equals(r)) finish(); });
    }

    private void js(String code) { runOnUiThread(() -> { if (web != null) web.evaluateJavascript(code, null); }); }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VOICE) return;
        ArrayList<String> r = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        String text = r == null || r.isEmpty() ? null : r.get(0);
        js("window.__vo&&__vo(" + (text == null ? "null" : JSONObject.quote(text)) + ")");
    }

    private final class Bridge {
        @JavascriptInterface public String all() { return Reminders.all(RemindersActivity.this).toString(); }
        @JavascriptInterface public void save(String json) {
            Reminders.save(RemindersActivity.this, json);
            // a "call ..." reminder: allow the call to start from the notification with one tap
            if (json.contains("\"act\":\"call\"") && checkSelfPermission(android.Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                runOnUiThread(() -> requestPermissions(new String[]{android.Manifest.permission.CALL_PHONE}, 77));
        }
        @JavascriptInterface public void remove(String id) { Reminders.remove(RemindersActivity.this, id); }
        @JavascriptInterface public String t(String s) { return T.t(s); }
        @JavascriptInterface public String me() { return Cloud.user() == null ? "" : Sync.myName(); }
        @JavascriptInterface public String meId() { return Cloud.user() == null ? "" : Cloud.user().getUid(); }
        /** Open tickets / tasks to link a reminder to. */
        @JavascriptInterface public String links(String kind) {
            org.json.JSONArray a = new org.json.JSONArray();
            try {
                if ("ticket".equals(kind)) {
                    for (TicketDb.Ticket k : TicketDb.get(RemindersActivity.this).all())
                        if (k.isOpen()) a.put(new org.json.JSONObject().put("lid", String.valueOf(k.id)).put("cid", Sync.cloudDoc("t", k.id)).put("title", "#" + k.id + " " + k.title).put("client", k.clientName));
                } else {
                    for (Tasks.Task k : Tasks.all(RemindersActivity.this))
                        if (!k.isDone()) a.put(new org.json.JSONObject().put("lid", String.valueOf(k.id)).put("cid", Sync.cloudDoc("k", k.id)).put("title", k.title).put("client", k.client));
                }
            } catch (Exception ignored) { }
            return a.toString();
        }

        @JavascriptInterface public void openLink(String json) {
            try {
                org.json.JSONObject l = new org.json.JSONObject(json);
                long lid = 0;
                try { lid = Long.parseLong(l.optString("lid")); } catch (Exception ignored) { }
                if ("ticket".equals(l.optString("kind"))) {
                    if (lid <= 0 && !l.optString("cid").isEmpty()) lid = Sync.localTicket(l.optString("cid"));
                    if (lid > 0 && TicketDb.get(RemindersActivity.this).load(lid) != null)
                        startActivity(new Intent(RemindersActivity.this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, lid));
                } else if (lid > 0 && Tasks.load(RemindersActivity.this, lid) != null)
                    startActivity(new Intent(RemindersActivity.this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, lid));
            } catch (Exception ignored) { }
        }

        /** A task's checklist, for a voice list ("add to the task X ..."): [{t, d}], or null when the task is not on this phone. */
        @JavascriptInterface public String taskItems(String link) {
            Tasks.Task t = taskOf(link);
            return t == null ? "null" : t.checklistJson();
        }

        @JavascriptInterface public boolean setTaskItems(String link, String items) {
            Tasks.Task t = taskOf(link);
            if (t == null) return false;
            t.setChecklist(items);
            Tasks.save(RemindersActivity.this, t);
            return true;
        }

        private Tasks.Task taskOf(String link) {
            try {
                org.json.JSONObject l = new org.json.JSONObject(link);
                long lid = 0;
                try { lid = Long.parseLong(l.optString("lid")); } catch (Exception ignored) { }
                return lid > 0 ? Tasks.load(RemindersActivity.this, lid) : null;
            } catch (Exception e) {
                return null;
            }
        }

        @JavascriptInterface public void share(String text) { runOnUiThread(() -> WebLinks.share(RemindersActivity.this, text)); }
        @JavascriptInterface public void openUrl(String url) { runOnUiThread(() -> WebLinks.open(RemindersActivity.this, url)); }
        @JavascriptInterface public void close() { runOnUiThread(RemindersActivity.this::finish); }

        @JavascriptInterface public String users() {
            JSONArray a = new JSONArray();
            try {
                if (Sync.on()) for (String[] u : Sync.users(RemindersActivity.this))
                    a.put(new JSONObject().put("id", u[0]).put("name", u[1].isEmpty() ? u[2] : u[1]));
            } catch (Exception ignored) { }
            return a.toString();
        }

        /**
         * The client said first in a voice reminder ("\u05DE\u05E9\u05D4 \u05DB\u05D4\u05DF \u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05D8\u05D5\u05E0\u05E8"), from the client list and the phone's
         * contacts: {name, phone, rest} or, when several match, {opts:[{name, phone}], rest}; nobody -> the default client.
         */
        @JavascriptInterface public String client(String text) {
            JSONObject o = new JSONObject();
            try {
                VoiceContact.Lead lead = VoiceContact.leading(RemindersActivity.this, text);
                VoiceContact.Hit one = lead.sure();
                if (one != null) return o.put("name", one.name).put("phone", one.phone).put("rest", lead.rest).toString();
                if (!lead.hits.isEmpty()) {
                    JSONArray a = new JSONArray();
                    for (VoiceContact.Hit h : lead.hits) a.put(new JSONObject().put("name", h.name).put("phone", h.phone));
                    return o.put("opts", a).put("rest", lead.rest).toString();
                }
                VoiceContact.Lead mid = VoiceContact.anywhere(RemindersActivity.this, text);
                VoiceContact.Hit m = mid.sure();
                if (m != null) return o.put("name", m.name).put("phone", m.phone).put("rest", text).toString();
                if (!mid.hits.isEmpty()) {
                    JSONArray a = new JSONArray();
                    for (VoiceContact.Hit h : mid.hits) a.put(new JSONObject().put("name", h.name).put("phone", h.phone));
                    return o.put("opts", a).put("rest", text).toString();
                }
                return dflt();
            } catch (Exception e) {
                return "{}";
            }
        }

        /** The default client ("\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF" unless changed in Manage). */
        @JavascriptInterface public String dflt() {
            try {
                VoiceContact.Hit h = VoiceContact.defaultHit(RemindersActivity.this);
                return new JSONObject().put("name", h.name).put("phone", h.phone).put("dflt", true).toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        /** A place said by name / kind -> the nearest match (Google Places through the server, else the phone's geocoder / OSM). */
        @JavascriptInterface public void findPlace(String q) {
            PlaceFind.find(RemindersActivity.this, q, p -> js("window.__fp&&__fp(" + (p == null ? "null" : p.toString()) + ")"));
        }

        @JavascriptInterface public String myPlaces() {
            JSONArray a = new JSONArray();
            try {
                for (MyPlaces.P p : MyPlaces.list(RemindersActivity.this))
                    a.put(new JSONObject().put("name", p.name).put("address", p.address).put("lat", p.lat).put("lng", p.lng));
            } catch (Exception ignored) { }
            return a.toString();
        }

        /** Everything due elsewhere in the app: ticket follow-ups, tasks, meetings. */
        @JavascriptInterface public String hub() {
            JSONArray a = new JSONArray();
            try {
                if (Modules.on(RemindersActivity.this, Modules.TICKETS))
                    for (TicketDb.Ticket k : TicketDb.get(RemindersActivity.this).all())
                        if (k.isOpen() && k.followupAt > 0)
                            a.put(new JSONObject().put("kind", "ticket").put("id", String.valueOf(k.id)).put("title", "#" + k.id + " " + k.title).put("when", k.followupAt).put("sub", k.clientName));
                if (Modules.on(RemindersActivity.this, Modules.TASKS))
                    for (Tasks.Task k : Tasks.all(RemindersActivity.this))
                        if (!k.isDone() && k.dueAt > 0)
                            a.put(new JSONObject().put("kind", "task").put("id", String.valueOf(k.id)).put("title", k.title).put("when", k.dueAt).put("sub", k.client));
                if (Modules.on(RemindersActivity.this, Modules.CALENDAR)) {
                    JSONArray ms = MeetingsActivity.Store.all(RemindersActivity.this);
                    long from = System.currentTimeMillis() - 86_400_000L;
                    for (int i = 0; i < ms.length(); i++) {
                        JSONObject m = ms.getJSONObject(i);
                        if (m.optLong("end") >= from)
                            a.put(new JSONObject().put("kind", "meeting").put("id", m.optString("id")).put("title", m.optString("title")).put("when", m.optLong("start")).put("sub", m.optString("place")));
                    }
                }
            } catch (Exception ignored) { }
            return a.toString();
        }

        @JavascriptInterface public void open(String kind, String id) {
            runOnUiThread(() -> {
                try {
                    if ("ticket".equals(kind)) startActivity(new Intent(RemindersActivity.this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, Long.parseLong(id)));
                    else if ("task".equals(kind)) startActivity(new Intent(RemindersActivity.this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, Long.parseLong(id)));
                    else if ("meeting".equals(kind)) startActivity(new Intent(RemindersActivity.this, MeetingsActivity.class));
                } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface public void listen() {
            runOnUiThread(() -> {
                try {
                    Intent i = ListenActivity.intent(RemindersActivity.this, "\uD83D\uDD14 " + T.t("\u05EA\u05D6\u05DB\u05D9\u05E8 \u05DC\u05D9\u2026"));
                    startActivityForResult(i, REQ_VOICE);
                } catch (Exception e) {
                    js("window.__vo&&__vo(null)");
                }
            });
        }

        @JavascriptInterface public String when(String text) {
            try {
                HebrewWhen.Parsed p = HebrewWhen.parse(text);
                return new JSONObject().put("when", p.when).put("rest", p.rest).put("holiday", p.holiday).put("iso", p.holidayIso).toString();
            } catch (Exception e) {
                return "{}";
            }
        }
    }
}
