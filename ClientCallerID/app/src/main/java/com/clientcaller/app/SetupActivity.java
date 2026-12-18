package com.clientcaller.app;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;

/**
 * \uD83E\uDDED The setup guide with checklists (organization / monitoring agent / client / technician): the shared web module
 * (assets/setup.js) in a WebView. Managers in the team cloud keep the ticks in orgs/{org}/setup; otherwise on this phone.
 * Extras: "kind" + "item" open a list at one item (from the smart search).
 */
public class SetupActivity extends Activity {
    private WebView web;
    private ListenerRegistration reg;
    private boolean cloud;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.applyWindow(this);
        cloud = Sync.on() && Sync.admin();
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setBackgroundColor(Theme.CANVAS);
        web.setWebChromeClient(new WebChromeClient());
        WebLinks.attach(this, web);
        web.addJavascriptInterface(new Bridge(), "App");
        setContentView(web);
        String kind = getIntent().getStringExtra("kind"), item = getIntent().getStringExtra("item");
        String html = "<!DOCTYPE html><html dir=\"rtl\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1,viewport-fit=cover\">"
                + "<style>:root{--bg:" + css(Theme.CANVAS) + ";--surface:" + css(Theme.SURFACE) + ";--line:" + css(Theme.HAIRLINE)
                + ";--text:" + css(Theme.TEXT_PRIMARY) + ";--muted:" + css(Theme.TEXT_SECONDARY) + ";--mint:" + css(Theme.MINT) + ";--red:" + css(Theme.DANGER) + "}"
                + "html,body{margin:0;background:var(--bg);color:var(--text);font-family:sans-serif;font-size:15px}#m{padding:12px 10px 40px}a{color:var(--mint)}</style></head><body><div id=\"m\"></div>"
                + "<script src=\"setup.js\"></script><script>"
                + "SETUP.init({canSave:true,me:App.me(),save:function(r){App.save(JSON.stringify(r))},remove:function(id){App.remove(id)},"
                + "names:function(k){return JSON.parse(App.names(k))},share:function(t){App.share(t)},openUrl:function(u){App.openUrl(u)},tr:function(s){return App.t(s)}});"
                + "SETUP.setData(JSON.parse(App.local()));SETUP.render(document.getElementById('m'));"
                + (kind != null ? "setTimeout(function(){SETUP.open(" + JSONObject.quote(kind) + "," + JSONObject.quote(item == null ? "" : item) + ")},200);" : "")
                + "</script></body></html>";
        web.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null);
        if (cloud) reg = Cloud.col("setup").addSnapshotListener((s, e) -> {
            if (s == null) return;
            JSONArray a = new JSONArray();
            for (DocumentSnapshot d : s.getDocuments()) {
                try { JSONObject o = toJson(d.getData()); o.put("id", d.getId()); a.put(o); } catch (Exception ignored) { Err.log(ignored); }
            }
            js("SETUP.setData(" + a + ")");
        });
    }

    @SuppressWarnings("unchecked")
    private static JSONObject toJson(Map<String, Object> m) throws Exception {
        JSONObject o = new JSONObject();
        if (m == null) return o;
        for (Map.Entry<String, Object> e : m.entrySet()) {
            Object v = e.getValue();
            o.put(e.getKey(), v instanceof Map ? toJson((Map<String, Object>) v) : v);
        }
        return o;
    }
    @SuppressWarnings("unchecked")
    private static Map<String, Object> toMap(JSONObject o) throws Exception {
        Map<String, Object> m = new java.util.HashMap<>();
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next(); Object v = o.get(k);
            m.put(k, v instanceof JSONObject ? toMap((JSONObject) v) : v == JSONObject.NULL ? null : v);
        }
        return m;
    }

    private static String css(int c) { return String.format("#%06X", c & 0xFFFFFF); }
    private void js(String code) { runOnUiThread(() -> { if (web != null) web.evaluateJavascript(code, null); }); }
    private android.content.SharedPreferences sp() { return getSharedPreferences("setup", Context.MODE_PRIVATE); }

    @Override
    protected void onDestroy() {
        if (reg != null) reg.remove();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        web.evaluateJavascript("window.SETUP?SETUP.back():false", r -> { if (!"true".equals(r)) finish(); });
    }

    private final class Bridge {
        @JavascriptInterface public String me() { try { String n = Sync.myName(); return n == null ? "" : n; } catch (Exception e) { return ""; } }
        @JavascriptInterface public String t(String s) { return T.t(s); }
        /** Without the team cloud: the lists kept on this phone. */
        @JavascriptInterface public String local() { return cloud ? "[]" : sp().getString("all", "[]"); }
        @JavascriptInterface public void save(String json) {
            try {
                JSONObject r = new JSONObject(json);
                if (cloud) { Cloud.col("setup").document(r.getString("id")).set(toMap(r)); return; }
                JSONArray a = new JSONArray(sp().getString("all", "[]")), out = new JSONArray();
                for (int i = 0; i < a.length(); i++) if (!r.getString("id").equals(a.getJSONObject(i).optString("id"))) out.put(a.getJSONObject(i));
                out.put(r);
                sp().edit().putString("all", out.toString()).apply();
            } catch (Exception ignored) { Err.log(ignored); }
        }
        @JavascriptInterface public void remove(String id) {
            if (cloud) { Cloud.col("setup").document(id).delete(); return; }
            try {
                JSONArray a = new JSONArray(sp().getString("all", "[]")), out = new JSONArray();
                for (int i = 0; i < a.length(); i++) if (!id.equals(a.getJSONObject(i).optString("id"))) out.put(a.getJSONObject(i));
                sp().edit().putString("all", out.toString()).apply();
            } catch (Exception ignored) { Err.log(ignored); }
        }
        /** Suggestions for a new list: clients (the client list), team members, monitoring agents. */
        @JavascriptInterface public String names(String kind) {
            JSONArray a = new JSONArray();
            try {
                if ("client".equals(kind)) {
                    ClientStore st = Data.get(SetupActivity.this);
                    for (int r = 0; r < st.rows.size() && a.length() < 3000; r++) { String n = st.name(r); if (n != null && !n.trim().isEmpty()) a.put(n.trim()); }
                } else if ("tech".equals(kind) && Sync.on()) {
                    for (String[] u : Sync.users(SetupActivity.this)) a.put(u[1].isEmpty() ? u[2] : u[1]);
                }
            } catch (Exception ignored) { Err.log(ignored); }
            return a.toString();
        }
        @JavascriptInterface public void share(String text) { runOnUiThread(() -> WebLinks.share(SetupActivity.this, text)); }
        @JavascriptInterface public void openUrl(String url) { runOnUiThread(() -> WebLinks.open(SetupActivity.this, url)); }
    }
}
