package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A photo / voice note / video / document that a client with an open ticket sends on WhatsApp: the notification only
 * says "\uD83D\uDCF7 Photo", so the file is taken from WhatsApp's media folder (one-time folder access) and attached to the
 * ticket; a voice note is also transcribed into the notes.
 */
final class WaMedia {
    private WaMedia() { }

    static final int REQ_BIZ = 9301, REQ_PERSONAL = 9302;
    private static final String TREES = "wa_media_trees", DONE = "wa_media_done";

    private static SharedPreferences sp(Context c) { return CallLogger.prefs(c); }

    static boolean granted(Context c) { return !sp(c).getStringSet(TREES, new HashSet<>()).isEmpty(); }

    static String summary(Context c) {
        int n = sp(c).getStringSet(TREES, new HashSet<>()).size();
        return n == 0 ? T.t("\u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8") : "\u2713 " + (n == 2 ? T.t("Business \u05D5\u05E4\u05E8\u05D8\u05D9") : T.t("\u05DE\u05D7\u05D5\u05D1\u05E8"));
    }

    /** What the notification line says was sent: img / voice / video / doc / audio, or null for plain text. */
    static String kind(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (t.length() > 60) return null;
        if (t.contains("\uD83D\uDCF7") || t.startsWith("\u05EA\u05DE\u05D5\u05E0\u05D4") || t.startsWith("photo") || t.startsWith("image")) return "img";
        if (t.contains("\uD83C\uDFA4") || t.contains("\uD83C\uDF99") || t.contains("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA") || t.contains("voice message")) return "voice";
        if (t.contains("\uD83C\uDFA5") || t.contains("\uD83D\uDCF9") || t.startsWith("\u05E1\u05E8\u05D8\u05D5\u05DF") || t.startsWith("video")) return "video";
        if (t.contains("\uD83C\uDFB5") || t.startsWith("\u05D0\u05D5\u05D3\u05D9\u05D5") || t.startsWith("audio")) return "audio";
        if (t.contains("\uD83D\uDCC4") || t.contains("\uD83D\uDCCE") || t.startsWith("\u05DE\u05E1\u05DE\u05DA") || t.startsWith("document")) return "doc";
        return null;
    }

    // ------------------------------------------------------------------ folder access

    static void settings(final Activity a, final Runnable changed) {
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCC2 " + T.t("\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D5\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"))
                .setMessage(T.t("\u05DB\u05E9\u05DC\u05E7\u05D5\u05D7 \u05E2\u05DD \u05E7\u05E8\u05D9\u05D0\u05D4 \u05E4\u05EA\u05D5\u05D7\u05D4 \u05E9\u05D5\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05EA\u05DE\u05D5\u05E0\u05D4, \u05D4\u05E7\u05DC\u05D8\u05D4, \u05E1\u05E8\u05D8\u05D5\u05DF \u05D0\u05D5 \u05DE\u05E1\u05DE\u05DA \u2013 \u05D4\u05E7\u05D5\u05D1\u05E5 \u05E0\u05DC\u05E7\u05D7 \u05DE\u05EA\u05D9\u05E7\u05D9\u05D9\u05EA \u05D4\u05DE\u05D3\u05D9\u05D4 \u05E9\u05DC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D5\u05DE\u05E6\u05D5\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4; \u05D4\u05E7\u05DC\u05D8\u05D4 \u05D2\u05DD \u05DE\u05EA\u05D5\u05DE\u05DC\u05DC\u05EA \u05DC\u05D4\u05E2\u05E8\u05D5\u05EA.\n\n\u05D1\u05DE\u05E1\u05DA \u05E9\u05E0\u05E4\u05EA\u05D7: \u05DC\u05D5\u05D7\u05E6\u05D9\u05DD \"\u05D4\u05E9\u05EA\u05DE\u05E9 \u05D1\u05EA\u05D9\u05E7\u05D9\u05D9\u05D4 \u05D4\u05D6\u05D5\" \u2190 \u05D0\u05D9\u05E9\u05D5\u05E8. (\u05D0\u05DD \u05E0\u05E4\u05EA\u05D7\u05D4 \u05EA\u05D9\u05E7\u05D9\u05D9\u05D4 \u05D0\u05D7\u05E8\u05EA: Android \u2190 media \u2190 com.whatsapp.w4b \u05DC\u05E2\u05E1\u05E7\u05D9, \u05D0\u05D5 com.whatsapp \u05DC\u05E4\u05E8\u05D8\u05D9.)\n\n\u05DE\u05E6\u05D1: ") + summary(a))
                .setPositiveButton(T.t("WhatsApp Business"), (d, w) -> pick(a, true))
                .setNeutralButton(T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E4\u05E8\u05D8\u05D9"), (d, w) -> pick(a, false))
                .setNegativeButton(granted(a) ? T.t("\u05E0\u05EA\u05E7") : T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), (d, w) -> {
                    if (!granted(a)) return;
                    for (String s : sp(a).getStringSet(TREES, new HashSet<>())) {
                        try { a.getContentResolver().releasePersistableUriPermission(Uri.parse(s), Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { Err.log(ignored); }
                    }
                    sp(a).edit().remove(TREES).apply();
                    if (changed != null) changed.run();
                }).show();
    }

    private static void pick(Activity a, boolean biz) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        String path = biz ? "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media" : "primary:Android/media/com.whatsapp/WhatsApp/Media";
        try { i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", path)); } catch (Exception ignored) { Err.log(ignored); }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { a.startActivityForResult(i, biz ? REQ_BIZ : REQ_PERSONAL); }
        catch (Exception e) { android.widget.Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7 \u05D1\u05D5\u05E8\u05E8 \u05D4\u05EA\u05D9\u05E7\u05D9\u05D5\u05EA"), android.widget.Toast.LENGTH_LONG).show(); }
    }

    static boolean onResult(Activity a, int req, int res, Intent data) {
        if (req != REQ_BIZ && req != REQ_PERSONAL) return false;
        if (res != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri u = data.getData();
        try { a.getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception e) {
            android.widget.Toast.makeText(a, T.t("\u05DC\u05D0 \u05D4\u05EA\u05E7\u05D1\u05DC\u05D4 \u05D2\u05D9\u05E9\u05D4: ") + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
            return true;
        }
        Set<String> s = new HashSet<>(sp(a).getStringSet(TREES, new HashSet<>()));
        s.add(u.toString());
        sp(a).edit().putStringSet(TREES, s).apply();
        String name = String.valueOf(u.getLastPathSegment());
        android.widget.Toast.makeText(a, (name.contains("whatsapp") ? "\u2713 " : "\u26A0\uFE0F ") + T.t("\u05D7\u05D5\u05D1\u05E8: ") + name.replace("primary:", ""), android.widget.Toast.LENGTH_LONG).show();
        return true;
    }

    // ------------------------------------------------------------------ find and attach

    /** In the background: waits for WhatsApp to save the file, then attaches it to the ticket. */
    static void onMedia(final Context c0, final long ticketId, final String kind, final long msgTime, final String who) {
        if (ticketId <= 0 || kind == null) return;
        if (!granted(c0)) {   // not connected to WhatsApp's media folder: say so in the ticket (once a day), instead of nothing
            String k = "wa_media_hint_" + ticketId;
            if (System.currentTimeMillis() - sp(c0).getLong(k, 0) > 86400000L) {
                sp(c0).edit().putLong(k, System.currentTimeMillis()).apply();
                TicketDb.get(c0).addNote(ticketId, "\uD83D\uDCC2 " + who + T.t(" \u05E9\u05DC\u05D7 \u05E7\u05D5\u05D1\u05E5 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4, \u05D0\u05D1\u05DC On IT \u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05EA\u05D9\u05E7\u05D9\u05D9\u05EA \u05D4\u05DE\u05D3\u05D9\u05D4 \u05E9\u05DC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D5\u05DC\u05DB\u05DF \u05D4\u05D5\u05D0 \u05DC\u05D0 \u05E6\u05D5\u05E8\u05E3. \u05DC\u05D7\u05D9\u05D1\u05D5\u05E8: \u2699\uFE0F \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u2190 \uD83D\uDCC2 \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D5\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 (\u05DC\u05D1\u05D7\u05D5\u05E8 Business \u05D0\u05D5 \u05E4\u05E8\u05D8\u05D9 \u2013 \u05DC\u05E4\u05D9 \u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05E9\u05D1\u05D5 \u05DE\u05EA\u05E7\u05D1\u05DC\u05D5\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA). \u05D1\u05D9\u05E0\u05EA\u05D9\u05D9\u05DD: \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2190 \u05E9\u05EA\u05E3 \u2190 On IT."));
            }
            return;
        }
        final Context c = c0.getApplicationContext();
        new Thread(() -> {
            try {
                // a voice note is looked for longer (about 3 minutes): WhatsApp saves it a while after the notification
                int tries = "voice".equals(kind) ? 30 : 12;
                boolean[] sawFolder = {false};
                for (int attempt = 0; attempt < tries; attempt++) {
                    Thread.sleep(attempt == 0 ? 4000 : 6000);
                    Found f = find(c, kind, msgTime, sawFolder);
                    if (f != null) { attach(c, ticketId, kind, f, who); return; }
                }
                // 28/12: a voice note that was not found left nothing in the ticket - only "replied with a voice message". Now it says why.
                if ("voice".equals(kind) || "audio".equals(kind))
                    TicketDb.get(c).addNote(ticketId, "\uD83C\uDFA4 " + who + T.t(" \u05E9\u05DC\u05D7 \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 \u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05DC\u05D0 \u05E6\u05D5\u05E8\u05E4\u05D4 \u05D5\u05DC\u05D0 \u05EA\u05D5\u05DE\u05DC\u05DC\u05D4: ")
                            + (sawFolder[0] ? T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05D4\u05D5\u05E4\u05D9\u05E2 \u05D1\u05EA\u05D9\u05E7\u05D9\u05D9\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D4\u05E7\u05D5\u05DC\u05D9\u05D5\u05EA \u05E9\u05DC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 (\u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D4\u05D2\u05D9\u05E2\u05D4 \u05DC\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D4\u05D0\u05D7\u05E8 \u2013 \u05E4\u05E8\u05D8\u05D9 / Business \u2013 \u05E9\u05DC\u05D0 \u05D7\u05D5\u05D1\u05E8, \u05D0\u05D5 \u05E9\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D5\u05E8\u05D3\u05D4). ")
                                            : T.t("\u05D1\u05EA\u05D9\u05E7\u05D9\u05D9\u05D4 \u05E9\u05D7\u05D5\u05D1\u05E8\u05D4 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05EA\u05D9\u05E7\u05D9\u05D9\u05EA \u05D4\u05D4\u05D5\u05D3\u05E2\u05D5\u05EA \u05D4\u05E7\u05D5\u05DC\u05D9\u05D5\u05EA (Voice Notes) \u2013 \u05E6\u05E8\u05D9\u05DA \u05DC\u05D7\u05D1\u05E8 \u05DE\u05D7\u05D3\u05E9 \u05D0\u05EA \u05EA\u05D9\u05E7\u05D9\u05D9\u05EA Media \u05E9\u05DC \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4. "))
                            + T.t("\u05DC\u05D7\u05D9\u05D1\u05D5\u05E8: \u2699\uFE0F \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u2190 \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u2190 \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05D5\u05D4\u05E7\u05DC\u05D8\u05D5\u05EA \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4. \u05E2\u05DB\u05E9\u05D9\u05D5: \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u05E2\u05DC \u05D4\u05D4\u05D5\u05D3\u05E2\u05D4 \u2190 \u05E9\u05EA\u05E3 \u2190 On IT."));
                else if ("img".equals(kind) || "video".equals(kind))
                    TicketDb.get(c).addNote(ticketId, "\uD83D\uDCF7 " + who + T.t(" \u05E9\u05DC\u05D7 ") + ("img".equals(kind) ? T.t("\u05EA\u05DE\u05D5\u05E0\u05D4") : T.t("\u05E1\u05E8\u05D8\u05D5\u05DF"))
                            + T.t(" \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2013 \u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05D4\u05D5\u05E8\u05D3 \u05DC\u05D8\u05DC\u05E4\u05D5\u05DF (\u05D4\u05D5\u05E8\u05D3\u05D4 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05DB\u05D1\u05D5\u05D9\u05D4?). \u05DC\u05E6\u05D9\u05E8\u05D5\u05E3: \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u2190 \u05E9\u05EA\u05E3 \u2190 On IT."));
            } catch (Exception ignored) { Err.log(ignored); }
        }).start();
    }

    private static final class Found { Uri uri; String name; long at; }

    private static String folderFor(String kind) {
        switch (kind) {
            case "img": return "images";
            case "voice": return "voice notes";
            case "video": return "video";
            case "audio": return "audio";
            default: return "documents";
        }
    }

    /** WhatsApp keeps voice notes in week folders named YYYYWW: this week's and last week's (by any week numbering) are always opened. */
    private static boolean recentWeek(String name) {
        if (!name.matches("\\d{6}")) return false;
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.add(java.util.Calendar.DAY_OF_YEAR, -9);
        int from = k.get(java.util.Calendar.YEAR) * 100 + Math.max(1, k.get(java.util.Calendar.WEEK_OF_YEAR) - 1);
        if (k.get(java.util.Calendar.MONTH) == java.util.Calendar.DECEMBER && k.get(java.util.Calendar.WEEK_OF_YEAR) < 10) from = k.get(java.util.Calendar.YEAR) * 100 + 50;
        return Integer.parseInt(name) >= from;
    }

    private static Found find(Context c, String kind, long msgTime, boolean[] sawFolder) {
        Set<String> done = sp(c).getStringSet(DONE, new HashSet<>());
        String want = folderFor(kind);
        long from = Math.min(msgTime, System.currentTimeMillis()) - 3 * 60_000L;
        Found best = null;
        for (String ts : sp(c).getStringSet(TREES, new HashSet<>())) {
            Uri tree = Uri.parse(ts);
            String root;
            try { root = DocumentsContract.getTreeDocumentId(tree); } catch (Exception e) { continue; }
            // walk down to the "<app> Images" / "Voice Notes" folder (and its week sub-folders), skipping "Sent" and private ones
            List<String[]> q = new ArrayList<>();
            q.add(new String[]{root, "", "0"});
            int seen = 0;
            while (!q.isEmpty() && seen < 6000) {
                String[] cur = q.remove(0);
                boolean inTarget = !cur[1].isEmpty();
                int depth = Integer.parseInt(cur[2]);
                Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, cur[0]);
                try (Cursor k = c.getContentResolver().query(kids, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null)) {
                    while (k != null && k.moveToNext()) {
                        seen++;
                        String id = k.getString(0), name = String.valueOf(k.getString(1)), mime = String.valueOf(k.getString(2));
                        long mod = k.isNull(3) ? 0 : k.getLong(3);
                        String low = name.toLowerCase(Locale.ROOT);
                        if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                            if (low.equals("sent") || low.equals("private") || low.startsWith(".")) continue;
                            // week folders of voice notes: a folder's own date is not always kept up to date (or is missing), so the recent weeks are opened by name too
                            if (inTarget) { if (depth < 6 && (mod >= from || mod == 0 || recentWeek(low))) q.add(new String[]{id, "t", String.valueOf(depth + 1)}); }
                            else if (low.endsWith(want)) { q.add(new String[]{id, "t", String.valueOf(depth + 1)}); if (sawFolder != null) sawFolder[0] = true; }
                            else if (depth < 4 && (low.contains("whatsapp") || low.equals("media") || low.startsWith("com.whatsapp") || low.equals("android")))
                                q.add(new String[]{id, "", String.valueOf(depth + 1)});
                        } else if (inTarget && mod >= from && !low.startsWith(".") && !done.contains(id)) {
                            if (best == null || Math.abs(mod - msgTime) < Math.abs(best.at - msgTime)) {
                                best = new Found();
                                best.uri = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                                best.name = name;
                                best.at = mod;
                            }
                        }
                    }
                } catch (Exception ignored) { Err.log(ignored); }
            }
        }
        if (best != null) {
            Set<String> d = new HashSet<>(done);
            d.add(DocumentsContract.getDocumentId(best.uri));
            if (d.size() > 300) { List<String> l = new ArrayList<>(d); d = new HashSet<>(l.subList(l.size() - 200, l.size())); }
            sp(c).edit().putStringSet(DONE, d).apply();
        }
        return best;
    }

    private static void attach(Context c, long tid, String kind, Found f, String who) {
        List<Uri> one = new ArrayList<>();
        one.add(f.uri);
        if ("img".equals(kind)) { Media.storeShared(c, one, "t" + tid); return; }
        boolean ok = TaskFiles.addShared(c, f.uri, "t" + tid);
        if (!"voice".equals(kind) && !"audio".equals(kind)) {
            TicketDb.get(c).addNote(tid, ("video".equals(kind) ? "\uD83C\uDFA5 " : "\uD83D\uDCCE ") + who + T.t(" (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4): ") + f.name + (ok ? T.t(" \u2013 \u05E6\u05D5\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4") : T.t(" \u2013 \u05DC\u05D0 \u05E6\u05D5\u05E8\u05E3 (\u05D2\u05D3\u05D5\u05DC \u05DE\u05D3\u05D9?)")));
            return;
        }
        String tr = "";
        try {
            if (Sync.on() && Cloud.user() != null) {
                try (InputStream in = c.getContentResolver().openInputStream(f.uri)) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    byte[] buf = new byte[32 * 1024];
                    int n;
                    while (in != null && (n = in.read(buf)) > 0 && b.size() < 6_000_000) b.write(buf, 0, n);
                    String mime = f.name.toLowerCase(Locale.ROOT).endsWith(".opus") || f.name.toLowerCase(Locale.ROOT).endsWith(".ogg") ? "audio/ogg" : "audio/mpeg";
                    tr = CarVoiceNote.transcribe(c, b.toByteArray(), mime);
                }
            }
        } catch (Exception ignored) { Err.log(ignored); }
        if (tr.startsWith("[")) tr = "";
        TicketDb.get(c).addNote(tid, "\uD83C\uDFA4 " + who + T.t(" (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4, \u05D4\u05D5\u05D3\u05E2\u05D4 \u05E7\u05D5\u05DC\u05D9\u05EA)") + (tr.isEmpty() ? (ok ? T.t(" \u2013 \u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E6\u05D5\u05E8\u05E4\u05D4 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4") : "") : ":\n" + tr)
                + (ok && !tr.isEmpty() ? "\n" + T.t("\uD83D\uDCCE \u05D4\u05D4\u05E7\u05DC\u05D8\u05D4 \u05E6\u05D5\u05E8\u05E4\u05D4 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4") : ""));
    }
}
