package com.onit.lite;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Everything is kept in one JSON file on the phone (no cloud). */
final class Store {
    static final String TASKS = "tasks", REMS = "rems", LISTS = "lists", PEOPLE = "people";
    private static final String[] ARRAYS = {TASKS, REMS, LISTS, PEOPLE};
    private static JSONObject db;

    private Store() { }

    private static File file(Context c) { return new File(c.getFilesDir(), "data.json"); }

    static synchronized JSONObject db(Context c) {
        if (db == null) {
            try {
                File f = file(c);
                db = f.exists() ? new JSONObject(read(new FileInputStream(f))) : new JSONObject();
            } catch (Exception e) {
                db = new JSONObject();
            }
            fill(db);
        }
        return db;
    }

    private static void fill(JSONObject o) {
        for (String k : ARRAYS) if (o.optJSONArray(k) == null) put(o, k, new JSONArray());
    }

    static JSONArray arr(Context c, String k) { return db(c).optJSONArray(k); }

    static synchronized void save(Context c) {
        try {
            File tmp = new File(c.getFilesDir(), "data.tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(db(c).toString().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
            out.close();
            if (!tmp.renameTo(file(c))) {
                file(c).delete();
                tmp.renameTo(file(c));
            }
        } catch (Exception ignored) { }
    }

    static synchronized int nextId(Context c) {
        int n = db(c).optInt("seq", 0) + 1;
        put(db(c), "seq", n);
        return n;
    }

    static JSONObject find(Context c, String k, int id) {
        if (k == null) return null;
        JSONArray a = arr(c, k);
        if (a == null) return null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optInt("id") == id) return o;
        }
        return null;
    }

    static void remove(Context c, String k, JSONObject x) {
        JSONArray a = arr(c, k);
        for (int i = a.length() - 1; i >= 0; i--) if (a.opt(i) == x) a.remove(i);
        save(c);
    }

    /** Restore from a backup. Returns false when the text is not a backup of this app. */
    static synchronized boolean replaceAll(Context c, String json) {
        try {
            JSONObject o = new JSONObject(json);
            if (o.optJSONArray(TASKS) == null && o.optJSONArray(REMS) == null && o.optJSONArray(LISTS) == null) return false;
            fill(o);
            int seq = o.optInt("seq", 0);
            for (String k : ARRAYS) {
                JSONArray a = o.optJSONArray(k);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject x = a.optJSONObject(i);
                    if (x != null) seq = Math.max(seq, x.optInt("id"));
                }
            }
            put(o, "seq", seq);
            db = o;
            save(c);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static String read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    static void put(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (JSONException ignored) { }
    }

    static JSONObject obj(String json) {
        try { return new JSONObject(json); } catch (Exception e) { return new JSONObject(); }
    }
}
