package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/** Calendar of meetings: the shared web module (assets/calendar.js) in a WebView, synced to the team cloud
 *  (orgs/{org}/meetings) and copied into the phone's calendar with a reminder. */
public class MeetingsActivity extends Activity {
    private WebView web;
    private ListenerRegistration reg;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modules.gate(this, Modules.CALENDAR)) return;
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
                + "<script src=\"projects.js\"></script><script src=\"calendar.js\"></script><script>"
                + "CAL.init({save:function(m){App.save(JSON.stringify(m))},remove:function(id){App.remove(id)},"
                + "clients:function(){return JSON.parse(App.clients())},users:function(){return JSON.parse(App.users())},"
                + "links:function(k){return JSON.parse(App.links(k))},openLink:function(l){App.openLink(JSON.stringify(l))},share:function(t){App.share(t)},openUrl:function(u){App.openUrl(u)},openExt:function(j){App.openExt(j)},callRecs:function(j){App.callRecs(j)},calendars:function(){App.calendars()},lang:App.lang(),"
                + "overpass:function(q,cb){window.__ov=cb;App.overpass(q)},"
                + "reverse:function(a,b,cb){window.__rv=cb;App.reverse(a,b)},pickGoogle:function(cb){window.__gp=cb;App.pickGoogle()},"
                + "myPlaces:function(){return JSON.parse(App.myPlaces())},manageMyPlaces:function(cb){window.__mm=cb;App.manageMyPlaces()},"
                + "leaveMargin:function(){return App.leaveMargin()},setLeaveMargin:function(n){App.setLeaveMargin(n)},"
                + "listen:function(cb){window.__vo=cb;App.listen()},when:function(t){return JSON.parse(App.when(t))},clip:function(cb){cb(App.clip())},"
                + (Sync.on() && Modules.on(this, Modules.AI) ? "aiMeeting:function(r,cb){window.__am=cb;App.aiMeeting(JSON.stringify(r))}," : "")
                + "me:App.me(),meId:App.meId(),seeAll:function(){return App.seeAll()},tr:function(s){return App.t(s)},back:function(){App.close()},"
                + "locate:function(cb){window.__loc=cb;App.locate()},geocode:function(a,cb){window.__geo=cb;App.geocode(a)},"
                + (Sync.on() ? "places:function(r,cb){window.__pl=cb;App.places(JSON.stringify(r))}," : "")
                + (Sync.on() && Modules.on(this, Modules.AI) ? "aiVenue:function(r,cb){window.__ai=cb;App.aiVenue(JSON.stringify(r))},aiAuto:function(){return App.aiAuto()}," : "")
                + (Sync.on() ? "eta:function(r,cb){window.__eta=cb;App.eta(JSON.stringify(r))}," : "")
                + "rec:function(a,id){App.rec(a,id)},recState:function(id){return App.recState(id)},recErr:function(id){return App.recErr(id)},openTranscript:function(id){App.openTranscript(id)},shareFile:function(n,t,s){App.shareFile(n,t,s)},"
                + "people:function(q){return JSON.parse(App.people(q))},phoneOf:function(n){return App.phoneOf(n)},wa:function(p,t){App.wa(p,t)},"
                + "x:0});"
                + "CAL.setMeetings(JSON.parse(App.all()));CAL.render(document.getElementById('m'));App.extLoad();"
                + (getIntent().getBooleanExtra("today", false) ? "CAL.today();" : "")
                + (getIntent().hasExtra("pre") ? "CAL.newMeeting(" + getIntent().getStringExtra("pre") + ");" : "")
                + (getIntent().getBooleanExtra("voice", false) ? "setTimeout(function(){CAL.voice()},300);" : "")
                + (getIntent().hasExtra("pasteText") ? "setTimeout(function(){CAL.pasteText(" + JSONObject.quote(getIntent().getStringExtra("pasteText")) + ")},300);" : "")
                + (getIntent().hasExtra("chatText") ? "setTimeout(function(){CAL.fromChat(" + JSONObject.quote(getIntent().getStringExtra("chatText")) + "," + getIntent().getStringExtra("chatAt") + ")},300);" : "")
                + (getIntent().hasExtra("show") ? "setTimeout(function(){CAL.open(" + JSONObject.quote(getIntent().getStringExtra("show")) + ")},200);" : "")
                + (getIntent().hasExtra("leave") ? "setTimeout(function(){CAL.leave(" + JSONObject.quote(getIntent().getStringExtra("leave")) + ")},300);" : "")
                // \uD83D\uDD0A: reads the marked text, or the open meeting / the page
                + "(function(){var b=document.createElement('div');b.textContent='\uD83D\uDD0A';b.title='\u05D4\u05E7\u05E8\u05D0';"
                + "b.style.cssText='position:fixed;left:14px;bottom:18px;width:52px;height:52px;border-radius:26px;background:#1F6FEB;color:#fff;font-size:26px;display:flex;align-items:center;justify-content:center;z-index:9999;box-shadow:0 2px 8px rgba(0,0,0,.4)';"
                + "b.onclick=function(){var s=String(window.getSelection()||'').trim();if(!s){var o=document.querySelectorAll('.sheet,.modal,dialog[open],.detail,.open');s=o.length?o[o.length-1].innerText:document.getElementById('m').innerText;}App.speak(s.slice(0,4000));};"
                + "document.body.appendChild(b);})();"
                + "</script></body></html>";
        web.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null);
    }

    private static String css(int c) { return String.format("#%06X", c & 0xFFFFFF); }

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
        Geo.resume(this);   // back from Google Maps with a place
        if (web != null) loadExternal();   // maybe changed in its own calendar
    }

    private void reload() {
        if (web != null) { web.evaluateJavascript("window.CAL&&CAL.setMeetings(JSON.parse(App.all()))", null); loadExternal(); }
    }

    @Override
    public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        web.evaluateJavascript("window.CAL?CAL.back():false", r -> { if (!"true".equals(r)) finish(); });
    }

    private static final int REQ_VOICE = 81;

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VOICE) return;
        java.util.ArrayList<String> r = data == null ? null : data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        String text = r == null || r.isEmpty() ? null : r.get(0);
        js("window.__vo&&__vo(" + (text == null ? "null" : JSONObject.quote(text)) + ")");
    }

    private void toastUi(String s) { runOnUiThread(() -> android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()); }

    /** Opens the calendar with a new meeting linked to a ticket / task / project. */
    static void newFor(Activity a, String kind, String id, String lid, String cid, String title, String client) {
        try {
            JSONObject link = new JSONObject().put("kind", kind).put("id", id).put("lid", lid).put("cid", cid).put("title", title);
            JSONObject pre = new JSONObject().put("title", T.t("\u05E4\u05D2\u05D9\u05E9\u05D4: ") + title).put("client", client).put("link", link);
            a.startActivity(new Intent(a, MeetingsActivity.class).putExtra("pre", pre.toString()));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Events of the other calendars (Gmail, Outlook, the phone's own...) shown in the On IT calendar. */
    void loadExternal() {
        new Thread(() -> {
            long now = System.currentTimeMillis();
            JSONArray x = CalSync.external(this, now - 60L * 86400000L, now + 180L * 86400000L);
            js("window.CAL&&CAL.setExternal&&CAL.setExternal(" + x + ")");
        }).start();
    }

    private void js(String code) { runOnUiThread(() -> { if (web != null) web.evaluateJavascript(code, null); }); }

    private final class Bridge {
        @JavascriptInterface public String all() { return Store.all(MeetingsActivity.this).toString(); }
        @JavascriptInterface public void save(String json) { Store.save(MeetingsActivity.this, json); }
        @JavascriptInterface public void remove(String id) { Store.remove(MeetingsActivity.this, id); }
        @JavascriptInterface public String t(String s) { return T.t(s); }
        @JavascriptInterface public String me() { return Cloud.user() == null ? "" : Sync.myName(); }
        /** A manager / the owner sees the whole team's meetings; a technician only his own (made by him or invited). */
        @JavascriptInterface public boolean seeAll() { return !Sync.on() || Sync.admin() || Cloud.isOwner(); }
        @JavascriptInterface public String meId() { return Cloud.user() == null ? "" : Cloud.user().getUid(); }
        @JavascriptInterface public void close() { runOnUiThread(MeetingsActivity.this::finish); }
        @JavascriptInterface public void callRecs(String json) {
            try {
                JSONObject j = new JSONObject(json);
                String cl = j.optString("client"), ph = "";
                try { int r = CallPopup.findClientRow(MeetingsActivity.this, cl); if (r >= 0) ph = Data.get(MeetingsActivity.this).firstPhone(r); } catch (Exception ignored) { Err.log(ignored); }
                final String phone = ph;
                runOnUiThread(() -> CallRecsActivity.open(MeetingsActivity.this, cl, phone, "meeting", j.optString("id"), j.optString("title")));
            } catch (Exception ignored) { Err.log(ignored); }
        }
        @JavascriptInterface public void extLoad() { loadExternal(); }
        @JavascriptInterface public void openExt(String json) { runOnUiThread(() -> { try { CalSync.open(MeetingsActivity.this, new JSONObject(json)); } catch (Exception ignored) { Err.log(ignored); } }); }
        @JavascriptInterface public void calendars() { runOnUiThread(() -> CalSync.choose(MeetingsActivity.this, MeetingsActivity.this::loadExternal)); }
        @JavascriptInterface public String lang() { return T.lang(); }
        @JavascriptInterface public int leaveMargin() { return LeaveAlert.marginMin(MeetingsActivity.this, -1); }
        @JavascriptInterface public void setLeaveMargin(int min) { LeaveAlert.setDefaultMargin(MeetingsActivity.this, min); }
        /** Recording: "start" / "stop" / "retry". */
        @JavascriptInterface public void rec(String a, String id) {
            runOnUiThread(() -> {
                if ("start".equals(a)) startActivity(new Intent(MeetingsActivity.this, MeetRec.Start.class).putExtra("id", id));
                else if ("stop".equals(a)) MeetRec.stop(MeetingsActivity.this);
                else if ("retry".equals(a)) {
                    Intent i = new Intent(MeetingsActivity.this, MeetRec.Service.class).setAction("retry").putExtra("id", id);
                    if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
                }
            });
        }
        @JavascriptInterface public String recState(String id) { return MeetRec.state(MeetingsActivity.this, id); }
        @JavascriptInterface public String recErr(String id) {
            try { return new JSONObject(CallLogger.prefs(MeetingsActivity.this).getString(MeetRec.FAIL + id, "{}")).optString("err"); } catch (Exception e) { return ""; }
        }
        /** Text as a .txt file to share (a whole transcript is too long for a WhatsApp message); a short text goes with it. */
        @JavascriptInterface public void shareFile(String name, String text, String shortText) {
            runOnUiThread(() -> {
                try {
                    java.io.File dir = new java.io.File(getCacheDir(), "share");
                    dir.mkdirs();
                    String fn = (name == null ? "meeting.txt" : name).replaceAll("[^A-Za-z0-9._-]", "_");
                    java.io.File out = new java.io.File(dir, fn);
                    try (java.io.OutputStream os = new java.io.FileOutputStream(out)) { os.write(String.valueOf(text).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
                    android.net.Uri u = FilesProvider.uriFor(out);
                    Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u)
                            .putExtra(Intent.EXTRA_TEXT, shortText == null ? "" : shortText).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(s, T.t("\u05E9\u05EA\u05E3 \u05EA\u05DE\u05DC\u05D5\u05DC + \u05E0\u05D9\u05EA\u05D5\u05D7 AI")));
                } catch (Exception e) {
                    android.widget.Toast.makeText(MeetingsActivity.this, String.valueOf(e.getMessage()), android.widget.Toast.LENGTH_LONG).show();
                }
            });
        }

        /** The last transcript file of the meeting: open it / share it. */
        @JavascriptInterface public void openTranscript(String id) {
            runOnUiThread(() -> {
                try {
                    JSONObject m = MeetRec.meeting(MeetingsActivity.this, id);
                    JSONArray r = m == null ? null : m.optJSONArray("rec");
                    java.io.File f = r == null || r.length() == 0 ? null : new java.io.File(r.getJSONObject(r.length() - 1).optString("file"));
                    if (f == null || !f.exists()) {
                        if (m != null && !m.optString("transcript").isEmpty()) WebLinks.share(MeetingsActivity.this, "\uD83D\uDCC4 " + m.optString("title") + "\n\n" + m.optString("transcript"));
                        return;
                    }
                    java.io.File dir = new java.io.File(getCacheDir(), "share");
                    dir.mkdirs();
                    java.io.File out = new java.io.File(dir, f.getName());
                    try (java.io.InputStream in = new java.io.FileInputStream(f); java.io.OutputStream os = new java.io.FileOutputStream(out)) {
                        byte[] buf = new byte[16384];
                        for (int n; (n = in.read(buf)) > 0; ) os.write(buf, 0, n);
                    }
                    android.net.Uri u = FilesProvider.uriFor(out);
                    Intent v = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "text/plain").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, m.optString("title"))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Intent ch = Intent.createChooser(s, T.t("\u05E7\u05D5\u05D1\u05E5 \u05D4\u05EA\u05DE\u05DC\u05D5\u05DC"));
                    ch.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{v});
                    startActivity(ch);
                } catch (Exception e) {
                    android.widget.Toast.makeText(MeetingsActivity.this, String.valueOf(e.getMessage()), android.widget.Toast.LENGTH_LONG).show();
                }
            });
        }

        /** OpenStreetMap query from the app itself (no browser limits), trying a few public servers. */
        @JavascriptInterface public void overpass(final String q) {
            new Thread(() -> {
                String[] urls = {"https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter", "https://overpass.private.coffee/api/interpreter"};
                for (String u : urls) {
                    try {
                        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u + "?data=" + Uri.encode(q)).openConnection();
                        c.setConnectTimeout(12000);
                        c.setReadTimeout(25000);
                        c.setRequestProperty("User-Agent", "OnIT-app/1.0 (Android)");
                        if (c.getResponseCode() != 200) { c.disconnect(); continue; }
                        String body = new String(ClientStore.readAll(c.getInputStream()), StandardCharsets.UTF_8);
                        c.disconnect();
                        new JSONObject(body);   // valid JSON only
                        js("window.__ov&&__ov(" + body + ")");
                        return;
                    } catch (Exception ignored) { Err.log(ignored); }
                }
                js("window.__ov&&__ov(null)");
            }).start();
        }

        /** Tickets / tasks / projects for linking a meeting. */
        @JavascriptInterface public String links(String kind) {
            JSONArray a = new JSONArray();
            try {
                if ("ticket".equals(kind)) {
                    for (TicketDb.Ticket k : TicketDb.get(MeetingsActivity.this).all())
                        a.put(new JSONObject().put("lid", String.valueOf(k.id)).put("cid", Sync.cloudDoc("t", k.id)).put("title", "#" + k.id + " " + k.title)
                                .put("client", k.clientName));
                } else if ("task".equals(kind)) {
                    for (Tasks.Task k : Tasks.all(MeetingsActivity.this))
                        if (!k.isDone()) a.put(new JSONObject().put("lid", String.valueOf(k.id)).put("cid", Sync.cloudDoc("k", k.id)).put("title", k.title).put("client", k.client));
                } else {
                    JSONArray ps = ProjectsActivity.Store.all(MeetingsActivity.this);
                    for (int i = 0; i < ps.length(); i++) {
                        JSONObject p = ps.getJSONObject(i);
                        a.put(new JSONObject().put("id", p.optString("id")).put("title", p.optString("name")).put("client", p.optString("client")));
                    }
                }
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }

        @JavascriptInterface public void speak(String text) { Speak.say(MeetingsActivity.this, text); }
        @JavascriptInterface public void share(String text) { runOnUiThread(() -> WebLinks.share(MeetingsActivity.this, text)); }
        @JavascriptInterface public void openUrl(String url) { runOnUiThread(() -> WebLinks.open(MeetingsActivity.this, url)); }
        @JavascriptInterface public void openLink(String json) {
            try {
                JSONObject l = new JSONObject(json);
                String k = l.optString("kind");
                long lid = 0;
                try { lid = Long.parseLong(l.optString("lid")); } catch (Exception ignored) { Err.log(ignored); }
                if ("ticket".equals(k)) {
                    if (lid <= 0 && !l.optString("cid").isEmpty()) lid = Sync.localTicket(l.optString("cid"));
                    if (lid > 0 && TicketDb.get(MeetingsActivity.this).load(lid) != null)
                        startActivity(new Intent(MeetingsActivity.this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, lid));
                    else toastUi(T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4"));
                } else if ("task".equals(k)) {
                    if (lid > 0 && Tasks.load(MeetingsActivity.this, lid) != null)
                        startActivity(new Intent(MeetingsActivity.this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, lid));
                    else toastUi(T.t("\u05D4\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4"));
                } else {
                    startActivity(new Intent(MeetingsActivity.this, ProjectsActivity.class).putExtra("id", l.optString("id")));
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }

        /**
         * Clients (Excel) and phone contacts matching the text (name or number), every number of a contact on its own row
         * (mobile first): [{name, phone, src: "client"|"contact", label, mobile}].
         */
        @JavascriptInterface public String people(String q) {
            JSONArray a = new JSONArray();
            try {
                String nq = VoiceContact.norm(q), dq = q == null ? "" : q.replaceAll("[^0-9]", "");
                if (nq.isEmpty()) return "[]";
                java.util.List<JSONObject> first = new java.util.ArrayList<>(), rest = new java.util.ArrayList<>();
                java.util.Set<String> seen = new java.util.HashSet<>();
                ClientStore st = Data.get(MeetingsActivity.this);
                for (int r = 0; r < st.rows.size(); r++) {
                    String n = st.name(r), ph = st.firstPhone(r);
                    if (n == null || ph == null || ph.isEmpty()) continue;
                    String nn = VoiceContact.norm(n);
                    if (!(nn.contains(nq) || (dq.length() >= 3 && ph.replaceAll("[^0-9]", "").contains(dq)))) continue;
                    if (!seen.add(n.trim() + "|" + ClientStore.key(ph))) continue;
                    (nn.startsWith(nq) ? first : rest).add(person(n.trim(), ph, "client", T.t("\u05DC\u05E7\u05D5\u05D7")));
                }
                if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    try (android.database.Cursor k = getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                            new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                                    android.provider.ContactsContract.CommonDataKinds.Phone.TYPE, android.provider.ContactsContract.CommonDataKinds.Phone.LABEL},
                            null, null, android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)) {
                        while (k != null && k.moveToNext()) {
                            String n = k.getString(0), ph = k.getString(1);
                            if (n == null || ph == null) continue;
                            String nn = VoiceContact.norm(n);
                            if (!(nn.contains(nq) || (dq.length() >= 3 && ph.replaceAll("[^0-9]", "").contains(dq)))) continue;
                            if (!seen.add(n.trim() + "|" + ClientStore.key(ph))) continue;
                            String label = String.valueOf(android.provider.ContactsContract.CommonDataKinds.Phone.getTypeLabel(getResources(), k.getInt(2), k.getString(3)));
                            (nn.startsWith(nq) ? first : rest).add(person(n.trim(), ph, "contact", label));
                        }
                    }
                }
                first.addAll(rest);
                // mobile numbers before landlines, keeping the name order
                java.util.Map<String, java.util.List<JSONObject>> byName = new java.util.LinkedHashMap<>();
                for (JSONObject x : first) {
                    java.util.List<JSONObject> l = byName.get(x.optString("name"));
                    if (l == null) byName.put(x.optString("name"), l = new java.util.ArrayList<>());
                    if (x.optBoolean("mobile")) { int at = 0; while (at < l.size() && l.get(at).optBoolean("mobile")) at++; l.add(at, x); } else l.add(x);
                }
                java.util.List<JSONObject> sorted = new java.util.ArrayList<>();
                for (java.util.List<JSONObject> l : byName.values()) sorted.addAll(l);
                for (int i = 0; i < sorted.size() && i < 40; i++) a.put(sorted.get(i));
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }

        private JSONObject person(String name, String phone, String src, String label) throws org.json.JSONException {
            return new JSONObject().put("name", name).put("phone", ClientStore.pretty(phone)).put("src", src).put("label", label == null ? "" : label)
                    .put("mobile", ClientStore.mobile(phone)).put("ok", ClientStore.israeli(phone) || phone.trim().startsWith("+"));
        }

        /** The phone of a client (by the name in the meeting), or "". */
        @JavascriptInterface public String phoneOf(String name) {
            try {
                if (name == null || name.trim().isEmpty()) return "";
                ClientStore st = Data.get(MeetingsActivity.this);
                int r = CallPopup.findClientRow(MeetingsActivity.this, name.trim());
                if (r >= 0 && r < st.rows.size()) { String p = st.firstPhone(r); if (p != null && !p.isEmpty()) return ClientStore.pretty(p); }
                VoiceContact.Hit h = VoiceContact.people(MeetingsActivity.this).get(name.trim());
                return h == null ? "" : ClientStore.pretty(h.phone);
            } catch (Exception e) {
                return "";
            }
        }

        /** Opens WhatsApp to the number with the text ready to send. */
        @JavascriptInterface public void wa(String phone, String text) {
            runOnUiThread(() -> {
                try {
                    startActivity(WaApp.view(Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + Uri.encode(text)))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception e) {
                    toastUi(T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"));
                }
            });
        }

        @JavascriptInterface public String myPlaces() {
            JSONArray a = new JSONArray();
            try {
                for (MyPlaces.P p : MyPlaces.list(MeetingsActivity.this))
                    a.put(new JSONObject().put("name", p.name).put("address", p.address).put("lat", p.lat).put("lng", p.lng));
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }

        @JavascriptInterface public void manageMyPlaces() {
            runOnUiThread(() -> MyPlaces.manage(MeetingsActivity.this, () -> js("window.__mm&&__mm()")));
        }

        /** A place chosen in Google Maps (Share -> On IT, or a copied link). */
        @JavascriptInterface public void pickGoogle() {
            runOnUiThread(() -> Geo.gmapsPlace(MeetingsActivity.this, (n, addr, la, lo) -> {
                try {
                    JSONObject o = new JSONObject().put("name", n).put("address", addr).put("lat", la).put("lng", lo);
                    js("window.__gp&&__gp(" + o + ")");
                } catch (Exception ignored) { Err.log(ignored); }
            }));
        }

        @JavascriptInterface public void listen() {
            runOnUiThread(() -> {
                try {
                    Intent i = ListenActivity.intent(MeetingsActivity.this, T.t("\u05D0\u05DE\u05D5\u05E8: \u05E2\u05DD \u05DE\u05D9, \u05DE\u05EA\u05D9, \u05D0\u05D9\u05E4\u05D4 \u05D5\u05D1\u05E7\u05E9\u05E8 \u05DC\u05DE\u05D4"));
                    startActivityForResult(i, REQ_VOICE);
                } catch (Exception e) {
                    toastUi(T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D3\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF"));
                    js("window.__vo&&__vo(null)");
                }
            });
        }

        /** The clipboard's text (copied from WhatsApp: long-press a message, Copy). */
        @JavascriptInterface public String clip() {
            try {
                android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) return "";
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(MeetingsActivity.this);
                return t == null ? "" : t.toString();
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface public String when(String text) {
            try {
                HebrewWhen.Parsed p = HebrewWhen.parse(text);
                return new JSONObject().put("when", p.when).put("rest", p.rest).put("holiday", p.holiday).put("iso", p.holidayIso).toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface public void aiMeeting(String json) {
            try {
                JSONObject r = new JSONObject(json);
                Map<String, Object> m = new HashMap<>();
                m.put("kind", "meeting");
                m.put("text", r.optString("text"));
                m.put("now", r.optString("now"));
                m.put("items", r.optString("items"));
                m.put("lang", T.lang());
                m.put("by", Cloud.user().getUid());
                m.put("at", System.currentTimeMillis());
                Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                    final ListenerRegistration[] l = new ListenerRegistration[1];
                    l[0] = ref.addSnapshotListener((d, e) -> {
                        if (d == null || d.getString("status") == null) return;
                        if (l[0] != null) l[0].remove();
                        Object out;
                        if ("error".equals(d.getString("status"))) out = "{\"error\":" + JSONObject.quote(String.valueOf(d.getString("error"))) + "}";
                        else out = JSONObject.wrap(d.get("meeting"));
                        js("window.__am&&__am(" + out + ")");
                    });
                }).addOnFailureListener(e -> js("window.__am&&__am({error:'failed'})"));
            } catch (Exception e) {
                js("window.__am&&__am({error:'failed'})");
            }
        }

        @JavascriptInterface public boolean aiAuto() { return "ai".equals(Market.mode(MeetingsActivity.this)); }

        @JavascriptInterface public String clients() {
            JSONArray a = new JSONArray();
            try {
                ClientStore s = Data.get(MeetingsActivity.this);
                java.util.TreeSet<String> names = new java.util.TreeSet<>();
                for (int r = 0; r < s.rows.size(); r++) { String n = s.name(r); if (n != null && !n.trim().isEmpty()) names.add(n.trim()); }
                for (String n : names) a.put(n);
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }

        @JavascriptInterface public String users() {
            JSONArray a = new JSONArray();
            try {
                for (String[] u : Sync.users(MeetingsActivity.this))
                    a.put(new JSONObject().put("id", u[0]).put("name", u[1].isEmpty() ? u[2] : u[1]));
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }

        @JavascriptInterface public void locate() {
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 71);
                    js("window.__loc&&__loc(null)");
                    return;
                }
                try {
                    LocationServices.getFusedLocationProviderClient(MeetingsActivity.this).getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                            .addOnSuccessListener(l -> js(l == null ? "window.__loc&&__loc(null)" : "window.__loc&&__loc(" + l.getLatitude() + "," + l.getLongitude() + ")"))
                            .addOnFailureListener(e -> js("window.__loc&&__loc(null)"));
                } catch (SecurityException e) {
                    js("window.__loc&&__loc(null)");
                }
            });
        }

        /** A client's name -> his saved place or the address in the client list; an address -> coordinates
         *  (the phone's geocoder, then OpenStreetMap's). */
        @JavascriptInterface public void geocode(final String addr0) {
            new Thread(() -> {
                String addr = addr0 == null ? "" : addr0.trim();
                double[] ll = Geo.findCoords(addr);
                if (ll == null) {
                    try {
                        Place.P pl = Place.get(MeetingsActivity.this, addr);
                        if (pl != null && pl.has()) ll = new double[]{pl.lat, pl.lng};
                    } catch (Exception ignored) { Err.log(ignored); }
                }
                if (ll == null) {
                    String a = clientAddress(addr);
                    if (!a.isEmpty()) { addr = a; ll = Geo.findCoords(a); }
                }
                if (ll == null) {
                    try {
                        List<Address> r = new Geocoder(MeetingsActivity.this, new Locale("he", "IL")).getFromLocationName(addr, 1);
                        if (r != null && !r.isEmpty()) ll = new double[]{r.get(0).getLatitude(), r.get(0).getLongitude()};
                    } catch (Exception ignored) { Err.log(ignored); }
                }
                if (ll == null) ll = nominatim(addr);
                js(ll == null ? "window.__geo&&__geo(null)" : "window.__geo&&__geo(" + ll[0] + "," + ll[1] + ")");
            }).start();
        }

        /** Coordinates -> "street number, town" (the phone's geocoder, then OpenStreetMap's). */
        @JavascriptInterface public void reverse(final double lat, final double lng) {
            new Thread(() -> {
                String out = "";
                try {
                    List<Address> r = new Geocoder(MeetingsActivity.this, new Locale(T.lang(), "IL")).getFromLocation(lat, lng, 1);
                    if (r != null && !r.isEmpty()) {
                        Address ad = r.get(0);
                        String street = ad.getThoroughfare() == null ? "" : ad.getThoroughfare() + (ad.getSubThoroughfare() == null ? "" : " " + ad.getSubThoroughfare());
                        String town = ad.getLocality() == null ? "" : ad.getLocality();
                        out = (street + (street.isEmpty() || town.isEmpty() ? "" : ", ") + town).trim();
                        if (out.isEmpty() && ad.getAddressLine(0) != null) out = ad.getAddressLine(0);
                    }
                } catch (Exception ignored) { Err.log(ignored); }
                if (out.isEmpty()) {
                    try {
                        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://nominatim.openstreetmap.org/reverse?format=json&zoom=18&accept-language=" + T.lang()
                                + "&lat=" + lat + "&lon=" + lng).openConnection();
                        c.setConnectTimeout(10000);
                        c.setReadTimeout(15000);
                        c.setRequestProperty("User-Agent", "OnIT-app/1.0 (Android)");
                        JSONObject j = new JSONObject(new String(ClientStore.readAll(c.getInputStream()), StandardCharsets.UTF_8));
                        c.disconnect();
                        JSONObject a = j.optJSONObject("address");
                        if (a != null) {
                            String street = a.optString("road") + (a.optString("house_number").isEmpty() ? "" : " " + a.optString("house_number"));
                            String town = !a.optString("city").isEmpty() ? a.optString("city") : !a.optString("town").isEmpty() ? a.optString("town") : a.optString("village");
                            out = (street.trim() + (street.trim().isEmpty() || town.isEmpty() ? "" : ", ") + town).trim();
                        }
                    } catch (Exception ignored) { Err.log(ignored); }
                }
                js("window.__rv&&__rv(" + JSONObject.quote(out) + ")");
            }).start();
        }

        /** The address columns of a client's row in the list ("" when the name is not a client). */
        private String clientAddress(String name) {
            try {
                ClientStore st = Data.get(MeetingsActivity.this);
                for (int r = 0; r < st.rows.size(); r++) {
                    String n = st.name(r);
                    if (n == null || !n.trim().equalsIgnoreCase(name)) continue;
                    StringBuilder sb = new StringBuilder();
                    List<String> row = st.rows.get(r);
                    for (int i = 0; i < st.headers.size() && i < row.size(); i++) {
                        String h = st.headers.get(i).toLowerCase(Locale.ROOT), v = row.get(i) == null ? "" : row.get(i).trim();
                        if (v.isEmpty()) continue;
                        if (h.contains("\u05DB\u05EA\u05D5\u05D1\u05EA") || h.contains("address") || h.contains("\u05E8\u05D7\u05D5\u05D1") || h.contains("\u05D9\u05E9\u05D5\u05D1") || h.contains("\u05D9\u05D9\u05E9\u05D5\u05D1") || h.contains("\u05E2\u05D9\u05E8") || h.contains("\u05DE\u05D9\u05E7\u05D5\u05DD"))
                            sb.append(sb.length() == 0 ? "" : ", ").append(v);
                    }
                    return sb.toString();
                }
            } catch (Exception ignored) { Err.log(ignored); }
            return "";
        }

        private double[] nominatim(String q) {
            if (q == null || q.isEmpty()) return null;
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=il&q=" + Uri.encode(q)).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "OnIT-app/1.0 (Android)");
                if (c.getResponseCode() != 200) return null;
                JSONArray a = new JSONArray(new String(ClientStore.readAll(c.getInputStream()), StandardCharsets.UTF_8));
                c.disconnect();
                if (a.length() == 0) return null;
                return new double[]{a.getJSONObject(0).getDouble("lat"), a.getJSONObject(0).getDouble("lon")};
            } catch (Exception e) {
                return null;
            }
        }

        /** Google Maps places nearby, through the server (the key stays there); answers {places:[...]} or {error}. */
        @JavascriptInterface public void places(String json) {
            try {
                JSONObject r = new JSONObject(json);
                Map<String, Object> m = new HashMap<>();
                m.put("kind", "places");
                m.put("text", r.optString("text"));
                m.put("type", r.optString("type"));
                m.put("lat", r.optDouble("lat"));
                m.put("lng", r.optDouble("lng"));
                m.put("radius", r.optInt("radius"));
                m.put("lang", T.lang());
                if (!r.optString("q").isEmpty()) m.put("q", r.optString("q"));
                if (!r.optString("osm").isEmpty()) m.put("osm", r.optString("osm"));
                m.put("by", Cloud.user().getUid());
                m.put("at", System.currentTimeMillis());
                Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                    final ListenerRegistration[] l = new ListenerRegistration[1];
                    l[0] = ref.addSnapshotListener((d, e) -> {
                        if (d == null || d.getString("status") == null) return;
                        if (l[0] != null) l[0].remove();
                        JSONObject out = new JSONObject();
                        try {
                            if ("error".equals(d.getString("status"))) out.put("error", d.getString("error"));
                            else { out.put("places", JSONObject.wrap(d.get("places"))); out.put("source", String.valueOf(d.getString("source"))); }
                        } catch (Exception ignored) { Err.log(ignored); }
                        js("window.__pl&&__pl(" + out + ")");
                    });
                }).addOnFailureListener(e -> js("window.__pl&&__pl({error:'failed'})"));
            } catch (Exception e) {
                js("window.__pl&&__pl({error:'failed'})");
            }
        }

        /** Driving time with traffic, through the server (Google Routes, else OSRM): {sec, m, src} or {error}. */
        @JavascriptInterface public void eta(String json) {
            try {
                JSONObject r = new JSONObject(json);
                Map<String, Object> m = new HashMap<>();
                m.put("kind", "eta");
                m.put("text", r.optString("to"));
                m.put("lat", r.optDouble("lat"));
                m.put("lng", r.optDouble("lng"));
                m.put("tlat", r.optDouble("tlat", 0));
                m.put("tlng", r.optDouble("tlng", 0));
                m.put("by", Cloud.user().getUid());
                m.put("at", System.currentTimeMillis());
                Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                    final ListenerRegistration[] l = new ListenerRegistration[1];
                    l[0] = ref.addSnapshotListener((d, e) -> {
                        if (d == null || d.getString("status") == null) return;
                        if (l[0] != null) l[0].remove();
                        JSONObject out = new JSONObject();
                        try {
                            if ("error".equals(d.getString("status"))) out.put("error", d.getString("error"));
                            else {
                                Number sec = (Number) d.get("sec"), mm = (Number) d.get("m");
                                out.put("sec", sec == null ? 0 : sec.longValue());
                                out.put("m", mm == null ? 0 : mm.longValue());
                                out.put("src", String.valueOf(d.getString("source")));
                            }
                        } catch (Exception ignored) { Err.log(ignored); }
                        js("window.__eta&&__eta(" + out + ")");
                    });
                }).addOnFailureListener(e -> js("window.__eta&&__eta({error:'failed'})"));
            } catch (Exception e) {
                js("window.__eta&&__eta({error:'failed'})");
            }
        }

        /** The AI recommendation goes through the same server function as the supplier search (kind "venue"). */
        @JavascriptInterface public void aiVenue(String json) {
            try {
                JSONObject r = new JSONObject(json);
                Map<String, Object> m = new HashMap<>();
                m.put("kind", "venue");
                m.put("text", r.optString("text"));
                m.put("type", r.optString("type"));
                m.put("area", r.optString("area"));
                m.put("cands", r.optString("cands"));
                m.put("lang", T.lang());
                m.put("by", Cloud.user().getUid());
                m.put("at", System.currentTimeMillis());
                Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                    final ListenerRegistration[] l = new ListenerRegistration[1];
                    l[0] = ref.addSnapshotListener((d, e) -> {
                        if (d == null || d.getString("status") == null) return;
                        if (l[0] != null) l[0].remove();
                        JSONObject out = new JSONObject();
                        try {
                            if ("error".equals(d.getString("status"))) out.put("error", d.getString("error"));
                            else out.put("picks", JSONObject.wrap(d.get("picks")));
                        } catch (Exception ignored) { Err.log(ignored); }
                        js("window.__ai&&__ai(" + out + ")");
                    });
                }).addOnFailureListener(e -> js("window.__ai&&__ai({error:'failed'})"));
            } catch (Exception e) {
                js("window.__ai&&__ai({error:'failed'})");
            }
        }
    }

    // ------------------------------------------------------------------ storage + phone calendar copy

    static final class Store {
        private static JSONObject cache;

        private static File file(Context c) { return new File(c.getFilesDir(), "meetings.json"); }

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
            try { HubWidget.updateAll(c); } catch (Throwable ignored) { Err.log(ignored); }
            try {
                JSONObject p = new JSONObject(json);
                map(c).put(p.getString("id"), p);
                write(c);
                push(p);
                phone(c, p);
            } catch (Exception ignored) { Err.log(ignored); }
        }

        static synchronized void remove(Context c, String id) {
            try {
                JSONObject p = new JSONObject().put("id", id).put("deleted", true).put("updated", System.currentTimeMillis());
                map(c).put(id, p);
                write(c);
                push(p);
                phone(c, p);
            } catch (Exception ignored) { Err.log(ignored); }
        }

        private static boolean cloud() { return Cloud.user() != null && !Cloud.org().isEmpty(); }

        private static void push(JSONObject p) {
            if (!cloud() || (p != null && p.optBoolean("priv"))) return;   // a private meeting (e.g. an invitation of mine) stays on this phone
            try { Cloud.col("meetings").document(p.getString("id")).set(ProjectsActivity.Store.toMap(p)); } catch (Throwable ignored) { Err.log(ignored); }
        }

        static ListenerRegistration listen(final Context c, final Runnable changed) {
            if (!cloud()) return null;
            try {
                return Cloud.col("meetings").addSnapshotListener((qs, e) -> {
                    if (qs == null) return;
                    boolean any = false;
                    Set<String> seen = new HashSet<>();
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
                                try { m.put(d.getId(), remote); any = true; phone(c, remote); } catch (Exception ignored) { Err.log(ignored); }
                            } else if (lu > ru) push(local);
                        }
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

        /** Copies the meeting into the phone's calendar (mine only: I made it or I take part), with its reminder. */
        static void phone(Context c, JSONObject p) {
            MeetLeave.schedule(c, p);
            if (p.optLong("calEv") > 0) return;   // came from the phone's calendar (an invitation): it is there already
            if (p.optBoolean("extCopy")) return;   // made from an event of another calendar (Outlook...): it lives there
            if (p.optBoolean("noCal")) return;     // asked: in On IT only, not in the phone's calendar
            try {
                if (c.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) return;
                String id = p.optString("id");
                String key = "cal_meet_" + id;
                long ev = CallLogger.prefs(c).getLong(key, 0);
                ContentResolver cr = c.getContentResolver();
                boolean mine = !cloud() || Cloud.user().getUid().equals(p.optString("by"));
                JSONArray who = p.optJSONArray("who");
                if (!mine && who != null && cloud())
                    for (int i = 0; i < who.length(); i++) if (Cloud.user().getUid().equals(who.optJSONObject(i).optString("id"))) mine = true;
                String multiKey = key + "#c";
                if (p.optBoolean("deleted") || !mine) {
                    if (ev > 0) cr.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ev), null, null);
                    for (String x : CallLogger.prefs(c).getString(multiKey, "").split(",")) {
                        String[] cv = x.split(":");
                        if (cv.length == 2) try { cr.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, Long.parseLong(cv[1])), null, null); } catch (Exception ignored) { Err.log(ignored); }
                    }
                    CallLogger.prefs(c).edit().remove(key).remove(multiKey).apply();
                    return;
                }
                ContentValues v = new ContentValues();
                v.put(CalendarContract.Events.TITLE, "\uD83D\uDCC5 " + p.optString("title"));
                v.put(CalendarContract.Events.DTSTART, p.optLong("start"));
                v.put(CalendarContract.Events.DTEND, p.optLong("end"));
                v.put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
                String loc = (p.optString("place") + (p.optString("address").isEmpty() || p.optString("address").equals(p.optString("place")) ? "" : ", " + p.optString("address"))).trim();
                if (loc.startsWith(",")) loc = loc.substring(1).trim();
                v.put(CalendarContract.Events.EVENT_LOCATION, loc);
                StringBuilder desc = new StringBuilder();
                if (!p.optString("client").isEmpty()) desc.append(T.t("\u05DC\u05E7\u05D5\u05D7: ")).append(p.optString("client")).append("\n");
                if (!p.optString("guests").isEmpty()) desc.append(T.t("\u05DE\u05E9\u05EA\u05EA\u05E4\u05D9\u05DD: ")).append(p.optString("guests")).append("\n");
                desc.append(p.optString("notes")).append("\n\nOn IT");
                v.put(CalendarContract.Events.DESCRIPTION, desc.toString().trim());
                v.put(CalendarContract.Events.HAS_ALARM, p.optInt("remind") > 0 ? 1 : 0);
                if (CallLogger.prefs(c).contains(CalSync.PUSH)) {   // several chosen calendars
                    if (ev > 0) { cr.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ev), null, null); CallLogger.prefs(c).edit().remove(key).apply(); }
                    java.util.Map<Long, Long> had = new java.util.HashMap<>();
                    for (String x : CallLogger.prefs(c).getString(multiKey, "").split(",")) {
                        String[] cv = x.split(":");
                        if (cv.length == 2) try { had.put(Long.parseLong(cv[0]), Long.parseLong(cv[1])); } catch (Exception ignored) { Err.log(ignored); }
                    }
                    List<Long> targets = CalSync.pushTargets(c);
                    StringBuilder now = new StringBuilder();
                    for (Long cal : had.keySet()) if (!targets.contains(cal)) cr.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, had.get(cal)), null, null);
                    for (Long cal : targets) {
                        long e = had.containsKey(cal) ? had.get(cal) : 0;
                        if (e > 0 && cr.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e), v, null, null) > 0) {
                            cr.delete(CalendarContract.Reminders.CONTENT_URI, CalendarContract.Reminders.EVENT_ID + "=?", new String[]{String.valueOf(e)});
                        } else {
                            ContentValues v2 = new ContentValues(v);
                            v2.put(CalendarContract.Events.CALENDAR_ID, cal);
                            Uri u = null;
                            try { u = cr.insert(CalendarContract.Events.CONTENT_URI, v2); } catch (Exception ignored) { Err.log(ignored); }
                            if (u == null) continue;
                            e = ContentUris.parseId(u);
                        }
                        now.append(now.length() > 0 ? "," : "").append(cal).append(":").append(e);
                        if (p.optInt("remind") > 0) {
                            ContentValues r = new ContentValues();
                            r.put(CalendarContract.Reminders.EVENT_ID, e);
                            r.put(CalendarContract.Reminders.MINUTES, p.optInt("remind"));
                            r.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT);
                            cr.insert(CalendarContract.Reminders.CONTENT_URI, r);
                        }
                    }
                    CallLogger.prefs(c).edit().putString(multiKey, now.toString()).apply();
                    return;
                }
                if (ev > 0 && cr.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ev), v, null, null) > 0) {
                    cr.delete(CalendarContract.Reminders.CONTENT_URI, CalendarContract.Reminders.EVENT_ID + "=?", new String[]{String.valueOf(ev)});
                } else {
                    long calId = CallLogger.prefs(c).getLong(CallLogger.KEY_CAL_ID, 0);
                    if (calId < 0) return;   // the user turned the calendar copy off
                    if (calId == 0) calId = CallLogger.defaultCalendar(c);
                    if (calId <= 0) return;
                    v.put(CalendarContract.Events.CALENDAR_ID, calId);
                    Uri u = cr.insert(CalendarContract.Events.CONTENT_URI, v);
                    if (u == null) return;
                    ev = ContentUris.parseId(u);
                    CallLogger.prefs(c).edit().putLong(key, ev).apply();
                }
                if (p.optInt("remind") > 0) {
                    ContentValues r = new ContentValues();
                    r.put(CalendarContract.Reminders.EVENT_ID, ev);
                    r.put(CalendarContract.Reminders.MINUTES, p.optInt("remind"));
                    r.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT);
                    cr.insert(CalendarContract.Reminders.CONTENT_URI, r);
                }
            } catch (Exception ignored) { Err.log(ignored); }
        }
    }
}
