package com.clientcaller.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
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
        if (googleOk(this)) { google(root, b); return; }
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

    // ------------------------------------------------------------------ Google Maps (when the build has a key)

    private com.google.android.gms.maps.MapView mv;
    private com.google.android.gms.maps.GoogleMap gm;
    private com.google.android.gms.maps.model.Marker mk;
    private final java.util.List<com.google.android.gms.maps.model.Marker> mks = new java.util.ArrayList<>();

    /** A Google Maps key in the app, and the Google map not switched off. */
    static boolean googleOk(android.content.Context c) {
        try {
            if (CallLogger.prefs(c).getBoolean("gmap_off", false)) return false;
            android.os.Bundle md = c.getPackageManager().getApplicationInfo(c.getPackageName(), android.content.pm.PackageManager.GET_META_DATA).metaData;
            String k = md == null ? null : md.getString("com.google.android.geo.API_KEY");
            return k != null && k.startsWith("AIza");
        } catch (Exception e) { return false; }
    }

    private void google(LinearLayout root, Bundle b) {
        final boolean has = lat != 0 || lng != 0;
        // the top bar: search a place / address, map \u2194 satellite
        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        final android.widget.EditText q = new android.widget.EditText(this);
        q.setHint(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9 \u05DB\u05EA\u05D5\u05D1\u05EA \u05D0\u05D5 \u05D9\u05D9\u05E9\u05D5\u05D1"));
        q.setSingleLine(true);
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        bar.addView(q, new LinearLayout.LayoutParams(0, -2, 1f));
        Button go = new Button(this);
        go.setText("\uD83D\uDD0D");
        bar.addView(go);
        final Button type = new Button(this);
        type.setText(has ? T.t("\u05DE\u05E4\u05D4") : T.t("\u05DC\u05D5\u05D5\u05D9\u05D9\u05DF"));
        bar.addView(type);
        root.addView(bar);
        TextView hint = Ui.text(this, multi ? T.t("\u05D4\u05E7\u05E9 \u05E2\u05DC \u05D4\u05DE\u05E4\u05D4 \u05DB\u05D3\u05D9 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DE\u05E7\u05D5\u05DE\u05D5\u05EA (\u05D0\u05E4\u05E9\u05E8 \u05DB\u05DE\u05D4). \u05D4\u05E7\u05E9\u05D4 \u05E2\u05DC \u05E1\u05D9\u05DB\u05D4 \u05DE\u05E1\u05D9\u05E8\u05D4 \u05D0\u05D5\u05EA\u05D4.")
                : T.t("\u05D4\u05E7\u05E9 \u05E2\u05DC \u05D4\u05DE\u05E7\u05D5\u05DD \u05D4\u05DE\u05D3\u05D5\u05D9\u05E7 (\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D2\u05E8\u05D5\u05E8 \u05D0\u05EA \u05D4\u05E1\u05D9\u05DB\u05D4)."), 13, Theme.TEXT_SECONDARY, false);
        hint.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 4));
        root.addView(hint);
        mv = new com.google.android.gms.maps.MapView(this, new com.google.android.gms.maps.GoogleMapOptions()
                .mapType(has ? com.google.android.gms.maps.GoogleMap.MAP_TYPE_HYBRID : com.google.android.gms.maps.GoogleMap.MAP_TYPE_NORMAL));
        mv.onCreate(b == null ? null : b.getBundle("mv"));
        root.addView(mv, new LinearLayout.LayoutParams(-1, 0, 1f));
        Button save = new Button(this);
        save.setText(T.t("\u2714 \u05E9\u05DE\u05D5\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD"));
        save.setTextSize(18);
        save.setOnClickListener(v -> done());
        root.addView(save);
        setContentView(root);
        mv.getMapAsync(m -> {
            gm = m;
            m.getUiSettings().setZoomControlsEnabled(true);
            m.getUiSettings().setMapToolbarEnabled(false);
            m.getUiSettings().setCompassEnabled(true);
            if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                try { m.setMyLocationEnabled(true); } catch (SecurityException ignored) { Err.log(ignored); }
            }
            com.google.android.gms.maps.model.LatLng start = has ? new com.google.android.gms.maps.model.LatLng(lat, lng) : new com.google.android.gms.maps.model.LatLng(32.25, 34.95);
            m.moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(start, has ? 18f : 9f));
            if (has && !multi) put(start);
            m.setOnMapClickListener(ll -> {
                if (multi) {
                    com.google.android.gms.maps.model.Marker x = m.addMarker(new com.google.android.gms.maps.model.MarkerOptions().position(ll).title(String.valueOf(mks.size() + 1)));
                    if (x != null) { mks.add(x); x.showInfoWindow(); }
                    pts.add(new double[]{ll.latitude, ll.longitude});
                    return;
                }
                put(ll);
                if (m.getCameraPosition().zoom < 17) m.animateCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(ll, 18f));
            });
            m.setOnMarkerClickListener(x -> {
                if (!multi) return false;
                int i = mks.indexOf(x);
                if (i >= 0) { mks.remove(i); pts.remove(i); x.remove(); for (int j = 0; j < mks.size(); j++) mks.get(j).setTitle(String.valueOf(j + 1)); }
                return true;
            });
            m.setOnMarkerDragListener(new com.google.android.gms.maps.GoogleMap.OnMarkerDragListener() {
                @Override public void onMarkerDragStart(com.google.android.gms.maps.model.Marker x) { }
                @Override public void onMarkerDrag(com.google.android.gms.maps.model.Marker x) { }
                @Override public void onMarkerDragEnd(com.google.android.gms.maps.model.Marker x) { lat = x.getPosition().latitude; lng = x.getPosition().longitude; }
            });
        });
        type.setOnClickListener(v -> {
            if (gm == null) return;
            boolean sat = gm.getMapType() == com.google.android.gms.maps.GoogleMap.MAP_TYPE_HYBRID;
            gm.setMapType(sat ? com.google.android.gms.maps.GoogleMap.MAP_TYPE_NORMAL : com.google.android.gms.maps.GoogleMap.MAP_TYPE_HYBRID);
            type.setText(sat ? T.t("\u05DC\u05D5\u05D5\u05D9\u05D9\u05DF") : T.t("\u05DE\u05E4\u05D4"));
        });
        final Runnable search = () -> {
            final String s = q.getText().toString().trim();
            if (s.isEmpty() || gm == null) return;
            new Thread(() -> {
                double[] ll = Geo.findCoords(s);
                if (ll == null) ll = LeaveAlert.geocode(this, s);
                final double[] r = ll;
                runOnUiThread(() -> {
                    if (r == null) { Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0"), Toast.LENGTH_SHORT).show(); return; }
                    gm.animateCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(new com.google.android.gms.maps.model.LatLng(r[0], r[1]), 17f));
                });
            }).start();
        };
        go.setOnClickListener(v -> search.run());
        // the old map (OpenStreetMap), if the Google map does not load: a long press on map/satellite
        type.setOnLongClickListener(v -> { CallLogger.prefs(this).edit().putBoolean("gmap_off", true).apply(); recreate(); return true; });
        q.setOnEditorActionListener((v, a, e) -> { search.run(); return true; });
    }

    private void put(com.google.android.gms.maps.model.LatLng ll) {
        lat = ll.latitude;
        lng = ll.longitude;
        if (mk != null) mk.setPosition(ll);
        else if (gm != null) mk = gm.addMarker(new com.google.android.gms.maps.model.MarkerOptions().position(ll).draggable(true));
    }

    private void done() {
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
    }

    @Override protected void onStart() { super.onStart(); if (mv != null) mv.onStart(); }
    @Override protected void onResume() { super.onResume(); if (mv != null) mv.onResume(); }
    @Override protected void onPause() { if (mv != null) mv.onPause(); super.onPause(); }
    @Override protected void onStop() { if (mv != null) mv.onStop(); super.onStop(); }
    @Override protected void onDestroy() { if (mv != null) mv.onDestroy(); super.onDestroy(); }
    @Override public void onLowMemory() { super.onLowMemory(); if (mv != null) mv.onLowMemory(); }
    @Override protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        if (mv != null) { Bundle x = new Bundle(); mv.onSaveInstanceState(x); o.putBundle("mv", x); }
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
