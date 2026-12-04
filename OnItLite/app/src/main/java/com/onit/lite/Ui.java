package com.onit.lite;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/** Colors, small view builders, dates. Dark, compact, the same look as On IT. */
final class Ui {
    static final int BG = 0xFF0D1117, CARD = 0xFF21262D, FIELD = 0xFF161B22, LINE = 0xFF30363D,
            TEXT = 0xFFE6EDF3, DIM = 0xFF8B949E, ACCENT = 0xFF3FB68B, RED = 0xFFFF6B6B, DARK = 0xFF0D1117;
    static final int DLG = android.R.style.Theme_Material_Dialog_Alert;

    interface LongCb { void on(long v); }

    private Ui() { }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable round(Context c, int fill, int stroke, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, r));
        if (stroke != 0) g.setStroke(dp(c, 1), stroke);
        return g;
    }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static TextView bold(Context c, String s, float sp, int color) {
        TextView t = text(c, s, sp, color);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** A small rounded button; "on" = filled with the accent color. */
    static TextView chip(Context c, String s, boolean on) {
        TextView t = text(c, s, 13, on ? DARK : TEXT);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(dp(c, 10), dp(c, 7), dp(c, 10), dp(c, 7));
        t.setBackground(round(c, on ? ACCENT : CARD, on ? 0 : LINE, 8));
        if (on) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static void setChip(Context c, TextView t, boolean on) {
        t.setTextColor(on ? DARK : TEXT);
        t.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setBackground(round(c, on ? ACCENT : CARD, on ? 0 : LINE, 8));
    }

    static EditText field(Context c, String hint, String value) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setTextColor(TEXT);
        e.setHintTextColor(DIM);
        e.setTextSize(15);
        e.setBackground(round(c, FIELD, LINE, 8));
        e.setPadding(dp(c, 12), dp(c, 9), dp(c, 12), dp(c, 9));
        e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        return e;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    static LinearLayout.LayoutParams wrap() { return lp(-2, -2, 0); }

    static LinearLayout.LayoutParams fill() { return lp(-1, -2, 0); }

    static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, Context c, int start, int top, int end, int bottom) {
        p.setMargins(dp(c, start), dp(c, top), dp(c, end), dp(c, bottom));
        p.setMarginStart(dp(c, start));
        p.setMarginEnd(dp(c, end));
        return p;
    }

    /** Padding for dialog bodies. */
    static LinearLayout form(Context c) {
        LinearLayout l = col(c);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        l.setPadding(dp(c, 18), dp(c, 10), dp(c, 18), dp(c, 4));
        return l;
    }

    static TextView label(Context c, String s) {
        TextView t = text(c, s, 12, DIM);
        t.setPadding(0, dp(c, 10), 0, dp(c, 4));
        return t;
    }

    static AlertDialog.Builder dialog(Context c) { return new AlertDialog.Builder(c, DLG); }

    static void pickDateTime(final Context c, long init, final LongCb cb) {
        final Calendar cal = Calendar.getInstance();
        if (init > 0) cal.setTimeInMillis(init);
        new DatePickerDialog(c, DLG, (v, y, m, d) -> {
            cal.set(y, m, d);
            new TimePickerDialog(c, DLG, (tv, h, mi) -> {
                cal.set(Calendar.HOUR_OF_DAY, h);
                cal.set(Calendar.MINUTE, mi);
                cal.set(Calendar.SECOND, 0);
                cal.set(Calendar.MILLISECOND, 0);
                cb.on(cal.getTimeInMillis());
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    /** Today / tomorrow at a given hour, or in N minutes. */
    static long at(int dayOffset, int hour) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, dayOffset);
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    static long inMinutes(int m) {
        long t = System.currentTimeMillis() + m * 60000L;
        return t - t % 60000L;
    }

    static String when(long t) {
        if (t <= 0) return "";
        Calendar now = Calendar.getInstance(), x = Calendar.getInstance();
        x.setTimeInMillis(t);
        String hm = new SimpleDateFormat("HH:mm", Locale.ROOT).format(x.getTime());
        int dy = x.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR);
        if (x.get(Calendar.YEAR) == now.get(Calendar.YEAR)) {
            if (dy == 0) return "\u05D4\u05D9\u05D5\u05DD " + hm;
            if (dy == 1) return "\u05DE\u05D7\u05E8 " + hm;
            if (dy == -1) return "\u05D0\u05EA\u05DE\u05D5\u05DC " + hm;
            return new SimpleDateFormat("dd/MM", Locale.ROOT).format(x.getTime()) + " " + hm;
        }
        return new SimpleDateFormat("dd/MM/yy", Locale.ROOT).format(x.getTime()) + " " + hm;
    }
}
