package com.clientcaller.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Files attached to a task (PDF, Word, Excel, anything), to send to the task's contact
 * with WhatsApp or e-mail. Stored as files/attach/<prefix>__<time>__<original name>.
 */
final class TaskFiles {
    static final int REQ_PICK = 97;
    private static final String KEY_PENDING = "taskfiles_pending";
    private static final long MAX_BYTES = 25L * 1024 * 1024;

    private TaskFiles() { }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "attach");
        d.mkdirs();
        return d;
    }

    static List<File> list(Context c, String prefix) {
        List<File> out = new ArrayList<>();
        File[] all = dir(c).listFiles();
        if (all == null) return out;
        String pre = prefix + "__";
        for (File f : all) if (f.getName().startsWith(pre)) out.add(f);
        java.util.Collections.sort(out, (a, b) -> a.getName().compareTo(b.getName()));
        return out;
    }

    /** The name the user sees (and the receiver gets). */
    static String shownName(File f) {
        String n = f.getName();
        int i = n.indexOf("__");
        int j = i < 0 ? -1 : n.indexOf("__", i + 2);
        return j < 0 ? n : n.substring(j + 2);
    }

    static void pick(Activity a, String prefix) {
        CallLogger.prefs(a).edit().putString(KEY_PENDING, prefix).apply();
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            a.startActivityForResult(i, REQ_PICK);
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DC\u05D1\u05D7\u05D9\u05E8\u05EA \u05E7\u05D1\u05E6\u05D9\u05DD"), Toast.LENGTH_SHORT).show();
        }
    }

    /** Returns true if this was a file pick (the screen should refresh). */
    static boolean onResult(Activity a, int req, int res, Intent data) {
        if (req != REQ_PICK) return false;
        if (res != Activity.RESULT_OK || data == null) return true;
        String prefix = CallLogger.prefs(a).getString(KEY_PENDING, "");
        if (prefix.isEmpty()) return true;
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null)
            for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        int added = 0;
        for (Uri u : uris) {
            try {
                if (copy(a, u, prefix)) added++;
            } catch (Exception e) {
                Toast.makeText(a, T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05E6\u05D5\u05E8\u05E3: ") + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
        if (added > 0) Toast.makeText(a, T.t("\uD83D\uDCCE \u05E6\u05D5\u05E8\u05E4\u05D5 \u05E7\u05D1\u05E6\u05D9\u05DD: ") + added, Toast.LENGTH_SHORT).show();
        return true;
    }

    /** A shared file (e.g. an e-mail attachment) attached to "t12" / "k5"; false when too big or unreadable. */
    static boolean addShared(Context c, Uri u, String prefix) {
        try { return copy(c, u, prefix); } catch (Exception e) { return false; }
    }

    private static boolean copy(Context c, Uri u, String prefix) throws Exception {
        String name = "file";
        long size = -1;
        try (Cursor k = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (k != null && k.moveToFirst()) {
                if (!k.isNull(0)) name = k.getString(0);
                if (!k.isNull(1)) size = k.getLong(1);
            }
        }
        if (size > MAX_BYTES) throw new Exception(T.t("\u05D2\u05D3\u05D5\u05DC \u05DE-25MB"));
        name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        File out = new File(dir(c), prefix + "__" + System.currentTimeMillis() + "__" + name);
        long total = 0;
        try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream os = new FileOutputStream(out)) {
            if (in == null) throw new Exception(T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E7\u05E8\u05D5\u05D0"));
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) { os.close(); out.delete(); throw new Exception(T.t("\u05D2\u05D3\u05D5\u05DC \u05DE-25MB")); }
                os.write(buf, 0, n);
            }
        }
        return true;
    }

    static void rename(Context c, String from, String to) {
        for (File f : list(c, from)) f.renameTo(new File(dir(c), to + f.getName().substring(from.length())));
    }

    static void deleteAll(Context c, String prefix) {
        for (File f : list(c, prefix)) f.delete();
    }

    /** Copies the files to the share folder (served by FilesProvider) and returns their URIs. */
    static ArrayList<Uri> shareUris(Context c, String prefix) {
        ArrayList<Uri> out = new ArrayList<>();
        File share = new File(c.getCacheDir(), "share");
        share.mkdirs();
        for (File f : list(c, prefix)) {
            try {
                String nm = shownName(f);
                File dst = new File(share, nm);
                if (dst.exists() && dst.length() != f.length()) dst = new File(share, System.currentTimeMillis() % 100000 + "_" + nm);
                try (InputStream in = new java.io.FileInputStream(f); OutputStream os = new FileOutputStream(dst)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
                out.add(FilesProvider.uriFor(dst));
            } catch (Exception ignored) { Err.log(ignored); }
        }
        return out;
    }

    static String mime(String name) {
        String ext = name.lastIndexOf('.') < 0 ? "" : name.substring(name.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        String m = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return m == null ? "application/octet-stream" : m;
    }

    /** Opens an attached file in the phone's viewer (a copy with its original name). */
    static void open(Activity a, File f) {
        try {
            File share = new File(a.getCacheDir(), "share");
            share.mkdirs();
            File dst = new File(share, shownName(f));
            try (InputStream in = new java.io.FileInputStream(f); OutputStream os = new FileOutputStream(dst)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            }
            a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(FilesProvider.uriFor(dst), mime(dst.getName()))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E9\u05E4\u05D5\u05EA\u05D7\u05EA \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5"), Toast.LENGTH_SHORT).show();
        }
    }

    /** Opens / deletes the attached files. */
    static void manage(final Activity a, final String prefix, final Runnable changed) {
        final List<File> fs = list(a, prefix);
        if (fs.isEmpty()) {
            pick(a, prefix);
            return;
        }
        String[] items = new String[fs.size() + 1];
        for (int i = 0; i < fs.size(); i++) items[i] = "\uD83D\uDCC4 " + shownName(fs.get(i)) + "  (" + (fs.get(i).length() / 1024 + 1) + " KB)";
        items[fs.size()] = T.t("\uD83D\uDCCE \u05E6\u05E8\u05E3 \u05E2\u05D5\u05D3 \u05E7\u05D5\u05D1\u05E5");
        new android.app.AlertDialog.Builder(a).setTitle(T.t("\uD83D\uDCCE \u05E7\u05D1\u05E6\u05D9\u05DD \u05DE\u05E6\u05D5\u05E8\u05E4\u05D9\u05DD"))
                .setItems(items, (d, w) -> {
                    if (w == fs.size()) { pick(a, prefix); return; }
                    final File f = fs.get(w);
                    new android.app.AlertDialog.Builder(a).setTitle(shownName(f))
                            .setItems(new String[]{T.t("\uD83D\uDC41\uFE0F \u05E4\u05EA\u05D7"), T.t("\uD83D\uDDD1\uFE0F \u05D4\u05E1\u05E8")}, (d2, w2) -> {
                                if (w2 == 0) {
                                    ArrayList<Uri> one = new ArrayList<>();
                                    try {
                                        File share = new File(a.getCacheDir(), "share");
                                        share.mkdirs();
                                        File dst = new File(share, shownName(f));
                                        try (InputStream in = new java.io.FileInputStream(f); OutputStream os = new FileOutputStream(dst)) {
                                            byte[] buf = new byte[64 * 1024];
                                            int n;
                                            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                                        }
                                        a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(FilesProvider.uriFor(dst), mime(dst.getName()))
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                                    } catch (Exception e) {
                                        Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E9\u05E4\u05D5\u05EA\u05D7\u05EA \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5"), Toast.LENGTH_SHORT).show();
                                    }
                                } else {
                                    f.delete();
                                    if (changed != null) changed.run();
                                }
                            }).show();
                }).show();
    }
}
