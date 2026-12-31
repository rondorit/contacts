package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A quote RECEIVED from a supplier (PDF / Word / photo): the AI (server, Claude + web search) reads it and says,
 * line by line, whether the prices are reasonable against the Israeli market; the arithmetic and what is missing.
 * Opened by sharing the file to On IT, or from the quotes screen. The last checks are kept on the phone.
 */
public class QuoteCheckActivity extends Activity {
    static final String EXTRA_JSON = "qc_json", EXTRA_NAME = "qc_name";
    private static final int REQ_FILE = 61;
    private static final int PART = 900000;
    private LinearLayout page;
    private ListenerRegistration reg;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.applyWindow(this);
        if (!Modules.gate(this, Modules.QCHECK)) return;
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 60));
        ScrollView sv = new ScrollView(this);
        sv.addView(page);
        setContentView(sv);
        He.rtl(this);
        Intent in = getIntent();
        if (in.hasExtra(EXTRA_JSON)) { show(in.getStringExtra(EXTRA_NAME), Store.obj(in.getStringExtra(EXTRA_JSON))); return; }
        Uri u = in.getData();
        if (u == null && Intent.ACTION_SEND.equals(in.getAction())) u = in.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u != null) ask(u, in.getType());
        else start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (reg != null) reg.remove();
    }

    // ------------------------------------------------------------------ start: history + choose a file

    private void start() {
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83D\uDD0D " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05E9\u05E7\u05D9\u05D1\u05DC\u05EA\u05D9")));
        page.addView(Ui.text(this, T.t("\u05E7\u05D9\u05D1\u05DC\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u05DE\u05E1\u05E4\u05E7 (PDF, \u05D5\u05D5\u05E8\u05D3 \u05D0\u05D5 \u05E6\u05D9\u05DC\u05D5\u05DD)? \u05D4-AI \u05E7\u05D5\u05E8\u05D0 \u05D0\u05D5\u05EA\u05D4, \u05D1\u05D5\u05D3\u05E7 \u05DB\u05DC \u05E9\u05D5\u05E8\u05D4 \u05DE\u05D5\u05DC \u05DE\u05D7\u05D9\u05E8\u05D9 \u05D4\u05E9\u05D5\u05E7 \u05D1\u05D0\u05E8\u05E5, \u05D1\u05D5\u05D3\u05E7 \u05D0\u05EA \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D5\u05D0\u05D5\u05DE\u05E8 \u05DE\u05D4 \u05D7\u05E1\u05E8 \u05D5\u05E2\u05DC \u05DE\u05D4 \u05DB\u05D3\u05D0\u05D9 \u05DC\u05D4\u05EA\u05DE\u05E7\u05D7."), 14, Theme.TEXT_SECONDARY, false));
        android.widget.Button pick = Theme.primaryButton(this, "\uD83D\uDCC4 " + T.t("\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D1\u05E5 \u05D4\u05E6\u05E2\u05D4"));
        pick.setOnClickListener(v -> pickFile());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 14);
        page.addView(pick, lp);
        LinearLayout two = new LinearLayout(this);
        two.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.Button sc = Theme.secondaryButton(this, "\uD83D\uDCD1 " + T.t("\u05E1\u05E8\u05D5\u05E7 \u05DE\u05E1\u05DE\u05DA"));
        sc.setOnClickListener(v -> scanDoc());
        android.widget.Button ph = Theme.secondaryButton(this, "\uD83D\uDCF8 " + T.t("\u05E6\u05DC\u05DD"));
        ph.setOnClickListener(v -> photo());
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, -2, 1f);
        hp.setMarginStart(Ui.dp(this, 4)); hp.setMarginEnd(Ui.dp(this, 4));
        two.addView(sc, hp);
        two.addView(ph, new LinearLayout.LayoutParams(hp));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Ui.dp(this, 8);
        page.addView(two, tp);
        page.addView(Ui.text(this, T.t("\u05E1\u05E8\u05D9\u05E7\u05D4: \u05DE\u05D6\u05D4\u05D4 \u05D0\u05EA \u05D3\u05E3 \u05D4\u05D4\u05E6\u05E2\u05D4, \u05DE\u05D9\u05D9\u05E9\u05E8 \u05D5\u05DE\u05E0\u05E7\u05D4, \u05DB\u05DE\u05D4 \u05E2\u05DE\u05D5\u05D3\u05D9\u05DD \u05DC\u05E7\u05D5\u05D1\u05E5 PDF \u05D0\u05D7\u05D3 (\u05D0\u05E4\u05E9\u05E8 \u05D2\u05DD \u05DC\u05D9\u05D9\u05D1\u05D0 \u05DE\u05D4\u05D2\u05DC\u05E8\u05D9\u05D4)."), 12, Theme.TEXT_SECONDARY, false));
        page.addView(Ui.text(this, "\uD83D\uDCB8 " + T.t("\u05E2\u05DC\u05D5\u05EA AI \u05DE\u05E9\u05D5\u05E2\u05E8\u05EA: \u05DB-\u20AA0.2\u20131 \u05DC\u05D1\u05D3\u05D9\u05E7\u05D4 (\u05EA\u05DC\u05D5\u05D9 \u05D1\u05D0\u05D5\u05E8\u05DA \u05D4\u05D4\u05E6\u05E2\u05D4 \u05D5\u05D1\u05DE\u05E1\u05E4\u05E8 \u05D7\u05D9\u05E4\u05D5\u05E9\u05D9 \u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD). \u05D4\u05E2\u05DC\u05D5\u05EA \u05D4\u05DE\u05D3\u05D5\u05D9\u05E7\u05EA \u05DE\u05D5\u05E6\u05D2\u05EA \u05D1\u05EA\u05D5\u05E6\u05D0\u05D4."), 12, Theme.TEXT_TERTIARY, false));
        page.addView(Ui.text(this, T.t("\u05D8\u05D9\u05E4: \u05D0\u05E4\u05E9\u05E8 \u05D2\u05DD \u05DC\u05E9\u05EA\u05E3 \u05D9\u05E9\u05E8 \u05DE\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 / \u05DE\u05D4\u05DE\u05D9\u05D9\u05DC: \u05E9\u05EA\u05E3 \u2190 On IT \u2190 \"\uD83D\uDD0D \u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8\"."), 12, Theme.TEXT_TERTIARY, false));
        JSONArray h = history(this);
        if (h.length() > 0) {
            TextView t = Theme.sectionHeader(this, T.t("\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05E7\u05D5\u05D3\u05DE\u05D5\u05EA"));
            page.addView(t);
            for (int i = 0; i < h.length(); i++) {
                final JSONObject x = h.optJSONObject(i);
                if (x == null) continue;
                JSONObject r = Store.obj(x.optString("json"));
                String sub = new java.text.SimpleDateFormat("dd/MM/yy HH:mm", Locale.ROOT).format(new java.util.Date(x.optLong("at")))
                        + " \u00B7 " + verdictName(r.optString("overall")) + (r.optString("supplier").isEmpty() ? "" : " \u00B7 " + r.optString("supplier"));
                page.addView(Ui.rowCard(this, x.optString("name"), sub, verdictIcon(r.optString("overall")), verdictColor(r.optString("overall")),
                        v -> show(x.optString("name"), Store.obj(x.optString("json")))));
            }
        }
    }

    private static final int REQ_SCAN = 62, REQ_PHOTO = 63;
    private java.io.File camFile;

    /** Google's document scanner: finds the page, straightens and cleans it; all pages -> one PDF. */
    private void scanDoc() {
        try {
            com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions o = new com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
                    .setGalleryImportAllowed(true).setPageLimit(15)
                    .setResultFormats(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
                    .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL).build();
            com.google.mlkit.vision.documentscanner.GmsDocumentScanning.getClient(o).getStartScanIntent(this)
                    .addOnSuccessListener(is -> { try { startIntentSenderForResult(is, REQ_SCAN, null, 0, 0, 0); } catch (Exception e) { photo(); } })
                    .addOnFailureListener(e -> { Toast.makeText(this, T.t("\u05D4\u05E1\u05D5\u05E8\u05E7 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u2013 \u05E4\u05D5\u05EA\u05D7 \u05DE\u05E6\u05DC\u05DE\u05D4"), Toast.LENGTH_SHORT).show(); photo(); });
        } catch (Throwable e) { photo(); }
    }

    private void photo() {
        java.io.File dir = new java.io.File(getCacheDir(), "share");
        dir.mkdirs();
        camFile = new java.io.File(dir, "quote_" + System.currentTimeMillis() + ".jpg");
        Uri u = FilesProvider.uriFor(camFile);
        Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, u)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(android.content.ClipData.newRawUri("photo", u));
        try { startActivityForResult(i, REQ_PHOTO); } catch (Exception e) { Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D9\u05EA \u05DE\u05E6\u05DC\u05DE\u05D4"), Toast.LENGTH_SHORT).show(); }
    }

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "image/*"});
        try { startActivityForResult(i, REQ_FILE); } catch (Exception e) { Toast.makeText(this, T.t("\u05DC\u05D0 \u05E0\u05D9\u05EA\u05DF \u05DC\u05E4\u05EA\u05D5\u05D7 \u05E7\u05D5\u05D1\u05E5"), Toast.LENGTH_LONG).show(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE && res == RESULT_OK && data != null && data.getData() != null) ask(data.getData(), getContentResolver().getType(data.getData()));
        else if (req == REQ_SCAN && res == RESULT_OK && data != null) {
            com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult r = com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult.fromActivityResultIntent(data);
            if (r != null && r.getPdf() != null) ask(r.getPdf().getUri(), "application/pdf");
        } else if (req == REQ_PHOTO && res == RESULT_OK && camFile != null && camFile.length() > 0) ask(FilesProvider.uriFor(camFile), "image/jpeg");
    }

    // ------------------------------------------------------------------ send

    /** An optional note ("for 20 workstations", "we got another offer at 9,000") before sending. */
    private void ask(final Uri u, final String type) {
        if (!(Sync.on() && Modules.on(this, Modules.AI) && Cloud.user() != null)) {
            page.removeAllViews();
            page.addView(Theme.header(this, "\uD83D\uDD0D " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8")));
            page.addView(Ui.text(this, "\u26A0\uFE0F " + T.t("\u05D4\u05D1\u05D3\u05D9\u05E7\u05D4 \u05E0\u05E2\u05E9\u05D9\u05EA \u05D1-AI \u05D3\u05E8\u05DA \u05E2\u05E0\u05DF \u05D4\u05E6\u05D5\u05D5\u05EA: \u05E6\u05E8\u05D9\u05DA \u05DC\u05D4\u05D9\u05D5\u05EA \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05E2\u05E0\u05DF \u05D5\u05E9\u05DE\u05D5\u05D3\u05D5\u05DC \u05D4-AI \u05E4\u05E2\u05D9\u05DC (\u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \uD83E\uDDE9 \u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD)."), 15, Theme.WARNING, false));
            return;
        }
        final EditText note = new EditText(this);
        note.setHint(T.t("\u05D4\u05E2\u05E8\u05D4 \u05DC-AI (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4): \u05DC\u05DE\u05D4 \u05D4\u05D4\u05E6\u05E2\u05D4, \u05DB\u05DE\u05D5\u05D9\u05D5\u05EA, \u05D4\u05E6\u05E2\u05D4 \u05DE\u05EA\u05D7\u05E8\u05D4\u2026"));
        note.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        note.setTextColor(Theme.TEXT_PRIMARY);
        note.setHintTextColor(Theme.TEXT_SECONDARY);
        LinearLayout f = new LinearLayout(this);
        f.setPadding(Ui.dp(this, 18), Ui.dp(this, 6), Ui.dp(this, 18), 0);
        f.addView(note, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this).setTitle("\uD83D\uDD0D " + T.t("\u05DC\u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05D4\u05D4\u05E6\u05E2\u05D4?")).setMessage(name(u))
                .setView(f)
                .setPositiveButton(T.t("\u05D1\u05D3\u05D5\u05E7"), (d, w) -> send(u, type, note.getText().toString().trim()))
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), (d, w) -> { if (page.getChildCount() == 0) finish(); })
                .setOnCancelListener(d -> { if (page.getChildCount() == 0) finish(); })
                .show();
    }

    private String name(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Exception ignored) { Err.log(ignored); }
        String n = u.getLastPathSegment();
        return n == null ? T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8") : n;
    }

    private void send(Uri u, String type, String note) {
        final String fname = name(u);
        progress(fname, T.t("\u05DE\u05E2\u05DC\u05D4 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5\u2026"));
        new Thread(() -> {
            try {
                byte[] data;
                try (java.io.InputStream is = getContentResolver().openInputStream(u)) { data = ClientStore.readAll(is); }
                String lower = fname.toLowerCase(Locale.ROOT), ty = type == null ? "" : type.toLowerCase(Locale.ROOT);
                String mime;
                byte[] payload = data;
                if (data.length > 4 && data[0] == '%' && data[1] == 'P' && data[2] == 'D' && data[3] == 'F') mime = "application/pdf";
                else if (data.length > 2 && data[0] == 'P' && data[1] == 'K') {   // .docx
                    String t = docxText(data);
                    if (t == null || t.trim().isEmpty()) throw new Exception(T.t("\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4\u05D5\u05D5\u05E8\u05D3"));
                    mime = "text/plain";
                    payload = t.getBytes(StandardCharsets.UTF_8);
                } else if (ty.startsWith("image/") || lower.matches(".*\\.(jpg|jpeg|png|webp)$")) {
                    mime = ty.equals("image/png") || lower.endsWith(".png") ? "image/png" : ty.equals("image/webp") || lower.endsWith(".webp") ? "image/webp" : "image/jpeg";
                    if (data.length > 3500000) { payload = shrink(data); mime = "image/jpeg"; }
                } else if (lower.endsWith(".doc")) throw new Exception(T.t("\u05E7\u05D5\u05D1\u05E5 \u05D5\u05D5\u05E8\u05D3 \u05D9\u05E9\u05DF (.doc) \u2013 \u05E9\u05DE\u05D5\u05E8 \u05D0\u05D5\u05EA\u05D5 \u05DB-docx \u05D0\u05D5 PDF \u05D5\u05E9\u05EA\u05E3 \u05E9\u05D5\u05D1"));
                else {
                    String t = new String(data, StandardCharsets.UTF_8);
                    mime = "text/plain";
                    if (t.indexOf('\uFFFD') >= 0 && t.indexOf('\uFFFD') < 200) throw new Exception(T.t("\u05E1\u05D5\u05D2 \u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05E0\u05EA\u05DE\u05DA \u2013 PDF, \u05D5\u05D5\u05E8\u05D3 (docx) \u05D0\u05D5 \u05EA\u05DE\u05D5\u05E0\u05D4"));
                }
                String b64 = Base64.encodeToString(payload, Base64.NO_WRAP);
                int n = (b64.length() + PART - 1) / PART;
                if (n > 11) throw new Exception(T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05D2\u05D3\u05D5\u05DC \u05DE\u05D3\u05D9 (\u05E2\u05D3 \u05DB-7MB)"));
                DocumentReference ref = Cloud.col("aiReq").document();
                String uid = Cloud.user().getUid();
                WriteBatch wb = com.google.firebase.firestore.FirebaseFirestore.getInstance().batch();
                for (int i = 0; i < n; i++) {
                    Map<String, Object> p = new HashMap<>();
                    p.put("by", uid);
                    p.put("i", i);
                    p.put("b", b64.substring(i * PART, Math.min(b64.length(), (i + 1) * PART)));
                    p.put("at", System.currentTimeMillis());
                    wb.set(ref.collection("parts").document(String.valueOf(i)), p);
                }
                final String m2 = mime;
                final int parts = n;
                wb.commit().addOnSuccessListener(x -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("text", fname.length() > 200 ? fname.substring(0, 200) : fname);
                    m.put("q", note.length() > 500 ? note.substring(0, 500) : note);
                    m.put("kind", "quote");
                    m.put("mime", m2);
                    m.put("parts", parts);
                    m.put("lang", T.lang());
                    m.put("by", uid);
                    m.put("at", System.currentTimeMillis());
                    ref.set(m).addOnSuccessListener(y -> { progress(fname, T.t("\u05D4-AI \u05E7\u05D5\u05E8\u05D0 \u05D5\u05D1\u05D5\u05D3\u05E7 \u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05D1\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8\u2026 (\u05E2\u05D3 2 \u05D3\u05E7\u05D5\u05EA)")); listen(ref, fname); })
                            .addOnFailureListener(e -> fail(fname, String.valueOf(e.getMessage())));
                }).addOnFailureListener(e -> fail(fname, String.valueOf(e.getMessage())));
            } catch (Exception e) {
                runOnUiThread(() -> fail(fname, String.valueOf(e.getMessage())));
            }
        }).start();
    }

    private static byte[] shrink(byte[] jpg) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = 2;
        android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeByteArray(jpg, 0, jpg.length, o);
        if (bm == null) return jpg;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out);
        return out.toByteArray();
    }

    static String docxText(byte[] data) {
        try {
            java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(data));
            java.util.zip.ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (e.getName().equals("word/document.xml")) {
                    String xml = new String(ClientStore.readAll(z), StandardCharsets.UTF_8);
                    xml = xml.replaceAll("</w:p>", "\n").replaceAll("</w:tc>", " | ").replaceAll("<w:tab/>", "\t").replaceAll("<[^>]+>", "");
                    return xml.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").trim();
                }
            }
        } catch (Exception ignored) { Err.log(ignored); }
        return null;
    }

    private void listen(DocumentReference ref, final String fname) {
        reg = ref.addSnapshotListener((d, e) -> {
            if (d == null || d.getString("status") == null) return;
            if (reg != null) { reg.remove(); reg = null; }
            if ("error".equals(d.getString("status"))) {
                String er = String.valueOf(d.getString("error"));
                fail(fname, "daily_limit".equals(er) ? T.t("\u05D4\u05D2\u05E2\u05EA\u05DD \u05DC\u05EA\u05E7\u05E8\u05EA \u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05D4-AI \u05D4\u05D9\u05D5\u05DE\u05D9\u05EA") : "not_configured".equals(er) ? T.t("\u05D4-AI \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05D5\u05D2\u05D3\u05E8 \u05D1\u05E9\u05E8\u05EA")
                        : "not_read".equals(er) ? T.t("\u05DC\u05D0 \u05D4\u05E6\u05DC\u05D7\u05EA\u05D9 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05D5\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DE\u05D4\u05E7\u05D5\u05D1\u05E5") : er);
                return;
            }
            String json = d.getString("quoteJson");
            JSONObject r = Store.obj(json == null ? "{}" : json);
            try {
                Double ci = d.getDouble("costIls"), cu = d.getDouble("costUsd");
                Long sr = d.getLong("searches");
                if (ci != null) r.put("_cost", new JSONObject().put("ils", ci).put("usd", cu == null ? 0 : cu).put("searches", sr == null ? 0 : sr));
            } catch (Exception ignored) { Err.log(ignored); }
            remember(this, fname, r);
            show(fname, r);
        });
    }

    private void progress(String fname, String msg) {
        runOnUiThread(() -> {
            page.removeAllViews();
            page.addView(Theme.header(this, "\uD83D\uDD0D " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8")));
            page.addView(Ui.text(this, "\uD83D\uDCC4 " + fname, 15, Theme.TEXT_PRIMARY, true));
            android.widget.ProgressBar pb = new android.widget.ProgressBar(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            lp.topMargin = Ui.dp(this, 24);
            page.addView(pb, lp);
            TextView t = Ui.text(this, msg, 14, Theme.TEXT_SECONDARY, false);
            t.setGravity(Gravity.CENTER);
            page.addView(t);
        });
    }

    private void fail(String fname, String msg) {
        runOnUiThread(() -> {
            page.removeAllViews();
            page.addView(Theme.header(this, "\uD83D\uDD0D " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8")));
            page.addView(Ui.text(this, "\uD83D\uDCC4 " + fname, 15, Theme.TEXT_PRIMARY, true));
            page.addView(Ui.text(this, "\u26A0\uFE0F " + msg, 15, Theme.DANGER, false));
            android.widget.Button again = Theme.secondaryButton(this, "\uD83D\uDCC4 " + T.t("\u05E7\u05D5\u05D1\u05E5 \u05D0\u05D7\u05E8"));
            again.setOnClickListener(v -> pickFile());
            page.addView(again);
        });
    }

    // ------------------------------------------------------------------ the result

    static String verdictIcon(String v) {
        return "ok".equals(v) ? "\u2705" : "high".equals(v) ? "\uD83D\uDD3A" : "low".equals(v) ? "\uD83D\uDD3B" : "mixed".equals(v) ? "\u2696\uFE0F" : "\u2754";
    }

    static int verdictColor(String v) {
        return "ok".equals(v) ? Theme.MINT : "high".equals(v) ? Theme.DANGER : "low".equals(v) ? Theme.WARNING : "mixed".equals(v) ? Theme.WARNING : Theme.TEXT_SECONDARY;
    }

    static String verdictName(String v) {
        return "ok".equals(v) ? T.t("\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05E1\u05D1\u05D9\u05E8\u05D9\u05DD") : "high".equals(v) ? T.t("\u05D9\u05E7\u05E8 \u05DE\u05D4\u05E9\u05D5\u05E7") : "low".equals(v) ? T.t("\u05D6\u05D5\u05DC \u05DE\u05D4\u05E9\u05D5\u05E7 \u2013 \u05DC\u05D1\u05D3\u05D5\u05E7") : "mixed".equals(v) ? T.t("\u05D7\u05DC\u05E7 \u05E1\u05D1\u05D9\u05E8, \u05D7\u05DC\u05E7 \u05D9\u05E7\u05E8") : T.t("\u05DC\u05D0 \u05D1\u05E8\u05D5\u05E8");
    }

    private static String money(double v) {
        if (v == 0) return "\u2014";
        return String.format(Locale.ROOT, v == Math.rint(v) ? "\u20AA%,.0f" : "\u20AA%,.2f", v);
    }

    private LinearLayout card(int stroke) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.SURFACE_RAISED);
        g.setCornerRadius(Ui.dp(this, 12));
        if (stroke != 0) g.setStroke(Ui.dp(this, 1), stroke);
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        c.setLayoutParams(lp);
        return c;
    }

    private void show(final String fname, final JSONObject r) {
        page.removeAllViews();
        page.addView(Theme.header(this, "\uD83D\uDD0D " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8")));
        page.addView(Ui.text(this, "\uD83D\uDCC4 " + fname + (r.optString("supplier").isEmpty() ? "" : "\n\uD83C\uDFE2 " + r.optString("supplier"))
                + (r.optString("date").isEmpty() ? "" : "  \u00B7  " + r.optString("date")), 14, Theme.TEXT_SECONDARY, false));

        String ov = r.optString("overall");
        LinearLayout sum = card(verdictColor(ov));
        sum.addView(Ui.text(this, verdictIcon(ov) + " " + verdictName(ov), 18, verdictColor(ov), true));
        if (!r.optString("summary").isEmpty()) sum.addView(Ui.text(this, r.optString("summary"), 14, Theme.TEXT_PRIMARY, false));
        String vat = r.optString("vat");
        sum.addView(Ui.text(this, T.t("\u05DE\u05E2\u05F4\u05DE: ") + ("included".equals(vat) ? T.t("\u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DB\u05D5\u05DC\u05DC\u05D9\u05DD") : "excluded".equals(vat) ? T.t("\u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\u05F4\u05DE") : T.t("\u05DC\u05D0 \u05DE\u05E6\u05D5\u05D9\u05DF")), 12, Theme.TEXT_SECONDARY, false));
        page.addView(sum);

        JSONObject tot = r.optJSONObject("totals");
        if (tot != null && (!tot.optBoolean("math_ok", true) || !tot.optString("note").isEmpty())) {
            LinearLayout c = card(tot.optBoolean("math_ok", true) ? 0 : Theme.DANGER);
            c.addView(Ui.text(this, (tot.optBoolean("math_ok", true) ? "\uD83E\uDDEE " + T.t("\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05EA\u05E7\u05D9\u05DF") : "\uD83E\uDDEE " + T.t("\u05D8\u05E2\u05D5\u05EA \u05D1\u05D7\u05E9\u05D1\u05D5\u05DF!")), 15, tot.optBoolean("math_ok", true) ? Theme.MINT : Theme.DANGER, true));
            if (!tot.optString("note").isEmpty()) c.addView(Ui.text(this, tot.optString("note"), 13, Theme.TEXT_PRIMARY, false));
            if (tot.optDouble("stated_total", 0) > 0) c.addView(Ui.text(this, T.t("\u05E1\u05D4\u05F4\u05DB \u05D1\u05D4\u05E6\u05E2\u05D4: ") + money(tot.optDouble("stated_total", 0)), 12, Theme.TEXT_SECONDARY, false));
            page.addView(c);
        }

        JSONArray items = r.optJSONArray("items");
        if (items != null && items.length() > 0) {
            page.addView(Theme.sectionHeader(this, T.t("\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD") + " (" + items.length() + ")"));
            for (int i = 0; i < items.length(); i++) {
                JSONObject x = items.optJSONObject(i);
                if (x == null) continue;
                String v = x.optString("verdict");
                LinearLayout c = card("high".equals(v) ? Theme.DANGER : 0);
                c.addView(Ui.text(this, verdictIcon(v) + " " + x.optString("name"), 15, Theme.TEXT_PRIMARY, true));
                String line = T.t("\u05DB\u05DE\u05D5\u05EA ") + fmtQty(x.optDouble("qty", 1)) + "  \u00B7  " + T.t("\u05DC\u05D9\u05D7\u05D9\u05D3\u05D4 ") + money(x.optDouble("unit", 0))
                        + (x.optDouble("total", 0) > 0 ? "  \u00B7  " + T.t("\u05E1\u05D4\u05F4\u05DB ") + money(x.optDouble("total", 0)) : "");
                c.addView(Ui.text(this, line, 13, Theme.TEXT_SECONDARY, false));
                if (x.optDouble("high", 0) > 0)
                    c.addView(Ui.text(this, "\uD83D\uDCCA " + T.t("\u05D1\u05E9\u05D5\u05E7: ") + money(x.optDouble("low", 0)) + " \u2013 " + money(x.optDouble("high", 0)) + T.t(" \u05DC\u05D9\u05D7\u05D9\u05D3\u05D4, \u05DC\u05E4\u05E0\u05D9 \u05DE\u05E2\u05F4\u05DE")
                            + (x.optString("source").isEmpty() ? "" : " (" + x.optString("source") + ")"), 13, verdictColor(v), false));
                if (!x.optString("note").isEmpty()) c.addView(Ui.text(this, x.optString("note"), 13, Theme.TEXT_PRIMARY, false));
                page.addView(c);
            }
        }
        list(T.t("\uD83D\uDCAC \u05E2\u05DC \u05DE\u05D4 \u05DC\u05D4\u05EA\u05DE\u05E7\u05D7 / \u05DE\u05D4 \u05DC\u05E9\u05D0\u05D5\u05DC"), r.optJSONArray("tips"));
        list(T.t("\uD83D\uDCCB \u05D7\u05E1\u05E8 \u05D1\u05D4\u05E6\u05E2\u05D4"), r.optJSONArray("missing"));
        page.addView(Ui.text(this, "\uD83C\uDF10 " + T.t("\u05D8\u05D5\u05D5\u05D7\u05D9 \u05D4\u05DE\u05D7\u05D9\u05E8\u05D9\u05DD \u05DE\u05D4\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8 (AI) \u2013 \u05D4\u05E2\u05E8\u05DB\u05D4 \u05D1\u05DC\u05D1\u05D3; \u05DB\u05D3\u05D0\u05D9 \u05DC\u05D0\u05DE\u05EA \u05DC\u05E4\u05E0\u05D9 \u05D4\u05D7\u05DC\u05D8\u05D4."), 12, Theme.TEXT_TERTIARY, false));
        JSONObject ct = r.optJSONObject("_cost");
        if (ct != null) page.addView(Ui.text(this, "\uD83D\uDCB8 " + T.t("\u05E2\u05DC\u05D5\u05EA \u05D4-AI \u05DC\u05D1\u05D3\u05D9\u05E7\u05D4 \u05D4\u05D6\u05D5: \u05DB-\u20AA") + String.format(Locale.ROOT, "%.2f", ct.optDouble("ils"))
                + " ($" + String.format(Locale.ROOT, "%.3f", ct.optDouble("usd")) + ")" + (ct.optInt("searches") > 0 ? " \u00B7 " + ct.optInt("searches") + T.t(" \u05D7\u05D9\u05E4\u05D5\u05E9\u05D9 \u05DE\u05D7\u05D9\u05E8") : ""), 12, Theme.TEXT_TERTIARY, false));

        LinearLayout bar = new LinearLayout(this);
        android.widget.Button share = Theme.primaryButton(this, "\uD83D\uDCE4 " + T.t("\u05E9\u05EA\u05E3"));
        share.setOnClickListener(v -> WebLinks.share(this, text(fname, r)));
        android.widget.Button task = Theme.secondaryButton(this, "\u2705 " + T.t("\u05DC\u05DE\u05E9\u05D9\u05DE\u05D4"));
        task.setOnClickListener(v -> {
            Tasks.Task t = new Tasks.Task();
            t.title = T.t("\u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8: ") + (r.optString("supplier").isEmpty() ? fname : r.optString("supplier")) + " \u2013 " + verdictName(r.optString("overall"));
            t.notes = text(fname, r);
            Tasks.save(this, t);
            startActivity(new Intent(this, TasksActivity.class).putExtra(Tasks.EXTRA_ID, t.id));
        });
        android.widget.Button other = Theme.secondaryButton(this, "\uD83D\uDCC4 " + T.t("\u05E2\u05D5\u05D3"));
        other.setOnClickListener(v -> pickFile());
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, -2, 1f);
        bl.setMarginEnd(Ui.dp(this, 6));
        bar.addView(share, bl);
        bar.addView(task, new LinearLayout.LayoutParams(0, -2, 1f) {{ setMarginEnd(Ui.dp(QuoteCheckActivity.this, 6)); }});
        bar.addView(other, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 14);
        page.addView(bar, lp);
        android.widget.Button att = Theme.primaryButton(this, "\uD83D\uDCCE " + T.t("\u05E6\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4 / \u05DC\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05E4\u05EA\u05D5\u05D7"));
        att.setOnClickListener(v -> attach(this, fname, r, null));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = Ui.dp(this, 8);
        page.addView(att, al);
    }

    // ------------------------------------------------------------------ attach the summary to an open ticket or project

    /** Lets the user pick an open ticket or project and attaches the check's summary to it. */
    static void attach(final Activity a, final String fname, final JSONObject r, final Runnable done) {
        final java.util.List<String> names = new java.util.ArrayList<>();
        final java.util.List<Object> targets = new java.util.ArrayList<>();
        try {
            for (TicketDb.Ticket t : TicketDb.get(a).all()) {
                if ("Closed".equals(t.status)) continue;
                names.add("\uD83C\uDFAB #" + t.id + " " + t.title + (t.clientName.isEmpty() ? "" : " \u00B7 " + t.clientName));
                targets.add(t.id);
            }
        } catch (Exception ignored) { Err.log(ignored); }
        JSONArray ps = ProjectsActivity.Store.all(a);
        for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p == null || "done".equals(p.optString("status")) || p.optBoolean("deleted")) continue;
            names.add("\uD83D\uDCC1 " + (p.optString("name").isEmpty() ? T.t("\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05DC\u05DC\u05D0 \u05E9\u05DD") : p.optString("name")) + (p.optString("client").isEmpty() ? "" : " \u00B7 " + p.optString("client")));
            targets.add(p);
        }
        if (names.isEmpty()) { Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D0\u05D5 \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD \u05E4\u05EA\u05D5\u05D7\u05D9\u05DD"), Toast.LENGTH_LONG).show(); return; }
        final String sup = r.optString("supplier").isEmpty() ? fname : r.optString("supplier");
        new AlertDialog.Builder(a).setTitle("\uD83D\uDCCE " + T.t("\u05DC\u05E6\u05E8\u05E3 \u05D0\u05EA \u05D4\u05D1\u05D3\u05D9\u05E7\u05D4 \u05E9\u05DC ") + sup)
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    Object o = targets.get(w);
                    if (o instanceof Long) {
                        TicketDb.get(a).addNote((Long) o, text(fname, r));
                        Toast.makeText(a, "\u2713 " + T.t("\u05E6\u05D5\u05E8\u05E3 \u05DC\u05D4\u05E2\u05E8\u05D5\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4"), Toast.LENGTH_SHORT).show();
                    } else {
                        try {
                            JSONObject p = (JSONObject) o;
                            JSONArray q = p.optJSONArray("quotes");
                            if (q == null) q = new JSONArray();
                            JSONObject tot = r.optJSONObject("totals");
                            q.put(new JSONObject().put("at", System.currentTimeMillis()).put("file", fname).put("supplier", sup)
                                    .put("overall", r.optString("overall")).put("summary", r.optString("summary"))
                                    .put("total", tot == null ? 0 : tot.optDouble("stated_total", 0)).put("text", text(fname, r)));
                            p.put("quotes", q);
                            p.put("updated", System.currentTimeMillis());
                            ProjectsActivity.Store.save(a, p.toString());
                            Toast.makeText(a, "\u2713 " + T.t("\u05E6\u05D5\u05E8\u05E3 \u05DC\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 (\u05DC\u05E9\u05D5\u05E0\u05D9\u05EA \u05EA\u05E7\u05E6\u05D9\u05D1)"), Toast.LENGTH_SHORT).show();
                        } catch (Exception e) { Toast.makeText(a, T.t("\u05DC\u05D0 \u05E6\u05D5\u05E8\u05E3: ") + e.getMessage(), Toast.LENGTH_LONG).show(); }
                    }
                    if (done != null) done.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    /** From a ticket: pick one of the saved checks and attach its summary to this ticket. */
    static void pickFor(final Activity a, final long ticketId, final Runnable done) {
        final JSONArray h = history(a);
        if (h.length() == 0) { Toast.makeText(a, T.t("\u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8 \u2013 \u05D1\u05D5\u05D3\u05E7\u05D9\u05DD \u05D1\"\u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8\" \u2190 \"\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05D4 \u05E9\u05E7\u05D9\u05D1\u05DC\u05EA\u05D9\""), Toast.LENGTH_LONG).show(); return; }
        String[] items = new String[h.length()];
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
        for (int i = 0; i < h.length(); i++) {
            JSONObject x = h.optJSONObject(i), r = Store.obj(x.optString("json"));
            items[i] = verdictIcon(r.optString("overall")) + " " + (r.optString("supplier").isEmpty() ? x.optString("name") : r.optString("supplier")) + " \u00B7 " + f.format(new java.util.Date(x.optLong("at")));
        }
        new AlertDialog.Builder(a).setTitle("\uD83D\uDD0D " + T.t("\u05D0\u05D9\u05D6\u05D5 \u05D1\u05D3\u05D9\u05E7\u05D4 \u05DC\u05E6\u05E8\u05E3?"))
                .setItems(items, (d, w) -> {
                    JSONObject x = h.optJSONObject(w);
                    TicketDb.get(a).addNote(ticketId, text(x.optString("name"), Store.obj(x.optString("json"))));
                    Toast.makeText(a, "\u2713 " + T.t("\u05E6\u05D5\u05E8\u05E3 \u05DC\u05D4\u05E2\u05E8\u05D5\u05EA \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4"), Toast.LENGTH_SHORT).show();
                    if (done != null) done.run();
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private static String fmtQty(double q) { return q == Math.rint(q) ? String.valueOf((long) q) : String.valueOf(q); }

    private void list(String title, JSONArray a) {
        if (a == null || a.length() == 0) return;
        LinearLayout c = card(0);
        c.addView(Ui.text(this, title, 15, Theme.TEXT_PRIMARY, true));
        for (int i = 0; i < a.length(); i++) c.addView(Ui.text(this, "\u2022 " + a.optString(i), 13, Theme.TEXT_PRIMARY, false));
        page.addView(c);
    }

    static String text(String fname, JSONObject r) {
        StringBuilder s = new StringBuilder("\uD83D\uDD0D " + T.t("\u05D1\u05D3\u05D9\u05E7\u05EA \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8") + ": " + (r.optString("supplier").isEmpty() ? fname : r.optString("supplier")) + "\n");
        s.append(verdictIcon(r.optString("overall"))).append(" ").append(verdictName(r.optString("overall"))).append("\n");
        if (!r.optString("summary").isEmpty()) s.append(r.optString("summary")).append("\n");
        JSONArray items = r.optJSONArray("items");
        if (items != null) for (int i = 0; i < items.length(); i++) {
            JSONObject x = items.optJSONObject(i);
            if (x == null) continue;
            s.append("\n").append(verdictIcon(x.optString("verdict"))).append(" ").append(x.optString("name")).append(" \u2013 ").append(money(x.optDouble("unit", 0)));
            if (x.optDouble("high", 0) > 0) s.append(" (").append(T.t("\u05E9\u05D5\u05E7: ")).append(money(x.optDouble("low", 0))).append("\u2013").append(money(x.optDouble("high", 0))).append(")");
            if (!x.optString("note").isEmpty()) s.append("\n   ").append(x.optString("note"));
        }
        JSONObject tot = r.optJSONObject("totals");
        if (tot != null && !tot.optBoolean("math_ok", true)) s.append("\n\n\uD83E\uDDEE ").append(T.t("\u05D8\u05E2\u05D5\u05EA \u05D1\u05D7\u05E9\u05D1\u05D5\u05DF: ")).append(tot.optString("note"));
        JSONArray tips = r.optJSONArray("tips");
        if (tips != null && tips.length() > 0) { s.append("\n\n\uD83D\uDCAC "); for (int i = 0; i < tips.length(); i++) s.append(i == 0 ? "" : "\n\u2022 ").append(i == 0 ? "\u2022 " : "").append(tips.optString(i)); }
        JSONArray miss = r.optJSONArray("missing");
        if (miss != null && miss.length() > 0) { s.append("\n\n\uD83D\uDCCB ").append(T.t("\u05D7\u05E1\u05E8: ")); for (int i = 0; i < miss.length(); i++) s.append(i == 0 ? "" : ", ").append(miss.optString(i)); }
        return s.toString();
    }

    // ------------------------------------------------------------------ history (last 30, on the phone)

    static JSONArray history(Context c) {
        try { return new JSONArray(CallLogger.prefs(c).getString("quote_checks", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static void remember(Context c, String name, JSONObject r) {
        JSONArray old = history(c), out = new JSONArray();
        try {
            out.put(new JSONObject().put("name", name).put("at", System.currentTimeMillis()).put("json", r.toString()));
            for (int i = 0; i < old.length() && out.length() < 30; i++) out.put(old.get(i));
        } catch (Exception ignored) { Err.log(ignored); }
        CallLogger.prefs(c).edit().putString("quote_checks", out.toString()).apply();
    }

    /** JSON helper. */
    static final class Store {
        static JSONObject obj(String s) { try { return new JSONObject(s); } catch (Exception e) { return new JSONObject(); } }
    }
}
