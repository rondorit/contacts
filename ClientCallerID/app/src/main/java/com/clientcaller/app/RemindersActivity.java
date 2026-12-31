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
    private static final int REQ_VOICE = 82, REQ_SOUND = 83;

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
                + "<script src=\"projects.js\"></script><script src=\"calendar.js\"></script><script src=\"recipes.js\"></script><script src=\"reminders.js\"></script><script>"
                + "REM.init({save:function(r){App.save(JSON.stringify(r))},remove:function(id){App.remove(id)},meId:App.meId(),me:App.me(),"
                + "users:function(){return JSON.parse(App.users())},hub:function(){return JSON.parse(App.hub())},open:function(x){App.open(x.kind,String(x.id))},"
                + "myPlaces:function(){return JSON.parse(App.myPlaces())},findPlace:function(q,cb){window.__fp=cb;App.findPlace(q)},share:function(t){App.share(t)},aiRecipe:function(q,cb){window.__rc=cb;App.aiRecipe(q)},aiRemind:function(r,cb){window.__ar=cb;App.aiRemind(JSON.stringify(r))},clip:function(cb){cb(App.clip())},lang:App.lang(),openUrl:function(u){App.openUrl(u)},links:function(k){return JSON.parse(App.links(k))},openLink:function(l){App.openLink(JSON.stringify(l))},client:function(t){return JSON.parse(App.client(t))},dfltClient:function(){return JSON.parse(App.dflt())},listen:function(cb){window.__vo=cb;App.listen()},when:function(t){return JSON.parse(App.when(t))},"
                + "taskItems:function(l){return JSON.parse(App.taskItems(JSON.stringify(l)))},setTaskItems:function(l,i){return App.setTaskItems(JSON.stringify(l),JSON.stringify(i))},"
                + "pickTrig:function(c,p,cb){window.__tg=cb;App.pickTrig(c||'',p||'')},pickPlace:function(c,cb){window.__pp=cb;App.pickPlace(c||'')},alertSettings:function(){App.alertSettings()},tr:function(s){return App.t(s)},back:function(){App.close()}});"
                + (Modules.on(this, Modules.LISTS) ? "" : "REM.noLists(true);")   // \uD83E\uDDFE the lists module is closed: no lists tab, no list commands
                + "REM.setReminders(JSON.parse(App.all()));REM.render(document.getElementById('m'));"
                + (getIntent().getBooleanExtra("voice", false) ? "setTimeout(function(){REM.voice()},300);" : "")
                + (getIntent().hasExtra("chat") ? "setTimeout(function(){REM.fromChat(" + JSONObject.quote(getIntent().getStringExtra("chat")) + ")},300);" : "")
                + (getIntent().hasExtra("list_for") ? "setTimeout(function(){REM.listFor(" + getIntent().getStringExtra("list_for") + ");__back()},300);" : "")
                + (getIntent().hasExtra("open_rem") ? "setTimeout(function(){REM.openId(" + JSONObject.quote(getIntent().getStringExtra("open_rem")) + ");__back()},300);" : "")
                // opened from a project / task / ticket for its list: back there when the list is closed
                + "function __back(){var t=setInterval(function(){if(!document.querySelector('.pm-ov')){clearInterval(t);App.close()}},400)}"
                + (getIntent().hasExtra("say") ? "setTimeout(function(){var t=" + JSONObject.quote(getIntent().getStringExtra("say")) + ";if(!REM.listCommand(t))REM.newReminder({text:t})},300);" : "")
                + (getIntent().hasExtra("recipe") ? "setTimeout(function(){REM.recipe(" + JSONObject.quote(getIntent().getStringExtra("recipe")) + ")},300);" : "")
                + (getIntent().getBooleanExtra("new_list", false) ? "setTimeout(function(){REM.newList()},300);" : "")
                + (getIntent().getBooleanExtra("new_rem", false) ? "setTimeout(function(){REM.newReminder({})},300);" : "")
                + (getIntent().hasExtra("rem_new") ? "setTimeout(function(){REM.newFor(" + getIntent().getStringExtra("rem_new") + ")},300);" : "")
                + "</script></body></html>";
        web.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null);
    }

    /** The lists of a project ("project", id) / task / ticket: choose one, or a new list already attached to it. */
    static void listFor(android.app.Activity a, String kind, String id, long lid, String cid, String title, String client) {
        try {
            org.json.JSONObject l = new org.json.JSONObject().put("kind", kind).put("id", id == null ? "" : id).put("lid", lid > 0 ? String.valueOf(lid) : "")
                    .put("cid", cid == null ? "" : cid).put("title", title == null ? "" : title).put("client", client == null ? "" : client);
            a.startActivity(new Intent(a, RemindersActivity.class).putExtra("list_for", l.toString()));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    /** Opens one reminder / list. */
    static void openId(android.app.Activity a, String id) {
        a.startActivity(new Intent(a, RemindersActivity.class).putExtra("open_rem", id));
    }

    /** Lists attached to a project / task / ticket (by any of its ids). */
    static java.util.List<JSONObject> listsFor(android.content.Context c, String kind, String... ids) {
        java.util.List<JSONObject> out = new java.util.ArrayList<>();
        try {
            org.json.JSONArray a = Reminders.all(c);
            for (int i = 0; i < a.length(); i++) {
                JSONObject r = a.getJSONObject(i), l = r.optJSONObject("link");
                if (r.optBoolean("deleted") || r.optJSONArray("items") == null || l == null || !kind.equals(l.optString("kind"))) continue;
                for (String id : ids)
                    if (id != null && !id.isEmpty() && (id.equals(l.optString("id")) || id.equals(l.optString("lid")) || id.equals(l.optString("cid")))) { out.add(r); break; }
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return out;
    }

    /** A new reminder linked to a ticket ("ticket") / task ("task"), opened from its screen. */
    static void newFor(android.app.Activity a, String kind, long lid, String cid, String title, String client, String phone) {
        newFor(a, kind, lid, cid, title, client, phone, "");
    }

    /** The same, with the reminder's text already filled (e.g. a note of the ticket). */
    static void newFor(android.app.Activity a, String kind, long lid, String cid, String title, String client, String phone, String text) {
        try {
            org.json.JSONObject l = new org.json.JSONObject().put("kind", kind).put("lid", String.valueOf(lid)).put("cid", cid == null ? "" : cid)
                    .put("title", title).put("client", client == null ? "" : client);
            org.json.JSONObject pre = new org.json.JSONObject().put("text", text == null ? "" : text).put("link", l).put("client", client == null ? "" : client).put("phone", phone == null ? "" : phone);
            a.startActivity(new Intent(a, RemindersActivity.class).putExtra("rem_new", pre.toString()));
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static String css(int c) { return String.format("#%06X", c & 0xFFFFFF); }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.evaluateJavascript("window.REM&&REM.setReminders(JSON.parse(App.all()))", null);
        Geo.resume(this);   // back from Google Maps with the reminder's place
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
        if (Geo.onMapResult(this, req, res, data)) return;   // the place(s) tapped on the map
        if (req == REQ_SOUND) {
            if (res != RESULT_OK || data == null) return;
            android.net.Uri u = data.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            setSound(u == null ? "" : u.toString());
            return;
        }
        if (req != REQ_VOICE) return;
        ArrayList<String> r = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        String text = r == null || r.isEmpty() ? null : r.get(0);
        js("window.__vo&&__vo(" + (text == null ? "null" : JSONObject.quote(text)) + ")");
    }

    // ------------------------------------------------------------------ the reminders' notifications: nag, sound

    private void setSound(String uri) {
        CallLogger.prefs(this).edit().putString("rem_sound", uri).apply();
        Reminders.channel(this);
        Reminders.test(this);   // to hear it at once
        alertSettings();
    }

    private String nagName(int m) { return m == 0 ? T.t("\u05DB\u05D1\u05D5\u05D9") : T.t("\u05DB\u05DC ") + m + T.t(" \u05D3\u05E7\u05D5\u05EA"); }

    /** \u2699\uFE0F in the reminders screen: how often an unhandled reminder rings again, and the reminders' own sound. */
    private void alertSettings() {
        String s = Reminders.sound(this), sn = T.t("\u05DB\u05DE\u05D5 \u05E9\u05D0\u05E8 \u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA");
        if (!s.isEmpty()) try {
            android.media.Ringtone rt = android.media.RingtoneManager.getRingtone(this, android.net.Uri.parse(s));
            sn = rt == null ? T.t("\u05E6\u05DC\u05D9\u05DC \u05E9\u05E0\u05D1\u05D7\u05E8") : rt.getTitle(this);
        } catch (Exception e) { Err.log(e); }
        String[] items = {"\u23F0 " + T.t("\u05E0\u05D5\u05D3\u05E0\u05D9\u05E7") + ": " + nagName(Reminders.nagMin(this)), "\uD83C\uDFB5 " + T.t("\u05E6\u05DC\u05D9\u05DC \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA") + ": " + sn, "\uD83D\uDD0A " + T.t("\u05D4\u05E9\u05DE\u05E2 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05DC\u05D1\u05D3\u05D9\u05E7\u05D4")};
        new android.app.AlertDialog.Builder(this).setTitle("\uD83D\uDD14 " + T.t("\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"))
                .setItems(items, (d, w) -> {
                    if (w == 0) pickNag();
                    else if (w == 1) pickSound();
                    else Reminders.test(this);
                }).setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
    }

    private void pickNag() {
        String[] names = new String[RemNag.CHOICES.length];
        int cur = 0, m = Reminders.nagMin(this);
        for (int i = 0; i < names.length; i++) { names[i] = nagName(RemNag.CHOICES[i]); if (RemNag.CHOICES[i] == m) cur = i; }
        new android.app.AlertDialog.Builder(this).setTitle("\u23F0 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05E9\u05DC\u05D0 \u05D8\u05D5\u05E4\u05DC\u05D4 \u05DE\u05E6\u05DC\u05E6\u05DC\u05EA \u05E9\u05D5\u05D1"))
                .setSingleChoiceItems(names, cur, (d, w) -> {
                    CallLogger.prefs(this).edit().putInt("rem_nag_min", RemNag.CHOICES[w]).apply();
                    d.dismiss();
                    alertSettings();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void pickSound() {
        String[] items = {"\uD83C\uDFB5 " + T.t("\u05DC\u05D1\u05D7\u05D5\u05E8 \u05E6\u05DC\u05D9\u05DC \u05DC\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA\u2026"), "\uD83D\uDD14 " + T.t("\u05DB\u05DE\u05D5 \u05E9\u05D0\u05E8 \u05D4\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA")};
        new android.app.AlertDialog.Builder(this).setTitle("\uD83C\uDFB5 " + T.t("\u05E6\u05DC\u05D9\u05DC \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"))
                .setItems(items, (d, w) -> {
                    if (w == 1) { setSound(""); return; }
                    try {
                        String s = Reminders.sound(this);
                        Intent i = new Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_NOTIFICATION | android.media.RingtoneManager.TYPE_ALARM)
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, T.t("\u05E6\u05DC\u05D9\u05DC \u05D4\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"))
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, s.isEmpty() ? null : android.net.Uri.parse(s));
                        startActivityForResult(i, REQ_SOUND);
                    } catch (Exception e) {
                        Err.log(e);
                        android.widget.Toast.makeText(this, T.t("\u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4 \u05D0\u05D9\u05DF \u05D1\u05D5\u05D7\u05E8 \u05E6\u05DC\u05D9\u05DC\u05D9\u05DD"), android.widget.Toast.LENGTH_LONG).show();
                    }
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private final class Bridge {
        @JavascriptInterface public void alertSettings() { runOnUiThread(RemindersActivity.this::alertSettings); }
        @JavascriptInterface public String all() { return Reminders.all(RemindersActivity.this).toString(); }
        /** \uD83D\uDCCD A place: on the map (one point + radius), my location, a typed address, a fixed place, Google Maps \u2013 as in a task. */
        @JavascriptInterface public void pickPlace(final String client) {
            runOnUiThread(() -> Geo.pick(RemindersActivity.this, client, (n, la, lo, rad) -> {
                String v = "null";
                try {
                    if (la != 0 || lo != 0) v = new JSONObject().put("name", n).put("lat", la).put("lng", lo).put("r", rad > 0 ? rad : 200).toString();
                } catch (Exception ignored) { Err.log(ignored); }
                js("window.__pp&&__pp(" + v + ")");
            }));
        }
        /** \u26A1 A connection condition \u2013 the same dialog as in a task (Bluetooth / Wi-Fi, connecting / leaving). */
        @JavascriptInterface public void pickTrig(final String client, final String phone) {
            runOnUiThread(() -> Triggers.choose(RemindersActivity.this, client, phone,
                    tr -> js("window.__tg&&__tg(" + JSONObject.quote(tr) + ")")));
        }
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
                if ("project".equals(kind)) {
                    org.json.JSONArray ps = ProjectsActivity.Store.all(RemindersActivity.this);
                    for (int i = 0; i < ps.length(); i++) {
                        org.json.JSONObject p = ps.getJSONObject(i);
                        if (!p.optBoolean("deleted")) a.put(new org.json.JSONObject().put("id", p.optString("id")).put("title", p.optString("name")).put("client", p.optString("client")));
                    }
                } else if ("ticket".equals(kind)) {
                    for (TicketDb.Ticket k : TicketDb.get(RemindersActivity.this).all())
                        if (k.isOpen()) a.put(new org.json.JSONObject().put("lid", String.valueOf(k.id)).put("cid", Sync.cloudDoc("t", k.id)).put("title", "#" + k.id + " " + k.title).put("client", k.clientName));
                } else {
                    for (Tasks.Task k : Tasks.all(RemindersActivity.this))
                        if (!k.isDone()) a.put(new org.json.JSONObject().put("lid", String.valueOf(k.id)).put("cid", Sync.cloudDoc("k", k.id)).put("title", k.title).put("client", k.client));
                }
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }

        @JavascriptInterface public void openLink(String json) {
            try {
                org.json.JSONObject l = new org.json.JSONObject(json);
                if ("project".equals(l.optString("kind"))) {
                    startActivity(new Intent(RemindersActivity.this, ProjectsActivity.class).putExtra("id", l.optString("id")));
                    return;
                }
                long lid = 0;
                try { lid = Long.parseLong(l.optString("lid")); } catch (Exception ignored) { Err.log(ignored); }
                if ("ticket".equals(l.optString("kind"))) {
                    if (lid <= 0 && !l.optString("cid").isEmpty()) lid = Sync.localTicket(l.optString("cid"));
                    if (lid > 0 && TicketDb.get(RemindersActivity.this).load(lid) != null)
                        startActivity(new Intent(RemindersActivity.this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, lid));
                } else if (lid > 0 && Tasks.load(RemindersActivity.this, lid) != null)
                    startActivity(new Intent(RemindersActivity.this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, lid));
            } catch (Exception ignored) { Err.log(ignored); }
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
                try { lid = Long.parseLong(l.optString("lid")); } catch (Exception ignored) { Err.log(ignored); }
                return lid > 0 ? Tasks.load(RemindersActivity.this, lid) : null;
            } catch (Exception e) {
                return null;
            }
        }

        /** A recipe from the server (Claude): orgs/{org}/aiReq {kind: "recipe"} -> recipeJson; the answer goes to window.__rc. */
        @JavascriptInterface public void aiRecipe(String q) {
            final RemindersActivity a = RemindersActivity.this;
            if (!Sync.on() || !Modules.on(a, Modules.AI) || Cloud.user() == null) { js("window.__rc&&__rc({error:'off'})"); return; }
            try {
                java.util.Map<String, Object> m = new java.util.HashMap<>();
                m.put("text", q == null ? "" : (q.length() > 200 ? q.substring(0, 200) : q));
                m.put("kind", "recipe");
                m.put("lang", T.lang());
                m.put("by", Cloud.user().getUid());
                m.put("at", System.currentTimeMillis());
                Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                    final ListenerRegistration[] reg = new ListenerRegistration[1];
                    reg[0] = ref.addSnapshotListener((d, e) -> {
                        if (d == null || d.getString("status") == null) return;
                        if (reg[0] != null) reg[0].remove();
                        String json = "error".equals(d.getString("status")) ? "{\"error\":" + JSONObject.quote(String.valueOf(d.getString("error"))) + "}"
                                : d.getString("recipeJson") == null ? "{\"error\":\"empty\"}" : d.getString("recipeJson");
                        js("window.__rc&&__rc(" + json + ")");
                    });
                }).addOnFailureListener(e -> js("window.__rc&&__rc({error:'failed'})"));
            } catch (Exception e) {
                js("window.__rc&&__rc({error:'failed'})");
            }
        }
        /** WhatsApp text -> {text, date, time, client, repeat} from the AI (server kind "remind"). */
        @JavascriptInterface public void aiRemind(String json) {
            final RemindersActivity a = RemindersActivity.this;
            if (!Sync.on() || !Modules.on(a, Modules.AI) || Cloud.user() == null) { js("window.__ar&&__ar({error:'off'})"); return; }
            try {
                JSONObject r = new JSONObject(json);
                java.util.Map<String, Object> m = new java.util.HashMap<>();
                String t = r.optString("text");
                m.put("text", t.length() > 1000 ? t.substring(t.length() - 1000) : t);
                m.put("now", r.optString("now"));
                m.put("kind", "remind");
                m.put("lang", T.lang());
                m.put("by", Cloud.user().getUid());
                m.put("at", System.currentTimeMillis());
                Cloud.col("aiReq").add(m).addOnSuccessListener(ref -> {
                    final ListenerRegistration[] reg = new ListenerRegistration[1];
                    reg[0] = ref.addSnapshotListener((d, e) -> {
                        if (d == null || d.getString("status") == null) return;
                        if (reg[0] != null) reg[0].remove();
                        String out;
                        if ("error".equals(d.getString("status"))) out = "{\"error\":" + JSONObject.quote(String.valueOf(d.getString("error"))) + "}";
                        else out = String.valueOf(JSONObject.wrap(d.get("remind")));
                        js("window.__ar&&__ar(" + out + ")");
                    });
                }).addOnFailureListener(e -> js("window.__ar&&__ar({error:'failed'})"));
            } catch (Exception e) {
                js("window.__ar&&__ar({error:'failed'})");
            }
        }
        @JavascriptInterface public String lang() { return T.lang(); }
        /** The clipboard's text (copied from WhatsApp). */
        @JavascriptInterface public String clip() {
            try {
                android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) return "";
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(RemindersActivity.this);
                return t == null ? "" : t.toString();
            } catch (Exception e) {
                return "";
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
            } catch (Exception ignored) { Err.log(ignored); }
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
                if (one != null) return o.put("name", one.name).put("phone", one.phone).put("src", src(one)).put("rest", lead.rest).toString();
                if (!lead.hits.isEmpty()) {
                    JSONArray a = new JSONArray();
                    for (VoiceContact.Hit h : lead.hits) a.put(new JSONObject().put("name", h.name).put("phone", h.phone).put("src", src(h)));
                    return o.put("opts", a).put("rest", lead.rest).toString();
                }
                // "\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05E6\u05D7\u05D9 \u05DE\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF": the person after the verb (a first name is enough). A client card is the client, as
                // before; anybody else is the person to call - the reminder stays the user's own (the default client) and carries
                // that person's number. Several people -> offered to pick from.
                VoiceContact.Lead vb = VoiceContact.afterVerb(RemindersActivity.this, text);
                VoiceContact.Hit v = vb.sure();
                if (v != null && v.client) return o.put("name", v.name).put("phone", v.phone).put("src", src(v)).put("rest", text).toString();
                if (v != null) return new JSONObject(dflt()).put("call", new JSONObject().put("name", v.name).put("phone", v.phone).put("src", src(v))).put("rest", text).toString();
                if (!vb.hits.isEmpty()) {
                    JSONArray a = new JSONArray();
                    for (VoiceContact.Hit h : vb.hits) a.put(new JSONObject().put("name", h.name).put("phone", h.phone).put("src", src(h)).put("card", h.client));
                    return new JSONObject(dflt()).put("callOpts", a).put("rest", text).toString();
                }
                VoiceContact.Lead mid = VoiceContact.anywhere(RemindersActivity.this, text);
                VoiceContact.Hit m = mid.sure();
                if (m != null) return o.put("name", m.name).put("phone", m.phone).put("src", src(m)).put("rest", text).toString();
                if (!mid.hits.isEmpty()) {
                    JSONArray a = new JSONArray();
                    for (VoiceContact.Hit h : mid.hits) a.put(new JSONObject().put("name", h.name).put("phone", h.phone).put("src", src(h)));
                    return o.put("opts", a).put("rest", text).toString();
                }
                return dflt();
            } catch (Exception e) {
                Err.log(e);
                return "{}";
            }
        }

        /** Where the number came from: "card" = the client list (Excel), "contacts" = the phone's contacts. */
        private String src(VoiceContact.Hit h) { return h.client ? "card" : "contacts"; }

        /** The default client ("\u05E8\u05D5\u05DF \u05E1\u05D5\u05DC\u05D5\u05DE\u05D5\u05DF" unless changed in Manage). */
        @JavascriptInterface public String dflt() {
            try {
                VoiceContact.Hit h = VoiceContact.defaultHit(RemindersActivity.this);
                return new JSONObject().put("name", h.name).put("phone", h.phone).put("src", "card").put("dflt", true).toString();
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
            } catch (Exception ignored) { Err.log(ignored); }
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
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }

        @JavascriptInterface public void open(String kind, String id) {
            runOnUiThread(() -> {
                try {
                    if ("ticket".equals(kind)) startActivity(new Intent(RemindersActivity.this, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, Long.parseLong(id)));
                    else if ("task".equals(kind)) startActivity(new Intent(RemindersActivity.this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, Long.parseLong(id)));
                    else if ("meeting".equals(kind)) startActivity(new Intent(RemindersActivity.this, MeetingsActivity.class));
                } catch (Exception ignored) { Err.log(ignored); }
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
