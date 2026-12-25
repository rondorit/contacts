package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * "\uD83C\uDFF7\uFE0F \u05DE\u05EA\u05DE\u05D5\u05E0\u05D4": photograph an equipment label (or pick a photo - e.g. one the client sent on WhatsApp, or a photo
 * already in the ticket) and read the serial / MAC / model from it (LabelReader). A see-through screen that only
 * runs the camera / the gallery and hands the fields back to the form that opened it, like Scanner.
 */
public class LabelPhotoActivity extends Activity {
    private static final String EXTRA_SRC = "src", EXTRA_KEEP = "keep", EXTRA_FILE = "file";
    private static final int REQ_CAM = 91, REQ_GAL = 92;
    private static LabelReader.Done pending;

    private File cam;
    private String keep;

    /**
     * existing: photos already kept (of the ticket / the item) to offer, may be null.
     * keepAs: a photo prefix ("t12", "eq_5") to keep the new photo under, or null.
     */
    static void start(final Activity a, final List<File> existing, final String keepAs, final LabelReader.Done cb) {
        final boolean has = existing != null && !existing.isEmpty();
        String[] items = has
                ? new String[]{"\uD83D\uDCF7 \u05E6\u05DC\u05DD \u05D0\u05EA \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4", "\uD83D\uDDBC\uFE0F \u05EA\u05DE\u05D5\u05E0\u05D4 \u05DE\u05D4\u05D2\u05DC\u05E8\u05D9\u05D4 (\u05DC\u05DE\u05E9\u05DC \u05DE\u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)", "\uD83D\uDCCE \u05EA\u05DE\u05D5\u05E0\u05D4 \u05E9\u05DB\u05D1\u05E8 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D4"}
                : new String[]{"\uD83D\uDCF7 \u05E6\u05DC\u05DD \u05D0\u05EA \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4", "\uD83D\uDDBC\uFE0F \u05EA\u05DE\u05D5\u05E0\u05D4 \u05DE\u05D4\u05D2\u05DC\u05E8\u05D9\u05D4 (\u05DC\u05DE\u05E9\u05DC \u05DE\u05D4\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"};
        for (int i = 0; i < items.length; i++) items[i] = T.t(items[i]);
        new AlertDialog.Builder(a).setTitle("\uD83C\uDFF7\uFE0F " + T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05DE\u05D3\u05D1\u05E7\u05EA \u05E6\u05D9\u05D5\u05D3 (S/N, MAC, \u05D3\u05D2\u05DD)")).setItems(items, (d, w) -> {
            if (w == 2) {
                pickExisting(a, existing, cb);
                return;
            }
            pending = cb;
            Intent i = new Intent(a, LabelPhotoActivity.class).putExtra(EXTRA_SRC, w == 0 ? "cam" : "gal");
            if (keepAs != null) i.putExtra(EXTRA_KEEP, keepAs);
            a.startActivity(i);
        }).show();
    }

    private static void pickExisting(final Activity a, List<File> existing, final LabelReader.Done cb) {
        final List<File> fs = new java.util.ArrayList<>(existing);
        Collections.reverse(fs);   // newest first
        String[] names = new String[fs.size()];
        for (int i = 0; i < fs.size(); i++) names[i] = "\uD83D\uDDBC\uFE0F " + TicketDb.fmt(fs.get(i).lastModified());
        new AlertDialog.Builder(a).setTitle(T.t("\u05D0\u05D9\u05D6\u05D5 \u05EA\u05DE\u05D5\u05E0\u05D4?")).setItems(names, (d, w) -> {
            Toast.makeText(a, "\uD83C\uDFF7\uFE0F " + T.t("\u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4\u2026"), Toast.LENGTH_SHORT).show();
            LabelReader.read(a, Uri.fromFile(fs.get(w)), cb);
        }).show();
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        keep = getIntent().getStringExtra(EXTRA_KEEP);
        if (saved != null) {
            String f = saved.getString(EXTRA_FILE);
            if (f != null) cam = new File(f);
            return;   // waiting for the camera / gallery result
        }
        try {
            if ("cam".equals(getIntent().getStringExtra(EXTRA_SRC))) {
                File dir = new File(getCacheDir(), "share");
                dir.mkdirs();
                cam = new File(dir, "cam_label_" + System.currentTimeMillis() + ".jpg");
                Uri u = FilesProvider.uriFor(cam);
                Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, u)
                        .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri("photo", u));
                startActivityForResult(i, REQ_CAM);
            } else {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(i, T.t("\u05D1\u05D7\u05E8 \u05EA\u05DE\u05D5\u05E0\u05D4 \u05E9\u05DC \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4")), REQ_GAL);
            }
        } catch (Exception e) {
            Err.log(e);
            Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05DE\u05E6\u05DC\u05DE\u05D4"), Toast.LENGTH_SHORT).show();
            pending = null;
            finish();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (cam != null) out.putString(EXTRA_FILE, cam.getAbsolutePath());
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        final LabelReader.Done cb = pending;
        pending = null;
        final Uri u = res != RESULT_OK ? null
                : req == REQ_CAM ? (cam != null && cam.length() > 0 ? Uri.fromFile(cam) : null)
                : data != null ? data.getData() : null;
        if (u == null || cb == null) {
            if (cam != null) cam.delete();
            if (u != null) Toast.makeText(this, T.t("\u05D4\u05DE\u05E1\u05DA \u05E0\u05E1\u05D2\u05E8 \u05D1\u05D0\u05DE\u05E6\u05E2 \u2013 \u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1"), Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        Toast.makeText(this, "\uD83C\uDFF7\uFE0F " + T.t("\u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D4\u05DE\u05D3\u05D1\u05E7\u05D4\u2026"), Toast.LENGTH_SHORT).show();
        LabelReader.read(this, u, f -> {
            // keep the label photo with the ticket / item (scaled down; the reading used the full photo)
            if (keep != null && !keep.isEmpty()) {
                try { Media.storeShared(this, Collections.singletonList(u), keep); } catch (Exception e) { Err.log(e); }
            }
            if (cam != null) cam.delete();
            try { cb.on(f); } catch (Exception e) { Err.log(e); }
            finish();
        });
    }
}
