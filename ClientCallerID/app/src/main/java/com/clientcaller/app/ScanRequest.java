package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Ask a client over WhatsApp to scan the equipment's MAC address / serial number with the phone's camera
 * (web/p.html, public/{token} type "scanreq"). The answer goes into the ticket (MAC, serial, a note, the label
 * photo) or, from the client card, into the client's equipment list.
 */
final class ScanRequest {
    private ScanRequest() { }

    static final String MAC = "mac", SERIAL = "serial", BOTH = "both";

    /** ticketId > 0: for a ticket; 0: for the client's equipment list. */
    static void send(final Activity a, final long ticketId, final String client, final String phone, final String equipment) {
        if (!Sync.on()) { Toast.makeText(a, T.t("\u05D4\u05E1\u05E8\u05D9\u05E7\u05D4 \u05DE\u05E8\u05D7\u05D5\u05E7 \u05D3\u05D5\u05E8\u05E9\u05EA \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E2\u05E0\u05DF \u05D4\u05E6\u05D5\u05D5\u05EA (\u2601\uFE0F \u05E2\u05E0\u05DF \u2013 \u05E6\u05D5\u05D5\u05EA)"), Toast.LENGTH_LONG).show(); return; }
        final String[] what = {BOTH, MAC, SERIAL};
        String[] labels = {"\uD83D\uDCF7 " + T.t("\u05DB\u05EA\u05D5\u05D1\u05EA MAC \u05D5\u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9"), "\uD83D\uDD22 " + T.t("\u05DB\u05EA\u05D5\u05D1\u05EA MAC"), "\uD83C\uDFF7\uFE0F " + T.t("\u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9")};
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCF7 " + T.t("\u05D1\u05E7\u05E9\u05EA \u05E1\u05E8\u05D9\u05E7\u05D4 \u05DE\u05D4\u05DC\u05E7\u05D5\u05D7 (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)")).setItems(labels, (d, w) -> {
            String url = Sync.scanRequestLink(ticketId, client, phone, what[w], equipment);
            if (url == null) { Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05D9\u05E6\u05D5\u05E8 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DB\u05E8\u05D2\u05E2"), Toast.LENGTH_SHORT).show(); return; }
            String thing = MAC.equals(what[w]) ? T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4-MAC") : SERIAL.equals(what[w]) ? T.t("\u05D4\u05DE\u05E1\u05E4\u05E8 \u05D4\u05E1\u05D9\u05D3\u05D5\u05E8\u05D9") : T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4-MAC \u05D5\u05D4\u05DE\u05E1\u05E4\u05E8 \u05D4\u05E1\u05D9\u05D3\u05D5\u05E8\u05D9");
            String msg = T.t("\u05E9\u05DC\u05D5\u05DD") + (client == null || client.isEmpty() ? "" : " " + client) + ",\n"
                    + T.t("\u05DB\u05D3\u05D9 \u05E9\u05E0\u05D5\u05DB\u05DC \u05DC\u05D8\u05E4\u05DC, \u05E0\u05E9\u05DE\u05D7 \u05E9\u05EA\u05E1\u05E8\u05D5\u05E7 \u05D0\u05EA ") + thing + (equipment == null || equipment.isEmpty() ? "" : T.t(" \u05E9\u05DC ") + equipment)
                    + T.t(" \u2013 \u05D6\u05D4 \u05D4\u05D1\u05E8\u05E7\u05D5\u05D3 \u05E9\u05E2\u05DC \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4 \u05E9\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 (\u05D1\u05D3\u05E8\u05DA \u05DB\u05DC\u05DC \u05D1\u05D2\u05D1 \u05D0\u05D5 \u05DE\u05EA\u05D7\u05EA). \u05E4\u05D5\u05EA\u05D7\u05D9\u05DD \u05D0\u05EA \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05D5\u05DE\u05DB\u05D5\u05D5\u05E0\u05D9\u05DD \u05D0\u05EA \u05D4\u05DE\u05E6\u05DC\u05DE\u05D4:") + "\n" + url;
            String dg = phone == null ? "" : phone.replaceAll("\\D", "");
            if (dg.startsWith("0")) dg = "972" + dg.substring(1);
            try {
                if (!dg.isEmpty()) a.startActivity(WaApp.view(Uri.parse("https://wa.me/" + dg + "?text=" + Uri.encode(msg))));
                else a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), T.t("\u05E9\u05DC\u05D9\u05D7\u05D4")));
            } catch (Exception e) {
                Toast.makeText(a, e.getMessage(), Toast.LENGTH_SHORT).show();
            }
            if (ticketId > 0) TicketDb.get(a).addNote(ticketId, "\uD83D\uDCF7 " + T.t("\u05E0\u05E9\u05DC\u05D7\u05D4 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E7\u05E9\u05D4 \u05DC\u05E1\u05E8\u05D5\u05E7 ") + thing);
        }).show();
    }

    static String normMac(String s) {
        String h = s == null ? "" : s.replaceAll("[^0-9A-Fa-f]", "").toUpperCase(Locale.ROOT);
        if (h.length() != 12) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 12; i += 2) b.append(i == 0 ? "" : ":").append(h, i, i + 2);
        return b.toString();
    }

    /** From Sync's listener: the client answered. */
    static void answered(Context c, DocumentSnapshot d, long at) {
        String mac = normMac(d.getString("mac")), serial = str(d.getString("serial")).trim(), note = str(d.getString("note")).trim(), img = d.getString("img");
        String client = str(d.getString("client"));
        long ticketId = d.getLong("ticket") == null ? 0 : d.getLong("ticket");
        if (mac.isEmpty() && serial.isEmpty() && (img == null || img.isEmpty())) return;
        StringBuilder line = new StringBuilder("\uD83D\uDCF7 " + (client.isEmpty() ? T.t("\u05D4\u05DC\u05E7\u05D5\u05D7") : client) + T.t(" \u05E9\u05DC\u05D7:"));
        if (!mac.isEmpty()) line.append(" MAC ").append(mac);
        if (!serial.isEmpty()) line.append(mac.isEmpty() ? "" : " \u00B7").append(" S/N ").append(serial);
        if (!note.isEmpty()) line.append(" \u2013 ").append(note);
        if (img != null && !img.isEmpty()) line.append(T.t(" (\u05EA\u05DE\u05D5\u05E0\u05EA \u05DE\u05D3\u05D1\u05E7\u05D4)"));
        if (ticketId > 0) {
            TicketDb db = TicketDb.get(c);
            TicketDb.Ticket t = db.load(ticketId);
            if (t == null) return;
            if (!mac.isEmpty()) t.mac = mac.replace(":", "");
            if (!serial.isEmpty() && !t.equipment.contains(serial)) t.equipment = (t.equipment.isEmpty() ? "" : t.equipment + " \u00B7 ") + "S/N " + serial;
            db.save(t);
            db.addNote(ticketId, line.toString());
            java.io.File ph = savePhoto(c, "t" + ticketId, img, at);
            if (ph != null && (mac.isEmpty() || serial.isEmpty())) readPhoto(c, ph, ticketId, null);
        } else if (!client.isEmpty()) {
            Equipment.Item it = new Equipment.Item();
            it.client = client;
            it.type = str(d.getString("equip"));
            it.mac = mac;
            it.serial = serial;
            it.notes = T.t("\u05E0\u05E1\u05E8\u05E7 \u05E2\u05DC \u05D9\u05D3\u05D9 \u05D4\u05DC\u05E7\u05D5\u05D7") + (note.isEmpty() ? "" : " \u2013 " + note);
            Equipment.save(c, it);
            java.io.File ph = savePhoto(c, "eq_" + it.id, img, at);
            if (ph != null && (mac.isEmpty() || serial.isEmpty())) readPhoto(c, ph, 0, it);
        }
        notify(c, ticketId, line.toString());
    }

    /**
     * The client sent only a photo of the label (or not all the details): read the missing serial / MAC / model from it
     * on the phone (LabelReader) into the ticket or the equipment item.
     */
    private static void readPhoto(final Context c, java.io.File ph, final long ticketId, final Equipment.Item it) {
        try {
            LabelReader.read(c, Uri.fromFile(ph), f -> {
                if (f.empty()) return;
                try {
                    if (ticketId > 0) {
                        TicketDb db = TicketDb.get(c);
                        TicketDb.Ticket t = db.load(ticketId);
                        if (t == null) return;
                        if (!f.mac.isEmpty() && t.mac.isEmpty()) t.mac = f.mac.replace(":", "");
                        if (!f.serial.isEmpty() && !t.equipment.contains(f.serial)) t.equipment = (t.equipment.isEmpty() ? "" : t.equipment + " \u00B7 ") + "S/N " + f.serial;
                        if (!f.model.isEmpty() && !t.equipment.toLowerCase(Locale.ROOT).contains(f.model.toLowerCase(Locale.ROOT))) t.equipment = f.model + (t.equipment.isEmpty() ? "" : " " + t.equipment);
                        db.save(t);
                        db.addNote(ticketId, "\uD83C\uDFF7\uFE0F " + T.t("\u05E0\u05E7\u05E8\u05D0 \u05DE\u05EA\u05DE\u05D5\u05E0\u05EA \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4:") + " " + LabelReader.describe(f));
                    } else if (it != null) {
                        if (!f.mac.isEmpty() && it.mac.isEmpty()) it.mac = f.mac;
                        if (!f.serial.isEmpty() && it.serial.isEmpty()) it.serial = f.serial;
                        if (!f.model.isEmpty() && it.model.isEmpty()) it.model = f.model;
                        Equipment.save(c, it);
                    }
                } catch (Exception e) { Err.log(e); }
            });
        } catch (Throwable e) { Err.log(e); }
    }

    private static java.io.File savePhoto(Context c, String prefix, String img, long at) {
        if (img == null || img.isEmpty()) return null;
        try {
            byte[] b = android.util.Base64.decode(img.contains(",") ? img.substring(img.indexOf(',') + 1) : img, android.util.Base64.DEFAULT);
            java.io.File f = new java.io.File(Media.dir(c), prefix + "_" + at + ".jpg");
            try (java.io.FileOutputStream os = new java.io.FileOutputStream(f)) { os.write(b); }
            return f;
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    private static String str(String s) { return s == null ? "" : s; }

    private static void notify(Context c, long ticketId, String text) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("scan_replies", T.t("\u05E1\u05E8\u05D9\u05E7\u05D5\u05EA \u05DE\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), NotificationManager.IMPORTANCE_HIGH));
            Intent open = ticketId > 0 ? new Intent(c, TicketActivity.class).putExtra(TicketActivity.EXTRA_TICKET, ticketId) : new Intent(c, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, (int) (7000 + ticketId % 1000), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            android.app.Notification n = new android.app.Notification.Builder(c, "scan_replies")
                    .setSmallIcon(android.R.drawable.ic_menu_camera)
                    .setContentTitle(ticketId > 0 ? T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 #") + ticketId + T.t(" \u2013 \u05D4\u05EA\u05E7\u05D1\u05DC\u05D4 \u05E1\u05E8\u05D9\u05E7\u05D4") : T.t("\u05D4\u05EA\u05E7\u05D1\u05DC\u05D4 \u05E1\u05E8\u05D9\u05E7\u05EA \u05E6\u05D9\u05D5\u05D3"))
                    .setContentText(text)
                    .setStyle(new android.app.Notification.BigTextStyle().bigText(text))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify((int) (88000 + ticketId % 1000), n);
        } catch (Exception ignored) { Err.log(ignored); }
    }
}
