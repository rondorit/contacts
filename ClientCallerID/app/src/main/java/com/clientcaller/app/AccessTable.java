package com.clientcaller.app;

import com.healthmarketscience.jackcess.ColumnBuilder;
import com.healthmarketscience.jackcess.Cursor;
import com.healthmarketscience.jackcess.CursorBuilder;
import com.healthmarketscience.jackcess.DataType;
import com.healthmarketscience.jackcess.Database;
import com.healthmarketscience.jackcess.DatabaseBuilder;
import com.healthmarketscience.jackcess.DateTimeType;
import com.healthmarketscience.jackcess.IndexBuilder;
import com.healthmarketscience.jackcess.Row;
import com.healthmarketscience.jackcess.Table;
import com.healthmarketscience.jackcess.TableBuilder;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writes a table into an Access file: builds it when missing (with a primary key), adds missing columns, then updates
 * rows by the key (or clears the table first - "replace"). Columns the user added himself in Access are left alone; with
 * a "flag" column, rows not in this write get it set to false. Plain Java (no Android) - the same as desktop/access-write.js.
 */
public final class AccessTable {
    static {
        System.setProperty("com.healthmarketscience.jackcess.enableExpressionEvaluation", "false");
    }

    private AccessTable() { }

    /** A column: name and type - "TEXT" (with length), "MEMO", "DATE", "BOOL". */
    public static final class Col {
        final String name, type;
        final int len;
        public Col(String name, String type, int len) { this.name = name; this.type = type; this.len = len; }
    }

    public static final class Result { public boolean created; public int inserted, updated; }

    private static DataType dt(Col c) {
        switch (c.type) {
            case "MEMO": return DataType.MEMO;
            case "DATE": return DataType.SHORT_DATE_TIME;
            case "BOOL": return DataType.BOOLEAN;
            default: return DataType.TEXT;
        }
    }

    private static ColumnBuilder cb(Col c) {
        ColumnBuilder b = new ColumnBuilder(c.name, dt(c));
        if ("TEXT".equals(c.type)) b.setLengthInUnits(Math.max(1, Math.min(255, c.len)));
        return b;
    }

    private static Object val(Col c, Object v) {
        if (v == null) return "BOOL".equals(c.type) ? Boolean.FALSE : null;
        if ("BOOL".equals(c.type)) return v instanceof Boolean ? v : Boolean.valueOf(String.valueOf(v));
        if ("DATE".equals(c.type)) return v instanceof Number ? (((Number) v).longValue() > 0 ? new java.util.Date(((Number) v).longValue()) : null) : v;
        String s = String.valueOf(v);
        if (s.isEmpty()) return null;
        return "TEXT".equals(c.type) && s.length() > c.len ? s.substring(0, c.len) : s;
    }

    private static String norm(Object v) { return v == null ? "" : String.valueOf(v).trim().toUpperCase(); }

    public static Result write(File f, String table, List<Col> cols, String key, String flag, List<Object[]> rows, boolean replace) throws IOException {
        Result res = new Result();
        try (Database db = new DatabaseBuilder(f).setAutoSync(false).open()) {
            db.setDateTimeType(DateTimeType.DATE);
            db.setEvaluateExpressions(false);
            Table t = db.getTable(table);
            if (t == null) {
                TableBuilder tb = new TableBuilder(table);
                for (Col c : cols) tb.addColumn(cb(c));
                tb.addIndex(new IndexBuilder(IndexBuilder.PRIMARY_KEY_NAME).addColumns(key).setPrimaryKey());
                t = tb.toTable(db);
                res.created = true;
            } else {
                Set<String> have = new HashSet<>();
                for (com.healthmarketscience.jackcess.Column c : t.getColumns()) have.add(c.getName());
                for (Col c : cols) if (!have.contains(c.name)) cb(c).addToTable(t);
                t = db.getTable(table);
            }
            Map<String, Row> byKey = new LinkedHashMap<>();
            if (replace) {
                Cursor cur = CursorBuilder.createCursor(t);
                while (cur.moveToNextRow()) cur.deleteCurrentRow();
            } else {
                for (Row r : t) {
                    byKey.put(norm(r.get(key)), r);
                    if (flag != null && Boolean.TRUE.equals(r.get(flag))) { r.put(flag, Boolean.FALSE); t.updateRow(r); }
                }
            }
            int ki = -1;
            for (int i = 0; i < cols.size(); i++) if (cols.get(i).name.equals(key)) ki = i;
            for (Object[] v : rows) {
                Row old = ki < 0 ? null : byKey.get(norm(v[ki]));
                if (old != null) {
                    for (int i = 0; i < cols.size(); i++) old.put(cols.get(i).name, val(cols.get(i), v[i]));
                    t.updateRow(old);
                    res.updated++;
                } else {
                    Map<String, Object> m = new HashMap<>();
                    for (int i = 0; i < cols.size(); i++) m.put(cols.get(i).name, val(cols.get(i), v[i]));
                    t.addRowFromMap(m);
                    if (ki >= 0) byKey.put(norm(v[ki]), null);
                    res.inserted++;
                }
            }
            db.flush();
        }
        return res;
    }
}
