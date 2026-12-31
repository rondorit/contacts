package com.clientcaller.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** \uD83D\uDD10 Important links and forms: the system's management links (links.json) and the user's own items - links, phones,
 *  notes, documents and pictures - behind the fingerprint / the phone's lock. The user's items stay on this phone only,
 *  encrypted (a random key kept sealed by the Android Keystore); a backup file sealed with a password moves them to
 *  another phone or over a reinstall. Screenshots of the screen are blocked, and it locks again when the app is left. */
public class VaultActivity extends Activity {
    private static final String ALIAS = "onit_vault";
    private static final int REQ_FILE = 71, REQ_IMAGE = 72, REQ_EXPORT = 73, REQ_IMPORT = 74;
    private static final int MAX_FILE = 40 * 1024 * 1024;

    private final List<JSONObject> items = new ArrayList<>();
    private byte[] key;            // the data key, in memory only while the vault is open
    private boolean open;          // unlocked now
    private boolean away;          // a viewer / file chooser this screen opened: not a reason to lock
    private byte[] pendingExport;  // the sealed backup waiting for the place to save it
    private String filter = "";
    private LinearLayout box;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Modules.gate(this, Modules.VAULT)) return;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setTitle(T.t("\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D5\u05D8\u05E4\u05E1\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD"));
        clearTemps();
        locked();
        unlock();
    }

    @Override
    protected void onStart() {
        super.onStart();
        away = false;
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (open && !away && !isChangingConfigurations()) { open = false; key = null; items.clear(); locked(); }
    }

    @Override
    protected void onDestroy() {
        clearTemps();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ lock

    private void locked() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(Theme.CANVAS);
        TextView ic = new TextView(this);
        ic.setText("\uD83D\uDD10");
        ic.setTextSize(64);
        ic.setGravity(Gravity.CENTER);
        l.addView(ic);
        TextView t = Ui.text(this, T.t("\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D5\u05D8\u05E4\u05E1\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD \u2013 \u05E0\u05E2\u05D5\u05DC"), 18, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 16));
        l.addView(t);
        Button go = new Button(this);
        go.setText(T.t("\u05E4\u05EA\u05D7 \u05D1\u05D8\u05D1\u05D9\u05E2\u05EA \u05D0\u05E6\u05D1\u05E2 / \u05E0\u05E2\u05D9\u05DC\u05EA \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF"));
        go.setOnClickListener(v -> unlock());
        l.addView(go, new LinearLayout.LayoutParams(-2, -2));
        setContentView(l);
    }

    private void unlock() {
        AppLock.ask(this, T.t("\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D5\u05D8\u05E4\u05E1\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD"), () -> {
            if (isFinishing() || isDestroyed()) return;
            try {
                key = dataKey();
                load();
                open = true;
                render();
            } catch (Exception e) {
                Err.log(e);
                Toast.makeText(this, T.t("\u05D4\u05DB\u05E1\u05E4\u05EA \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    // ------------------------------------------------------------------ storage (this phone only, encrypted)

    private File dir() {
        File d = new File(getFilesDir(), "vault");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static SecretKey master() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        java.security.Key k = ks.getKey(ALIAS, null);
        if (k instanceof SecretKey) return (SecretKey) k;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }

    /** The random key the items are sealed with; itself kept sealed by the phone's Keystore (k.bin: iv length, iv, sealed key). */
    private byte[] dataKey() throws Exception {
        File f = new File(dir(), "k.bin");
        if (f.exists()) {
            byte[] d = read(f);
            int n = d[0];
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, master(), new GCMParameterSpec(128, d, 1, n));
            return c.doFinal(d, 1 + n, d.length - 1 - n);
        }
        byte[] k = new byte[32];
        new java.security.SecureRandom().nextBytes(k);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, master());
        byte[] iv = c.getIV(), ct = c.doFinal(k);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(iv.length);
        o.write(iv);
        o.write(ct);
        write(f, o.toByteArray());
        return k;
    }

    private static byte[] read(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) { return readAll(in, Integer.MAX_VALUE); }
    }

    private static byte[] readAll(InputStream in, int max) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        for (int n; (n = in.read(buf)) > 0; ) {
            b.write(buf, 0, n);
            if (b.size() > max) throw new java.io.IOException("too big");
        }
        return b.toByteArray();
    }

    private static void write(File f, byte[] d) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream o = new FileOutputStream(tmp)) { o.write(d); }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new java.io.IOException("cannot save " + f.getName()); }
    }

    private void load() throws Exception {
        items.clear();
        File f = new File(dir(), "index.bin");
        if (!f.exists()) return;
        JSONArray a = new JSONArray(new String(VaultBox.open(key, read(f)), StandardCharsets.UTF_8));
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) items.add(a.optJSONObject(i));
    }

    private void save() {
        try {
            JSONArray a = new JSONArray();
            for (JSONObject o : items) a.put(o);
            write(new File(dir(), "index.bin"), VaultBox.seal(key, a.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            Err.log(e);
            Toast.makeText(this, T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private File blob(JSONObject it) { return new File(dir(), it.optString("id") + ".bin"); }

    private File tempDir() { return new File(getCacheDir(), "share"); }

    /** The opened copies of documents (plain, for the viewer) are removed when the screen opens and closes. */
    private void clearTemps() {
        try {
            File[] fs = tempDir().listFiles();
            if (fs != null) for (File f : fs) if (f.getName().startsWith("vlt_")) f.delete();
        } catch (Exception e) { Err.log(e); }
    }

    // ------------------------------------------------------------------ the screen

    private static String icon(String type) {
        return "phone".equals(type) ? "\uD83D\uDCDE" : "note".equals(type) ? "\uD83D\uDCDD" : "file".equals(type) ? "\uD83D\uDCC4" : "image".equals(type) ? "\uD83D\uDDBC\uFE0F" : "\uD83D\uDD17";
    }

    private static String typeName(String type) {
        return "phone".equals(type) ? T.t("\u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05DD") : "note".equals(type) ? T.t("\u05D4\u05E2\u05E8\u05D5\u05EA \u05D5\u05E4\u05E8\u05D8\u05D9\u05DD") : "file".equals(type) ? T.t("\u05DE\u05E1\u05DE\u05DB\u05D9\u05DD \u05D5\u05D8\u05E4\u05E1\u05D9\u05DD")
                : "image".equals(type) ? T.t("\u05EA\u05DE\u05D5\u05E0\u05D5\u05EA") : T.t("\u05D4\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05E9\u05DC\u05D9");
    }

    private static String catOf(JSONObject it) {
        String c = it.optString("cat").trim();
        return c.isEmpty() ? typeName(it.optString("type")) : c;
    }

    private boolean match(String... texts) {
        if (filter.isEmpty()) return true;
        for (String t : texts) if (t != null && t.toLowerCase(Locale.ROOT).contains(filter)) return true;
        return false;
    }

    private void render() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.CANVAS);
        root.addView(Theme.header(this, "\uD83D\uDD10 " + T.t("\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D5\u05D8\u05E4\u05E1\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD")));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 4));
        final EditText q = new EditText(this);
        q.setSingleLine(true);
        q.setHint("\uD83D\uDD0D " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9"));
        q.setText(filter);
        bar.addView(q, new LinearLayout.LayoutParams(0, -2, 1f));
        Button add = new Button(this);
        add.setText("\u2795 " + T.t("\u05D4\u05D5\u05E1\u05E3"));
        add.setOnClickListener(v -> addMenu());
        bar.addView(add);
        Button more = new Button(this);
        more.setText("\u22EE");
        more.setOnClickListener(v -> moreMenu());
        bar.addView(more, new LinearLayout.LayoutParams(Ui.dp(this, 52), -2));
        root.addView(bar);
        ScrollView sv = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pd = Ui.dp(this, 14);
        box.setPadding(pd, 0, pd, pd);
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(android.text.Editable s) { filter = s.toString().trim().toLowerCase(Locale.ROOT); list(); }
        });
        list();
    }

    private void list() {
        if (box == null) return;
        box.removeAllViews();
        box.addView(Ui.text(this, T.t("\u05D4\u05E7\u05E9\u05D4 \u2013 \u05E4\u05EA\u05D9\u05D7\u05D4 \u00B7 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05E2\u05E8\u05D9\u05DB\u05D4, \u05D4\u05E2\u05EA\u05E7\u05D4, \u05E9\u05D9\u05EA\u05D5\u05E3, \u05DE\u05D7\u05D9\u05E7\u05D4. \u05D4\u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05E9\u05D4\u05D5\u05E1\u05E4\u05EA \u05E0\u05E9\u05DE\u05E8\u05D9\u05DD \u05DE\u05D5\u05E6\u05E4\u05E0\u05D9\u05DD \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4 \u05D1\u05DC\u05D1\u05D3."), 13, Ui.MUTED, false));
        // the user's own items, by category
        Map<String, List<JSONObject>> cats = new LinkedHashMap<>();
        for (JSONObject it : items) {
            if (!match(it.optString("name"), it.optString("value"), it.optString("orig"), catOf(it))) continue;
            List<JSONObject> l = cats.get(catOf(it));
            if (l == null) { l = new ArrayList<>(); cats.put(catOf(it), l); }
            l.add(it);
        }
        if (items.isEmpty()) {
            TextView e = Ui.text(this, T.t("\u05E2\u05D3\u05D9\u05D9\u05DF \u05DC\u05D0 \u05D4\u05D5\u05E1\u05E4\u05EA \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD. \u2795 \u05D4\u05D5\u05E1\u05E3: \u05E7\u05D9\u05E9\u05D5\u05E8, \u05D8\u05DC\u05E4\u05D5\u05DF, \u05DE\u05E1\u05DE\u05DA / \u05D8\u05D5\u05E4\u05E1, \u05EA\u05DE\u05D5\u05E0\u05D4 \u05D0\u05D5 \u05D4\u05E2\u05E8\u05D4."), 14, Ui.MUTED, false);
            e.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
            box.addView(e);
        }
        for (Map.Entry<String, List<JSONObject>> c : cats.entrySet()) {
            box.addView(Ui.sectionTitle(this, "\u2B50 " + c.getKey()));
            LinearLayout card = Ui.card(this);
            box.addView(card, Ui.cardParams(this));
            for (final JSONObject it : c.getValue()) {
                String type = it.optString("type");
                String sub = "file".equals(type) || "image".equals(type) ? it.optString("orig") + " \u00B7 " + size(it.optLong("size")) : it.optString("value");
                if ("note".equals(type)) sub = sub.length() > 60 ? sub.substring(0, 60).replace('\n', ' ') + "\u2026" : sub.replace('\n', ' ');
                card.addView(row(icon(type) + " " + it.optString("name"), sub, v -> openItem(it), v -> { itemMenu(it); return true; }));
            }
        }
        // the system's management links (the same list the web app shows)
        if (!Links.allowed()) return;
        try (InputStream in = getAssets().open("links.json")) {
            JSONObject rootJ = new JSONObject(new String(readAll(in, 4 * 1024 * 1024), StandardCharsets.UTF_8));
            JSONArray groups = rootJ.optJSONArray("groups");
            for (int g = 0; groups != null && g < groups.length(); g++) {
                JSONObject grp = groups.optJSONObject(g);
                JSONArray ls = grp == null ? null : grp.optJSONArray("links");
                LinearLayout card = null;
                for (int i = 0; ls != null && i < ls.length(); i++) {
                    JSONObject l = ls.optJSONObject(i);
                    if (l == null) continue;
                    final String t = l.optString("t"), u = l.optString("u");
                    if (!match(t, u, grp.optString("title"))) continue;
                    if (card == null) {
                        box.addView(Ui.sectionTitle(this, grp.optString("title")));
                        card = Ui.card(this);
                        box.addView(card, Ui.cardParams(this));
                    }
                    card.addView(row("\uD83D\uDD17 " + t, "", v -> { away = true; WebLinks.open(this, u); }, v -> { copy(t, u); return true; }));
                }
            }
        } catch (Exception e) { Err.log(e); }
    }

    private LinearLayout row(String title, String sub, android.view.View.OnClickListener tap, android.view.View.OnLongClickListener hold) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        r.addView(Ui.text(this, title, 15, Ui.TEXT, false));
        if (sub != null && !sub.isEmpty()) r.addView(Ui.text(this, sub, 12, Ui.MUTED, false));
        r.setOnClickListener(tap);
        r.setOnLongClickListener(hold);
        return r;
    }

    private static String size(long n) {
        return n >= 1024 * 1024 ? String.format(Locale.US, "%.1f MB", n / 1048576f) : Math.max(1, n / 1024) + " KB";
    }

    private void copy(String label, String text) {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
        Toast.makeText(this, T.t("\u05D4\u05D5\u05E2\u05EA\u05E7"), Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ opening an item

    private void openItem(final JSONObject it) {
        String type = it.optString("type");
        final String v = it.optString("value");
        if ("link".equals(type)) {
            away = true;
            WebLinks.open(this, v.matches("(?i)^[a-z][a-z0-9+.-]*:.*") ? v : "https://" + v);
        } else if ("phone".equals(type)) {
            final String digits = v.replaceAll("[^0-9+]", "");
            String[] o = {"\uD83D\uDCDE " + T.t("\u05D7\u05D9\u05D9\u05D2"), "\uD83D\uDCAC " + T.t("\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), "\uD83D\uDCCB " + T.t("\u05D4\u05E2\u05EA\u05E7 \u05D0\u05EA \u05D4\u05DE\u05E1\u05E4\u05E8")};
            new AlertDialog.Builder(this).setTitle(it.optString("name") + " \u00B7 " + v).setItems(o, (d, w) -> {
                if (w == 2) { copy(it.optString("name"), v); return; }
                try {
                    away = true;
                    if (w == 0) startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(digits))));
                    else {
                        String intl = digits.startsWith("+") ? digits.substring(1) : digits.startsWith("0") ? "972" + digits.substring(1) : digits;
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + intl)));
                    }
                } catch (Exception e) { Err.log(e); Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show(); }
            }).show();
        } else if ("note".equals(type)) {
            new AlertDialog.Builder(this).setTitle(it.optString("name")).setMessage(v)
                    .setPositiveButton("\uD83D\uDCCB " + T.t("\u05D4\u05E2\u05EA\u05E7"), (d, w) -> copy(it.optString("name"), v))
                    .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show();
        } else {
            File f = plainCopy(it);
            if (f == null) return;
            try {
                away = true;
                Uri u = FilesProvider.uriFor(f);
                startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime(it)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            } catch (Exception e) {
                Err.log(e);
                Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05E9\u05E4\u05D5\u05EA\u05D7\u05EA \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5 \u05D4\u05D6\u05D4"), Toast.LENGTH_LONG).show();
            }
        }
    }

    private static String mime(JSONObject it) {
        String m = it.optString("mime");
        return m.isEmpty() || "application/octet-stream".equals(m) ? TaskFiles.mime(it.optString("orig")) : m;
    }

    /** The document decrypted into the cache (for the viewer / sharing), under its own name. */
    private File plainCopy(JSONObject it) {
        try {
            byte[] d = VaultBox.open(key, read(blob(it)));
            File dirT = tempDir();
            dirT.mkdirs();
            String n = it.optString("orig").replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
            if (n.isEmpty()) n = "file";
            File f = new File(dirT, "vlt_" + it.optString("id") + "_" + n);
            try (OutputStream o = new FileOutputStream(f)) { o.write(d); }
            return f;
        } catch (Exception e) {
            Err.log(e);
            Toast.makeText(this, T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7: ") + e.getMessage(), Toast.LENGTH_LONG).show();
            return null;
        }
    }

    private void itemMenu(final JSONObject it) {
        final String type = it.optString("type");
        final boolean isFile = "file".equals(type) || "image".equals(type);
        String[] o = {"\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05D4"), isFile ? "\uD83D\uDCE4 " + T.t("\u05E9\u05D9\u05EA\u05D5\u05E3 \u05D4\u05E7\u05D5\u05D1\u05E5") : "\uD83D\uDCCB " + T.t("\u05D4\u05E2\u05EA\u05E7\u05D4"), "\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05D9\u05E7\u05D4")};
        new AlertDialog.Builder(this).setTitle(icon(type) + " " + it.optString("name")).setItems(o, (d, w) -> {
            if (w == 0) edit(it, false);
            else if (w == 1) {
                if (!isFile) { copy(it.optString("name"), it.optString("value")); return; }
                File f = plainCopy(it);
                if (f == null) return;
                away = true;
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType(mime(it)).putExtra(Intent.EXTRA_STREAM, FilesProvider.uriFor(f))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), T.t("\u05E9\u05D9\u05EA\u05D5\u05E3")));
            } else {
                new AlertDialog.Builder(this).setMessage(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \"") + it.optString("name") + T.t("\"? \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E9\u05D7\u05D6\u05E8."))
                        .setPositiveButton(T.t("\u05DE\u05D7\u05E7"), (d2, w2) -> {
                            items.remove(it);
                            if (isFile) blob(it).delete();
                            save();
                            list();
                        }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
            }
        }).show();
    }

    // ------------------------------------------------------------------ adding and editing

    private void addMenu() {
        String[] o = {"\uD83D\uDD17 " + T.t("\u05E7\u05D9\u05E9\u05D5\u05E8"), "\uD83D\uDCDE " + T.t("\u05D8\u05DC\u05E4\u05D5\u05DF"), "\uD83D\uDCC4 " + T.t("\u05DE\u05E1\u05DE\u05DA / \u05D8\u05D5\u05E4\u05E1 (\u05E7\u05D5\u05D1\u05E5)"), "\uD83D\uDDBC\uFE0F " + T.t("\u05EA\u05DE\u05D5\u05E0\u05D4"), "\uD83D\uDCDD " + T.t("\u05D4\u05E2\u05E8\u05D4 / \u05E4\u05E8\u05D8\u05D9\u05DD")};
        new AlertDialog.Builder(this).setTitle("\u2795 " + T.t("\u05DE\u05D4 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3?")).setItems(o, (d, w) -> {
            if (w == 2 || w == 3) {
                away = true;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(w == 3 ? "image/*" : "*/*");
                try { startActivityForResult(i, w == 3 ? REQ_IMAGE : REQ_FILE); } catch (Exception e) { Err.log(e); Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show(); }
                return;
            }
            try {
                edit(new JSONObject().put("type", w == 0 ? "link" : w == 1 ? "phone" : "note"), true);
            } catch (Exception e) { Err.log(e); }
        }).show();
    }

    private EditText field(LinearLayout lay, String hint, String value, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(inputType);
        lay.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    /** Name, value (address / number / text) and category; a file keeps its content and only the name / category change. */
    private void edit(final JSONObject it, final boolean isNew) {
        final String type = it.optString("type");
        final boolean isFile = "file".equals(type) || "image".equals(type);
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), 0);
        final EditText name = field(lay, T.t("\u05E9\u05DD (\u05DC\u05DE\u05E9\u05DC: \u05E0\u05D9\u05D4\u05D5\u05DC Firebase, \u05D8\u05D5\u05E4\u05E1 106, \u05D4\u05D8\u05DB\u05E0\u05D0\u05D9 \u05E9\u05DC \u05D1\u05D6\u05E7)"), it.optString("name"), InputType.TYPE_CLASS_TEXT);
        final EditText val = isFile ? null : field(lay,
                "link".equals(type) ? T.t("\u05DB\u05EA\u05D5\u05D1\u05EA (https://\u2026)") : "phone".equals(type) ? T.t("\u05DE\u05E1\u05E4\u05E8 \u05D8\u05DC\u05E4\u05D5\u05DF") : T.t("\u05D4\u05D8\u05E7\u05E1\u05D8"),
                it.optString("value"),
                "link".equals(type) ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI : "phone".equals(type) ? InputType.TYPE_CLASS_PHONE
                        : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        final EditText cat = field(lay, T.t("\u05E7\u05D8\u05D2\u05D5\u05E8\u05D9\u05D4 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4) \u2013 \u05DC\u05DE\u05E9\u05DC: \u05E7\u05D9\u05D1\u05D5\u05E5, \u05E1\u05E4\u05E7\u05D9\u05DD, \u05D0\u05D9\u05E9\u05D9"), it.optString("cat"), InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle(icon(type) + " " + (isNew ? T.t("\u05E4\u05E8\u05D9\u05D8 \u05D7\u05D3\u05E9") : T.t("\u05E2\u05E8\u05D9\u05DB\u05D4"))).setView(lay)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8"), (d, w) -> {
                    try {
                        String n = name.getText().toString().trim(), v = val == null ? "" : val.getText().toString().trim();
                        if (!isFile && v.isEmpty()) { Toast.makeText(this, T.t("\u05D7\u05E1\u05E8 \u05EA\u05D5\u05DB\u05DF \u2013 \u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8"), Toast.LENGTH_SHORT).show(); return; }
                        if (n.isEmpty()) n = isFile ? it.optString("orig") : v.length() > 40 ? v.substring(0, 40) : v;
                        it.put("name", n).put("cat", cat.getText().toString().trim());
                        if (!isFile) it.put("value", v);
                        if (isNew) { it.put("id", "v" + Long.toString(System.currentTimeMillis(), 36)).put("at", System.currentTimeMillis()); items.add(it); }
                        save();
                        list();
                    } catch (Exception e) { Err.log(e); }
                })
                .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) { pendingExport = req == REQ_EXPORT ? null : pendingExport; return; }
        final Uri u = data.getData();
        if (!open || key == null) { Toast.makeText(this, T.t("\u05D4\u05DB\u05E1\u05E4\u05EA \u05E0\u05E0\u05E2\u05DC\u05D4 \u2013 \u05E4\u05EA\u05D7 \u05D5\u05E0\u05E1\u05D4 \u05E9\u05D5\u05D1"), Toast.LENGTH_LONG).show(); return; }
        if (req == REQ_FILE || req == REQ_IMAGE) addFile(u, req == REQ_IMAGE);
        else if (req == REQ_EXPORT) writeExport(u);
        else if (req == REQ_IMPORT) askImport(u);
    }

    private void addFile(Uri u, boolean image) {
        try {
            String orig = "", mime = getContentResolver().getType(u);
            try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) orig = c.getString(0);
            }
            if (orig == null || orig.isEmpty()) orig = image ? "image.jpg" : "file";
            byte[] d;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                if (in == null) throw new java.io.IOException("no content");
                d = readAll(in, MAX_FILE);
            }
            JSONObject it = new JSONObject().put("type", image ? "image" : "file").put("id", "v" + Long.toString(System.currentTimeMillis(), 36))
                    .put("at", System.currentTimeMillis()).put("orig", orig).put("mime", mime == null ? "" : mime).put("size", d.length)
                    .put("name", orig.lastIndexOf('.') > 0 ? orig.substring(0, orig.lastIndexOf('.')) : orig).put("cat", "");
            write(blob(it), VaultBox.seal(key, d));
            items.add(it);
            save();
            list();
            edit(it, false);   // a chance to give it a clear name and a category
        } catch (OutOfMemoryError e) {
            Err.log(e);
            Toast.makeText(this, T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05D2\u05D3\u05D5\u05DC \u05DE\u05D3\u05D9"), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Err.log(e);
            Toast.makeText(this, "too big".equals(e.getMessage()) ? T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05D2\u05D3\u05D5\u05DC \u05DE\u05D3\u05D9 (\u05E2\u05D3 40MB)") : T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05E0\u05D5\u05E1\u05E3: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------------ backup file (sealed with a password)

    private void moreMenu() {
        String[] o = {"\uD83D\uDCE4 " + T.t("\u05D2\u05D9\u05D1\u05D5\u05D9 \u05DC\u05E7\u05D5\u05D1\u05E5 \u05DE\u05D5\u05E6\u05E4\u05DF \u05D1\u05E1\u05D9\u05E1\u05DE\u05D4"), "\uD83D\uDCE5 " + T.t("\u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05E7\u05D5\u05D1\u05E5 \u05D2\u05D9\u05D1\u05D5\u05D9"), "\uD83D\uDD12 " + T.t("\u05E0\u05E2\u05DC \u05E2\u05DB\u05E9\u05D9\u05D5"), "\uD83D\uDEE1\uFE0F " + T.t("\u05D9\u05D9\u05E6\u05D5\u05D0 \u05DC-Bitwarden")};
        new AlertDialog.Builder(this).setItems(o, (d, w) -> {
            if (w == 0) askExport();
            else if (w == 1) {
                away = true;
                try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT); }
                catch (Exception e) { Err.log(e); }
            } else if (w == 3) askBitwarden();
            else { open = false; key = null; items.clear(); locked(); }
        }).show();
    }

    /** The user's links, phones and notes as a Bitwarden import file ("Bitwarden (json)", not encrypted): a link is a login
     *  item with its address, a phone / a note is a secure note; one folder per category under "On IT". Files are not part of it. */
    private void askBitwarden() {
        int n = 0, files = 0;
        for (JSONObject it : items) { String ty = it.optString("type"); if ("file".equals(ty) || "image".equals(ty)) files++; else n++; }
        // the system's management links (links.json) go into the same file, a folder per group
        final List<String[]> sys = new ArrayList<>();   // {folder, name, address}
        if (Links.allowed()) {
            try (InputStream in = getAssets().open("links.json")) {
                JSONArray groups = new JSONObject(new String(readAll(in, 4 * 1024 * 1024), StandardCharsets.UTF_8)).optJSONArray("groups");
                for (int g = 0; groups != null && g < groups.length(); g++) {
                    JSONObject grp = groups.optJSONObject(g);
                    JSONArray ls = grp == null ? null : grp.optJSONArray("links");
                    String title = grp == null ? "" : grp.optString("title").replaceAll("^[^\\p{L}\\p{N}]+", "").trim();
                    for (int i = 0; ls != null && i < ls.length(); i++) {
                        JSONObject l = ls.optJSONObject(i);
                        if (l != null && !l.optString("u").isEmpty()) sys.add(new String[]{"On IT/" + title, l.optString("t"), l.optString("u")});
                    }
                }
            } catch (Exception e) { Err.log(e); }
        }
        if (n == 0 && sys.isEmpty()) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD, \u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05DD \u05D0\u05D5 \u05D4\u05E2\u05E8\u05D5\u05EA \u05DC\u05D9\u05D9\u05E6\u05D0"), Toast.LENGTH_LONG).show(); return; }
        final int skipped = files, mine = n;
        n += sys.size();
        new AlertDialog.Builder(this).setTitle("\uD83D\uDEE1\uFE0F " + T.t("\u05D9\u05D9\u05E6\u05D5\u05D0 \u05DC-Bitwarden"))
                .setMessage(T.t("\u05D9\u05D9\u05D5\u05D5\u05E6\u05E8 \u05E7\u05D5\u05D1\u05E5 \u05DC\u05D9\u05D9\u05D1\u05D5\u05D0 \u05D1-Bitwarden (\u05D9\u05D9\u05D1\u05D5\u05D0 \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD \u2190 \u05D4\u05E4\u05D5\u05E8\u05DE\u05D8 \"Bitwarden (json)\") \u05E2\u05DD ") + n + T.t(" \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD: ") + sys.size() + T.t(" \u05E7\u05D9\u05E9\u05D5\u05E8\u05D9 \u05E0\u05D9\u05D4\u05D5\u05DC \u05E9\u05DC \u05D4\u05DE\u05E2\u05E8\u05DB\u05EA \u05D5-") + mine + T.t(" \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05E9\u05D4\u05D5\u05E1\u05E4\u05EA (\u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD, \u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05DD, \u05D4\u05E2\u05E8\u05D5\u05EA).")
                        + "\n\n\u26A0\uFE0F " + T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05D0\u05D9\u05E0\u05D5 \u05DE\u05D5\u05E6\u05E4\u05DF \u2013 \u05DB\u05DC \u05DE\u05D9 \u05E9\u05E4\u05D5\u05EA\u05D7 \u05D0\u05D5\u05EA\u05D5 \u05E8\u05D5\u05D0\u05D4 \u05D0\u05EA \u05D4\u05EA\u05D5\u05DB\u05DF. \u05D0\u05D7\u05E8\u05D9 \u05D4\u05D9\u05D9\u05D1\u05D5\u05D0 \u05DE\u05D7\u05E7 \u05D0\u05D5\u05EA\u05D5 \u05DE\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF.")
                        + (skipped > 0 ? "\n\n" + skipped + T.t(" \u05DE\u05E1\u05DE\u05DB\u05D9\u05DD / \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA \u05DC\u05D0 \u05E0\u05DB\u05DC\u05DC\u05D9\u05DD (Bitwarden \u05DC\u05D0 \u05DE\u05D9\u05D9\u05D1\u05D0 \u05E7\u05D1\u05E6\u05D9\u05DD) \u2013 \u05DC\u05D4\u05DD \u05D9\u05E9 \u05D0\u05EA \u05D4\u05D2\u05D9\u05D1\u05D5\u05D9 \u05D4\u05DE\u05D5\u05E6\u05E4\u05DF.") : ""))
                .setPositiveButton(T.t("\u05E6\u05D5\u05E8 \u05E7\u05D5\u05D1\u05E5"), (d, w) -> {
                    try {
                        Map<String, String> folderIds = new LinkedHashMap<>();
                        JSONArray out = new JSONArray();
                        for (JSONObject it : items) {
                            String ty = it.optString("type");
                            if ("file".equals(ty) || "image".equals(ty)) continue;
                            String folder = "On IT/" + catOf(it);
                            if (!folderIds.containsKey(folder)) folderIds.put(folder, java.util.UUID.randomUUID().toString());
                            String v = it.optString("value");
                            JSONObject o = new JSONObject().put("id", java.util.UUID.randomUUID().toString()).put("organizationId", JSONObject.NULL)
                                    .put("folderId", folderIds.get(folder)).put("reprompt", 0).put("name", it.optString("name")).put("favorite", false)
                                    .put("collectionIds", JSONObject.NULL);
                            if ("link".equals(ty)) {
                                String uri = v.matches("(?i)^[a-z][a-z0-9+.-]*:.*") ? v : "https://" + v;
                                o.put("type", 1).put("notes", JSONObject.NULL).put("login", new JSONObject()
                                        .put("uris", new JSONArray().put(new JSONObject().put("match", JSONObject.NULL).put("uri", uri)))
                                        .put("username", JSONObject.NULL).put("password", JSONObject.NULL).put("totp", JSONObject.NULL));
                            } else {
                                o.put("type", 2).put("notes", v).put("secureNote", new JSONObject().put("type", 0));
                            }
                            out.put(o);
                        }
                        for (String[] l : sys) {
                            if (!folderIds.containsKey(l[0])) folderIds.put(l[0], java.util.UUID.randomUUID().toString());
                            out.put(new JSONObject().put("id", java.util.UUID.randomUUID().toString()).put("organizationId", JSONObject.NULL)
                                    .put("folderId", folderIds.get(l[0])).put("reprompt", 0).put("name", l[1]).put("favorite", false)
                                    .put("collectionIds", JSONObject.NULL).put("type", 1).put("notes", JSONObject.NULL).put("login", new JSONObject()
                                            .put("uris", new JSONArray().put(new JSONObject().put("match", JSONObject.NULL).put("uri", l[2])))
                                            .put("username", JSONObject.NULL).put("password", JSONObject.NULL).put("totp", JSONObject.NULL)));
                        }
                        JSONArray fs = new JSONArray();
                        for (Map.Entry<String, String> f : folderIds.entrySet()) fs.put(new JSONObject().put("id", f.getValue()).put("name", f.getKey()));
                        pendingExport = new JSONObject().put("encrypted", false).put("folders", fs).put("items", out).toString(2).getBytes(StandardCharsets.UTF_8);
                        away = true;
                        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "onit-vault-bitwarden.json"), REQ_EXPORT);
                    } catch (Exception e) {
                        Err.log(e);
                        Toast.makeText(this, T.t("\u05D4\u05D9\u05D9\u05E6\u05D5\u05D0 \u05E0\u05DB\u05E9\u05DC: ") + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private EditText pwField(LinearLayout lay, String hint) {
        return field(lay, hint, "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    }

    private void askExport() {
        if (items.isEmpty()) { Toast.makeText(this, T.t("\u05D0\u05D9\u05DF \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05DC\u05D2\u05D1\u05D5\u05EA"), Toast.LENGTH_SHORT).show(); return; }
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), 0);
        lay.addView(Ui.text(this, T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05E0\u05E4\u05EA\u05D7 \u05E8\u05E7 \u05E2\u05DD \u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05D4\u05D6\u05D0\u05EA. \u05D0\u05DD \u05D4\u05D9\u05D0 \u05EA\u05D9\u05E9\u05DB\u05D7 \u2013 \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E9\u05D7\u05D6\u05E8 \u05DE\u05DE\u05E0\u05D5."), 13, Ui.MUTED, false));
        final EditText p1 = pwField(lay, T.t("\u05E1\u05D9\u05E1\u05DE\u05D4 (6 \u05EA\u05D5\u05D5\u05D9\u05DD \u05DC\u05E4\u05D7\u05D5\u05EA)")), p2 = pwField(lay, T.t("\u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E9\u05D5\u05D1"));
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCE4 " + T.t("\u05D2\u05D9\u05D1\u05D5\u05D9 \u05DE\u05D5\u05E6\u05E4\u05DF")).setView(lay)
                .setPositiveButton(T.t("\u05D4\u05DE\u05E9\u05DA"), (d, w) -> {
                    final String a = p1.getText().toString(), b = p2.getText().toString();
                    if (a.length() < 6) { Toast.makeText(this, T.t("\u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E7\u05E6\u05E8\u05D4 \u05DE\u05D3\u05D9"), Toast.LENGTH_LONG).show(); return; }
                    if (!a.equals(b)) { Toast.makeText(this, T.t("\u05E9\u05EA\u05D9 \u05D4\u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05DC\u05D0 \u05D6\u05D4\u05D5\u05EA"), Toast.LENGTH_LONG).show(); return; }
                    Toast.makeText(this, T.t("\u05DE\u05DB\u05D9\u05DF \u05D0\u05EA \u05D4\u05D2\u05D9\u05D1\u05D5\u05D9\u2026"), Toast.LENGTH_SHORT).show();
                    final byte[] k = key;
                    final List<JSONObject> snap = new ArrayList<>(items);
                    new Thread(() -> {
                        try {
                            Map<String, byte[]> m = new LinkedHashMap<>();
                            JSONArray arr = new JSONArray();
                            for (JSONObject it : snap) {
                                arr.put(it);
                                String ty = it.optString("type");
                                if ("file".equals(ty) || "image".equals(ty)) m.put(it.optString("id"), VaultBox.open(k, read(blob(it))));
                            }
                            m.put("index.json", arr.toString().getBytes(StandardCharsets.UTF_8));
                            final byte[] packed = VaultBox.pack(m, a.toCharArray());
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed() || !open) return;
                                pendingExport = packed;
                                away = true;
                                String day = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
                                try {
                                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                            .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, "onit-vault-" + day + ".onitvault"), REQ_EXPORT);
                                } catch (Exception e) { Err.log(e); }
                            });
                        } catch (Throwable e) {
                            final String msg = e instanceof OutOfMemoryError ? T.t("\u05D9\u05D5\u05EA\u05E8 \u05DE\u05D3\u05D9 \u05E7\u05D1\u05E6\u05D9\u05DD \u05DC\u05D2\u05D9\u05D1\u05D5\u05D9 \u05D0\u05D7\u05D3") : String.valueOf(e.getMessage());
                            runOnUiThread(() -> Toast.makeText(this, T.t("\u05D4\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05DB\u05E9\u05DC: ") + msg, Toast.LENGTH_LONG).show());
                        }
                    }).start();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }

    private void writeExport(Uri u) {
        byte[] d = pendingExport;
        pendingExport = null;
        if (d == null) return;
        try (OutputStream o = getContentResolver().openOutputStream(u)) {
            if (o == null) throw new java.io.IOException("cannot write");
            o.write(d);
            Toast.makeText(this, T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05E0\u05E9\u05DE\u05E8 \u2714"), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Err.log(e);
            Toast.makeText(this, T.t("\u05D4\u05D2\u05D9\u05D1\u05D5\u05D9 \u05E0\u05DB\u05E9\u05DC: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void askImport(final Uri u) {
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), 0);
        final EditText p = pwField(lay, T.t("\u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E9\u05DC \u05E7\u05D5\u05D1\u05E5 \u05D4\u05D2\u05D9\u05D1\u05D5\u05D9"));
        new AlertDialog.Builder(this).setTitle("\uD83D\uDCE5 " + T.t("\u05E9\u05D7\u05D6\u05D5\u05E8 \u05DE\u05D2\u05D9\u05D1\u05D5\u05D9")).setView(lay)
                .setPositiveButton(T.t("\u05E9\u05D7\u05D6\u05E8"), (d, w) -> {
                    final char[] pw = p.getText().toString().toCharArray();
                    final byte[] k = key;
                    Toast.makeText(this, T.t("\u05DE\u05E9\u05D7\u05D6\u05E8\u2026"), Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        try {
                            byte[] raw;
                            try (InputStream in = getContentResolver().openInputStream(u)) {
                                if (in == null) throw new java.io.IOException("no content");
                                raw = readAll(in, 400 * 1024 * 1024);
                            }
                            final Map<String, byte[]> m = VaultBox.unpack(raw, pw);
                            final JSONArray arr = new JSONArray(new String(m.get("index.json"), StandardCharsets.UTF_8));
                            // the files first (sealed with this phone's key), then the list on the screen's thread
                            final List<JSONObject> got = new ArrayList<>();
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject it = arr.optJSONObject(i);
                                if (it == null || it.optString("id").isEmpty()) continue;
                                String ty = it.optString("type");
                                if ("file".equals(ty) || "image".equals(ty)) {
                                    byte[] f = m.get(it.optString("id"));
                                    if (f == null) continue;
                                    if (!blob(it).exists()) write(blob(it), VaultBox.seal(k, f));
                                }
                                got.add(it);
                            }
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed() || !open) return;
                                int added = 0;
                                for (JSONObject it : got) {
                                    boolean have = false;
                                    for (JSONObject x : items) if (x.optString("id").equals(it.optString("id"))) { have = true; break; }
                                    if (!have) { items.add(it); added++; }
                                }
                                save();
                                list();
                                Toast.makeText(this, T.t("\u05E9\u05D5\u05D7\u05D6\u05E8\u05D5 ") + added + T.t(" \u05E4\u05E8\u05D9\u05D8\u05D9\u05DD \u05D7\u05D3\u05E9\u05D9\u05DD"), Toast.LENGTH_LONG).show();
                            });
                        } catch (javax.crypto.AEADBadTagException e) {
                            runOnUiThread(() -> Toast.makeText(this, T.t("\u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E9\u05D2\u05D5\u05D9\u05D4"), Toast.LENGTH_LONG).show());
                        } catch (Throwable e) {
                            final String msg = e instanceof IllegalArgumentException ? T.t("\u05D6\u05D4 \u05DC\u05D0 \u05E7\u05D5\u05D1\u05E5 \u05D2\u05D9\u05D1\u05D5\u05D9 \u05E9\u05DC \u05D4\u05DB\u05E1\u05E4\u05EA") : String.valueOf(e.getMessage());
                            runOnUiThread(() -> Toast.makeText(this, T.t("\u05D4\u05E9\u05D7\u05D6\u05D5\u05E8 \u05E0\u05DB\u05E9\u05DC: ") + msg, Toast.LENGTH_LONG).show());
                        }
                    }).start();
                }).setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show();
    }
}
