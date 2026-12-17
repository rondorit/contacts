package com.clientcaller.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A client's exact location (GPS pin) + arrival directions - for places without a street address
 * (kibbutz, moshav, industrial area). Navigation, team messages, the cloud and arrival detection
 * use the pin instead of the address.
 */
final class Place {
    static final int REQ_PICK = 4711, REQ_PERM = 4712;
    private static final Pattern COORDS = Pattern.compile("^\\s*(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})\\s*$");

    static final class P {
        String client = "", note = "";
        double lat, lng;
        boolean has() { return lat != 0 || lng != 0; }
        String coords() { return String.format(Locale.US, "%.6f,%.6f", lat, lng); }
    }

    private Place() { }

    // ------------------------------------------------------------------ storage (tickets.db v14)
    static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS places (client TEXT PRIMARY KEY, lat REAL, lng REAL, note TEXT, updated INTEGER)");
    }

    private static String key(String client) { return client == null ? "" : client.trim().toLowerCase(Locale.ROOT); }

    /** Photos of the place (entrance, house) in the app's photo folder: p<hash>_... (included in the backup). */
    static String photoPrefix(String client) { return "p" + Integer.toHexString(key(client).hashCode()); }

    // ------------------------------------------------------------------ the client's own fields: T.t("\u05DB\u05EA\u05D5\u05D1\u05EA") + T.t("\u05EA\u05D9\u05D0\u05D5\u05E8")
    static final String COL_ADDRESS = "\u05DB\u05EA\u05D5\u05D1\u05EA", COL_DESC = "\u05EA\u05D9\u05D0\u05D5\u05E8";

    /** Row of this client in the client list (by name), or -1. */
    static int row(Context c, String client) {
        if (client == null || client.trim().isEmpty()) return -1;
        ClientStore s = Data.get(c);
        for (int r = 0; r < s.rows.size(); r++) if (client.trim().equalsIgnoreCase(s.name(r).trim())) return r;
        return -1;
    }

    private static int descCol(ClientStore s, boolean create) {
        for (int i = 0; i < s.headers.size(); i++) if (s.headers.get(i).contains(COL_DESC)) return i;
        return create ? s.ensureColumn(COL_DESC) : -1;
    }

    private static String cell(ClientStore s, int r, int col) {
        if (col < 0 || r < 0 || r >= s.rows.size()) return "";
        java.util.List<String> row = s.rows.get(r);
        return col < row.size() && row.get(col) != null ? row.get(col).trim() : "";
    }

    /** Writes the pin into the client's T.t("\u05DB\u05EA\u05D5\u05D1\u05EA") field and the arrival note into T.t("\u05EA\u05D9\u05D0\u05D5\u05E8"). */
    private static void writeRow(Context c, P p) {
        int r = row(c, p.client);
        if (r < 0) return;
        ClientStore s = Data.get(c);
        int ac = Nav.column(c, s);
        if (ac < 0) ac = s.ensureColumn(COL_ADDRESS);
        int dc = descCol(s, true);
        ac = Nav.column(c, s) >= 0 ? Nav.column(c, s) : ac;
        String old = cell(s, r, ac);
        String note = p.note;
        // a real street address that is being replaced is kept in the description
        if (!old.isEmpty() && !isCoords(old) && p.has() && note.isEmpty() && cell(s, r, dc).isEmpty()) note = old;
        s.setCell(r, ac, p.has() ? p.coords() : (isCoords(old) ? "" : old));
        if (!note.equals(cell(s, r, dc))) s.setCell(r, dc, note);
        try { Data.saveEdits(c); } catch (Exception ignored) { Err.log(ignored); }
        CallLogger.prefs(c).edit().putLong("place_changed", System.currentTimeMillis()).apply();
    }

    /** The client sent his location by link (or a technician saved it): store + tell the user where. */
    static void savedFromOutside(Context c, P p, String by) {
        save(c, p);
        int r = row(c, p.client);
        android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
        nm.createNotificationChannel(new android.app.NotificationChannel("places", T.t("\u05DE\u05D9\u05E7\u05D5\u05DE\u05D9 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), android.app.NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = r >= 0 ? new Intent(c, DetailActivity.class).putExtra(DetailActivity.EXTRA_ROW, r) : new Intent(c, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int nid = 740000 + Math.abs(p.client.hashCode() % 50000);
        nm.notify(nid, new android.app.Notification.Builder(c, "places")
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle(T.t("\uD83D\uDCCD \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E9\u05DC ") + p.client + T.t(" \u05E0\u05E9\u05DE\u05E8"))
                .setContentText((r >= 0 ? T.t("\u05D1\u05E9\u05D3\u05D4 \"\u05DB\u05EA\u05D5\u05D1\u05EA\"") : T.t("\u05DC\u05E7\u05D5\u05D7 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05D1\u05E8\u05E9\u05D9\u05DE\u05D4 \u2013 \u05E0\u05E9\u05DE\u05E8 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4")) + (p.note.isEmpty() ? "" : " \u2022 " + p.note))
                .setStyle(new android.app.Notification.BigTextStyle().bigText(by + "\n" + (r >= 0 ? T.t("\u05DB\u05EA\u05D5\u05D1\u05EA: ") + p.coords() : "")
                        + (p.note.isEmpty() ? "" : T.t("\n\u05EA\u05D9\u05D0\u05D5\u05E8: ") + p.note)))
                .setContentIntent(android.app.PendingIntent.getActivity(c, nid, open,
                        android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .build());
    }

    static P get(Context c, String client) {
        P p = new P();
        p.client = client == null ? "" : client.trim();
        if (p.client.isEmpty()) return p;
        int r = row(c, p.client);
        if (r >= 0) {
            ClientStore s = Data.get(c);
            double[] xy = coords(cell(s, r, Nav.column(c, s)));
            if (xy != null) {
                p.lat = xy[0];
                p.lng = xy[1];
                p.note = cell(s, r, descCol(s, false));
                return p;
            }
        }
        try (Cursor k = TicketDb.get(c).getReadableDatabase().query("places", null, "client=?", new String[]{key(client)}, null, null, null)) {
            if (k.moveToFirst()) {
                p.lat = k.getDouble(k.getColumnIndexOrThrow("lat"));
                p.lng = k.getDouble(k.getColumnIndexOrThrow("lng"));
                String n = k.getString(k.getColumnIndexOrThrow("note"));
                p.note = n == null ? "" : n;
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return p;
    }

    static void save(Context c, P p) {
        ContentValues v = new ContentValues();
        v.put("client", key(p.client));
        v.put("lat", p.lat);
        v.put("lng", p.lng);
        v.put("note", p.note);
        v.put("updated", System.currentTimeMillis());
        TicketDb.get(c).getWritableDatabase().insertWithOnConflict("places", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        writeRow(c, p);
    }

    static void clear(Context c, String client) {
        TicketDb.get(c).getWritableDatabase().delete("places", "client=?", new String[]{key(client)});
        P empty = new P();
        empty.client = client;
        int r = row(c, client);
        if (r >= 0) {
            ClientStore s = Data.get(c);
            int ac = Nav.column(c, s);
            if (ac >= 0 && isCoords(cell(s, r, ac))) { s.setCell(r, ac, ""); try { Data.saveEdits(c); } catch (Exception ignored) { Err.log(ignored); } }
        }
    }

    // ------------------------------------------------------------------ "lat,lng" strings
    static boolean isCoords(String s) { return s != null && COORDS.matcher(s).matches(); }

    static double[] coords(String s) {
        Matcher m = s == null ? null : COORDS.matcher(s);
        return m != null && m.matches() ? new double[]{Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))} : null;
    }

    /** Waze link for an address or a "lat,lng" pin. */
    static String wazeLink(String target) {
        return isCoords(target) ? "https://waze.com/ul?ll=" + target.replace(" ", "") + "&navigate=yes"
                : "https://waze.com/ul?q=" + android.net.Uri.encode(target) + "&navigate=yes";
    }

    // ------------------------------------------------------------------ reading a location out of a link / text
    /** Google Maps / Waze / Apple Maps / plain "lat,lng"; short links are followed. Runs network: call off the UI thread. */
    static double[] parse(String text) {
        if (text == null) return null;
        String t = text.trim();
        for (int hop = 0; hop < 5; hop++) {
            double[] r = parseOnce(t);
            if (r != null) return r;
            Matcher u = Pattern.compile("https?://\\S+").matcher(t);
            if (!u.find()) return null;
            String next = follow(u.group());
            if (next == null || next.equals(u.group())) return null;
            t = next;
        }
        return null;
    }

    private static double[] parseOnce(String t) {
        String d = "(-?\\d{1,2}\\.\\d{3,})(?:,|%2C)\\s*\\+?(-?\\d{1,3}\\.\\d{3,})";
        String[] pats = {"!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)", "@" + d, "[?&](?:q|ll|query|destination|daddr|center)=(?:loc:)?" + d, "geo:" + d, "^\\s*" + d + "\\s*$"};
        for (String p : pats) {
            Matcher m = Pattern.compile(p).matcher(t);
            if (m.find()) return ok(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)));
        }
        Matcher w = Pattern.compile("waze\\.com/ul/h([0-9b-hjkmnp-z]{6,})").matcher(t);   // Waze share = geohash
        if (w.find()) return geohash(w.group(1));
        return null;
    }

    private static double[] ok(double lat, double lng) {
        return Math.abs(lat) <= 90 && Math.abs(lng) <= 180 && !(lat == 0 && lng == 0) ? new double[]{lat, lng} : null;
    }

    private static String follow(String url) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(8000);
            h.setReadTimeout(8000);
            h.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)");
            String loc = h.getHeaderField("Location");
            h.disconnect();
            return loc;
        } catch (Exception e) {
            return null;
        }
    }

    private static double[] geohash(String g) {
        String base = "0123456789bcdefghjkmnpqrstuvwxyz";
        double[] lat = {-90, 90}, lng = {-180, 180};
        boolean even = true;
        for (char ch : g.toCharArray()) {
            int cd = base.indexOf(ch);
            if (cd < 0) return null;
            for (int mask = 16; mask > 0; mask >>= 1) {
                double[] r = even ? lng : lat;
                double mid = (r[0] + r[1]) / 2;
                if ((cd & mask) != 0) r[0] = mid; else r[1] = mid;
                even = !even;
            }
        }
        return ok((lat[0] + lat[1]) / 2, (lng[0] + lng[1]) / 2);
    }

    // ------------------------------------------------------------------ client card section
    static void show(final Activity a, final LinearLayout box, final String client) {
        box.removeAllViews();
        final P p = get(a, client);
        // pins saved before 9.9 lived only in the app: copy them into the client's fields once
        if (p.has() && row(a, client) >= 0) {
            ClientStore s0 = Data.get(a);
            if (!isCoords(cell(s0, row(a, client), Nav.column(a, s0)))) writeRow(a, p);
        }
        box.addView(Ui.sectionTitle(a, T.t("\uD83D\uDCCD \u05DE\u05D9\u05E7\u05D5\u05DD \u05D4\u05DC\u05E7\u05D5\u05D7")));
        LinearLayout card = Ui.card(a);
        if (p.has()) {
            card.addView(Ui.text(a, T.t("\uD83D\uDCCC \u05E0\u05E9\u05DE\u05E8 \u05D1\u05E9\u05D3\u05D4 \"\u05DB\u05EA\u05D5\u05D1\u05EA\"") + (p.note.isEmpty() ? "" : "\n\uD83D\uDCDD " + p.note), 15, Ui.TEXT, false));
            LinearLayout nav = new LinearLayout(a);
            nav.addView(btn(a, "\uD83D\uDE97 Waze", v -> Nav.waze(a, p.coords())), new LinearLayout.LayoutParams(0, -2, 1f));
            nav.addView(btn(a, T.t("\uD83D\uDDFA\uFE0F \u05DE\u05E4\u05D5\u05EA"), v -> Nav.maps(a, p.coords())), new LinearLayout.LayoutParams(0, -2, 1f));
            nav.addView(btn(a, T.t("\uD83D\uDCE4 \u05E9\u05EA\u05E3"), v -> share(a, p)), new LinearLayout.LayoutParams(0, -2, 1f));
            card.addView(nav);
        } else {
            card.addView(Ui.text(a, T.t("\u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05D3\u05D5\u05D9\u05E7\u05EA? \u05E9\u05D5\u05DE\u05E8\u05D9\u05DD \u05E0\u05E7\u05D5\u05D3\u05EA GPS \u05D5\u05EA\u05D9\u05D0\u05D5\u05E8 \u2013 \u05D4\u05D8\u05DB\u05E0\u05D0\u05D9 \u05D9\u05E0\u05D5\u05D5\u05D8 \u05D9\u05E9\u05E8 \u05DC\u05D1\u05D9\u05EA."), 14, Ui.MUTED, false));
        }
        card.addView(btn(a, p.has() ? T.t("\uD83D\uDCAC \u05D1\u05E7\u05E9 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DE\u05D9\u05E7\u05D5\u05DD \u05DE\u05E2\u05D5\u05D3\u05DB\u05DF \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4") : T.t("\uD83D\uDCAC \u05D1\u05E7\u05E9 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), v -> ask(a, client)));
        java.util.List<java.io.File> pics = Media.photos(a, photoPrefix(client));
        if (!pics.isEmpty()) {
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
            LinearLayout strip = new LinearLayout(a);
            for (final java.io.File f : pics) {
                android.widget.ImageView iv = new android.widget.ImageView(a);
                iv.setImageBitmap(Media.thumb(f, 220));
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                iv.setOnClickListener(x -> Media.view(a, f));
                iv.setOnLongClickListener(x -> {
                    new AlertDialog.Builder(a).setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05D4\u05EA\u05DE\u05D5\u05E0\u05D4?"))
                            .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d2, w2) -> { f.delete(); show(a, box, client); })
                            .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
                    return true;
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 96), Ui.dp(a, 96));
                lp.setMargins(0, Ui.dp(a, 8), Ui.dp(a, 6), 0);
                strip.addView(iv, lp);
            }
            hs.addView(strip);
            card.addView(hs);
        }
        LinearLayout ph = new LinearLayout(a);
        ph.addView(btn(a, T.t("\uD83D\uDCF7 \u05E6\u05DC\u05DD \u05D0\u05EA \u05D4\u05DE\u05E7\u05D5\u05DD"), v -> Media.takePhoto(a, photoPrefix(client))), new LinearLayout.LayoutParams(0, -2, 1f));
        ph.addView(btn(a, T.t("\uD83D\uDDBC\uFE0F \u05DE\u05D4\u05D2\u05DC\u05E8\u05D9\u05D4"), v -> Media.pickPhotos(a, photoPrefix(client))), new LinearLayout.LayoutParams(0, -2, 1f));
        ph.addView(btn(a, T.t("\uD83D\uDCC4 \u05E1\u05E8\u05D5\u05E7"), v -> Media.scan(a, photoPrefix(client))), new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(ph);
        TextView set = Ui.text(a, p.has() ? T.t("\u270F\uFE0F \u05E9\u05D9\u05E0\u05D5\u05D9 \u05DE\u05D9\u05E7\u05D5\u05DD / \u05EA\u05D9\u05D0\u05D5\u05E8") : T.t("\u2795 \u05D4\u05D5\u05E1\u05E3 \u05DE\u05D9\u05E7\u05D5\u05DD"), 15, Ui.PRIMARY, true);
        set.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 6));
        set.setOnClickListener(v -> menu(a, box, client));
        card.addView(set);
        box.addView(card);
    }

    private static Button btn(Activity a, String t, android.view.View.OnClickListener l) {
        Button b = new Button(a);
        b.setAllCaps(false);
        b.setText(t);
        b.setOnClickListener(l);
        return b;
    }

    /** Saves a photo the client sent with his location (base64 JPEG). */
    static void savePhoto(Context c, String client, String b64, long at) {
        try {
            byte[] bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
            java.io.File f = new java.io.File(Media.dir(c), photoPrefix(client) + "_" + at + "_c.jpg");
            try (java.io.FileOutputStream os = new java.io.FileOutputStream(f)) { os.write(bytes); }
        } catch (Exception ignored) { Err.log(ignored); }
    }

    private static void share(Activity a, P p) {
        String msg = p.client + "\n" + (p.note.isEmpty() ? "" : p.note + "\n") + T.t("\u05E0\u05D9\u05D5\u05D5\u05D8: ") + wazeLink(p.coords())
                + "\nGoogle Maps: https://maps.google.com/?q=" + p.coords();
        a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), T.t("\u05E9\u05D9\u05EA\u05D5\u05E3 \u05DE\u05D9\u05E7\u05D5\u05DD")));
    }

    static void menu(final Activity a, final LinearLayout box, final String client) {
        final P p = get(a, client);
        String[] o = p.has()
                ? new String[]{T.t("\uD83D\uDCCD \u05D0\u05E0\u05D9 \u05E0\u05DE\u05E6\u05D0 \u05DB\u05D0\u05DF \u05E2\u05DB\u05E9\u05D9\u05D5"), T.t("\uD83D\uDDFA\uFE0F \u05D1\u05D7\u05D9\u05E8\u05D4 \u05E2\u05DC \u05DE\u05E4\u05D4 / \u05EA\u05E6\u05DC\u05D5\u05DD \u05D0\u05D5\u05D5\u05D9\u05E8"), T.t("\uD83D\uDD17 \u05D4\u05D3\u05D1\u05E7\u05EA \u05E7\u05D9\u05E9\u05D5\u05E8 (Google Maps / Waze)"), T.t("\uD83D\uDCDD \u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD"), T.t("\uD83D\uDCAC \u05D1\u05E7\u05E9 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), T.t("\uD83D\uDDD1 \u05DE\u05D7\u05D9\u05E7\u05EA \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD")}
                : new String[]{T.t("\uD83D\uDCCD \u05D0\u05E0\u05D9 \u05E0\u05DE\u05E6\u05D0 \u05DB\u05D0\u05DF \u05E2\u05DB\u05E9\u05D9\u05D5"), T.t("\uD83D\uDDFA\uFE0F \u05D1\u05D7\u05D9\u05E8\u05D4 \u05E2\u05DC \u05DE\u05E4\u05D4 / \u05EA\u05E6\u05DC\u05D5\u05DD \u05D0\u05D5\u05D5\u05D9\u05E8"), T.t("\uD83D\uDD17 \u05D4\u05D3\u05D1\u05E7\u05EA \u05E7\u05D9\u05E9\u05D5\u05E8 (Google Maps / Waze)"), T.t("\uD83D\uDCDD \u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD"), T.t("\uD83D\uDCAC \u05D1\u05E7\u05E9 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")};
        new AlertDialog.Builder(a).setTitle(T.t("\u05DE\u05D9\u05E7\u05D5\u05DD: ") + client).setItems(o, (d, w) -> {
            if (w == 0) here(a, box, client);
            else if (w == 1) {
                pendingBox = box;
                pendingClient = client;
                Intent i = new Intent(a, PlacePickerActivity.class).putExtra("client", client);
                if (p.has()) i.putExtra("lat", p.lat).putExtra("lng", p.lng);
                a.startActivityForResult(i, REQ_PICK);
            } else if (w == 2) paste(a, box, client);
            else if (w == 3) note(a, box, client);
            else if (w == 4) ask(a, client);
            else { clear(a, client); if (a instanceof DetailActivity) a.recreate(); else show(a, box, client); }
        }).show();
    }

    /** WhatsApp the client a link; he taps "send my location" (+ optional description) and it is saved automatically. */
    static void ask(final Activity a, final String client) {
        String phone = "";
        int r = row(a, client);
        if (r < 0) r = CallPopup.findClientRow(a, client);
        if (r >= 0) phone = Data.get(a).firstPhone(r);
        String url = Sync.locationRequestLink(client, phone);
        if (url == null) { Toast.makeText(a, T.t("\u05D3\u05D5\u05E8\u05E9 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF (\u2601\uFE0F \u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA)"), Toast.LENGTH_LONG).show(); return; }
        String prevLang = T.begin(T.ofClient(a, client, phone));
        String msg;
        try {
            msg = T.t("\u05E9\u05DC\u05D5\u05DD ") + client + T.t(", \u05DB\u05D3\u05D9 \u05E9\u05D4\u05D8\u05DB\u05E0\u05D0\u05D9 \u05D9\u05D2\u05D9\u05E2 \u05D0\u05DC\u05D9\u05DA \u05D1\u05D3\u05D9\u05D5\u05E7 \u2013 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC\u05E0\u05D5 \u05D0\u05EA \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05D7\u05EA (\u05DB\u05D3\u05D0\u05D9 \u05DB\u05E9\u05D0\u05EA\u05D4 \u05D1\u05D1\u05D9\u05EA).\n\u05D0\u05E4\u05E9\u05E8 \u05D2\u05DD \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05EA\u05D9\u05D0\u05D5\u05E8 \u05E7\u05E6\u05E8 (\u05E9\u05DB\u05D5\u05E0\u05D4, \u05DE\u05E1\u05E4\u05E8 \u05D1\u05D9\u05EA, \u05D0\u05D9\u05DA \u05E0\u05DB\u05E0\u05E1\u05D9\u05DD) \u05D5\u05EA\u05DE\u05D5\u05E0\u05D4 \u05E9\u05DC \u05D4\u05DB\u05E0\u05D9\u05E1\u05D4.\n") + url;
        } finally {
            T.end(prevLang);
        }
        if (phone != null && !phone.isEmpty())
            a.startActivity(WaApp.view(android.net.Uri.parse("https://wa.me/" + DetailActivity.whatsAppNumber(phone) + "?text=" + android.net.Uri.encode(msg))));
        else a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), T.t("\u05E9\u05DC\u05D9\u05D7\u05D4")));
        Toast.makeText(a, T.t("\u05DB\u05E9\u05D4\u05DC\u05E7\u05D5\u05D7 \u05D9\u05E9\u05DC\u05D7 \u2013 \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05D9\u05D9\u05E9\u05DE\u05E8 \u05D1\u05E9\u05D3\u05D4 \"\u05DB\u05EA\u05D5\u05D1\u05EA\" \u05D5\u05D4\u05EA\u05D9\u05D0\u05D5\u05E8 \u05D1\u05E9\u05D3\u05D4 \"\u05EA\u05D9\u05D0\u05D5\u05E8\""), Toast.LENGTH_LONG).show();
    }

    private static LinearLayout pendingBox;
    private static String pendingClient;

    /** From the activity's onActivityResult. */
    static void onResult(Activity a, int req, int res, Intent data) {
        if (req != REQ_PICK || res != Activity.RESULT_OK || data == null || pendingClient == null) return;
        P p = get(a, pendingClient);
        p.lat = data.getDoubleExtra("lat", 0);
        p.lng = data.getDoubleExtra("lng", 0);
        save(a, p);
        Toast.makeText(a, T.t("\uD83D\uDCCC \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E0\u05E9\u05DE\u05E8"), Toast.LENGTH_SHORT).show();
        if (pendingBox != null) show(a, pendingBox, pendingClient);
        note(a, pendingBox, pendingClient);
    }

    private static void here(final Activity a, final LinearLayout box, final String client) {
        if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_PERM);
            Toast.makeText(a, T.t("\u05D0\u05E9\u05E8 \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD \u05D5\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(a, T.t("\u05DE\u05D0\u05EA\u05E8 \u05DE\u05D9\u05E7\u05D5\u05DD\u2026"), Toast.LENGTH_SHORT).show();
        try {
            LocationServices.getFusedLocationProviderClient(a).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    .addOnSuccessListener(l -> {
                        if (l == null) { Toast.makeText(a, T.t("\u05DC\u05D0 \u05D4\u05EA\u05E7\u05D1\u05DC \u05DE\u05D9\u05E7\u05D5\u05DD \u2013 \u05E0\u05E1\u05D4 \u05D1\u05D7\u05D5\u05E5"), Toast.LENGTH_LONG).show(); return; }
                        P p = get(a, client);
                        p.lat = l.getLatitude();
                        p.lng = l.getLongitude();
                        save(a, p);
                        Toast.makeText(a, T.t("\uD83D\uDCCC \u05E0\u05E9\u05DE\u05E8 (\u05D3\u05D9\u05D5\u05E7 \u05DB-") + Math.round(l.getAccuracy()) + T.t(" \u05DE')"), Toast.LENGTH_LONG).show();
                        show(a, box, client);
                        note(a, box, client);
                    })
                    .addOnFailureListener(e -> Toast.makeText(a, T.t("\u05E9\u05D2\u05D9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD: ") + e.getMessage(), Toast.LENGTH_LONG).show());
        } catch (SecurityException e) {
            Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05EA \u05DE\u05D9\u05E7\u05D5\u05DD"), Toast.LENGTH_SHORT).show();
        }
    }

    private static void paste(final Activity a, final LinearLayout box, final String client) {
        final EditText e = new EditText(a);
        e.setHint(T.t("\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE-Google Maps / Waze, \u05D0\u05D5 32.4381,34.9512"));
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(a);
                if (t != null && (t.toString().contains("http") || isCoords(t.toString()))) e.setText(t);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        Ui.styleField(e);
        LinearLayout lay = new LinearLayout(a);
        int pd = Ui.dp(a, 20);
        lay.setPadding(pd, Ui.dp(a, 8), pd, 0);
        lay.addView(e, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(a).setTitle(T.t("\uD83D\uDD17 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05DE\u05D9\u05E7\u05D5\u05DD"))
                .setMessage(T.t("\u05D1-Google Maps: \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u05E2\u05DC \u05D4\u05D1\u05D9\u05EA \u2190 \u05E9\u05D9\u05EA\u05D5\u05E3 \u2190 \u05D4\u05E2\u05EA\u05E7\u05D4. \u05D2\u05DD \u05DC\u05E7\u05D5\u05D7 \u05D9\u05DB\u05D5\u05DC \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DC\u05DA \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DB\u05D6\u05D4."))
                .setView(lay)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    final String txt = e.getText().toString();
                    new Thread(() -> {
                        final double[] r = parse(txt);
                        a.runOnUiThread(() -> {
                            if (r == null) { Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DE\u05D9\u05E7\u05D5\u05DD \u05D1\u05E7\u05D9\u05E9\u05D5\u05E8"), Toast.LENGTH_LONG).show(); return; }
                            P p = get(a, client);
                            p.lat = r[0];
                            p.lng = r[1];
                            save(a, p);
                            Toast.makeText(a, T.t("\uD83D\uDCCC \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD \u05E0\u05E9\u05DE\u05E8 \u05D1\u05E9\u05D3\u05D4 \"\u05DB\u05EA\u05D5\u05D1\u05EA\""), Toast.LENGTH_SHORT).show();
                            show(a, box, client);
                            note(a, box, client);
                        });
                    }).start();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    static void note(final Activity a, final LinearLayout box, final String client) {
        final P p = get(a, client);
        final EditText e = new EditText(a);
        e.setHint(T.t("\u05DC\u05DE\u05E9\u05DC: \u05E9\u05DB\u05D5\u05E0\u05EA \u05D4\u05D2\u05E4\u05DF, \u05D1\u05D9\u05EA 42, \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DE\u05D4\u05E9\u05D1\u05D9\u05DC \u05DC\u05D9\u05D3 \u05D4\u05DE\u05DB\u05D1\u05E1\u05D4, \u05D3\u05DC\u05EA \u05D9\u05E8\u05D5\u05E7\u05D4"));
        e.setText(p.note);
        e.setMinLines(2);
        Ui.styleField(e);
        LinearLayout lay = new LinearLayout(a);
        int pd = Ui.dp(a, 20);
        lay.setPadding(pd, Ui.dp(a, 8), pd, 0);
        lay.addView(e, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(a).setTitle(T.t("\uD83D\uDCDD \u05EA\u05D9\u05D0\u05D5\u05E8 \u05D4\u05DE\u05D9\u05E7\u05D5\u05DD"))
                .setView(lay)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    P q = get(a, client);
                    q.note = e.getText().toString().trim();
                    save(a, q);
                    Toast.makeText(a, T.t("\u2714 \u05E0\u05E9\u05DE\u05E8 \u05D1\u05E9\u05D3\u05D4 \"\u05EA\u05D9\u05D0\u05D5\u05E8\""), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(T.t("\u05D3\u05DC\u05D2"), null)
                .setOnDismissListener(d -> {
                    // show the new T.t("\u05DB\u05EA\u05D5\u05D1\u05EA") / T.t("\u05EA\u05D9\u05D0\u05D5\u05E8") values in the client card
                    if (a instanceof DetailActivity) a.recreate();
                    else if (box != null) show(a, box, client);
                })
                .show();
    }
}
