package com.clientcaller.app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A location opened from another app (WhatsApp: tap on a location) as the text the place code reads:
 *  "label\nhttps://maps.google.com/?q=lat,lng". Pure Java (unit-tested). */
final class GeoUri {
    private GeoUri() {}

    private static final Pattern LL = Pattern.compile("(-?\\d{1,2}\\.\\d+)\\s*,\\s*(-?\\d{1,3}\\.\\d+)");

    static String text(String uri) {
        if (uri == null) return null;
        String u = uri.trim();
        if (u.isEmpty()) return null;
        if (!u.regionMatches(true, 0, "geo:", 0, 4)) return u;   // an https Google Maps link: read as it is
        String path = u.substring(4), query = "";
        int qi = path.indexOf('?');
        if (qi >= 0) { query = path.substring(qi + 1); path = path.substring(0, qi); }
        String q = "";
        for (String kv : query.split("&")) if (kv.startsWith("q=")) q = decode(kv.substring(2));
        String label = "";
        Matcher lm = Pattern.compile("\\(([^)]*)\\)\\s*$").matcher(q);
        if (lm.find()) { label = lm.group(1).trim(); q = q.substring(0, lm.start()).trim(); }
        Matcher m = LL.matcher(q);
        double lat = 0, lng = 0;
        if (m.find()) { lat = Double.parseDouble(m.group(1)); lng = Double.parseDouble(m.group(2)); q = ""; }
        else {
            Matcher p = LL.matcher(path);
            if (p.find()) { lat = Double.parseDouble(p.group(1)); lng = Double.parseDouble(p.group(2)); }
        }
        if (lat != 0 || lng != 0) return (label.isEmpty() ? "" : label + "\n") + "https://maps.google.com/?q=" + m(lat) + "," + m(lng);
        if (!q.isEmpty()) return (label.isEmpty() ? q : label + "\n" + q);   // geo:0,0?q=an address
        return null;
    }

    private static String m(double d) {
        String s = String.valueOf(d);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    private static String decode(String s) {
        try { return java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8").replace('+', ' '); }
        catch (Exception e) { return s; }
    }
}
