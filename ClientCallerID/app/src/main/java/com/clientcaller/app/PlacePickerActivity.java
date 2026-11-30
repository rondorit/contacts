package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.Locale;

/** Tap on a map / aerial photo to set the client's exact location. */
public class PlacePickerActivity extends Activity {

    private double lat, lng;
    /** Several points (task reminders): tap adds, tap on a point removes. */
    private boolean multi;
    private final java.util.List<double[]> pts = new java.util.ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        multi = getIntent().getBooleanExtra("multi", false);
        lat = getIntent().getDoubleExtra("lat", 0);
        lng = getIntent().getDoubleExtra("lng", 0);
        setTitle("\uD83D\uDCCD " + getIntent().getStringExtra("client"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        WebView web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setGeolocationEnabled(false);
        web.addJavascriptInterface(this, "App");
        boolean has = lat != 0 || lng != 0;
        String start = has ? String.format(Locale.US, "[%f,%f],18", lat, lng) : "[32.25,34.95],9";
        String page = "<!DOCTYPE html><html dir='" + (T.rtl() ? "rtl" : "ltr") + "'><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css'>"
                + "<script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script>"
                + "<style>html,body,#m{height:100%;margin:0;font-family:sans-serif}#h{position:absolute;top:8px;right:8px;left:60px;z-index:999;"
                + "background:#fffe;border-radius:10px;padding:8px 10px;font-size:14px}#s{display:flex;gap:6px;margin-top:6px}#s input{flex:1;padding:6px;font-size:14px}</style></head>"
                + T.t("<body><div id='m'></div><div id='h'>\u05D4\u05E7\u05E9 \u05E2\u05DC \u05D4\u05D1\u05D9\u05EA \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D2\u05D3\u05D9\u05DC \u05D5\u05DC\u05E2\u05D1\u05D5\u05E8 \u05DC\u05EA\u05E6\u05DC\u05D5\u05DD \u05D0\u05D5\u05D5\u05D9\u05E8.<div id='s'><input id='q' placeholder='\u05D7\u05D9\u05E4\u05D5\u05E9 \u05D9\u05D9\u05E9\u05D5\u05D1 (\u05DC\u05DE\u05E9\u05DC: \u05DE\u05E6\u05E8)'><button onclick='go()'>\u05D7\u05E4\u05E9</button></div></div><script>")
                + "var sat=L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}',{maxZoom:19,attribution:'Esri'});"
                + "var osm=L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'&copy; OpenStreetMap'});"
                + "var map=L.map('m',{layers:[" + (has ? "sat" : "osm") + "]}).setView(" + start + ");"
                + T.t("L.control.layers({'\u05DE\u05E4\u05D4':osm,'\u05EA\u05E6\u05DC\u05D5\u05DD \u05D0\u05D5\u05D5\u05D9\u05E8':sat},null,{position:'bottomleft'}).addTo(map);")
                + (multi ? "var mks=[];function add(ll){var m=L.marker(ll).addTo(map);m.bindTooltip(String(mks.length+1),{permanent:true,direction:'top'});"
                    + "mks.push(m);App.add(ll.lat,ll.lng);m.on('click',function(){var i=mks.indexOf(m);map.removeLayer(m);mks.splice(i,1);App.del(i);"
                    + "mks.forEach(function(x,j){x.setTooltipContent(String(j+1));});});}"
                    + "map.on('click',function(e){add(e.latlng);});" : "")
                + "var mk=null;function put(ll){if(mk)mk.setLatLng(ll);else mk=L.marker(ll,{draggable:true}).addTo(map).on('dragend',function(e){App.pick(e.target.getLatLng().lat,e.target.getLatLng().lng);});App.pick(ll.lat,ll.lng);}"
                + (has ? "put(L.latLng(" + lat + "," + lng + "));" : "")
                + (multi ? "" : "map.on('click',function(e){put(e.latlng);if(map.getZoom()<17)map.setView(e.latlng,18);});")
                + "function go(){var q=document.getElementById('q').value;if(!q)return;fetch('https://nominatim.openstreetmap.org/search?format=json&countrycodes=il&limit=1&q='+encodeURIComponent(q))"
                + T.t(".then(function(r){return r.json()}).then(function(a){if(a.length){map.setView([a[0].lat,a[0].lon],16);map.removeLayer(osm);sat.addTo(map);}else alert('\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0');});}")
                + (multi ? "document.getElementById('h').firstChild.nodeValue='" + T.t("\u05D4\u05E7\u05E9 \u05E2\u05DC \u05D4\u05DE\u05E4\u05D4 \u05DB\u05D3\u05D9 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA (\u05D0\u05E4\u05E9\u05E8 \u05DB\u05DE\u05D4). \u05D4\u05E7\u05E9\u05D4 \u05E2\u05DC \u05E0\u05E7\u05D5\u05D3\u05D4 \u05DE\u05E1\u05D9\u05E8\u05D4 \u05D0\u05D5\u05EA\u05D4.") + "';" : "")
                + "</script></body></html>";
        web.loadDataWithBaseURL("https://rondorit.github.io/contacts/", page, "text/html", "utf-8", null);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        Button save = new Button(this);
        save.setText(T.t("\u2714 \u05E9\u05DE\u05D5\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD"));
        save.setTextSize(18);
        save.setOnClickListener(v -> {
            if (multi) {
                if (pts.isEmpty()) { Toast.makeText(this, T.t("\u05D4\u05E7\u05E9 \u05E2\u05DC \u05D4\u05DE\u05E4\u05D4 \u05DB\u05D3\u05D9 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DE\u05E7\u05D5\u05DD"), Toast.LENGTH_SHORT).show(); return; }
                double[] la = new double[pts.size()], lo = new double[pts.size()];
                for (int i = 0; i < pts.size(); i++) { la[i] = pts.get(i)[0]; lo[i] = pts.get(i)[1]; }
                setResult(RESULT_OK, new Intent().putExtra("lats", la).putExtra("lngs", lo));
                finish();
                return;
            }
            if (lat == 0 && lng == 0) { Toast.makeText(this, T.t("\u05D4\u05E7\u05E9 \u05E2\u05DC \u05D4\u05DE\u05E4\u05D4 \u05DC\u05D1\u05D7\u05D9\u05E8\u05EA \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD"), Toast.LENGTH_SHORT).show(); return; }
            setResult(RESULT_OK, new Intent().putExtra("lat", lat).putExtra("lng", lng));
            finish();
        });
        root.addView(save);
        setContentView(root);
    }

    @JavascriptInterface
    public void add(double la, double ln) {
        pts.add(new double[]{la, ln});
    }

    @JavascriptInterface
    public void del(int i) {
        if (i >= 0 && i < pts.size()) pts.remove(i);
    }

    @JavascriptInterface
    public void pick(double la, double ln) {
        lat = la;
        lng = ln;
    }
}
