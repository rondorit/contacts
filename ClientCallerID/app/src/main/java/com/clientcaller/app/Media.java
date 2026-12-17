package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Ticket photos (camera / gallery) and the client's signature. Files live in filesDir/photos. */
final class Media {
    static final int REQ_CAMERA = 81, REQ_GALLERY = 82, REQ_SCAN = 83;
    private static final String KEY_PENDING = "cam_pending";
    private static final int MAX = 1600;

    private Media() { }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "photos");
        d.mkdirs();
        return d;
    }

    /** Photos of a ticket, oldest first. */
    static List<File> photos(Context c, long ticketId) {
        return photos(c, "t" + ticketId);
    }

    /** Photos whose name starts with prefix + "_" (t12 = ticket 12, k5 = task 5). */
    static List<File> photos(Context c, String prefix) {
        List<File> out = new ArrayList<>();
        File[] all = dir(c).listFiles();
        if (all == null) return out;
        String pre = prefix + "_";
        for (File f : all) if (f.getName().startsWith(pre)) out.add(f);
        java.util.Collections.sort(out, (a, b) -> a.getName().compareTo(b.getName()));
        return out;
    }

    static File signature(Context c, long ticketId) {
        return new File(dir(c), "sig_t" + ticketId + ".png");
    }

    static void takePhoto(Activity a, long ticketId) {
        takePhoto(a, "t" + ticketId);
    }

    static void takePhoto(Activity a, String prefix) {
        File share = new File(a.getCacheDir(), "share");
        share.mkdirs();
        File target = new File(share, "cam_" + System.currentTimeMillis() + ".jpg");
        CallLogger.prefs(a).edit().putString(KEY_PENDING, prefix + "|" + target.getName()).apply();
        Uri u = FilesProvider.uriFor(target);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, u)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("photo", u));
        try {
            a.startActivityForResult(i, REQ_CAMERA);
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05DE\u05E6\u05DC\u05DE\u05D4"), Toast.LENGTH_SHORT).show();
        }
    }

    static void pickPhotos(Activity a, long ticketId) {
        pickPhotos(a, "t" + ticketId);
    }

    static void pickPhotos(Activity a, String prefix) {
        CallLogger.prefs(a).edit().putString(KEY_PENDING, prefix + "|").apply();
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        a.startActivityForResult(Intent.createChooser(i, T.t("\u05D1\u05D7\u05E8 \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA")), REQ_GALLERY);
    }

    static void scan(Activity a, long ticketId) {
        scan(a, "t" + ticketId);
    }

    /** Document scan (Google Play services: edge detection, crop, cleanup, several pages). Each page is saved as a photo. */
    static void scan(final Activity a, String prefix) {
        CallLogger.prefs(a).edit().putString(KEY_PENDING, prefix + "|").apply();
        try {
            com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions o = new com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
                    .setGalleryImportAllowed(true)
                    .setPageLimit(20)
                    .setResultFormats(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                    .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                    .build();
            com.google.mlkit.vision.documentscanner.GmsDocumentScanning.getClient(o).getStartScanIntent(a)
                    .addOnSuccessListener(is -> {
                        try {
                            a.startIntentSenderForResult(is, REQ_SCAN, null, 0, 0, 0);
                        } catch (Exception e) {
                            Toast.makeText(a, T.t("\u05D4\u05E1\u05D5\u05E8\u05E7 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7: ") + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    })
                    .addOnFailureListener(e -> Toast.makeText(a, T.t("\u05D4\u05E1\u05D5\u05E8\u05E7 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05DE\u05DB\u05E9\u05D9\u05E8 (\u05E0\u05D3\u05E8\u05E9 \u05E2\u05D3\u05DB\u05D5\u05DF \u05E9\u05DC \u05E9\u05D9\u05E8\u05D5\u05EA\u05D9 Google Play)"), Toast.LENGTH_LONG).show());
        } catch (Throwable e) {
            Toast.makeText(a, T.t("\u05D4\u05E1\u05D5\u05E8\u05E7 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05D1\u05DE\u05DB\u05E9\u05D9\u05E8 (\u05E0\u05D3\u05E8\u05E9 \u05E2\u05D3\u05DB\u05D5\u05DF \u05E9\u05DC \u05E9\u05D9\u05E8\u05D5\u05EA\u05D9 Google Play)"), Toast.LENGTH_LONG).show();
        }
    }

    /** One menu: camera / gallery / scan. */
    static void addMenu(final Activity a, final String prefix) {
        new AlertDialog.Builder(a).setItems(new String[]{T.t("\uD83D\uDCF7 \u05E6\u05DC\u05DD"), T.t("\uD83D\uDDBC\uFE0F \u05DE\u05D4\u05D2\u05DC\u05E8\u05D9\u05D4"), T.t("\uD83D\uDCC4 \u05E1\u05E8\u05D5\u05E7 \u05DE\u05E1\u05DE\u05DA")}, (d, w) -> {
            if (w == 0) takePhoto(a, prefix);
            else if (w == 1) pickPhotos(a, prefix);
            else scan(a, prefix);
        }).show();
    }

    /** Moves photos from a temporary prefix (a task not saved yet) to its real one. */
    static void rename(Context c, String from, String to) {
        for (File f : photos(c, from)) f.renameTo(new File(dir(c), to + f.getName().substring(from.length())));
    }

    static void deleteAll(Context c, String prefix) {
        for (File f : photos(c, prefix)) f.delete();
    }

    /** Returns true if this result was a photo (the screen should refresh its photos). */
    static boolean onResult(Activity a, int req, int res, Intent data) {
        if (req != REQ_CAMERA && req != REQ_GALLERY && req != REQ_SCAN) return false;
        String pending = CallLogger.prefs(a).getString(KEY_PENDING, "");
        CallLogger.prefs(a).edit().remove(KEY_PENDING).apply();
        if (res != Activity.RESULT_OK || pending.isEmpty()) return true;
        String tid = pending.substring(0, Math.max(0, pending.indexOf('|')));
        if (tid.isEmpty()) return true;
        if (Character.isDigit(tid.charAt(0))) tid = "t" + tid;
        int added = 0;
        try {
            if (req == REQ_CAMERA) {
                File cam = new File(new File(a.getCacheDir(), "share"), pending.substring(pending.indexOf('|') + 1));
                if (cam.length() > 0 && store(a, Uri.fromFile(cam), cam, tid)) added++;
                cam.delete();
            } else if (req == REQ_SCAN && data != null) {
                com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult r =
                        com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult.fromActivityResultIntent(data);
                if (r != null && r.getPages() != null)
                    for (com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult.Page pg : r.getPages())
                        if (store(a, pg.getImageUri(), null, tid)) added++;
            } else if (data != null) {
                List<Uri> uris = new ArrayList<>();
                if (data.getClipData() != null) {
                    for (int k = 0; k < data.getClipData().getItemCount(); k++) uris.add(data.getClipData().getItemAt(k).getUri());
                } else if (data.getData() != null) {
                    uris.add(data.getData());
                }
                for (Uri u : uris) if (store(a, u, null, tid)) added++;
            }
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05E9\u05DE\u05D9\u05E8\u05EA \u05D4\u05EA\u05DE\u05D5\u05E0\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        if (added > 0 && tid.startsWith("t")) TicketDb.get(a).addNote(Long.parseLong(tid.substring(1)), T.t("\uD83D\uDCF7 \u05E0\u05D5\u05E1\u05E4\u05D5 ") + added + T.t(" \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA"));
        return true;
    }

    /** Scales the picture down to MAX px, fixes the rotation and saves it as JPEG. */
    /** Images shared from another app (screenshot, gallery): saved under the prefix; returns how many. */
    static int storeShared(Context c, List<Uri> uris, String prefix) {
        int added = 0;
        for (Uri u : uris) {
            try {
                if (store(c, u, null, prefix)) added++;
            } catch (Exception ignored) { Err.log(ignored); }
        }
        if (added > 0 && prefix.startsWith("t"))
            TicketDb.get(c).addNote(Long.parseLong(prefix.substring(1)), "\uD83D\uDCF7 " + T.t("\u05E0\u05D5\u05E1\u05E4\u05D5 ") + added + T.t(" \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA (\u05E9\u05D9\u05EA\u05D5\u05E3)"));
        return added;
    }

    private static boolean store(Context c, Uri u, File raw, String tid) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = open(c, u, raw)) { BitmapFactory.decodeStream(in, null, o); }
        if (o.outWidth <= 0) return false;
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= MAX) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        Bitmap b;
        try (InputStream in = open(c, u, raw)) { b = BitmapFactory.decodeStream(in, null, o2); }
        if (b == null) return false;
        int rot = 0;
        try (InputStream in = open(c, u, raw)) {
            int ori = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            rot = ori == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : ori == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : ori == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        } catch (Exception ignored) { Err.log(ignored); }
        float scale = Math.min(1f, MAX / (float) Math.max(b.getWidth(), b.getHeight()));
        if (scale < 1f || rot != 0) {
            Matrix m = new Matrix();
            m.postScale(scale, scale);
            m.postRotate(rot);
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            if (r != b) b.recycle();
            b = r;
        }
        File out = new File(dir(c), tid + "_" + System.currentTimeMillis() + ".jpg");
        try (OutputStream os = new FileOutputStream(out)) { b.compress(Bitmap.CompressFormat.JPEG, 82, os); }
        b.recycle();
        if (tid.startsWith("t")) {
            try { Sync.photoAdded(Long.parseLong(tid.substring(1)), out); } catch (Throwable ignored) { Err.log(ignored); }
        }
        return true;
    }

    private static InputStream open(Context c, Uri u, File raw) throws Exception {
        return raw != null ? new java.io.FileInputStream(raw) : c.getContentResolver().openInputStream(u);
    }

    static Bitmap thumb(File f, int px) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= px) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getPath(), o2);
    }

    /** Opens a photo in the phone's viewer. */
    static void view(Activity a, File f) {
        try {
            File share = new File(a.getCacheDir(), "share");
            share.mkdirs();
            File copy = new File(share, f.getName());
            try (InputStream in = new java.io.FileInputStream(f); OutputStream out = new FileOutputStream(copy)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(FilesProvider.uriFor(copy),
                    f.getName().endsWith(".png") ? "image/png" : "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Exception e) {
            Toast.makeText(a, T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E4\u05EA\u05D5\u05D7: ") + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------------ signature

    /** Finger-drawn signature on a white pad. */
    static final class SignatureView extends View {
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean empty = true;

        SignatureView(Context c) {
            super(c);
            paint.setColor(0xFF0D1B3E);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4 * c.getResources().getDisplayMetrics().density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            setBackgroundColor(Color.WHITE);
        }

        @Override
        protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            cv.drawPath(path, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            getParent().requestDisallowInterceptTouchEvent(true);
            float x = e.getX(), y = e.getY();
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                path.moveTo(x, y);
                path.lineTo(x + 0.1f, y);
                empty = false;
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                for (int h = 0; h < e.getHistorySize(); h++) path.lineTo(e.getHistoricalX(h), e.getHistoricalY(h));
                path.lineTo(x, y);
            }
            invalidate();
            return true;
        }

        void clear() {
            path.reset();
            empty = true;
            invalidate();
        }

        boolean isEmpty() {
            return empty;
        }

        Bitmap bitmap() {
            Bitmap b = Bitmap.createBitmap(Math.max(1, getWidth()), Math.max(1, getHeight()), Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            cv.drawColor(Color.WHITE);
            cv.drawPath(path, paint);
            return b;
        }
    }

    interface Signed { void on(String signer); }

    /** Shows the signing pad; saves sig_t&lt;id&gt;.png and returns the signer's name. */
    static void sign(final Activity a, final TicketDb.Ticket t, final Signed cb) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 12);
        box.setPadding(p, p, p, 0);
        box.setLayoutDirection(T.dir());
        final EditText name = new EditText(a);
        name.setHint(T.t("\u05E9\u05DD \u05D4\u05D7\u05D5\u05EA\u05DD"));
        name.setText(t.clientName);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        box.addView(name);
        box.addView(Ui.text(a, T.t("\u05D7\u05EA\u05D5\u05DD \u05DB\u05D0\u05DF \u05D1\u05D0\u05E6\u05D1\u05E2:"), 13, Ui.MUTED, false));
        final SignatureView pad = new SignatureView(a);
        box.addView(pad, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 220)));
        Button clear = new Button(a);
        clear.setText(T.t("\uD83E\uDDFD \u05E0\u05E7\u05D4"));
        clear.setAllCaps(false);
        clear.setOnClickListener(v -> pad.clear());
        box.addView(clear);
        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle(T.t("\u270D\uFE0F \u05D7\u05EA\u05D9\u05DE\u05EA \u05DC\u05E7\u05D5\u05D7 \u2013 \u05E7\u05E8\u05D9\u05D0\u05D4 #") + t.id)
                .setView(box)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8 \u05D7\u05EA\u05D9\u05DE\u05D4"), null)
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null)
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (pad.isEmpty()) {
                Toast.makeText(a, T.t("\u05D7\u05E1\u05E8\u05D4 \u05D7\u05EA\u05D9\u05DE\u05D4"), Toast.LENGTH_SHORT).show();
                return;
            }
            try (OutputStream os = new FileOutputStream(signature(a, t.id))) {
                pad.bitmap().compress(Bitmap.CompressFormat.PNG, 100, os);
            } catch (Exception e) {
                Toast.makeText(a, T.t("\u05E9\u05DE\u05D9\u05E8\u05EA \u05D4\u05D7\u05EA\u05D9\u05DE\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show();
                return;
            }
            String signer = name.getText().toString().trim();
            CallLogger.prefs(a).edit().putString("signer_t" + t.id, signer)
                    .putLong("signed_t" + t.id, System.currentTimeMillis()).apply();
            TicketDb.get(a).addNote(t.id, T.t("\u270D\uFE0F \u05E0\u05D7\u05EA\u05DD \u05E2\"\u05D9 ") + (signer.isEmpty() ? T.t("\u05D4\u05DC\u05E7\u05D5\u05D7") : signer));
            d.dismiss();
            cb.on(signer);
        }));
        d.show();
    }
}
